package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.Layer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * The desktop AV1 encoder's bytes are a function of its frames (CIRISClient#416).
 *
 * SVT-AV1 2.2.0 on its own threading is a race in the call's low-delay setup:
 * the same flat clip encodes to different bytes from run to run, and now and
 * then to a frame libaom refuses, after which a receiver has no picture until
 * the next keyframe. A damaged stream is rare (about one in a thousand on a
 * desktop, far more on a 4-core runner), so it cannot be the assertion; the
 * varying bytes are the same race and show in every run of this test. So: many
 * encoders at once, as a loaded machine has them, give ONE bitstream, and every
 * one of them decodes whole.
 */
class SvtAv1OneStreamTest {
    private val w = 320
    private val h = 180

    private fun flat(y: Int, u: Int, v: Int) =
        VideoFrame(w, h, ByteArray(w * h) { y.toByte() }, ByteArray(w * h / 4) { u.toByte() }, ByteArray(w * h / 4) { v.toByte() }, 0)

    /** Solid red, then solid blue: the flat pictures the damaged frames were made from. */
    private val clip = List(15) { flat(91, 100, 211) } + List(15) { flat(60, 211, 114) }

    private class Outcome(val bitstreams: Map<String, Int>, val runs: Int, val short: Int, val refused: Long)

    private fun encodeAndDecode(oneStream: Boolean, threads: Int, each: Int): Outcome {
        val seen = ConcurrentHashMap<String, AtomicInteger>()
        val short = AtomicInteger()
        val refused = AtomicInteger()
        val failures = ConcurrentHashMap.newKeySet<Throwable>()
        (0 until threads).map {
            thread {
                try {
                    repeat(each) {
                        val enc = FfmpegVideoEncoder(w, h, 15, 400_000, oneStream)
                        val chunks = mutableListOf<EncodedChunk>()
                        clip.forEachIndexed { i, f -> enc.encode(f, i == 0) { chunks += it } }
                        enc.flush { chunks += it }
                        enc.close()
                        val sha = MessageDigest.getInstance("SHA-256")
                        chunks.forEach { sha.update(it.bytes) }
                        seen.getOrPut(sha.digest().take(6).joinToString("") { "%02x".format(it) }) { AtomicInteger() }.incrementAndGet()
                        val dec = assertNotNull(createVideoDecoder(CallVideoCodec.AV1_SVC)) as FfmpegVideoDecoder
                        var pictures = 0
                        for (c in chunks) dec.decode(Layer.BASE, c.bytes) { pictures++ }
                        refused.addAndGet(dec.refused.toInt())
                        dec.close()
                        if (chunks.size != clip.size || pictures != clip.size) short.incrementAndGet()
                    }
                } catch (t: Throwable) {
                    failures += t
                }
            }
        }.forEach { it.join() }
        failures.firstOrNull()?.let { throw it }
        return Outcome(seen.mapValues { it.value.get() }, threads * each, short.get(), refused.get().toLong())
    }

    @Test fun theSameFramesEncodeToTheSameBytes() {
        if (!Ffmpeg.loaded) return println("[call video] one-stream test skipped: ${Ffmpeg.error}")
        val o = encodeAndDecode(oneStream = true, threads = 8, each = 40)
        println("[call video] ${o.runs} encodes of one flat clip, 8 at a time: ${o.bitstreams.size} bitstream(s) ${o.bitstreams}, ${o.short} short, ${o.refused} chunks refused")
        assertEquals(0L, o.refused, "chunks libaom refused")
        assertEquals(0, o.short, "streams that did not decode to a picture for every frame")
        assertEquals(1, o.bitstreams.size, "distinct bitstreams from the same frames: ${o.bitstreams}")
    }

    /**
     * What the setting is for, kept honest: on the library's own threading the
     * same frames give more than one bitstream. If this ever stops being so (a
     * later SVT-AV1), the line says it and `SVT_ONE_STREAM` can be re-measured;
     * it is reported, not asserted, since it is the library's race and not ours.
     */
    @Test fun withoutItTheLibraryIsARace() {
        if (!Ffmpeg.loaded) return println("[call video] one-stream test skipped: ${Ffmpeg.error}")
        val o = encodeAndDecode(oneStream = false, threads = 8, each = 40)
        println("[call video] SVT-AV1 on its own threading, ${o.runs} encodes of one flat clip: ${o.bitstreams.size} bitstream(s), ${o.short} short, ${o.refused} chunks refused")
    }
}
