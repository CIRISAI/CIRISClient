package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.ScheduledTaskData
import ai.ciris.mobile.shared.api.SchedulerStatsData
import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.CancelNotDone
import ai.ciris.mobile.shared.viewmodels.NotDone
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.SchedulerScreenState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the scheduler page draws for each answer to its reads, and what its presses send (CSD-012). */
class SchedulerScreenDrawnTest {
    private fun task(id: String, status: String = "PENDING", cron: String? = null, deferUntil: String? = null) = ScheduledTaskData(
        taskId = id, name = "Task $id", goalDescription = "Keep them alive", status = status, deferUntil = deferUntil, scheduleCron = cron,
        createdAt = "2026-12-24T09:00:00Z", isRecurring = cron != null,
    )

    private val listed = SchedulerScreenState(
        agent = Reading.Answered("WORK"),
        counts = Reading.Answered(SchedulerStatsData(tasksCompletedTotal = 4, tasksPending = 7, recurringTasks = 1, tasksDeadLettered = 3)),
        list = Reading.Answered(listOf(task("t-1", cron = "0 9 * * *"), task("t-2", deferUntil = "2026-12-25T09:00:00Z"))),
    )

    private val cancelled = mutableListOf<String>()
    private val created = mutableListOf<List<String?>>()

    private fun <T> page(
        state: SchedulerScreenState, words: LocalizationManager = FirstRunKit.english, width: Int = 900, height: Int = 2400, fontScale: Float = 1f,
        use: DrawnPage.() -> T,
    ): T = page({ state }, words, width, height, fontScale, use)

    /** The same over a state that changes while the page is up. */
    private fun <T> page(
        state: () -> SchedulerScreenState, words: LocalizationManager, width: Int, height: Int, fontScale: Float, use: DrawnPage.() -> T,
    ): T = DrawnPage(words, width, height, fontScale) {
        SchedulerScreen(
            state = state(),
            onRefresh = {},
            onCreateTask = { name, goal, prompt, deferUntil, cron -> created += listOf(name, goal, prompt, deferUntil, cron) },
            onCancelTask = { cancelled += it.taskId },
            onShowCreateDialog = {},
            onHideCreateDialog = {},
        )
    }.use(use)

    private val failures = listOf(
        ReadFailure.Failed(null) to "error",
        ReadFailure.Refused("notice.stop.text") to "refused",
        ReadFailure.NotOnThisNode() to "not_on_this_node",
    )

    @Test
    fun each_state_of_the_list_is_drawn_as_itself() {
        val blocks = listOf(
            "scheduler_loading", "scheduler_error", "state_scheduler_list__refused", "scheduler_not_on_this_node", "scheduler_empty", "row_scheduler_task.t-1",
        )
        fun assertDraws(read: Reading<List<ScheduledTaskData>>, word: String, block: String?, count: String) = page(listed.copy(list = read)) {
            assertEquals(word, text("state_scheduler_list"))
            assertEquals(listOfNotNull(block), blocks.filter { has(it) }, word)
            assertEquals(count, text("stat_scheduler_listed"), "$word: how many are listed is said only of a list")
        }
        assertDraws(Reading.Idle, "idle", null, NOT_READ)
        assertDraws(Reading.Pending, "loading", "scheduler_loading", NOT_READ)
        assertDraws(Reading.Answered(emptyList()), "empty", "scheduler_empty", "0")
        assertDraws(listed.list, "populated", "row_scheduler_task.t-1", "2")
        for ((failure, word) in failures) {
            assertDraws(Reading.NotAnswered(failure), word, if (word == "refused") "state_scheduler_list__refused" else "scheduler_$word", NOT_READ)
        }
    }

    /** Where the counts were not read, the Pending and Repeating tiles counted the rows on the page. */
    @Test
    fun the_tiles_draw_what_the_scheduler_counted_or_a_dash() {
        val tiles = listOf("stat_scheduler_pending", "stat_scheduler_recurring", "stat_scheduler_completed", "scheduler_stat_dead_lettered")
        fun assertDraws(read: Reading<SchedulerStatsData>, word: String, numbers: List<String>) = page(listed.copy(counts = read)) {
            assertEquals(word, text("state_scheduler_counts"))
            assertEquals(numbers, tiles.map { text(it) }, word)
            assertEquals(listOf("state_scheduler_counts__$word").filter { word != "idle" }, drawn.keys.filter { it.startsWith("state_scheduler_counts__") })
        }
        assertDraws(listed.counts, "populated", listOf("7", "1", "4", "3"))
        assertDraws(Reading.Answered(SchedulerStatsData()), "populated", List(4) { NOT_READ })
        assertDraws(Reading.Idle, "idle", List(4) { NOT_READ })
        assertDraws(Reading.Pending, "loading", List(4) { NOT_READ })
        for ((failure, word) in failures) assertDraws(Reading.NotAnswered(failure), word, List(4) { NOT_READ })
    }

    /** A read that failed was drawn as "UNKNOWN", the AI assistant's own word for not knowing. */
    @Test
    fun what_the_assistant_is_doing_is_its_answer_or_why_there_is_none() {
        fun assertDraws(read: Reading<String>, word: String, said: String? = null) = page(listed.copy(agent = read)) {
            assertEquals(word, text("state_scheduler_agent_state"))
            assertEquals(listOf("state_scheduler_agent_state__$word").filter { word != "idle" }, drawn.keys.filter { it.startsWith("state_scheduler_agent_state__") })
            said?.let { assertEquals(it, text("state_scheduler_agent_state__$word")) }
        }
        assertDraws(Reading.Answered("WORK"), "populated", "WORK")
        assertDraws(Reading.Answered("NAP"), "populated", "NAP")
        assertDraws(Reading.Answered("UNKNOWN"), "unknown", "Unknown")
        assertDraws(Reading.Idle, "idle")
        assertDraws(Reading.Pending, "loading")
        for ((failure, word) in failures) assertDraws(Reading.NotAnswered(failure), word)
    }

    /** English typed into the code passes every English test. */
    @Test
    fun what_the_assistant_is_doing_is_said_in_the_persons_language() = page(listed, DrawnPage.german) {
        assertEquals("ARBEIT", text("state_scheduler_agent_state__populated"))
    }

    @Test
    fun a_task_is_told_in_the_persons_language() {
        val words = listOf(
            Triple("PENDING", "0 9 * * *", "Ausstehend" to "Jeden Tag um 09:00 UTC"),
            Triple("ACTIVE", "0 9 * * 1", "Aktiv" to "Jede Woche: Montag, 09:00 UTC"),
            Triple("COMPLETE", "0 */2 * * *", "Abgeschlossen" to "Alle 2 Std."),
            Triple("FAILED", "*/15 * * * *", "Fehlgeschlagen" to "Alle 15 Min."),
            Triple("CANCELLED", "0 9 1 * *", "Abgebrochen" to "Wiederholt sich: 0 9 1 * * (UTC)"),
        )
        page(listed.copy(list = Reading.Answered(words.map { (status, cron, _) -> task(status, status, cron) })), DrawnPage.german) {
            for ((status, _, said) in words) assertEquals(said, text("chip_scheduler_task_status.$status") to text("txt_scheduler_task_when.$status"))
        }
    }

    /** "Every two hours" read as a time of day, and no row said that the time is not the one on the person's clock. */
    @Test
    fun a_row_says_when_its_task_runs() {
        val due = "2026-12-25T09:00:00Z"
        val tasks = mapOf(
            task("day", cron = "0 9 * * *") to "Every day at 09:00 UTC",
            task("week", cron = "0 9 * * 1") to "Every week: Monday, 09:00 UTC",
            task("hours", cron = "0 */2 * * *") to "Every 2 h",
            task("minutes", cron = "*/15 * * * *") to "Every 15 min",
            task("other", cron = "0 9 1 * *") to "Repeats: 0 9 1 * * (UTC)",
            task("once", deferUntil = due) to "One-time: ${messageTime(due)}",
            task("neither") to NOT_READ,
        )
        page(listed.copy(list = Reading.Answered(tasks.keys.toList()))) {
            for ((task, words) in tasks) assertEquals(words, text("txt_scheduler_task_when.${task.taskId}"))
        }
    }

    /** "Scheduled" promised a run; and an English word was drawn in every language. */
    @Test
    fun a_status_is_said_in_words() {
        val words = listOf("PENDING" to "Pending", "ACTIVE" to "Active", "COMPLETE" to "Completed", "FAILED" to "Failed", "CANCELLED" to "Cancelled", "PAUSED" to "PAUSED")
        page(listed.copy(list = Reading.Answered(words.map { (status, _) -> task(status, status) }))) {
            for ((status, word) in words) assertEquals(word, text("chip_scheduler_task_status.$status"))
            assertEquals(setOf("PENDING", "ACTIVE"), drawn.keys.filter { it.startsWith("btn_scheduler_cancel.") }.map { it.substringAfter('.') }.toSet())
        }
    }

    /** On a phone a long name took the row: its status stood in pieces or was gone. And the time and the deferrals ran together. */
    @Test
    fun a_long_name_leaves_its_status_whole_on_a_phone() {
        val statuses = listOf("PENDING", "FAILED")
        val tasks = statuses.flatMap { status ->
            listOf("short" to "Plants", "long" to "Look through this month's letters and file them").map { (id, name) ->
                task("$id.$status", status, cron = "0 9 * * 1").copy(name = name, deferralCount = 2)
            }
        }
        for (words in listOf(FirstRunKit.english, DrawnPage.german)) page(listed.copy(list = Reading.Answered(tasks)), words, width = 360) {
            for (status in statuses) {
                val (short, long) = listOf("short", "long").map { place("chip_scheduler_task_status.$it.$status") }
                assertEquals(short.w to short.h, long.w to long.h, "${long.text} beside a long name")
            }
            for (task in tasks) {
                val time = place("txt_scheduler_task_when.${task.taskId}")
                val deferred = place("txt_scheduler_task_deferred.${task.taskId}")
                assertTrue(deferred.x - (time.x + time.w) >= 8, "${time.text}${deferred.text}: $time, $deferred")
            }
        }
    }

    @Test
    fun a_task_whose_cancel_is_out_takes_no_second_press() = page(listed.copy(cancelling = setOf("t-1"))) {
        assertTrue(has("btn_scheduler_cancel.t-1") && !canPress("btn_scheduler_cancel.t-1"))
        press("btn_scheduler_cancel.t-2")
        assertEquals(listOf("t-2"), cancelled)
    }

    @Test
    fun what_a_cancel_came_to_names_its_task() {
        page(listed.copy(cancelResult = CancelNotDone("Water the plants", NotDone.Declined("notice.stop.text")))) {
            val said = text("txt_scheduler_cancel_declined")
            assertTrue(said.startsWith("The AI assistant didn't cancel the task Water the plants. The list is read again."), said)
            assertTrue("is stopped" in said, "with the reason it gave: $said")
        }
        page(listed.copy(cancelResult = CancelNotDone("Water the plants", NotDone.NotKnown))) {
            assertEquals("It isn't known whether the task Water the plants was cancelled. The list is read again.", text("txt_scheduler_cancel_unknown"))
        }
    }

    @Test
    fun what_a_create_came_to_is_said_in_the_form_or_on_the_page_where_the_form_is_gone() {
        for (form in listOf(true, false)) {
            fun of(result: NotDone) = listed.copy(showCreateDialog = form).let { if (form) it.copy(createResult = result) else it.copy(createResultOnPage = result) }
            page(of(NotDone.Declined())) {
                assertEquals("The AI assistant didn't accept this task. It wasn't created.", text("txt_scheduler_create_declined"))
                assertEquals(form, has("card_scheduler_create_form"))
                if (form) assertTrue(isInside("txt_scheduler_create_declined", "card_scheduler_create_form"), "in the form, not behind it")
            }
            page(of(NotDone.NotKnown)) {
                assertEquals(
                    "It isn't known whether this task was created. Look for it in the list before you create it again.",
                    text("txt_scheduler_create_unknown"),
                )
                if (form) assertTrue(isInside("txt_scheduler_create_unknown", "card_scheduler_create_form"), "in the form, not behind it")
            }
        }
    }

    /** Nothing was sent from this form, so it says nothing of a task that was sent from another. */
    @Test
    fun a_new_form_begins_without_what_another_ones_create_came_to() =
        page(listed.copy(showCreateDialog = true, createResultOnPage = NotDone.NotKnown)) {
            assertTrue(has("card_scheduler_create_form") && has("txt_scheduler_create_unknown"))
            assertTrue(!isInside("txt_scheduler_create_unknown", "card_scheduler_create_form"), "on the page, not in the form")
        }

    private val form = "card_scheduler_create_form"
    private val declined = "txt_scheduler_create_declined"

    /** The notice about the last create stood below the fields and took their room: with large text no field could be seen or reached. */
    @Test
    fun a_notice_leaves_the_forms_fields_their_room_on_a_phone() {
        val fields = listOf("name", "goal", "prompt", "hours").map { "input_scheduler_$it" }
        for ((height, fontScale) in listOf(640 to 1.6f, 800 to 2f, 370 to 1f)) {
            val state = listed.copy(showCreateDialog = true, createResult = NotDone.Declined("notice.stop.text"))
            page(state, DrawnPage.german, width = 360, height = height, fontScale = fontScale) {
                val most = fields.associateWith { 0 }.toMutableMap()
                repeat(20) { // from the form's top to its end
                    for (field in fields) most[field] = maxOf(most.getValue(field), place(field).h)
                    scroll(form, 60)
                }
                assertTrue(most.values.all { it >= 64 }, "360 x $height, text at $fontScale: of each field no more than this is ever in sight: $most")
            }
        }
    }

    private fun DrawnPage.fillIn() {
        for ((field, text) in listOf("name" to "Plants", "goal" to "Keep them alive", "prompt" to "Remind me", "hours" to "2")) type("input_scheduler_$field", text)
    }

    private fun DrawnPage.assertNoticeIsInSight(why: String) {
        val notice = place(declined)
        assertTrue(notice.h > 0, why)
        scroll(form, -2_000)
        assertEquals(notice, place(declined), "$why, from its first line")
    }

    /** It scrolls with the fields, and the person who pressed Create is at their end. */
    @Test
    fun a_notice_comes_into_sight_when_it_comes() {
        var state by mutableStateOf(listed.copy(showCreateDialog = true))
        page({ state }, FirstRunKit.english, width = 360, height = 640, fontScale = 1.6f) {
            fillIn()
            scroll(form, 2_000)
            state = state.copy(createResult = NotDone.Declined())
            frames()
            assertNoticeIsInSight("the AI assistant said no")
        }
    }

    /** The second no comes before the page is drawn again, so for the page nothing changed. */
    @Test
    fun a_second_no_comes_into_sight_as_the_first_did() {
        page(listed.copy(showCreateDialog = true, createResult = NotDone.Declined()), width = 360, height = 640, fontScale = 1.6f) {
            fillIn()
            scroll(form, 2_000)
            assertEquals(0, place(declined).h, "it makes room for the fields")
            press("btn_scheduler_submit_once")
            assertEquals(1, created.size)
            assertNoticeIsInSight("the AI assistant said no again")
        }
    }

    @Test
    fun create_says_why_it_is_off_and_sends_what_was_typed() = page(listed.copy(showCreateDialog = true)) {
        val reason = "Fill in the name, the goal, the trigger and the time first."
        assertTrue(!canPress("btn_scheduler_submit_once"))
        assertEquals(reason, text("btn_scheduler_submit_once__reason"))
        type("input_scheduler_name", "Plants")
        type("input_scheduler_goal", "Keep them alive")
        type("input_scheduler_prompt", "Remind me")
        type("input_scheduler_hours", "59 6524 1")
        assertEquals("5965241", text("input_scheduler_hours"), "digits only")
        type("input_scheduler_hours", "123456789")
        assertEquals("1234567", text("input_scheduler_hours"), "and no more of them than a time can carry")
        type("input_scheduler_hours", "596524")
        assertTrue(!has("btn_scheduler_submit_once__reason"))
        press("btn_scheduler_submit_once")
        val (name, goal, prompt, deferUntil, cron) = created.single()
        assertEquals(listOf<String?>("Plants", "Keep them alive", "Remind me", null), listOf(name, goal, prompt, cron))
        val ahead = (Instant.parse(deferUntil!!) - Clock.System.now()).inWholeHours
        assertTrue(ahead in 596_522..596_524, "68 years from now, not a day gone by: $deferUntil")
    }

    @Test
    fun a_repeating_task_is_said_to_be_counted_in_utc() = page(listed.copy(showCreateDialog = true)) {
        assertTrue(!has("txt_scheduler_cron_utc"))
        press("opt_scheduler_repeating")
        assertTrue(text("txt_scheduler_cron_utc").startsWith("The AI assistant counts in UTC. 09:00 UTC is "), text("txt_scheduler_cron_utc"))
        assertTrue(!canPress("btn_scheduler_submit_repeating") && has("btn_scheduler_submit_repeating__reason"))
        press("btn_scheduler_cron_preset.every_2h")
        assertEquals("0 */2 * * *", text("input_scheduler_cron"))
    }

    @Test
    fun a_form_whose_create_is_out_takes_no_other_press() = page(listed.copy(showCreateDialog = true, isCreatingTask = true)) {
        for (tag in listOf("btn_scheduler_submit_once", "btn_scheduler_create_close", "opt_scheduler_repeating")) assertTrue(has(tag) && !canPress(tag), tag)
    }

    @Test
    fun there_is_no_arrow_back() = page(listed) { assertTrue(!has("btn_scheduler_back"), "the shell's own arrow leaves the page") }
}
