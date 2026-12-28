package ai.ciris.mobile.shared.calls.media

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * libaom on iOS, run (CSD-134, AV1 both ways): the encoder and decoder the call
 * uses when the device has no hardware AV1, through the `aom` cinterop. A
 * desktop sends AV1 and, by default, shows only AV1, so this pair is what lets
 * an iPhone and a desktop see each other.
 */
class AomIosTest {
    @Test
    fun aMovingPictureSurvivesEncodeAndDecode() {
        val pattern = TestPatternSource(kotlinx.coroutines.GlobalScope)
        val enc = assertNotNull(AomVideoEncoder.open(pattern.width, pattern.height, pattern.fps, 300_000), "libaom encoder")
        val dec = assertNotNull(AomVideoDecoder.open(), "libaom decoder")
        val chunks = mutableListOf<EncodedChunk>()
        val frames = mutableListOf<VideoFrame>()
        try {
            repeat(30) { i ->
                enc.encode(pattern.nextFrame(), forceKeyframe = i == 0 || i == 15) { chunks += it }
            }
            for (c in chunks) dec.decode(c.layer, c.bytes) { frames += it }
        } finally {
            enc.close()
            dec.close()
        }
        assertEquals(30, chunks.size, "one temporal unit per frame")
        assertTrue(chunks[0].keyframe && chunks[15].keyframe, "the forced keyframes")
        for (k in chunks.filter { it.keyframe }) assertTrue(1 in Keyframes.av1ObuTypes(k.bytes), "a keyframe carries its sequence header")
        assertEquals(30, frames.size, "every unit decoded")
        assertEquals(pattern.width, frames.first().width)
        assertEquals(pattern.height, frames.first().height)
        assertTrue(!frames[1].y.contentEquals(frames[10].y), "the square moved")
    }

    @Test
    fun aDecoderJoiningLateStartsAtAKeyframe() {
        val pattern = TestPatternSource(kotlinx.coroutines.GlobalScope)
        val enc = assertNotNull(AomVideoEncoder.open(pattern.width, pattern.height, pattern.fps, 300_000))
        val chunks = mutableListOf<EncodedChunk>()
        repeat(20) { i -> enc.encode(pattern.nextFrame(), forceKeyframe = i == 0 || i == 10) { chunks += it } }
        enc.close()
        val late = assertNotNull(AomVideoDecoder.open())
        var pictures = 0
        for (c in chunks.drop(10)) late.decode(c.layer, c.bytes) { pictures++ }
        late.close()
        assertEquals(10, pictures)
    }

    /** A picture that moves everywhere and has a camera's noise: with a plain one no encoder needs the bits it is given. */
    private fun camera(i: Int, w: Int, h: Int, fps: Int): VideoFrame {
        var seed = 7 + i * 7919
        fun noise(): Int { seed = seed * 1103515245 + 12345; return (seed ushr 16 and 15) - 8 }
        fun plane(pw: Int, ph: Int, scale: Int) = ByteArray(pw * ph) { at ->
            val x = at % pw * scale + i * 5
            val y = at / pw * scale + i * 3
            (128 + (x / 23 + y / 31) % 7 * 14 - 42 + (x * y / 97 and 31) + noise()).coerceIn(16, 235).toByte()
        }
        return VideoFrame(w, h, plane(w, h, 1), plane(w / 2, h / 2, 2), plane(w / 2, h / 2, 2), i * 1_000_000L / fps)
    }

    /** How much of the bits asked for is really sent, in percent, over [secs] seconds with a keyframe every two. */
    private fun rate(w: Int, h: Int, said: Int, come: Int, bitrate: Int, secs: Int = 6): Int {
        val enc = assertNotNull(AomVideoEncoder.open(w, h, said, bitrate))
        var bytes = 0L
        try {
            repeat(come * secs) { i -> enc.encode(camera(i, w, h, come), forceKeyframe = i % (come * 2) == 0) { bytes += it.bytes.size } }
        } finally {
            enc.close()
        }
        return (bytes * 8 * 100 / secs / bitrate).toInt()
    }

    /**
     * Phones sent a tenth of the bits they were asked for, as smeared blocks, up to 2026-12-26: the shared C told libaom that a
     * picture lasts a microsecond. Android goes through the same file (ciris_aom.h).
     */
    @Test
    fun thePictureGetsTheBitsItIsAskedFor() {
        for (bits in listOf(CallBitrate.PHONE_CAMERA, 400_000)) {
            val camera = rate(480, 640, 15, 15, bits)
            assertTrue(camera in 60..115, "the camera at 480x640: $camera percent of $bits")
        }
        val share = rate(1280, 720, 5, 5, 800_000)
        assertTrue(share in 60..115, "a large picture at 5 a second: $share percent of 800 kbit/s")
        val slow = rate(480, 640, 15, 9, 400_000)
        assertTrue(slow in 40..100, "a camera that gives 9 of 15 a second never sends more than asked: $slow percent")
        val unsaid = rate(480, 640, 0, 15, 400_000)
        assertTrue(unsaid in 60..115, "a rate that makes no sense counts as 15: $unsaid percent")
    }

    /** A keyframe of 4 to 5 kB did not get through a line of 0.6 Mbit/s beside a voice; the limit in ciris_aom.h keeps it well under. */
    @Test
    fun aKeyframeStaysSmallEvenAtAHardCut() {
        val enc = assertNotNull(AomVideoEncoder.open(480, 640, 15, CallBitrate.PHONE_CAMERA))
        val keys = mutableListOf<Int>()
        // Another place in the pattern each time: every keyframe is a cut.
        repeat(90) { i -> val cut = i % 30 == 0; enc.encode(camera(i + i / 30 * 5000, 480, 640, 15), forceKeyframe = cut) { if (cut) keys += it.bytes.size } }
        enc.close()
        assertEquals(3, keys.size)
        assertTrue(keys.all { it <= 3_000 }, "keyframes of $keys bytes")
    }
}
