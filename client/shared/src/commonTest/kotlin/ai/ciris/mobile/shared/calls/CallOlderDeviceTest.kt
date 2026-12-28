package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.calls.stage.NoticeFacts
import ai.ciris.mobile.shared.calls.stage.NoticeKind
import ai.ciris.mobile.shared.calls.stage.rank
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **A device whose CIRIS is too old for a call of three is said, and only then** (CSD-134 §2.7, CIRISServer#1136). `in_call` is written as
 * 0.7.9 sends it (`src/call_routes.rs`), `member_older` as its issue says: no server sends that one yet.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CallOlderDeviceTest {
    private class FakeSocket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) = Unit
        override fun close() { inbox.close() }
    }

    private class FakeTransport(var answer: CallJoinAnswer) : CallTransport {
        val sockets = mutableListOf<FakeSocket>()
        override suspend fun join(room: String, video: Boolean): CallJoinAnswer = answer
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String): CallSocket = FakeSocket().also { sockets += it }
    }

    /** Who is in the call: this person's other devices, and the others with theirs. */
    private fun inCall(mine: List<String>?, vararg others: Pair<String, List<String>>): String {
        fun list(l: List<String>) = l.joinToString(",", "[", "]") { "\"$it\"" }
        return """{"me":{"node":"me-1","person":"me"${mine?.let { ""","other_devices":${list(it)}""" }.orEmpty()}},"people":[""" +
            others.joinToString(",") { (p, n) -> """{"person":"$p","nodes":${list(n)},"connected":true}""" } + "]}"
    }

    private fun answer(inCall: String?) = CallJoinAnswer.parse(
        Json.parseToJsonElement("""{"call_id":"c","stream_id":"s","epoch":1,"frame_budget_bytes":1200,"attendees":[]${inCall?.let { ""","in_call":$it""" }.orEmpty()}}""").jsonObject,
    )

    private fun TestScope.joined(inCall: String?): Pair<CallSession, FakeTransport> {
        val t = FakeTransport(answer(inCall))
        val s = CallSession("r", t, backgroundScope)
        s.join(video = false); runCurrent()
        assertIs<CallState.InCall>(s.state.value)
        return s to t
    }

    private fun TestScope.say(t: FakeTransport, vararg json: String) { json.forEach { t.sockets.last().inbox.trySend(CallSocketMessage.Text(it)) }; runCurrent() }
    private fun changed(inCall: String) = """{"type":"in_call",""" + inCall.drop(1)
    private fun older(node: String, says: String = """"older":true,"what":["joins_out_of_turn"]""", member: String = "m") = """{"type":"member_older","member":"$member","node":"$node",$says}"""

    private fun CallSession.call() = assertIs<CallState.InCall>(state.value, "the call goes on")
    private fun CallSession.said(): OlderDevices? = call().olderSaid.also { said ->
        assertEquals(said != null, rank(call(), NoticeFacts()).any { it.kind == NoticeKind.OLDER_DEVICE }, "the line stands where there is something to say")
    }

    private val ada = OlderDevices(own = false, people = listOf("ada"))

    @Test fun threePeopleReadWhoseItIsAndTwoDoNot() = runTest {
        val (s, t) = joined(inCall(emptyList(), "ada" to listOf("ada-1")))
        say(t, older("ada-1"))
        assertNull(s.said(), "a call of two has not this fault")
        // The third comes, and it is said; they leave again, and it is not.
        say(t, changed(inCall(emptyList(), "ada" to listOf("ada-1"), "bo" to listOf("bo-1"))))
        assertEquals(ada, s.said())
        say(t, changed(inCall(emptyList(), "ada" to listOf("ada-1"))))
        assertNull(s.said())
    }

    /** Devices count and not people: the same two people, with a second device of one of them, or of this person. */
    @Test fun twoPeopleWithThreeDevicesReadItToo() = runTest {
        val (s, t) = joined(inCall(emptyList(), "ada" to listOf("ada-1", "ada-2")))
        say(t, older("ada-1"))
        assertEquals(ada, s.said())
        val (mine, u) = joined(inCall(listOf("me-2"), "ada" to listOf("ada-1")))
        say(u, older("ada-1"))
        assertEquals(ada, mine.said()); assertEquals(3, mine.call().devicesInCall)
        // Two people with two devices: nothing.
        val (two, v) = joined(inCall(emptyList(), "ada" to listOf("ada-1")))
        say(v, older("ada-1"))
        assertNull(two.said()); assertEquals(2, two.call().devicesInCall)
    }

    /** `other_devices` counts as none where it isn't sent; with no `in_call` at all nothing is counted. */
    @Test fun whatIsNotSentIsNotCounted() = runTest {
        val (s, t) = joined(inCall(null, "ada" to listOf("ada-1")))
        say(t, older("ada-1"))
        assertEquals(2, s.call().devicesInCall); assertNull(s.said())
        val (none, u) = joined(null)
        say(u, older("ada-1"))
        assertEquals(0, none.call().devicesInCall); assertNull(none.said())
    }

    @Test fun oneLineCoversEverybodyAndEachPersonOnce() = runTest {
        val (s, t) = joined(inCall(listOf("me-2"), "ada" to listOf("ada-1", "ada-2"), "bo" to listOf("bo-1")))
        say(t, older("ada-1"), older("ada-2"))
        assertEquals(ada, s.said())
        say(t, older("bo-1"))
        assertEquals(OlderDevices(own = false, people = listOf("ada", "bo")), s.said())
        say(t, older("me-2"))
        assertEquals(OlderDevices(own = true, people = listOf("ada", "bo")), s.said())
        assertEquals(1, rank(s.call(), NoticeFacts()).count { it.kind == NoticeKind.OLDER_DEVICE })
    }

    /** Whose a device is says `in_call`: until it lists the device there is nothing to say, whatever `member` names. */
    @Test fun aDeviceNobodyListsIsSaidOnceItIsListed() = runTest {
        val (s, t) = joined(inCall(emptyList(), "ada" to listOf("ada-1"), "bo" to listOf("bo-1")))
        say(t, older("cy-1", member = "ada"))
        assertNull(s.said())
        say(t, changed(inCall(emptyList(), "ada" to listOf("ada-1"), "bo" to listOf("bo-1"), "cy" to listOf("cy-1"))))
        assertEquals(listOf("cy"), s.said()?.people)
    }

    @Test fun itGoesWithTheDeviceAndIsSaidAnewIfItComesBack() = runTest {
        val all = inCall(listOf("me-2"), "ada" to listOf("ada-1", "ada-2"), "bo" to listOf("bo-1"))
        for (gone in listOf(
            """{"type":"attendee_device_left","member":"ada","node":"ada-1","left":"left"}""",
            """{"type":"attendee_left","member":"ada","person":"ada","node":"ada-1","left":"left"}""",
            changed(inCall(listOf("me-2"), "ada" to listOf("ada-2"), "bo" to listOf("bo-1"))),
        )) {
            val (s, t) = joined(all)
            say(t, older("ada-1"))
            assertEquals(ada, s.said())
            say(t, gone)
            assertNull(s.said(), gone)
            // It is listed again: maybe updated by now. The node says it if it is still so.
            say(t, changed(all))
            assertNull(s.said(), "$gone: nothing is known of one that has just come back")
            say(t, older("ada-1"))
            assertEquals(ada, s.said())
        }
    }

    /** To take it back no word is needed: with it, with another, with an empty list, without one. */
    @Test fun olderFalseAlwaysTakesItBack() = runTest {
        for (what in listOf(""","what":["joins_out_of_turn"]""", ""","what":["a_word_of_next_year"]""", ""","what":[]""", ""","what":null""", "")) {
            val (s, t) = joined(inCall(emptyList(), "ada" to listOf("ada-1"), "bo" to listOf("bo-1")))
            say(t, older("ada-1"), older("bo-1"))
            say(t, older("ada-1", """"older":false$what"""))
            assertEquals(listOf("bo"), s.said()?.people, "only that device's: $what")
        }
    }

    /** Another word, no word, and what is no message at all: nothing is said, and the call goes on. */
    @Test fun whatIsNotUnderstoodSaysNothingAndNeverDisturbsTheCall() = runTest {
        val (s, t) = joined(inCall(emptyList(), "ada" to listOf("ada-1"), "bo" to listOf("bo-1")))
        val before = s.call()
        for (odd in listOf(
            older("ada-1", """"older":true"""), older("ada-1", """"older":true,"what":[]"""), older("ada-1", """"older":true,"what":["a_word_of_next_year"]"""),
            older("ada-1", """"older":true,"what":"joins_out_of_turn""""), older("ada-1", """"older":true,"what":{"joins_out_of_turn":true}"""), older("ada-1", """"older":true,"what":[null,7,["joins_out_of_turn"]]"""),
            older("ada-1", """"older":"true","what":["joins_out_of_turn"]"""), older("ada-1", """"older":null,"what":["joins_out_of_turn"]"""), older("ada-1", """"what":["joins_out_of_turn"]"""),
            """{"type":"member_older","member":"ada","older":true,"what":["joins_out_of_turn"]}""", """{"type":"member_older","node":{"a":1},"older":true,"what":["joins_out_of_turn"]}""",
            """{"type":"member_older"}""", """{"type":"member_older","node":"ada-1","older":tr""",
        )) {
            say(t, odd)
            assertEquals(before, s.call(), odd)
        }
        // Words it knows among others it doesn't, and no `member`: it is said.
        say(t, """{"type":"member_older","node":"ada-1","older":true,"what":["a_word_of_next_year","joins_out_of_turn"],"version":"0.7.9"}""")
        assertEquals(ada, s.said())
    }

    /** A new socket starts with nothing, and so does the call this one gives way to. The node says it again. */
    @Test fun afterAReconnectNothingIsCarriedOver() = runTest {
        val (s, t) = joined(inCall(emptyList(), "ada" to listOf("ada-1"), "bo" to listOf("bo-1")))
        say(t, older("ada-1"))
        assertEquals(ada, s.said())
        s.leave(); runCurrent(); s.join(video = false); runCurrent()
        assertEquals(2, t.sockets.size)
        assertNull(s.said())
        say(t, older("ada-1"))
        assertEquals(ada, s.said())
    }

    @Test fun theNamesInInCallAreReadAsTheServerSendsThem() {
        val p = InCallPeople.parse(Json.parseToJsonElement(inCall(listOf("me-2", "me-3"), "ada" to listOf("ada-1"))).jsonObject)
        assertEquals(listOf("me-2", "me-3"), p.otherDevices)
        for (odd in listOf("null", "7", "\"me-2\"", "{}", "[null,3]")) {
            val o = InCallPeople.parse(Json.parseToJsonElement("""{"me":{"node":"me-1","person":"me","other_devices":$odd},"people":[]}""").jsonObject)
            assertTrue(o.otherDevices.isEmpty(), odd)
        }
    }
}
