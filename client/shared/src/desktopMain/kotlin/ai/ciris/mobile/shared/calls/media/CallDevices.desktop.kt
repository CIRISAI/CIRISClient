package ai.ciris.mobile.shared.calls.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/**
 * Desktop: javax.sound for audio, with the call's own echo canceller and noise
 * suppressor between the speaker and the microphone; the camera through FFmpeg's
 * avdevice ([desktopCamera]).
 */
actual fun platformCallMediaDevices(): CallMediaDevices =
    if (realCameraInTest()) RealCameraOnly(DesktopCallMediaDevices()) else DesktopCallMediaDevices()

/** Test mode only: a run asked for this computer's real camera (`CIRIS_TEST_REAL_CAMERA=1`). Its microphone stays closed ([RealCameraOnly]). */
internal fun realCameraInTest(): Boolean =
    System.getenv("CIRIS_TEST_REAL_CAMERA") == "1" && ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()

/**
 * The real camera and speaker, and the sound a run supplied, or the tone: never the real microphone. Two devices of one call that
 * stand in one room would hear each other.
 */
internal class RealCameraOnly(
    private val real: CallMediaDevices,
    private val supplied: SuppliedMedia = SuppliedMedia.shared,
    private val scope: kotlinx.coroutines.CoroutineScope = kotlinx.coroutines.CoroutineScope(Dispatchers.Default),
) : CallMediaDevices {
    override val realInTest: Boolean get() = true
    override suspend fun microphone(): AudioSource? = when (val s = supplied.microphone(scope)) {
        Supply.None -> ToneSource(scope)
        is Supply.Ready -> s.source
        is Supply.Refused -> null
    }
    override fun speaker(): AudioSink? = real.speaker()
    override suspend fun camera(): VideoSource? = real.camera()
    override val cameraFailure: MediaOpenFailure? get() = real.cameraFailure
    override fun sound(): SoundFacts? = real.sound()
}

private class DesktopCallMediaDevices : CallMediaDevices {
    // One canceller per start of audio: the call asks for the microphone, then the
    // speaker, and both halves of it must be the same canceller.
    private var echo: EchoCanceller? = null

    override suspend fun microphone(): AudioSource? =
        if (desktopMicrophoneAvailable()) DesktopMicrophoneSource(EchoCanceller().also { echo = it }) else null.also { echo = null }

    override fun speaker(): AudioSink? = if (desktopSpeakerAvailable()) DesktopSpeakerSink(echo) else null
    // Opening a device blocks (and loads the natives the first time): off the caller's thread.
    override suspend fun camera(): VideoSource? = withContext(Dispatchers.IO) {
        val opened = openDesktopCamera()
        logCameraNotOpened(opened)
        cameraFailure = opened.failure
        opened.source
    }

    @Volatile override var cameraFailure: MediaOpenFailure? = null
        private set
}
