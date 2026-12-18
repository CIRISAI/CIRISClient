package ai.ciris.mobile.shared.calls

import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.ScheduledTaskNotifications
import kotlinx.coroutines.CoroutineScope
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

/** Where the desktop ring's bytes go: the default output line, or a test's recorder. */
internal interface PcmOut {
    /** Blocks until the bytes are taken, which is what paces the ring. */
    fun write(bytes: ByteArray)
    fun close()
}

/**
 * The desktop's ring: the pattern written to the default output device on a thread of
 * its own. Not the call speaker: that one is opened for a call's voices and mixes on the
 * interface's clock, and a ring has to sound before there is a call.
 */
internal class DesktopRingSound(private val open: () -> PcmOut? = ::defaultLine) : RingSound {
    private var thread: Thread? = null

    @Synchronized override fun start() {
        if (thread?.isAlive == true) return
        thread = Thread({
            val out = runCatching { open() }.getOrNull()
            if (out == null) {
                PlatformLogger.w(TAG, "[ring] no output line: the banner rings without a sound")
                return@Thread
            }
            var at = 0L
            try {
                while (!Thread.currentThread().isInterrupted) {
                    out.write(RingPattern.bytes(at, CHUNK))
                    at += CHUNK
                }
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[ring] output failed: ${e::class.simpleName}")
            } finally {
                runCatching { out.close() }
            }
        }, "ciris-ring").apply { isDaemon = true; start() }
    }

    @Synchronized override fun stop() {
        thread?.interrupt()
        thread = null
    }

    companion object {
        private const val TAG = "RingSound"
        /** 20 ms: the ring stops within one of these. */
        const val CHUNK = RingPattern.SAMPLE_RATE / 50

        private fun defaultLine(): PcmOut? {
            val format = AudioFormat(RingPattern.SAMPLE_RATE.toFloat(), 16, 1, true, false)
            val line: SourceDataLine = AudioSystem.getSourceDataLine(format)
            // A fifth of a second of buffer: enough not to stutter, short enough to stop at once.
            line.open(format, RingPattern.SAMPLE_RATE * 2 / 5)
            line.start()
            return object : PcmOut {
                override fun write(bytes: ByteArray) {
                    line.write(bytes, 0, bytes.size)
                    if (Thread.interrupted()) throw InterruptedException()
                }
                override fun close() {
                    line.stop(); line.flush(); line.close()
                }
            }
        }
    }
}

/** The tray's notice. It shows once and the system puts it away; there is nothing to take back. */
private object TrayRingNotifier : RingNotifier {
    override fun show(room: String, title: String, text: String) =
        ScheduledTaskNotifications.showImmediateNotification(title, text, null)
    override fun clear(room: String) = Unit
}

internal actual fun platformRingSound(scope: CoroutineScope): RingSound = DesktopRingSound()

internal actual fun platformRingNotifier(): RingNotifier = TrayRingNotifier

/** In front means one of this app's windows is the active one. */
internal actual fun platformAppInFront(): Boolean =
    runCatching { java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow != null }.getOrDefault(true)
