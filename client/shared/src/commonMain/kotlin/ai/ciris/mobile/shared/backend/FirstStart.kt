package ai.ciris.mobile.shared.backend

import kotlinx.coroutines.delay
import kotlinx.datetime.Clock

/**
 * THE FIRST START AFTER AN UPDATE IS LET FINISH (server 0.7.7; CSD-080 section 2).
 *
 * A node that has to change its store works for a while with its process alive and no API at all: seconds on a
 * computer, a minute or more on a phone, and the version before cannot open the store once it has begun. The app read
 * the silence as a failure and started CIRIS again in the middle of it.
 *
 * So until the node has answered once since it was started, silence means "not yet" for as long as its host is alive,
 * up to [LIMIT_MS]. A host that says it has ended is believed at once. What has answered and then falls silent is
 * another question, and [BackendSupervisor] keeps its shorter waits for that.
 */
object FirstStart {
    const val LIMIT_MS = 600_000L
    const val LIMIT_SECONDS = (LIMIT_MS / 1000).toInt()

    /**
     * The most one step of a wait may count for. A phone suspends the app and its node together: the hours it slept
     * are not time the node had, and coming back to an expired wait would start CIRIS again in the middle.
     */
    const val LONGEST_STEP_MS = 15_000L

    fun counted(ms: Long): Long = ms.coerceIn(0, LONGEST_STEP_MS)

    /**
     * May a phone's host stop its runtime to save battery now? Not while a start is under way that has not answered
     * once, for at most [LIMIT_MS] since it began: that would end it in the middle of its store.
     */
    fun mayStopForBattery(startUnderWay: Boolean, answered: Boolean, sinceStartMs: Long): Boolean =
        !startUnderWay || answered || sinceStartMs >= LIMIT_MS
}

/** How a wait for the first answer ended. */
sealed interface FirstAnswer {
    /** It answered, at read number [attempt] (0 is the first). */
    data class Answered(val attempt: Int) : FirstAnswer

    /** The host says it has ended, and why when it knows. */
    data class Ended(val why: String) : FirstAnswer

    /** Alive, or not known to have ended, and silent for the whole time. */
    data object Silent : FirstAnswer
}

/**
 * Ask once a second until the node answers, its host has [ended], or [limitMs] of time awake has passed. Starts and
 * stops nothing. [before] runs before each read; what it throws ends the wait.
 */
suspend fun awaitFirstAnswer(
    answers: suspend () -> Boolean,
    ended: suspend () -> String?,
    limitMs: Long = FirstStart.LIMIT_MS,
    now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    before: suspend (attempt: Int) -> Unit = {},
): FirstAnswer {
    var awake = 0L
    var attempt = 0
    var last = now()
    while (true) {
        before(attempt)
        if (answers()) return FirstAnswer.Answered(attempt)
        ended()?.let { return FirstAnswer.Ended(it) }
        val t = now()
        awake += FirstStart.counted(t - last)
        last = t
        if (awake >= limitMs) return FirstAnswer.Silent
        delay(1_000)
        attempt++
    }
}
