package ai.ciris.mobile.shared.calls.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * FFmpeg's per-frame MJPEG complaint from a Windows dshow camera wrote 11,378 lines in one
 * call's desktop log (CIRISAgent 3.0.12). The same kind of line is written a few times a
 * minute, and the rest are counted.
 */
class FfmpegLogLimiterTest {
    private var t = 0L
    private val limiter = FfmpegLogLimiter(burst = 3, windowMs = 60_000, now = { t })
    private fun mjpeg(ptr: String) = "[mjpeg @ $ptr] unable to decode APP fields: Invalid data found when processing input"

    @Test fun aFrameByFrameFloodIsWrittenAFewTimesAMinute() {
        // Thirty frames a second for a minute, the context pointer changing as decoders do.
        var written = 0
        repeat(1_800) { i ->
            t = i * 33L
            written += limiter.admit(mjpeg(if (i % 2 == 0) "0000015a1bf74600" else "0000015a1bf74a80")).size
        }
        assertEquals(3, written, "one minute of the flood wrote $written lines")
        // The next minute starts with how many were held back.
        t = 60_001
        val next = limiter.admit(mjpeg("0000015a1bf74600"))
        assertEquals(1, next.size)
        assertTrue("1797 more like it" in next.single(), next.single())
    }

    @Test fun differentLinesAreNotHeldBackByEachOther() {
        repeat(10) { limiter.admit(mjpeg("0000015a1bf74600")) }
        assertEquals(listOf("[dshow @ 000001] Could not set video options"), limiter.admit("[dshow @ 000001] Could not set video options"))
    }

    @Test fun aLineSeenOnceIsWrittenAsItIs() {
        assertEquals(listOf("[h264 @ 0x7f00] no frame!"), limiter.admit("[h264 @ 0x7f00] no frame!"))
    }

    @Test fun manyDifferentLinesDoNotGrowWithoutEnd() {
        repeat(10_000) { limiter.admit("unique line $it ${"x".repeat(it % 50)}") }
        // Every one of them was a kind of its own (or close to it) and was written.
        assertEquals(1, limiter.admit("a line never seen").size)
    }

    /** A window is called after what is open in it, and a camera after its owner's phone. */
    @Test fun aLineNamesNoWindowAndNoCamera() {
        assertEquals("[gdigrab @ 0x1] Can't find window '...', aborting.", ffmpegLineForLog("[gdigrab @ 0x1] Can't find window 'Anna's letter - Word', aborting."))
        assertEquals(
            "[dshow @ 0x1] Could not find video device with name [...] among source devices of type video.",
            ffmpegLineForLog("[dshow @ 0x1] Could not find video device with name [Anna's phone] among source devices of type video."),
        )
        assertEquals(mjpeg("0000015a1bf74600"), ffmpegLineForLog(mjpeg("0000015a1bf74600")))
    }

    @Test fun theHookInstallsWhereTheNativesLoad() {
        if (!Ffmpeg.loaded) { println("[ffmpeg log] skipped: no FFmpeg natives here"); return }
        assertTrue(FfmpegLog.install(), "the natives loaded but the log hook did not install")
        // An error-level line goes through the hook and back without throwing into native code.
        org.bytedeco.ffmpeg.global.avutil.av_log(null, org.bytedeco.ffmpeg.global.avutil.AV_LOG_ERROR, "ciris log hook test\n")
    }
}
