package ai.ciris.mobile.shared.backend

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A node that changes its store at its first start answers nothing for minutes, and is let finish (server 0.7.7). */
@OptIn(ExperimentalCoroutinesApi::class)
class FirstStartTest {
    private val minute = 60_000L

    private suspend fun TestScope.wait(answersAt: Long = Long.MAX_VALUE, endsAt: Long = Long.MAX_VALUE) = awaitFirstAnswer(
        answers = { currentTime >= answersAt },
        ended = { if (currentTime >= endsAt) "it ended" else null },
        now = { currentTime },
    )

    @Test
    fun aNodeThatNeedsThreeOrNineMinutesIsWaitedFor() = runTest {
        assertIs<FirstAnswer.Answered>(wait(answersAt = 3 * minute))
        assertEquals(3 * minute, currentTime)
        assertIs<FirstAnswer.Answered>(wait(answersAt = 12 * minute))
        assertEquals(12 * minute, currentTime)
    }

    @Test
    fun oneThatEndsInTheMiddleIsSaidToHaveEndedAtOnce() = runTest {
        assertEquals(FirstAnswer.Ended("it ended"), wait(endsAt = 2 * minute))
        assertEquals(2 * minute, currentTime)
    }

    @Test
    fun oneThatNeverAnswersEndsTheWaitAfterTenMinutes() = runTest {
        assertEquals(FirstAnswer.Silent, wait())
        assertEquals(10 * minute, currentTime)
    }

    @Test
    fun timeAPhoneSleptIsNotTimeTheNodeHad() = runTest {
        var slept = 0L
        var reads = 0
        val r = awaitFirstAnswer(
            // After a minute the phone sleeps for eight hours; the node needs two minutes more when it wakes.
            answers = { if (++reads == 60) slept = 8 * 60 * minute; reads >= 180 },
            ended = { null },
            now = { currentTime + slept },
        )
        assertIs<FirstAnswer.Answered>(r)
    }

    @Test
    fun aPhoneStopsTheRuntimeForBatteryOnlyOnceTheStartHasAnsweredOrHadItsTime() {
        assertFalse(FirstStart.mayStopForBattery(startUnderWay = true, answered = false, sinceStartMs = 3 * minute))
        assertFalse(FirstStart.mayStopForBattery(startUnderWay = true, answered = false, sinceStartMs = 9 * minute))
        assertTrue(FirstStart.mayStopForBattery(startUnderWay = true, answered = false, sinceStartMs = 10 * minute))
        assertTrue(FirstStart.mayStopForBattery(startUnderWay = true, answered = true, sinceStartMs = 3 * minute))
        assertTrue(FirstStart.mayStopForBattery(startUnderWay = false, answered = false, sinceStartMs = 3 * minute))
    }
}
