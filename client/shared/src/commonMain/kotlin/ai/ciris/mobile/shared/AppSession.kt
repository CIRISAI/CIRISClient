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
    ) : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()

        /** What must be ended by hand when the session is, because it is no view model: the call this device is in. */
        internal val endings = mutableListOf<() -> Unit>()
    }

    var current by mutableStateOf(Session(0, null))
        private set

    /** End [ended] and begin another. A second call for a session that has ended does nothing: once is once. */
    fun startAgain(ended: Session, notice: String? = null) {
        if (current !== ended) return
        ScreenResume.held = null
        ended.endings.toList().forEach { runCatching(it) }
        current = Session(ended.number + 1, notice)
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
