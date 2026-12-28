package ai.ciris.mobile.shared.calls.media

import kotlin.math.abs

/**
 * This device's call hardware (CSD-134). Null where the platform has none, or
 * where it is not built yet; the screen then says which, never pretends.
 */
interface CallMediaDevices {
    /** Suspends where getting the device is asking for it (the browser's permission prompt). */
    suspend fun microphone(): AudioSource?
    fun speaker(): AudioSink?
    suspend fun camera(): VideoSource?

    /**
     * Why the last [camera] gave none, where this platform's own error says: a camera that is
     * there and did not open. Null where there is no camera, or the platform does not say; the
     * screen then keeps its general line, and never guesses a reason (CIRISClient#633).
     */
    val cameraFailure: MediaOpenFailure? get() = null

    /** What the sound does behind the counting of what arrives; null where this platform does not say, or no call has sound. */
    fun sound(): SoundFacts? = null

    /** Test mode only: a run on a real device asked for its real microphone, camera and ring (`CIRIS_TEST_REAL_MEDIA=1`). */
    val realInTest: Boolean get() = false
}

/** Why a device that is there did not open, as far as the platform's own error tells. */
enum class MediaOpenFailure(val wire: String) {
    /** Another program holds it. Said only where the platform's error is that (Linux: `EBUSY`). */
    IN_USE("in_use"),
    /** It did not open, and the error does not say another program has it. */
    NOT_STARTED("not_started"),
}

/** The platform's devices: javax.sound on desktop, AudioRecord/AudioTrack on Android. */
expect fun platformCallMediaDevices(): CallMediaDevices

/**
 * What a call captures from in the five-platform runner: CI machines have no
 * camera and mostly no microphone, so test mode sends a 440 Hz tone and a moving
 * test pattern, the same on every platform. Playback stays the real speaker, so
 * on Linux it goes to the runner's virtual device.
 *
 * Where the runner supplied its own clip or recording ([SuppliedMedia]), that is
 * sent instead, through the same pipeline. A supplied file that cannot be read is
 * refused, and this device then has no camera or microphone (the call says so),
 * never the pattern or the tone in its place.
 *
 * SO A CALL IN TEST MODE SAYS NOTHING ABOUT THE MICROPHONE OR THE CAMERA. An iPhone without sound either way passed every
 * such run until 2026-12-26. A run on a real device asks for the real ones: [CallMediaDevices.realInTest].
 */
class TestModeDevices(
    private val real: CallMediaDevices,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val supplied: SuppliedMedia = SuppliedMedia.shared,
) : CallMediaDevices {
    override fun sound(): SoundFacts? = real.sound()
    override val cameraFailure: MediaOpenFailure? get() = if (real.realInTest) real.cameraFailure else null

    override suspend fun microphone(): AudioSource? = if (real.realInTest) real.microphone() else when (val s = supplied.microphone(scope)) {
        Supply.None -> ToneSource(scope)
        is Supply.Ready -> s.source
        is Supply.Refused -> null
    }

    override fun speaker(): AudioSink? = real.speaker()

    override suspend fun camera(): VideoSource? = if (real.realInTest) real.camera() else
        // Where this device can send large pictures the clip comes at its own size, as a camera would, and the call makes it fit.
        when (val s = if (largeVideoCodecs().isEmpty()) supplied.video(SuppliedKind.CAMERA, scope, SuppliedMedia.CAMERA_MAX_W, SuppliedMedia.CAMERA_MAX_H)
        else supplied.video(SuppliedKind.CAMERA, scope, VideoStep.P2160.longSide, VideoStep.P2160.lines)) {
            Supply.None -> TestPatternSource(scope)
            is Supply.Ready -> s.source
            is Supply.Refused -> null
        }
}

/**
 * Wraps a sink and keeps, per publisher, what arrived: frames heard and the pitch
 * of the latest loud frame. The runner reads these from the screen's test tags,
 * so "the call works" is a measurement, not a connection.
 */
class MeasuringSink(
    private val inner: AudioSink?,
    /** How loud each frame is, for who speaks (CSD-134 §2.8): kept nowhere, sent nowhere. */
    private val onLevel: ((publisher: String, level: Double) -> Unit)? = null,
) : AudioSink {
    class Heard(val frames: Int, val hz: Double?)

    private val heard = mutableMapOf<String, Heard>()

    fun heard(publisher: String): Heard? = heard[publisher]

    override fun play(publisher: String, pcm: ShortArray) {
        val prior = heard[publisher]
        heard[publisher] = Heard((prior?.frames ?: 0) + 1, pitchOf(pcm) ?: prior?.hz)
        onLevel?.invoke(publisher, ai.ciris.mobile.shared.calls.stage.SpeakingSense.level(pcm))
        inner?.play(publisher, pcm)
    }

    override fun remove(publisher: String) {
        heard.remove(publisher)
        inner?.remove(publisher)
    }

    override fun stop() {
        heard.clear()
        inner?.stop()
    }

    companion object {
        /** Zero-crossing pitch of one loud frame; null for a quiet one, which carries no pitch. */
        fun pitchOf(pcm: ShortArray): Double? {
            if (pcm.isEmpty() || pcm.map { abs(it.toInt()) }.average() < 1000) return null
            var c = 0
            for (i in 1 until pcm.size) if ((pcm[i - 1] < 0) != (pcm[i] < 0)) c++
            return c / 2.0 / (pcm.size.toDouble() / CallAudioFormat.SAMPLE_RATE)
        }
    }
}
