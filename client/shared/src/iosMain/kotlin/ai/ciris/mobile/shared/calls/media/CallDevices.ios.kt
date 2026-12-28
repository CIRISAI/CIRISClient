@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package ai.ciris.mobile.shared.calls.media

import kotlinx.cinterop.toKString

/**
 * iOS: one AVAudioEngine for the microphone (voice processing on) and the
 * speaker, so the echo canceller removes what the call itself plays; the front
 * camera through AVCaptureSession. A device that cannot open the microphone or
 * camera yields null, and the screen says so.
 */
actual fun platformCallMediaDevices(): CallMediaDevices = object : CallMediaDevices {
    override suspend fun microphone(): AudioSource? = runCatching { iosMicrophoneSource() }.getOrNull()
    override fun speaker(): AudioSink? = runCatching { iosSpeakerSink() }.getOrNull()
    override suspend fun camera(): VideoSource? = runCatching { iosFrontCameraSource() }.getOrNull()
    override fun sound(): SoundFacts? = IosCallAudioEngine.facts()
    override val realInTest: Boolean get() = realMediaInTest() != null
}

/**
 * What a run on a real device asked for: "1", its microphone and camera; "plain", the same and nothing of a test in the sound's
 * engine either (no measure of how loud the mix is), so that it is put together exactly as in the released app.
 */
internal fun realMediaInTest(): String? = platform.posix.getenv("CIRIS_TEST_REAL_MEDIA")?.toKString()?.takeIf { it == "1" || it == "plain" }
