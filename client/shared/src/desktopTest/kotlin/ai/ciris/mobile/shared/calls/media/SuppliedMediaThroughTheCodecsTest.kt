package ai.ciris.mobile.shared.calls.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A supplied clip and recording, from files in a media directory, through what
 * the call opens in test mode ([TestModeDevices]) and this desktop's real codecs
 * (SVT-AV1, Concentus Opus), decoded at the other end: what comes out is the
 * file's colour and the file's pitch, not the pattern's or the tone's.
 *
 * This is the pipeline short of the node. A two-client call on real nodes is
 * `testing/gate/call_matrix.py`'s.
 */
class SuppliedMediaThroughTheCodecsTest {
    private lateinit var dir: File
    private lateinit var devices: TestModeDevices
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    @BeforeTest fun setUp() {
        dir = Files.createTempDirectory("ciris-test-media").toFile()
        val media = SuppliedMedia({ true }, JvmMediaFiles { dir.absolutePath })
        devices = TestModeDevices(object : CallMediaDevices {
            override suspend fun microphone(): AudioSource? = null
            override fun speaker(): AudioSink? = null
            override suspend fun camera(): VideoSource? = null
        }, scope, media)
    }

    @AfterTest fun tearDown() { dir.deleteRecursively() }

    /** BT.601 limited-range Y, U, V of an sRGB colour. */
    private fun yuv(r: Int, g: Int, b: Int) = Triple(
        (16 + (65.738 * r + 129.057 * g + 25.064 * b) / 256).roundToInt(),
        (128 + (-37.945 * r - 74.494 * g + 112.439 * b) / 256).roundToInt(),
        (128 + (112.439 * r - 94.154 * g - 18.285 * b) / 256).roundToInt(),
    )

    /**
     * A clip of solid red, then solid blue, decodes to the clip's colours: every
     * decoded picture is red or blue (never the pattern), the first half all red,
     * and blue after the cut.
     *
     * NOT asserted here, because this test drives the encoder itself and it is the
     * codec's: after a hard cut on flat content with no keyframe, SVT-AV1 decodes
     * to old and new pictures in alternation (RRBB...) for the rest of the two
     * seconds. In a call the cut is a keyframe ([SceneCut]), and that IS asserted,
     * in `VideoSizesThroughTheCallTest.afterAHardCutEveryPictureIsTheNewOne`.
     */
    @Test fun theDecodedPictureIsTheClipsColour(): Unit = runBlocking {
        val red = yuv(220, 30, 30)
        val blue = yuv(30, 30, 220)
        File(dir, "camera.y4m").writeBytes(TestClips.y4m(320, 180, List(15) { red } + List(15) { blue }))
        val cam = assertIs<FileVideoSource>(devices.camera())
        val enc = assertNotNull(createDesktopVideoEncoder(DesktopVideoCodec.AV1, cam.sendWidth, cam.sendHeight, 15, 400_000), "libsvtav1")
        val chunks = mutableListOf<EncodedChunk>()
        repeat(30) { i -> enc.encode(cam.nextFrame(), i == 0) { chunks += it } }
        (enc as? FfmpegVideoEncoder)?.flush { chunks += it }
        enc.close()
        cam.stop()
        val dec = assertNotNull(createVideoDecoder(CallVideoCodec.AV1_SVC))
        val frames = mutableListOf<VideoFrame>()
        for (c in chunks) dec.decode(c.layer, c.bytes) { frames += it }
        // Before the count: a chunk the decoder refused is the encoder's fault, not a
        // late picture, and "decoded 1 of 30" did not say which (CIRISClient#416).
        assertEquals(0, (dec as FfmpegVideoDecoder).refused, "chunks the decoder refused, of ${chunks.size}")
        dec.close()
        assertEquals(30, chunks.size, "a chunk for every frame, once flushed")
        assertEquals(30, frames.size, "a picture for every chunk: this decoder holds none back")
        fun colour(f: VideoFrame): Char {
            val p = f.toArgb()[(f.height / 2) * f.width + f.width / 2]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            return when {
                r > 180 && g < 70 && b < 70 -> 'R'
                b > 180 && r < 70 && g < 70 -> 'B'
                else -> '?'
            }
        }
        val seen = frames.joinToString("") { colour(it).toString() }
        println("[supplied] decoded centres: $seen (sent ${"R".repeat(15)}${"B".repeat(15)})")
        assertTrue('?' !in seen, "every decoded picture is one of the clip's colours: $seen")
        assertEquals("R".repeat(15), seen.take(15), "the first half decodes red")
        assertTrue('B' in seen.drop(15), "blue decodes after the cut: $seen")
    }

    @Test fun theDecodedSoundIsTheRecordingsPitch(): Unit = runBlocking {
        // One second of 660 Hz: not the test tone's 440.
        val pcm = ByteArray(48_000 * 2)
        for (i in 0 until 48_000) {
            val v = (sin(2 * PI * 660 * i / 48_000) * 8000).roundToInt()
            pcm[2 * i] = v.toByte(); pcm[2 * i + 1] = (v shr 8).toByte()
        }
        File(dir, "microphone.wav").writeBytes(TestClips.wav(pcm))
        val mic = assertIs<FileAudioSource>(devices.microphone())
        val enc = createOpusEncoder()
        val dec = createOpusDecoder()
        val pitches = mutableListOf<Double>()
        repeat(100) { i -> // two seconds: the loop wraps once
            enc.encode(mic.nextFrame()) { p -> dec.decode(p) { out -> if (i >= 10) MeasuringSink.pitchOf(out)?.let { pitches += it } } }
        }
        enc.close(); dec.close(); mic.stop()
        val hz = pitches.average()
        println("[supplied] decoded pitch ${hz.roundToInt()} Hz over ${pitches.size} frames (sent 660 Hz)")
        assertTrue(pitches.size >= 80 && abs(hz - 660) < 40, "decoded $hz Hz over ${pitches.size} frames, sent 660")
    }
}
