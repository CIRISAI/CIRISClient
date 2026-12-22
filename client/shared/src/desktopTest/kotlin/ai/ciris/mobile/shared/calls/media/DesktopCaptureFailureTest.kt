package ai.ciris.mobile.shared.calls.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A capture device that does not open says why: a camera that is plainly there
 * and still "unavailable" was a log line with no reason in it (Linux, client 0.6.13).
 */
class DesktopCaptureFailureTest {
    /** The bytes after FFmpeg's NUL are whatever was in memory; none of them reach the log. */
    @Test fun onlyTheTextBeforeTheNulIsRead() {
        val stray = byteArrayOf(0x41, 0x7f, 0x13, 0xc3.toByte(), 0x28, 0x53, 0x45, 0x43, 0x52, 0x45, 0x54)
        val bytes = "No such file or directory".encodeToByteArray() + byteArrayOf(0) + stray
        assertEquals("No such file or directory", cString(bytes))
        assertEquals("", cString(byteArrayOf(0) + stray))
        assertEquals("abc", cString("a\u0001b\nc".encodeToByteArray()))
    }

    @Test fun ffmpegsErrorTextEndsAtItsNul() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        val text = ffmpegError(-2)
        assertTrue(text.endsWith(" (-2)"), "the code follows the text: $text")
        assertTrue(text.none { it.isISOControl() || it == '\uFFFD' }, "nothing unprintable: $text")
        assertTrue(text.length < 80, "only FFmpeg's message, not the buffer: $text")
    }

    @Test fun aDeviceThatDoesNotOpenSaysWhyForEachOptionSet() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        val missing = "/no/such/camera/device0"
        val src = FfmpegCaptureSource(
            VideoKind.CAMERA, "image2", missing,
            listOf(mapOf("framerate" to "15"), emptyMap()), 15,
        )
        assertFalse(src.open())
        val why = assertNotNull(src.failure, "a failed open records why")
        assertTrue("framerate=15:" in why && "defaults:" in why, "both option sets are named: $why")
        assertTrue("No such file" in why, "FFmpeg's own error text is in it: $why")
    }

    /**
     * What the call screen may say of a camera that did not open (CIRISClient#633). "Another
     * program is using it" only where the platform's own error is that: Linux, `EBUSY`.
     */
    @Test fun inUseIsSaidOnlyWhereThePlatformsErrorSaysSo() {
        val busy = -LINUX_EBUSY
        // The field case: /dev/video0 busy under every option set.
        assertEquals(MediaOpenFailure.IN_USE, cameraFailureOf(DesktopOs.LINUX, listOf(listOf(busy, busy, busy, busy))))
        // The camera's metadata node is listed too and never opens: the camera is still the busy one.
        assertEquals(MediaOpenFailure.IN_USE, cameraFailureOf(DesktopOs.LINUX, listOf(listOf(busy), listOf(-25, -25))))
        // Any other error is a camera that did not start, with no reason claimed.
        assertEquals(MediaOpenFailure.NOT_STARTED, cameraFailureOf(DesktopOs.LINUX, listOf(listOf(-2), listOf(-13))))
        assertEquals(MediaOpenFailure.NOT_STARTED, cameraFailureOf(DesktopOs.LINUX, listOf(emptyList())))
        // Windows and macOS give no code that means "in use": the same number is not read as one.
        assertEquals(MediaOpenFailure.NOT_STARTED, cameraFailureOf(DesktopOs.WINDOWS, listOf(listOf(busy))))
        assertEquals(MediaOpenFailure.NOT_STARTED, cameraFailureOf(DesktopOs.MAC, listOf(listOf(busy))))
        // No device was tried: nothing is said of a camera that is not there.
        assertEquals(null, cameraFailureOf(DesktopOs.LINUX, emptyList()))
    }

    @Test fun aDeviceThatDoesNotOpenKeepsFfmpegsCodeForEachOptionSet() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        val src = FfmpegCaptureSource(
            VideoKind.CAMERA, "image2", "/no/such/camera/device0",
            listOf(mapOf("framerate" to "15"), emptyMap()), 15,
        )
        assertFalse(src.open())
        assertEquals(listOf(-2, -2), src.failureCodes, "ENOENT, as FFmpeg gave it, once per option set")
        assertEquals(MediaOpenFailure.NOT_STARTED, cameraFailureOf(DesktopOs.LINUX, listOf(src.failureCodes)))
    }

    @Test fun anInputThisFfmpegDoesNotHaveIsNamed() {
        if (!Ffmpeg.loaded) return println("[capture] skipped: ${Ffmpeg.error}")
        val src = FfmpegCaptureSource(VideoKind.CAMERA, "no_such_input", "x", listOf(emptyMap()), 15)
        assertFalse(src.open())
        assertTrue("no_such_input" in src.failure.orEmpty(), "the missing input is named: ${src.failure}")
    }

    /** Opens this machine's real camera, so only where asked, like `DesktopCallVideoTest.theCameraGrabs`. */
    @Test fun noCameraIsNeverASilentNull() {
        if (System.getenv("CIRIS_CAMERA_TEST") != "1") return println("[capture] real camera skipped: CIRIS_CAMERA_TEST is not 1")
        val (source, why) = openDesktopCamera()
        source?.stop()
        if (source == null) assertTrue(why.isNotBlank(), "a missing camera has a reason")
    }
}
