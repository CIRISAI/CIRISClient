package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Sharing a screen or window as its own stream (CSD-134). */
@OptIn(ExperimentalCoroutinesApi::class)
class CallShareTest {
    private class Sock : CallSocket {
        val inbox = Channel<CallSocketMessage>(Channel.UNLIMITED)
        val sent = mutableListOf<ByteArray>()
        override val incoming: Flow<CallSocketMessage> = inbox.receiveAsFlow()
        override fun send(bytes: ByteArray) { sent += bytes }
        override fun close() { inbox.close() }
    }

    private open class NoShare : CallTransport {
        override suspend fun join(room: String, video: Boolean) = error("unused")
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String) = error("unused")
    }

    private class Sharing : NoShare() {
        val sock = Sock()
        var stopped = 0
        override suspend fun startShare(room: String) = CallShareAnswer("ab".repeat(32), 244)
        override suspend fun openShareFrames(room: String): CallSocket = sock
        override suspend fun stopShare(room: String) { stopped++ }
    }

    /** A node before Edge 45.1 has no share route: the refusal is said by name. */
    @Test fun aNodeWithoutTheRouteRefusesByName() = runTest {
        val share = CallShare("r", NoShare(), backgroundScope)
        share.start(); runCurrent()
        assertEquals(CallShare.State.Refused(CallTransport.SHARE_UNAVAILABLE), share.state.value)
    }

    @Test fun aShareSendsOnItsOwnSocketAndStops() = runTest {
        val t = Sharing()
        val share = CallShare("r", t, backgroundScope)
        share.start(); runCurrent()
        assertIs<CallShare.State.Sharing>(share.state.value)
        val small = OutgoingFrame(0x04, Layer.BASE, ByteArray(100))
        val big = OutgoingFrame(0x04, Layer.BASE, ByteArray(5_000))
        assertTrue(share.publish(small))
        assertFalse(share.publish(big), "over the budget before the node fragments")
        t.sock.inbox.send(CallSocketMessage.Text("""{"type":"ready","frame_budget_bytes":244,"fragmenting":true}""")); runCurrent()
        assertTrue(share.publish(big), "a fragmenting node takes a whole frame")
        assertEquals(2, t.sock.sent.size)
        share.stop(); runCurrent()
        assertEquals(1, t.stopped)
        assertEquals(CallShare.State.Stopped, share.state.value)
    }

    /** Refused on its own socket, for whatever reason: nothing more goes out, and the socket's end does not say "stopped" over it. */
    @Test fun aShareRefusedWhileItGoesSendsNothingMore() = runTest {
        val t = Sharing()
        val share = CallShare("r", t, backgroundScope)
        share.start(); runCurrent()
        t.sock.inbox.send(CallSocketMessage.Text("""{"type":"publish_refused","reason":"call_error"}""")); runCurrent()
        assertIs<CallShare.State.Sharing>(share.state.value, "without a reason_id it is about one frame")
        t.sock.inbox.send(CallSocketMessage.Text("""{"type":"publish_refused","reason":"x","reason_id":"call.of_tomorrow","cause":"call.video_device_limit","max_people":3}"""))
        t.sock.inbox.send(CallSocketMessage.Closed(null)); runCurrent()
        assertEquals(CallShare.State.Refused("call.of_tomorrow", "call.video_device_limit", 3), share.state.value)
        assertFalse(share.publish(OutgoingFrame(0x04, Layer.BASE, ByteArray(100))))
        assertEquals(1, t.stopped)
        assertTrue(t.sock.sent.isEmpty())
    }

    /** Receivers learn of a share on the main socket: a second tile, keyed by its stream. */
    @Test fun aMembersShareIsItsOwnTile() {
        val e = CallEvent.parse("""{"type":"share_started","member":"node-ada","stream_id":"${"cd".repeat(32)}","person":"ada"}""")
        assertEquals(CallEvent.ShareStarted("node-ada", "cd".repeat(32), "ada"), e)
        assertEquals(CallEvent.ShareStopped("node-ada", "cd".repeat(32)), CallEvent.parse("""{"type":"share_stopped","member":"node-ada","stream_id":"${"cd".repeat(32)}","left":"left"}"""))
    }

    private class Silent(val failStart: Boolean = false, val failStop: Boolean = false) : NoShare() {
        val sock = Sock()
        var stopped = 0
        override suspend fun startShare(room: String): CallShareAnswer {
            if (failStart) throw RuntimeException("timeout")
            return CallShareAnswer("ab".repeat(32), 244)
        }
        override suspend fun openShareFrames(room: String): CallSocket = sock
        override suspend fun stopShare(room: String) { stopped++; if (failStop) throw RuntimeException("timeout") }
    }

    /** A start with no answer is not sharing and is not stuck at Starting; the call is read again. */
    @Test fun aStartWithNoAnswerIsNotKnownAndReadsTheCallAgain() = runTest {
        var reread = 0
        val share = CallShare("r", Silent(failStart = true), backgroundScope, reread = { reread++ })
        share.start(); runCurrent()
        assertEquals(CallShare.State.NotKnown, share.state.value)
        assertEquals(1, reread)
        assertFalse(share.publish(OutgoingFrame(0x04, Layer.BASE, ByteArray(10))))
    }

    /** Stop is local first: the socket is closed and nothing is sent, whatever the node answers. */
    @Test fun aStopTheNodeDidNotAnswerStillStopsSendingHere() = runTest {
        val t = Silent(failStop = true)
        var reread = 0
        val share = CallShare("r", t, backgroundScope, reread = { reread++ })
        share.start(); runCurrent()
        assertTrue(share.publish(OutgoingFrame(0x04, Layer.BASE, ByteArray(10))))
        share.stop(); runCurrent()
        assertEquals(CallShare.State.Stopped, share.state.value)
        assertFalse(share.publish(OutgoingFrame(0x04, Layer.BASE, ByteArray(10))), "nothing is sent after stop")
        assertTrue(share.stopUnconfirmed.value)
        assertEquals(1, reread)
    }

    private class Refusing(val reasonId: String) : NoShare() {
        val sock = Sock()
        override suspend fun startShare(room: String) = CallShareAnswer("ab".repeat(32), 244)
        override suspend fun openShareFrames(room: String): CallSocket = sock
        override suspend fun stopShare(room: String) { throw CallRefusal(reasonId) }
    }

    /**
     * 0.6 ends a share when its frames socket closes, and this device closes it before the
     * DELETE, so the DELETE can find no share (409 `call.no_share`, live5 calls-2d): stopped.
     */
    // csd-case: CSD-134 share_stop=done
    @Test fun aStopAnsweredNoShareIsStopped() = runTest {
        var reread = 0
        val share = CallShare("r", Refusing(CallTransport.NO_SHARE), backgroundScope, reread = { reread++ })
        share.start(); runCurrent()
        share.stop(); runCurrent()
        assertEquals(CallShare.State.Stopped, share.state.value)
        assertFalse(share.stopUnconfirmed.value, "call.no_share is the stop's own outcome, not a failure")
        assertEquals(0, reread)
    }

    /** Any other refusal of the stop is not a confirmed stop: said, and the call read again. */
    // csd-case: CSD-134 share_stop=refused
    @Test fun aStopRefusedOtherwiseIsNotConfirmed() = runTest {
        var reread = 0
        val share = CallShare("r", Refusing("call.not_in_call"), backgroundScope, reread = { reread++ })
        share.start(); runCurrent()
        share.stop(); runCurrent()
        assertEquals(CallShare.State.Stopped, share.state.value)
        assertTrue(share.stopUnconfirmed.value)
        assertEquals(1, reread)
    }

    @Test fun aStopWhileTheStartIsInFlightNeverComesBackAsSharing() = runTest {
        val share = CallShare("r", Silent(), backgroundScope)
        share.start()          // not yet run: still Starting
        share.stop(); runCurrent()
        assertEquals(CallShare.State.Stopped, share.state.value)
    }
}
