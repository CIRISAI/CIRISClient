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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CSD-134 §2.4: "Reconnecting" while the link to someone in the call is down, from the
 * node's leg frames (CIRISClient#500; CIRISServer v0.7.1 `src/call_routes.rs:1247-1270`).
 * One test per row of the card's table.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CallReconnectingTest {

    private class FakeSocket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) = Unit
        override fun close() { inbox.close() }
    }

    private class FakeTransport(val answer: CallJoinAnswer) : CallTransport {
        val socket = FakeSocket()
        override suspend fun join(room: String, video: Boolean): CallJoinAnswer = answer
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String): CallSocket = socket
    }

    /** A 0.7.1 join answer: Ada (room key `rk-ada`) is in the call from `node-a`, already linked. */
    private fun answer(vararg nodes: String = arrayOf("node-a"), legs: Set<String> = nodes.toSet()) = CallJoinAnswer(
        callId = "c1", streamId = "s-me", epoch = 0, frameBudgetBytes = 1200, serviceTier = null, attendees = emptyList(),
        inCall = InCallPeople(
            meNode = "node-me", mePerson = "rk-me",
            people = listOf(InCallPerson("rk-ada", nodes.toList(), connected = true)),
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
    private fun CallSession.reconnecting() = CallSession.reconnectingPeople(call())

    @Test fun aLinkThatClosesSaysReconnectingForThatPersonOnly() = runTest {
        val (s, t) = joined()
        assertEquals(emptySet(), s.reconnecting())
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":61000}""")
        assertEquals(setOf("rk-ada"), s.reconnecting())
        // Still in the call: the tile is theirs, and nobody is said to have left.
        assertEquals(listOf("rk-ada"), CallSession.tilesFor(s.call()).map { it.person })
        assertTrue(s.call().departed.isEmpty())
    }

    @Test fun theNextLegUpForThatNodeClearsIt() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":61000}""")
        // A leg up for ANOTHER node is not this link back.
        say(t, """{"type":"leg_up","member":"rk-sam","node":"node-s","path":"direct","opened_ms":40}""")
        assertEquals(setOf("rk-ada"), s.reconnecting())
        say(t, """{"type":"leg_up","member":"rk-ada","node":"node-a","path":"forwarded","opened_ms":900}""")
        assertEquals(emptySet(), s.reconnecting())
    }

    @Test fun aPathChangeForThatNodeClearsItToo() = runTest {
        // The node queues a node's leg events under one key, so a path change can replace an unread up.
        val (s, t) = joined()
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10}""")
        say(t, """{"type":"leg_path_changed","member":"rk-ada","node":"node-a","from":"forwarded","to":"direct"}""")
        assertEquals(emptySet(), s.reconnecting())
    }

    @Test fun aReplacedLinkSaysNothing() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"replaced","up_for_ms":5000}""")
        assertEquals(emptySet(), s.reconnecting())
    }

    @Test fun rosterDroppedAndCallEndedAreNotAReconnect() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"roster_dropped","up_for_ms":5000}""")
        assertEquals(emptySet(), s.reconnecting())
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"call_ended","up_for_ms":5000}""")
        assertEquals(emptySet(), s.reconnecting())
    }

    @Test fun whenTheyLeaveTheLineGoesWithThem() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10}""")
        say(t, """{"type":"attendee_left","member":"rk-ada","node":"node-a","left":"lost"}""")
        assertEquals(emptySet(), s.reconnecting())
        assertEquals(LeaveReason.LOST, s.call().departed["rk-ada"])
    }

    /** The frames two 0.7.1 nodes sent when one was frozen for 50 s and woken (2026-12-17), in their order. */
    @Test fun aLongDropIsLostAndTheLinkComingBackBringsThemBack() = runTest {
        val (s, t) = joined()
        val person = """"member":"rk-ada","node":"node-a","person":"fed-ada""""
        say(t, """{"type":"leg_down",$person,"cause":"link_closed","up_for_ms":17971}""")
        say(t, """{"type":"in_call","me":{"node":"node-me","room_key":"rk-me"},"people":[{"room_key":"rk-ada","person":"fed-ada","nodes":["node-a"],"connected":false}]}""")
        assertEquals(setOf("rk-ada"), s.reconnecting())
        // 5 s later the node gives up on them.
        say(t, """{"type":"attendee_left",$person,"left":"lost"}""")
        say(t, """{"type":"stranded"}""")
        assertEquals(emptySet(), s.reconnecting())
        assertEquals(LeaveReason.LOST, s.call().departed["rk-ada"])
        assertEquals(emptyList(), CallSession.tilesFor(s.call()))
        // The link returns. The node sends no `attendee_joined`: the leg and the list are all it says.
        say(t, """{"type":"leg_up",$person,"path":"neighbour","opened_ms":6636}""")
        assertEquals(LeaveReason.LOST, s.call().departed["rk-ada"], "not back until the node lists them as connected")
        say(t, """{"type":"in_call","me":{"node":"node-me","room_key":"rk-me"},"people":[{"room_key":"rk-ada","person":"fed-ada","nodes":["node-a"],"connected":true}]}""")
        assertTrue(s.call().departed.isEmpty())
        assertEquals(listOf("rk-ada"), CallSession.tilesFor(s.call()).map { it.person })
        assertEquals(emptySet(), s.reconnecting())
    }

    @Test fun someoneWhoChoseToLeaveIsNotBroughtBackByALink() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"attendee_left","member":"rk-ada","node":"node-a","left":"left"}""")
        say(t, """{"type":"leg_up","member":"rk-ada","node":"node-a","path":"direct","opened_ms":3}""")
        say(t, """{"type":"in_call","me":{"node":"node-me","room_key":"rk-me"},"people":[{"room_key":"rk-ada","nodes":["node-a"],"connected":true}]}""")
        assertEquals(LeaveReason.LEFT, s.call().departed["rk-ada"])
    }

    @Test fun memberLinkedTrueMeansAnotherOfTheirDevicesIsStillThere() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10,"member_linked":true}""")
        assertEquals(emptySet(), s.reconnecting())
        // False is the plain case: nothing else of theirs is linked.
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10,"member_linked":false}""")
        assertEquals(setOf("rk-ada"), s.reconnecting())
    }

    @Test fun memberLinkedFalseIsTheNodesWordOverWhatThisDeviceWasToldEarlier() = runTest {
        // The join answer listed two linked nodes of hers; the node now says none of her devices is linked.
        val (s, t) = joined(answer("node-a", "node-a2"))
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10,"member_linked":false}""")
        assertEquals(setOf("rk-ada"), s.reconnecting())
    }

    @Test fun aSecondDeviceStillLinkedIsNotReconnectingOnANodeThatSendsNoMemberLinked() = runTest {
        // Ada is in the call from two devices. One drops; the other is linked (the join answer's `legs`).
        val (s, t) = joined(answer("node-a", "node-a2"))
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10}""")
        assertEquals(emptySet(), s.reconnecting())
        // The second drops too: now nothing of hers is linked.
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a2","cause":"link_closed","up_for_ms":10}""")
        assertEquals(setOf("rk-ada"), s.reconnecting())
        // Either one back is her back.
        say(t, """{"type":"leg_up","member":"rk-ada","node":"node-a2","path":"direct","opened_ms":30}""")
        assertEquals(emptySet(), s.reconnecting())
    }

    @Test fun anUnknownCauseLeavesAWorkingCallAlone() = runTest {
        val (s, t) = joined()
        val before = s.call()
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"brownout","up_for_ms":10}""")
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a"}""")
        assertEquals(before, s.call())
    }

    @Test fun unknownAndMalformedFramesLeaveAWorkingCallAlone() = runTest {
        val (s, t) = joined()
        val before = s.call()
        say(t, """{"type":"leg_wobbled","node":"node-a"}""")
        say(t, """{"type":"leg_down","cause":"link_closed"}""") // no node: not a leg this client can place
        say(t, """{"type":"leg_up"}""")
        say(t, """{"type":"leg_down","node":7,"cause":"link_closed"}""")
        say(t, "not json")
        assertEquals(before, s.call())
        assertIs<CallState.InCall>(s.state.value)
    }

    @Test fun theEventsOfANodeWithPerDeviceCallsAreSkippedAndTheCallGoesOn() = runTest {
        // `chat:call:devices` (after CIRISServer 0.7.1): no screen for these yet, so none may break a call.
        val (s, t) = joined()
        val before = s.call()
        for (type in listOf(
            "attendee_device_joined", "attendee_device_left", "member_waits", "member_must_update",
            "member_in_other_call", "start_a_new_call", "call_waiting", "call_started",
        )) {
            say(t, """{"type":"$type","member":"rk-ada","node":"node-a","device":"d2"}""")
        }
        assertEquals(before, s.call())
        // And the leg frames still work after them.
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10}""")
        assertEquals(setOf("rk-ada"), s.reconnecting())
    }

    @Test fun aNodeThatNamesNoMemberIsPlacedByTheJoinAnswer() = runTest {
        // 0.6.15 and 0.7.0 send no `member`: the node is found in `in_call.people[].nodes`.
        val (s, t) = joined()
        say(t, """{"type":"leg_down","node":"node-a","cause":"link_closed","up_for_ms":10}""")
        assertEquals(setOf("rk-ada"), s.reconnecting())
        say(t, """{"type":"leg_up","node":"node-a","path":"direct","opened_ms":12}""")
        assertEquals(emptySet(), s.reconnecting())
    }

    @Test fun theFramesParseAsTheServerSendsThem() {
        val down = assertIs<CallEvent.LegDown>(
            CallEvent.parse("""{"type":"leg_down","member":"rk-ada","person":"fed-ada","node":"node-a","cause":"link_closed","up_for_ms":61000}"""),
        )
        assertEquals(CallEvent.LegDown("node-a", "rk-ada", "link_closed", null, 61000), down)
        assertEquals(
            CallEvent.LegUp("node-a", null, "direct"),
            CallEvent.parse("""{"type":"leg_up","member":null,"node":"node-a","path":"direct","opened_ms":3}"""),
        )
        assertEquals(
            CallEvent.LegPathChanged("node-a", "forwarded", "direct"),
            CallEvent.parse("""{"type":"leg_path_changed","node":"node-a","from":"forwarded","to":"direct"}"""),
        )
        assertNull(CallEvent.parse("""{"type":"leg_down","cause":"link_closed"}"""))
    }

    @Test fun theJoinAnswersLegsAreRead() {
        val o = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"call_id":"c","stream_id":"s","legs":["node-a","node-b",{"odd":1}],"attendees":[]}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals(setOf("node-a", "node-b"), CallJoinAnswer.parse(o).legs)
    }
}
