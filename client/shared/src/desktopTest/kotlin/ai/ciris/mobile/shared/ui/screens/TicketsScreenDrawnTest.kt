package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.SOPMetadataData
import ai.ciris.mobile.shared.api.TicketData
import ai.ciris.mobile.shared.api.TicketStatsData
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.NotDone
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.viewmodels.TicketProcess
import ai.ciris.mobile.shared.viewmodels.TicketsFilter
import ai.ciris.mobile.shared.viewmodels.TicketsScreenState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the tickets page draws for each answer to its reads, and what its presses send (CSD-013). */
class TicketsScreenDrawnTest {
    private fun ticket(id: String, status: String) = TicketData(
        ticketId = id, sop = "DSAR_ACCESS", ticketType = "dsar", status = status, priority = 5, email = "ann@example.com",
        userIdentifier = null, submittedAt = "2026-12-01T08:00:00Z", deadline = null, lastUpdated = "2026-12-01T08:00:00Z",
        completedAt = null, notes = null, automated = false,
    )

    private val access = TicketProcess("DSAR_ACCESS", SOPMetadataData("DSAR_ACCESS", "dsar", listOf("email"), 30, 8, "What is held about a person", 3))
    private val demo = TicketProcess("DEMO_REQUEST", SOPMetadataData("DEMO_REQUEST", "sales", listOf("email"), null, 5, "Show it to somebody", 1))
    private val listed = TicketsScreenState(
        list = Reading.Answered(listOf(ticket("T-1", "pending"))),
        counts = Reading.Answered(TicketStatsData(total = 6, pending = 1, inProgress = 2, completed = 3, failed = 0, urgent = 0)),
        processes = Reading.Answered(listOf(access, demo)),
    )

    /** The page over a state a test may change while it is up; what it sends is kept. */
    private inner class Up(state: TicketsScreenState, words: LocalizationManager = FirstRunKit.english) : AutoCloseable {
        var state by mutableStateOf(state)
        val sent = mutableListOf<List<String?>>()
        val opened = mutableListOf<String>()
        val filters = mutableListOf<TicketsFilter>()
        var refreshed = 0
        val page = DrawnPage(words) {
            TicketsScreen(
                state = this.state,
                onRefresh = { refreshed++ },
                onFilterChange = { filters += it },
                onSelectTicket = {},
                onShowCreateDialog = { opened += it },
                onHideCreateDialog = { this.state = this.state.copy(createFor = null) },
                onCreateTicket = { sop, email, userIdentifier, notes -> sent += listOf(sop, email, userIdentifier, notes) },
            )
        }
        override fun close() = page.close()
    }

    private fun <T> page(state: TicketsScreenState, words: LocalizationManager = FirstRunKit.english, use: DrawnPage.() -> T): T =
        Up(state, words).use { it.page.use() }

    private val failures = listOf(
        Triple(ReadFailure.Failed(null), "error", "Couldn't read this"),
        Triple(ReadFailure.Refused("notice.stop.text"), "refused", "Your AI assistant on this device is stopped."),
        Triple(ReadFailure.NotOnThisNode(), "not_on_this_node", "This isn't available here."),
    )

    /** "No tickets found" was drawn before the first answer, and rows of an old filter under a failed read. */
    @Test
    fun each_state_of_the_list_is_drawn_as_itself() {
        val blocks = listOf("tickets_loading", "tickets_error", "state_tickets_list__refused", "tickets_not_on_this_node", "tickets_empty", "row_tickets_ticket.T-1")
        fun assertDraws(read: Reading<List<TicketData>>, word: String, block: String?) = page(listed.copy(list = read)) {
            assertEquals(word, text("state_tickets_list"))
            assertEquals(listOfNotNull(block), blocks.filter { has(it) }, word)
        }
        assertDraws(Reading.Idle, "idle", null)
        assertDraws(Reading.Pending, "loading", "tickets_loading")
        assertDraws(Reading.Answered(emptyList()), "empty", "tickets_empty")
        assertDraws(listed.list, "populated", "row_tickets_ticket.T-1")
        for ((failure, word, sentence) in failures) {
            val block = if (word == "refused") "state_tickets_list__refused" else "tickets_$word"
            assertDraws(Reading.NotAnswered(failure), word, block)
            page(listed.copy(list = Reading.NotAnswered(failure))) { assertTrue(text(block).startsWith(sentence), text(block)) }
        }
    }

    /** With no process on the page and no word about it, nothing said why there was nothing to press. */
    @Test
    fun the_processes_say_where_their_read_is() {
        val prefix = "state_tickets_request_types"
        fun assertDraws(read: Reading<List<TicketProcess>>, word: String) = page(listed.copy(processes = read)) {
            assertEquals(word, text(prefix))
            assertEquals(listOf("${prefix}__$word").filter { word != "idle" }, drawn.keys.filter { it.startsWith("${prefix}__") })
            assertEquals(word == "populated", has("btn_tickets_create.DSAR_ACCESS"))
        }
        assertDraws(Reading.Idle, "idle")
        assertDraws(Reading.Pending, "loading")
        assertDraws(Reading.Answered(emptyList()), "empty")
        assertDraws(listed.processes, "populated")
        for ((failure, word) in failures) assertDraws(Reading.NotAnswered(failure), word)
    }

    @Test
    fun the_counts_are_drawn_only_where_they_were_read() {
        val tiles = listOf("stat_tickets_pending", "stat_tickets_in_progress", "stat_tickets_completed")
        page(listed) { assertEquals(listOf("1", "2", "3"), tiles.map { text(it) }) }
        for (read in listOf(Reading.Idle, Reading.Pending, Reading.NotAnswered(ReadFailure.Failed(null)))) {
            page(listed.copy(counts = read)) { assertTrue(tiles.none { has(it) }, "$read") }
        }
    }

    @Test
    fun a_process_is_named_in_the_persons_words_or_by_its_id() = Up(listed.copy(processes = Reading.Answered(listOf(access, TicketProcess("DEMO_REQUEST"))))).use { up ->
        assertEquals("Data Access Request", up.page.text("row_tickets_request_type.DSAR_ACCESS"))
        assertEquals("DEMO_REQUEST", up.page.text("row_tickets_request_type.DEMO_REQUEST"), "its own read failed, and it can still be chosen")
        up.page.press("btn_tickets_create.DEMO_REQUEST")
        assertEquals(listOf("DEMO_REQUEST"), up.opened)
    }

    @Test
    fun every_status_is_said_in_words() {
        val words = listOf(
            "pending" to "Pending", "assigned" to "Assigned", "in_progress" to "In Progress", "blocked" to "Blocked",
            "deferred" to "Deferred", "completed" to "Completed", "cancelled" to "Cancelled", "failed" to "Failed",
            "paused" to "paused", // one the app does not know, as it was sent
        )
        page(listed.copy(list = Reading.Answered(words.map { (status, _) -> ticket(status, status) }))) {
            for ((status, word) in words) assertEquals(word, text("chip_tickets_ticket_status.$status"))
        }
    }

    /** English typed into the code passes every English test. */
    @Test
    fun a_status_is_said_in_the_persons_language() {
        val words = listOf(
            "pending" to "Ausstehend", "assigned" to "Zugewiesen", "in_progress" to "In Bearbeitung", "blocked" to "Blockiert",
            "deferred" to "Zurückgestellt", "completed" to "Abgeschlossen", "cancelled" to "Abgebrochen", "failed" to "Fehlgeschlagen",
        )
        page(listed.copy(list = Reading.Answered(words.map { (status, _) -> ticket(status, status) })), DrawnPage.german) {
            for ((status, word) in words) assertEquals(word, text("chip_tickets_ticket_status.$status"))
        }
    }

    /** The page draws what a bundle holds. In French that was "[EN] Pending", in Tamil half a word for None, in Persian Arabic words. */
    @Test
    fun a_status_and_a_request_have_words_of_their_own_in_every_language() {
        val statuses = listOf("pending", "assigned", "progress", "blocked", "deferred", "completed", "cancelled", "failed").map { "tickets_status_$it" }
        // The form's button, why it is off, and all that the confirm shows.
        val request = listOf("create_request", "email_required", "create", "email", "user_id", "notes", "create_note").map { "tickets_$it" } + "common_none"
        val words = SUPPORTED_LANGUAGES.associateWith { language ->
            val bundle = runBlocking { LocalizationResourceLoader().loadLocalizationJson(language.code) }!!
            Json.parseToJsonElement(bundle).jsonObject.getValue("mobile").jsonObject
                .filterKeys { it.startsWith("tickets_") || it in request }.mapValues { (_, word) -> word.jsonPrimitive.content }
        }
        val wrong = words.flatMap { (language, said) ->
            val hasLatinLetters = language.nativeName.any { it in 'a'..'z' }
            fun isHalfEnglish(key: String) = !hasLatinLetters && said.getValue(key).replace("{type}", "").any { it in 'a'..'z' }
            said.keys.filter { key -> "[EN]" in said.getValue(key) || (key in statuses + request && isHalfEnglish(key)) }
                .map { "${language.code} $it: ${said[it]}" }
        }
        assertEquals(emptyList(), wrong)
        val (persian, arabic) = listOf("fa", "ar").map { code -> words.getValue(SUPPORTED_LANGUAGES.single { it.code == code }) }
        assertEquals(emptyList(), (statuses + request).filter { persian[it] == arabic[it] }.map { "$it: ${persian[it]}" }, "Arabic in Persian")
    }

    @Test
    fun the_four_data_requests_are_named_in_the_persons_language() {
        val names = listOf(
            "DSAR_ACCESS" to "Anfrage auf Datenauskunft", "DSAR_DELETE" to "Anfrage auf Datenlöschung",
            "DSAR_EXPORT" to "Anfrage auf Datenexport", "DSAR_RECTIFY" to "Anfrage auf Datenberichtigung",
        )
        page(listed.copy(processes = Reading.Answered(names.map { (sop, _) -> TicketProcess(sop) })), DrawnPage.german) {
            for ((sop, name) in names) assertEquals(name, text("row_tickets_request_type.$sop"))
        }
    }

    /** The AI assistant counts in UTC. A request made at five in the afternoon in Tokyo said "08:00", under no word about whose clock that is. */
    @Test
    fun a_request_is_dated_by_this_devices_clock() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        try {
            // Every date here is long past: a time on the day the test runs is drawn without its date (`messageTime`),
            // and a deadline of 30 December 2026 failed this test for the one day that was today in Tokyo.
            val done = ticket("T-1", "completed").copy(deadline = "2026-11-30T16:00:00+00:00", lastUpdated = "2026-12-02T20:30:00.123456+00:00", completedAt = "2026-12-03T00:00:00Z")
            page(listed.copy(list = Reading.Answered(listOf(done)), selectedTicket = done)) {
                assertEquals("Submitted: 2026-12-01 17:00", text("txt_tickets_ticket_submitted.T-1"))
                assertEquals(
                    listOf("2026-12-01 01:00", "2026-12-03 05:30", "2026-12-03 09:00"),
                    listOf("deadline", "updated", "completed").map { text("txt_tickets_ticket_$it.T-1") },
                )
            }
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    private fun DrawnPage.offered(filter: String) = drawn.keys.filter { it.startsWith("$filter.") }.map { it.removePrefix("$filter.") }.toSet()

    @Test
    fun the_type_filter_offers_the_types_there_are() = Up(listed).use { up ->
        up.page.press("btn_tickets_toggle_filters")
        up.page.press("opt_tickets_type_filter")
        assertEquals(setOf("all", "dsar", "sales", "proposal"), up.page.offered("opt_tickets_type_filter"))
        up.page.press("opt_tickets_type_filter.sales")
        assertEquals(listOf(TicketsFilter(ticketType = "sales")), up.filters)
    }

    @Test
    fun the_status_filter_offers_every_status_a_ticket_can_have() = Up(listed).use { up ->
        up.page.press("btn_tickets_toggle_filters")
        up.page.press("opt_tickets_status_filter")
        assertEquals(
            setOf("all", "pending", "assigned", "in_progress", "blocked", "deferred", "completed", "cancelled", "failed"),
            up.page.offered("opt_tickets_status_filter"),
        )
        up.page.press("opt_tickets_status_filter.blocked")
        assertEquals(listOf(TicketsFilter(status = "blocked")), up.filters)
    }

    @Test
    fun create_request_waits_for_an_address_and_says_so() = page(listed.copy(createFor = access)) {
        assertTrue(!canPress("btn_tickets_submit"))
        assertEquals("Email is required", text("btn_tickets_submit__reason"))
        type("input_tickets_email", "   ")
        assertTrue(!canPress("btn_tickets_submit") && has("btn_tickets_submit__reason"), "blanks are no address")
        type("input_tickets_email", "ann")
        assertTrue(canPress("btn_tickets_submit") && !has("btn_tickets_submit__reason"))
    }

    /** One tap on Create Request sent it: a request to erase a person's data, with no way back on this page. */
    @Test
    fun a_request_is_shown_and_asked_about_before_it_is_sent() = Up(listed.copy(createFor = access)).use { up ->
        val page = up.page
        page.type("input_tickets_email", "ann")
        page.press("btn_tickets_submit")
        assertTrue(!page.has("sheet_tickets_create_sheet"), "that is no address")

        page.type("input_tickets_email", " ann@example.com ")
        page.type("input_tickets_notes", "Everything since May")
        page.press("btn_tickets_submit")
        assertTrue(page.has("sheet_tickets_create_sheet"))
        assertEquals(emptyList(), up.sent, "Create Request asks first")
        assertTrue("ann@example.com" in page.text("tickets_create_sheet_fact_1"))
        assertTrue("None" in page.text("tickets_create_sheet_fact_2"), "nothing was typed as the user's own id")
        assertTrue("Everything since May" in page.text("tickets_create_sheet_fact_3"))
        assertEquals("The AI assistant starts on a request by itself. You can't take it back from this screen.", page.text("tickets_create_sheet_note"))

        page.press("btn_tickets_create_sheet_cancel")
        assertEquals(emptyList(), up.sent)
        assertEquals(" ann@example.com ", page.text("input_tickets_email"), "going back loses nothing that was typed")

        page.press("btn_tickets_submit")
        page.press("btn_tickets_create_sheet_confirm")
        assertEquals(listOf(listOf<String?>("DSAR_ACCESS", "ann@example.com", null, "Everything since May")), up.sent, "what was shown, once")
    }

    @Test
    fun what_a_request_came_to_is_said_where_the_person_is() {
        page(listed.copy(createFor = access, createResult = NotDone.Declined("notice.stop.text"))) {
            val said = text("txt_tickets_create_declined")
            assertTrue(said.startsWith("The AI assistant didn't accept this request. It wasn't made."), said)
            assertTrue("is stopped" in said, "with the reason it gave: $said")
            assertTrue(isInside("txt_tickets_create_declined", "card_tickets_create_form"), "in the form, not behind it")
        }
        page(listed.copy(createResultOnPage = NotDone.NotKnown)) {
            assertEquals(
                "It isn't known whether this request was made. Look for it in the list below before you make it again.",
                text("txt_tickets_create_unknown"),
            )
        }
        // A new form begins without what a request from another one came to: the page behind it says that.
        page(listed.copy(createFor = access, createResultOnPage = NotDone.Declined())) {
            assertTrue(has("card_tickets_create_form") && has("txt_tickets_create_declined"))
            assertTrue(!isInside("txt_tickets_create_declined", "card_tickets_create_form"), "on the page, not in the form")
        }
    }

    /** The second no comes before the page is drawn again, so for the page nothing changed: it must not stay silent. */
    @Test
    fun a_second_no_is_said_as_the_first_was() = Up(listed.copy(createFor = access, createResult = NotDone.Declined())).use { up ->
        val page = up.page
        assertTrue(page.has("txt_tickets_create_declined"))
        page.type("input_tickets_email", "ann@example.com")
        page.press("btn_tickets_submit")
        page.press("btn_tickets_create_sheet_cancel")
        assertTrue(!page.has("txt_tickets_create_declined"), "what the last try came to goes when the next one starts")
        page.press("btn_tickets_submit")
        page.press("btn_tickets_create_sheet_confirm")
        assertEquals(1, up.sent.size)
        assertTrue(page.has("txt_tickets_create_declined"), "the next one was declined as well")
    }

    @Test
    fun a_form_whose_request_is_out_takes_no_other_press() = page(listed.copy(createFor = access, isCreatingTicket = true)) {
        for (tag in listOf("btn_tickets_submit", "btn_tickets_create_close")) assertTrue(has(tag) && !canPress(tag), tag)
    }

    @Test
    fun there_is_no_arrow_back() = page(listed) { assertTrue(!has("btn_tickets_back"), "the shell's own arrow leaves the page") }

    @Test
    fun refresh_says_why_it_is_off() {
        page(listed.copy(list = Reading.Pending)) {
            assertTrue(has("btn_tickets_refresh") && !canPress("btn_tickets_refresh"))
            until("btn_tickets_refresh__reason")
            assertEquals("Loading...", text("btn_tickets_refresh__reason"))
        }
        Up(listed).use { up ->
            up.page.press("btn_tickets_refresh")
            assertEquals(1, up.refreshed)
        }
    }
}
