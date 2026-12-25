package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.models.SignInMethod
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.SecureStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.Clock

/**
 * "REQUIRE SIGN-IN EVERY TIME" (CIRISClient#386, #387).
 *
 * On a phone attached to its own node the person signs in once, at first run,
 * and the app then opens without asking. This switch is the opt-in exception:
 * when it is on, Login shows at every cold start and after the app has been in
 * the background longer than [SignInLock.BACKGROUND_GRACE_MS].
 *
 * It is a DEVICE setting, kept in this device's secure storage under
 * [SignInLock.KEY]. It is not a node setting and the node's own auth does not
 * change; sign-out does not clear it (it is not in [SESSION_KEYS]).
 *
 * Where it cannot be changed — web, a phone or a computer pointed at a node on
 * another machine, or a computer whose stored session another account could
 * read — it reads as ON with [SignInLockState.fixedReason] saying why, and
 * those clients keep sign-in exactly as it was: no stored session is opened at
 * launch, and a session that ends goes to Login.
 *
 * A COMPUTER WHOSE NODE IS ON IT (CIRISClient#407) is treated as a phone with a
 * local node: off by default for a new install, turnable off with one sign-in.
 * An install from before #407 had sign-in every time and keeps it ON until the
 * person turns it off (a computer never opened without asking before; the
 * phone migration's OFF for a provider sign-in does not carry over).
 *
 * THE API THE SETTINGS ROW AND THE WIZARD BIND TO
 *  - read:       [SignInLock.state] → [SignInLockState.required]
 *  - changeable: [SignInLockState.changeable], and when not, [SignInLockState.fixedReason]
 *                (its [SignInLockFixedReason.key] is the one sentence that says why)
 *  - set on:     [SignInLock.turnOn]
 *  - set off:    [SignInLock.requestTurnOff] — needs one sign-in first, unless the
 *                person signed in within the last few minutes
 *  - first run:  [SignInLock.chooseAtFirstRun] — the wizard's Secure step, before
 *                anyone owns the node, so there is nobody to sign in as yet
 */
enum class SignInLockFixedReason(val key: String) {
    /** A computer whose stored session another account could read ([ai.ciris.mobile.shared.platform.sessionStoreIsPrivate]). */
    DESKTOP("mobile.signin_lock_fixed_shared_computer"),
    WEB("mobile.signin_lock_fixed_web"),
    REMOTE_NODE("mobile.signin_lock_fixed_remote"),
}

/** Why the switch is fixed on here, or null when this device may change it. */
fun signInLockFixedReason(platform: Platform, nodeIsLocal: Boolean, storeIsPrivate: Boolean = true): SignInLockFixedReason? = when (platform) {
    Platform.WEB -> SignInLockFixedReason.WEB
    Platform.DESKTOP -> when {
        !nodeIsLocal -> SignInLockFixedReason.REMOTE_NODE
        !storeIsPrivate -> SignInLockFixedReason.DESKTOP
        else -> null
    }
    Platform.ANDROID, Platform.IOS -> if (nodeIsLocal) null else SignInLockFixedReason.REMOTE_NODE
}

/** The sentence under the switch where it can be changed: a computer says who else could open the app. */
fun signInLockDescKey(platform: Platform): String =
    if (platform == Platform.DESKTOP) "mobile.signin_lock_desc_desktop" else "mobile.signin_lock_desc"

data class SignInLockState(
    /** Is a sign-in required at every launch? Always true where [fixedReason] is set. */
    val required: Boolean,
    /** Null when this device may change the setting; otherwise why not. */
    val fixedReason: SignInLockFixedReason?,
    /** The stored value has been read (or migrated). Before that nothing is decided from it. */
    val loaded: Boolean = false,
    /** The person asked to turn it off and has not signed in yet. */
    val turnOffPending: Boolean = false,
) {
    val changeable: Boolean get() = fixedReason == null

    /** Sign in once: a stored session is opened at launch without asking. */
    val signInOnce: Boolean get() = changeable && loaded && !required
}

/** Where the setting is kept. Secure storage in the app; a map in tests. */
interface SignInLockStore {
    suspend fun read(key: String): String?
    suspend fun write(key: String, value: String)
}

fun SecureStorage.asSignInLockStore(): SignInLockStore {
    val storage = this
    return object : SignInLockStore {
        override suspend fun read(key: String): String? = storage.get(key).getOrNull()
        override suspend fun write(key: String, value: String) {
            storage.save(key, value)
        }
    }
}

/** The answer to "turn it off". */
enum class TurnOffAnswer {
    /** Off now. */
    DONE,
    /** Sign in once; [SignInLock.onInteractiveSignIn] then finishes it. */
    NEEDS_SIGN_IN,
    /** Fixed on here; [SignInLockState.fixedReason] says why. */
    NOT_CHANGEABLE,
}

class SignInLock(
    private val store: SignInLockStore,
    private val platform: Platform,
    nodeIsLocal: Boolean = true,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    /** Whether a session kept in secure storage is this account's alone ([ai.ciris.mobile.shared.platform.sessionStoreIsPrivate]). */
    private val storeIsPrivate: Boolean = true,
) {
    companion object {
        /** Secure-storage key. Not a session key: sign-out leaves it. */
        const val KEY = "require_sign_in_every_time"

        /** Longer than this in the background, with the setting on, and Login shows. A fixed value. */
        const val BACKGROUND_GRACE_MS = 5L * 60L * 1000L

        /** A sign-in this recent is enough to turn the setting off without another. */
        const val RECENT_SIGN_IN_MS = 5L * 60L * 1000L

        @kotlin.concurrent.Volatile
        private var _shared: SignInLock? = null

        /**
         * The app's one instance, set by CIRISApp — for a surface (the
         * wizard's Secure step) that is not handed it as a parameter. Null
         * before CIRISApp composes.
         */
        val shared: SignInLock? get() = _shared

        fun setShared(instance: SignInLock) {
            _shared = instance
        }
    }

    private val _state = MutableStateFlow(
        // Until the stored value is read, say ON: nothing is opened without
        // asking on the strength of a value nobody has read.
        SignInLockState(required = true, fixedReason = signInLockFixedReason(platform, nodeIsLocal, storeIsPrivate)),
    )
    val state: StateFlow<SignInLockState> = _state.asStateFlow()

    /** What the device chose, independent of whether this client may honour it. */
    private var stored: Boolean = true
    private var lastInteractiveSignInAt: Long? = null
    private var backgroundedAt: Long? = null

    private val isPhone: Boolean get() = platform == Platform.ANDROID || platform == Platform.IOS

    /** A device that keeps its own answer: a phone, or a computer (#407). Web never does. */
    private val keepsAnswer: Boolean get() = isPhone || platform == Platform.DESKTOP

    private fun publish(loaded: Boolean = _state.value.loaded, pending: Boolean = _state.value.turnOffPending) {
        _state.update { s ->
            s.copy(required = s.fixedReason != null || stored, loaded = loaded, turnOffPending = pending && s.fixedReason == null)
        }
    }

    /**
     * Read the stored value, migrating an install that has none.
     *
     * - A value is stored: use it.
     * - None, and this is a first run: a new install. Store the phone default,
     *   OFF, so the next launch does not mistake it for an old install.
     * - None, and the node is already owned: an install from before this
     *   setting existed. ON only when this device is known to have signed in
     *   with a local password, so a password install keeps asking after the
     *   update. OFF for a Google or Apple install, and OFF for one whose
     *   sign-in method was never recorded. That last case was ON (the
     *   conservative default) until Eric's decision of 2026-12-10 reversed it.
     */
    suspend fun load(isFirstRun: Boolean) {
        val value = store.read(KEY)?.trim()?.lowercase()?.toBooleanStrictOrNull()
        stored = when {
            value != null -> value
            isFirstRun -> false.also { if (keepsAnswer) store.write(KEY, "false") }
            // A computer installed before #407 signed in every time: it keeps that.
            platform == Platform.DESKTOP -> true.also { store.write(KEY, "true") }
            else -> {
                val method = SignInMethod.fromStored(store.read(SignInMethod.STORAGE_KEY))
                (method == SignInMethod.PASSWORD).also { if (isPhone) store.write(KEY, it.toString()) }
            }
        }
        publish(loaded = true)
    }

    /** The node this client talks to moved (a node switch). Elsewhere than this device → fixed on. */
    fun setNodeIsLocal(local: Boolean) {
        _state.update { it.copy(fixedReason = signInLockFixedReason(platform, local, storeIsPrivate)) }
        publish()
    }

    suspend fun turnOn() {
        if (!_state.value.changeable) return
        stored = true
        store.write(KEY, "true")
        publish(pending = false)
    }

    /**
     * Turning it off needs one sign-in, so a phone left unlocked cannot be
     * talked out of its lock. A sign-in in the last [RECENT_SIGN_IN_MS] counts.
     */
    suspend fun requestTurnOff(): TurnOffAnswer {
        if (!_state.value.changeable) return TurnOffAnswer.NOT_CHANGEABLE
        if (!stored) return TurnOffAnswer.DONE
        val at = lastInteractiveSignInAt
        if (at != null && now() - at <= RECENT_SIGN_IN_MS) {
            turnOff()
            return TurnOffAnswer.DONE
        }
        publish(pending = true)
        return TurnOffAnswer.NEEDS_SIGN_IN
    }

    /** The person closed the sign-in without finishing it: the setting stays on. */
    fun cancelTurnOff() = publish(pending = false)

    /**
     * The wizard's Secure step. At first run nobody owns the node yet, so
     * there is no one to sign in as; the person setting the device up decides.
     */
    suspend fun chooseAtFirstRun(required: Boolean) {
        if (!_state.value.changeable) return
        stored = required
        store.write(KEY, required.toString())
        publish(loaded = true, pending = false)
    }

    /** A person signed in by hand (Login or the sign-in sheet). Finishes a pending turn-off. */
    suspend fun onInteractiveSignIn() {
        lastInteractiveSignInAt = now()
        if (_state.value.turnOffPending) turnOff()
    }

    private suspend fun turnOff() {
        stored = false
        store.write(KEY, "false")
        publish(pending = false)
    }

    /**
     * The last [onForeground] came after longer than [BACKGROUND_GRACE_MS] and a sign-in is required, by the setting or
     * because the app is connected to another device: a session kept in memory for the way back is not one any more.
     */
    var wasAwayLong: Boolean = false
        private set

    /** The app went to the background. */
    fun onBackground() {
        backgroundedAt = now()
    }

    /**
     * The app came back. True when Login must show: the person turned the setting on, and the app was away longer than
     * [BACKGROUND_GRACE_MS]. It is this device's setting, and it locks the app wherever it stands: connected to another
     * device too, where [SignInLockState.required] is fixed on for everybody and says nothing of what this person chose.
     * Web and a computer whose store others can read never answer true: their sign-in is unchanged.
     */
    fun onForeground(): Boolean {
        wasAwayLong = false
        val at = backgroundedAt ?: return false
        backgroundedAt = null
        val s = _state.value
        val long = s.loaded && now() - at > BACKGROUND_GRACE_MS
        wasAwayLong = keepsAnswer && s.required && long
        return keepsAnswer && storeIsPrivate && stored && long
    }
}

// ─── The launch and session-end decisions, in one place ───────────────────────

/**
 * The session a launch tries: the one this process already holds, else — only
 * where the person signs in once — the one kept in secure storage. Everywhere
 * else (web, a remote node, a computer whose store is not private, the setting
 * on) a fresh launch signs in, as it always has.
 */
fun sessionToTry(lock: SignInLockState, liveSession: String?, storedSession: String?): String? =
    liveSession ?: storedSession?.takeIf { lock.signInOnce && it.isNotBlank() }

/** Where a session that ended, and could not be renewed silently, sends the person. */
enum class SessionEndedDoor {
    /** One sheet over the app; the screens behind it stay. Phones on their own node. */
    SHEET,
    /** The Login screen, as before. Desktop, web, a remote node. */
    LOGIN,
}

fun sessionEndedDoor(lock: SignInLockState): SessionEndedDoor =
    if (lock.changeable) SessionEndedDoor.SHEET else SessionEndedDoor.LOGIN

/** Where a launch lands once the session it tried has been checked. */
enum class LaunchRoute { LOGIN, HOME, HOME_WITH_SIGN_IN_SHEET }

/**
 * @param triedSession the session [sessionToTry] returned (null: there was none to try)
 * @param needsSignIn the node refused it and nothing renewed it silently
 */
fun launchRoute(lock: SignInLockState, triedSession: String?, needsSignIn: Boolean): LaunchRoute = when {
    triedSession == null -> LaunchRoute.LOGIN
    !needsSignIn -> LaunchRoute.HOME
    sessionEndedDoor(lock) == SessionEndedDoor.SHEET -> LaunchRoute.HOME_WITH_SIGN_IN_SHEET
    else -> LaunchRoute.LOGIN
}
