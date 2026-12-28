package ai.ciris.mobile.shared.calls.media

import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.bytedeco.ffmpeg.global.avformat.av_read_frame
import org.bytedeco.ffmpeg.global.avutil.AVERROR_EAGAIN
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A capture device between its pictures, and at its end (CSD-134 §2). A file stands in for the device: FFmpeg reads both by the same loop. */
class CaptureEndsTest {
    private val pictures = 12

    /**
     * A file gives its pictures as fast as they are read, and a source leaves out what comes sooner than its rate allows. At any real
     * rate, 100,000 a second too, a fast computer has some of them left out, so a test that counts them asks for no thinning at all.
     */
    private val EVERY = Int.MAX_VALUE
    private fun film() = File.createTempFile("capture", ".y4m").apply {
        deleteOnExit()
        writeBytes("YUV4MPEG2 W64 H48 F1000:1 Ip A1:1 C420jpeg\n".encodeToByteArray())
        repeat(pictures) { n -> appendBytes("FRAME\n".encodeToByteArray()); appendBytes(ByteArray(64 * 48 * 3 / 2) { (n * 9).toByte() }) }
    }

    /** The other side of [EVERY]: at a camera's rate a file's pictures come far too soon, and the end is told all the same. */
    @Test fun picturesThatComeTooSoonAreLeftOut() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        val r = run(VideoKind.CAMERA, notYet = 0, then = -5, ms = 5_000, fps = 1)
        assertTrue(r.got.get() in 1 until pictures, "${r.got.get()} of $pictures")
        assertEquals(1, r.ends.get())
    }

    /** A camera of 1280x720 is open once, and gives the size the call asks for and no more. */
    @Test fun aLargeCameraGivesTheSizeTheCallCanUse() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        val f = File.createTempFile("large", ".y4m").apply {
            deleteOnExit()
            writeBytes("YUV4MPEG2 W1280 H720 F30:1 Ip A1:1 C420jpeg\n".encodeToByteArray())
            repeat(6) { appendBytes("FRAME\n".encodeToByteArray()); appendBytes(ByteArray(1280 * 720 * 3 / 2)) }
        }
        for ((kind, want) in listOf(VideoKind.CAMERA to listOf("640x360", "640x360", "1280x720", "1280x720", "640x360", "640x360"), VideoKind.SCREEN to List(6) { "1280x720" })) {
            var read = 0
            val src = FfmpegCaptureSource(kind, "yuv4mpegpipe", f.path, listOf(emptyMap()), EVERY, read = { ctx, pkt -> read++; av_read_frame(ctx, pkt) })
            assertTrue(src.open(), "${src.failure}")
            assertEquals(if (kind == VideoKind.CAMERA) VideoSize(1280, 720) else null, src.largest)
            val sizes = java.util.Collections.synchronizedList(mutableListOf<String>())
            val ended = java.util.concurrent.CountDownLatch(1)
            src.whenEnded { ended.countDown() }
            src.start { p ->
                sizes += "${p.width}x${p.height}"
                if (sizes.size == 2) src.wish(VideoStep.P1080.box(VideoKind.CAMERA))
                if (sizes.size == 4) src.wish(VideoBox.CAMERA)
            }
            assertTrue(ended.await(5, java.util.concurrent.TimeUnit.SECONDS))
            src.stop()
            assertEquals(want, sizes.toList(), "$kind")
        }
    }

    @Test fun aLargePictureIsAskedForOnlyWhereItCanBeSent() {
        val today = listOf("640x480 15", "640x480 30", "null 30", "null null")
        fun said(large: Boolean) = cameraModes(large).map { "${it["video_size"]} ${it["framerate"]}" }
        assertEquals(today, said(false))
        assertEquals(listOf("1920x1080 30", "1280x720 30") + today, said(true))
    }

    private class Run(val got: AtomicInteger = AtomicInteger(), val ends: AtomicInteger = AtomicInteger())

    /** [notYet]: how often the device says "not yet" before each picture. [then]: what it says after the last one; null is the file's own end. */
    private fun run(kind: VideoKind, notYet: Int, then: Int?, ms: Long, silentMs: Long? = null, stopAfterMs: Long? = null, fps: Int = EVERY): Run {
        val run = Run()
        var said = 0
        var read = 0
        val reads: (org.bytedeco.ffmpeg.avformat.AVFormatContext, org.bytedeco.ffmpeg.avcodec.AVPacket) -> Int = { ctx, pkt ->
            if (read == pictures && then != null) then
            else if (said++ < notYet) AVERROR_EAGAIN()
            else { said = 0; av_read_frame(ctx, pkt).also { if (it >= 0) read++ } }
        }
        val url = film().path
        val src = if (silentMs == null) FfmpegCaptureSource(kind, "yuv4mpegpipe", url, listOf(emptyMap()), fps, read = reads)
        else FfmpegCaptureSource(kind, "yuv4mpegpipe", url, listOf(emptyMap()), fps, silentMs = silentMs, read = reads)
        assertTrue(src.open(), "${src.failure}")
        src.whenEnded { run.ends.incrementAndGet() }
        src.start { run.got.incrementAndGet() }
        val until = System.nanoTime() + ms * 1_000_000
        if (stopAfterMs != null) { Thread.sleep(stopAfterMs); src.stop() }
        while (System.nanoTime() < until && (stopAfterMs != null || run.ends.get() == 0)) Thread.sleep(5)
        src.stop()
        return run
    }

    @Test fun notYetIsNoEnd() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        for (kind in listOf(VideoKind.CAMERA, VideoKind.SCREEN)) {
            val r = run(kind, notYet = 3, then = null, ms = 5_000)
            assertEquals(pictures to 1, r.got.get() to r.ends.get(), "$kind: every picture, and then its end, told once")
        }
    }

    @Test fun anErrorEndsIt() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        for (kind in listOf(VideoKind.CAMERA, VideoKind.SCREEN)) {
            val r = run(kind, notYet = 0, then = -5, ms = 5_000)
            assertEquals(pictures to 1, r.got.get() to r.ends.get(), "$kind")
        }
    }

    /** A camera that says "not yet" for ever has stopped. A screen where nothing moves has not. */
    @Test fun onlyACameraEndsByGivingNothing() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        fun waits(kind: VideoKind) = FfmpegCaptureSource(kind, "yuv4mpegpipe", "", listOf(emptyMap()), 5).silentMs
        assertEquals(listOf(5_000L, Long.MAX_VALUE, Long.MAX_VALUE), listOf(VideoKind.CAMERA, VideoKind.SCREEN, VideoKind.WINDOW).map(::waits))
        assertEquals(1, run(VideoKind.CAMERA, 0, AVERROR_EAGAIN(), ms = 5_000, silentMs = 200).ends.get())
        assertEquals(0, run(VideoKind.SCREEN, 0, AVERROR_EAGAIN(), ms = 700).ends.get())
    }

    /** What the device says once the person has stopped it is no news. */
    @Test fun whatIsStoppedIsNotToldAsEnded() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        assertEquals(0, run(VideoKind.CAMERA, 0, AVERROR_EAGAIN(), ms = 700, silentMs = 300, stopAfterMs = 60).ends.get())
    }
}
