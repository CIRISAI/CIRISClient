package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * CSD-134 §2.6: a keyframe of this device's own video when a link comes up, at most one a
 * second. The session says which links came up; [KeyframeAsks] is the limit.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KeyframeAsksTest {

    @Test fun theFirstWantIsAskedAtOnce() = runTest {
        var asked = 0
        val asks = KeyframeAsks(backgroundScope) { asked++ }
        runCurrent()
        assertEquals(0, asked, "nothing is asked that was not wanted")
        asks.want(); runCurrent()
        assertEquals(1, asked)
        advanceTimeBy(10_000); runCurrent()
        assertEquals(1, asked, "one want is one keyframe")
    }

    @Test fun severalWantsInASecondAreOneMoreAskWhenItIsOver() = runTest {
        var asked = 0
        val asks = KeyframeAsks(backgroundScope) { asked++ }
        asks.want(); runCurrent()
        advanceTimeBy(100); asks.want()
        advanceTimeBy(100); asks.want()
        advanceTimeBy(100); asks.want(); runCurrent()
        assertEquals(1, asked, "none inside the second")
        advanceTimeBy(KeyframeAsks.EVERY_MS); runCurrent()
        assertEquals(2, asked, "the three that came after the first keyframe left get one between them")
        advanceTimeBy(10_000); runCurrent()
        assertEquals(2, asked)
    }

    @Test fun aWantAfterTheLimitIsAskedAtOnceAgain() = runTest {
        var asked = 0
        val asks = KeyframeAsks(backgroundScope) { asked++ }
        asks.want(); runCurrent()
        advanceTimeBy(KeyframeAsks.EVERY_MS + 1); runCurrent()
        asks.want(); runCurrent()
        assertEquals(2, asked)
    }

    @Test fun aSteadyStreamOfWantsIsOneAskASecond() = runTest {
        var asked = 0
        val asks = KeyframeAsks(backgroundScope) { asked++ }
        repeat(45) { asks.want(); advanceTimeBy(100); runCurrent() } // four and a half seconds of a flapping link
        assertEquals(5, asked, "at 0, 1, 2, 3 and 4 s")
    }

    // ── what the session says ────────────────────────────────────────────────

    private class FakeSocket : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) = Unit
        override fun close() { inbox.close() }
    }

    private class FakeTransport : CallTransport {
        val socket = FakeSocket()
        override suspend fun join(room: String, video: Boolean) = CallJoinAnswer(
            callId = "c1", streamId = "s-me", epoch = 0, frameBudgetBytes = 1200, serviceTier = null, attendees = emptyList(),
            inCall = InCallPeople(
                meNode = "node-me", mePerson = "rk-me",
                people = listOf(InCallPerson("rk-ada", listOf("node-a"), connected = true)),
                roomKeyed = true,
            ),
            legs = setOf("node-a"),
        )
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String): CallSocket = socket
    }

    @Test fun theSessionNamesEachLinkThatComesUp() = runTest {
        val t = FakeTransport()
        val s = CallSession("r", t, backgroundScope)
        val ups = mutableListOf<String>()
        val back = mutableListOf<String>()
        backgroundScope.launch { s.linkUp.collect { ups += it } }
        backgroundScope.launch { s.linkBack.collect { back += it } }
        s.join(video = true); runCurrent()
        assertIs<CallState.InCall>(s.state.value)
        fun say(json: String) { t.socket.inbox.trySend(CallSocketMessage.Text(json)); runCurrent() }
        fun nobody() = s.everyLinkClosed(assertIs<CallState.InCall>(s.state.value))

        say("""{"type":"leg_up","member":"rk-ada","node":"node-a","path":"direct","opened_ms":40}""")
        assertEquals(listOf("node-a"), ups, "every leg_up, also for a node already counted as linked")
        say("""{"type":"leg_down","member":"rk-ada","node":"node-a","cause":"link_closed","up_for_ms":10}""")
        assertEquals(listOf("node-a"), ups, "a link going down is not one coming up")
        assertEquals(emptyList(), back, "the first one was no return")
        assertEquals(true, nobody(), "the only link closed")
        // A path change can be all that arrives of an up (the node keeps one leg event per node).
        say("""{"type":"leg_path_changed","member":"rk-ada","node":"node-a","from":"forwarded","to":"direct"}""")
        assertEquals(listOf("node-a", "node-a"), ups)
        // A path change on a link that was up all along is not a new link.
        say("""{"type":"leg_path_changed","member":"rk-ada","node":"node-a","from":"direct","to":"forwarded"}""")
        assertEquals(listOf("node-a", "node-a"), ups)
        say("""{"type":"leg_up","member":"rk-sam","node":"node-s","path":"direct","opened_ms":40}""")
        assertEquals(listOf("node-a", "node-a", "node-s"), ups)
        assertEquals(listOf("node-a"), back, "one had closed and came back, one was new")
        say("""{"type":"leg_down","member":"rk-sam","node":"node-s","cause":"link_closed","up_for_ms":10}""")
        assertEquals(false, nobody(), "one of two")
        say("""{"type":"leg_up","member":"rk-sam","node":"node-s","path":"direct","opened_ms":40}""")
        assertEquals(listOf("node-a", "node-s"), back)
    }
}
