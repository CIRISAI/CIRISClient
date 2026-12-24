package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * **The call outlives its screen, never the app** (CSD-134 §2.3, CIRISClient#500). Eric's
 * Linux and Windows call, 2026-12-15: Windows left the call screen, which left the call
 * (`[leave] reason=LEFT`), and its rejoin opened a different call from the one Linux was in.
 */
class ActiveCallsTest {

    private class Fake(initial: CallState) : HeldCall {
        val flow = MutableStateFlow(initial)
        override val state: StateFlow<CallState> = flow
        val left = mutableListOf<LeaveReason>()
        var closed = false
        override val leaveUnconfirmed = MutableStateFlow(false)
        override var windowHidden = false
        override fun leave(reason: LeaveReason) {
            left += reason
            flow.value = CallState.Left(reason)
        }
        override fun close() { closed = true }
    }

    private val inCall = CallState.InCall(
        callId = "c1", myStreamId = "s1", epoch = 0, frameBudgetBytes = 0, serviceTier = null, attendees = emptyMap(),
    )

    @Test fun aCallInProgressOutlivesLeavingItsScreen() {
        val calls = ActiveCalls<Fake>()
        val call = Fake(inCall)
        calls.hold("room-a", "http://node", "Ada", call)
        calls.screenLeft(call)
        assertFalse(call.closed, "leaving the call screen closed the call")
        assertTrue(call.left.isEmpty(), "leaving the call screen left the call: ${call.left}")
        assertSame(call, calls.callFor("room-a", "http://node"), "coming back to the room's call finds the same call")
        assertEquals("room-a", calls.inCallRoom())
    }

    @Test fun aCallStillJoiningAlsoOutlivesItsScreen() {
        val calls = ActiveCalls<Fake>()
        val call = Fake(CallState.Joining)
        calls.hold("room-a", "http://node", "Ada", call)
        calls.screenLeft(call)
        assertFalse(call.closed)
        assertSame(call, calls.active.value?.call)
    }

    @Test fun aCallNeverJoinedOrEndedIsLetGoWithItsScreen() {
        for (state in listOf(CallState.Idle, CallState.Left(LeaveReason.LEFT), CallState.Refused("call.full"), CallState.NotConnected)) {
            val calls = ActiveCalls<Fake>()
            val call = Fake(state)
            calls.hold("room-a", "http://node", "Ada", call)
            calls.screenLeft(call)
            assertTrue(call.closed, "$state: the call was kept after its screen was left")
            assertNull(calls.active.value, "$state: a bar would stay for a call that is not going on")
        }
    }

    @Test fun theBackgroundLeavesTheCallFromAnyScreen() {
        // A phone's rule (CIRISClient#584): a desktop window going to the background keeps the call.
        val calls = ActiveCalls<Fake>(leavesOnBackground = true)
        val call = Fake(inCall)
        calls.hold("room-a", "http://node", "Ada", call)
        calls.screenLeft(call) // the person is elsewhere in the app
        calls.backgrounded()
        assertEquals(listOf(LeaveReason.BACKGROUNDED), call.left, "the others are told it was the background")
        // And with the call gone, the bar goes once the app looks again.
        calls.endedAway(onItsScreen = false)
        assertTrue(call.closed)
        assertNull(calls.active.value)
    }

    @Test fun theBackgroundLeavesNothingThatIsNotInACall() {
        val calls = ActiveCalls<Fake>(leavesOnBackground = true)
        val call = Fake(CallState.Idle)
        calls.hold("room-a", "http://node", "Ada", call)
        calls.backgrounded()
        assertTrue(call.left.isEmpty())
    }

    @Test fun onlyAPhoneLeavesACallForTheBackground() {
        assertTrue(ActiveCalls.backgroundLeavesCall(ai.ciris.mobile.shared.platform.Platform.ANDROID))
        assertTrue(ActiveCalls.backgroundLeavesCall(ai.ciris.mobile.shared.platform.Platform.IOS))
        assertFalse(ActiveCalls.backgroundLeavesCall(ai.ciris.mobile.shared.platform.Platform.DESKTOP))
    }

    @Test fun aCallInAnotherRoomAsksFirstAndLeavesNothingUntilAnswered() {
        val calls = ActiveCalls<Fake>()
        val call = Fake(inCall)
        calls.hold("room-a", "http://node", "Ada", call)
        assertTrue(calls.needsConfirm("room-b"), "a call in another room went ahead without asking")
        assertFalse(calls.needsConfirm("room-a"), "the room's own call is the same call, nothing to ask")
        assertTrue(call.left.isEmpty() && !call.closed, "asking left the call")
        // The person said yes: the first call is left, and the second one starts.
        calls.leave()
        assertEquals(listOf(LeaveReason.LEFT), call.left)
        assertTrue(call.closed)
        assertFalse(calls.needsConfirm("room-b"))
    }

    @Test fun nothingToAskWhenTheCallIsOver() {
        val calls = ActiveCalls<Fake>()
        val call = Fake(CallState.Left(LeaveReason.REMOVED))
        calls.hold("room-a", "http://node", "Ada", call)
        assertFalse(calls.needsConfirm("room-b"))
        assertNull(calls.inCallRoom())
    }

    @Test fun theBarsLeaveLeavesAndTheBarGoes() {
        val calls = ActiveCalls<Fake>()
        val call = Fake(inCall)
        calls.hold("room-a", "http://node", "Ada", call)
        calls.screenLeft(call)
        calls.leave()
        assertEquals(listOf(LeaveReason.LEFT), call.left)
        assertTrue(call.closed)
        assertNull(calls.active.value)
    }

    /** The person is on another page when the node's no, or no answer, comes: the app has to know which call it was about. */
    @Test fun theCallThatWasLeftStaysKnownUntilItIsPutAwayOrTheNextCall() {
        val calls = ActiveCalls<Fake>()
        val call = Fake(inCall)
        assertNull(calls.lastLeft.value)
        calls.hold("room-a", "http://node", "Ada", call)
        assertNull(calls.lastLeft.value, "a call that goes on was not left")
        calls.leave()
        assertSame(call, calls.lastLeft.value)
        calls.leftSeen()
        assertNull(calls.lastLeft.value, "put away, and still said")

        calls.hold("room-a", "http://node", "Ada", Fake(inCall))
        calls.leave()
        calls.hold("room-b", "http://node", "Bea", Fake(CallState.Idle))
        assertNull(calls.lastLeft.value, "the next call's page says nothing of the last one")
    }

    /** What the person did not do is not theirs to be told about: a call let go because the node changed, or that ended by itself. */
    @Test fun aCallThePersonDidNotLeaveIsNotTheOneTheyLeft() {
        val calls = ActiveCalls<Fake>()
        calls.hold("room-a", "http://node", "Ada", Fake(inCall))
        calls.nodeChanged("http://other")
        assertNull(calls.lastLeft.value)
    }

    @Test fun aWindowOutOfSightSaysSoToTheCallAndOnAPhoneLeavesIt() {
        for (phone in listOf(false, true)) {
            val calls = ActiveCalls<Fake>(leavesOnBackground = phone)
            val call = Fake(inCall)
            calls.inSight(false) // no call: nothing to tell
            calls.hold("room-a", "http://node", "Ada", call)
            calls.inSight(false)
            assertTrue(call.windowHidden, "phone=$phone: a hidden window went on decoding pictures")
            assertEquals(if (phone) listOf(LeaveReason.BACKGROUNDED) else emptyList(), call.left, "phone=$phone")
            calls.inSight(true)
            assertFalse(call.windowHidden, "phone=$phone: the window is back and no picture came")
        }
    }

    @Test fun aCallThatEndsWhileAwayIsLetGoButNotUnderItsOwnScreen() {
        val calls = ActiveCalls<Fake>()
        val call = Fake(inCall)
        calls.hold("room-a", "http://node", "Ada", call)
        call.flow.value = CallState.Left(LeaveReason.REMOVED)
        calls.endedAway(onItsScreen = true)
        assertFalse(call.closed, "the call screen says why the call ended; it is not taken from under it")
        calls.endedAway(onItsScreen = false)
        assertTrue(call.closed)
        assertNull(calls.active.value)
    }

    @Test fun aNewNodeLetsTheOldNodesCallGo() {
        val calls = ActiveCalls<Fake>()
        val call = Fake(inCall)
        calls.hold("room-a", "http://node", "Ada", call)
        calls.nodeChanged("http://node")
        assertFalse(call.closed)
        calls.nodeChanged("http://other")
        assertTrue(call.closed)
        assertNull(calls.callFor("room-a", "http://node"))
    }

    @Test fun holdingAnotherCallLetsTheFirstGo() {
        val calls = ActiveCalls<Fake>()
        val first = Fake(inCall)
        val second = Fake(CallState.Idle)
        calls.hold("room-a", "http://node", "Ada", first)
        calls.hold("room-b", "http://node", "Bo", second)
        assertTrue(first.closed)
        assertSame(second, calls.active.value?.call)
        // Holding the same call again (the screen recomposed) changes nothing.
        calls.hold("room-b", "http://node", "Bo", second)
        assertFalse(second.closed)
    }
}
