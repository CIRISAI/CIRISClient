package ai.ciris.mobile.shared.viewmodels

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The choices about how the app looks (CSD-022): the name this device keeps each under, and the words that name it. */
enum class LookChoice(val storedAs: String, val nameKey: String) {
    LIVE_BACKGROUND("live_background_enabled", "mobile.settings_live_memory_bg"),
    CLASSIC_VIZ("force_classic_viz", "mobile.settings_classic_viz"),
    THEME("color_theme", "mobile.settings_color_palette"),
    BRIGHTNESS("brightness_preference", "mobile.settings_brightness"),
}

/**
 * Keeps on this device what a person chose for the look of the app, and says which of it was not kept.
 *
 * One write at a time, and of a choice made again while a write is out only the last is written (as `CellVizKeeper` does
 * for the cell): two writes at once could end in the other order, and the older choice would be the one this device keeps.
 * A write that has begun is finished though the app lets go of the page.
 *
 * For the main thread, like the view model that holds it.
 */
class LookKeeper(
    private val scope: CoroutineScope,
    /** Writes one choice; answers whether this device kept it. */
    private val save: suspend (LookChoice, String) -> Boolean,
) {
    private val _notKept = MutableStateFlow<Set<LookChoice>>(emptySet())

    /** The choices whose next start would bring another value than the one drawn now. */
    val notKept: StateFlow<Set<LookChoice>> = _notKept.asStateFlow()

    private val held = mutableMapOf<LookChoice, String>()
    private val waiting = mutableMapOf<LookChoice, String>()
    private var writing: Job? = null

    /** What this device was found to hold when the app started. */
    fun found(choice: LookChoice, value: String) { held[choice] = value }

    fun keep(choice: LookChoice, value: String) {
        waiting[choice] = value
        if (writing?.isActive == true) return
        writing = scope.launch {
            withContext(NonCancellable) {
                while (true) {
                    val next = waiting.keys.firstOrNull() ?: break
                    val wanted = waiting.remove(next) ?: break
                    if (save(next, wanted)) held[next] = wanted
                    // What an earlier choice came to is said by nobody once a later one waits.
                    if (next !in waiting) _notKept.update { if (held[next] == wanted) it - next else it + next }
                }
            }
        }
    }
}
