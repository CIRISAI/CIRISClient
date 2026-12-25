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

    /** Beside an AI assistant before 3.1 the device answers for itself, with a level nobody checked: not the assistant's. */
    @Test
    fun aLevelThisDeviceGaveForItselfIsNotDrawnAsTheAssistants() {
        assertEquals(TrustStatus(), TrustChipPoll.statusFrom(answered(2).copy(deviceAnswer = true)))
        assertEquals(2, TrustChipPoll.statusFrom(answered(2)).maxLevel)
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

    // ── A level that stays pending (CIRISClient#476: pending for the whole session on a phone) ──────────────

    @Test
    fun aLevelThatStaysPendingIsReadFastForAMinuteThenAtTheSettledPace() = runTest {
        val node = Node(then = answered(1, pending = true))
        val drawn = mutableListOf<TrustStatus>()
        val poll = TrustChipPoll(read = { node.read() }, publish = { drawn += it })
        backgroundScope.launch { poll.run() }

        // The first minute: every 5 s, as before.
        advanceTimeBy(TrustChipPoll.PENDING_FAST_READS * TrustChipPoll.PENDING_MS - 1)
        assertEquals(TrustChipPoll.PENDING_FAST_READS, node.reads)
        // Ten minutes more used to be 120 reads, twelve of the agent's thirty background requests a minute.
        advanceTimeBy(600_000L)
        val readsInTenMinutes = node.reads - TrustChipPoll.PENDING_FAST_READS
        assertTrue(readsInTenMinutes in 10..14, "one a minute once it has backed off, read $readsInTenMinutes")
        assertTrue(drawn.all { it.isLoaded && it.levelPending && it.maxLevel == 1 }, "and the chip still draws what was read")
    }

    @Test
    fun thePendingPaceDoublesFromFiveSecondsToTheSettledPace() {
        val pending = TrustStatus(maxLevel = 1, isLoaded = true, levelPending = true)
        val fast = TrustChipPoll.PENDING_FAST_READS
        assertEquals(TrustChipPoll.PENDING_MS, TrustChipPoll.nextDelayMs(pending, 0, pendingReads = 1))
        assertEquals(TrustChipPoll.PENDING_MS, TrustChipPoll.nextDelayMs(pending, 0, pendingReads = fast))
        assertEquals(
            listOf(10_000L, 20_000L, 40_000L, 60_000L, 60_000L),
            (1..5).map { TrustChipPoll.nextDelayMs(pending, 0, pendingReads = fast + it) },
        )
    }

    @Test
    fun aWakeReadsAPendingLevelFastAgain() = runTest {
        val node = Node(then = answered(1, pending = true))
        val poll = TrustChipPoll(read = { node.read() }, publish = {})
        backgroundScope.launch { poll.run() }
        advanceTimeBy(1_200_000L)
        val before = node.reads

        // The device attestation just finished, or the screen opened: read now, and fast for a minute.
        poll.readNow()
        runCurrent()
        advanceTimeBy(2 * TrustChipPoll.PENDING_MS + 1)
        assertEquals(before + 3, node.reads)
    }

    @Test
    fun theDeviceAttestationIsAskedForAgainWhileTheLevelStaysPendingWithBackOff() {
        var now = 0L
        val ask = DeviceAttestationAsk { now }
        val askedAt = mutableListOf<Long>()
        // A read answers "pending" every 5 s for two hours; the first ask failed and so did every one after.
        while (now <= 7_200_000L) {
            if (ask.dueOnPending()) askedAt += now
            now += 5_000L
        }
        // Once per process was the bug: after a failed ask the level stayed pending for the session.
        assertEquals(
            listOf(0L, 60_000L, 180_000L, 420_000L, 900_000L, 1_860_000L, 3_780_000L),
            askedAt,
            "at once, then 1, 2, 4, 8, 16 and 32 minutes after the ask before: seven asks in two hours",
        )
        // Then hourly: each ask is a provider call the host pays for.
        assertEquals(DeviceAttestationAsk.MAX_RETRY_MS, DeviceAttestationAsk.retryAfterMs(7))
        assertEquals(DeviceAttestationAsk.MAX_RETRY_MS, DeviceAttestationAsk.retryAfterMs(40))
    }

    @Test
    fun aLevelThatSettlesStartsTheAskingOver() {
        var now = 0L
        val ask = DeviceAttestationAsk { now }
        assertTrue(ask.dueOnPending())
        now += 5_000L
        assertFalse(ask.dueOnPending(), "the ask is out: the next read does not ask again")
        ask.settled()
        now += 5_000L
        assertTrue(ask.dueOnPending(), "a level that is pending again later is asked about at once")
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
