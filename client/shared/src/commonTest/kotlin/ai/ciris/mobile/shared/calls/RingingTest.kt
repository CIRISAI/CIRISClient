package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ringing (CSD-134), against CIRISServer 0.5.255's vectors
 * (`tests/vectors/call_frames_v1.json` § ringing, dbd447cf).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RingingTest {
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject

    private val ringJson = """{"type":"call_ringing","room":"community-7f3a",
        "call_id":"5c1e0b7a9d2f4e6a8b0c1d2e3f405162738495a6b7c8d9e0f1a2b3c4d5e6f708",
        "by":{"member":"native-alice-node-q2w3e4","person":"alice-person-user-x9y8z7"},
        "video":false,"since_ms":1795000000000}"""

    @Test fun theVectorsRingParses() {
        val e = assertIs<RingEvent.Ringing>(RingEvent.parse("call_ringing", obj(ringJson)))
        assertEquals("community-7f3a", e.ring.room)
        assertEquals("native-alice-node-q2w3e4", e.ring.byMember)
        assertEquals("alice-person-user-x9y8z7", e.ring.byPerson)
        assertEquals(false, e.ring.video)
        assertEquals(1795000000000, e.ring.sinceMs)
    }

    @Test fun theEventNameOrTheTypeNamesTheFrame() {
        assertIs<RingEvent.Ringing>(RingEvent.parse(null, obj(ringJson)))
        val ended = assertIs<RingEvent.Ended>(
            RingEvent.parse("call_ring_ended", obj("""{"room":"r","call_id":"c","why":"answered_elsewhere"}""")),
        )
        assertEquals(RingEndReason.ANSWERED_ELSEWHERE, ended.why)
        assertEquals(RingEndReason.OTHER, RingEndReason.of("evaporated"))
        assertIs<RingEvent.Resync>(RingEvent.parse("resync", obj("""{"fetch":"/v1/calls/ringing"}""")))
        assertNull(RingEvent.parse("something_new", obj("""{}""")))
        // A ring with no caller is not a ring.
        assertNull(RingEvent.parse("call_ringing", obj("""{"room":"r","call_id":"c"}""")))
    }

    @Test fun ringingNowListsWhatRings() {
        val now = assertIs<RingEvent.Now>(RingEvent.parse("ringing_now", obj("""{"ringing":[$ringJson]}""")))
        assertEquals(listOf("community-7f3a"), now.ringing.map { it.room })
    }

    @Test fun aDeclineAnswerSaysWhetherTheCallerHeard() {
        assertEquals(
            DeclineAnswer.Declined(callerTold = true),
            DeclineAnswer.parse(obj("""{"room":"r","call_id":"c","reason":"declined","caller_told":true}""")),
        )
        assertEquals(DeclineAnswer.NotRinging, DeclineAnswer.parse(obj("""{"room":"r","declined":"not_ringing"}""")))
    }

    private class FakeRing : RingTransport {
        val declined = mutableListOf<Pair<String, DeclineReason>>()
        var now: List<IncomingRing> = emptyList()
        override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) = Unit
        override suspend fun ringingNow() = now
        override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer {
            declined += room to reason
            return DeclineAnswer.Declined(true)
        }
    }

    private fun ring(room: String, call: String = "c-$room") = IncomingRing(room, call, "n-$room", "p-$room", false, null)

    @Test fun aRingIsHeldUntilItEnds() = runTest {
        val w = RingWatcher(FakeRing(), backgroundScope)
        w.apply(RingEvent.Ringing(ring("a")))
        w.apply(RingEvent.Ringing(ring("b")))
        assertEquals(listOf("a", "b"), w.ringing.value.map { it.room })
        w.apply(RingEvent.Ended("a", "c-a", RingEndReason.CANCELLED))
        assertEquals(listOf("b"), w.ringing.value.map { it.room })
        // An end for an older call in the same room does not stop the newer ring.
        w.apply(RingEvent.Ended("b", "c-old", RingEndReason.TIMEOUT))
        assertEquals(listOf("b"), w.ringing.value.map { it.room })
    }

    @Test fun theOpeningFrameReplacesWhatWasHeld() = runTest {
        val w = RingWatcher(FakeRing(), backgroundScope)
        w.apply(RingEvent.Ringing(ring("stale")))
        w.apply(RingEvent.Now(listOf(ring("fresh"))))
        assertEquals(listOf("fresh"), w.ringing.value.map { it.room })
    }

    @Test fun aResyncFetchesWhatRings() = runTest {
        val t = FakeRing().apply { now = listOf(ring("x")) }
        val w = RingWatcher(t, backgroundScope)
        w.apply(RingEvent.Resync)
        assertEquals(listOf("x"), w.ringing.value.map { it.room })
    }

    @Test fun declineGoesAtOnceAndSaysWhy() = runTest {
        val t = FakeRing()
        val w = RingWatcher(t, backgroundScope)
        w.apply(RingEvent.Ringing(ring("a")))
        w.decline("a", DeclineReason.BUSY)
        assertTrue(w.ringing.value.isEmpty())
        assertEquals(listOf("a" to DeclineReason.BUSY), t.declined)
        // The stream reopening with the ring still listed does not bring it back.
        w.apply(RingEvent.Now(listOf(ring("a"))))
        assertTrue(w.ringing.value.isEmpty())
        // A new ring in that room does.
        w.apply(RingEvent.Ringing(ring("a", "c-2")))
        assertEquals(listOf("c-2"), w.ringing.value.map { it.callId })
    }

    @Test fun aRingIsDeclinedOnceAndNotAfterItWasAnswered() = runTest {
        val t = FakeRing()
        val w = RingWatcher(t, backgroundScope)
        w.apply(RingEvent.Ringing(ring("a")))
        w.decline("a", DeclineReason.DECLINED); w.decline("a", DeclineReason.DECLINED)
        assertEquals(listOf("a" to DeclineReason.DECLINED), t.declined)
        w.apply(RingEvent.Ringing(ring("b")))
        w.answered("b"); w.decline("b", DeclineReason.DECLINED)
        assertEquals(1, t.declined.size)
    }

    @Test fun answeringStopsTheRingHere() = runTest {
        val w = RingWatcher(FakeRing(), backgroundScope)
        w.apply(RingEvent.Ringing(ring("a")))
        w.answered("a")
        assertTrue(w.ringing.value.isEmpty())
    }

    @Test fun theToneIsTwoTonesThenQuiet() {
        val f = RingTone.frame(0)
        assertEquals(ai.ciris.mobile.shared.calls.media.CallAudioFormat.FRAME_SAMPLES, f.size)
        assertTrue(f.any { it != 0.toShort() })
    }

    // ── The caller's side: the frames socket's ringing, declined and no_answer ──

    private class FakeSocket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) = Unit
        override fun close() { inbox.close() }
    }

    private class FakeCall : CallTransport {
        val socket = FakeSocket()
        override suspend fun join(room: String, video: Boolean) = CallJoinAnswer("c1", "s-me", 1, 244, null, emptyList())
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String): CallSocket = socket
    }

    @Test fun theCallerSeesHowTheRingWent() = runTest {
        val t = FakeCall()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text(
            """{"type":"ringing","members":[{"member":"native-bob","person":"bob","state":"ringing"},
               {"member":"native-cat","person":"cat","state":"unreachable"}]}""",
        ))
        runCurrent()
        assertEquals(
            mapOf("bob" to RungState.RINGING, "cat" to RungState.UNREACHABLE),
            assertIs<CallState.InCall>(s.state.value).rung,
        )
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"declined","member":"native-bob","person":"bob","reason":"busy"}"""))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"no_answer","why":"declined"}"""))
        runCurrent()
        val call = assertIs<CallState.InCall>(s.state.value)
        assertEquals(RungState.BUSY, call.rung["bob"])
        assertEquals(NoAnswer.DECLINED, call.noAnswer)
    }

    /**
     * The caller's line said "Ringing Noor…" for the whole of every answered call (2026-12-25, before 0.8.0 was out): nothing took
     * the ring back when somebody came. The node says `ringing` before or after `attendee_joined`; the end is the same.
     */
    @Test fun whoHasComeIntoTheCallIsNotRingingAnyMore() = runTest {
        val ring = """{"type":"ringing","members":[{"member":"native-bob","person":"bob","state":"ringing"},
            {"member":"native-cat","person":"cat","state":"ringing"},{"member":"native-dan","person":"dan","state":"declined"}]}"""
        val bob = """{"type":"attendee_joined","member":"native-bob","person":"bob","node":"n-bob"}"""
        for (order in listOf(listOf(ring, bob), listOf(bob, ring), listOf(bob, ring, ring))) {
            val t = FakeCall()
            val s = CallSession("r", t, backgroundScope)
            s.join(video = false); runCurrent()
            t.socket.inbox.send(CallSocketMessage.Text("""{"type":"ready","frame_budget_bytes":1000}"""))
            order.forEach { t.socket.inbox.send(CallSocketMessage.Text(it)) }
            runCurrent()
            val both = assertIs<CallState.InCall>(s.state.value)
            // Bob's answer ended the ring at cat's too; what dan said stands.
            assertEquals(mapOf("dan" to RungState.DECLINED), both.rung, "$order")
            assertEquals(ai.ciris.mobile.shared.calls.stage.StatusLine.CLOCK, ai.ciris.mobile.shared.calls.stage.statusLine(both, others = 1, reconnecting = 0, slow = false))
            t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_joined","member":"native-cat","person":"cat","node":"n-cat"}"""))
            runCurrent()
            val all = assertIs<CallState.InCall>(s.state.value)
            assertEquals(mapOf("dan" to RungState.DECLINED), all.rung, "$order")
            assertEquals(ai.ciris.mobile.shared.calls.stage.StatusLine.CLOCK, ai.ciris.mobile.shared.calls.stage.statusLine(all, others = 2, reconnecting = 0, slow = false))
            // Gone again, both: nothing says that they ring, and a new ring counts.
            t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_left","member":"native-cat","person":"cat","node":"n-cat","reason":"left"}"""))
            t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_left","member":"native-bob","person":"bob","node":"n-bob","reason":"left"}"""))
            runCurrent()
            assertEquals(mapOf("dan" to RungState.DECLINED), assertIs<CallState.InCall>(s.state.value).rung)
            t.socket.inbox.send(CallSocketMessage.Text("""{"type":"ringing","members":[{"member":"native-bob","person":"bob","state":"ringing"}]}"""))
            runCurrent()
            assertEquals(mapOf("dan" to RungState.DECLINED, "bob" to RungState.RINGING), assertIs<CallState.InCall>(s.state.value).rung)
        }
    }

    /** The same where the node names people by their key in the room, as every node since 0.6 does. */
    @Test fun aRingNamedByAnotherKeyIsStillOver() {
        val call = CallSession.inCallOf(CallJoinAnswer("c1", "s-me", 1, 244, null, emptyList())).copy(roomKeyed = true)
        val came = call.named("room-bob", "bob").arrived("room-bob", "n-bob")
        assertTrue("room-bob" in came.here && "bob" in came.here && "n-bob" in came.here)
        val rang = call.copy(rung = mapOf("bob" to RungState.RINGING, "room-bob" to RungState.RINGING)).named("room-bob", "bob")
        assertEquals(emptyMap(), rang.arrived("room-bob", "n-bob").rung)
    }

    @Test fun aRingNobodyAnsweredSaysSoAfterTheCallEnds() = runTest {
        val t = FakeCall()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"no_answer","why":"timeout"}"""))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"call_ended","ended":"left"}"""))
        runCurrent()
        assertEquals(NoAnswer.TIMEOUT, assertIs<CallState.Left>(s.state.value).noAnswer)
    }

    /**
     * CIRISServer#1010: a ring whose envelope found no route is resent while ring time remains,
     * and a callee never reached ends the ring `unreachable`. That is its own line ("Couldn't
     * reach anyone."), never a decline; a `why` this client does not know still reads as one.
     */
    @Test fun aRingThatReachedNobodySaysSoNotThatTheyDeclined() = runTest {
        val t = FakeCall()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"no_answer","why":"unreachable"}"""))
        runCurrent()
        assertEquals(NoAnswer.UNREACHABLE, assertIs<CallState.InCall>(s.state.value).noAnswer)
        assertEquals(NoAnswer.DECLINED, NoAnswer.of("something_new"))
        assertEquals(NoAnswer.DECLINED, NoAnswer.of(null))
    }

    /** The node's own end after 45 s (CIRISServer 0.5.255 `call_ended_values.no_answer`). */
    @Test fun theNodesNoAnswerEndIsNotALostCall() = runTest {
        val t = FakeCall()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"no_answer","why":"timeout"}"""))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"call_ended","ended":"no_answer","reason_id":"call.no_answer"}"""))
        runCurrent()
        val left = assertIs<CallState.Left>(s.state.value)
        assertEquals(LeaveReason.NO_ANSWER, left.reason)
        assertEquals(NoAnswer.TIMEOUT, left.noAnswer)
    }

    // ── The opener's alert (CIRISServer 0.5.255, vectors § ringing.alert) ──

    @Test fun theDefaultAlertFollowsTheNode() {
        assertEquals(CallAlert.RING, CallAlert.defaultFor(null)) // a pair
        assertEquals(CallAlert.RING, CallAlert.defaultFor(4))
        assertEquals(CallAlert.NOTIFY, CallAlert.defaultFor(5))
        assertNull(CallAlert.of("shout"))
    }

    private class AlertCall : CallTransport {
        val socket = FakeSocket()
        var asked: CallAlert? = null
        var answerAlert: CallAlert? = CallAlert.NOTIFY
        override suspend fun join(room: String, video: Boolean) = CallJoinAnswer("c1", "s-me", 1, 244, null, emptyList())
        override suspend fun join(room: String, video: Boolean, relay: Boolean?, alert: CallAlert?): CallJoinAnswer {
            asked = alert
            return CallJoinAnswer("c1", "s-me", 1, 244, null, emptyList(), alert = answerAlert)
        }
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String): CallSocket = socket
    }

    @Test fun theOpenersAlertGoesWithTheJoinAndTheAnswerIsKept() = runTest {
        val t = AlertCall()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false, alert = CallAlert.NOTIFY); runCurrent()
        assertEquals(CallAlert.NOTIFY, t.asked)
        assertEquals(CallAlert.NOTIFY, assertIs<CallState.InCall>(s.state.value).alert)
    }

    @Test fun theJoinAnswerSaysWhichAlertWasUsed() {
        assertEquals(CallAlert.RING, CallJoinAnswer.parse(obj("""{"call_id":"c","alert":"ring"}""")).alert)
        // Joined into a call already live: nobody was alerted.
        assertNull(CallJoinAnswer.parse(obj("""{"call_id":"c","alert":null}""")).alert)
    }

    @Test fun aNoticeIsShownWithoutRingingAndPutAway() = runTest {
        val w = RingWatcher(FakeRing(), backgroundScope)
        val e = assertIs<RingEvent.Notice>(RingEvent.parse("call_notice", obj(ringJson)))
        w.apply(e)
        assertTrue(w.ringing.value.isEmpty())
        assertEquals(listOf("community-7f3a"), w.notices.value.map { it.room })
        w.dismissNotice("community-7f3a")
        assertTrue(w.notices.value.isEmpty())
    }

    @Test fun aNoticeGoesByItselfAfterAWhile() = runTest {
        val w = RingWatcher(FakeRing(), backgroundScope)
        w.apply(RingEvent.Notice(ring("a")))
        kotlinx.coroutines.delay(RingWatcher.NOTICE_SHOW_MS + 1)
        assertTrue(w.notices.value.isEmpty())
    }

    @Test fun theCallerSeesWhoWasTold() = runTest {
        val t = FakeCall()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text(
            """{"type":"notified","members":[{"member":"native-bob","person":"bob","state":"notified"}]}""",
        ))
        runCurrent()
        assertEquals(mapOf("bob" to RungState.NOTIFIED), assertIs<CallState.InCall>(s.state.value).rung)
    }

    // ── Tiles: one per other person's node, never you (CIRISServer 0.5.255 `in_call`) ──

    /** The two-node ring run: three tiles in a two-person call, two of them persons from the attendance record. */
    @Test fun theAttendanceRecordIsNotTheTiles() {
        val a = CallJoinAnswer.parse(obj("""{"call_id":"c","attendees":["bob-person","me-person","native-bob"],
            "in_call":{"me":{"node":"native-me","person":"me-person"},
                       "people":[{"person":"bob-person","nodes":["native-bob"],"connected":true}]}}"""))
        val tiles = CallSession.tilesOf(a)
        assertEquals(setOf("native-bob"), tiles.keys)
        assertEquals("bob-person", tiles["native-bob"]?.person)
        assertEquals("native-me", a.inCall?.meNode)
    }

    /** CIRISServer 0.5.255 vectors, events.in_call_example (fe941545). */
    @Test fun theVectorsInCallParses() {
        val a = CallJoinAnswer.parse(obj("""{"call_id":"c","in_call":{"me":{"node":"native-alice-ubcv3slgha",
            "person":"alice-person-user-dep4jeokqy"},"people":[{"person":"bob-person-user-n7utwedh3z",
            "nodes":["native-bob-v5lo2uulck"],"connected":true}]}}"""))
        assertEquals(InCallPeople("native-alice-ubcv3slgha", "alice-person-user-dep4jeokqy",
            listOf(InCallPerson("bob-person-user-n7utwedh3z", listOf("native-bob-v5lo2uulck"), true))), a.inCall)
        // GET call state carries it under `joined`.
        assertEquals("native-alice-ubcv3slgha",
            CallJoinAnswer.parse(obj("""{"joined":{"in_call":{"me":{"node":"native-alice-ubcv3slgha"},"people":[]}}}""")).inCall?.meNode)
    }

    @Test fun someoneNotYetSeenIsATileUntilTheirNodeJoins() = runTest {
        val t = object : CallTransport {
            val socket = FakeSocket()
            override suspend fun join(room: String, video: Boolean) = CallJoinAnswer(
                "c1", "s-me", 1, 244, null, emptyList(),
                inCall = InCallPeople("native-me", "me-person", listOf(InCallPerson("bob-person", emptyList(), false))),
            )
            override suspend fun leave(room: String) = Unit
            override suspend fun openFrames(room: String): CallSocket = socket
        }
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        assertEquals(setOf("bob-person"), assertIs<CallState.InCall>(s.state.value).attendees.keys)
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_joined","member":"native-bob","person":"bob-person"}"""))
        runCurrent()
        assertEquals(setOf("native-bob"), assertIs<CallState.InCall>(s.state.value).attendees.keys)
    }

    @Test fun beforeInCallTheAttendeeNodesAreTheTiles() {
        val a = CallJoinAnswer.parse(obj("""{"call_id":"c","attendees":["bob-person","me-person"],
            "attendee_people":[{"member":"native-bob","person":"bob-person"}]}"""))
        assertEquals(setOf("native-bob"), CallSession.tilesOf(a).keys)
    }

    private class InCallTransport : CallTransport {
        val socket = FakeSocket()
        override suspend fun join(room: String, video: Boolean) = CallJoinAnswer(
            "c1", "s-me", 1, 244, null, listOf("me-person"),
            inCall = InCallPeople("native-me", "me-person", emptyList()),
        )
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String): CallSocket = socket
    }

    @Test fun yourOwnAttendanceIsNeverATile() = runTest {
        val t = InCallTransport()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_joined","member":"native-me","person":"me-person"}"""))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_joined","member":"native-bob","person":"bob-person"}"""))
        runCurrent()
        assertEquals(setOf("native-bob"), assertIs<CallState.InCall>(s.state.value).attendees.keys)
    }

    /** Edge 45.3 via CIRISServer 0.5.255: `keyframe_wanted {stream_id}` on the socket carrying the stream. */
    @Test fun aKeyframeRequestReachesTheSession() = runTest {
        val t = FakeCall()
        val s = CallSession("r", t, backgroundScope)
        val asked = mutableListOf<String>()
        backgroundScope.launch { s.keyframeWanted.collect { asked += it.streamId } }
        s.join(video = true); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"keyframe_wanted","stream_id":"${"ab".repeat(32)}"}"""))
        runCurrent()
        assertEquals(listOf("ab".repeat(32)), asked)
        // Not state: the call is unchanged by it.
        assertIs<CallState.InCall>(s.state.value)
    }

    /**
     * The two-node run on 0.5.255 fe941545: attendee_joined names the PERSON, the media's
     * publisher is the NODE. One tile per person, carrying that node's media.
     */
    @Test fun onePersonIsOneTileWhateverKeysArrive() = runTest {
        val t = FakeCall()
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"attendee_joined","member":"bob-person","person":"bob-person"}"""))
        t.socket.inbox.send(CallSocketMessage.Text("""{"type":"in_call","me":{"node":"native-me","person":"me-person"},
            "people":[{"person":"bob-person","nodes":["native-bob"],"connected":true}]}"""))
        runCurrent()
        t.socket.inbox.send(CallSocketMessage.Binary(CallFrames.encode(
            ReceivedFrame(CallFrames.CODEC_OPAQUE, Layer.BASE, "native-bob", ByteArray(32) { 1 }, 1uL, 1uL, byteArrayOf(0x78)),
        )))
        runCurrent()
        val tiles = CallSession.tilesFor(assertIs<CallState.InCall>(s.state.value))
        assertEquals(listOf("native-bob"), tiles.map { it.member })
        assertEquals("bob-person", tiles.single().person)
    }

    @Test fun someoneWhoseNodeIsNotYetHeardIsStillATile() {
        val call = CallState.InCall("c", "s", 1, 244, null, attendees = emptyMap(),
            people = listOf(InCallPerson("bob-person", emptyList(), false)))
        assertEquals(listOf("bob-person"), CallSession.tilesFor(call).map { it.member })
    }

    /** 0.5.255 d5db8ffd: a decliner stays in in_call for a minute with no node; they are not "connecting". */
    @Test fun someoneWhoDeclinedIsNoTile() {
        val call = CallState.InCall("c", "s", 1, 244, null, attendees = emptyMap(),
            people = listOf(InCallPerson("bob-person", emptyList(), false)),
            rung = mapOf("bob-person" to RungState.DECLINED))
        assertTrue(CallSession.tilesFor(call).isEmpty())
    }

    @Test fun mediaFromANodeNoPersonListsYetIsNotHidden() {
        val call = CallState.InCall("c", "s", 1, 244, null,
            attendees = mapOf("native-cat" to Attendee("native-cat")),
            people = listOf(InCallPerson("bob-person", listOf("native-bob"), true)))
        assertEquals(listOf("native-bob", "native-cat"), CallSession.tilesFor(call).map { it.member })
    }

    // ── Reach before calling (CIRISServer 0.5.255 + edge 45.3, plan 2.3) ──

    @Test fun theVectorsReachParses() {
        val r = ReachMember.parseList(obj("""{"reach":{"view":"this_node","members":[{"member":"bob-person-user-n7utwedh3z",
            "person":"bob-person-user-n7utwedh3z","nodes":["native-bob-v5lo2uulck"],"in_call":false,
            "last_heard_ms_ago":412000,"reachable_now":null,"reach_state":"unknown"}]}}"""))
        assertEquals(listOf(ReachMember("bob-person-user-n7utwedh3z", listOf("native-bob-v5lo2uulck"), false, 412000, null, "unknown")), r)
        assertNull(ReachMember.parseList(obj("""{"joined":{}}""")))
    }

    private fun reach(now: Boolean?, ago: Long?, inCall: Boolean = false) = ReachMember("p", emptyList(), inCall, ago, now, null)

    @Test fun eachReachSaysOneSentence() {
        assertEquals("mobile.call_reach_in_call" to null, ai.ciris.mobile.shared.ui.screens.reachLine(reach(false, 5, inCall = true)))
        assertEquals("mobile.call_reach_now" to null, ai.ciris.mobile.shared.ui.screens.reachLine(reach(true, 412000)))
        // Francesco's node, off the network for days: said before the call, not after it.
        assertEquals("mobile.call_reach_not_now_heard_days" to 5L,
            ai.ciris.mobile.shared.ui.screens.reachLine(reach(false, 5L * 86_400_000)))
        assertEquals("mobile.call_reach_heard_min" to 6L, ai.ciris.mobile.shared.ui.screens.reachLine(reach(null, 412000)))
        // A day and a half is hours, so "days" is never one.
        assertEquals("mobile.call_reach_not_now_heard_hours" to 36L,
            ai.ciris.mobile.shared.ui.screens.reachLine(reach(false, 36L * 3_600_000)))
        assertEquals("mobile.call_reach_not_now" to null, ai.ciris.mobile.shared.ui.screens.reachLine(reach(false, null)))
        assertEquals("mobile.call_reach_unknown" to null, ai.ciris.mobile.shared.ui.screens.reachLine(reach(null, null)))
    }

    @Test fun anUnknownRungStateIsOther() {
        assertEquals(RungState.OTHER, RungState.of("teleported"))
    }
}
