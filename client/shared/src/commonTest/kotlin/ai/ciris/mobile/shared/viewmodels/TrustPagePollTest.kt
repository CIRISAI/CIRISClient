package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.PollPace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlin.test.Test
import kotlin.test.assertEquals

/** **The trust page reads again while a check is waiting, and only then** (CSD-052, CIRISClient#638). */
@OptIn(ExperimentalCoroutinesApi::class)
class TrustPagePollTest {

    private fun answer(state: String?) = VerifyStatusResponse(loaded = true, attestationStatus = "verified", manifest = state?.let { SoftwareManifest(it) })
    private val failed = VerifyStatusResponse(loaded = false, error = "timeout")

    private class Page(val scope: TestScope, var now: VerifyStatusResponse, node: Boolean = true, known: () -> Boolean = { true }) {
        val at = mutableListOf<Long>()
        val refreshes = mutableListOf<Boolean>()
        val drawn = mutableListOf<VerifyStatusResponse>()
        val poll = TrustPagePoll(
            read = { refresh -> at += scope.currentTime; refreshes += refresh; now },
            nodeOnly = { node }, publish = { drawn += it }, modeKnown = known,
        )
        val job = scope.backgroundScope.launch { poll.run() }
        fun after(ms: Long) { scope.advanceTimeBy(ms); scope.runCurrent() }
    }

    @Test
    fun waitingIsReadEveryFiveSecondsForAMinuteThenDoublingToSixty() = runTest {
        val page = Page(this, answer("waiting"))
        page.after(400_000)
        val gaps = page.at.zipWithNext { a, b -> b - a }
        assertEquals(0L, page.at.first(), "the page reads as it opens")
        assertEquals(List(12) { 5_000L } + listOf(10_000L, 20_000L, 40_000L, 60_000L, 60_000L, 60_000L), gaps.take(18))
    }

    /** CIRISClient#647: a slow node is asked less often, and never while an answer is still out. */
    @Test
    fun aSlowAnswerLengthensTheWaitAndNothingIsAskedBesideIt() = runTest {
        PollPace.clock = testTimeSource
        try {
            val at = mutableListOf<Long>()
            var open = 0; var worst = 0
            val poll = TrustPagePoll(
                read = { at += currentTime; worst = maxOf(worst, ++open); delay(20_000); open--; answer("waiting") },
                nodeOnly = { true }, publish = { },
            )
            backgroundScope.launch { poll.run() }
            advanceTimeBy(130_000)
            assertEquals(listOf(0L, 40_000L, 80_000L, 120_000L), at)
            assertEquals(1, worst)
        } finally { PollPace.clock = kotlin.time.TimeSource.Monotonic }
    }

    @Test
    fun everyOtherStateIsReadOnce() = runTest {
        for (state in listOf("verified", "files_match_with_caches", "mismatch", "not_registered", "not_checkable", "halted", null)) {
            val page = Page(this, answer(state))
            page.after(600_000)
            assertEquals(1, page.at.size, "$state")
            page.job.cancel()
        }
    }

    @Test
    fun theStateAfterWaitingEndsIt() = runTest {
        val page = Page(this, answer("waiting"))
        page.after(5_000)
        page.now = answer("verified")
        page.after(600_000)
        assertEquals(3, page.at.size)
        assertEquals("verified", page.drawn.last().manifest?.state)
    }

    @Test
    fun leavingThePageEndsIt() = runTest {
        val page = Page(this, answer("waiting"))
        page.after(5_000)
        page.job.cancel()
        page.after(600_000)
        assertEquals(2, page.at.size)
    }

    @Test
    fun refreshIsOneReadAndStartsThePaceOver() = runTest {
        val page = Page(this, answer("verified"))
        page.after(1_000)
        page.now = answer("waiting")
        page.poll.ask(refresh = true)
        page.after(0)
        assertEquals(listOf(false, true), page.refreshes)
        assertEquals("waiting", page.drawn.last().manifest?.state, "what came back is drawn")
        page.after(5_000)
        assertEquals(listOf(false, true, false), page.refreshes, "a timed read asks for no new check")
    }

    @Test
    fun anAskDuringATimedReadIsTheOneDrawn() = runTest {
        val gate = CompletableDeferred<Unit>()
        val drawn = mutableListOf<String?>()
        var reads = 0
        val poll = TrustPagePoll(
            read = { refresh -> if (++reads == 1) gate.await(); answer(if (refresh) "verified" else "mismatch") },
            nodeOnly = { true }, publish = { drawn += it.manifest?.state },
        )
        backgroundScope.launch { poll.run() }
        runCurrent()
        poll.ask(refresh = true)
        gate.complete(Unit)
        runCurrent()
        assertEquals(listOf<String?>("verified"), drawn)
    }

    @Test
    fun withAnAssistantItsWaitingAndAFailedReadAreReadAgain() = runTest {
        val waiting = listOf(
            answer(null).copy(levelPending = true),
            answer(null).copy(attestationStatus = "pending"),
            answer(null).copy(agentManifest = SoftwareManifest("waiting")),
            failed,
        )
        for (a in waiting) {
            val page = Page(this, a, node = false)
            page.after(5_000)
            assertEquals(2, page.at.size, "$a")
            page.job.cancel()
        }
        // Node-only, none of these is this device's to wait for.
        for (a in waiting) {
            val page = Page(this, a, node = true)
            page.after(600_000)
            assertEquals(1, page.at.size, "$a")
            page.job.cancel()
        }
    }

    @Test
    fun aFailedReadBetweenTwoWaitingOnesDoesNotEndIt() = runTest {
        val page = Page(this, answer("waiting"))
        page.after(0)
        page.now = failed
        page.after(5_000)
        page.now = answer("verified")
        page.after(5_000)
        assertEquals(3, page.at.size)
    }

    @Test
    fun beforeTheModeIsKnownThePageReadsAgain() = runTest {
        var known = false
        val page = Page(this, answer(null), node = false, known = { known })
        page.after(5_000)
        assertEquals(2, page.at.size)
        known = true
        page.after(600_000)
        assertEquals(3, page.at.size)
    }
}
