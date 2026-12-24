package ai.ciris.mobile.shared.ui.screens.graph

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps on this device what the page that tunes the cell draws (CSD-026).
 *
 * ONE WRITE AT A TIME, IN ORDER, AND THE LAST POSITION WINS. A slider moves many times a second, each move writes every
 * value, and on Android each value is written on another thread: the writes of two moves ran at once, so an earlier position
 * could be the one the device kept. A move that comes while a write is out waits, and of those that wait only the last is
 * written; a reset stands in the same line. A write that has begun is finished though the app lets go of the page.
 *
 * For the main thread, like the view model that holds it.
 */
class CellVizKeeper(
    private val scope: CoroutineScope,
    /** Writes every value; answers the keys that were not written. */
    private val save: suspend (CellVizConfig) -> List<String>,
    /** Removes every value; answers the keys that were not removed. */
    private val clear: suspend () -> List<String>,
) {
    private val _notKept = MutableStateFlow(0)

    /** How many of the settings the page offers this device did not keep at the last write, or did not remove at a reset. */
    val notKept: StateFlow<Int> = _notKept.asStateFlow()

    private var next: (suspend () -> List<String>)? = null
    private var writing: Job? = null

    fun keep(config: CellVizConfig) = write { save(config) }

    fun forget() = write(clear)

    private fun write(what: suspend () -> List<String>) {
        next = what
        if (writing?.isActive == true) return
        writing = scope.launch {
            withContext(NonCancellable) {
                while (true) {
                    val now = next ?: break
                    next = null
                    val failed = now().count { it in CellVizConfigStore.OFFERED_KEYS }
                    // What an earlier position came to is said by nobody once a later one waits.
                    if (next == null) _notKept.value = failed
                }
            }
        }
    }
}
