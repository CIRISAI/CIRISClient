package ai.ciris.mobile.shared.calls.media

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A computer's camera goes through a slow line beside the voice (CSD-134, 0.8.1): the desktop's own encoder, opened as a call opens it. */
class CameraOnASmallLineTest {
    /** Moves everywhere and has a camera's noise: with a plain picture no encoder needs the bits it is given. With twice this noise the encoder sends 150 kbit/s for the 70 it is asked for, and no setting tried held it. */
    private fun camera(i: Int, w: Int, h: Int): VideoFrame {
        val noise = java.util.Random(7L + i)
        fun plane(pw: Int, ph: Int, scale: Int) = ByteArray(pw * ph) { at ->
            val x = at % pw * scale + i * 5
            val y = at / pw * scale + i * 3
            (128 + (x / 23 + y / 31) % 7 * 14 - 42 + (x * y / 97 and 31) + noise.nextInt(8) - 4).coerceIn(16, 235).toByte()
        }
        return VideoFrame(w, h, plane(w, h, 1), plane(w / 2, h / 2, 2), plane(w / 2, h / 2, 2), i * 66_667L)
    }

    @Test fun theCameraStaysSmallAndAShareKeepsItsFineText() {
        if (!Ffmpeg.loaded) return println("no FFmpeg on this machine: not run")
        val enc = FfmpegVideoEncoder(640, 480, 15, CallBitrate.COMPUTER_CAMERA)
        val sizes = mutableListOf<Int>()
        repeat(90) { i -> enc.encode(camera(i, 640, 480), forceKeyframe = i % 30 == 0) { sizes += it.bytes.size } }
        enc.close()
        assertTrue(sizes.size >= 85, "pictures come out: ${sizes.size} of 90")
        assertTrue(sizes.first() <= 3_000, "the first picture is ${sizes.first()} bytes")
        val rate = sizes.sum() * 8L / 6
        assertTrue(rate in 30_000..140_000, "it sends $rate bits a second: with the voice that has to fit a line of 0.6 Mbit/s")
        assertTrue("min-qp" in svtParams(CallBitrate.COMPUTER_CAMERA, true))
        assertFalse("min-qp" in svtParams(CallBitrate.COMPUTER_SHARE, true), "a share's text needs the fine quantizers")
    }
}
