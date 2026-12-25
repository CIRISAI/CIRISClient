package ai.ciris.mobile.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * THE APP AFTER START OVER IS THE APP AS IT OPENS (CIRISClient#643).
 *
 * A restart from inside the app went back to the startup screen and kept everything else: the wizard's view model,
 * finished an hour ago, opened again on "You're all set", completed itself with no session against a new node, and did
 * so every second and a half. Clearing it by name would leave the next one somebody adds.
 *
 * So everything the app holds in memory belongs to one [Session]: every view model (its store) and every remembered
 * value (its composition). [AppSessions.startAgain] ends it and begins another. What ends is stopped, not only
 * forgotten: a cleared view model's work is cancelled, so nothing goes on polling with a session that is over.
 *
 * On Android both acts restart the process, which ends the same things. An Activity recreated for a configuration
 * change keeps its session: [AppSessions] lives in the Activity's own store (CIRISClient#476).
 */
internal class AppSessions : ViewModel() {
    class Session internal constructor(
        val number: Int,
        /**
         * What the erase that ended the session before left for the sign-in screen: the address of a CIRIS that is still
         * running with what was there. The screen has the sentence.
         */
        val notice: String?,
        val elsewhere: Elsewhere,
    ) : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()

        /** What must be ended by hand when the session is, because it is no view model: the call this device is in. */
        internal val endings = mutableListOf<() -> Unit>()

        /** Whether this device is in a call, and whether something is typed and not sent. A switch to another device ends both. */
        internal var inCall: () -> Boolean = { false }
        internal var hasUnsent: () -> Boolean = { false }

        /** The question a switch asks first, while it is open. */
        internal var leaving by mutableStateOf<ai.ciris.mobile.shared.ui.shell.Leaving?>(null)
            private set

        /** Asks once for all that would end, by what there is. Nothing: nobody is asked. */
        internal suspend fun askToLeave(name: String): Boolean {
            val asked = ai.ciris.mobile.shared.ui.shell.Leaving(name, call = inCall(), typed = hasUnsent())
            if (!asked.call && !asked.typed) return true
            leaving = asked
            return try { asked.answer.await() } finally { leaving = null }
        }
    }

    /**
     * CONNECTING TO ANOTHER DEVICE BEGINS A SESSION TOO (CSD-084 section 2.0): what the first device showed is ended with
     * its session, so the next device can neither show nor send it. What may go on is here, and in memory only: who is
     * signed in where, by the device ([ai.ciris.mobile.shared.auth.deviceAt]), and the devices added on the Devices page.
     */
    class Elsewhere {
        val signIns = mutableMapOf<String, String>()
        var devices: List<ai.ciris.mobile.shared.models.NodeProfile> = emptyList()

        /** The next session begins at another device and is no start over: what is here goes on. */
        var goesOn = false

        /** "Require sign-in every time" asks: until somebody signs in, no session is taken along. */
        var asks by mutableStateOf(false)
            private set

        /** The app leaves [device], whose session is [session]: it goes on for the way back, unless a sign-in is asked for. */
        fun left(device: String, session: String?) {
            if (session != null && !asks) signIns[device] = session else signIns.remove(device)
        }

        /** Signed out: nobody stays signed in at any other device either. */
        fun signedOut() = signIns.clear()

        /** The app asks for a sign-in again: neither the session in hand nor one from before is a way round it. */
        fun asksAgain() { asks = true; signIns.clear() }

        /** Somebody signed in by hand. */
        fun signedIn() { asks = false }
    }

    private val elsewhere = Elsewhere()

    var current by mutableStateOf(Session(0, null, elsewhere))
        private set

    /** End [ended] and begin another. A second call for a session that has ended does nothing: once is once. */
    fun startAgain(ended: Session, notice: String? = null) {
        if (current !== ended) return
        ScreenResume.held = null
        ended.endings.toList().forEach { runCatching(it) }
        current = Session(ended.number + 1, notice, elsewhere)
        // Last: a caller may be a coroutine of one of these view models, and this cancels it.
        ended.viewModelStore.clear()
    }

    override fun onCleared() = current.viewModelStore.clear()
}

/** [content] in the current session: its view models and everything it remembers end with it. */
@Composable
internal fun AppSession(content: @Composable (session: AppSessions.Session, startAgain: (notice: String?) -> Unit) -> Unit) {
    val sessions = viewModel { AppSessions() }
    val session = sessions.current
    key(session.number) {
        CompositionLocalProvider(LocalViewModelStoreOwner provides session) {
            content(session) { notice -> sessions.startAgain(session, notice) }
        }
    }
}
