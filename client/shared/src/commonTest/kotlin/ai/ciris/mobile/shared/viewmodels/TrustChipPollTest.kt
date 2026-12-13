package ai.ciris.mobile.shared.viewmodels

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **The trust chip keeps reading** (CIRISClient#456): two `/v1/system/verify-status` timeouts used to end the
 * loop that reads it, and the chip stayed where it was for the session. A failed read draws no level, the loop
 * backs off and never stops, and a wake (the screen opening, the app back in the foreground) reads at once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrustChipPollTest {

    private fun answered(level: Int, pending: Boolean = false) =
        VerifyStatusResponse(loaded = true, maxLevel = level, levelPending = pending, keyStatus = "portal_active", attestationStatus = "verified")

    /** What `getVerifyStatus` hands back when the request timed out: not loaded, and why. */
    private fun timedOut() = VerifyStatusResponse(loaded = false, error = "Request timeout has expired")

    private class Node(vararg scripted: VerifyStatusResponse, val then: VerifyStatusResponse) {
        private val script = ArrayDeque(scripted.toList())
        var reads = 0
        fun read(): VerifyStatusResponse {
            reads++
            return script.removeFirstOrNull() ?: then
        }
    }

    @Test
    fun twoTimeoutsThenAGoodAnswerEndAtTheGoodAnswer() = runTest {
        val node = Node(timedOut(), timedOut(), then = answered(5))
        val drawn = mutableListOf<TrustStatus>()
        val poll = TrustChipPoll(read = { node.read() }, publish = { drawn += it })
        backgroundScope.launch { poll.run() }

        runCurrent()
        assertEquals(1, node.reads)
        advanceTimeBy(TrustChipPoll.RETRY_BASE_MS + 1)
        assertEquals(2, node.reads)
        // Neither failed read drew a level: the chip shows "not read", never 0 of 5.
        assertTrue(drawn.all { !it.isLoaded && it.maxLevel == 0 && !it.levelPending }, "drawn=$drawn")

        advanceTimeBy(2 * TrustChipPoll.RETRY_BASE_MS + 1)
        assertEquals(3, node.reads)
        assertEquals(TrustStatus(maxLevel = 5, isLoaded = true, keyStatus = "portal_active", attestationStatus = "verified"), drawn.last())

        // And it goes on reading for the session, at the settled pace.
        advanceTimeBy(TrustChipPoll.SETTLED_MS + 1)
        assertEquals(4, node.reads)
    }

    @Test
    fun aNodeThatNeverAnswersIsAskedForTheWholeSessionMoreSlowly() = runTest {
        val node = Node(then = timedOut())
        val drawn = mutableListOf<TrustStatus>()
        val poll = TrustChipPoll(read = { node.read() }, publish = { drawn += it })
        backgroundScope.launch { poll.run() }

        // At 0, 5, 15, 35 and 75 s, then every 60 s: five reads in the first 76 s, one a minute after.
        advanceTimeBy(76_000)
        assertEquals(5, node.reads)
        advanceTimeBy(10 * TrustChipPoll.SETTLED_MS)
        assertEquals(15, node.reads)
        assertTrue(drawn.none { it.isLoaded })
    }

    @Test
    fun theBackOffDoublesAndStopsAtTheSettledPace() {
        val notRead = TrustStatus()
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L, 60_000L), (1..6).map { TrustChipPoll.nextDelayMs(notRead, it) })
        assertEquals(60_000L, TrustChipPoll.nextDelayMs(notRead, 500))
        assertEquals(TrustChipPoll.PENDING_MS, TrustChipPoll.nextDelayMs(TrustStatus(isLoaded = true, levelPending = true), 0))
        assertEquals(TrustChipPoll.SETTLED_MS, TrustChipPoll.nextDelayMs(TrustStatus(maxLevel = 4, isLoaded = true), 0))
    }

    @Test
    fun aFailedReadCarriesNoLevelWhateverItsBodySaid() {
        val refused = VerifyStatusResponse(loaded = false, maxLevel = 3, levelPending = true, error = "HTTP 503")
        assertEquals(TrustStatus(), TrustChipPoll.statusFrom(refused))
        assertEquals(TrustStatus(), TrustChipPoll.statusFrom(null))
        assertFalse(TrustChipPoll.statusFrom(refused).isLoaded)
    }

    @Test
    fun aReadThatThrowsIsAFailedReadAndTheLoopGoesOn() = runTest {
        var reads = 0
        val drawn = mutableListOf<TrustStatus>()
        val poll = TrustChipPoll(
            read = { if (reads++ == 0) throw IllegalStateException("socket closed") else answered(4) },
            publish = { drawn += it },
        )
        backgroundScope.launch { poll.run() }
        advanceTimeBy(TrustChipPoll.RETRY_BASE_MS + 1)
        assertEquals(listOf(false, true), drawn.map { it.isLoaded })
        assertEquals(4, drawn.last().maxLevel)
    }

    @Test
    fun aPendingLevelIsReadFastAndAsksForTheAttestationAfterAFailedRead() = runTest {
        // The stop this replaces: a failed read looked like "nothing pending", so the attestation was never asked for.
        val node = Node(timedOut(), answered(0, pending = true), answered(0, pending = true), then = answered(5))
        var asked = 0
        val drawn = mutableListOf<TrustStatus>()
        val poll = TrustChipPoll(read = { node.read() }, publish = { drawn += it }, onPending = { asked++ })
        backgroundScope.launch { poll.run() }

        advanceTimeBy(TrustChipPoll.RETRY_BASE_MS + 1)
        assertEquals(1, asked)
        assertTrue(drawn.last().levelPending)
        advanceTimeBy(2 * TrustChipPoll.PENDING_MS + 1)
        assertEquals(4, node.reads)
        assertEquals(5, drawn.last().maxLevel)
        assertFalse(drawn.last().levelPending)
    }

    @Test
    fun comingBackToTheForegroundReadsAtOnceAndStartsTheBackOffOver() = runTest {
        val node = Node(timedOut(), timedOut(), timedOut(), then = answered(5))
        val drawn = mutableListOf<TrustStatus>()
        val poll = TrustChipPoll(read = { node.read() }, publish = { drawn += it })
        backgroundScope.launch { poll.run() }

        advanceTimeBy(TrustChipPoll.RETRY_BASE_MS + 2 * TrustChipPoll.RETRY_BASE_MS + 1)
        assertEquals(3, node.reads)
        // The next read is 20 s away. The app comes back: it is read now.
        poll.readNow()
        runCurrent()
        assertEquals(4, node.reads)
        assertEquals(5, drawn.last().maxLevel)
    }
}
