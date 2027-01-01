package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The page a notification leads to. [id] is what the notification carries (`navigate_to`). */
enum class NotificationTarget(val id: String) {
    /** People, where a contact request is answered (CSD-109). */
    PEOPLE("people"),
    /** Chats, where what is new is marked (CSD-110; the notice of CSD-155). */
    CHATS("chats"),
    /** What waits for the person's decision (CSD-041). */
    DECISIONS("decisions"),
    SCHEDULER("scheduler");

    companion object {
        const val KEY = "navigate_to"
        fun of(id: String?): NotificationTarget? = entries.firstOrNull { it.id == id }
    }
}

/**
 * **A press on a notification leads to the thing it told of** (CIRISClient#676): the page was named in the notification and
 * nobody read it. The platform's side says here which one was pressed ([NotificationTapsHost]), and the app opens it once it
 * has a page to open: a notification can be what starts the app.
 */
object NotificationTaps {
    private val _pressed = MutableStateFlow<NotificationTarget?>(null)
    val pressed: StateFlow<NotificationTarget?> = _pressed.asStateFlow()

    fun press(id: String?) { NotificationTarget.of(id)?.let { _pressed.value = it } }

    /** The app is there. */
    fun opened(target: NotificationTarget) { _pressed.compareAndSet(target, null) }
}

/** Listens for presses on this app's notifications as long as the app is drawn. Nothing where the system tells the app of none. */
@Composable
expect fun NotificationTapsHost()
