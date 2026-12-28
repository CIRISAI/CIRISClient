package ai.ciris.mobile.shared.calls.media

import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * When the next 20 ms frame of a test source is due: counted from the first one, so that the time a frame takes, and a wait that
 * ends late, are made up for by the next wait and don't add up. A receiver that plays 50 frames a second is given 50.
 *
 * Held up for longer than [MAX_BEHIND] (an app put aside, a debugger), it counts anew and sends no burst of what was missed.
 */
internal class FramePace(
    private val clock: TimeSource = TimeSource.Monotonic,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
) {
    private var from: TimeMark? = null
    private var frames = 0L

    /** Call it before every frame: it ends when that frame is due. The first is due at once. */
    suspend fun next() {
        val start = from ?: clock.markNow().also { from = it }
        val wait = (frames * CallAudioFormat.FRAME_MS).milliseconds - start.elapsedNow()
        if (wait < -MAX_BEHIND) {
            from = clock.markNow()
            frames = 0
        } else if (wait.isPositive()) sleep(wait)
        frames++
    }

    companion object {
        val MAX_BEHIND = 200.milliseconds
    }
}
