package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.ui.screens.AuditContextLine
import ai.ciris.mobile.shared.ui.screens.AuditFilter
import ai.ciris.mobile.shared.ui.screens.AuditScreenState
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **The entries drawn are the answer to the question on the page** (CSD-071, CIRISClient#726, #701, #702): nothing of an
 * earlier answer stands under a new question, a next page that fails takes no row away and is the one asked for again,
 * and a visit starts with nothing read and no filter.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuditVisitTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setup() {
        Dispatchers.setMain(dispatcher)
        kotlinx.coroutines.runBlocking { AgentRateGovernor.resetForTests() }
    }

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest fun tearDown() {
        Dispatchers.resetMain()
        kotlinx.coroutines.runBlocking { AgentRateGovernor.resetForTests() }
    }

    private fun entry(id: String, context: String = "{}") =
        """{"id":"$id","action":"SPEAK","actor":"agent","timestamp":"2026-12-22T00:00:00+00:00","context":$context}"""

    private fun listed(vararg ids: String, total: Int = ids.size) =
        200 to """{"data":{"entries":[${ids.joinToString { entry(it) }}],"total":$total,"offset":0,"limit":100,"integrity_checked":true}}"""

    private val server = AskedServer(dispatcher) { listed("a") }
    private val vm = AuditViewModel(server.client)
    private val now get() = vm.state.value
    private fun rows() = now.entries.map { it.id }
    private fun asked(name: String) = server.asks.last().query[name]

    private val noes: List<Pair<Pair<Int, String>, (ReadFailure?) -> Unit>> = listOf(
        (500 to """{"detail":"boom"}""") to { assertIs<ReadFailure.Failed>(it) },
        (404 to """{"detail":"Not Found"}""") to { assertIs<ReadFailure.NotOnThisNode>(it) },
        (423 to """{"detail":{"kind":"stopped_by_owner","message":"stopped","since":"2026-12-24T10:00:00Z"}}""") to
            { assertEquals(RefusedText.STOPPED, assertIs<ReadFailure.Refused>(it).textKey) },
        (429 to """{"detail":"Too many requests","error":"rate_limit_exceeded","retry_after":1}""") to
            { assertEquals(RefusedText.TOO_MANY_REQUESTS, assertIs<ReadFailure.Refused>(it).textKey) },
        (401 to """{"detail":"Invalid session token"}""") to
            { assertEquals(RefusedText.SESSION_ENDED, assertIs<ReadFailure.Refused>(it).textKey) },
    )

    // csd-case: CSD-071 entries=ok
    // csd-case: CSD-071 entries.answer=listed
    @Test
    fun eachQuestionLetsGoOfTheAnswerBeforeItAndALateOneIsNotDrawn() = runTest(dispatcher) {
        server.answer = { listed("a", total = 250) }
        vm.startPolling(); runCurrent()
        assertEquals(listOf("a"), rows())

        val questions: List<Pair<String, () -> Unit>> = listOf(
            "refresh" to { vm.refresh() },
            "a filter" to { vm.updateFilter(now.filter.copy(severity = "error")) },
            "clear" to { vm.updateFilter(AuditFilter()) },
        )
        for ((name, ask) in questions) {
            val first = CompletableDeferred<Pair<Int, String>>()
            val second = CompletableDeferred<Pair<Int, String>>()
            server.answer = { first.await() }
            ask(); runCurrent()
            assertEquals(AuditScreenState(filter = now.filter, isLoading = true), now, "$name: nothing of the answer before it")

            server.answer = { second.await() }
            vm.updateFilter(now.filter.copy(outcome = "failure")); runCurrent()
            assertEquals("failure", asked("outcome"))
            second.complete(listed("b")); runCurrent()
            first.complete(listed("late")); runCurrent()
            assertEquals(listOf("b"), rows(), "$name: the answer to the question on the page stays")
            assertEquals(1, now.totalEntries)
            assertFalse(now.isLoading)
        }
    }

    // csd-case: CSD-071 entries=failed
    // csd-case: CSD-071 entries.answer=refused
    // csd-case: CSD-071 entries.answer=declined
    // csd-case: CSD-071 entries.answer=limited
    // csd-case: CSD-071 entries.answer=not_here
    @Test
    fun aFirstPageThatWasNotListedDrawsNoRowAndKeepsItsReason() = runTest(dispatcher) {
        for ((answer, why) in noes) {
            AgentRateGovernor.resetForTests() // a 429 holds back every read after it, in the whole app
            server.answer = { listed("a", total = 250) }
            vm.refresh(); runCurrent()
            assertEquals(listOf("a"), rows())
            server.answer = { answer }
            vm.refresh(); runCurrent()
            why(now.readFailure)
            assertEquals(AuditScreenState(readFailure = now.readFailure), now, "$answer: no row, no count, no Load More")
        }
    }

    // csd-case: CSD-071 next=ok
    // csd-case: CSD-071 next=failed
    // csd-case: CSD-071 next.answer=listed
    // csd-case: CSD-071 next.answer=refused
    // csd-case: CSD-071 next.answer=declined
    // csd-case: CSD-071 next.answer=limited
    // csd-case: CSD-071 next.answer=not_here
    @Test
    fun aNextPageThatFailsTakesNoRowAwayAndIsAskedForAgain() = runTest(dispatcher) {
        server.answer = { listed("a", "b", total = 250) }
        vm.startPolling(); runCurrent()
        for ((answer, why) in noes) {
            AgentRateGovernor.resetForTests()
            val out = CompletableDeferred<Pair<Int, String>>()
            server.answer = { out.await() }
            val before = server.asks.size
            vm.loadMore(); vm.loadMore(); runCurrent()
            assertEquals(before + 1, server.asks.size, "the second press found the first still out")
            assertEquals("100", asked("offset"), "$answer: the page after the rows, not the one after that")
            assertTrue(now.nextLoading)
            assertFalse(now.isLoading, "the rows are not read again")
            assertEquals(listOf("a", "b"), rows())
            out.complete(answer); runCurrent()
            why(now.nextFailure)
            assertNull(now.readFailure, "$answer: the first page has its own answer")
            assertEquals(listOf("a", "b"), rows())
            assertTrue(now.listed && now.hasMore && !now.nextLoading)
        }

        AgentRateGovernor.resetForTests()
        server.answer = { listed("b", "c", total = 250) }
        vm.loadMore(); runCurrent()
        assertEquals(listOf("a", "b", "c"), rows(), "an entry that a later page repeats is drawn once")
        assertNull(now.nextFailure)
        assertTrue(now.nextListed && now.hasMore)
        server.answer = { listed("d", total = 250) }
        vm.loadMore(); runCurrent()
        assertEquals("200", asked("offset"))
        assertFalse(now.hasMore, "all 250 were asked for")
    }

    @Test
    fun aNextPageThatIsOutWhenTheFilterChangesIsNotAdded() = runTest(dispatcher) {
        server.answer = { listed("a", total = 250) }
        vm.startPolling(); runCurrent()
        val next = CompletableDeferred<Pair<Int, String>>()
        server.answer = { next.await() }
        vm.loadMore(); runCurrent()
        server.answer = { listed("wrong") }
        vm.updateFilter(now.filter.copy(outcome = "failure")); runCurrent()
        next.complete(listed("late")); runCurrent()
        assertEquals(listOf("wrong"), rows())
        assertEquals("0", asked("offset"))
        assertFalse(now.nextLoading || now.nextListed)
    }

    @Test
    fun aSecondVisitStartsWithNothingReadAndNoFilter() = runTest(dispatcher) {
        server.answer = { listed("a", total = 250) }
        vm.startPolling(); runCurrent()
        vm.updateFilter(AuditFilter(severity = "error", outcome = "failure", limit = 50)); runCurrent()
        vm.loadMore(); runCurrent()
        assertEquals("50", asked("offset"))

        // Left while a read was out: it answers nobody.
        val out = CompletableDeferred<Pair<Int, String>>()
        server.answer = { out.await() }
        vm.refresh(); runCurrent()
        vm.stopPolling()
        assertEquals(AuditScreenState(), now, "nothing of this visit is drawn when the page opens again")

        val again = CompletableDeferred<Pair<Int, String>>()
        server.answer = { again.await() }
        vm.startPolling(); runCurrent()
        assertEquals(AuditScreenState(isLoading = true), now)
        assertEquals(listOf(null, null, "100", "0"), listOf("severity", "outcome", "limit", "offset").map { asked(it) })
        out.complete(listed("late")); runCurrent()
        assertEquals(AuditScreenState(isLoading = true), now)
        again.complete(listed("a", "b")); runCurrent()
        assertEquals(listOf("a", "b"), rows())
    }

    /** The page has the words: the view model only says which, and leaves out what was not sent. */
    @Test
    fun whatAnEntrySaysNamesItsLabelsAndNotTheirEnglish() = runTest(dispatcher) {
        val tool = """{"description":"Said hello","entity_id":"task-1","entity_type":"task","error":"no route",""" +
            """"metadata":{"tool_name":"calendar","tool_result":"done","tool_parameters":null}}"""
        val ponder = """{"metadata":{"ponder_questions":"[\"Is it safe?\", \"Who asked?\"]"}}"""
        server.answer = { 200 to """{"data":{"entries":[${entry("a", tool)},${entry("b", ponder)}],"total":2}}""" }
        vm.startPolling(); runCurrent()
        val (e, pondered) = now.entries
        assertEquals(listOf("Is it safe?", "Who asked?"), pondered.ponderQuestions)
        assertEquals("audit_questions" to "Is it safe?; Who asked?", pondered.summary)
        assertNull(e.toolParameters, "null was sent, and is not a word to draw")
        assertEquals(
            listOf(
                AuditContextLine("audit_description", "Said hello"),
                AuditContextLine("filter_error", "no route"),
                AuditContextLine("audit_entity", "task-1"),
                AuditContextLine("mobile.files_details_type", "task"),
                AuditContextLine("audit_parameters", "\n  tool_name: calendar\n  tool_result: done"),
            ),
            e.context,
        )
        assertEquals("mobile.interact_action_tool" to "calendar → done", e.summary)
    }
}
