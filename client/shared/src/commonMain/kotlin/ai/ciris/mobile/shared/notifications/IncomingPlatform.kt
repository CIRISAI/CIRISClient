package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.platform.NotificationTarget
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.ScheduledTaskNotifications

/**
 * This platform's player of a sound once (a new message's), or [OnceSound.Quiet]. A phone plays it as a notification:
 * at that volume, and not at all where the phone is set to silent. A test run's is silent.
 */
internal expect fun platformOnceSound(): OnceSound

/**
 * The notice through the app's own notification plumbing, where the person has allowed notifications; it never asks.
 * [words]: the two lines in the person's language. One notice ([ID]): a later one takes its place. The system adds no
 * sound of its own. [shows] is false in a test run, which still takes back what a wake showed.
 */
class SystemIncomingNotice(private val shows: Boolean = true, private val words: () -> Pair<String, String>) : IncomingNotice {
    override fun show(where: IncomingNotice.Where) {
        if (!shows) return
        if (!runCatching { ScheduledTaskNotifications.hasNotificationPermission() }.getOrDefault(false)) {
            PlatformLogger.i(TAG, "[incoming] no notice: not allowed on this device")
            return
        }
        val (title, text) = words()
        val opens = if (where == IncomingNotice.Where.PEOPLE) NotificationTarget.PEOPLE else NotificationTarget.CHATS
        ScheduledTaskNotifications.showImmediateNotification(title, text, ID, opens, quiet = true)
    }

    override fun takeBack() = ScheduledTaskNotifications.cancelNotification(ID)

    companion object {
        const val ID = "ciris_something_new"
        private const val TAG = "IncomingNotice"
    }
}
