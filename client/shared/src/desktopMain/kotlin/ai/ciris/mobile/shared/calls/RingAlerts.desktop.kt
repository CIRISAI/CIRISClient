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
internal class DesktopRingSound(
    /** What is written: the ring's pattern, or a test's silence on the real line. */
    private val bytes: ((at: Long, count: Int) -> ByteArray)? = null,
    private val open: () -> PcmOut? = ::defaultLine,
) : RingSound {
    /** The ring the person chose (CSD-155), for the ring that starts next; today's where none was named. */
    @Volatile private var chosen: (at: Long, count: Int) -> ByteArray = RingPattern::bytes

    @Synchronized override fun start(sound: ai.ciris.mobile.shared.sounds.Sound) {
        chosen = sound::bytes
        start()
    }

    /**
     * One ring: its thread and the flag that ends it. The flag is what stops the ring; the
     * interrupt only hurries it. The real line's `write` waits inside the JDK
     * (`DirectAudioDevice`: `lock.wait` under `catch (InterruptedException) {}`), which takes
     * an interrupt and clears it, and a ring spends nearly all its time in that wait. With
     * the interrupt as the only signal, a ring told to stop there kept sounding through the
     * call that had been answered (a field call on 0.6.18, Linux).
     */
    private class Ring(val thread: Thread, val on: java.util.concurrent.atomic.AtomicBoolean)

    private var ring: Ring? = null

    @Synchronized override fun start() {
        if (ring?.on?.get() == true && ring?.thread?.isAlive == true) return
        val on = java.util.concurrent.atomic.AtomicBoolean(true)
        val bytes = bytes ?: chosen
        val thread = Thread({
            val out = runCatching { open() }.getOrNull()
            if (out == null) {
                PlatformLogger.w(TAG, "[ring] no output line: the banner rings without a sound")
                return@Thread
            }
            var at = 0L
            try {
                while (on.get()) {
                    out.write(bytes(at, CHUNK))
                    at += CHUNK
                }
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[ring] output failed: ${e::class.simpleName}")
            } finally {
                runCatching { out.close() }
            }
        }, "ciris-ring").apply { isDaemon = true }
        ring = Ring(thread, on)
        thread.start()
    }

    @Synchronized override fun stop() {
        val r = ring ?: return
        ring = null
        r.on.set(false)
        r.thread.interrupt()
    }

    companion object {
        private const val TAG = "RingSound"
        /** 20 ms: the ring stops within one of these. */
        const val CHUNK = RingPattern.SAMPLE_RATE / 50

        internal fun defaultLine(): PcmOut? {
            val format = AudioFormat(RingPattern.SAMPLE_RATE.toFloat(), 16, 1, true, false)
            val line: SourceDataLine = AudioSystem.getSourceDataLine(format)
            // A fifth of a second of buffer: enough not to stutter, short enough to stop at once.
            line.open(format, RingPattern.SAMPLE_RATE * 2 / 5)
            line.start()
            return object : PcmOut {
                override fun write(bytes: ByteArray) {
                    line.write(bytes, 0, bytes.size)
                }
                override fun close() {
                    line.stop(); line.flush(); line.close()
                }
            }
        }
    }
}

/** A tray icon that is there for one ring: it carries that ring's notice, and goes when the ring does. */
internal interface RingTrayIcon {
    fun say(title: String, text: String)
    fun remove()
}

/** This desktop's tray, as a ring's notice needs it. */
internal fun interface RingTray {
    /** A new icon with [tooltip], or null where this desktop has no tray. */
    fun put(tooltip: String): RingTrayIcon?
}

/**
 * Windows and Linux: a ring's notice is given from a tray icon of its own, there while the
 * ring is and removed when it ends, so nothing of the notice outlives the ring (CSD-134,
 * "The ring's sound and the system's notice"). A notice posted from the app's standing icon
 * could not be taken back: AWT's `TrayIcon` has a call to show a message and none to
 * withdraw one, on any system. What removing the icon does to its message is the system's:
 * on Linux AWT draws the message itself and disposes it with the icon (`XTrayIconPeer`); on
 * Windows the message belongs to the icon it was posted from.
 */
internal class TrayRingNotifier(private val tray: RingTray) : RingNotifier {
    private val icons = HashMap<String, RingTrayIcon>()

    @Synchronized override fun show(room: String, title: String, text: String) {
        if (room in icons) return
        // No tray on this desktop, or a tray that would not take the icon: no notice, and no fault.
        val icon = runCatching { tray.put(title) }.getOrNull() ?: return
        icons[room] = icon
        runCatching { icon.say(title, text) }
            .onFailure { PlatformLogger.w(TAG, "[ring] the tray did not show the notice: ${it::class.simpleName}") }
    }

    @Synchronized override fun clear(room: String) {
        val icon = icons.remove(room) ?: return
        runCatching { icon.remove() }
            .onFailure { PlatformLogger.w(TAG, "[ring] the ring's tray icon was not removed: ${it::class.simpleName}") }
    }

    private companion object {
        const val TAG = "RingNotice"
    }
}

/** The real tray. Every AWT call is made on the event thread, in the order asked: add, say, remove. */
private object AwtRingTray : RingTray {
    override fun put(tooltip: String): RingTrayIcon? {
        if (!java.awt.SystemTray.isSupported()) return null
        val icon = java.awt.TrayIcon(ScheduledTaskNotifications.trayImage(), tooltip).apply { isImageAutoSize = true }
        java.awt.EventQueue.invokeLater { runCatching { java.awt.SystemTray.getSystemTray().add(icon) } }
        return object : RingTrayIcon {
            override fun say(title: String, text: String) = java.awt.EventQueue.invokeLater {
                runCatching { icon.displayMessage(title, text, java.awt.TrayIcon.MessageType.INFO) }
            }
            override fun remove() = java.awt.EventQueue.invokeLater {
                runCatching { java.awt.SystemTray.getSystemTray().remove(icon) }
            }
        }
    }
}

/**
 * macOS: the notice is posted from the app's standing menu-bar icon, and it is NOT taken back.
 * AWT hands it to Notification Centre (`CTrayIcon.nativeShowNotification`), which keeps it
 * after its banner has gone, and AWT has no call that withdraws one; removing the icon it
 * came from does not either (`CTrayIcon.dispose`). So an entry that says someone is calling
 * can stay after the ring ended, until the person clears it. Declared in CSD-134
 * `csd:code_gaps`, `ring-notice-stays-macos`; withdrawing it needs the system's own
 * notification interface, which this app does not reach yet.
 *
 * A ring is often the first notice of a run, before the standing icon is there. [say] sets the
 * icon up and says the notice behind it on the event thread
 * ([ScheduledTaskNotifications.sayOnTray]), so the first ring is not the one that is lost.
 */
internal class MacStandingNotifier(
    private val say: (title: String, text: String) -> Unit = { title, text ->
        ScheduledTaskNotifications.showImmediateNotification(title, text, null)
    },
) : RingNotifier {
    override fun show(room: String, title: String, text: String) = say(title, text)
    override fun clear(room: String) = Unit
}

/** In test mode a computer stays quiet and tells the system nothing, also where a run asked for the real camera. */
internal actual fun platformRingSound(scope: CoroutineScope): RingSound =
    if (ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()) QuietRingSound else DesktopRingSound()

internal actual fun platformRingNotifier(): RingNotifier =
    if (ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()) RingNotifier.None else desktopRingNotifier(System.getProperty("os.name").orEmpty())

/** Which notice this desktop gets, by the system's name; [tray] is the real one outside a test. */
internal fun desktopRingNotifier(osName: String, tray: RingTray = AwtRingTray): RingNotifier =
    if (osName.lowercase().contains("mac")) MacStandingNotifier() else TrayRingNotifier(tray)

/** In front means one of this app's windows is the active one. */
internal actual fun platformAppInFront(): Boolean =
    runCatching { java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow != null }.getOrDefault(true)
