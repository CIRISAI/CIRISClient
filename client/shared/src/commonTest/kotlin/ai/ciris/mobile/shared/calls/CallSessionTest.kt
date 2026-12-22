package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-134: the call's people and reasons, from the join answer, events and frames. */
@OptIn(ExperimentalCoroutinesApi::class)
class CallSessionTest {

    private class FakeSocket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        val sent = mutableListOf<ByteArray>()
        var closed = false
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) { sent += bytes }
        override fun close() { closed = true; inbox.close() }
    }

    private class FakeTransport(
        val answer: CallJoinAnswer = CallJoinAnswer("c1", "s-me", 1, 244, "full", listOf("alice")),
        val refuse: String? = null,
    ) : CallTransport {
        val socket = FakeSocket()
        var left = 0
        /** What reached the node, in order: `join`, `leave`, and `left` when the leave is answered. */
        val asked = mutableListOf<String>()
        /** When set, the node's answer to a leave waits on it. */
        var leaveGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        /** When set, the node's answer to a join waits on it, as a real one does. */
        var joinGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        override suspend fun join(room: String, video: Boolean): CallJoinAnswer {
            asked += "join"
            joinGate?.await()
            refuse?.let { throw CallRefusal(it) }
            return answer
        }
        var leaveFails = false
        override suspend fun leave(room: String) {
            left++
            asked += "leave"
            leaveGate?.await()
            if (leaveFails) throw RuntimeException("timeout")
            asked += "left"
        }
        override suspend fun openFrames(room: String): CallSocket = socket
    }

    private fun stream(b: Int) = ByteArray(32) { b.toByte() }
    private fun frame(publisher: String, codec: Int, streamByte: Int) = CallFrames.encode(
        ReceivedFrame(codec, Layer.BASE, publisher, stream(streamByte), 1uL, 1uL, byteArrayOf(0x78)),
    )

    @Test fun aRefusalIsSaidByItsId() = runTest {
        val s = CallSession("r", FakeTransport(refuse = "call.anonymous_mode"), backgroundScope)
        s.join(video = false); runCurrent()
        assertEquals(CallState.Refused("call.anonymous_mode"), s.state.value)
    }

    @Test fun joiningListsWhoIsThereAndTheBudget() = runTest {
        val s = CallSession("r", FakeTransport(), backgroundScope)
        s.join(video = false); runCurrent()
        val call = assertIs<CallState.InCall>(s.state.value)
        assertEquals(setOf("alice"), call.attendees.keys)
        assertEquals(244, call.frameBudgetBytes)
    }

    @Test fun eachPublisherIsItsOwnTileAndALateJoinerAppears() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", CallFrames.CODEC_OPAQUE, 1)))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_joined","member":"carol","stream_id":"x"}"""))
        t.socket.inbox.send(CallSocketMessage.Binary(frame("carol", CallFrames.CODEC_AV1_SVC, 3)))
        runCurrent()
        val call = assertIs<CallState.InCall>(s.state.value)
        assertEquals(setOf("alice", "carol"), call.attendees.keys)
        assertTrue(call.attendees.getValue("alice").sendingAudio)
        assertFalse(call.attendees.getValue("alice").sendingVideo)
        assertTrue(call.attendees.getValue("carol").sendingVideo)
    }

    @Test fun aRejoinOnANewStreamIsANewTile() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", CallFrames.CODEC_AV1_SVC, 1)))
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", CallFrames.CODEC_OPAQUE, 2)))
        runCurrent()
        val alice = assertIs<CallState.InCall>(s.state.value).attendees.getValue("alice")
        assertTrue(alice.streamId!!.contentEquals(stream(2)))
        assertFalse(alice.sendingVideo, "the old stream's video does not carry over")
    }

    @Test fun whySomeoneLeftIsKeptAndAnUnknownWordIsLost() = runTest {
        val t = FakeTransport(answer = CallJoinAnswer("c1", "s", 1, 244, null, listOf("alice", "bob", "dan")))
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_left","member":"alice","stream_id":"a","left":"backgrounded"}"""))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_left","member":"bob","stream_id":"b","left":"removed"}"""))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_left","member":"dan","stream_id":"d","left":"evaporated"}"""))
        runCurrent()
        val call = assertIs<CallState.InCall>(s.state.value)
        assertTrue(call.attendees.isEmpty())
        assertEquals(
            mapOf("alice" to LeaveReason.BACKGROUNDED, "bob" to LeaveReason.REMOVED, "dan" to LeaveReason.LOST),
            call.departed,
        )
    }

    /**
     * Sign-off 2026-12-05 (F6): 0.6 says who left by their PERSON key while their
     * media came from their node. The node's tile goes with them, not frozen in place.
     */
    @Test fun aPersonLeavingTakesTheirNodesTileWithThem() = runTest {
        val t = FakeTransport(answer = CallJoinAnswer(
            "c1", "s", 1, 244, null, listOf("alice-person", "me-person"),
            inCall = InCallPeople("me-node", "me-person", listOf(InCallPerson("alice-person", listOf("alice-node"), true))),
        ))
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice-node", CallFrames.CODEC_OPAQUE, 1)))
        runCurrent()
        assertTrue("alice-node" in assertIs<CallState.InCall>(s.state.value).attendees)
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_left","member":"alice-person","stream_id":"a","left":"left"}"""))
        runCurrent()
        val call = assertIs<CallState.InCall>(s.state.value)
        assertFalse("alice-node" in call.attendees, "the departed person's node is no longer a tile")
        assertTrue(CallSession.tilesFor(call).none { it.member == "alice-node" || it.person == "alice-person" }, "no tile, not even a connecting one")
        assertEquals(LeaveReason.LEFT, call.departed["alice-person"])
    }

    /**
     * F7 (CIRISServer 2026-12-05): `in_call` sends `room_key` as who a person is, and
     * `person` becomes their fed-ID, present only when the node knows it.
     */
    @Test fun inCallReadsTheRoomKeyAsWhoAndTheFedIdAsAName() {
        val ic = InCallPeople.parse(kotlinx.serialization.json.Json.parseToJsonElement("""
            {"me":{"node":"me-node","room_key":"me-room","person":"me-fed"},
             "people":[{"room_key":"alice-room","person":"alice-fed","nodes":["alice-node"],"connected":true},
                       {"room_key":"bob-room","nodes":[],"connected":false}]}
        """).let { it as kotlinx.serialization.json.JsonObject })
        assertTrue(ic.roomKeyed)
        assertEquals("me-room", ic.mePerson)
        assertEquals(listOf("alice-room", "bob-room"), ic.people.map { it.person })
        assertEquals("alice-fed", ic.people[0].name)
        assertNull(ic.people[1].name, "absent stays absent, never the room key")
        assertEquals(mapOf("alice-room" to "alice-fed"), ic.names)
        // The 2fa97a15 / 0.5 shape: no room_key, `person` is who, and no name is invented.
        val old = InCallPeople.parse(kotlinx.serialization.json.Json.parseToJsonElement(
            """{"me":{"node":"n","person":"p"},"people":[{"person":"alice","nodes":["a-node"],"connected":true}]}""",
        ) as kotlinx.serialization.json.JsonObject)
        assertFalse(old.roomKeyed)
        assertEquals("alice", old.people.single().person)
        assertNull(old.people.single().name)
    }

    @Test fun onARoomKeyedNodeEveryEventIsKeyedByMemberAndPersonOnlyNames() = runTest {
        val t = FakeTransport(answer = CallJoinAnswer(
            "c1", "s", 1, 244, null, listOf("alice-room", "me-room"),
            inCall = InCallPeople("me-node", "me-room", listOf(
                InCallPerson("alice-room", listOf("alice-node"), true, name = "alice-fed"),
                InCallPerson("bob-room", emptyList(), false),
            ), roomKeyed = true),
        ))
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text(
            """{"type":"ringing","members":[{"member":"bob-room","person":"bob-fed","state":"ringing"}]}""",
        ))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"declined","member":"bob-room","node":"bob-node","person":"bob-fed","reason":"declined"}"""))
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice-node", CallFrames.CODEC_OPAQUE, 1)))
        runCurrent()
        var call = assertIs<CallState.InCall>(s.state.value)
        assertEquals(mapOf("bob-room" to RungState.DECLINED), call.rung, "keyed by member, never by the fed-ID")
        assertEquals("alice-fed", call.names["alice-room"])
        assertEquals("bob-fed", call.names["bob-room"])
        assertEquals(listOf("alice-room"), CallSession.tilesFor(call).map { it.person }, "a declined person is no tile")
        // Alice leaves under her room key, with her fed-ID beside it.
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_left","member":"alice-room","person":"alice-fed","stream_id":"a","left":"left"}"""))
        runCurrent()
        call = assertIs<CallState.InCall>(s.state.value)
        assertTrue(CallSession.tilesFor(call).isEmpty(), "her node's tile went with her")
        assertEquals(LeaveReason.LEFT, call.departed["alice-room"])
        // She comes back: joined under her room key clears the departure.
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_joined","member":"alice-room","person":"alice-fed","stream_id":"b"}"""))
        runCurrent()
        call = assertIs<CallState.InCall>(s.state.value)
        assertFalse("alice-room" in call.departed)
    }

    /** The close reason tells "you were removed" from "you left". */
    @Test fun beingRemovedIsNotLeaving() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Closed("removed")); runCurrent()
        assertEquals(CallState.Left(LeaveReason.REMOVED), s.state.value)
    }

    /** The socket is closed first, so "you left" is true for what this device sends; only the node's record may lag. */
    @Test fun aLeaveTheNodeDidNotAnswerIsLeftHereAndUnconfirmedThere() = runTest {
        val t = FakeTransport().also { it.leaveFails = true }
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        s.leave(); runCurrent()
        assertTrue(t.socket.closed)
        assertIs<CallState.Left>(s.state.value)
        assertTrue(s.leaveUnconfirmed.value)
        assertFalse(s.publish(OutgoingFrame(0x04, Layer.BASE, ByteArray(10))), "nothing leaves after the leave")
    }

    /** An earlier leave's "not confirmed" belongs to that call: a new join clears it. */
    @Test fun aNewJoinClearsAnEarlierUnconfirmedLeave() = runTest {
        val t = FakeTransport().also { it.leaveFails = true }
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        s.leave(); runCurrent()
        assertTrue(s.leaveUnconfirmed.value)
        s.join(video = false); runCurrent()
        assertFalse(s.leaveUnconfirmed.value, "a new call does not carry the last call's unconfirmed leave")
    }

    /**
     * Rejoin pressed inside a call leaves, then joins (CIRISClient#633). The join went out 1 to 3 ms
     * after the leave, before the node had answered it: the two raced, and a leave that landed
     * second took the device out of the call it had just joined.
     */
    @Test fun aJoinAfterALeaveGoesOutOnlyOnceTheNodeAnsweredTheLeave() = runTest {
        val t = FakeTransport().also { it.leaveGate = kotlinx.coroutines.CompletableDeferred() }
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        s.leave(); s.join(video = false); runCurrent()
        assertEquals(listOf("join", "leave"), t.asked, "the join waits while the leave has no answer")
        assertEquals(CallState.Joining, s.state.value, "and the screen says it is joining")
        t.leaveGate!!.complete(Unit); runCurrent()
        assertEquals(listOf("join", "leave", "left", "join"), t.asked)
        assertIs<CallState.InCall>(s.state.value)
    }

    /** A node that never answers the leave does not hold the person out of the call for good. */
    @Test fun aJoinAfterALeaveTheNodeNeverAnswersGoesOutAfterAWhile() = runTest {
        val t = FakeTransport().also { it.leaveGate = kotlinx.coroutines.CompletableDeferred() }
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        s.leave(); s.join(video = false); runCurrent()
        testScheduler.advanceTimeBy(CallSession.LEAVE_WAIT_MS + 1); runCurrent()
        assertEquals(listOf("join", "leave", "join"), t.asked)
        assertIs<CallState.InCall>(s.state.value)
    }

    /** Rejoin pressed twice before the first press's join went out: one leave and one join, not two of each. */
    @Test fun aSecondLeaveAndJoinBeforeTheFirstWentOutSendsOneJoin() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.joinGate = kotlinx.coroutines.CompletableDeferred()
        s.leave(); s.join(video = false)
        s.leave(); s.join(video = false)
        runCurrent()
        assertEquals(listOf("join", "leave", "left", "join"), t.asked)
        t.joinGate!!.complete(Unit); runCurrent()
        assertIs<CallState.InCall>(s.state.value)
    }

    @Test fun leavingTellsTheNodeAndClosesTheSocket() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        s.leave(); runCurrent()
        assertEquals(CallState.Left(LeaveReason.LEFT), s.state.value)
        assertEquals(1, t.left)
        assertTrue(t.socket.closed)
    }

    /** Over the budget a frame is not sent, and the state says so; it is never cut. */
    @Test fun aFrameOverTheBudgetIsNotSent() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        assertFalse(s.publish(OutgoingFrame(CallFrames.CODEC_OPAQUE, Layer.BASE, ByteArray(60))), "nothing before ready")
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"ready","frame_budget_bytes":244}""")); runCurrent()
        assertTrue(s.publish(OutgoingFrame(CallFrames.CODEC_OPAQUE, Layer.BASE, ByteArray(60))))
        assertFalse(s.publish(OutgoingFrame(CallFrames.CODEC_OPAQUE, Layer.BASE, ByteArray(245))))
        assertEquals(1, t.socket.sent.size)
        assertEquals(CallNotice.OverBudget(244), assertIs<CallState.InCall>(s.state.value).notice)
    }

    /** A codec change swaps the tile in place: no departure, and the new stream's frames are not a rejoin. */
    @Test fun aReplacedStreamKeepsTheTile() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", CallFrames.CODEC_AV1_SVC, 1)))
        val newHex = stream(2).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"stream_replaced","member":"alice","old_stream_id":"x","new_stream_id":"$newHex"}"""))
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", 0x04, 2)))
        runCurrent()
        val call = assertIs<CallState.InCall>(s.state.value)
        val alice = call.attendees.getValue("alice")
        assertTrue(alice.sendingVideo, "the tile carried on across the swap")
        assertTrue(alice.streamId!!.contentEquals(stream(2)))
        assertTrue(call.departed.isEmpty(), "nobody left")
    }

    /** CIRISServer 0.5.246 may name the new stream `stream_id` where its vectors say `new_stream_id`: either is read. */
    @Test fun aReplacedStreamIsReadUnderEitherName() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", CallFrames.CODEC_AV1_SVC, 1)))
        val newHex = stream(3).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"stream_replaced","member":"alice","old_stream_id":"x","stream_id":"$newHex"}"""))
        runCurrent()
        assertTrue(assertIs<CallState.InCall>(s.state.value).attendees.getValue("alice").streamId!!.contentEquals(stream(3)))
    }

    /** 0.5.246: one person's video stops reaching this device, by id, and comes back. */
    @Test fun aPersonsVideoThatStopsReachingUsSaysWhyUntilItIsBack() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", CallFrames.CODEC_AV1_SVC, 1)))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"video_unavailable","member":"alice","reason_id":"call.relay_canonical_audio_only"}"""))
        runCurrent()
        assertEquals(CallSession.RELAY_AUDIO_ONLY, assertIs<CallState.InCall>(s.state.value).attendees.getValue("alice").videoPaused)
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"video_restored","member":"alice"}"""))
        runCurrent()
        assertEquals(null, assertIs<CallState.InCall>(s.state.value).attendees.getValue("alice").videoPaused)
        // About someone not in the call: nothing changes, and nothing is invented.
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"video_unavailable","member":"zed","reason_id":"call.relay_canonical_audio_only"}"""))
        runCurrent()
        assertFalse("zed" in assertIs<CallState.InCall>(s.state.value).attendees)
    }

    /**
     * Edge v45.0.0: a share is a second stream of kind `share`. A call the node says is stranded
     * says so; what takes that back is `CallStrandedTest`'s.
     */
    @Test fun aShareStreamIsAShareAndAStrandedCallSaysSo() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        val hex = stream(4).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"stream_added","member":"alice","stream_id":"$hex","kind":"share","person":"ada"}"""))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"stream_added","member":"alice","stream_id":"ff","kind":"media"}"""))
        runCurrent()
        assertEquals(setOf(hex), assertIs<CallState.InCall>(s.state.value).shares.keys, "one share; the media stream is not one")
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"stream_ended","member":"alice","stream_id":"$hex","ended":"ended","truncated":false}"""))
        runCurrent()
        assertTrue(assertIs<CallState.InCall>(s.state.value).shares.isEmpty())
        assertFalse(assertIs<CallState.InCall>(s.state.value).stranded)
        // The bare type is all the node sends (CIRISServer v0.7.6).
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"stranded"}"""))
        runCurrent()
        assertTrue(assertIs<CallState.InCall>(s.state.value).stranded)
    }

    /** From Edge 45.0.0 the node fragments: the budget is information, and a whole keyframe goes. */
    @Test fun aFragmentingNodeTakesAWholeFrame() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"ready","frame_budget_bytes":244,"fragmenting":true}""")); runCurrent()
        assertTrue(s.publish(OutgoingFrame(CallVideoCodecId, Layer.BASE, ByteArray(40_000))))
        assertEquals(1, t.socket.sent.size)
    }

    /** The server names the person beside the node; the tile is grouped and named by the person. */
    @Test fun theEventNamesThePersonBesideTheNode() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_joined","member":"node-bob","person":"bob-person"}"""))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_joined","member":"node-dan","person":null}"""))
        runCurrent()
        val call = assertIs<CallState.InCall>(s.state.value)
        assertEquals("bob-person", call.attendees.getValue("node-bob").person)
        assertNull(call.attendees.getValue("node-dan").person, "unbound: someone in this room")
    }

    /**
     * CIRISServer 0.5.246: video only while the call has at most two people. Over
     * that the node refuses every video frame, so none is sent, audio carries on,
     * and the state says why. Back at two, video goes again.
     */
    @Test fun aCallOverTheVideoLimitSendsAudioOnlyAndSaysSo() = runTest {
        val answer = CallJoinAnswer.parse(
            kotlinx.serialization.json.Json.parseToJsonElement(
                """{"call_id":"c","stream_id":"s","epoch":1,"frame_budget_bytes":244,"attendees":["alice","bob"],
                   "video_allowed":false,"video_max_people":2}""",
            ) as kotlinx.serialization.json.JsonObject,
        )
        val t = FakeTransport(answer)
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"ready","frame_budget_bytes":244,"fragmenting":true}""")); runCurrent()
        var call = assertIs<CallState.InCall>(s.state.value)
        assertFalse(call.videoAllowed, "the join answer already said so")
        assertEquals(2, call.videoMaxPeople)
        assertFalse(s.publish(OutgoingFrame(CallFrames.CODEC_AV1_SVC, Layer.BASE, ByteArray(60))), "AV1 video")
        assertFalse(s.publish(OutgoingFrame(CallVideoCodecId, Layer.BASE, ByteArray(60))), "H.264 video")
        assertTrue(s.publish(OutgoingFrame(CallFrames.CODEC_OPAQUE, Layer.BASE, ByteArray(60))), "audio carries on")
        assertEquals(1, t.socket.sent.size, "only the audio frame reached the socket")

        // Someone left: the node says video is allowed again.
        t.socket.inbox.send(CallSocketMessage.Text(
            """{"type":"video_allowed","allowed":true,"people":2,"max_people":2,"reason_id":"call.video_two_people_only"}""",
        )); runCurrent()
        assertTrue(assertIs<CallState.InCall>(s.state.value).videoAllowed)
        assertTrue(s.publish(OutgoingFrame(CallFrames.CODEC_AV1_SVC, Layer.BASE, ByteArray(60))))

        // A third person again, and this time the event is lost: the refusal says the same.
        t.socket.inbox.send(CallSocketMessage.Text(
            """{"type":"publish_refused","reason":"video_two_people_only","reason_id":"call.video_two_people_only","max_people":2}""",
        )); runCurrent()
        call = assertIs<CallState.InCall>(s.state.value)
        assertFalse(call.videoAllowed)
        assertNull(call.notice, "it is the call's size, not a fault with the frame")
        assertFalse(s.publish(OutgoingFrame(CallFrames.CODEC_AV1_SVC, Layer.BASE, ByteArray(60))))
    }

    /** A node that says nothing about video has no limit; a value that is not true or false is not a ruling. */
    @Test fun withoutAWordFromTheNodeVideoIsAllowed() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        assertTrue(assertIs<CallState.InCall>(s.state.value).videoAllowed)
        val o = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"call_id":"c","stream_id":"s","epoch":3,"frame_budget_bytes":244,"attendees":[]}""",
        ) as kotlinx.serialization.json.JsonObject
        assertTrue(CallJoinAnswer.parse(o).videoAllowed)
        assertNull(CallJoinAnswer.parse(o).videoMaxPeople)
        assertNull(CallEvent.parse("""{"type":"video_allowed","allowed":"false","max_people":2}"""), "a string is not a boolean")
        assertNull(CallEvent.parse("""{"type":"video_allowed","max_people":2}"""))
        assertEquals(CallEvent.VideoAllowed(false, 2), CallEvent.parse("""{"type":"video_allowed","allowed":false,"people":3,"max_people":2}"""))
        // Any other refusal is still a notice.
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"publish_refused","reason":"frame_over_budget","budget":244}""")); runCurrent()
        val call = assertIs<CallState.InCall>(s.state.value)
        assertTrue(call.videoAllowed)
        assertEquals(CallNotice.PublishRefused("frame_over_budget", 244), call.notice)
    }

    @Test fun anUnknownEventIsSkipped() {
        assertNull(CallEvent.parse("""{"type":"something_new","member":"x"}"""))
        assertNull(CallEvent.parse("not json"))
    }

    @Test fun theJoinAnswerReadsAttendeesInEitherShape() {
        val o = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"call_id":"c","stream_id":"s","epoch":3,"frame_budget_bytes":244,"service_tier":"full",
               "attendees":["alice",{"member":"bob"},{"key_id":"carol"}],"legs":[]}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals(listOf("alice", "bob", "carol"), CallJoinAnswer.parse(o).attendees)
    }

    /**
     * live5 calls-2d (2026-12-06): B kept A's stopped share as a frozen picture. A stream the
     * node says ended is over: it leaves `shares`, joins `endedStreams`, and a frame still in
     * flight on it is not passed on to be drawn. A share's frames never swap the member's tile.
     */
    @Test fun anEndedShareIsGoneAndItsLateFramesAreNotDrawn() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = true); runCurrent()
        val drawn = mutableListOf<ReceivedFrame>()
        backgroundScope.launch { s.frames.collect { drawn += it } }; runCurrent()
        val share = stream(7).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", CallFrames.CODEC_OPAQUE, 1)))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"stream_added","member":"alice","stream_id":"$share","kind":"share"}"""))
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", CallFrames.CODEC_AV1_SVC, 7)))
        runCurrent()
        val during = assertIs<CallState.InCall>(s.state.value)
        assertTrue(stream(1).contentEquals(during.attendees.getValue("alice").streamId), "the share's frames leave alice's own stream as it was")
        assertTrue(during.attendees.getValue("alice").sendingAudio)
        assertEquals(2, drawn.size)
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"stream_ended","member":"alice","stream_id":"$share","ended":"ended","truncated":false}"""))
        t.socket.inbox.send(CallSocketMessage.Binary(frame("alice", CallFrames.CODEC_AV1_SVC, 7)))
        runCurrent()
        val after = assertIs<CallState.InCall>(s.state.value)
        assertTrue(after.shares.isEmpty())
        assertEquals(setOf(share), after.endedStreams)
        assertEquals(2, drawn.size, "a frame on an ended stream is not drawn")
    }

    /** A picture goes when its stream ends and when no frame reached it for STALE_MS. */
    @Test fun picturesGoWhenTheirStreamEndsOrGoesQuiet() {
        var now = 0L
        val p = StreamPictures<String> { now }
        p.put("aa", "cam"); p.put("bb", "screen")
        p.end(listOf("bb"))
        assertEquals(setOf("aa"), p.state.value.keys)
        now = StreamPictures.STALE_MS - 1
        p.prune()
        assertEquals(setOf("aa"), p.state.value.keys, "not yet stale")
        p.put("cc", "late")
        now = StreamPictures.STALE_MS
        p.prune()
        assertEquals(setOf("cc"), p.state.value.keys, "aa had no frame for STALE_MS; cc did")
    }
}

private const val CallVideoCodecId = 0x04
