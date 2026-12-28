package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.CallSession
import ai.ciris.mobile.shared.calls.Layer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * A phone whose encoder needs 150 ms for a picture the camera gives every 66 (an old Android without an AV1 encoder of its own, at
 * the right bitrate since 2026-12-26). Pictures have to be dropped BEFORE the encoder, never lined up behind it, and the voice has
 * to stay whole beside it. The two phones drop at the camera (`acquireLatestImage`; `alwaysDiscardsLateVideoFrames`), and that works
 * only while the shared part encodes on the camera's own thread and so lets it feel that it is busy: that is what this holds.
 */
class SlowEncoderTest {
    /** As a phone's camera gives pictures: a new one replaces the one nobody took yet, and one thread takes them. */
    private class LatestOnlyCamera : VideoSource {
        override val kind = VideoKind.CAMERA
        @Volatile private var on = false
        val newest = AtomicReference<VideoFrame?>()
        var given = 0
        override fun start(onFrame: (VideoFrame) -> Unit) {
            on = true
            thread(isDaemon = true, name = "test-camera") {
                while (on) { given++; newest.set(VideoFrame(16, 16, ByteArray(256), ByteArray(64), ByteArray(64), System.nanoTime() / 1000)); Thread.sleep(66) }
            }
            thread(isDaemon = true, name = "test-camera-taker") { while (on) newest.getAndSet(null)?.let(onFrame) ?: Thread.sleep(2) }
        }
        override fun stop() { on = false }
    }

    private object NoTransport : ai.ciris.mobile.shared.calls.CallTransport {
        override suspend fun join(room: String, video: Boolean) = error("not used")
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String) = error("not used")
    }

    @Test fun picturesAreDroppedBeforeASlowEncoderAndTheVoiceStaysWhole() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val session = CallSession("r", NoTransport, scope)
        val ages = ConcurrentLinkedQueue<Long>()
        val encoder = object : VideoEncoder {
            override val codecId = CallVideoCodec.AV1_SVC
            override val codecName = "av1"
            override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) {
                val until = System.nanoTime() + 150_000_000
                while (System.nanoTime() < until) { /* it works, it does not wait */ }
                ages += System.nanoTime() / 1000 - frame.timestampUs
                onChunk(EncodedChunk(Layer.BASE, ByteArray(100), forceKeyframe))
            }
            override fun close() = Unit
        }
        val camera = LatestOnlyCamera()
        val video = CallVideo(session, camera, encoder, scope, render = { _, _, _ -> }, publish = { true }, receive = false)
        // The voice: what the microphone gives goes into the encoder, and what comes from the other is played, each every 20 ms.
        val spoken = ConcurrentLinkedQueue<Long>()
        val played = ConcurrentLinkedQueue<Long>()
        val mic = object : AudioSource {
            @Volatile var on = false
            override fun start(onFrame: (ShortArray) -> Unit) {
                on = true
                thread(isDaemon = true, name = "test-mic") { val t0 = System.nanoTime(); var n = 0L; while (on) { onFrame(ShortArray(CallAudioFormat.FRAME_SAMPLES)); n++; val w = t0 + n * 20_000_000 - System.nanoTime(); if (w > 0) Thread.sleep(w / 1_000_000, (w % 1_000_000).toInt()) } }
            }
            override fun stop() { on = false }
        }
        val audio = CallAudio(
            session, mic,
            sink = object : AudioSink { override fun play(publisher: String, pcm: ShortArray) { played += System.nanoTime() }; override fun remove(publisher: String) = Unit; override fun stop() = Unit },
            scope = scope,
            newEncoder = { object : OpusEncoder { override fun encode(pcm: ShortArray, onPacket: (ByteArray) -> Unit) { spoken += System.nanoTime() }; override fun close() = Unit } },
            newDecoder = { object : OpusDecoder { override fun decode(packet: ByteArray?, onPcm: (ShortArray) -> Unit) = onPcm(ShortArray(CallAudioFormat.FRAME_SAMPLES)); override fun close() = Unit } },
        )
        try {
            audio.start(); video.start()
            val t0 = System.nanoTime()
            for (n in 0 until 200) { audio.receive("ada", ByteArray(32) { 1 }, n.toULong() + 1u, ByteArray(20)); val w = t0 + (n + 1) * 20_000_000L - System.nanoTime(); if (w > 0) Thread.sleep(w / 1_000_000) }
        } finally {
            video.stop(); audio.stop(); camera.stop(); scope.cancel()
        }
        val a = ages.toList()
        assertTrue(a.size in 15..28, "about 6 or 7 pictures a second get through, not all ${camera.given}: ${a.size} in 4 s")
        // One picture's work and at most one more in the slot. Lined up, the last one would be over two seconds old.
        assertTrue(a.max() < 320_000, "the oldest picture sent was ${a.max() / 1000} ms old, the last ${a.last() / 1000}")
        assertTrue(a.takeLast(5).average() < a.take(5).average() + 60_000, "and they do not get older: first ${a.take(5)}, last ${a.takeLast(5)}")
        assertTrue(spoken.size > 190, "every piece of the voice went out: ${spoken.size} of 200")
        assertTrue(played.size > 185, "and every one that came was played: ${played.size} of 200")
    }
}
