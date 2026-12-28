package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.InjectMediaRequest
import ai.ciris.mobile.shared.testing.TestAutomationHandler
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Supplied media (H22) end to end on the JVM: real files, the real reader, the
 * `/inject-media` handler, the call's devices and the share picker, in test
 * mode and out of it. Outside test mode NOTHING is reachable, with the files
 * sitting in the media directory.
 */
@OptIn(ExperimentalEncodingApi::class)
class SuppliedMediaTestModeTest {
    private lateinit var dir: File
    private var testMode = true
    private lateinit var media: SuppliedMedia
    private val red = Triple(81, 90, 240)

    @BeforeTest fun setUp() {
        dir = Files.createTempDirectory("ciris-test-media").toFile()
        testMode = true
        media = SuppliedMedia({ testMode }, JvmMediaFiles { dir.absolutePath })
    }

    @AfterTest fun tearDown() {
        dir.deleteRecursively()
        TestAutomation.configure({ _, _, _, _, _, _ -> }, {}, {}, {}, { false })
    }

    private fun put(name: String, bytes: ByteArray) = File(dir, name).writeBytes(bytes)

    private class NoPicker : SharePicker {
        var picked = false
        override fun choices() = emptyList<ShareChoice>()
        override val unavailable: String? = null
        override fun pick(choice: ShareChoice?, onSource: (VideoSource?) -> Unit) { picked = true; onSource(null) }
    }

    private class NoDevices : CallMediaDevices {
        override suspend fun microphone(): AudioSource? = null
        override fun speaker(): AudioSink? = null
        override suspend fun camera(): VideoSource? = null
    }

    @Test fun withNothingSuppliedTheRunnerKeepsThePatternAndTone(): Unit = runBlocking {
        val d = TestModeDevices(NoDevices(), GlobalScope, media)
        assertIs<TestPatternSource>(d.camera())
        assertIs<ToneSource>(d.microphone())
    }

    @Test fun filesInTheMediaDirectoryAreTheCallsCameraMicrophoneAndScreen(): Unit = runBlocking {
        put("camera.y4m", TestClips.y4m(8, 8, listOf(red)))
        put("microphone.pcm", TestClips.pcmRamp(2000))
        put("screen.y4m", TestClips.y4m(16, 8, listOf(red)))
        val d = TestModeDevices(NoDevices(), GlobalScope, media)
        val cam = assertIs<FileVideoSource>(d.camera())
        assertEquals(VideoKind.CAMERA, cam.kind)
        assertEquals(81, cam.nextFrame().y[0].toInt() and 0xFF)
        assertIs<FileAudioSource>(d.microphone())
        val picker = NoPicker().withSuppliedMedia(media)
        val choice = picker.choices().single()
        assertEquals(SuppliedMedia.SCREEN_CHOICE_ID, choice.id)
        assertEquals("screen.y4m", choice.title)
        var got: VideoSource? = null
        picker.pick(choice) { got = it }
        assertEquals(VideoKind.SCREEN, got!!.kind)
        got!!.stop()
        cam.stop()
    }

    @Test fun aBadFileIsRefusedAndNeverReplacedByThePattern(): Unit = runBlocking {
        put("camera.y4m", "not a video".encodeToByteArray())
        put("microphone.wav", TestClips.wav(TestClips.pcmRamp(10), rate = 44_100))
        val d = TestModeDevices(NoDevices(), GlobalScope, media)
        assertNull(d.camera(), "a refused clip is no camera, never the test pattern")
        assertNull(d.microphone(), "a refused recording is no microphone, never the tone")
        assertTrue(media.refusals.value[SuppliedKind.CAMERA]!!.startsWith("not_y4m"))
        assertTrue(media.refusals.value[SuppliedKind.MICROPHONE]!!.startsWith("wrong_rate"))
        // Both microphone files present and none named: ambiguous, refused.
        put("microphone.pcm", TestClips.pcmRamp(10))
        assertNull(d.microphone())
        assertTrue(media.refusals.value[SuppliedKind.MICROPHONE]!!.startsWith("ambiguous"))
    }

    @Test fun aRefusedScreenClipIsNotSharedAndThePlatformPickerIsNotOpenedInstead() {
        put("screen.y4m", TestClips.y4m(4, 4, listOf(red)).let { it.copyOf(it.size - 3) })
        val real = NoPicker()
        val picker = real.withSuppliedMedia(media)
        var got: VideoSource? = VideoSource0
        picker.pick(picker.choices().single()) { got = it }
        assertNull(got)
        assertFalse(real.picked)
        assertTrue(media.refusals.value[SuppliedKind.SCREEN]!!.startsWith("truncated"))
    }

    @Test fun injectMediaByBytesWritesIntoTheMediaDirectoryAndByPathNamesTheFile() {
        val clip = TestClips.y4m(8, 4, listOf(red), frames = 2)
        val r = TestAutomationHandler.handleInjectMedia(InjectMediaRequest("camera", bytes = Base64.encode(clip)), media)
        assertTrue(r.success, r.error)
        assertTrue(r.text!!.contains("y4m 8x4 at 15/1 fps, 2 frames"), r.text)
        assertTrue(File(dir, "camera.y4m").readBytes().contentEquals(clip))

        val elsewhere = File.createTempFile("voice", ".wav").apply { writeBytes(TestClips.wav(TestClips.pcmRamp(480))); deleteOnExit() }
        val m = TestAutomationHandler.handleInjectMedia(InjectMediaRequest("microphone", path = elsewhere.absolutePath), media)
        assertTrue(m.success, m.error)
        assertEquals(elsewhere.absolutePath, media.pathFor(SuppliedKind.MICROPHONE))

        // Refusals name their reason, and supply nothing.
        val bad = TestAutomationHandler.handleInjectMedia(InjectMediaRequest("screen", bytes = Base64.encode("YUV4MPEG2 W3 H4 F1:1\n".encodeToByteArray())), media)
        assertFalse(bad.success)
        assertTrue(bad.error!!.startsWith("bad_dimensions"), bad.error)
        assertFalse(File(dir, "screen.y4m").exists(), "a refused file is never written")
        assertTrue(TestAutomationHandler.handleInjectMedia(InjectMediaRequest("camera", path = "/no/such/file.y4m"), media).error!!.startsWith("not_found"))
        assertTrue(TestAutomationHandler.handleInjectMedia(InjectMediaRequest("speaker", path = "x"), media).error!!.startsWith("unknown_kind"))
        assertTrue(TestAutomationHandler.handleInjectMedia(InjectMediaRequest("camera"), media).error!!.startsWith("bad_request"))

        // clear forgets the named file.
        assertTrue(TestAutomationHandler.handleInjectMedia(InjectMediaRequest("microphone", clear = true), media).success)
        assertNull(media.pathFor(SuppliedKind.MICROPHONE))
    }

    @Test fun outsideTestModeNothingIsReachable(): Unit = runBlocking {
        put("camera.y4m", TestClips.y4m(8, 8, listOf(red)))
        put("microphone.pcm", TestClips.pcmRamp(2000))
        put("screen.y4m", TestClips.y4m(8, 8, listOf(red)))
        testMode = false
        // Files on disk are not found, not supplied, not offered.
        SuppliedKind.entries.forEach { assertNull(media.pathFor(it)); assertFalse(media.has(it)) }
        assertIs<Supply.None>(media.video(SuppliedKind.CAMERA, GlobalScope, 640, 480))
        assertIs<Supply.None>(media.microphone(GlobalScope))
        val real = NoPicker()
        assertSame(real, real.withSuppliedMedia(media), "outside test mode the platform's picker is untouched")
        // The route refuses, and writes nothing.
        File(dir, "camera.y4m").delete()
        val r = TestAutomationHandler.handleInjectMedia(InjectMediaRequest("camera", bytes = Base64.encode(TestClips.y4m(8, 8, listOf(red)))), media)
        assertFalse(r.success)
        assertTrue(r.error!!.startsWith("not_test_mode"), r.error)
        assertFalse(File(dir, "camera.y4m").exists())
    }

    @Test fun theAppsOwnInstanceFollowsTheAppsTestMode() {
        TestAutomation.configure({ _, _, _, _, _, _ -> }, {}, {}, {}, { false })
        val r = TestAutomationHandler.handleInjectMedia(InjectMediaRequest("camera", path = "/tmp/anything.y4m"))
        assertTrue(r.error!!.startsWith("not_test_mode"), r.error)
        assertFalse(SuppliedMedia.shared.has(SuppliedKind.SCREEN))
        val real = NoPicker()
        assertSame(real, real.withSuppliedMedia())
        TestAutomation.configure({ _, _, _, _, _, _ -> }, {}, {}, {}, { true })
        assertTrue(TestAutomationHandler.handleInjectMedia(InjectMediaRequest("camera", path = "/no/such.y4m")).error!!.startsWith("not_found"))
    }

    /**
     * The call builds TestModeDevices only behind TestAutomation.isEnabled(), and
     * every platform's automation server routes /inject-media (they are only
     * started in test mode). Read from the sources, so a copy that drifts fails here.
     */
    @Test fun theSeamIsBehindTestModeAndEveryServerRoutesInjectMedia() {
        val app = File("src/commonMain/kotlin/ai/ciris/mobile/shared/CIRISApp.kt").readText()
        val at = app.indexOf("calls.media.TestModeDevices(")
        assertTrue(at > 0)
        assertTrue(app.substring(at - 200, at).contains("TestAutomation.isEnabled()"), "TestModeDevices must sit behind the test-mode check")
        listOf(
            "../desktopApp/src/main/kotlin/ai/ciris/desktop/testing/TestAutomationServer.kt",
            "src/androidMain/kotlin/ai/ciris/mobile/shared/testing/TestAutomationServer.android.kt",
            "src/iosMain/kotlin/ai/ciris/mobile/shared/testing/TestAutomationServer.ios.kt",
        ).forEach { p ->
            val s = File(p).readText()
            assertTrue(s.contains("\"/inject-media\"") && s.contains("handleInjectMedia("), "$p must route /inject-media to the shared handler")
        }
    }

    private object VideoSource0 : VideoSource {
        override val kind = VideoKind.TEST_PATTERN
        override fun start(onFrame: (VideoFrame) -> Unit) {}
        override fun stop() {}
    }

    /** A computer beside the phone it calls: its camera is real, and its microphone, which would hear the phone, is never asked for. */
    @Test fun aRunWithTheRealCameraNeverOpensTheMicrophone() {
        val cam = object : VideoSource { override val kind = VideoKind.CAMERA; override fun start(onFrame: (VideoFrame) -> Unit) = Unit; override fun stop() = Unit }
        var asked = 0
        val real = object : CallMediaDevices {
            override suspend fun microphone(): AudioSource? { asked++; return null }
            override fun speaker(): AudioSink? = null
            override suspend fun camera(): VideoSource? = cam
            override val cameraFailure = MediaOpenFailure.NOT_STARTED
        }
        for (words in listOf(false, true)) kotlinx.coroutines.runBlocking {
            if (words) put("microphone.pcm", TestClips.pcmRamp(2000))
            val d = TestModeDevices(RealCameraOnly(real, media, GlobalScope), GlobalScope, media)
            kotlin.test.assertTrue(d.camera() === cam)
            kotlin.test.assertEquals(MediaOpenFailure.NOT_STARTED, d.cameraFailure)
            val mic = d.microphone()
            kotlin.test.assertEquals(!words, mic is ToneSource, "supplied=$words: $mic")
            kotlin.test.assertTrue(mic != null && mic !is DesktopMicrophoneSource)
        }
        kotlin.test.assertEquals(0, asked)
    }

    /** A made-up tone hid that an iPhone's own microphone gave nothing. A run on a real device can ask for the real ones. */
    @Test fun aRunOnARealDeviceGetsItsRealMicrophoneAndCamera() {
        val mic = object : AudioSource { override fun start(onFrame: (ShortArray) -> Unit) = Unit; override fun stop() = Unit }
        val cam = object : VideoSource { override val kind = VideoKind.CAMERA; override fun start(onFrame: (VideoFrame) -> Unit) = Unit; override fun stop() = Unit }
        for (real in listOf(true, false)) kotlinx.coroutines.runBlocking {
            val d = TestModeDevices(object : CallMediaDevices {
                override val realInTest = real
                override suspend fun microphone(): AudioSource? = mic
                override fun speaker(): AudioSink? = null
                override suspend fun camera(): VideoSource? = cam
                override fun sound() = SoundFacts(true, 1, 1, 5, 7, 0, 48000, 1, "Speaker/MicrophoneBuiltIn", .5f)
            }, GlobalScope)
            kotlin.test.assertEquals(real, d.microphone() === mic)
            kotlin.test.assertEquals(real, d.camera() === cam)
            kotlin.test.assertEquals("running=true players=1/1 played=5 heard=7 restarts=0 input=48000Hz/1ch route=Speaker/MicrophoneBuiltIn volume=50%", d.sound()?.line())
        }
    }
}
