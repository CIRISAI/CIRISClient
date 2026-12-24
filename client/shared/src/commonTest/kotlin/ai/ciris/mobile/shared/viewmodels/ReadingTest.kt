package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** What came of a read and of a write, as the tickets, scheduler and tools pages keep it (CSD-012, CSD-013, CSD-014). */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadingTest {
    private fun answered(status: Int, body: String) = AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true)
    private val stopped = """{"detail":{"kind":"stopped_by_owner","message":"Held","since":"2026-12-01T00:00:00Z"}}"""
    private val crowded = """{"detail":"Too many requests","error":"rate_limit_exceeded","retry_after":5}"""

    @Test
    fun a_no_is_a_no_and_all_else_leaves_the_write_unknown() {
        assertEquals(NotDone.Declined("notice.stop.text"), NotDone.of(answered(423, stopped)))
        assertEquals(NotDone.Declined("auth.not_the_owner"), NotDone.of(answered(403, """{"detail":"ADMIN role required"}""")))
        assertEquals(NotDone.Declined("mobile.state_too_many_requests"), NotDone.of(answered(429, crowded)))
        // A no without a reason the bundle has: said, and never in the AI assistant's own English.
        for ((status, body) in listOf(400 to """{"detail":"Invalid cron"}""", 422 to """{"detail":[]}""", 404 to """{"detail":"Task not found: t1"}""")) {
            assertEquals(NotDone.Declined(null), NotDone.of(answered(status, body)), "$status")
        }
        val unknown = listOf(
            answered(404, ""), // the device's own: no AI assistant is behind it now, which says nothing about the write
            answered(500, """{"detail":"Ticket created but failed to retrieve"}"""),
            answered(502, """{"error":"bad gateway","reason_id":"proxy.agent_not_answering"}"""),
            IllegalStateException("connection reset"),
        )
        for (e in unknown) assertEquals(NotDone.NotKnown, NotDone.of(e), "$e")
    }

    @Test
    fun a_time_limit_is_a_failed_read_and_a_visit_that_ended_is_none() = runTest {
        assertEquals(Reading.NotAnswered(ReadFailure.Failed(null)), readingOf<Int> { withTimeout(1) { awaitCancellation() } })
        assertEquals(NotDone.NotKnown, outcomeOf { withTimeout(1) { awaitCancellation() } })

        var read: Reading<Int>? = null
        val visit = launch { read = readingOf { awaitCancellation() } }
        runCurrent()
        visit.cancelAndJoin()
        assertNull(read, "a read that nobody waits for any more writes nothing")
    }

    @Test
    fun a_failure_is_kept_without_the_exceptions_text() = runTest {
        suspend fun failureOf(e: Exception) = readingOf<Int> { throw e }.failure()!!
        assertIs<ReadFailure.Failed>(failureOf(RuntimeException("API error: HTTP 500")))
        assertIs<ReadFailure.NotOnThisNode>(failureOf(answered(404, "")))
        assertEquals("notice.stop.text", assertIs<ReadFailure.Refused>(failureOf(answered(423, stopped))).textKey)
        for (e in listOf(RuntimeException("API error: HTTP 500"), answered(500, """{"detail":"boom"}"""), answered(404, ""), answered(423, stopped))) {
            assertNull(failureOf(e).detail, "$e")
        }
    }

    @Test
    fun the_state_says_where_the_read_is() {
        fun word(reading: Reading<List<String>>) = reading.stateWord { if (it.isEmpty()) "empty" else "populated" }
        assertEquals("idle", word(Reading.Idle))
        assertEquals("loading", word(Reading.Pending))
        assertEquals("empty", word(Reading.Answered(emptyList())))
        assertEquals("populated", word(Reading.Answered(listOf("a"))))
        assertEquals("error", word(Reading.NotAnswered(ReadFailure.Failed(null))))
        assertEquals("refused", word(Reading.NotAnswered(ReadFailure.Refused("notice.stop.text"))))
        assertEquals("not_on_this_node", word(Reading.NotAnswered(ReadFailure.NotOnThisNode())))
    }
}
