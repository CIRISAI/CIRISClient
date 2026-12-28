package ai.ciris.mobile.shared.calls.media

import kotlin.test.Test
import kotlin.test.assertFalse

/** Nothing keeps the audio session after a call: with `UIBackgroundModes: audio` it would keep the app awake (CSD-134 §2). Opens no device. */
class CallAudioSessionIosTest {
    @Test fun aPieceOfSoundAfterTheCallTakesNoAudioSession() {
        val speaker = iosSpeakerSink()
        speaker.stop()
        speaker.play("ada", ShortArray(CallAudioFormat.FRAME_SAMPLES))
        assertFalse(IosCallAudioEngine.held)
        speaker.stop()
        assertFalse(IosCallAudioEngine.held)
    }
}
