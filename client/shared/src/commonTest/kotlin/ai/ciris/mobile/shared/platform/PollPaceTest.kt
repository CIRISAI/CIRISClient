package ai.ciris.mobile.shared.platform

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.TimeSource

/** The wait of a repeating read (CIRISClient#647): from the answer, longer after a slow one, never past the bound. */
@OptIn(ExperimentalCoroutinesApi::class)
class PollPaceTest {
    @AfterTest fun tearDown() { PollPace.clock = TimeSource.Monotonic; AppVisibility.resetForTests() }

    @Test
    fun theWaitIsTheIntervalOrTheReadWhicheverIsLongerUpToTheBound() {
        assertEquals(10_000, PollPace.waitMs(10_000, 200))
        assertEquals(25_000, PollPace.waitMs(10_000, 25_000))
        assertEquals(PollPace.MAX_STRETCH_MS, PollPace.waitMs(10_000, 90_000))
        assertEquals(60_000, PollPace.waitMs(60_000, 45_000), "a longer interval is never shortened")
    }

    /** The starts of a loop's reads in ten minutes. */
    private fun TestScope.starts(readTakesMs: Long): List<Long> {
        PollPace.clock = testTimeSource
        val at = mutableListOf<Long>()
        backgroundScope.launch {
            val pace = PollPace()
            while (true) { at += testScheduler.currentTime; delay(readTakesMs); pace.pause(10_000) }
        }
        advanceTimeBy(600_000)
        return at
    }

    @Test
    fun aSlowNodeIsAskedLessOften() = runTest {
        assertEquals(listOf(0L, 50_000L, 100_000L), starts(readTakesMs = 25_000).take(3))
    }

    @Test
    fun aQuickNodeIsAskedAtTheInterval() = runTest {
        assertEquals(listOf(0L, 10_100L, 20_200L), starts(readTakesMs = 100).take(3))
    }

    @Test
    fun aReadHeldInTheBackgroundDoesNotStretchTheWaitAfterTheReturn() = runTest {
        PollPace.clock = testTimeSource
        AppVisibility.resetForTests({ testScheduler.currentTime })
        val pace = PollPace()
        AppVisibility.reportBackground()
        delay(3_600_000)
        AppVisibility.reportForeground()
        assertEquals(10_000, pace.pause(10_000))
        delay(20_000)
        assertEquals(20_000, pace.pause(10_000), "and the next one is measured again")
    }
}
