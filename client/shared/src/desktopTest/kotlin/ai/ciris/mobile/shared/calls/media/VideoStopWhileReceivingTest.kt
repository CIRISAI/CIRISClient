package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.CallSession
import ai.ciris.mobile.shared.calls.Layer
import ai.ciris.mobile.shared.calls.ReceivedFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Somebody leaves a call while the others' pictures are still coming in. The pictures are decoded on a thread of their own, and
 * [CallVideo.stop] is called on the screen's. In a call of four an Android phone's app went down there (2026-12-27): `stop` walked
 * through the streams while the other thread added one.
 */
class VideoStopWhileReceivingTest {
    private object NoTransport : ai.ciris.mobile.shared.calls.CallTransport {
        override suspend fun join(room: String, video: Boolean) = error("not used")
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String) = error("not used")
    }

    private val av1Key = byteArrayOf(0x0A, 0x02, 0x00, 0x00, 0x32, 0x01, 0x00)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val session = CallSession("r", NoTransport, scope)

    /** The session's own way in is a socket; the frames are put where it puts them. */
    @Suppress("UNCHECKED_CAST")
    private val frames = CallSession::class.java.getDeclaredField("_frames").apply { isAccessible = true }.get(session) as MutableSharedFlow<ReceivedFrame>

    @AfterTest fun end() = scope.cancel()

    private fun picture(sender: Int) = frames.tryEmit(
        ReceivedFrame(CallVideoCodec.AV1_SVC, Layer.BASE, "p$sender", ByteArray(32) { (sender shr (8 * (it % 4))).toByte() }, 0uL, 0uL, av1Key),
    )

    private fun video(newDecoder: () -> VideoDecoder) =
        CallVideo(session, source = null, encoder = null, scope = scope, render = { _, _, _ -> }, newDecoder = { newDecoder() }).also {
            it.start()
            until("the call listens") { frames.subscriptionCount.value > 0 }
        }

    private fun until(what: String, true_: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!true_()) { assertTrue(System.nanoTime() < end, "waited 5 s until $what"); Thread.sleep(1) }
    }

    @Test fun leavingJustAsSomebodysFirstPictureComesInThrowsNothingAndLeavesNoDecoderBehind() {
        val made = AtomicInteger(); val closed = AtomicInteger()
        val opening = CountDownLatch(1); val go = CountDownLatch(1)
        val v = video {
            // The fourth one's decoder takes a while to open, as a phone's does, and that is when somebody leaves.
            if (made.get() == 3) { opening.countDown(); go.await(5, TimeUnit.SECONDS) }
            made.incrementAndGet()
            object : VideoDecoder {
                override fun decode(layer: Layer, bytes: ByteArray, onFrame: (VideoFrame) -> Unit) = Unit
                // Opened while the first of the others closes: `stop` must not be walking through the streams then.
                override fun close() { go.countDown(); Thread.sleep(100); closed.incrementAndGet() }
            }
        }
        for (n in 1..3) { picture(n); until("$n are in") { made.get() == n } }
        picture(4)
        assertTrue(opening.await(5, TimeUnit.SECONDS), "the fourth is opening")
        v.stop()
        go.countDown()
        until("all four are closed") { closed.get() == 4 }
        assertEquals(4, made.get())
    }

    @Test fun aDecoderIsNeverClosedInTheMiddleOfAPicture() {
        val inside = CountDownLatch(1); val go = CountDownLatch(1); val order = java.util.Collections.synchronizedList(mutableListOf<String>())
        val v = video {
            object : VideoDecoder {
                override fun decode(layer: Layer, bytes: ByteArray, onFrame: (VideoFrame) -> Unit) { inside.countDown(); go.await(5, TimeUnit.SECONDS); order += "decoded" }
                override fun close() { order += "closed" }
            }
        }
        picture(1)
        assertTrue(inside.await(5, TimeUnit.SECONDS), "a picture is being decoded")
        v.stop() // and it does not wait for the picture: this is the screen's thread
        assertEquals(emptyList(), order.toList())
        go.countDown()
        until("it is closed") { order.size == 2 }
        assertEquals(listOf("decoded", "closed"), order.toList())
    }
}
