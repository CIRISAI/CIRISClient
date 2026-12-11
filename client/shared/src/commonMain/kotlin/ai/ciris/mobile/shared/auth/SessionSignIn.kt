package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.NativeSignInResult
import ai.ciris.mobile.shared.models.SignInMethod
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock

// ─── The sign-in sheet: what it says and what it offers ──────────────────────

/** Why the sign-in sheet is open. Each has one plain sentence. */
enum class SignInSheetReason(val titleKey: String, val bodyKey: String) {
    /** The node ended the session and nothing could renew it without the person. */
    SESSION_ENDED("mobile.session_sheet_title", "mobile.session_sheet_body"),
    /** Apple says this app was removed from the person's Apple ID. */
    PROVIDER_REMOVED("mobile.session_sheet_title", "mobile.session_sheet_apple_removed"),
    /** The person is turning "Require sign-in every time" off; that takes one sign-in. */
    CONFIRM_TURN_OFF("mobile.signin_lock_off_title", "mobile.signin_lock_off_body"),
}

/** The reason a session-end opens the sheet with. */
fun sheetReasonFor(end: SessionEndReason?): SignInSheetReason = when (end) {
    SessionEndReason.PROVIDER_REMOVED -> SignInSheetReason.PROVIDER_REMOVED
    else -> SignInSheetReason.SESSION_ENDED
}

/**
 * What the sheet offers: the SAME way the person signed in at first run.
 *
 * @property provider the native provider button to draw (Google or Apple), or null
 * @property password draw the username and password fields
 * @property viaLogin neither applies here (an OAuth owner on a build without
 *   that provider's native control): the sheet's one action opens Login
 */
data class SignInSheetOffer(val provider: SignInMethod?, val password: Boolean, val viaLogin: Boolean)

/**
 * @param method how this device signed in, as the login flow recorded it (null: not recorded)
 * @param nativeProvider the provider this build can sign in with natively, or null
 */
fun signInSheetOffer(method: SignInMethod?, nativeProvider: SignInMethod?): SignInSheetOffer = when (method) {
    SignInMethod.PASSWORD -> SignInSheetOffer(provider = null, password = true, viaLogin = false)
    SignInMethod.GOOGLE, SignInMethod.APPLE ->
        if (method == nativeProvider) SignInSheetOffer(provider = method, password = false, viaLogin = false)
        else SignInSheetOffer(provider = null, password = false, viaLogin = true)
    // Not recorded: offer both doors this build has, provider first.
    null -> SignInSheetOffer(provider = nativeProvider, password = true, viaLogin = false)
}

/**
 * May the provider's silent sign-in renew THIS device's session?
 *
 * Not for a password owner: on Android `silentSignIn` answers for whatever
 * Google account the phone has, and exchanging that token would sign the
 * device in as somebody the owner never chose.
 */
fun providerSilentPathApplies(method: SignInMethod?): Boolean = method != SignInMethod.PASSWORD

/**
 * The native silent sign-in's answer, as [TokenManager] reads it.
 *
 * The iOS host reports `APPLE_ID_REMOVED` when Apple says the credential was
 * revoked or is not found: the person removed this app from their Apple ID.
 * Every other refusal is "a person must sign in" (Apple never issues a new ID
 * token without its sheet, CIRISClient#388; Google answers code 4).
 */
fun silentResultFromNative(result: NativeSignInResult): SilentSignInResult = when (result) {
    is NativeSignInResult.Success -> SilentSignInResult.Success(result.idToken, result.email, result.provider)
    is NativeSignInResult.Error -> when {
        result.message.contains(APPLE_ID_REMOVED) ->
            SilentSignInResult.NeedsInteractiveLogin(SilentSignInResult.PROVIDER_REMOVED)
        result.message.contains("SIGN_IN_REQUIRED") || result.message.startsWith("4:") ->
            SilentSignInResult.NeedsInteractiveLogin(4)
        else -> SilentSignInResult.Error(result.message)
    }
    NativeSignInResult.Cancelled -> SilentSignInResult.NeedsInteractiveLogin(12500)
}

/** The marker the iOS host puts in a silent refusal when Apple reports the credential revoked or not found. */
const val APPLE_ID_REMOVED = "APPLE_ID_REMOVED"

// ─── Keeping a node session alive while the app is used ──────────────────────

/** What `POST /v1/auth/refresh` answered. */
sealed interface SessionRefreshAnswer {
    /** A new session; the presented one is now revoked. */
    data class Renewed(val token: String) : SessionRefreshAnswer
    /** 401: the presented session is not live. */
    data object Refused : SessionRefreshAnswer
    /** 404/405: this node does not serve refresh. */
    data object NotServed : SessionRefreshAnswer
    /** No answer, or one this client could not read. */
    data object Unanswered : SessionRefreshAnswer
}

/** Classify a refresh response. Pure, so the API client stays thin. */
fun sessionRefreshAnswer(status: Int, accessToken: String?): SessionRefreshAnswer = when {
    status == 200 && !accessToken.isNullOrBlank() -> SessionRefreshAnswer.Renewed(accessToken)
    status == 401 || status == 403 -> SessionRefreshAnswer.Refused
    status == 404 || status == 405 -> SessionRefreshAnswer.NotServed
    else -> SessionRefreshAnswer.Unanswered
}

/** `GET /v1/auth/me`: true live, false refused, null could not tell. */
fun sessionLivenessFromStatus(status: Int): Boolean? = when (status) {
    200 -> true
    401, 403 -> false
    else -> null
}

/**
 * RENEW THE NODE SESSION WHILE IT IS STILL LIVE.
 *
 * A released 0.6.7 node mints an owner session for 24 hours
 * (`src/auth/session.rs` `SESSION_TTL_SECS = 86_400`) and keeps it across a
 * node restart; `POST /v1/auth/refresh` swaps a LIVE session for a new one
 * (24 h again for an owner, `SYSTEM_ADMIN`) and revokes the old. Nothing in
 * the client called it, so every owner session ended a day after sign-in and
 * "sign in once" could not hold past a day on any platform, Google or not.
 *
 * So, at launch and when the app comes back to the foreground, a session older
 * than [RENEW_EVERY_MS] is swapped. A phone opened at least once a day never
 * sees a sign-in; one left longer meets the sign-in sheet, and how long the
 * node SHOULD keep an owner session for a caller on the same device is
 * CIRISServer#974's question, not this client's.
 *
 * Only `sess:` tokens are renewed. A refusal or no answer changes nothing:
 * the session's own 401 path decides whether it ended, never this.
 */
class SessionRenewal(
    private val refresh: suspend (token: String) -> SessionRefreshAnswer,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val renewEveryMs: Long = RENEW_EVERY_MS,
) {
    companion object {
        /** A quarter of the 0.6.7 owner TTL, so a day of use renews well before it lapses. */
        const val RENEW_EVERY_MS = 6L * 60L * 60L * 1000L
    }

    private val mutex = Mutex()
    private var renewedAt: Long? = null
    private var notServed = false

    /** The session just came from a sign-in: it is new, nothing to renew yet. */
    fun onFreshSession() {
        renewedAt = now()
    }

    /** Returns the new session when one was minted, else null (keep the current one). */
    suspend fun renewIfDue(current: String?): String? = mutex.withLock {
        if (current == null || !current.startsWith("sess:") || notServed) return@withLock null
        val at = renewedAt
        if (at != null && now() - at < renewEveryMs) return@withLock null
        when (val answer = refresh(current)) {
            is SessionRefreshAnswer.Renewed -> {
                renewedAt = now()
                answer.token
            }
            SessionRefreshAnswer.NotServed -> {
                notServed = true
                null
            }
            SessionRefreshAnswer.Refused, SessionRefreshAnswer.Unanswered -> null
        }
    }
}
