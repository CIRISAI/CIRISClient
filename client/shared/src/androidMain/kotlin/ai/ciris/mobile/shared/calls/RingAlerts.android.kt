package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.platform.AppVisibility
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.ScheduledTaskNotifications
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope

/**
 * Android's ring: one cycle of the pattern, looped, played as a RINGTONE. So it comes
 * out of the loudspeaker at the ring volume and is silent when the phone is set to
 * silent or vibrate. The call speaker would not do: it plays as a voice call, through
 * the earpiece, at the call volume.
 */
internal class AndroidRingSound : RingSound {
    private var track: AudioTrack? = null

    @Synchronized override fun start() = ring(RingPattern.samples(0, RingPattern.SAMPLE_RATE * RingPattern.CYCLE_MS / 1000))

    /** The ring the person chose (CSD-155): one cycle of it, looped as today's is. */
    @Synchronized override fun start(sound: ai.ciris.mobile.shared.sounds.Sound) =
        ring(sound.samples(0, (RingPattern.SAMPLE_RATE.toLong() * sound.lengthMs / 1000).toInt()))

    private fun ring(pcm: ShortArray) {
        if (track != null) return
        val made = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RingPattern.SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        made.write(pcm, 0, pcm.size)
        made.setLoopPoints(0, pcm.size, -1)
        made.play()
        track = made
    }

    @Synchronized override fun stop() {
        val t = track ?: return
        track = null
        runCatching { t.pause(); t.flush() }
        runCatching { t.release() }
    }
}

/**
 * A notification for a ring that arrives while the app is not in front. Its channel is
 * silent because the app plays the ring itself. Shown only where the person has already
 * allowed notifications: a ring never asks for the permission. No full-screen intent and
 * no lock-screen answer: those, and ringing a closed app, are not built (CIRISClient#510).
 */
private object AndroidRingNotifier : RingNotifier {
    private const val TAG = "RingNotifier"
    private const val CHANNEL = "ciris_calls"

    private fun id(room: String) = 0x43000000 or (room.hashCode() and 0x00FFFFFF)

    override fun show(room: String, title: String, text: String) {
        val context = ScheduledTaskNotifications.appContext() ?: return
        if (!ScheduledTaskNotifications.hasNotificationPermission()) {
            PlatformLogger.i(TAG, "[ring] no notification: not allowed on this phone")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            // One that is there takes the name alone: it follows the person's language.
            val name = ScheduledTaskNotifications.channelWords("mobile.chat_call", "Calls")
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) },
            )
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP }
            ?.let { PendingIntent.getActivity(context, id(room), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id(room), notification)
        } catch (e: SecurityException) {
            PlatformLogger.w(TAG, "[ring] notification refused: ${e::class.simpleName}")
        }
    }

    override fun clear(room: String) {
        val context = ScheduledTaskNotifications.appContext() ?: return
        runCatching { NotificationManagerCompat.from(context).cancel(id(room)) }
    }
}

internal actual fun platformRingSound(scope: CoroutineScope): RingSound = AndroidRingSound()

internal actual fun platformRingNotifier(): RingNotifier = AndroidRingNotifier

internal actual fun platformAppInFront(): Boolean = AppVisibility.state.value.visible
