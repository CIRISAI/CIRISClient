package ai.ciris.mobile.shared.platform

import kotlinx.coroutines.*
import java.awt.Color
import java.awt.EventQueue
import java.awt.Image
import java.awt.SystemTray
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import java.awt.TrayIcon
import java.awt.Toolkit
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.ConcurrentHashMap

/**
 * Desktop implementation of scheduled task notifications.
 *
 * Uses:
 * - Java AWT SystemTray for notifications (where supported)
 * - Timer for scheduling (since no WorkManager on desktop)
 * - No calendar integration (would require platform-specific APIs)
 */
actual object ScheduledTaskNotifications {

    @Volatile private var trayIcon: TrayIcon? = null
    private val scheduledTimers = ConcurrentHashMap<String, Timer>()
    private var isInitialized = false

    /**
     * Initialize system tray icon for desktop notifications.
     *
     * CIRISClient#364: the icon was read from `/ciris_icon.png`, which no jar carries, so AWT fetched a
     * null URL on its image thread ("Uncaught error fetching image", an NPE), and the tray was then
     * built on the caller's thread. On macOS the caller is the startup path, and touching AppKit from
     * there froze the app on "Agent Runtime Ready". Now the icon is the jar's own `/icon.png`, decoded
     * here (a missing one draws a plain square, never a null URL), and the tray is added on the AWT
     * event thread without the caller waiting for it.
     */
    fun initialize() {
        if (isInitialized) return
        isInitialized = true
        installTray(
            supported = { SystemTray.isSupported() },
            onEventThread = { EventQueue.invokeLater(it) },
            add = {
                val icon = TrayIcon(trayImage(), "CIRIS").apply { isImageAutoSize = true }
                SystemTray.getSystemTray().add(icon)
                trayIcon = icon
            },
        )
    }

    /**
     * The order [initialize] keeps, with the three AWT calls passed in so a test drives it without a
     * tray. [add] builds the icon and touches AppKit on macOS: it runs only inside what
     * [onEventThread] is handed, never on the caller's thread, and nothing it or [supported] throws
     * reaches the caller. Returns whether the tray was handed to the event thread.
     */
    internal fun installTray(
        supported: () -> Boolean,
        onEventThread: (Runnable) -> Unit,
        add: () -> Unit,
    ): Boolean {
        val ok = try { supported() } catch (e: Throwable) { false }
        if (!ok) {
            PlatformLogger.w("ScheduledTaskNotifications", "System tray not supported on this platform")
            return false
        }
        return try {
            onEventThread(
                Runnable {
                    try {
                        add()
                    } catch (e: Throwable) {
                        PlatformLogger.e("ScheduledTaskNotifications", "Failed to initialize system tray: ${e::class.simpleName}")
                    }
                },
            )
            true
        } catch (e: Throwable) {
            PlatformLogger.e("ScheduledTaskNotifications", "Failed to reach the event thread: ${e::class.simpleName}")
            false
        }
    }

    /** The app icon from the jar, decoded now; a plain square when the jar has none. */
    internal fun trayImage(): Image =
        javaClass.getResourceAsStream(TRAY_ICON)?.use { runCatching { ImageIO.read(it) }.getOrNull() }
            ?: BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB).also { img ->
                val g = img.createGraphics()
                g.color = Color(0x41, 0x9C, 0xA0); g.fillRect(0, 0, 16, 16); g.dispose()
            }

    /** The resource the desktop jar carries (desktopApp/src/main/resources/icon.png). */
    internal const val TRAY_ICON = "/icon.png"

    actual suspend fun requestNotificationPermission(): Boolean {
        // Desktop doesn't require explicit permission
        return SystemTray.isSupported()
    }

    actual fun hasNotificationPermission(): Boolean {
        return SystemTray.isSupported()
    }

    actual suspend fun requestCalendarPermission(): Boolean {
        // Calendar integration not supported on desktop
        return false
    }

    actual fun hasCalendarPermission(): Boolean {
        // Calendar integration not supported on desktop
        return false
    }

    actual suspend fun scheduleNotification(notification: TaskNotification): ScheduleResult {
        if (!isInitialized) initialize()

        return try {
            val delayMillis = notification.triggerTimeMillis - System.currentTimeMillis()

            if (delayMillis <= 0) {
                // Show immediately
                showImmediateNotification(
                    "CIRIS Task: ${notification.title}",
                    notification.description,
                    notification.taskId
                )
            } else {
                // Schedule for later
                val timer = Timer("ciris_notify_${notification.taskId}", true)
                timer.schedule(object : TimerTask() {
                    override fun run() {
                        showImmediateNotification(
                            "CIRIS Task: ${notification.title}",
                            notification.description,
                            notification.taskId
                        )
                        scheduledTimers.remove(notification.taskId)

                        // For recurring tasks, reschedule
                        if (notification.isRecurring && notification.cronExpression != null) {
                            val nextTrigger = calculateNextTrigger(notification.cronExpression)
                            if (nextTrigger != null) {
                                GlobalScope.launch {
                                    scheduleNotification(notification.copy(triggerTimeMillis = nextTrigger))
                                }
                            }
                        }
                    }
                }, delayMillis)

                scheduledTimers[notification.taskId] = timer
            }

            ScheduleResult(
                success = true,
                notificationId = notification.taskId.hashCode()
            )
        } catch (e: Exception) {
            PlatformLogger.e("ScheduledTaskNotifications", "Failed to schedule notification: ${errorForLog(e)}")
            ScheduleResult(success = false, error = e.message)
        }
    }

    private fun calculateNextTrigger(cronExpression: String): Long? {
        // Simple next trigger calculation for common patterns
        val parts = cronExpression.split(" ")
        if (parts.size < 5) return null

        val minute = parts[0].toIntOrNull() ?: 0
        val hour = parts[1].toIntOrNull() ?: 0

        val now = System.currentTimeMillis()
        val calendar = java.util.Calendar.getInstance()

        return when {
            // Daily: add 24 hours
            parts[2] == "*" && parts[3] == "*" && parts[4] == "*" -> {
                calendar.timeInMillis = now
                calendar.add(java.util.Calendar.DAY_OF_YEAR, 1)
                calendar.set(java.util.Calendar.HOUR_OF_DAY, hour)
                calendar.set(java.util.Calendar.MINUTE, minute)
                calendar.set(java.util.Calendar.SECOND, 0)
                calendar.timeInMillis
            }
            // Weekly: add 7 days
            parts[4] != "*" -> {
                calendar.timeInMillis = now
                calendar.add(java.util.Calendar.WEEK_OF_YEAR, 1)
                calendar.set(java.util.Calendar.HOUR_OF_DAY, hour)
                calendar.set(java.util.Calendar.MINUTE, minute)
                calendar.set(java.util.Calendar.SECOND, 0)
                calendar.timeInMillis
            }
            else -> null
        }
    }

    actual fun cancelNotification(taskId: String) {
        scheduledTimers[taskId]?.cancel()
        scheduledTimers.remove(taskId)
    }

    actual suspend fun addCalendarEvent(
        notification: TaskNotification,
        reminderMinutes: Int
    ): ScheduleResult {
        // Calendar integration not supported on desktop
        // Could potentially integrate with system calendar via ICS files or platform-specific APIs
        PlatformLogger.w("ScheduledTaskNotifications", "Calendar integration not supported on desktop")
        return ScheduleResult(
            success = false,
            error = "Calendar integration not supported on desktop. Use system calendar manually."
        )
    }

    actual suspend fun removeCalendarEvent(calendarEventId: Long): Boolean {
        // Not supported on desktop
        return false
    }

    actual suspend fun scheduleBackgroundWork(notification: TaskNotification): ScheduleResult {
        // On desktop, we use the same Timer-based approach
        // The JVM process stays running, so this works reliably
        return scheduleNotification(notification)
    }

    actual fun cancelBackgroundWork(taskId: String) {
        cancelNotification(taskId)
    }

    actual fun showImmediateNotification(title: String, message: String, taskId: String?, opens: NotificationTarget, quiet: Boolean) {
        if (!isInitialized) initialize()
        sayOnTray(
            onEventThread = { EventQueue.invokeLater(it) },
            icon = { trayIcon?.let { i -> { t: String, m: String -> i.displayMessage(t, m, TrayIcon.MessageType.INFO) } } },
            title = title,
            message = message,
            // No tray on this desktop, or one that would not take the notice. Its words are a person's or the AI assistant's, so not here.
            missing = { PlatformLogger.i("ScheduledTaskNotifications", "a notice was not shown: no tray took it") },
        )
    }

    /**
     * The order a notice keeps, with the AWT calls passed in so a test drives it without a tray.
     * The notice is said on the event thread, and [icon] is read only there: the event thread
     * runs what it is handed in order and [initialize] hands it the tray first, so a notice asked
     * for before the tray is there is said once it is. It used to be read on the caller's thread
     * straight after the tray was handed over, found nothing, and the first notice of a run went
     * to the console and nowhere else (CIRISClient#516, the first ring on macOS). Nothing waits:
     * the caller may be the event thread itself. [missing] runs once where there is no icon
     * after all, and nothing thrown reaches the caller.
     */
    internal fun sayOnTray(
        onEventThread: (Runnable) -> Unit,
        icon: () -> ((String, String) -> Unit)?,
        title: String,
        message: String,
        missing: () -> Unit,
    ) {
        val gaveUp = { runCatching { missing() }; Unit }
        try {
            onEventThread(
                Runnable {
                    val say = try { icon() } catch (e: Throwable) { null }
                    if (say == null) return@Runnable gaveUp()
                    try {
                        say(title, message)
                    } catch (e: Throwable) {
                        PlatformLogger.e("ScheduledTaskNotifications", "Failed to show notification: ${e::class.simpleName}")
                        gaveUp()
                    }
                },
            )
        } catch (e: Throwable) {
            PlatformLogger.e("ScheduledTaskNotifications", "Failed to reach the event thread: ${e::class.simpleName}")
            gaveUp()
        }
    }
}
