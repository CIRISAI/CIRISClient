package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.hostBackgroundModes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What [ActiveCalls] needs of a call: its state, Leave, and letting it go. `CallViewModel` is one. */
interface HeldCall {
    val state: StateFlow<CallState>
    /** This device left and the node did not confirm it. It can come after [close]: the call hears the answer out. */
    val leaveUnconfirmed: StateFlow<Boolean>
    /** The app's window is out of sight: no picture is decoded for it. The sound goes on. */
    var windowHidden: Boolean
    /** The app is away on a device whose system stops the camera then: it is let go, and opened again on coming back if it was on. */
    var cameraResting: Boolean
    fun leave(reason: LeaveReason = LeaveReason.LEFT)
    fun close()
}

/**
 * **The call this device is in, held by the app rather than by the call screen** (CSD-134 §2.3,
 * CIRISClient#500). Leaving the call screen used to close the call: a person who looked at
 * another room left the call without being asked, and their rejoin opened a new one (Eric's
 * Linux and Windows call, 2026-12-15). Now a call that is joining or joined goes on while the
 * person is elsewhere in the app, as the call bar; one that never started, or has ended, is
 * let go as before. On an iPhone it goes on with its sound while the phone is locked or another
 * app is in front, and the camera rests; on a desktop it goes on as it is (CIRISClient#584);
 * on Android, in a browser and in an iPhone app that iOS would stop, the background leaves it ([leavesOnBackground]).
 *
 * One call at a time. The app asks before a call in another room ([needsConfirm]); nothing
 * here ends a call the person did not choose to end, except the background rule where there is one.
 */
class ActiveCalls<C : HeldCall>(
    /** Whether the app going to the background leaves the call: [backgroundLeavesCall] for this platform. */
    private val leavesOnBackground: Boolean = backgroundLeavesCall(),
    /** Whether the camera rests while the app is out of sight: [cameraRestsAway] for this platform. */
    private val restsCamera: Boolean = cameraRestsAway(),
) {
    /** The app is out of sight now: a call taken up meanwhile has to know it as well. */
    private var away = false


    /** [room] is the room's community id; [nodeUrl] the node the call runs on; [label] the room's name. */
    data class Active<C>(val room: String, val nodeUrl: String, val label: String, val call: C)

    private val _active = MutableStateFlow<Active<C>?>(null)
    val active: StateFlow<Active<C>?> = _active.asStateFlow()

    private val _lastLeft = MutableStateFlow<C?>(null)
    /**
     * The call the person left last ([leave]), for the line that says the node did not confirm it
     * (CSD-134 §2.3): they are on another page by then, so the app says it there. Null once they
     * have put it away ([leftSeen]) or are in a call again.
     */
    val lastLeft: StateFlow<C?> = _lastLeft.asStateFlow()

    /** The person has read that the last leave was not confirmed. */
    fun leftSeen() { _lastLeft.value = null }

    /** The call held for [room] on [nodeUrl], to show again on its screen; null when there is none. */
    fun callFor(room: String, nodeUrl: String): C? =
        _active.value?.takeIf { it.room == room && it.nodeUrl == nodeUrl }?.call

    /**
     * The call screen shows [call] for [room]. It is the active call from now on. Another one
     * still held is let go: the app asked before opening this screen (or the person answered
     * a ring, whose banner says answering leaves the call they are in).
     */
    fun hold(room: String, nodeUrl: String, label: String, call: C) {
        val prev = _active.value
        if (prev != null && prev.call !== call) end(prev)
        _lastLeft.value = null
        _active.value = Active(room, nodeUrl, label, call)
        tell(call)
    }

    /**
     * The call screen for [call] left composition. A call joining or joined goes on as the bar;
     * any other (not yet joined, refused, left) is let go, as leaving the screen always did.
     */
    fun screenLeft(call: C) {
        if (goesOn(call.state.value)) return
        if (_active.value?.call === call) _active.value = null
        call.close()
    }

    /**
     * The app went to the background: where that leaves a call ([leavesOnBackground]) the call it
     * is in is left, and the others are told why (CSD-134 §2). On a desktop, and in an iPhone app that
     * iOS lets go on, the call goes on.
     */
    fun backgrounded() {
        if (!leavesOnBackground) return
        val call = _active.value?.call ?: return
        if (call.state.value is CallState.InCall) call.leave(LeaveReason.BACKGROUNDED)
    }

    /** The app's window went out of sight, or came back: a hidden one shows no picture, so none is decoded (CSD-134 §2.8). */
    fun inSight(visible: Boolean) {
        away = !visible
        _active.value?.call?.let(::tell)
        if (!visible) backgrounded()
    }

    private fun tell(call: C) {
        call.windowHidden = away
        call.cameraResting = away && restsCamera
    }

    /** Leave, pressed in the call or on its bar: this device leaves at once, and the call or the bar goes. */
    fun leave() {
        val a = _active.value ?: return
        a.call.leave(LeaveReason.LEFT)
        _lastLeft.value = a.call
        end(a)
    }

    /**
     * The held call ended while the person was elsewhere (removed, lost, refused on a rejoin,
     * or left by the background rule): the bar goes and the call is let go. Not while its own
     * screen shows it ([onItsScreen]): that screen says why, and lets it go when it is left.
     */
    fun endedAway(onItsScreen: Boolean) {
        val a = _active.value ?: return
        if (onItsScreen || goesOn(a.call.state.value)) return
        end(a)
    }

    /** The node changed under the app: a call on the old one is let go. */
    fun nodeChanged(nodeUrl: String) {
        val a = _active.value ?: return
        if (a.nodeUrl != nodeUrl) end(a)
    }

    /** Starting a call in [room] has to ask first: the device is in a call in another room. */
    fun needsConfirm(room: String): Boolean {
        val a = _active.value ?: return false
        return a.room != room && goesOn(a.call.state.value)
    }

    /** The room of the call this device is in, for the ring banner; null when it is in none. */
    fun inCallRoom(): String? = _active.value?.takeIf { goesOn(it.call.state.value) }?.room

    private fun end(a: Active<C>) {
        if (_active.value === a) _active.value = null
        a.call.close()
    }

    companion object {
        /**
         * Whether going to the background leaves a call on [platform] (CSD-134 §2, CIRISClient#584).
         * iOS lets an app with a running audio session go on only when its `Info.plist` names `audio` under
         * `UIBackgroundModes` ([hostModes]): a call there goes on with its sound. Ours names it. The client is built
         * into other apps too, and one that does not is stopped after some seconds, so its call is left. Android takes the microphone from an app in the
         * background that runs no service of its own, and a browser stops a hidden page, so there the call is
         * left politely (`left: backgrounded`). A desktop window losing focus or being minimised
         * (Compose's `ON_STOP` on a desktop window) is not that: Windows logged
         * `[leave] reason=BACKGROUNDED` on a switch of windows, and the call dropped for the others.
         */
        fun backgroundLeavesCall(platform: Platform = getPlatform(), hostModes: Any? = hostBackgroundModes()): Boolean = when (platform) {
            Platform.ANDROID, Platform.WEB -> true
            Platform.IOS -> (hostModes as? List<*>)?.contains("audio") != true
            Platform.DESKTOP -> false
        }

        /** iOS stops the camera of an app that is not in front, so it is let go and the others see no frozen face. */
        fun cameraRestsAway(platform: Platform = getPlatform()): Boolean = platform == Platform.IOS

        /** A call the person is in, or on the way into: it outlives its screen. */
        fun goesOn(state: CallState): Boolean = state is CallState.Joining || state is CallState.InCall
    }
}
