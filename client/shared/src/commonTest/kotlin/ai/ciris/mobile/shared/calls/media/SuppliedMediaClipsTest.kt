package ai.ciris.mobile.shared.calls.media

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Tiny media made here, in code: no clip or recording is committed (H22). */
object TestClips {
    /** A Y4M of [frames] frames, frame i solid in colours[i % size] (Y, U, V). */
    fun y4m(
        w: Int, h: Int, colours: List<Triple<Int, Int, Int>>, frames: Int = colours.size,
        header: String = "YUV4MPEG2 W$w H$h F15:1 Ip A1:1 C420jpeg", frameHeader: String = "FRAME",
    ): ByteArray {
        val out = ArrayList<Byte>()
        (header + "\n").encodeToByteArray().forEach { out += it }
        repeat(frames) { i ->
            val (y, u, v) = colours[i % colours.size]
            (frameHeader + "\n").encodeToByteArray().forEach { out += it }
            repeat(w * h) { out += y.toByte() }
            repeat(w * h / 4) { out += u.toByte() }
            repeat(w * h / 4) { out += v.toByte() }
        }
        return out.toByteArray()
    }

    /** Raw s16le samples 0, 1, 2, … [n]-1 (a ramp, so position is readable from the value). */
    fun pcmRamp(n: Int): ByteArray = ByteArray(n * 2).also { b ->
        for (i in 0 until n) { b[2 * i] = (i and 0xFF).toByte(); b[2 * i + 1] = ((i shr 8) and 0xFF).toByte() }
    }

    fun wav(pcm: ByteArray, rate: Int = 48_000, channels: Int = 1, bits: Int = 16, format: Int = 1): ByteArray {
        fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
        fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
        val fmt = le16(format) + le16(channels) + le32(rate) + le32(rate * channels * bits / 8) + le16(channels * bits / 8) + le16(bits)
        return "RIFF".encodeToByteArray() + le32(4 + 8 + fmt.size + 8 + pcm.size) + "WAVE".encodeToByteArray() +
            "fmt ".encodeToByteArray() + le32(fmt.size) + fmt + "data".encodeToByteArray() + le32(pcm.size) + pcm
    }
}

class SuppliedMediaClipsTest {
    private val red = Triple(81, 90, 240)
    private val green = Triple(145, 54, 34)
    private val blue = Triple(41, 240, 110)

    private fun refusal(block: () -> Unit): SuppliedMediaReason = assertFailsWith<SuppliedMediaException> { block() }.reason

    @Test fun aY4mHeaderIsRead() {
        val clip = Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(8, 6, listOf(red, green, blue), header = "YUV4MPEG2 W8 H6 F30000:1001 It A0:0 C420mpeg2 XYSCSS=420MPEG2")))
        assertEquals(8, clip.width)
        assertEquals(6, clip.height)
        assertEquals(30000, clip.fpsNum)
        assertEquals(1001, clip.fpsDen)
        assertEquals(3, clip.frameCount)
        assertEquals(33366L, clip.frameIntervalUs)
    }

    @Test fun noChromaTokenMeans420() {
        assertEquals(1, Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red), header = "YUV4MPEG2 W4 H4 F15:1"))).frameCount)
    }

    @Test fun framesStepInOrderAndLoop() {
        val src = FileVideoSource(kotlinx.coroutines.GlobalScope, Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red, green, blue)))), VideoKind.CAMERA, 640, 480)
        val seen = List(7) { src.nextFrame() }
        assertEquals(listOf(81, 145, 41, 81, 145, 41, 81), seen.map { it.y[0].toInt() and 0xFF })
        assertEquals(listOf(240, 34, 110, 240, 34, 110, 240), seen.map { it.v[0].toInt() and 0xFF })
        // Timestamps rise across the loop, at the file's rate (15 fps).
        assertEquals(List(7) { it * 66_666L }, seen.map { it.timestampUs })
    }

    @Test fun frameHeadersWithParametersAreStepped() {
        val bytes = TestClips.y4m(4, 2, listOf(red, green), frameHeader = "FRAME Ixyz")
        val clip = Y4mClip.open(ByteArrayMediaBytes(bytes))
        assertEquals(2, clip.frameCount)
        assertEquals(145, clip.frame(1, 0).y[7].toInt() and 0xFF)
    }

    @Test fun aLargerClipIsScaledToFitWhatTheCallSends() {
        val src = FileVideoSource(kotlinx.coroutines.GlobalScope, Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(64, 36, listOf(green)))), VideoKind.SCREEN, 32, 32)
        assertEquals(32 to 18, src.sendWidth to src.sendHeight)
        val f = src.nextFrame()
        assertEquals(32, f.width); assertEquals(18, f.height)
        assertTrue(f.y.all { (it.toInt() and 0xFF) == 145 })
        assertEquals(VideoKind.SCREEN, src.kind)
        // Smaller than asked is sent at its own size, never blown up.
        assertEquals(64 to 36, fitWithin(64, 36, 640, 480))
        assertEquals(640 to 360, fitWithin(1920, 1080, 640, 480))
    }

    @Test fun malformedVideoIsRefusedByName() {
        val good = TestClips.y4m(4, 4, listOf(red, green))
        assertEquals(SuppliedMediaReason.EMPTY, refusal { Y4mClip.open(ByteArrayMediaBytes(ByteArray(0))) })
        assertEquals(SuppliedMediaReason.NOT_Y4M, refusal { Y4mClip.open(ByteArrayMediaBytes("\u0000\u0000\u0000 ftypisom".encodeToByteArray())) })
        assertEquals(SuppliedMediaReason.BAD_HEADER, refusal { Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red), header = "YUV4MPEG2 W4 F15:1"))) })
        assertEquals(SuppliedMediaReason.BAD_HEADER, refusal { Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red), header = "YUV4MPEG2 W4 H4 F15:0"))) })
        assertEquals(SuppliedMediaReason.BAD_HEADER, refusal { Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red), header = "YUV4MPEG2 W4 H4"))) })
        assertEquals(SuppliedMediaReason.NOT_420, refusal { Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red), header = "YUV4MPEG2 W4 H4 F15:1 C444"))) })
        assertEquals(SuppliedMediaReason.NOT_420, refusal { Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red), header = "YUV4MPEG2 W4 H4 F15:1 C420p10"))) })
        assertEquals(SuppliedMediaReason.BAD_DIMENSIONS, refusal { Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red), header = "YUV4MPEG2 W5 H4 F15:1"))) })
        assertEquals(SuppliedMediaReason.NO_FRAMES, refusal { Y4mClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red), frames = 0))) })
        assertEquals(SuppliedMediaReason.TRUNCATED, refusal { Y4mClip.open(ByteArrayMediaBytes(good.copyOf(good.size - 1))) })
        assertEquals(SuppliedMediaReason.BAD_FRAME, refusal { Y4mClip.open(ByteArrayMediaBytes(good + "junk\n".encodeToByteArray())) })
        assertEquals(SuppliedMediaReason.BAD_HEADER, refusal { Y4mClip.open(ByteArrayMediaBytes("YUV4MPEG2 W4 H4 F15:1".encodeToByteArray())) })
        // The message names the reason first, so a runner can match the token.
        val e = assertFailsWith<SuppliedMediaException> { Y4mClip.open(ByteArrayMediaBytes(good.copyOf(good.size - 1))) }
        assertTrue(e.message!!.startsWith("truncated: "), e.message)
    }

    @Test fun rawPcmIsReadInCallFramesAndLoopsWithNoGap() {
        val n = 1000 // not a multiple of 960: the second frame wraps
        val src = FileAudioSource(kotlinx.coroutines.GlobalScope, PcmClip.open(ByteArrayMediaBytes(TestClips.pcmRamp(n))))
        val a = src.nextFrame()
        val b = src.nextFrame()
        assertEquals(CallAudioFormat.FRAME_SAMPLES, a.size)
        assertContentEquals(ShortArray(960) { it.toShort() }, a)
        assertContentEquals(ShortArray(960) { ((960 + it) % n).toShort() }, b)
    }

    @Test fun aWavIsReadFromItsHeader() {
        val clip = PcmClip.open(ByteArrayMediaBytes(TestClips.wav(TestClips.pcmRamp(2000))))
        assertEquals(2000L, clip.samples)
        assertEquals(1999.toShort(), clip.samples(1999, 1)[0])
        assertTrue(clip.description.startsWith("wav s16le mono 48000 Hz"), clip.description)
        // A streamed WAV's data size of 0 runs to the end of the file.
        val streamed = TestClips.wav(TestClips.pcmRamp(10)).also { b -> for (i in 40 until 44) b[i] = 0 }
        assertEquals(10L, PcmClip.open(ByteArrayMediaBytes(streamed)).samples)
    }

    @Test fun malformedAudioIsRefusedByName() {
        val pcm = TestClips.pcmRamp(100)
        assertEquals(SuppliedMediaReason.EMPTY, refusal { PcmClip.open(ByteArrayMediaBytes(ByteArray(0))) })
        assertEquals(SuppliedMediaReason.ODD_LENGTH, refusal { PcmClip.open(ByteArrayMediaBytes(pcm.copyOf(199))) })
        assertEquals(SuppliedMediaReason.NOT_PCM, refusal { PcmClip.open(ByteArrayMediaBytes(TestClips.y4m(4, 4, listOf(red)))) })
        assertEquals(SuppliedMediaReason.NOT_PCM, refusal { PcmClip.open(ByteArrayMediaBytes("ID3\u0004\u0000\u0000".encodeToByteArray())) })
        assertEquals(SuppliedMediaReason.WRONG_RATE, refusal { PcmClip.open(ByteArrayMediaBytes(TestClips.wav(pcm, rate = 44_100))) })
        assertEquals(SuppliedMediaReason.NOT_MONO, refusal { PcmClip.open(ByteArrayMediaBytes(TestClips.wav(pcm, channels = 2))) })
        assertEquals(SuppliedMediaReason.NOT_S16, refusal { PcmClip.open(ByteArrayMediaBytes(TestClips.wav(pcm, bits = 24))) })
        assertEquals(SuppliedMediaReason.NOT_S16, refusal { PcmClip.open(ByteArrayMediaBytes(TestClips.wav(pcm, format = 3))) })
        assertEquals(SuppliedMediaReason.BAD_WAV, refusal { PcmClip.open(ByteArrayMediaBytes("RIFF\u0000\u0000\u0000\u0000AVI ".encodeToByteArray())) })
        assertEquals(SuppliedMediaReason.BAD_WAV, refusal { PcmClip.open(ByteArrayMediaBytes(TestClips.wav(pcm).copyOf(36))) })
    }
}
