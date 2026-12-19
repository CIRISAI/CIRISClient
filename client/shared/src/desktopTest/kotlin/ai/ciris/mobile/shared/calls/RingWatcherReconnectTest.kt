package ai.ciris.mobile.shared.calls

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * **What the node says now is read on every (re)connect, not only from the stream's frames**
 * (CSD-134 §2.2 and §2.3; CIRISClient#585). The owner's Linux and Windows call with
 * CIRISAgent 3.0.12: the ring stream went through a proxy that buffered it, so no frame
 * ever arrived and every attempt ended in a 120 s socket timeout. The live-call list was
 * read only on a frame, so it was never read (no `[live] listed` line in either log) and
 * the person who came to the room saw no "call in progress" bar; and a ring that began
 * while the stream was down was never shown.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RingWatcherReconnectTest {

    /** A node whose stream opens and then says nothing until it drops, as through a buffering proxy. */
    private class SilentStreamNode : RingTransport {
        var ringing: List<IncomingRing> = emptyList()
        var listed: List<LiveCall> = emptyList()
        var ringReads = 0
        var listReads = 0
        var drop = CompletableDeferred<Unit>()
        override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) {
            drop.await()
            drop = CompletableDeferred()
            error("Socket timeout has expired")
        }
        override suspend fun ringingNow(): List<IncomingRing> { ringReads++; return ringing }
        override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer = DeclineAnswer.NotRinging
        override suspend fun liveCalls(): List<LiveCall> { listReads++; return listed }
    }

    private fun ring(room: String) = IncomingRing(room, "c-$room", "n-$room", "p-$room", false, null)

    @Test fun aCallRunningWhenTheWatcherStartsIsShownWithoutAFrame() = runTest {
        val node = SilentStreamNode().apply { listed = listOf(LiveCall("group-r", video = true, openedBy = "rk-ada")) }
        val w = RingWatcher(node, backgroundScope)
        w.start(); runCurrent()
        assertEquals(setOf("group-r"), w.live.value.keys, "the live-call list was not read: no bar for a call in progress")
        w.stop()
    }

    @Test fun aRingThatBeganWhileDisconnectedIsShownAfterTheReconnect() = runTest {
        val node = SilentStreamNode()
        val w = RingWatcher(node, backgroundScope)
        w.start(); runCurrent()
        assertEquals(emptyList(), w.ringing.value)
        // The stream drops; while it is down, someone rings this room.
        node.ringing = listOf(ring("group-r"))
        node.drop.complete(Unit); runCurrent()
        advanceTimeBy(RingWatcher.MIN_WAIT_MS + 1); runCurrent()
        assertEquals(listOf("group-r"), w.ringing.value.map { it.room }, "a ring that began while disconnected was not shown")
        // And the call that began then is in the list read on the same reconnect.
        node.listed = listOf(LiveCall("group-r", video = false))
        node.drop.complete(Unit); runCurrent()
        advanceTimeBy(RingWatcher.MIN_WAIT_MS * 2 + 1); runCurrent()
        assertEquals(setOf("group-r"), w.live.value.keys)
        w.stop()
    }

    @Test fun aRingThatEndedWhileDisconnectedGoesAfterTheReconnect() = runTest {
        val node = SilentStreamNode().apply { ringing = listOf(ring("group-r")) }
        val w = RingWatcher(node, backgroundScope)
        w.start(); runCurrent()
        assertEquals(listOf("group-r"), w.ringing.value.map { it.room }, "a ring already going when the watcher started was not shown")
        node.ringing = emptyList()
        node.drop.complete(Unit); runCurrent()
        advanceTimeBy(RingWatcher.MIN_WAIT_MS + 1); runCurrent()
        assertEquals(emptyList(), w.ringing.value, "a ring that ended while disconnected lingered")
        w.stop()
    }

    @Test fun theStreamsOwnOpeningFrameWinsOverAnOlderRead() = runTest {
        // A read in flight when the stream's frame arrives is older than the frame: it is dropped.
        val gate = CompletableDeferred<Unit>()
        val node = object : RingTransport {
            override suspend fun stream(onEvent: suspend (RingEvent) -> Unit) {
                onEvent(RingEvent.Now(emptyList()))
                kotlinx.coroutines.awaitCancellation()
            }
            override suspend fun ringingNow(): List<IncomingRing> { gate.await(); return listOf(ring("group-old")) }
            override suspend fun decline(room: String, reason: DeclineReason): DeclineAnswer = DeclineAnswer.NotRinging
        }
        val w = RingWatcher(node, backgroundScope)
        w.start(); runCurrent()
        gate.complete(Unit); runCurrent()
        assertEquals(emptyList(), w.ringing.value, "an older read replaced what the stream had just said")
        w.stop()
    }
}
