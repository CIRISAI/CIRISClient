package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Asked
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Companion.BROKEN
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Companion.STOPPED
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Companion.awaitThat
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The tickets page against an AI assistant on a socket: its three reads, a visit, and what a request came to (CSD-013). */
@OptIn(ExperimentalCoroutinesApi::class)
class TicketsWireTest {
    private val assistant = AssistantStub()
    private lateinit var vm: TicketsViewModel

    @BeforeTest
    fun setUp() {
        // viewModelScope runs on Main; Unconfined lets a real answer resume wherever it lands.
        Dispatchers.setMain(Dispatchers.Unconfined)
        assistant.says = ::served
        vm = TicketsViewModel(assistant.client)
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(listOf(vm))
        assistant.close()
        Dispatchers.resetMain()
    }

    private fun ticket(id: String, status: String = "pending") = """{"ticket_id":"$id","sop":"DSAR_ACCESS","ticket_type":"dsar","status":"$status",
        "priority":5,"email":"ann@example.com","user_identifier":null,"submitted_at":"2026-12-01T08:00:00Z","deadline":null,
        "last_updated":"2026-12-01T08:00:00Z","completed_at":null,"metadata":{},"notes":null,"automated":false,"correlation_id":null,
        "agent_occurrence_id":"default"}"""

    private fun process(sop: String, type: String) = """{"sop":"$sop","ticket_type":"$type","required_fields":["email"],"deadline_days":30,
        "priority_default":8,"description":"What is held about a person","stages":[{"name":"look"}]}"""

    private fun served(asked: Asked): Pair<Int, String>? = when ("${asked.method} ${asked.path}") {
        "GET /v1/tickets/" -> 200 to "[${ticket("T-1")},${ticket("T-2", "completed")}]"
        "GET /v1/tickets/T-1" -> 200 to ticket("T-1", "in_progress")
        "GET /v1/tickets/sops" -> 200 to """["DSAR_ACCESS","DEMO_REQUEST"]"""
        "GET /v1/tickets/sops/DSAR_ACCESS" -> 200 to process("DSAR_ACCESS", "dsar")
        "GET /v1/tickets/sops/DEMO_REQUEST" -> 200 to process("DEMO_REQUEST", "sales")
        "POST /v1/tickets/" -> 201 to ticket("T-3")
        else -> 404 to ""
    }

    /** The list asks for fifty, the counts are taken over a thousand: the same route. */
    private fun isCounts(asked: Asked) = asked.path == "/v1/tickets/" && "limit=1000" in asked.query
    private fun isList(asked: Asked) = asked.method == "GET" && asked.path == "/v1/tickets/" && !isCounts(asked)
    private fun isProcesses(asked: Asked) = asked.path.startsWith("/v1/tickets/sops")

    private fun state() = vm.state.value
    private fun allRead() = listOf(state().list, state().counts, state().processes).none { it == Reading.Idle || it == Reading.Pending }
    private suspend fun open() {
        vm.startPolling()
        awaitThat("the three reads") { allRead() }
    }

    /** Every read that was out has ended: its answer has landed, or was left alone. That a call was asked says neither. */
    private suspend fun readsEnd() = withTimeout(30_000) { vm.viewModelScope.coroutineContext.job.children.forEach { it.join() } }

    // csd-case: CSD-013 tickets=ok
    // csd-case: CSD-013 tickets.answer=listed
    // csd-case: CSD-013 stats=ok
    // csd-case: CSD-013 stats.answer=counted
    // csd-case: CSD-013 sops=ok
    // csd-case: CSD-013 sops.answer=listed
    @Test
    fun the_page_reads_the_list_the_counts_and_the_processes() = runBlocking {
        open()
        assertEquals(listOf("T-1", "T-2"), state().tickets.map { it.ticketId })
        assertEquals(1 to 1, state().counts.answer()!!.let { it.pending to it.completed })
        assertEquals(listOf("DSAR_ACCESS", "DEMO_REQUEST"), state().processes.answer()!!.map { it.sop })
        // The types to filter by are those requests are filed under, not a list typed into the app.
        assertEquals(listOf("dsar", "sales", "proposal"), state().ticketTypes)
    }

    /** The list was asked for only after every process had been read, one after another. */
    @Test
    fun the_list_does_not_wait_for_the_processes() = runBlocking {
        assistant.holds = ::isProcesses
        vm.startPolling()
        awaitThat("the list, with the processes still out") { state().list.answer() != null && state().counts.answer() != null }
        assertEquals(Reading.Pending, state().processes)
        assistant.holds = { false }
        awaitThat("the processes") { state().processes.answer() != null }
    }

    // csd-case: CSD-013 tickets.answer=refused
    // csd-case: CSD-013 stats.answer=refused
    // csd-case: CSD-013 sops.answer=refused
    // csd-case: CSD-013 tickets.answer=not_here
    // csd-case: CSD-013 stats.answer=not_here
    // csd-case: CSD-013 sops.answer=not_here
    // csd-case: CSD-013 tickets=failed
    // csd-case: CSD-013 stats=failed
    // csd-case: CSD-013 sops=failed
    @Test
    fun a_no_no_assistant_and_a_failure_are_three_different_things() = runBlocking {
        fun reads() = listOf(state().list, state().counts, state().processes)
        assistant.says = { STOPPED }
        open()
        for (read in reads()) assertEquals("notice.stop.text", assertIs<ReadFailure.Refused>(read.failure()).textKey)

        assistant.says = { 404 to "" }
        vm.refresh()
        awaitThat("the answer of a device without an AI assistant") { reads().all { it.failure() is ReadFailure.NotOnThisNode } }

        for (broken in listOf(BROKEN, null)) {
            assistant.says = { broken }
            vm.refresh()
            awaitThat("the failures ($broken)") { allRead() }
            for (read in reads()) assertNull(assertIs<ReadFailure.Failed>(read.failure()).detail, "no English of the AI assistant's is kept")
        }
        assertTrue(!state().showsEmpty() && state().tickets.isEmpty(), "a read that failed is no empty list")
    }

    /** The tiles kept the numbers of an earlier answer while the next read was out, and after it failed. */
    @Test
    fun old_counts_and_request_types_are_gone_when_they_are_asked_again() = runBlocking {
        fun reads() = listOf(state().counts, state().processes)
        open()
        assistant.holds = { true }
        vm.refresh()
        assertEquals(listOf<Reading<*>>(Reading.Pending, Reading.Pending), reads(), "asked again")
        assistant.says = { BROKEN }
        assistant.holds = { false }
        awaitThat("the failures") { allRead() }
        assertTrue(reads().all { it.failure() != null }, "${reads()}")
    }

    @Test
    fun nothing_of_an_old_answer_stays_while_the_next_one_is_out_or_after_it_failed() = runBlocking {
        open()
        vm.selectTicket(state().tickets.first())
        assistant.holds = ::isList
        vm.filterByStatus("pending")
        assertEquals(Reading.Pending, state().list, "asked again")
        assertTrue(state().tickets.isEmpty(), "the rows of the old filter are gone")
        assertNull(state().selectedTicket, "and the open one with them")
        assistant.says = { if (isList(it)) BROKEN else served(it) }
        assistant.holds = { false }
        awaitThat("the failure") { state().list.failure() != null }
        assertTrue(state().tickets.isEmpty(), "rows under a filter they were not read with are a wrong answer")
        assertEquals("status_filter=pending", assistant.asked("GET", "/v1/tickets/").last().query.split("&").single { it.startsWith("status") })
    }

    /** What a process says of itself is one thing, that it can be chosen another: its own failed read took it off the page. */
    @Test
    fun a_process_whose_own_read_fails_can_still_be_chosen() = runBlocking {
        assistant.says = { if (it.path.endsWith("/DEMO_REQUEST")) BROKEN else served(it) }
        open()
        val listed = state().processes.answer()!!
        assertEquals(listOf("DSAR_ACCESS", "DEMO_REQUEST"), listed.map { it.sop })
        assertNotNull(listed[0].about)
        assertNull(listed[1].about)
    }

    // csd-case: CSD-013 ticket_detail=ok
    // csd-case: CSD-013 ticket_detail=failed
    @Test
    fun an_opened_ticket_is_read_again_and_stays_as_listed_when_that_fails() = runBlocking {
        open()
        vm.selectTicket(state().tickets.first())
        awaitThat("the ticket as it is now") { state().selectedTicket?.status == "in_progress" }
        assertEquals("in_progress", state().tickets.first().status)
        vm.selectTicket(state().tickets.last())
        readsEnd()
        assertEquals(1, assistant.asked("GET", "/v1/tickets/T-2").size, "it was asked for, and there is no such ticket any more")
        assertEquals("T-2", state().selectedTicket?.ticketId)
        assertEquals("completed", state().selectedTicket?.status)
    }

    /** The view model outlives the page: a second visit opened on the first one's rows and filters. */
    @Test
    fun a_second_visit_starts_with_nothing_read_and_every_filter_at_all() = runBlocking {
        open()
        vm.filterByStatus("pending")
        vm.showCreateTicketDialog("DSAR_ACCESS")
        awaitThat("the filtered list") { state().list.answer() != null }
        vm.stopPolling()
        assistant.forget()
        assistant.holds = { true }
        vm.startPolling()
        assertEquals(TicketsFilter(), state().filter)
        assertEquals(listOf<Reading<*>>(Reading.Pending, Reading.Pending, Reading.Pending), listOf(state().list, state().counts, state().processes))
        assertNull(state().createFor)
        assistant.holds = { false }
        awaitThat("the three reads") { allRead() }
        assertTrue(assistant.asked("GET", "/v1/tickets/").none { "status_filter" in it.query })
    }

    /** A read of the first visit that is answered during the second must not land in it. */
    @Test
    fun a_late_answer_of_the_first_visit_is_not_drawn_on_the_second() = runBlocking {
        assistant.holds = { true }
        vm.startPolling()
        awaitThat("the first visit's reads") { assistant.asked("GET", "/v1/tickets/").size == 2 }
        val first = assistant.asked("GET", "/v1/tickets/")
        fun ofTheFirst(asked: Asked) = first.any { it === asked }
        vm.stopPolling()
        assertEquals(TicketsScreenState(), state())
        // The first visit is answered with rows, and last; the second at once, with none.
        assistant.says = { if (ofTheFirst(it)) served(it) else 200 to "[]" }
        assistant.holds = ::ofTheFirst
        vm.startPolling()
        awaitThat("the second visit's reads") { allRead() }
        assertTrue(state().showsEmpty())
        assistant.holds = { false }
        readsEnd()
        assertEquals(emptyList(), state().tickets.map { it.ticketId }, "the first visit's rows")
        assertEquals(0, state().counts.answer()?.total, "and what was counted for it")
    }

    // csd-case: CSD-013 create=done
    @Test
    fun a_request_that_was_made_closes_the_form_and_is_read_back() = runBlocking {
        open()
        vm.showCreateTicketDialog("DSAR_ACCESS")
        assertEquals("What is held about a person", state().createFor?.about?.description)
        assistant.forget()
        assistant.holds = { it.method == "POST" }
        vm.createTicket("DSAR_ACCESS", "ann@example.com", "ann", null)
        vm.createTicket("DSAR_ACCESS", "ann@example.com", "ann", null)
        awaitThat("the request") { assistant.asked("POST", "/v1/tickets/").isNotEmpty() }
        assertTrue(state().isCreatingTicket)
        assertNotNull(state().createFor, "the form stays while the request is out")
        assistant.holds = { false }
        awaitThat("the list with the request in it") { !state().isCreatingTicket && assistant.asked("GET", "/v1/tickets/").size == 2 && allRead() }
        assertNull(state().createFor)
        assertNull(state().createResult)
        val sent = Json.parseToJsonElement(assistant.asked("POST", "/v1/tickets/").single().body).jsonObject
        assertEquals(listOf("DSAR_ACCESS", "ann@example.com", "ann"), listOf("sop", "email", "user_identifier").map { sent[it]!!.jsonPrimitive.content })
    }

    // csd-case: CSD-013 create=refused
    // csd-case: CSD-013 create_result=declined
    @Test
    fun a_request_the_assistant_declined_leaves_the_form_open_and_says_so() = runBlocking {
        open()
        for ((answer, because) in listOf(STOPPED to "notice.stop.text", (422 to """{"detail":[{"msg":"bad address"}]}""") to null)) {
            assistant.says = { if (it.method == "POST") answer else served(it) }
            assistant.forget()
            vm.showCreateTicketDialog("DSAR_ACCESS")
            vm.createTicket("DSAR_ACCESS", "ann@example.com")
            awaitThat("the answer") { !state().isCreatingTicket }
            assertEquals(NotDone.Declined(because), state().createResult)
            assertNotNull(state().createFor, "what was typed is not lost")
            assertEquals(1, assistant.asked("POST", "/v1/tickets/").size, "nothing is sent again by itself")
            vm.hideCreateTicketDialog()
            assertNull(state().createResult)
        }
    }

    // csd-case: CSD-013 create=failed
    // csd-case: CSD-013 create_result=unknown
    @Test
    fun a_request_without_an_answer_is_said_to_be_unknown_and_the_list_is_read_again() = runBlocking {
        open()
        for (answer in listOf(null, 500 to """{"detail":"Ticket created but failed to retrieve"}""")) {
            assistant.says = { if (it.method == "POST") answer else served(it) }
            assistant.forget()
            vm.showCreateTicketDialog("DSAR_ACCESS")
            vm.createTicket("DSAR_ACCESS", "ann@example.com")
            awaitThat("the outcome of $answer") { state().createResultOnPage != null && assistant.asked("GET", "/v1/tickets/").size == 2 && allRead() }
            assertEquals(NotDone.NotKnown, state().createResultOnPage, "nobody said no")
            assertNull(state().createFor, "the list below is where to look")
            assertEquals(1, assistant.asked("POST", "/v1/tickets/").size, "nothing is sent again by itself")
        }
    }

    /** The request goes on when the page is left. What it came to was drawn nowhere. */
    @Test
    fun what_a_request_came_to_after_the_page_was_left_is_said_on_the_next_visit() = runBlocking {
        open()
        assistant.says = { if (it.method == "POST") null else served(it) }
        assistant.holds = { it.method == "POST" }
        vm.showCreateTicketDialog("DSAR_ACCESS")
        vm.createTicket("DSAR_ACCESS", "ann@example.com")
        awaitThat("the request") { assistant.asked("POST", "/v1/tickets/").isNotEmpty() }
        vm.stopPolling()
        assertTrue(state().isCreatingTicket, "it is still out, and no second one may go beside it")
        assistant.holds = { false }
        awaitThat("its outcome") { !state().isCreatingTicket }
        open()
        assertEquals(NotDone.NotKnown, state().createResultOnPage)
        vm.showCreateTicketDialog("DSAR_ACCESS")
        vm.hideCreateTicketDialog()
        assertEquals(NotDone.NotKnown, state().createResultOnPage, "a new form that was closed again takes nothing away")
        vm.refresh()
        assertNull(state().createResultOnPage, "the list that is read now says")
    }

    /** A new, empty form said that the AI assistant had not accepted "this request". */
    @Test
    fun a_form_opened_while_an_earlier_request_is_out_is_not_told_what_that_one_came_to() = runBlocking {
        for ((answer, result) in listOf<Pair<Pair<Int, String>?, NotDone>>(STOPPED to NotDone.Declined("notice.stop.text"), null to NotDone.NotKnown)) {
            assistant.says = { if (it.method == "POST") answer else served(it) }
            open()
            assistant.forget()
            assistant.holds = { it.method == "POST" }
            vm.showCreateTicketDialog("DSAR_ACCESS")
            vm.createTicket("DSAR_ACCESS", "ann@example.com")
            awaitThat("the request") { assistant.asked("POST", "/v1/tickets/").isNotEmpty() }
            vm.stopPolling()
            open()
            vm.showCreateTicketDialog("DEMO_REQUEST")
            vm.createTicket("DEMO_REQUEST", "ann@example.com")
            assistant.holds = { false }
            awaitThat("the outcome of $answer") { !state().isCreatingTicket }
            assertEquals("DEMO_REQUEST", state().createFor?.sop, "the new form is not closed by the old one's outcome")
            assertNull(state().createResult, "and does not say it: nothing was sent from it")
            assertEquals(result, state().createResultOnPage)
            assertEquals(1, assistant.asked("POST", "/v1/tickets/").size, "no second one goes beside one that is out")
            vm.stopPolling()
            assertNull(state().createResultOnPage, "it has been said")
        }
    }
}
