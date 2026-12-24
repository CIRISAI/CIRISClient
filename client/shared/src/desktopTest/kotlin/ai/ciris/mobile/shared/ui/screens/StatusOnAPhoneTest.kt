package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.SOPMetadataData
import ai.ciris.mobile.shared.api.ScheduledTaskData
import ai.ciris.mobile.shared.api.SchedulerStatsData
import ai.ciris.mobile.shared.api.TicketData
import ai.ciris.mobile.shared.api.TicketStatsData
import ai.ciris.mobile.shared.api.ToolInfoData
import ai.ciris.mobile.shared.api.ToolsResult
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.primitives.WordScene.Companion.NO_SPACES
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.viewmodels.SchedulerScreenState
import ai.ciris.mobile.shared.viewmodels.TicketProcess
import ai.ciris.mobile.shared.viewmodels.TicketsScreenState
import ai.ciris.mobile.shared.viewmodels.ToolsScreenState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **How a row stands, and the numbers over the list, can be read** on the requests (CSD-013), the scheduler (CSD-012) and
 * the tools (CSD-014): on light and dark ground, in each palette, and on a phone in each language with larger text.
 */
class StatusOnAPhoneTest {
    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    private val ticketStatuses = listOf("pending", "assigned", "in_progress", "blocked", "deferred", "completed", "cancelled", "failed", "paused")
    private val taskStatuses = listOf("PENDING", "ACTIVE", "COMPLETE", "FAILED", "CANCELLED", "PAUSED")
    private val agentStates = listOf("WORK", "PLAY", "SOLITUDE", "DREAM", "WAKEUP", "SHUTDOWN", "UNKNOWN")
    private val categories = listOf("secrets", "memory", "communication", "system", "general", "weather")

    private val tickets = TicketsScreenState(
        list = Reading.Answered(ticketStatuses.map {
            TicketData(it, "DSAR_ACCESS", "dsar", it, 9, "ann@example.com", null, "2026-12-01T08:00:00Z", null, "2026-12-01T08:00:00Z", null, null, false)
        }),
        counts = Reading.Answered(TicketStatsData(total = 6, pending = 1, inProgress = 2, completed = 3, failed = 0, urgent = 4)),
        processes = Reading.Answered(listOf(TicketProcess("DSAR_ACCESS", SOPMetadataData("DSAR_ACCESS", "dsar", listOf("email"), 30, 8, "What is held about a person", 12)))),
    )
    private val tasks = SchedulerScreenState(
        counts = Reading.Answered(SchedulerStatsData(tasksCompletedTotal = 4, tasksPending = 7, recurringTasks = 1, tasksDeadLettered = 3)),
        list = Reading.Answered(taskStatuses.map {
            ScheduledTaskData(it, "Task $it", "Keep them alive", it, null, "0 9 * * *", createdAt = "2026-12-24T09:00:00Z", isRecurring = true)
        }),
    )
    private val tools = categories.map { ToolInfoData("t_$it", "Reads a file", "FileService", it, 2.0, null, emptyList()) }

    private var agent by mutableStateOf(agentStates.first())

    /** A page, and the tags of all on it that says how something stands. */
    private class Page(val name: String, val tags: List<String>, val content: @Composable () -> Unit)

    private val requests = Page(
        "requests",
        ticketStatuses.flatMap { listOf("chip_tickets_ticket_status.$it", "chip_tickets_ticket_urgent.$it") } +
            listOf("pending", "in_progress", "completed", "urgent").map { "stat_tickets_$it" },
    ) { TicketsScreen(state = tickets, onRefresh = {}, onFilterChange = {}, onSelectTicket = {}) }

    private val scheduler = Page(
        "scheduler",
        taskStatuses.flatMap { listOf("chip_scheduler_task_status.$it", "txt_scheduler_task_when.$it") } +
            listOf("stat_scheduler_pending", "stat_scheduler_recurring", "stat_scheduler_completed", "scheduler_stat_dead_lettered"),
    ) {
        SchedulerScreen(
            state = tasks.copy(agent = Reading.Answered(agent)), onRefresh = {}, onShowCreateDialog = {}, onHideCreateDialog = {},
            onCreateTask = { _, _, _, _, _ -> }, onCancelTask = {},
        )
    }

    private val toolsPage = Page("tools", categories.map { "chip_tools_tool_category.t_$it" } + listOf("stat_tools_total", "stat_tools_providers")) {
        val listed = Reading.Answered(ToolsResult(tools, listOf("FileService"), providerCount = 1, totalTools = tools.size))
        ToolsScreen(ToolsScreenState(list = listed), tools, categories, listOf("FileService"), {}, {}, {}, {})
    }
    private val pages = listOf(requests, scheduler, toolsPage)

    /**
     * "Cancelled", "Blocked" and "Deferred" were near-black on dark grey, "Pending" amber on white. Read from the picture,
     * in each brightness with each palette: 4.5 to 1 is what a text needs (WCAG 1.4.3).
     */
    @Test
    fun everyChipAndEveryNumberStandsOutFromItsGround() {
        var look by mutableStateOf(Ground.PAPER to ColorTheme.SCARLET)
        for (page in pages) WordScene(1080, 12_000, inFull = true) {
            CompositionLocalProvider(LocalLocalization provides FirstRunKit.english, LocalDensity provides Density(3f)) {
                CirisTheme(ground = look.first, accent = look.second, content = page.content)
            }
        }.use { scene ->
            scene.frames(2)
            if (page == toolsPage) assertTrue(TestAutomation.triggerClick("btn_tools_expand.t_memory"), "a tool that is open says what it costs")
            for (ground in Ground.entries) for (palette in ColorTheme.entries) {
                look = ground to palette
                scene.frames(3)
                val said = page.tags.associateWith { scene.laid(it) }.toMutableMap()
                if (page == toolsPage) said["the cost"] = scene.laid("stat_tools_tool_cost.t_memory")
                if (page == requests) {
                    said["the days and the stages"] = scene.laid("row_tickets_request_type.DSAR_ACCESS").filter { Regex("30|12").containsMatchIn(it.text.layoutInput.text) }
                    said["over the kinds of request"] = scene.laid().filter { it.text.layoutInput.text.text == FirstRunKit.english.getString("mobile.tickets_types_title") }
                }
                assertEquals(emptyList(), said.filterValues { texts -> texts.isEmpty() || texts.any { it.place.isEmpty } }.keys.toList(), "${page.name}: these say nothing, or are out of the picture")
                for ((tag, texts) in said) for (text in texts) {
                    val ratio = scene.contrast(text.place)
                    assertTrue(ratio >= 4.5, "${page.name}, $tag, $ground, $palette: $text is $ratio to 1")
                }
            }
            if (page == scheduler) for (ground in Ground.entries) for (state in agentStates) {
                look = ground to ColorTheme.SCARLET
                agent = state
                scene.frames(3)
                val said = scene.laid("state_scheduler_agent_state__" + if (state == "UNKNOWN") "unknown" else "populated")
                assertEquals(3, said.size, "$state: what it is about, the word and what it means")
                for (text in said) assertTrue(scene.contrast(text.place) >= 4.5, "$state, $ground: $text is ${scene.contrast(text.place)} to 1")
            }
        }
    }

    // ── In each language, at the width of a phone ────────────────────────────

    private val words = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also {
        runBlocking { it.initialize(); it.preloadLanguages(SUPPORTED_LANGUAGES.map { language -> language.code }) }
    }
    private var textSize by mutableStateOf(1f)

    private fun onAPhone(page: Page, inEach: WordScene.(where: String, wholeWords: Boolean) -> Unit) = WordScene(360, 6000) {
        FirstRunKit.Themed {
            CompositionLocalProvider(LocalLocalization provides words, LocalDensity provides Density(1f, textSize), content = page.content)
        }
    }.use { scene ->
        for (language in SUPPORTED_LANGUAGES.map { it.code }) for (size in listOf(1f, 1.3f, 1.6f, 2f)) {
            words.setTemporaryLanguage(language)
            textSize = size
            scene.frames(3)
            scene.inEach("$language, text at $size", language !in NO_SPACES)
        }
    }

    /** "Unter|brochen": four tiles in one row left each 76 dp, and a longer word was cut in two. */
    @Test
    fun noWordOfATileIsBrokenOnAPhone() {
        for (page in pages) {
            val tiles = page.tags.filter { "stat_" in it }
            onAPhone(page) { where, wholeWords ->
                val wrong = tiles.flatMap { laid(it) }.filter { it.cut || (wholeWords && it.broken().isNotEmpty()) || it.place.left < 0 || it.place.right > 360 }
                assertEquals(emptyList(), wrong.map { "$it ${it.broken()}" }, "${page.name}, $where")
                val places = tiles.map { FirstRunKit.registered.getValue(it) }
                assertEquals(1, places.map { it.w }.distinct().size, "${page.name}, $where: tiles of one width: $places")
                val rows = places.groupBy { it.y }.values
                for (row in rows) assertEquals(1, row.map { it.h }.distinct().size, "${page.name}, $where: a row of one height: $row")
                assertTrue(rows.map { it.size } != listOf(3, 1), "${page.name}, $where: one tile alone under three")
            }
        }
    }

    /** "30 days until deadline12 stages": in the width of the card the two had no space between them. */
    @Test
    fun aProcessKeepsItsDaysAndItsStagesApart() = onAPhone(requests) { where, wholeWords ->
        val days = words.getString("mobile.tickets_days_deadline").replace("{days}", "30")
        val stages = words.getString("mobile.tickets_stages_count").replace("{count}", "12")
        val card = laid("row_tickets_request_type.DSAR_ACCESS")
        val (first, second) = listOf(days, stages).map { said -> card.single { it.text.layoutInput.text.text == said } }
        assertTrue(second.place.left - first.place.right >= 8 || second.place.top >= first.place.bottom, "$where: $first, $second")
        for (line in listOf(first, second)) {
            assertTrue(!line.cut && (!wholeWords || line.broken().isEmpty()), "$where: $line ${line.broken()}")
            assertTrue(line.place.left >= 16 && line.place.right <= 216, "$where: $line is out of its card")
        }
    }
}
