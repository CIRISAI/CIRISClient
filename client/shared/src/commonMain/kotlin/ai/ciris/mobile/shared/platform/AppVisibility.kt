package ai.ciris.mobile.shared.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.datetime.Clock

/**
 * **The client sleeps when the node sleeps** (CSD-149 §2).
 *
 * A phone (agent 3.0.9, server 0.6.12rc1, client 0.6.10) went to the background
 * at 23:41:43Z and its node slept 34 s later. The client's screens went on
 * calling it about 22 times a minute; from 23:56 every call timed out against
 * the frozen process, with a stack trace each, and at 23:58:41Z Android killed
 * the app for CPU use (`reason=9 subreason=7`). The next open was a cold start.
 *
 * So there is one gate, here, and the HTTP layer awaits it before every
 * request ([ai.ciris.mobile.shared.api.AppVisibilityGate]): while the app is
 * visible, or within [GRACE_MS] of leaving, a request goes at once; after that
 * it suspends until the app is visible again. A loop whose next request waits
 * simply waits: no CPU, no timeouts, no retries, no log lines. A request
 * already in flight finishes or times out as before.
 *
 * The grace is the node's own callback grace (CIRISAgent `NodeLifecycle`,
 * 30 s): a sign-in in the browser, an OAuth or a purchase callback happens
 * with the app in the background, and its requests must still go.
 *
 * **Calls keep the session alive** (the owner's ruling, 2026-12-13, which the
 * node keeps too): while anything holds the gate ([hold]: a call joined or
 * joining, an incoming ring) it stays open in the background. When the last
 * hold is let go in the background the grace runs again from that moment, as
 * the node asks again after another grace.
 *
 * Who says the app is visible: Android, a `ProcessLifecycleOwner` observer the
 * library installs itself ([AppVisibilityInitProvider], androidMain), so every
 * host gets it; iOS, the UIApplication notifications the library observes
 * itself (iosMain), and `IosBackendBridge.reportBackgrounded`/`reportResumed`
 * for hosts that call them. Desktop and the browser never wait ([enforced] is
 * false there): a desktop window in the background is still a running app.
 *
 * Every entry point is idempotent and safe from any thread.
 */
object AppVisibility {

    /** The node's callback grace, and so the client's. */
    const val GRACE_MS = 30_000L

    private const val TAG = "AppVisibility"

    /** Whether the app is visible, and when that last changed (the grace runs from [changedAtMs]). */
    data class State(val visible: Boolean, val changedAtMs: Long)

    /** The clock; tests replace it with virtual time. */
    internal var clock: () -> Long = { Clock.System.now().toEpochMilliseconds() }

    /** Does this platform put an app in the background? Android and iOS. Desktop and the browser never wait. */
    internal var enforced: Boolean = platformBackgroundsApps()

    private val _state = MutableStateFlow(State(visible = true, changedAtMs = 0L))
    val state: StateFlow<State> = _state.asStateFlow()

    /** Whether a screen of the app is really there: false until the platform said so, which it never does in a process Google started. */
    private val shown = MutableStateFlow(false)

    /**
     * Is a screen of the app in front of the person? Not [state]: that begins as visible, so that a starting app's
     * requests go at once, and stays so in a process that a wake started and that has no screen at all.
     */
    fun isOnScreen(): Boolean = shown.value

    /** What keeps the gate open in the background: a live call, a ring. */
    private val holds = MutableStateFlow<Set<Any>>(emptySet())

    /** Said once per stay in the background, when the first request waits. */
    private val announced = MutableStateFlow(false)

    init {
        installVisibilityObserver()
    }

    /** The app is in front of the person again: every waiting request goes now. */
    fun reportForeground() = set(visible = true)

    /** The app left the screen: requests go for [GRACE_MS] more, then wait for [reportForeground]. */
    fun reportBackground() = set(visible = false)

    private fun set(visible: Boolean) {
        shown.value = visible
        while (true) {
            val prev = _state.value
            if (prev.visible == visible) return
            if (_state.compareAndSet(prev, State(visible, clock()))) break
        }
        if (visible) announced.value = false
        PlatformLogger.i(
            TAG,
            if (visible) "visible: requests go"
            else "in the background: requests go for ${GRACE_MS / 1000}s, then wait for the app to return (except during a call)",
        )
    }

    /**
     * [key] (a call, the ring watcher) holds the gate open while [live]. Holding
     * twice is holding once; letting go of what was not held does nothing.
     */
    fun hold(key: Any, live: Boolean) {
        var lastLetGo = false
        holds.update { cur ->
            if (live) {
                lastLetGo = false
                cur + key
            } else {
                val next = cur - key
                lastLetGo = cur.isNotEmpty() && next.isEmpty()
                next
            }
        }
        if (lastLetGo) _state.update { if (it.visible) it else it.copy(changedAtMs = clock()) }
    }

    /** True while a call or a ring holds the gate open. */
    fun isHeld(): Boolean = holds.value.isNotEmpty()

    /** May a request go right now? */
    fun maySendNow(): Boolean {
        if (!enforced) return true
        val s = _state.value
        return s.visible || holds.value.isNotEmpty() || clock() - s.changedAtMs < GRACE_MS
    }

    /**
     * Returns at once while a request may go ([maySendNow]); otherwise suspends,
     * using nothing, until the app is visible again or a call holds the gate.
     */
    suspend fun awaitMaySend() {
        if (maySendNow()) return
        if (announced.compareAndSet(expect = false, update = true)) {
            PlatformLogger.i(TAG, "background past the ${GRACE_MS / 1000}s grace: requests wait for the app to return")
        }
        combine(_state, holds) { s, h -> !enforced || s.visible || h.isNotEmpty() }.first { it }
    }

    /**
     * The same gate for a loop that does LOCAL work on a timer (a `delay(16)`
     * animation, a ticking clock): call it at the top of each turn, and the
     * loop stops with the requests and resumes with them.
     */
    suspend fun awaitAwake() = awaitMaySend()

    /**
     * Is the app in front of the person with no call and no ring? What a screen
     * that only SHOWS what happened asks before it refreshes itself (System
     * Logs, CIRISClient#477): the grace and the holds keep the gate open for
     * work that must go on unseen, and a list nobody is looking at, or one
     * re-read while a call is using the device, is not that work.
     */
    fun isQuietForeground(): Boolean = _state.value.visible && holds.value.isEmpty()

    /** Returns at once while [isQuietForeground]; otherwise suspends, using nothing, until it is. */
    suspend fun awaitQuietForeground() {
        if (isQuietForeground()) return
        combine(_state, holds) { s, h -> s.visible && h.isEmpty() }.first { it }
    }

    /** Back to a visible app with nothing held, on [clock], gated or not. */
    internal fun resetForTests(
        clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
        enforced: Boolean = platformBackgroundsApps(),
    ) {
        this.clock = clock
        this.enforced = enforced
        holds.value = emptySet()
        shown.value = false
        announced.value = false
        _state.value = State(visible = true, changedAtMs = clock())
    }
}

private fun platformBackgroundsApps(): Boolean = when (getPlatform()) {
    Platform.ANDROID, Platform.IOS -> true
    Platform.DESKTOP, Platform.WEB -> false
}

/**
 * Starts the platform's own observer of the app's visibility, once, when
 * [AppVisibility] is first used. iOS observes the UIApplication notifications;
 * Android's observer is installed earlier, by [AppVisibilityInitProvider] at
 * process start; desktop and the browser have nothing to observe.
 */
internal expect fun installVisibilityObserver()
