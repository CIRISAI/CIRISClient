package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.sounds.Sound
import ai.ciris.mobile.shared.sounds.Sounds
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

/**
 * Android's sound for a new message: played once AS A NOTIFICATION, so it comes out at the notification volume and
 * is silent when the phone is set to silent or vibrate. A sound asked for while one plays is not played.
 */
internal class AndroidOnceSound : OnceSound {
    private val playing = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun play(sound: Sound) {
        if (!playing.compareAndSet(false, true)) return
        Thread({
            var track: AudioTrack? = null
            try {
                val pcm = sound.samples(0, (Sounds.SAMPLE_RATE.toLong() * sound.lengthMs / 1000).toInt())
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(Sounds.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(sound.lengthMs + TAIL_MS)
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[incoming] sound failed: ${e::class.simpleName}")
            } finally {
                runCatching { track?.stop() }
                runCatching { track?.release() }
                playing.set(false)
            }
        }, "ciris-sound").apply { isDaemon = true }.start()
    }

    private companion object {
        const val TAG = "OnceSound"
        const val TAIL_MS = 250L
    }
}

internal actual fun platformOnceSound(): OnceSound =
    if (ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()) OnceSound.Quiet else AndroidOnceSound()
