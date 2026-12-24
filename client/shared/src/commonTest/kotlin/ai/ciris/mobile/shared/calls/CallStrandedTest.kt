package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * CSD-134 §2.4: "This device can't reach the others in this call", with Rejoin under it, from
 * the node's `stranded` (CIRISClient#633). The node says it once, when it has had people to
 * reach and a link to none of them for five seconds, and nothing on the socket takes it back
 * but the next link. The screen draws the line and the button from one value,
 * [CallState.InCall.stranded], so each test reads that.
 *
 * Until this, the line was drawn at every `stranded` and never taken back: a join that took
 * more than five seconds to be let in left it over a working call, and both people pressed
 * Rejoin.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CallStrandedTest {

    private class FakeSocket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) = Unit
        override fun close() { inbox.close() }
    }

    private class FakeTransport(val answer: CallJoinAnswer) : CallTransport {
        /** One per opening of the frames socket; [socket] is the one in use. */
        val sockets = mutableListOf(FakeSocket())
        val socket get() = sockets.last()
        private var opens = 0
        override suspend fun join(room: String, video: Boolean): CallJoinAnswer = answer
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String): CallSocket {
            if (opens++ > 0) sockets += FakeSocket()
            return socket
        }
    }

    /** Ada (room key `rk-ada`) is in the call from `node-a`; [legs] are the links already up when the join answers. */
    private fun answer(legs: Set<String> = emptySet()) = CallJoinAnswer(
        callId = "c1", streamId = "s-me", epoch = 0, frameBudgetBytes = 1200, serviceTier = null, attendees = emptyList(),
        inCall = InCallPeople(
            meNode = "node-me", mePerson = "rk-me",
            people = listOf(InCallPerson("rk-ada", listOf("node-a"), connected = true)),
            roomKeyed = true,
        ),
        legs = legs,
    )

    private fun TestScope.joined(a: CallJoinAnswer = answer()): Pair<CallSession, FakeTransport> {
        val t = FakeTransport(a)
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        assertIs<CallState.InCall>(s.state.value)
        return s to t
    }

    private fun TestScope.say(t: FakeTransport, json: String) {
        t.socket.inbox.trySend(CallSocketMessage.Text(json)); runCurrent()
    }

    private fun CallSession.call() = state.value as CallState.InCall

    private companion object {
        /** All the node sends (CIRISServer v0.7.6): the type and nothing else. */
        const val STRANDED = """{"type":"stranded"}"""
        const val STRANDED_OVER = """{"type":"stranded_over"}"""
        const val LEG_UP = """{"type":"leg_up","member":"rk-ada","node":"node-a","path":"direct","opened_ms":40}"""
        const val LEG_DOWN = """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":61000}"""
        const val WAITING = """{"type":"call_waiting","cause":"call_waiting_to_be_let_in"}"""
        const val STARTED = """{"type":"call_started"}"""
    }

    @Test fun aStrandedWithNoLinkUpAndNothingWaitedForIsDrawn() = runTest {
        val (s, t) = joined()
        assertFalse(s.call().stranded)
        say(t, STRANDED)
        assertTrue(s.call().stranded)
    }

    /** The field call: the line stayed over a working call, with Rejoin under it. */
    @Test fun theNextLinkUpTakesTheLineAndItsRejoinBack() = runTest {
        val (s, t) = joined()
        say(t, STRANDED)
        assertTrue(s.call().stranded)
        say(t, LEG_UP)
        assertFalse(s.call().stranded, "a link is up: this device reaches them")
        assertFalse(s.call().strandedSaid, "and nothing is kept of it")
        // The same link closing later is "Reconnecting" for that person, not this line again:
        // the node says `stranded` anew if nobody is reached for another five seconds.
        say(t, LEG_DOWN)
        assertFalse(s.call().stranded)
        assertEquals(setOf("rk-ada"), CallSession.reconnectingPeople(s.call()))
    }

    /**
     * A device that is not in the call's group yet has no link to expect. The `stranded` is
     * kept, not drawn; once the device is let in and still has no link, the line appears.
     */
    @Test fun aStrandedWhileWaitingToBeLetInDrawsNothingAndDrawsOnceLetInWithNoLink() = runTest {
        val (s, t) = joined()
        say(t, WAITING)
        say(t, STRANDED)
        assertFalse(s.call().stranded, "not drawn while waiting to be let in")
        assertTrue(s.call().strandedSaid, "kept")
        say(t, STARTED)
        assertTrue(s.call().stranded, "let in, and still no link: the line appears")
        say(t, LEG_UP)
        assertFalse(s.call().stranded)
    }

    /** The field call's order: `stranded` while waiting, the link up, then let in. Nothing is drawn at any point. */
    @Test fun aLinkThatComesUpWhileWaitingForgetsTheKeptStranded() = runTest {
        val (s, t) = joined()
        say(t, WAITING)
        say(t, STRANDED)
        say(t, LEG_UP)
        assertFalse(s.call().strandedSaid, "the kept one is forgotten")
        say(t, STARTED)
        assertFalse(s.call().stranded)
    }

    /** A node that takes it back itself (0.7.7: pending, CIRISServer) needs no new client. */
    @Test fun strandedOverTakesItBack() = runTest {
        assertEquals(CallEvent.StrandedOver, CallEvent.parse(STRANDED_OVER))
        val (s, t) = joined()
        say(t, STRANDED)
        assertTrue(s.call().stranded)
        say(t, STRANDED_OVER)
        assertFalse(s.call().stranded)
        assertFalse(s.call().strandedSaid)
        // With nothing held it changes nothing.
        say(t, STRANDED_OVER)
        assertFalse(s.call().stranded)
    }

    /**
     * By the node's rule a link that comes up ends the spell, so a `stranded` read while one is
     * up is already over: it is not drawn, and not kept for when that link closes.
     */
    @Test fun aStrandedWithALinkAlreadyUpDrawsNothing() = runTest {
        val (s, t) = joined(answer(legs = setOf("node-a")))
        say(t, STRANDED)
        assertFalse(s.call().stranded)
        assertFalse(s.call().strandedSaid, "not kept either: that link closing later is not this line")
        say(t, LEG_DOWN)
        assertFalse(s.call().stranded)

        // The same with the link said by `leg_up` and not by the join answer.
        val (s2, t2) = joined()
        say(t2, LEG_UP)
        say(t2, STRANDED)
        assertFalse(s2.call().stranded)
    }

    /** A link whose path changed is a link that is up, and can be all that arrives of an up (§2.4). */
    @Test fun aLinkWhosePathChangedTakesItBack() = runTest {
        val (s, t) = joined()
        say(t, STRANDED)
        say(t, """{"type":"leg_path_changed","node":"node-a","from":"forwarded","to":"direct"}""")
        assertFalse(s.call().stranded)
    }

    /** Someone's sound or picture reaching this device is this device reaching them. */
    @Test fun mediaArrivingTakesItBack() = runTest {
        val (s, t) = joined()
        say(t, STRANDED)
        assertTrue(s.call().stranded)
        val frame = CallFrames.encode(ReceivedFrame(CallFrames.CODEC_OPAQUE, Layer.BASE, "rk-ada", ByteArray(32) { 1 }, 1uL, 1uL, byteArrayOf(0x78)))
        t.socket.inbox.trySend(CallSocketMessage.Binary(frame)); runCurrent()
        assertFalse(s.call().stranded)
        assertFalse(s.call().strandedSaid)
    }

    /**
     * A device that joined is not a link: the node says a link is up with `leg_up`. Someone who
     * joined and cannot be reached is the case this line is for, so it must still be drawn.
     */
    @Test fun aDeviceThatJoinedWithNoLinkSaidIsNotALinkUp() = runTest {
        val (s, t) = joined(
            CallJoinAnswer(
                callId = "c1", streamId = "s-me", epoch = 0, frameBudgetBytes = 1200, serviceTier = null, attendees = emptyList(),
                inCall = InCallPeople(meNode = "node-me", mePerson = "rk-me", people = emptyList(), roomKeyed = true),
            ),
        )
        say(t, """{"type":"attendee_joined","member":"rk-ben","node":"node-b"}""")
        assertTrue("node-b" in s.call().linked, "counted, for who reads Reconnecting")
        assertTrue(s.call().legsUp.isEmpty(), "and not a link the node said is up")
        say(t, STRANDED)
        assertTrue(s.call().stranded)
        say(t, """{"type":"leg_up","member":"rk-ben","node":"node-b","path":"forwarded","opened_ms":900}""")
        assertEquals(setOf("node-b"), s.call().legsUp)
        assertFalse(s.call().stranded)
    }

    /**
     * The node's own meaning is "has people to reach": with nobody else in the call there is
     * nobody to reach. When the last other person leaves, the `stranded` is forgotten, like the
     * other ways it ends, so it does not come back when someone joins later; the node says it
     * again after five seconds if it is so.
     */
    @Test fun theLastOtherPersonLeavingForgetsItAndSomeoneJoiningLaterDoesNotBringItBack() = runTest {
        val (s, t) = joined()
        say(t, STRANDED)
        assertTrue(s.call().stranded)
        say(t, """{"type":"attendee_left","member":"rk-ada","node":"node-a","left":"left"}""")
        assertTrue(CallSession.tilesFor(s.call()).isEmpty(), "nobody else is in the call")
        assertFalse(s.call().stranded, "the line and its Rejoin are gone: there is nobody to reach")
        say(t, """{"type":"attendee_joined","member":"rk-ben","node":"node-b"}""")
        assertEquals(1, CallSession.tilesFor(s.call()).size)
        assertFalse(s.call().stranded, "someone joining does not bring it back")
    }

    /** While someone else is still in the call, one person leaving ends nothing. */
    @Test fun onePersonLeavingWhileAnotherStaysKeepsIt() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"attendee_joined","member":"rk-ben","node":"node-b"}""")
        say(t, STRANDED)
        assertTrue(s.call().stranded)
        say(t, """{"type":"attendee_left","member":"rk-ada","node":"node-a","left":"left"}""")
        assertEquals(1, CallSession.tilesFor(s.call()).size)
        assertTrue(s.call().stranded)
    }

    /** A link to this device's own node says nothing of the others. */
    @Test fun aLinkToThisDevicesOwnNodeTakesNothingBack() = runTest {
        val (s, t) = joined()
        say(t, STRANDED)
        say(t, """{"type":"leg_up","node":"node-me","path":"direct"}""")
        assertTrue(s.call().stranded)
    }

    /** An older edge sent `epoch` and `reason` with it. They are read past, and the event is still taken. */
    @Test fun anOlderNodesStrandedWithItsExtraMembersIsStillTaken() = runTest {
        assertEquals(CallEvent.Stranded, CallEvent.parse("""{"type":"stranded","epoch":2,"reason":"the room's epoch could not be followed"}"""))
        assertEquals(CallEvent.Stranded, CallEvent.parse(STRANDED))
        val (s, t) = joined()
        say(t, """{"type":"stranded","epoch":2,"reason":"the room's epoch could not be followed"}""")
        assertTrue(s.call().stranded)
    }

    /** Rejoin is a new call on this device: nothing of the line is carried into it. */
    @Test fun aRejoinStartsWithNothingKept() = runTest {
        val (s, t) = joined()
        say(t, STRANDED)
        assertTrue(s.call().stranded)
        s.leave(); s.join(video = false); runCurrent()
        assertFalse(assertIs<CallState.InCall>(s.state.value).stranded)
        assertFalse(s.call().strandedSaid)
        assertEquals(2, t.sockets.size)
    }
}
