package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.models.federation.CommunityRoomList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CSD-134 §2.3: a call already running in a room, and Join (CIRISClient#509). The frames
 * and the list are the ones two 0.7.1 nodes sent (2026-12-17), with the keys shortened.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveCallsTest {

    private class Node(var listed: List<LiveCall>? = emptyList()) : RingTransport {
        var reads = 0
        var fail = false
        override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) = Unit
        override suspend fun ringingNow(): List<IncomingRing> = emptyList()
        override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer = DeclineAnswer.NotRinging
        override suspend fun liveCalls(): List<LiveCall>? {
            reads++
            if (fail) error("503")
            return listed
        }
    }

    private fun TestScope.watcher(node: RingTransport) = RingWatcher(node, backgroundScope)
    private fun event(name: String, json: String) = RingEvent.parse(name, Json.parseToJsonElement(json) as JsonObject)

    // ── what the node says ──────────────────────────────────────────────────

    @Test fun theEventsParseAsTheNodeSendsThem() {
        assertEquals(RingEvent.CallLive("group-r", false, null), event("call_live", """{"people":null,"room":"group-r","type":"call_live","video":false}"""))
        assertEquals(RingEvent.CallLive("group-r", true, 3), event("call_live", """{"people":3,"room":"group-r","video":true}"""))
        assertEquals(RingEvent.CallOver("group-r"), event("call_over", """{"room":"group-r","type":"call_over"}"""))
        assertNull(event("call_live", """{"video":true}"""), "no room: skipped")
        assertNull(event("call_moved", """{"room":"group-r"}"""), "an unknown event is skipped")
    }

    @Test fun theRoomListsCallMemberIsRead() {
        val json = Json { ignoreUnknownKeys = true }
        val list = json.decodeFromString(
            CommunityRoomList.serializer(),
            """{"communities":[
                {"community_id":"group-r","my_key_id":"rk-me","call":{"joined_here":false,"live":true,"opened_by":"rk-ada","people":null,"since_ms":1797553930207,"video":false,"later":"member"}},
                {"community_id":"group-quiet","my_key_id":"rk-me","call":null},
                {"community_id":"group-old"}
            ]}""",
        )
        val call = list.communities[0].call!!
        assertTrue(call.live)
        assertEquals("rk-ada", call.openedBy)
        assertEquals(false, call.joinedHere)
        assertNull(call.people)
        assertNull(list.communities[1].call)
        assertNull(list.communities[2].call, "a node that sends no `call` member")
    }

    // ── what this device holds ──────────────────────────────────────────────

    @Test fun anAppThatOpensDuringACallLearnsOfItFromTheList() = runTest {
        // The node's stream says nothing about a call that began before the stream opened.
        val node = Node(listOf(LiveCall("group-r", video = false, openedBy = "rk-ada")))
        val w = watcher(node)
        w.apply(RingEvent.Now(emptyList())); runCurrent()
        assertEquals(setOf("group-r"), w.live.value.keys)
        assertEquals(emptyList(), w.ringing.value, "a live call is not a ring")
    }

    @Test fun aCallThatBeginsIsHeldAndTheListSaysWhoOpenedIt() = runTest {
        val node = Node(emptyList())
        val w = watcher(node)
        w.apply(RingEvent.Now(emptyList())); runCurrent()
        node.listed = listOf(LiveCall("group-r", video = true, openedBy = "rk-me", mine = true))
        w.apply(RingEvent.CallLive("group-r", video = true, people = null)); runCurrent()
        assertEquals(LiveCall("group-r", video = true, openedBy = "rk-me", mine = true), w.live.value["group-r"])
    }

    @Test fun whenTheNodeSaysItIsOverItGoes() = runTest {
        val node = Node(listOf(LiveCall("group-r", false), LiveCall("group-s", false)))
        val w = watcher(node)
        w.apply(RingEvent.Now(emptyList())); runCurrent()
        w.apply(RingEvent.CallOver("group-r")); runCurrent()
        assertEquals(setOf("group-s"), w.live.value.keys)
    }

    @Test fun aListReadBeforeTheCallEndedDoesNotBringItBack() = runTest {
        // call_live starts a list read; call_over arrives before the read answers with the older word.
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = object : RingTransport {
            override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) = Unit
            override suspend fun ringingNow(): List<IncomingRing> = emptyList()
            override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer = DeclineAnswer.NotRinging
            override suspend fun liveCalls(): List<LiveCall> {
                gate.await()
                return listOf(LiveCall("group-r", false, openedBy = "rk-ada"), LiveCall("group-s", false))
            }
        }
        val w = watcher(slow)
        w.apply(RingEvent.CallLive("group-r", video = false, people = null)); runCurrent()
        w.apply(RingEvent.CallOver("group-r")); runCurrent()
        gate.complete(Unit); runCurrent()
        assertEquals(setOf("group-s"), w.live.value.keys)
    }

    @Test fun aListThatCannotBeReadKeepsWhatTheEventSaid() = runTest {
        val node = Node().apply { fail = true }
        val w = watcher(node)
        w.apply(RingEvent.CallLive("group-r", video = false, people = 2)); runCurrent()
        assertEquals(LiveCall("group-r", video = false, people = 2), w.live.value["group-r"])
        assertTrue(node.reads >= 1)
    }

    @Test fun aNodeThatListsNoCallsStillSaysThemByEvent() = runTest {
        // The default transport answers null: nothing listed, nothing replaced.
        val bare = object : RingTransport {
            override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) = Unit
            override suspend fun ringingNow(): List<IncomingRing> = emptyList()
            override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer = DeclineAnswer.NotRinging
        }
        val w = watcher(bare)
        w.apply(RingEvent.CallLive("group-r", video = false, people = null)); runCurrent()
        assertEquals(setOf("group-r"), w.live.value.keys)
        w.apply(RingEvent.Now(emptyList())); runCurrent()
        assertEquals(setOf("group-r"), w.live.value.keys)
    }

    @Test fun theStreamFallingBehindReadsTheListAgain() = runTest {
        val node = Node(listOf(LiveCall("group-r", false)))
        val w = watcher(node)
        w.apply(RingEvent.Now(emptyList())); runCurrent()
        node.listed = emptyList()
        w.apply(RingEvent.Resync); runCurrent()
        assertEquals(emptyMap(), w.live.value)
    }

    @Test fun stoppingForgetsThem() = runTest {
        val w = watcher(Node(listOf(LiveCall("group-r", false))))
        w.apply(RingEvent.Now(emptyList())); runCurrent()
        w.stop()
        assertEquals(emptyMap(), w.live.value)
    }

    // ── the bar ─────────────────────────────────────────────────────────────

    private val live = mapOf(
        "group-r" to LiveCall("group-r", video = false, openedBy = "rk-ada"),
        "group-v" to LiveCall("group-v", video = true, openedBy = "rk-ada"),
        "group-mine" to LiveCall("group-mine", video = false, openedBy = "rk-me", mine = true),
        "group-here" to LiveCall("group-here", video = false, openedBy = "rk-ada", joinedHere = true),
    )

    private fun bar(room: String?, inCall: String? = null, ringing: Set<String> = emptySet(), devices: Boolean = false) =
        LiveCalls.barFor(room, live, inCall, ringing, devices)

    @Test fun aRoomWithACallRunningOffersJoin() {
        assertEquals(LiveCallBar("group-r", video = false, mine = false, canJoin = true), bar("group-r"))
        assertEquals(LiveCallBar("group-v", video = true, mine = false, canJoin = true), bar("group-v"))
    }

    @Test fun noBarOutsideARoomOrInARoomWithNoCall() {
        assertNull(bar(null))
        assertNull(bar("group-quiet"))
    }

    @Test fun noBarWhileThisDeviceIsInThatCall() {
        assertNull(bar("group-r", inCall = "group-r"))
        assertNull(bar("group-here"), "the node says this device is in it")
    }

    @Test fun inAnotherRoomsCallTheBarStillOffersJoin() {
        // Join then goes through the second-call question, as the room's Call button does.
        assertEquals(true, bar("group-r", inCall = "group-other")?.canJoin)
    }

    @Test fun noBarWhileThatRoomRingsOrIsAnnouncedHere() {
        // The banner already has Answer or Join for it.
        assertNull(bar("group-r", ringing = setOf("group-r")))
        assertEquals(true, bar("group-r", ringing = setOf("group-other"))?.canJoin)
    }

    @Test fun aCallThisPersonStartedIsJoinedFromASecondDeviceOnlyWhereTheNodeSaysDevicesJoinBythemselves() {
        // 0.7.1: no `chat:call:devices`. The bar says the call is theirs and offers nothing.
        assertEquals(LiveCallBar("group-mine", video = false, mine = true, canJoin = false), bar("group-mine", devices = false))
        assertEquals(LiveCallBar("group-mine", video = false, mine = true, canJoin = true), bar("group-mine", devices = true))
        // Someone else's call needs no such feature.
        assertEquals(true, bar("group-r", devices = false)?.canJoin)
    }
}
