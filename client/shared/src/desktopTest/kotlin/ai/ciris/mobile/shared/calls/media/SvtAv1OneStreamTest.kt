package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.Layer
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * The desktop AV1 encoder's bytes are a function of its frames (CIRISClient#416).
 *
 * SVT-AV1 2.2.0 on its own threading is a race in the call's low-delay setup:
 * the same flat clip encodes to different bytes from run to run, and now and
 * then to a frame libaom refuses, after which a receiver has no picture until
 * the next keyframe. So the same clip is encoded again and again, and with the
 * call's setting it is ONE bitstream and every one decodes whole.
 *
 * That test runs one encoder at a time. Eight at once ended its first version
 * with a SIGSEGV in libc on the Linux runner (run 48916092785), 61 encoders in:
 * SVT-AV1 instances opening and closing at the same moment is a second fault,
 * the library's global table on Linux, and `encodersOpenAndCloseAtOnce` is the
 * test for what the encoder does about it.
 */
class SvtAv1OneStreamTest {
    private val w = 320
    private val h = 180

    private fun flat(y: Int, u: Int, v: Int) =
        VideoFrame(w, h, ByteArray(w * h) { y.toByte() }, ByteArray(w * h / 4) { u.toByte() }, ByteArray(w * h / 4) { v.toByte() }, 0)

    /** Solid red, then solid blue: the flat pictures the damaged frames were made from. */
    private val clip = List(15) { flat(91, 100, 211) } + List(15) { flat(60, 211, 114) }

    private class Outcome(val bitstreams: Map<String, Int>, val runs: Int, val short: Int, val refused: Long)

    private fun encodeAndDecode(oneStream: Boolean, runs: Int): Outcome {
        val seen = mutableMapOf<String, Int>()
        var short = 0
        var refused = 0L
        repeat(runs) {
            val enc = FfmpegVideoEncoder(w, h, 15, 400_000, oneStream)
            val chunks = mutableListOf<EncodedChunk>()
            clip.forEachIndexed { i, f -> enc.encode(f, i == 0) { chunks += it } }
            enc.flush { chunks += it }
            enc.close()
            val sha = MessageDigest.getInstance("SHA-256")
            chunks.forEach { sha.update(it.bytes) }
            seen.merge(sha.digest().take(6).joinToString("") { "%02x".format(it) }, 1, Int::plus)
            val dec = assertNotNull(createVideoDecoder(CallVideoCodec.AV1_SVC)) as FfmpegVideoDecoder
            var pictures = 0
            for (c in chunks) dec.decode(Layer.BASE, c.bytes) { pictures++ }
            refused += dec.refused
            dec.close()
            if (chunks.size != clip.size || pictures != clip.size) short++
        }
        return Outcome(seen, runs, short, refused)
    }

    @Test fun theSameFramesEncodeToTheSameBytes() {
        if (!Ffmpeg.loaded) return println("[call video] one-stream test skipped: ${Ffmpeg.error}")
        val o = encodeAndDecode(oneStream = true, runs = RUNS)
        println("[measured] SVT-AV1, one logical processor, ${o.runs} encodes of one flat clip: ${o.bitstreams.size} bitstream(s), ${o.short} damaged stream(s), ${o.refused} chunks refused")
        assertEquals(0L, o.refused, "chunks libaom refused")
        assertEquals(0, o.short, "streams that did not decode to a picture for every frame")
        assertEquals(1, o.bitstreams.size, "distinct bitstreams from the same frames: ${o.bitstreams}")
    }

    /**
     * What the setting is for: the same harness on the library's own threading.
     * Reported, not asserted, since it is the library's race and how often it
     * shows is the machine's.
     *
     * ONLY WHEN ASKED (`CIRIS_SVT_RACE_TEST=1`), because on Linux the race does
     * not stop at a damaged frame: it ends the process. This ran in every
     * gradle job for one merge, and on the 4-core runner it measured 6 damaged
     * streams and then a SIGSEGV in SVT-AV1's entropy coder
     * (`libavcodec.so.61+0x14a962a`, a read of the symbol's CDF) within its
     * first hundred encodes, twice out of twice (runs 48928620212 and
     * 48928588849), taking every other test's result with it. The setting
     * above it in the same JVM had just done 300 clean. Run it in a JVM of its
     * own, when the SVT-AV1 pin moves, to decide whether `SVT_ONE_STREAM` can
     * be re-measured.
     */
    @Test fun withoutItTheLibraryIsARace() {
        if (System.getenv("CIRIS_SVT_RACE_TEST") != "1") return println("[call video] the SVT-AV1 race measurement runs only with CIRIS_SVT_RACE_TEST=1: on Linux it can end the test JVM")
        if (!Ffmpeg.loaded) return println("[call video] one-stream test skipped: ${Ffmpeg.error}")
        val o = encodeAndDecode(oneStream = false, runs = RUNS)
        println("[measured] SVT-AV1's own threading (${Runtime.getRuntime().availableProcessors()} processors), ${o.runs} encodes of one flat clip: ${o.bitstreams.size} bitstream(s), ${o.short} damaged stream(s), ${o.refused} chunks refused")
    }

    /**
     * Encoders opened and closed from eight threads at once, the load that ended
     * the process on the Linux runner four times out of four before
     * [FfmpegVideoEncoder] took a lock to open and to close (6, 61 and 64 opens
     * in; with two threads, 173 and 357). Its failure is not an assertion: the
     * test JVM is gone, and the gradle job keeps `hs_err_pid*.log` to say where.
     * Bounded at 320 opens, a few seconds; the same load ran 1200 clean, twice,
     * with the lock (run 48930824948).
     */
    @Test fun encodersOpenAndCloseAtOnce() {
        if (!Ffmpeg.loaded) return println("[call video] one-stream test skipped: ${Ffmpeg.error}")
        val outcomes = java.util.concurrent.ConcurrentLinkedQueue<Outcome>()
        val failures = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        (0 until 8).map {
            kotlin.concurrent.thread {
                try { outcomes += encodeAndDecode(oneStream = true, runs = 40) } catch (t: Throwable) { failures += t }
            }
        }.forEach { it.join() }
        failures.firstOrNull()?.let { throw it }
        val bitstreams = outcomes.flatMap { it.bitstreams.keys }.toSet()
        println("[measured] SVT-AV1, 8 threads opening and closing encoders at once, ${outcomes.sumOf { it.runs }} encodes: ${bitstreams.size} bitstream(s), ${outcomes.sumOf { it.short }} damaged stream(s), no crash")
        assertEquals(8, outcomes.size)
        assertEquals(0, outcomes.sumOf { it.short }, "streams that did not decode to a picture for every frame")
        assertEquals(1, bitstreams.size, "distinct bitstreams from the same frames: $bitstreams")
    }

    private companion object {
        const val RUNS = 300
    }
}
