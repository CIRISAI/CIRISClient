package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Asked
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Companion.BROKEN
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Companion.STOPPED
import ai.ciris.mobile.shared.viewmodels.AssistantStub.Companion.awaitThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Clock
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

/**
 * The scheduler page against an AI assistant on a socket (CSD-012): its three reads, a visit, and what a create and a cancel
 * came to. A person must not believe that a task was made, or is gone, when nobody said so.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SchedulerWireTest {
    private val assistant = AssistantStub()
    private lateinit var vm: SchedulerViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        // A reason counts as known by the sentence the app has for it.
        val words = ai.ciris.mobile.shared.localization.LocalizationManager(
            kotlinx.coroutines.CoroutineScope(Dispatchers.Default), ai.ciris.mobile.shared.platform.SecureStorage(),
            ai.ciris.mobile.shared.localization.LocalizationResourceLoader(),
        )
        runBlocking { words.initialize() }
        assistant.says = ::served
        vm = SchedulerViewModel(assistant.client)
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(listOf(vm))
        assistant.close()
        Dispatchers.resetMain()
    }

    /** Ahead of now on any day this runs: a reminder is planned only for what is still to come. */
    private val tomorrow = (Clock.System.now() + 1.days).toString()

    private fun task(id: String) = """{"task_id":"$id","name":"Water the plants","goal_description":"Keep them alive","status":"PENDING",
        "defer_until":"$tomorrow","schedule_cron":null,"created_at":"2026-12-24T09:00:00Z","deferral_count":0,"is_recurring":false}"""

    private val tasks = 200 to """{"data":{"tasks":[${task("t-1")},${task("t-2")}],"total":2,"active_count":2,"recurring_count":0}}"""
    private val stats = 200 to """{"data":{"tasks_completed_total":4,"tasks_pending":7,"recurring_tasks":1,"tasks_dead_lettered":3}}"""
    private fun overview(word: String) = 200 to """{"data":{"uptime_seconds":60.0,"cognitive_state":"$word"}}"""

    private fun served(asked: Asked): Pair<Int, String>? = when ("${asked.method} ${asked.path}") {
        "GET /v1/scheduler/tasks" -> tasks
        "GET /v1/scheduler/stats" -> stats
        "GET /v1/telemetry/overview" -> overview("WORK")
        "POST /v1/scheduler/tasks" -> 200 to """{"data":${task("t-3")}}"""
        "DELETE /v1/scheduler/tasks/t-1", "DELETE /v1/scheduler/tasks/t-2" -> 200 to """{"data":{"success":true}}"""
        else -> 404 to ""
    }

    private fun why(id: String, english: String) = """{"detail":{"reason_id":"$id","message":"$english"}}"""

    private fun state() = vm.state.value
    private fun reads() = listOf(state().agent, state().counts, state().list)
    private fun allRead() = reads().none { it == Reading.Idle || it == Reading.Pending }
    private suspend fun open() {
        vm.startPolling()
        awaitThat("the three reads") { allRead() }
    }

    /** Every read of the page asked again after the write, and answered. */
    private suspend fun awaitReadAgain(what: String) = awaitThat("$what, then the reads after it") {
        listOf("/v1/scheduler/tasks", "/v1/scheduler/stats", "/v1/telemetry/overview").all { assistant.asked("GET", it).size == 1 } && allRead()
    }

    private fun create(repeats: Boolean = false) = vm.createTask(
        "Water the plants", "Keep them alive", "Remind me",
        deferUntil = tomorrow.takeIf { !repeats }, scheduleCron = "0 9 * * *".takeIf { repeats }
    )

    // csd-case: CSD-012 tasks=ok
    // csd-case: CSD-012 tasks.answer=listed
    // csd-case: CSD-012 stats=ok
    // csd-case: CSD-012 stats.answer=counted
    // csd-case: CSD-012 overview=ok
    // csd-case: CSD-012 overview.answer=named
    // csd-case: CSD-012 overview.answer=unknown
    @Test
    fun the_page_reads_the_list_the_counts_and_what_the_assistant_is_doing() = runBlocking {
        open()
        assertEquals(listOf("t-1", "t-2"), state().list.answer()!!.map { it.taskId })
        assertEquals(listOf<Int?>(7, 1, 4, 3), state().counts.answer()!!.let { listOf(it.tasksPending, it.recurringTasks, it.tasksCompletedTotal, it.tasksDeadLettered) })
        assertEquals("WORK", state().agent.answer())
        assertEquals(2, state().listTotal)
        assistant.says = { if (it.path == "/v1/telemetry/overview") overview("UNKNOWN") else served(it) }
        vm.refresh()
        awaitThat("its own word for not knowing") { state().agent.answer() == "UNKNOWN" }
    }

    /** A refresh kept the old rows, the old numbers and an old failure under the spinner of the next read. */
    @Test
    fun nothing_of_an_old_answer_stays_while_the_next_one_is_out_or_after_it_failed() = runBlocking {
        open()
        assistant.holds = { true }
        vm.refresh()
        assertEquals(listOf<Reading<*>>(Reading.Pending, Reading.Pending, Reading.Pending), reads(), "asked again")
        assistant.says = { BROKEN }
        assistant.holds = { false }
        awaitThat("the failures") { allRead() }
        assertTrue(reads().all { it.failure() != null }, "${reads()}")
    }

    /** The tiles counted the listed rows where the counts were not read, and a missing number was a 0. */
    @Test
    fun a_number_comes_from_the_answer_that_carried_it_or_not_at_all() = runBlocking {
        assistant.says = { if (it.path == "/v1/scheduler/stats") BROKEN else served(it) }
        open()
        assertEquals(2, state().list.answer()!!.size)
        assertNull(state().counts.answer(), "two listed tasks are not two pending ones")
        assistant.says = { if (it.path == "/v1/scheduler/stats") 200 to """{"data":{"tasks_completed_total":4}}""" else served(it) }
        vm.refresh()
        awaitThat("counts without a pending number") { state().counts.answer() != null }
        assertEquals(listOf(4, null, null, null), state().counts.answer()!!.let { listOf(it.tasksCompletedTotal, it.tasksPending, it.recurringTasks, it.tasksDeadLettered) })
    }

    // csd-case: CSD-012 tasks.answer=refused
    // csd-case: CSD-012 stats.answer=refused
    // csd-case: CSD-012 overview.answer=refused
    // csd-case: CSD-012 tasks.answer=not_here
    // csd-case: CSD-012 stats.answer=not_here
    // csd-case: CSD-012 overview.answer=not_here
    // csd-case: CSD-012 tasks=failed
    // csd-case: CSD-012 stats=failed
    // csd-case: CSD-012 overview=failed
    @Test
    fun a_no_no_assistant_and_a_failure_are_three_different_things() = runBlocking {
        assistant.says = { STOPPED }
        open()
        for (read in reads()) assertEquals("notice.stop.text", assertIs<ReadFailure.Refused>(read.failure()).textKey)

        assistant.says = { 404 to "" }
        vm.refresh()
        awaitThat("the answer of a device without an AI assistant") { reads().all { it.failure() is ReadFailure.NotOnThisNode } }

        // An answer with nothing in it is no answer: it was drawn as "No Scheduled Tasks".
        for (broken in listOf(BROKEN, null, 200 to """{"data":null}""", 200 to "{}")) {
            assistant.says = { broken }
            vm.refresh()
            awaitThat("the failures ($broken)") { allRead() }
            for (read in reads()) assertNull(assertIs<ReadFailure.Failed>(read.failure(), "$broken").detail, "no English of the AI assistant's is kept")
        }
    }

    @Test
    fun a_second_visit_starts_with_nothing_read() = runBlocking {
        open()
        vm.showCreateTaskDialog()
        vm.stopPolling()
        assertEquals(SchedulerScreenState(), state())
        assistant.holds = { true }
        vm.startPolling()
        assertTrue(reads().all { it == Reading.Pending })
        assertTrue(!state().showCreateDialog)
        assistant.holds = { false }
        awaitThat("the three reads") { allRead() }
    }

    // csd-case: CSD-012 create_once=done
    // csd-case: CSD-012 create_repeating=done
    @Test
    fun a_created_task_closes_the_form_and_is_read_back_and_nothing_is_planned_here() = runBlocking {
        open()
        for (repeats in listOf(false, true)) {
            vm.showCreateTaskDialog()
            assistant.forget()
            assistant.holds = { it.method == "POST" }
            create(repeats)
            create(repeats)
            awaitThat("the create") { assistant.asked("POST", "/v1/scheduler/tasks").isNotEmpty() }
            assertTrue(state().isCreatingTask && state().showCreateDialog, "the form stays while the create is out")
            assistant.holds = { false }
            awaitReadAgain("the created task")
            assertTrue(!state().showCreateDialog && !state().isCreatingTask)
            assertNull(state().createResult)
            val sent = assistant.asked("POST", "/v1/scheduler/tasks").single()
            assertEquals(listOf(repeats, !repeats), listOf("schedule_cron", "defer_until").map { it in sent.body }, "two presses are one task, with one time")
        }
        // The app planned a reminder of its own that said "Running", whatever the AI assistant did with the task.
        assertTrue(Thread.getAllStackTraces().keys.none { it.name.startsWith("ciris_notify_") }, "this device announces nothing by itself")
    }

    // csd-case: CSD-012 create_once=refused
    // csd-case: CSD-012 create_repeating=refused
    // csd-case: CSD-012 create_result=declined
    @Test
    fun a_task_the_assistant_declined_leaves_the_form_open_and_says_so() = runBlocking {
        open()
        vm.showCreateTaskDialog()
        for ((answer, because, repeats) in listOf(
            Triple(STOPPED, "notice.stop.text", false),
            Triple(403 to """{"detail":"ADMIN role required"}""", "auth.not_the_owner", false),
            Triple(400 to """{"detail":"Invalid cron expression"}""", null, true),
        )) {
            assistant.says = { if (it.method == "POST") answer else served(it) }
            assistant.forget()
            create(repeats)
            awaitThat("the answer") { !state().isCreatingTask }
            assertEquals(NotDone.Declined(because), state().createResult)
            assertTrue(state().showCreateDialog, "what was typed is not lost")
            assertEquals(1, assistant.asked("POST", "/v1/scheduler/tasks").size, "nothing is sent again by itself")
        }
        vm.hideCreateTaskDialog()
        assertNull(state().createResult)
    }

    // csd-case: CSD-012 create_once=failed
    // csd-case: CSD-012 create_repeating=failed
    // csd-case: CSD-012 create_result=unknown
    @Test
    fun a_create_without_an_answer_is_said_to_be_unknown_and_the_list_is_read_again() = runBlocking {
        open()
        vm.showCreateTaskDialog()
        for ((answer, repeats) in listOf(null to false, BROKEN to true, (200 to """{"data":null}""") to false)) {
            assistant.says = { if (it.method == "POST") answer else served(it) }
            assistant.forget()
            create(repeats)
            awaitReadAgain("the outcome of $answer")
            assertEquals(NotDone.NotKnown, state().createResult, "nobody said no")
            assertEquals(1, assistant.asked("POST", "/v1/scheduler/tasks").size, "nothing is sent again by itself")
        }
    }

    // csd-case: CSD-012 cancel=done
    @Test
    fun a_cancel_is_sent_once_and_its_task_is_read_back() = runBlocking {
        open()
        val task = state().list.answer()!!.first()
        assistant.forget()
        assistant.holds = { it.method == "DELETE" }
        vm.cancelTask(task)
        vm.cancelTask(task)
        awaitThat("the cancel") { assistant.asked("DELETE", "/v1/scheduler/tasks/t-1").isNotEmpty() }
        assertEquals(setOf("t-1"), state().cancelling)
        assistant.says = { if (it.method == "GET" && it.path == "/v1/scheduler/tasks") 200 to """{"data":{"tasks":[${task("t-2")}]}}""" else served(it) }
        assistant.holds = { false }
        awaitReadAgain("the cancelled task")
        assertEquals(listOf("t-2"), state().list.answer()!!.map { it.taskId })
        assertTrue(state().cancelling.isEmpty())
        assertNull(state().cancelResult)
        assertEquals(1, assistant.asked("DELETE", "/v1/scheduler/tasks/t-1").size, "two presses are one cancel")
    }

    // csd-case: CSD-012 cancel=refused
    // csd-case: CSD-012 cancel_result=declined
    // csd-case: CSD-012 cancel=failed
    // csd-case: CSD-012 cancel_result=unknown
    @Test
    fun a_cancel_that_was_not_confirmed_names_its_task_and_the_list_is_read_again() = runBlocking {
        open()
        val task = state().list.answer()!!.first()
        for ((answer, result) in listOf<Pair<Pair<Int, String>?, NotDone>>(
            STOPPED to NotDone.Declined("notice.stop.text"),
            (404 to """{"detail":"Task not found: t-1"}""") to NotDone.Declined(null),
            // Assistant 3.1.3 says why by an id (routes/scheduler.py, `_REFUSALS`).
            (404 to why("scheduler.task_not_found", "Task not found")) to NotDone.Declined("scheduler.task_not_found"),
            (409 to why("scheduler.dream_not_cancellable", "A dream")) to NotDone.Declined("scheduler.dream_not_cancellable"),
            (503 to why("scheduler.unavailable", "Not available")) to NotDone.Declined("scheduler.unavailable"),
            (500 to why("scheduler.failed", "The agent's log says why")) to NotDone.NotKnown, // it may have failed half way
            (404 to "") to NotDone.NotKnown, // no AI assistant behind this device now: nobody has declined anything
            BROKEN to NotDone.NotKnown,
            null to NotDone.NotKnown,
        )) {
            assistant.says = { if (it.method == "DELETE") answer else served(it) }
            assistant.forget()
            assistant.holds = { it.method == "DELETE" }
            vm.cancelTask(task)
            assertNull(state().cancelResult, "what the last one came to goes when the next is sent")
            assistant.holds = { false }
            awaitReadAgain("the outcome of $answer")
            assertEquals(CancelNotDone("Water the plants", result), state().cancelResult)
            assertEquals(listOf("t-1", "t-2"), state().list.answer()!!.map { it.taskId }, "its row stays where the AI assistant still lists it")
            assertEquals(1, assistant.asked("DELETE", "/v1/scheduler/tasks/t-1").size, "nothing is sent again by itself")
        }
        vm.refresh()
        assertNull(state().cancelResult)
    }

    /** One cancel goes through while another is declined: the no stays said. */
    @Test
    fun a_cancel_that_was_done_does_not_take_away_what_another_came_to() = runBlocking {
        open()
        val (first, second) = state().list.answer()!!
        assistant.says = { if (it.path.endsWith("/t-1")) BROKEN else served(it) }
        assistant.holds = { it.method == "DELETE" }
        vm.cancelTask(first)
        vm.cancelTask(second)
        assertEquals(setOf("t-1", "t-2"), state().cancelling)
        assistant.holds = { it.path.endsWith("/t-2") }
        awaitThat("the first one's outcome") { state().cancelResult != null }
        assistant.holds = { false }
        awaitThat("the second one's") { state().cancelling.isEmpty() && allRead() }
        assertEquals(CancelNotDone(first.name, NotDone.NotKnown), state().cancelResult)
    }

    @Test
    fun what_a_write_came_to_after_the_page_was_left_is_said_on_the_next_visit() = runBlocking {
        open()
        assistant.says = { if (it.method == "GET") served(it) else null }
        assistant.holds = { it.method != "GET" }
        vm.showCreateTaskDialog()
        create()
        vm.cancelTask(state().list.answer()!!.first())
        awaitThat("both writes") { assistant.asked("POST", "/v1/scheduler/tasks").isNotEmpty() && assistant.asked("DELETE", "/v1/scheduler/tasks/t-1").isNotEmpty() }
        vm.stopPolling()
        assertTrue(state().isCreatingTask && state().cancelling.isNotEmpty(), "they are still out, and none may go beside them")
        assistant.holds = { false }
        awaitThat("their outcomes") { !state().isCreatingTask && state().cancelling.isEmpty() }
        open()
        assertEquals(NotDone.NotKnown, state().createResultOnPage)
        assertEquals(CancelNotDone("Water the plants", NotDone.NotKnown), state().cancelResult)
        vm.showCreateTaskDialog()
        vm.hideCreateTaskDialog()
        assertEquals(NotDone.NotKnown, state().createResultOnPage, "a new form that was closed again takes nothing away")
        vm.refresh()
        assertNull(state().createResultOnPage, "the list that is read now says")
    }

    /** A new, empty form said that it was not known whether "this task" was created. */
    @Test
    fun a_form_opened_while_an_earlier_create_is_out_is_not_told_what_that_one_came_to() = runBlocking {
        for ((answer, result) in listOf<Pair<Pair<Int, String>?, NotDone?>>(
            null to NotDone.NotKnown,
            STOPPED to NotDone.Declined("notice.stop.text"),
            (200 to """{"data":${task("t-3")}}""") to null,
        )) {
            assistant.says = { if (it.method == "POST") answer else served(it) }
            open()
            assistant.forget()
            assistant.holds = { it.method == "POST" }
            vm.showCreateTaskDialog()
            create()
            awaitThat("the create") { assistant.asked("POST", "/v1/scheduler/tasks").isNotEmpty() }
            vm.stopPolling()
            open()
            vm.showCreateTaskDialog()
            create()
            assistant.holds = { false }
            awaitThat("the outcome of $answer") { !state().isCreatingTask && allRead() }
            assertTrue(state().showCreateDialog, "the new form is not closed by the old one's outcome")
            assertNull(state().createResult, "and does not say it: nothing was sent from it")
            assertEquals(result, state().createResultOnPage)
            assertEquals(1, assistant.asked("POST", "/v1/scheduler/tasks").size, "no second one goes beside one that is out")
            vm.stopPolling()
            assertNull(state().createResultOnPage, "it has been said")
        }
    }
}
