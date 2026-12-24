package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * WHETHER THIS DEVICE HAS AN OWNER, from the node's two reads (CSD-080 section 2.2, `setup` with `owner_seen`).
 *
 * The launch opens the wizard on "nobody owns it" and a sign-in on "it has an owner". A read that failed is neither:
 * it used to count as "nobody", so an owner whose node was slow, or refused to say, was sent to set the device up again.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FirstRunCheckTest {

    private class Reads(private val setup: suspend () -> Boolean, private val onRecord: suspend () -> String? = { null }) : OwnerReads {
        var setups = 0
        var owners = 0
        override suspend fun setupRequired(): Boolean { setups++; return setup() }
        override suspend fun owner(): String? { owners++; return onRecord() }
    }

    /** What the client throws for an answer that is no success. */
    private fun answer(status: Int, body: String = "") =
        AnsweredError.of("API error: HTTP $status", status, body, carriedSession = false)

    private val offDevice = """{"error":"first-run setup is served on-device only","reason_id":"auth.loopback_only"}"""

    private suspend fun once(setup: suspend () -> Boolean, owner: suspend () -> String? = { null }): OwnerAnswer =
        askOwnerOnce(Reads(setup, owner), known = { it == "auth.loopback_only" })

    @Test
    fun aNodeThatSaysItIsSetUpHasAnOwner() = runTest {
        val reads = Reads({ false })
        assertEquals(OwnerAnswer.Owned, askOwnerOnce(reads) { true })
        assertEquals(0, reads.owners, "the owner on record is asked only where setup is still to be done")
    }

    @Test
    fun setupStillToBeDoneIsAFirstRunOnlyWhereNobodyIsOnRecord() = runTest {
        assertEquals(OwnerAnswer.FirstRun, once({ true }))
        assertEquals(OwnerAnswer.FirstRun, once({ true }, { "" }), "an empty owner names nobody")
        assertEquals(OwnerAnswer.Owned, once({ true }, { "wa-2026-01" }), "the wizard would claim an owned device a second time")
    }

    @Test
    fun anOwnerOnRecordAnswersEvenWhereTheSetupReadBroke() = runTest {
        assertEquals(OwnerAnswer.Owned, once({ throw answer(503) }, { "wa-2026-01" }))
    }

    @Test
    fun aRefusalIsSaidAsOneWithItsReason() = runTest {
        val setup = assertIs<OwnerAnswer.Refused>(once({ throw answer(403, offDevice) }))
        assertEquals("auth.loopback_only", setup.textKey)
        assertTrue("/v1/setup/status" in setup.detail && "403" in setup.detail, setup.detail)
        val owner = assertIs<OwnerAnswer.Refused>(once({ true }, { throw answer(403, offDevice) }))
        assertEquals("auth.loopback_only", owner.textKey)
        // The client's other refusal type carries the same.
        val node = once({ throw NodeRefusal("auth.loopback_only", "on-device only", 403) })
        assertEquals("auth.loopback_only", assertIs<OwnerAnswer.Refused>(node).textKey)
    }

    @Test
    fun aReadThatFailedIsNeverANewDevice() = runTest {
        val broken: Map<String, Throwable> = mapOf(
            "nothing answered" to IllegalStateException("Connection refused"),
            "it broke" to answer(500, "<html>"),
            "not up yet" to answer(503, """{"error":"starting"}"""),
            "no reason given" to answer(403, """{"error":"no"}"""),
            "a reason without words here" to answer(403, """{"error":"no","reason_id":"auth.some_new_reason"}"""),
            "something else is not there" to answer(404, """{"error":"no such owner","reason_id":"setup.owner_gone"}"""),
        )
        for ((name, failure) in broken) {
            assertIs<OwnerAnswer.NotKnown>(once({ throw failure }), "$name, for the setup read")
            assertIs<OwnerAnswer.NotKnown>(once({ true }, { throw failure }), "$name, for the owner on record")
            assertIs<OwnerAnswer.NotKnown>(once({ throw failure }, { throw failure }), "$name, for both")
        }
        val said = assertIs<OwnerAnswer.NotKnown>(once({ throw answer(500) }, { throw IllegalStateException("Connection refused") }))
        assertTrue("/v1/setup/status" in said.detail && "/v1/setup/owned-nodes" in said.detail, "the log names both reads: ${said.detail}")
    }

    /** The one failure with a meaning: a node older than the route answers it with a bare 404. */
    @Test
    fun aNodeOlderThanTheRoutesIsStillReadFromTheOtherOne() = runTest {
        assertEquals(OwnerAnswer.FirstRun, once({ throw answer(404) }))
        assertEquals(OwnerAnswer.Owned, once({ throw answer(404) }, { "wa-2026-01" }))
        assertEquals(OwnerAnswer.FirstRun, once({ true }, { throw answer(404) }))
    }

    @Test
    fun itIsAskedAgainUntilItHasAnAnswer() = runTest {
        var asked = 0
        val said = mutableListOf<Int>()
        val reads = Reads({ if (++asked < 4) throw answer(503) else false })
        val answer = askOwner(reads, nowMs = { currentTime }, known = { true }) { said += it }
        assertEquals(OwnerAnswer.Owned, answer)
        assertEquals(listOf(1, 2, 3), said, "the status line hears how often it was asked")
        assertEquals(1_500L, currentTime)
    }

    @Test
    fun itStopsAfterItsTimeAndSaysHowLongItWas() = runTest {
        val reads = Reads({ throw answer(503) }, { throw answer(503) })
        val said = assertIs<OwnerAnswer.NotKnown>(askOwner(reads, limitMs = 30_000, nowMs = { currentTime }, known = { true }))
        assertEquals(30, said.seconds)
        assertEquals(30_000L, currentTime)
        assertEquals(61, reads.setups)
    }

    /** After setup the node starts again: nothing is there for a while, and four minutes are four by the clock. */
    @Test
    fun aNodeThatIsStillStartingIsWaitedForAndNotAsked() = runTest {
        val reads = Reads({ true }, { "wa-2026-01" })
        val answer = askOwner(
            reads, limitMs = 240_000, everyMs = 1_000, nowMs = { currentTime }, known = { true }, up = { currentTime >= 90_000 },
        )
        assertEquals(OwnerAnswer.Owned, answer)
        assertEquals(90_000L, currentTime)
        assertEquals(1, reads.setups, "it is asked once it is there")
    }

    @Test
    fun aNodeThatDoesNotComeBackIsSaidAfterTheTimeThatPassed() = runTest {
        // Each look takes three seconds to fail: counted by its turns, 240 of them would be sixteen minutes.
        val slow = askOwner(
            Reads({ false }), limitMs = 240_000, everyMs = 1_000, nowMs = { currentTime }, known = { true },
            up = { delay(3_000); false },
        )
        assertEquals(currentTime / 1000, assertIs<OwnerAnswer.NotKnown>(slow).seconds.toLong(), "it says the time it took")
        assertTrue(currentTime in 240_000..244_000, "it waited ${currentTime}ms")
    }

    /** A phone that was put away for an hour comes back to a wait that goes on, not to one that is over. */
    @Test
    fun theTimeADeviceSleptIsNoTimeTheNodeHad() = runTest {
        var slept = 0L
        var asked = 0
        val reads = Reads({ if (++asked == 2) slept = 3_600_000; if (asked < 6) throw answer(503) else false })
        assertEquals(OwnerAnswer.Owned, askOwner(reads, limitMs = 60_000, nowMs = { currentTime + slept }, known = { true }))
    }

    @Test
    fun aRefusalIsNotAskedAgain() = runTest {
        val reads = Reads({ throw answer(403, offDevice) })
        assertIs<OwnerAnswer.Refused>(askOwner(reads, nowMs = { currentTime }, known = { true }))
        assertEquals(1, reads.setups)
        assertEquals(0L, currentTime)
    }

    /** A connection that is taken and never answered held the launch for as long as the client's own limit. */
    @Test
    fun aReadThatHangsIsOneAskingAndNotTheWholeWait() = runTest {
        var hung = false
        val reads = Reads({ if (!hung) { hung = true; awaitCancellation() } else false })
        assertEquals(OwnerAnswer.Owned, askOwner(reads, nowMs = { currentTime }, known = { true }))
        assertEquals(2, reads.setups)
        assertTrue(currentTime < 12_000, "it waited ${currentTime}ms on one read")
    }

    @Test
    fun aLaunchThatIsLetGoIsNotReadAsAnAnswer() = runTest {
        assertFailsWith<CancellationException> { askOwnerOnce(Reads({ throw CancellationException("the screen left") })) { true } }
    }
}
