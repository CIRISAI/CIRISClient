package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Out of a call, and never quite into one (CSD-134 §2.3): each leave reaches the node once, a leave it did not confirm is
 * said, and a join that got no answer is not read as the node saying no.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CallLeavingTest {

    private class Socket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        var closed = false
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) = Unit
        override fun close() { closed = true; inbox.close() }
    }

    /** A node that answers each call when the test says so. */
    private class Node : CallTransport {
        val asked = mutableListOf<String>()
        var joinGate: CompletableDeferred<Unit>? = null
        var joinFails: Exception? = null
        var framesFail = false
        var leaveGate: CompletableDeferred<Unit>? = null
        var leaveFails: Exception? = null
        val sockets = mutableListOf<Socket>()
        override suspend fun join(room: String, video: Boolean): CallJoinAnswer {
            asked += "join"
            joinGate?.await()
            joinFails?.let { throw it }
            return CallJoinAnswer("c1", "s-me", 1, 244, "full", listOf("alice"))
        }
        override suspend fun leave(room: String) {
            asked += "leave"
            leaveGate?.await()
            leaveFails?.let { throw it }
        }
        override suspend fun openFrames(room: String): CallSocket {
            asked += "frames"
            if (framesFail) throw RuntimeException("404")
            return Socket().also { sockets += it }
        }
    }

    // ── a join with no answer ──

    @Test fun aJoinWithNoAnswerSaysTheCallDidNotStartAndTakesItselfBack() = runTest {
        val node = Node().apply { joinFails = RuntimeException("timeout") }
        val s = CallSession("r", node, backgroundScope)
        s.join(video = false); runCurrent()
        assertEquals(CallState.NotConnected, s.state.value, "no answer was read as a refusal, or as a call still on its way")
        assertEquals(listOf("join", "leave"), node.asked, "the node may have joined: it is told that this device is not in the call")
        assertFalse(s.leaveUnconfirmed.value, "nobody left: the page says the call couldn't start")
    }

    @Test fun aFramesSocketThatDoesNotOpenIsNoRefusalEither() = runTest {
        val node = Node().apply { framesFail = true }
        val s = CallSession("r", node, backgroundScope)
        s.join(video = false); runCurrent()
        assertEquals(CallState.NotConnected, s.state.value)
        assertEquals(listOf("join", "frames", "leave"), node.asked)
    }

    @Test fun aRefusedJoinIsStillARefusalAndIsNotTakenBack() = runTest {
        val node = Node().apply { joinFails = CallRefusal("call.anonymous_mode") }
        val s = CallSession("r", node, backgroundScope)
        s.join(video = false); runCurrent()
        assertEquals(CallState.Refused("call.anonymous_mode"), s.state.value)
        assertEquals(listOf("join"), node.asked, "this device is in no call: there is nothing to leave")
    }

    /** Call again, pressed at once: the new join waits for the word about the old one, or that word would end the new call. */
    @Test fun callAgainWaitsForTheLeaveOfTheCallThatDidNotStart() = runTest {
        val node = Node().apply { joinFails = RuntimeException("timeout"); leaveGate = CompletableDeferred() }
        val s = CallSession("r", node, backgroundScope)
        s.join(video = false); runCurrent()
        node.joinFails = null
        s.join(video = false); runCurrent()
        assertEquals(listOf("join", "leave"), node.asked, "the second join raced the first one's leave")
        node.leaveGate!!.complete(Unit); runCurrent()
        assertEquals(listOf("join", "leave", "join", "frames"), node.asked)
        assertIs<CallState.InCall>(s.state.value)
    }

    // ── leaving on the way in ──

    @Test fun leavingWhileTheNodeIsAskedTakesTheJoinBackOnceItIsAnswered() = runTest {
        val node = Node().apply { joinGate = CompletableDeferred() }
        val s = CallSession("r", node, backgroundScope)
        s.join(video = true); runCurrent()
        s.leave(); runCurrent()
        assertEquals(CallState.Left(LeaveReason.LEFT), s.state.value)
        node.joinGate!!.complete(Unit); runCurrent()
        assertEquals(CallState.Left(LeaveReason.LEFT), s.state.value, "the answer put the person back into a call they left")
        assertEquals(listOf("join", "leave"), node.asked, "nobody is rung by a call nobody is in: no frames socket, one leave")
    }

    @Test fun leavingBeforeAnythingWasAskedAsksNothing() = runTest {
        val node = Node()
        val s = CallSession("r", node, backgroundScope)
        s.leave(); runCurrent()
        assertEquals(emptyList(), node.asked)
    }

    // ── leaving ──

    @Test fun aLeaveIsSentOnceHoweverOftenItIsSaid() = runTest {
        val node = Node()
        val s = CallSession("r", node, backgroundScope)
        s.join(video = false); runCurrent()
        s.leave(); s.leave(); runCurrent()
        s.leave(LeaveReason.BACKGROUNDED); runCurrent()
        assertEquals(1, node.asked.count { it == "leave" }, "${node.asked}")
        assertEquals(CallState.Left(LeaveReason.LEFT), s.state.value, "the first reason is the reason")
        assertTrue(node.sockets.single().closed)
    }

    /** A no is not a yes: both ways this device is out, and what the node holds is not known (CSD-134 `leave`, on_refused and on_fail). */
    @Test fun aLeaveRefusedOrNotAnsweredIsSaidAndTheCallIsReadAgain() = runTest {
        for (why in listOf(CallRefusal("call.not_owner"), RuntimeException("timeout"))) {
            val node = Node()
            var reread = 0
            val s = CallSession("r", node, backgroundScope, rereadAfterLeave = { reread++ })
            s.join(video = false); runCurrent()
            node.leaveFails = why
            s.leave(); runCurrent()
            assertTrue(s.leaveUnconfirmed.value, "$why: nothing says that the node did not confirm")
            assertEquals(1, reread, "$why")
            assertEquals(1, node.asked.count { it == "leave" }, "$why: a leave is never sent again by itself")
            // Closing the page says leave again: what was not confirmed is not forgotten.
            s.leave(); runCurrent()
            assertTrue(s.leaveUnconfirmed.value, "$why: the second word took the line away")
        }
    }

    @Test fun aLeaveTheNodeConfirmedReadsNothingAgain() = runTest {
        var reread = 0
        val s = CallSession("r", Node(), backgroundScope, rereadAfterLeave = { reread++ })
        s.join(video = false); runCurrent()
        s.leave(); runCurrent()
        assertFalse(s.leaveUnconfirmed.value)
        assertEquals(0, reread)
    }

    /** Whoever closes the call waits for this before it stops the call's work, or the leave is lost on its way. */
    @Test fun leaveToldWaitsForTheNode() = runTest {
        val node = Node().apply { leaveGate = CompletableDeferred() }
        val s = CallSession("r", node, backgroundScope)
        s.join(video = false); runCurrent()
        s.leave()
        var told = false
        backgroundScope.launch { s.leaveTold(); told = true }
        runCurrent()
        assertFalse(told, "the node has not answered yet")
        node.leaveGate!!.complete(Unit); runCurrent()
        assertTrue(told)
    }
}
