package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * **A desktop window losing focus or being minimised does not leave the call** (CSD-134 §2,
 * CIRISClient#584). The owner's Linux and Windows call with CIRISAgent 3.0.12: switching
 * windows on Windows logged `[leave] reason=BACKGROUNDED in_call=true`, and the other side
 * saw the leg go down. The background rule is a phone's (the OS takes the camera and the
 * microphone); on a desktop only Leave, or the app quitting, ends this device's call.
 */
class DesktopBackgroundKeepsCallTest {

    private class Fake(initial: CallState) : HeldCall {
        val flow = MutableStateFlow(initial)
        override val state: StateFlow<CallState> = flow
        val left = mutableListOf<LeaveReason>()
        var closed = false
        override val leaveUnconfirmed = MutableStateFlow(false)
        override var windowHidden = false
        override var cameraResting = false
        override fun leave(reason: LeaveReason) {
            left += reason
            flow.value = CallState.Left(reason)
        }
        override fun close() { closed = true }
    }

    private val inCall = CallState.InCall(
        callId = "c1", myStreamId = "s1", epoch = 0, frameBudgetBytes = 0, serviceTier = null, attendees = emptyMap(),
    )

    @Test fun theDesktopAppGoingToTheBackgroundKeepsTheCall() {
        // The app's own ActiveCalls, as CIRISApp makes it on this platform.
        val calls = ActiveCalls<Fake>()
        val call = Fake(inCall)
        calls.hold("room-a", "http://node", "Ada", call)
        calls.backgrounded() // the window was minimised, or another window took focus
        assertTrue(call.left.isEmpty(), "a desktop window going to the background left the call: ${call.left}")
        assertFalse(call.closed)
        assertSame(call, calls.active.value?.call, "the call bar went with the focus")
        assertEquals("room-a", calls.inCallRoom())
    }

    @Test fun leaveStillLeavesOnTheDesktop() {
        val calls = ActiveCalls<Fake>()
        val call = Fake(inCall)
        calls.hold("room-a", "http://node", "Ada", call)
        calls.backgrounded()
        calls.leave()
        assertEquals(listOf(LeaveReason.LEFT), call.left)
        assertTrue(call.closed)
    }
}
