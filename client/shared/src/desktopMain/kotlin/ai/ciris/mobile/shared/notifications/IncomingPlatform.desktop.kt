package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.calls.DesktopRingSound
import ai.ciris.mobile.shared.calls.PcmOut
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.sounds.Sound
import ai.ciris.mobile.shared.sounds.Sounds

/**
 * The desktop's sound for a new message: written once to the default output device on a thread of its own, as the
 * ring is. A sound asked for while one plays is not played: two at once are noise.
 */
internal class DesktopOnceSound(private val open: () -> PcmOut? = DesktopRingSound::defaultLine) : OnceSound {
    private val playing = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun play(sound: Sound) {
        if (!playing.compareAndSet(false, true)) return
        Thread({
            val out = runCatching { open() }.getOrNull()
            try {
                if (out == null) {
                    PlatformLogger.w(TAG, "[incoming] no output line: no sound")
                    return@Thread
                }
                val all = (Sounds.SAMPLE_RATE.toLong() * sound.lengthMs / 1000).toInt()
                var at = 0
                while (at < all) {
                    val count = minOf(DesktopRingSound.CHUNK, all - at)
                    out.write(sound.bytes(at.toLong(), count))
                    at += count
                }
                // The line keeps a fifth of a second: quiet behind the sound, so closing the line cuts none of it.
                out.write(ByteArray(DesktopRingSound.CHUNK * 2 * TAIL_CHUNKS))
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[incoming] output failed: ${e::class.simpleName}")
            } finally {
                runCatching { out?.close() }
                playing.set(false)
            }
        }, "ciris-sound").apply { isDaemon = true }.start()
    }

    internal companion object {
        private const val TAG = "OnceSound"
        /** 20 ms each: a quarter of a second. */
        const val TAIL_CHUNKS = 12
    }
}

/** In test mode a computer stays quiet. */
internal actual fun platformOnceSound(): OnceSound =
    if (ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()) OnceSound.Quiet else DesktopOnceSound()
