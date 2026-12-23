package ai.ciris.mobile.shared.platform

import kotlinx.coroutines.delay
import kotlin.time.TimeSource

/**
 * **How long a repeating read waits before it asks again** (CIRISClient#647): its interval, counted from the answer
 * before, or as long as that answer took where that was longer, up to [MAX_STRETCH_MS]. A slow node is asked less
 * often, not more.
 *
 * One per loop. The loop awaits its read, then calls [pause]:
 * ```
 * val pace = PollPace()
 * while (true) { read(); pace.pause(POLL_MS) }
 * ```
 * Awaiting is the half this class cannot see: a loop that starts its read and does not wait for it has the pace of a
 * clock. `client/tools/check_poll_overlap.py` holds every loop in the app to both halves.
 */
internal class PollPace {
    private var since = clock.markNow()
    private var visibility = AppVisibility.state.value

    /** Wait before the next read. Returns the milliseconds waited. */
    suspend fun pause(intervalMs: Long, sleep: suspend (Long) -> Unit = { delay(it) }): Long {
        // A read held while the app was in the background says nothing about how fast the node answers.
        val took = if (AppVisibility.state.value == visibility) since.elapsedNow().inWholeMilliseconds else 0L
        val wait = waitMs(intervalMs, took)
        sleep(wait)
        since = clock.markNow()
        visibility = AppVisibility.state.value
        return wait
    }

    companion object {
        /** The longest wait a slow answer can cause: the client's request timeout. A longer interval stays as it is. */
        const val MAX_STRETCH_MS = 30_000L

        /** The clock; tests replace it with virtual time. */
        internal var clock: TimeSource = TimeSource.Monotonic

        fun waitMs(intervalMs: Long, tookMs: Long): Long = maxOf(intervalMs, tookMs.coerceAtMost(MAX_STRETCH_MS))
    }
}
