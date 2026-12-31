package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.platform.errorForLog
import kotlinx.coroutines.delay

/**
 * **A node that binds late is "not yet", never "absent"** (CIRISClient#254).
 *
 * Eric's second phone (SM-S737TL, Android 8.1, armeabi-v7a, 1.8 GB): Login
 * composed and asked the local node about capabilities and the owner's
 * federation identity at 19:43:28. The embedded Python printed its first line
 * at 19:44:04, and the node bound :4243 some time after the agent's API was up
 * at 19:44:30. Both probes ran exactly once, both answered "unreachable", and
 * nothing asked again. So a healthy, unclaimed node never got its claim section,
 * and the phone could not be claimed. The gate's x86_64 emulator never shows
 * this gap: its node is up before Login composes.
 *
 * Both probes already knew that "could not ask" is not "the answer is no". That
 * is why an unreachable node renders no section, rather than inviting the owner
 * to create an identity they already have. What they lacked was a second
 * question. This is the second question, on a capped backoff, asked until the
 * node answers.
 *
 * Login never waits on it. A node that never comes up leaves agent sign-in
 * exactly as usable as before, with one cheap refused connect every
 * [BACKOFF_MS] cap.
 */
object NodeReprobe {

    /** Delay after the 1st, 2nd, … unanswered probe; the last value repeats. */
    val BACKOFF_MS: List<Long> = listOf(2_000, 4_000, 8_000, 16_000, 30_000)

    fun delayAfter(failures: Int): Long = BACKOFF_MS[failures.coerceIn(0, BACKOFF_MS.lastIndex)]

    /**
     * Run [probe] until [answered] holds, passing every result to [onResult] so
     * the UI shows the latest verdict, not the first one. Returns the answering
     * result. Cancellation (the caller's effect restarting or leaving
     * composition) ends the loop, as it should.
     */
    suspend fun <T> untilAnswered(
        answered: (T) -> Boolean,
        onResult: (T) -> Unit = {},
        sleep: suspend (Long) -> Unit = { delay(it) },
        probe: suspend () -> T,
    ): T {
        var failures = 0
        while (true) {
            val result = probe()
            onResult(result)
            if (answered(result)) return result
            sleep(delayAfter(failures++))
        }
    }
}
