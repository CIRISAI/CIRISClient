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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CSD-134 §2.7: what a node with per-device calls says (CIRISServer 0.7.2, `chat:call:devices`).
 * One test per row of the card's tables; each frame is written as `src/call_routes.rs` sends it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CallPerDeviceTest {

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

    /** Ada (room key `rk-ada`) is in the call from `node-a`, linked. Ben (`rk-ben`) is in the room and not in the call. */
    private fun answer(vararg nodes: String = arrayOf("node-a")) = CallJoinAnswer(
        callId = "c1", streamId = "s-me", epoch = 0, frameBudgetBytes = 1200, serviceTier = null, attendees = emptyList(),
        inCall = InCallPeople(
            meNode = "node-me", mePerson = "rk-me",
            people = listOf(InCallPerson("rk-ada", nodes.toList(), connected = true)),
            roomKeyed = true,
        ),
        legs = nodes.toSet(),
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

    // ── this device ──

    @Test fun thisDeviceWaitsToBeLetInUntilTheCallStarts() = runTest {
        val (s, t) = joined()
        assertFalse(s.call().waiting)
        say(t, """{"type":"call_waiting","cause":"not_seated"}""")
        assertTrue(s.call().waiting)
        say(t, """{"type":"call_started"}""")
        assertFalse(s.call().waiting)
    }

    @Test fun aCauseThisClientDoesNotKnowIsStillWaiting() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"call_waiting"}""")
        assertTrue(s.call().waiting)
        say(t, """{"type":"call_waiting","cause":"a_cause_of_next_year"}""")
        assertTrue(s.call().waiting)
    }

    @Test fun whatThisDeviceSendsIsHeldBackUntilTheNodeSaysItResumed() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"own_media_withheld","stream":"cc5e3e5f40696f0f1b85493936c8cf3d9d6f8d35992f4c06a81dac00ebac08db"}""")
        assertTrue(s.call().ownMediaWithheld)
        say(t, """{"type":"own_media_resumed","withheld_ms":4200}""")
        assertFalse(s.call().ownMediaWithheld)
    }

    @Test fun startANewCallIsALineAndTheCallGoesOn() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"start_a_new_call","why":"group_went_on"}""")
        val call = assertIs<CallState.InCall>(s.state.value, "the call is not over")
        assertTrue(call.newCallWanted)
        assertEquals(listOf("rk-ada"), CallSession.tilesFor(call).map { it.person })
        // And it still reads what comes after.
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10}""")
        assertEquals(setOf("rk-ada"), CallSession.reconnectingPeople(s.call()))
    }

    // ── someone of the room who is not in the call ──

    @Test fun someoneWhoMustUpdateIsSaidUntilTheyJoin() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"member_must_update","member":"rk-ben","node":"node-b"}""")
        assertEquals(setOf("rk-ben"), s.call().mustUpdate)
        // They updated and joined: nothing more is said of it.
        say(t, """{"type":"attendee_joined","member":"rk-ben","node":"node-b"}""")
        assertEquals(emptySet(), s.call().mustUpdate)
    }

    @Test fun someoneInAnotherCallIsSaidUntilTheyJoin() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"member_in_other_call","member":"rk-ben","node":"node-b"}""")
        assertEquals(setOf("rk-ben"), s.call().inOtherCall)
        say(t, """{"type":"attendee_joined","member":"rk-ben","node":"node-b"}""")
        assertEquals(emptySet(), s.call().inOtherCall)
    }

    @Test fun aLinkToSomeoneEndsWhatWasSaidOfTheirNotBeingInTheCall() = runTest {
        // Seen on a real 0.7.2 node: `member_in_other_call` for the person whose call this device then
        // joined. "In another call" means no link could be made; a link that is up ends it.
        val (s, t) = joined()
        say(t, """{"type":"member_in_other_call","member":"rk-ada","node":"node-a"}""")
        say(t, """{"type":"member_waits","member":"rk-ben","cause":"device_not_seated"}""")
        assertEquals(setOf("rk-ada"), s.call().inOtherCall)
        say(t, """{"type":"leg_up","member":"rk-ada","node":"node-a","path":"direct","opened_ms":12}""")
        assertEquals(emptySet(), s.call().inOtherCall)
        assertEquals(setOf("rk-ben"), s.call().waits, "nothing came up for Ben")
        // The node's own list says the same of someone it calls connected.
        say(t, """{"type":"member_must_update","member":"rk-ben","node":"node-b"}""")
        say(t, """{"type":"in_call","me":{"room_key":"rk-me","node":"node-me"},"people":[{"room_key":"rk-ada","nodes":["node-a"],"connected":true},{"room_key":"rk-ben","nodes":["node-b"],"connected":false}]}""")
        assertEquals(setOf("rk-ben"), s.call().mustUpdate, "listed and not connected: still said")
        say(t, """{"type":"in_call","me":{"room_key":"rk-me","node":"node-me"},"people":[{"room_key":"rk-ada","nodes":["node-a"],"connected":true},{"room_key":"rk-ben","nodes":["node-b"],"connected":true}]}""")
        assertEquals(emptySet(), s.call().mustUpdate)
        assertEquals(emptySet(), s.call().waits)
    }

    @Test fun aNodeNobodyCanNameIsStillSaidAndClearedByItsOwnJoin() = runTest {
        // `member` is null when the node cannot say whose the device is: the line is about "someone".
        val (s, t) = joined()
        say(t, """{"type":"member_must_update","member":null,"node":"node-x"}""")
        say(t, """{"type":"member_in_other_call","member":null,"node":"node-y"}""")
        assertEquals(setOf("node-x"), s.call().mustUpdate)
        assertEquals(setOf("node-y"), s.call().inOtherCall)
        say(t, """{"type":"attendee_joined","member":"rk-xi","node":"node-x"}""")
        assertEquals(emptySet(), s.call().mustUpdate)
        assertEquals(setOf("node-y"), s.call().inOtherCall, "only the one who joined")
        // Neither names anyone: no frame this client can place.
        say(t, """{"type":"member_must_update"}""")
        say(t, """{"type":"member_in_other_call","member":7}""")
        assertEquals(emptySet(), s.call().mustUpdate)
    }

    @Test fun someoneWaitingToBeLetInIsSaidUntilTheyJoin() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"member_waits","member":"rk-ben","cause":"device_not_seated"}""")
        assertEquals(setOf("rk-ben"), s.call().waits)
        assertFalse(s.call().othersWait)
        say(t, """{"type":"attendee_joined","member":"rk-ben","node":"node-b"}""")
        assertEquals(emptySet(), s.call().waits)
    }

    @Test fun peopleTheNodeDoesNotNameAreSomePeopleWaiting() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"member_waits","member":null,"cause":"commit_waits"}""")
        assertTrue(s.call().othersWait)
        assertEquals(emptySet(), s.call().waits, "nobody is named")
        // Someone was let in: "some people are waiting" is no longer known to be true.
        say(t, """{"type":"attendee_joined","member":"rk-ben","node":"node-b"}""")
        assertFalse(s.call().othersWait)
    }

    // ── a person with two devices in the call is one tile ──

    @Test fun aSecondDeviceOfSomeoneInTheCallAddsNoTile() = runTest {
        val (s, t) = joined()
        val before = CallSession.tilesFor(s.call())
        say(t, """{"type":"attendee_device_joined","member":"rk-ada","node":"node-a2"}""")
        assertEquals(before, CallSession.tilesFor(s.call()))
        assertTrue(s.call().departed.isEmpty())
        // The node's list then names both of their devices: still one tile.
        say(t, """{"type":"in_call","me":{"room_key":"rk-me","node":"node-me"},"people":[{"room_key":"rk-ada","nodes":["node-a","node-a2"],"connected":true}]}""")
        assertEquals(listOf("rk-ada"), CallSession.tilesFor(s.call()).map { it.person })
    }

    @Test fun aSecondDeviceJoiningEndsWhatWasSaidOfThatPerson() = runTest {
        // They were waiting on one device and got in on another: the person is here.
        val (s, t) = joined()
        say(t, """{"type":"member_waits","member":"rk-ada","cause":"device_not_seated"}""")
        assertEquals(setOf("rk-ada"), s.call().waits)
        say(t, """{"type":"attendee_device_joined","member":"rk-ada","node":"node-a2"}""")
        assertEquals(emptySet(), s.call().waits)
    }

    @Test fun oneOfTwoDevicesLeavingKeepsThePersonAndTheirTile() = runTest {
        val (s, t) = joined(answer("node-a", "node-a2"))
        say(t, """{"type":"attendee_device_left","member":"rk-ada","node":"node-a","left":"left"}""")
        val call = s.call()
        assertEquals(listOf("rk-ada"), CallSession.tilesFor(call).map { it.person }, "the person is still in the call")
        assertEquals("node-a2", CallSession.tilesFor(call).single().member, "on the device that stayed")
        assertTrue(call.departed.isEmpty(), "nobody is said to have left")
        assertEquals(emptySet(), CallSession.reconnectingPeople(call))
    }

    @Test fun oneOfTwoDevicesLostIsNotReconnecting() = runTest {
        // The node says which: `attendee_device_left`, not `attendee_left`, so another device of theirs is in the call.
        val (s, t) = joined(answer("node-a", "node-a2"))
        say(t, """{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10,"member_linked":true}""")
        say(t, """{"type":"attendee_device_left","member":"rk-ada","node":"node-a","left":"lost"}""")
        assertEquals(emptySet(), CallSession.reconnectingPeople(s.call()))
        assertEquals(listOf("rk-ada"), CallSession.tilesFor(s.call()).map { it.person })
    }

    @Test fun aDeviceThatIsBackEndsReconnecting() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"attendee_left","member":"rk-ada","node":"node-a","left":"lost"}""")
        assertEquals(setOf("rk-ada"), CallSession.reconnectingPeople(s.call()))
        say(t, """{"type":"attendee_joined","member":"rk-ada","node":"node-a","back":true}""")
        assertEquals(emptySet(), CallSession.reconnectingPeople(s.call()))
        assertEquals(listOf("rk-ada"), CallSession.tilesFor(s.call()).map { it.person })
    }

    // ── nothing is drawn for these ──

    @Test fun firstSoundIsThreeTimingsOnTheCallLogLineAndNothingElse() = runTest {
        val e = assertIs<CallEvent.FirstSound>(CallEvent.parse("""{"type":"first_sound","asked_ms":120,"let_in_ms":340,"heard_ms":905}"""))
        assertEquals("[call] first_sound asked_ms=120 let_in_ms=340 heard_ms=905", CallSession.firstSoundLine(e))
        // A step the node did not time is a dash, never a guess.
        val partial = assertIs<CallEvent.FirstSound>(CallEvent.parse("""{"type":"first_sound","asked_ms":null,"heard_ms":905,"member":"rk-ada","node":"node-a"}"""))
        assertEquals("[call] first_sound asked_ms=- let_in_ms=- heard_ms=905", CallSession.firstSoundLine(partial))
        val (s, t) = joined()
        val before = s.call()
        say(t, """{"type":"first_sound","asked_ms":120,"let_in_ms":340,"heard_ms":905}""")
        assertEquals(before, s.call(), "nothing on screen")
    }

    @Test fun aBitrateAndANoteThatNobodyWasAlertedDrawNothing() = runTest {
        assertEquals(CallEvent.TargetBitrate(96_000), CallEvent.parse("""{"type":"target_bitrate","bps":96000}"""))
        assertEquals(CallEvent.NotAlerted("call_live"), CallEvent.parse("""{"type":"not_alerted","why":"call_live"}"""))
        val (s, t) = joined()
        val before = s.call()
        say(t, """{"type":"target_bitrate","bps":96000}""")
        say(t, """{"type":"not_alerted","why":"call_live"}""")
        say(t, """{"type":"call_started"}""")
        assertEquals(before, s.call())
    }

    // ── how the call ended ──

    @Test fun eachEndTheNodeNamesKeepsItsOwnSentence() = runTest {
        val ends = listOf(
            Triple("not_let_in", "call.end.not_let_in", LeaveReason.LOST),
            Triple("removed", "call.end.removed", LeaveReason.REMOVED),
            Triple("lost", "call.end.start_a_new_call", LeaveReason.LOST),
            Triple("not_started", "call.end.not_started", LeaveReason.LOST),
            Triple("backgrounded", "call.end.backgrounded", LeaveReason.BACKGROUNDED),
        )
        for ((ended, id, reason) in ends) {
            val (s, t) = joined()
            say(t, """{"type":"call_ended","ended":"$ended","reason_id":"$id"}""")
            val left = assertIs<CallState.Left>(s.state.value, ended)
            assertEquals(id, left.endId, ended)
            assertEquals(reason, left.reason, ended)
        }
        assertEquals(ends.map { it.second }.toSet(), CallSession.END_IDS)
    }

    @Test fun anEndIdThisClientHasNoSentenceForKeepsTodaysEnd() = runTest {
        // Never a raw id on screen: the end is worded by `ended`, as before.
        for ((ended, id, reason) in listOf(
            Triple("hung_up", "call.end.hung_up", LeaveReason.LEFT),
            Triple("revoked", "call.end.revoked", LeaveReason.REMOVED),
            Triple("lost", "call.end.of_next_year", LeaveReason.LOST),
            Triple("of_next_year", "call.end.of_next_year", LeaveReason.LOST),
        )) {
            val (s, t) = joined()
            say(t, """{"type":"call_ended","ended":"$ended","reason_id":"$id"}""")
            val left = assertIs<CallState.Left>(s.state.value)
            assertNull(left.endId, id)
            assertEquals(reason, left.reason, id)
        }
        val (s, t) = joined()
        say(t, """{"type":"call_ended","ended":"lost"}""")
        assertNull(assertIs<CallState.Left>(s.state.value).endId)
    }

    @Test fun theSocketsCloseAfterAnEndDoesNotBlurItsSentence() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"call_ended","ended":"not_started","reason_id":"call.end.not_started"}""")
        t.socket.inbox.trySend(CallSocketMessage.Closed("not_started")); runCurrent()
        assertEquals("call.end.not_started", assertIs<CallState.Left>(s.state.value).endId)
    }

    // ── names ──

    @Test fun aPersonInASentenceIsANameThisDeviceKnowsOrNobody() {
        val names = mapOf("rk-ben" to "urn:ietf:params:ciris:key:AbCdEf1234567890")
        val contacts = mapOf("urn:ietf:params:ciris:key:AbCdEf1234567890" to "Ben")
        assertEquals("Ben", callNameKnown("rk-ben", names) { contacts[it] })
        // Nothing known: null, so the screen says "Someone in this room". Never the head of a key.
        assertNull(callNameKnown("rk-ben", names) { null })
        assertNull(callNameKnown("node-x", emptyMap()) { null })
        assertNull(callNameKnown(null, names) { "Ben" })
        assertNull(callNameKnown("", names) { "Ben" })
    }

    /** Beside a room key the node sends the person's own identity where it knows it: contacts are saved under that. */
    @Test fun whoCannotComeIsKnownByThePersonTheNodeNames() = runTest {
        val (s, t) = joined()
        say(t, """{"type":"member_must_update","member":"rk-ben","node":"node-b","person":"fed-ben"}""")
        say(t, """{"type":"member_in_other_call","member":"rk-cem","node":"node-c","person":"fed-cem"}""")
        say(t, """{"type":"member_waits","member":"rk-dee","cause":"device_not_seated","person":"fed-dee"}""")
        assertEquals(mapOf("rk-ben" to "fed-ben", "rk-cem" to "fed-cem", "rk-dee" to "fed-dee"), s.call().names)
        assertEquals(Triple(setOf("rk-ben"), setOf("rk-cem"), setOf("rk-dee")), Triple(s.call().mustUpdate, s.call().inOtherCall, s.call().waits))
        // Without one nothing is known, and a device's own key is nobody's.
        say(t, """{"type":"member_in_other_call","member":null,"node":"node-x"}""")
        assertTrue("node-x" in s.call().inOtherCall)
        assertFalse("node-x" in s.call().names)
    }

    // ── the frames as the node sends them ──

    @Test fun theFramesParseAsTheServerSendsThem() {
        assertEquals(CallEvent.CallWaiting("not_seated"), CallEvent.parse("""{"type":"call_waiting","cause":"not_seated"}"""))
        assertEquals(CallEvent.CallStarted, CallEvent.parse("""{"type":"call_started"}"""))
        assertEquals(CallEvent.NewCallWanted("group_went_on"), CallEvent.parse("""{"type":"start_a_new_call","why":"group_went_on"}"""))
        assertEquals(CallEvent.MemberMustUpdate("rk-ben", "node-b"), CallEvent.parse("""{"type":"member_must_update","member":"rk-ben","node":"node-b"}"""))
        assertEquals(
            CallEvent.MemberMustUpdate("rk-ben", "node-b", "fed-ben"),
            CallEvent.parse("""{"type":"member_must_update","member":"rk-ben","node":"node-b","person":"fed-ben"}"""),
        )
        assertEquals(CallEvent.MemberInOtherCall(null, "node-b"), CallEvent.parse("""{"type":"member_in_other_call","member":null,"node":"node-b"}"""))
        assertEquals(CallEvent.MemberWaits("rk-ben", "device_not_seated"), CallEvent.parse("""{"type":"member_waits","member":"rk-ben","cause":"device_not_seated"}"""))
        assertEquals(CallEvent.MemberWaits(null, "commit_waits"), CallEvent.parse("""{"type":"member_waits","member":null,"cause":"commit_waits"}"""))
        assertEquals(CallEvent.OwnMediaWithheld("ab"), CallEvent.parse("""{"type":"own_media_withheld","stream":"ab"}"""))
        assertEquals(CallEvent.OwnMediaResumed(4200), CallEvent.parse("""{"type":"own_media_resumed","withheld_ms":4200}"""))
        assertEquals(
            CallEvent.DeviceJoined("rk-ada", "node-a2", back = false),
            CallEvent.parse("""{"type":"attendee_device_joined","member":"rk-ada","node":"node-a2"}"""),
        )
        assertEquals(
            CallEvent.DeviceJoined("rk-ada", "node-a2", back = true),
            CallEvent.parse("""{"type":"attendee_device_joined","member":"rk-ada","node":"node-a2","back":true}"""),
        )
        assertEquals(
            CallEvent.DeviceLeft("rk-ada", "node-a", lost = true),
            CallEvent.parse("""{"type":"attendee_device_left","member":"rk-ada","node":"node-a","left":"lost"}"""),
        )
        assertEquals(
            CallEvent.KeyframeWanted("cc5e", why = "leg_up"),
            CallEvent.parse("""{"type":"keyframe_wanted","stream_id":"cc5e","why":"leg_up"}"""),
        )
        val down = assertIs<CallEvent.LegDown>(
            CallEvent.parse("""{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10,"member_linked":false}"""),
        )
        assertEquals(false, down.memberLinked)
    }
}
