@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.calls.media.IosCallAudioEngine
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.sounds.Sound
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
// Wildcards on purpose, as in RingAlerts.ios.kt.
import platform.AVFAudio.*
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.create
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_MSEC
import platform.darwin.dispatch_after
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

/**
 * The iPhone's sound for a new message, while the app is open: played once, for playing only, and SILENT ON A PHONE
 * SET TO SILENT, as the ring is. The audio session is one for the whole app, so this takes its turn with the call's
 * engine and the ring: it plays nothing while a call has the sound, and it does not end the session afterwards, which
 * a ring may have taken meanwhile. Its category lets other apps' sound go on.
 */
internal object IosOnceSound : OnceSound {
    private var player: AVAudioPlayer? = null

    override fun play(sound: Sound) = IosCallAudioEngine.inTurn {
        if (IosCallAudioEngine.held || player != null) return@inTurn
        runCatching {
            val bytes = sound.wav()
            val wav = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
            val session = AVAudioSession.sharedInstance()
            memScoped {
                val error = alloc<ObjCObjectVar<NSError?>>()
                session.setCategory(AVAudioSessionCategoryAmbient, AVAudioSessionModeDefault, 0uL, error.ptr)
                session.setActive(true, error.ptr)
                val p = AVAudioPlayer(wav, error.ptr)
                error.value?.let { e -> PlatformLogger.w(TAG, "[incoming] the player: ${e.domain} ${e.code}") }
                player = p
                val ok = p.play()
                PlatformLogger.i(TAG, "[incoming] sound ${sound.name}${if (ok) "" else " refused"}")
            }
            // Kept until it is over: a player nobody holds is stopped by the system.
            dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (sound.lengthMs + TAIL_MS) * NSEC_PER_MSEC.toLong()), dispatch_get_main_queue()) {
                IosCallAudioEngine.inTurn { player?.stop(); player = null }
            }
        }.onFailure {
            player = null
            PlatformLogger.w(TAG, "[incoming] sound failed: ${it::class.simpleName}")
        }
    }

    private const val TAG = "OnceSound"
    private const val TAIL_MS = 250L
}

internal actual fun platformOnceSound(): OnceSound =
    if (ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()) OnceSound.Quiet else IosOnceSound
