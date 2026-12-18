package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CSD-134 §2.5: a call that gives way to another call of the same room is a switch, not an
 * end. The node says `call_replaced {call_id, why}`, leaves its call and joins the other by
 * itself; the old socket then says `call_ended` and closes (CIRISServer 0.7.1 `call_ring.rs`
 * `give_way`; the order is pinned on two real nodes by `call_scenarios.py` `both_press_call`).
 * The session follows: the person stays in the call, on the other call's id and socket.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CallReplacedTest {

    private class FakeSocket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        val sent = mutableListOf<ByteArray>()
        var closed = false
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) { sent += bytes }
        override fun close() { closed = true; inbox.close() }
    }

    /** A node: the call it is in, the answer a join gets, and one socket per opening. */
    private class FakeNode : CallTransport {
        val sockets = mutableListOf<FakeSocket>()
        /** `joined.call_id` on `GET …/call`: the call this node is in, or null. */
        var nowIn: String? = "c1"
        val joins = mutableListOf<String>()
        var reads = 0
        var leaves = 0
        var refuseJoin: String? = null
        var socketFails = false
        override suspend fun join(room: String, video: Boolean): CallJoinAnswer {
            refuseJoin?.let { throw CallRefusal(it) }
            val call = nowIn ?: "c-new"
            joins += call
            return answer(call, stream = "s-${joins.size}", who = if (call == "c1") "rk-ada" else "rk-sam")
        }
        /** What each join said of relaying, in order: null leaves it to the node. */
        val relays = mutableListOf<Boolean?>()
        override suspend fun join(room: String, video: Boolean, relay: Boolean?): CallJoinAnswer {
            relays += relay
            return join(room, video)
        }
        override suspend fun joinedCall(room: String): String? { reads++; return nowIn }
        override suspend fun leave(room: String) { leaves++ }
        override suspend fun openFrames(room: String): CallSocket {
            if (socketFails) throw IllegalStateException("no socket")
            return FakeSocket().also { sockets += it }
        }
    }

    private companion object {
        fun answer(call: String, stream: String, who: String) = CallJoinAnswer(
            callId = call, streamId = stream, epoch = 0, frameBudgetBytes = 1200, serviceTier = null, attendees = emptyList(),
            inCall = InCallPeople(
                meNode = "node-me", mePerson = "rk-me",
                people = listOf(InCallPerson(who, listOf("node-$who"), connected = true)),
                roomKeyed = true,
            ),
        )
        const val READY = """{"type":"ready","frame_budget_bytes":1200,"fragmenting":true}"""
        const val REPLACED = """{"type":"call_replaced","call_id":"c2","why":"both_called"}"""
        const val HUNG_UP = """{"type":"call_ended","ended":"hung_up","reason_id":"call.end.hung_up"}"""
        const val ENDED_REPLACED = """{"type":"call_ended","ended":"replaced","reason_id":"call.end.replaced"}"""
        val FRAME = OutgoingFrame(CallFrames.CODEC_OPAQUE, Layer.BASE, byteArrayOf(1, 2, 3))
    }

    private fun TestScope.joined(): Pair<CallSession, FakeNode> {
        val n = FakeNode()
        val s = CallSession("r", n, backgroundScope)
        s.join(video = true); runCurrent()
        say(n, READY)
        assertTrue(assertIs<CallState.InCall>(s.state.value).ready)
        return s to n
    }

    private fun TestScope.say(n: FakeNode, json: String, socket: Int = n.sockets.lastIndex) {
        n.sockets[socket].inbox.trySend(CallSocketMessage.Text(json)); runCurrent()
    }

    private fun CallSession.call() = assertIs<CallState.InCall>(state.value)

    private fun TestScope.moved(s: CallSession, n: FakeNode) {
        say(n, REPLACED)
        say(n, HUNG_UP)
        n.sockets[0].inbox.trySend(CallSocketMessage.Closed("hung_up")); runCurrent()
        n.nowIn = "c2"
        advanceTimeBy(400); runCurrent()
        assertEquals("c2", s.call().callId)
    }

    @Test fun theJoinOfTheOtherCallSaysThePersonsRelayChoiceLikeTheFirstJoin() = runTest {
        // A phone whose owner chose to carry others' media, or chose not to: a join that says
        // nothing takes the node's default, which is neither person's choice.
        for (choice in listOf(true, false)) {
            val n = FakeNode()
            val s = CallSession("r", n, backgroundScope)
            s.join(video = true, relay = suspend { choice }); runCurrent()
            say(n, READY)
            moved(s, n)
            assertEquals(listOf<Boolean?>(choice, choice), n.relays, "the move's join says what the first join said")
        }
    }

    @Test fun theJoinOfTheOtherCallReadsTheChoiceAgainSoAChoiceMadeDuringTheCallIsTheOneSaid() = runTest {
        val n = FakeNode()
        val s = CallSession("r", n, backgroundScope)
        var choice: Boolean? = false
        var asked = 0
        s.join(video = true, relay = suspend { asked++; choice }); runCurrent()
        say(n, READY)
        choice = true
        moved(s, n)
        assertEquals(listOf<Boolean?>(false, true), n.relays)
        assertEquals(2, asked, "asked once per join, so what was last said belongs to the call it was said to")
    }

    @Test fun aJoinThatLeftRelayingToTheNodeLeavesItToTheNodeInTheOtherCallToo() = runTest {
        val (s, n) = joined()
        moved(s, n)
        assertEquals(listOf<Boolean?>(null, null), n.relays)
    }

    @Test fun aCallThatGivesWayIsNotOverTheSessionFollowsTheNodeToTheOtherCall() = runTest {
        val (s, n) = joined()
        // The order two 0.7.1 nodes gave: `call_replaced`, then `call_ended {hung_up}`, then the close.
        say(n, REPLACED)
        assertEquals("c1", s.call().callId, "the call named is where the node is going, not yet where it is")
        assertTrue(s.call().moving)
        say(n, HUNG_UP)
        n.sockets[0].inbox.trySend(CallSocketMessage.Closed("hung_up")); runCurrent()
        // Not the end of the call: the person stays on the call screen.
        assertTrue(s.call().moving, "the call_ended after call_replaced is the node leaving the old call")
        assertFalse(s.call().ready, "nothing is sent between the two calls")
        assertFalse(s.publish(FRAME))

        // The node is in no call for a moment (0.3 s on 0.7.1), then in the other one.
        n.nowIn = null
        advanceTimeBy(700); runCurrent()
        assertEquals(1, n.sockets.size, "no socket is opened, and no call asked for, while the node is in none")
        assertEquals(listOf("c1"), n.joins)
        n.nowIn = "c2"
        advanceTimeBy(400); runCurrent()

        val now = s.call()
        assertEquals("c2", now.callId)
        assertEquals("s-2", now.myStreamId, "this device's stream in the other call is a new one")
        assertFalse(now.moving)
        assertEquals(listOf("rk-sam"), CallSession.tilesFor(now).map { it.person }, "the other call's people, from its own answer")
        assertEquals(2, n.sockets.size, "the frames socket is opened again, at the same address")
        assertTrue(n.sockets[0].closed)
        assertEquals(0, n.leaves, "the node moved by itself: nothing is left")

        // And the call goes on, on the new socket.
        say(n, READY)
        assertTrue(s.call().ready)
        assertTrue(s.publish(FRAME))
        assertEquals(1, n.sockets[1].sent.size)
        say(n, """{"type":"leg_down","member":"rk-sam","node":"node-rk-sam","cause":"link_closed","up_for_ms":10}""")
        assertEquals(setOf("rk-sam"), CallSession.reconnectingPeople(s.call()), "the new socket is read like any call's")
    }

    @Test fun endedReplacedWithNoCallReplacedBeforeItIsTheSameMove() = runTest {
        // What a node after 0.7.1 says for the same thing: `ended: replaced`.
        val (s, n) = joined()
        n.nowIn = null
        say(n, ENDED_REPLACED)
        assertTrue(s.call().moving, "not the end of the call")
        n.nowIn = "c2"
        advanceTimeBy(400); runCurrent()
        assertEquals("c2", s.call().callId)
        assertEquals(2, n.sockets.size)
    }

    @Test fun callReplacedThenEndedReplacedIsOneMove() = runTest {
        val (s, n) = joined()
        n.nowIn = "c2"
        say(n, REPLACED)
        say(n, ENDED_REPLACED)
        advanceTimeBy(100); runCurrent()
        assertEquals("c2", s.call().callId)
        assertEquals(2, n.sockets.size, "one move, one new socket")
        assertEquals(listOf("c1", "c2"), n.joins)
    }

    @Test fun theSocketClosingWithNoCallEndedAfterCallReplacedIsTheSameMove() = runTest {
        val (s, n) = joined()
        n.nowIn = "c2"
        say(n, REPLACED)
        n.sockets[0].inbox.trySend(CallSocketMessage.Closed("hung_up")); runCurrent()
        advanceTimeBy(100); runCurrent()
        assertEquals("c2", s.call().callId)
    }

    @Test fun aWordForWhyThisClientDoesNotKnowChangesNothing() = runTest {
        val (s, n) = joined()
        n.nowIn = "c2"
        say(n, """{"type":"call_replaced","call_id":"c2","why":"a_word_from_later"}""")
        say(n, HUNG_UP)
        advanceTimeBy(100); runCurrent()
        assertEquals("c2", s.call().callId)
    }

    @Test fun noOtherCallWithinTheBoundEndsTheCallAndNeverHangs() = runTest {
        val (s, n) = joined()
        say(n, REPLACED)
        say(n, HUNG_UP)
        n.nowIn = null
        advanceTimeBy(CallSession.MOVE_READS * CallSession.MOVE_READ_EVERY_MS - 500); runCurrent()
        assertTrue(s.call().moving, "still looking, inside the bound")
        advanceTimeBy(1_000); runCurrent()
        // The ordinary ended state, with Rejoin: the person did not leave, the call was lost on the way.
        assertEquals(LeaveReason.LOST, assertIs<CallState.Left>(s.state.value).reason)
        assertEquals(1, n.sockets.size)
        val reads = n.reads
        advanceTimeBy(60_000); runCurrent()
        assertEquals(reads, n.reads, "the node is not asked again after the bound")
    }

    @Test fun theSameCallStillListedIsNotAnotherCall() = runTest {
        // The node still names the call that gave way: that is not the call to follow it to.
        val (s, n) = joined()
        say(n, REPLACED)
        say(n, HUNG_UP)
        advanceTimeBy(CallSession.MOVE_READS * CallSession.MOVE_READ_EVERY_MS + 500); runCurrent()
        assertIs<CallState.Left>(s.state.value)
        assertEquals(listOf("c1"), n.joins, "no join was asked: it would have opened a third call")
    }

    @Test fun aFramesSocketThatDoesNotOpenEndsTheCallAndLeavesTheNodesCall() = runTest {
        val (s, n) = joined()
        n.nowIn = "c2"
        n.socketFails = true
        say(n, REPLACED)
        say(n, HUNG_UP)
        advanceTimeBy(100); runCurrent()
        assertEquals(LeaveReason.LOST, assertIs<CallState.Left>(s.state.value).reason)
        assertEquals(1, n.leaves, "a call this device cannot hear is not one its node stays in")
    }

    @Test fun aJoinTheNodeRefusesEndsTheCall() = runTest {
        val (s, n) = joined()
        n.nowIn = "c2"
        say(n, REPLACED)
        n.refuseJoin = "call.full"
        say(n, HUNG_UP)
        advanceTimeBy(100); runCurrent()
        assertEquals(LeaveReason.LOST, assertIs<CallState.Left>(s.state.value).reason)
        assertEquals(1, n.sockets.size)
    }

    @Test fun leavingWhileTheCallMovesLeaves() = runTest {
        val (s, n) = joined()
        say(n, REPLACED)
        say(n, HUNG_UP)
        n.nowIn = null
        advanceTimeBy(600); runCurrent()
        s.leave(); runCurrent()
        assertEquals(LeaveReason.LEFT, assertIs<CallState.Left>(s.state.value).reason)
        assertEquals(1, n.leaves, "whichever call the node is in by now is left")
        n.nowIn = "c2"
        advanceTimeBy(20_000); runCurrent()
        assertIs<CallState.Left>(s.state.value)
        assertEquals(1, n.sockets.size, "a move the person left is not finished behind them")
    }

    @Test fun anotherEndAfterCallReplacedIsThatEnd() = runTest {
        // Taken out of the room while the call was giving way: that is what the person is told.
        val (s, n) = joined()
        n.nowIn = "c2"
        say(n, REPLACED)
        say(n, """{"type":"call_ended","ended":"revoked","reason_id":"call.end.revoked"}""")
        advanceTimeBy(20_000); runCurrent()
        assertEquals(LeaveReason.REMOVED, assertIs<CallState.Left>(s.state.value).reason)
        assertEquals(1, n.sockets.size)
    }

    @Test fun aCallThatDoesNotEndAfterCallReplacedIsStillTheCall() = runTest {
        val (s, n) = joined()
        say(n, REPLACED)
        advanceTimeBy(CallSession.MOVE_BOUND_MS + 500); runCurrent()
        val call = s.call()
        assertEquals("c1", call.callId)
        assertFalse(call.moving)
        assertTrue(call.ready, "a working call is left as it is")
        assertTrue(s.publish(FRAME))
        // And an ordinary end is an ordinary end again.
        say(n, HUNG_UP)
        assertEquals(LeaveReason.LEFT, assertIs<CallState.Left>(s.state.value).reason)
    }

    @Test fun hungUpWithNoCallReplacedIsStillTheEndOfTheCall() = runTest {
        val (s, n) = joined()
        n.nowIn = "c2"
        say(n, HUNG_UP)
        advanceTimeBy(20_000); runCurrent()
        assertEquals(LeaveReason.LEFT, assertIs<CallState.Left>(s.state.value).reason)
        assertEquals(1, n.sockets.size)
    }

    @Test fun callReplacedIsReadWithItsCallAndWhy() {
        val e = assertIs<CallEvent.CallReplaced>(CallEvent.parse("""{"type":"call_replaced","call_id":"c2","why":"live_call"}"""))
        assertEquals("c2", e.callId)
        assertEquals("live_call", e.why)
        assertNull(assertIs<CallEvent.CallReplaced>(CallEvent.parse("""{"type":"call_replaced","call_id":"c2"}""")).why)
        // With no call named there is nothing to follow: skipped as unknown, the call is left alone.
        assertNull(CallEvent.parse("""{"type":"call_replaced","why":"rung"}"""))
    }

    // ── the share, which is its own stream and socket ─────────────────────────

    private class ShareNode : CallTransport {
        val sockets = mutableListOf<FakeSocket>()
        var starts = 0
        var stops = 0
        override suspend fun join(room: String, video: Boolean): CallJoinAnswer = answer("c1", "s-1", "rk-ada")
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String): CallSocket = FakeSocket()
        override suspend fun startShare(room: String) = CallShareAnswer("share-${++starts}", 1200)
        override suspend fun openShareFrames(room: String): CallSocket = FakeSocket().also { sockets += it }
        override suspend fun stopShare(room: String) { stops++ }
    }

    @Test fun aShareIsStartedAgainInTheOtherCallThoughItsOldSocketStayedOpen() = runTest {
        // What a 0.7.1 node does: the share's socket is left open, on a call the node has left.
        val n = ShareNode()
        val share = CallShare("r", n, backgroundScope, moving = { true })
        share.start(); runCurrent()
        assertEquals("share-1", assertIs<CallShare.State.Sharing>(share.state.value).streamId)
        share.afterMove(moved = true); runCurrent()
        assertEquals("share-2", assertIs<CallShare.State.Sharing>(share.state.value).streamId, "a new stream in the other call")
        assertTrue(n.sockets[0].closed, "nothing more is sent to the call that gave way")
        assertTrue(share.publish(FRAME))
        assertEquals(1, n.sockets[1].sent.size)
        assertEquals(0, n.stops, "the person did not stop sharing, and the node is not told they did")
    }

    @Test fun aShareWhoseSocketClosesWhileTheCallMovesIsHeldAndStartsAgainInTheOtherCall() = runTest {
        val n = ShareNode()
        val share = CallShare("r", n, backgroundScope, moving = { true })
        share.start(); runCurrent()
        n.sockets[0].inbox.trySend(CallSocketMessage.Closed("hung_up")); runCurrent()
        // Still sharing as far as the person is concerned; nothing goes out meanwhile.
        assertIs<CallShare.State.Sharing>(share.state.value)
        assertFalse(share.publish(FRAME))
        share.afterMove(moved = true); runCurrent()
        assertEquals("share-2", assertIs<CallShare.State.Sharing>(share.state.value).streamId)
        assertTrue(share.publish(FRAME))
        assertEquals(1, n.sockets[1].sent.size)
    }

    @Test fun aShareIsLeftAloneWhenTheCallDidNotMoveAfterAll() = runTest {
        val n = ShareNode()
        val share = CallShare("r", n, backgroundScope, moving = { true })
        share.start(); runCurrent()
        share.afterMove(moved = false); runCurrent()
        assertEquals("share-1", assertIs<CallShare.State.Sharing>(share.state.value).streamId)
        assertEquals(1, n.starts)
        assertTrue(share.publish(FRAME))
        // But one whose socket did close, in a call that then stayed, has stopped.
        n.sockets[0].inbox.trySend(CallSocketMessage.Closed("hung_up")); runCurrent()
        assertIs<CallShare.State.Sharing>(share.state.value)
        share.afterMove(moved = false); runCurrent()
        assertIs<CallShare.State.Stopped>(share.state.value)
    }

    @Test fun aShareWhoseSocketClosesOutsideAMoveStops() = runTest {
        val n = ShareNode()
        val share = CallShare("r", n, backgroundScope)
        share.start(); runCurrent()
        n.sockets[0].inbox.trySend(CallSocketMessage.Closed("hung_up")); runCurrent()
        assertIs<CallShare.State.Stopped>(share.state.value)
        share.afterMove(moved = true); runCurrent()
        assertEquals(1, n.starts, "a stopped share is not started again")
    }

    @Test fun aHeldShareThePersonStopsIsNotStartedAgainAndAsksTheNodeNothing() = runTest {
        val n = ShareNode()
        val share = CallShare("r", n, backgroundScope, moving = { true })
        share.start(); runCurrent()
        n.sockets[0].inbox.trySend(CallSocketMessage.Closed("hung_up")); runCurrent()
        share.stop(); runCurrent()
        assertIs<CallShare.State.Stopped>(share.state.value)
        assertEquals(0, n.stops, "the call the share was in is gone: there is no share on the node to stop")
        assertFalse(share.stopUnconfirmed.value)
        share.afterMove(moved = true); runCurrent()
        assertEquals(1, n.starts)
    }
}
