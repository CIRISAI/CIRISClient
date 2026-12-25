package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.models.AdapterConfigData
import ai.ciris.mobile.shared.models.AdapterDetailsData
import ai.ciris.mobile.shared.models.AdapterMetricsData
import ai.ciris.mobile.shared.models.AgentRead
import ai.ciris.mobile.shared.models.ConnectorDto
import ai.ciris.mobile.shared.models.ConnectorTestOutcome
import ai.ciris.mobile.shared.models.ConnectorsList
import ai.ciris.mobile.shared.models.ToolInfoData
import ai.ciris.mobile.shared.models.agentReadOf
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the adapters page draws of its list, of an open row, of a press that was not done and of the connectors (CSD-020). */
class AdaptersScreenDrawnTest {
    private data class Page(
        val adapters: List<AdapterItem> = emptyList(),
        val loading: Boolean = false,
        val failure: ReadFailure? = null,
        val open: Set<String> = emptySet(),
        val details: Map<String, AdapterDetailRead> = emptyMap(),
        val acting: Boolean = false,
        val note: AdapterActNote? = null,
    )

    private var shown by mutableStateOf(Page())
    private val pressed = mutableListOf<String>()

    private val rows = listOf(
        AdapterItem("api_1", "Api", "API", "running", isHealthy = true),
        AdapterItem("mcp_2", "Mcp", "MCP", "stopped", isHealthy = false),
        AdapterItem("home_3", "Home", "HOME", "running", isHealthy = true, needsReauth = true, reauthReason = "token expired", hasAuthStep = true, authStepId = "oauth"),
    )

    private fun page(words: LocalizationManager = FirstRunKit.english, use: PageOnScreen.() -> Unit) = PageOnScreen(words) {
        AdaptersScreen(
            adapters = shown.adapters, isLoading = shown.loading, listFailure = shown.failure, isActing = shown.acting, actNote = shown.note,
            expandedAdapterIds = shown.open, adapterDetails = shown.details,
            onReloadAdapter = { pressed += "reload $it" }, onAskRemove = { shown = shown.copy(note = null) }, onRemoveAdapter = { pressed += "remove $it" },
            onToggleExpanded = { pressed += "open $it" },
            onEditConfig = { pressed += "edit $it" }, onReauthAdapter = { type, step -> pressed += "sign in $type $step" }, onAddAdapter = { pressed += "add" },
            onImportSkill = {}, onSkillStudio = {}, onRefresh = { pressed += "refresh" },
            connectorsSection = { Text("Connectors", Modifier.testable("the_connectors")) },
        )
    }.use(use)

    private fun PageOnScreen.draw(next: Page) {
        shown = next
        settle()
    }

    /** "0 adapters" and "Disconnected" were drawn before anything was asked, and the old count after a read that had failed. */
    @Test
    fun the_count_is_only_that_of_a_list_that_was_read() = page {
        for ((state, count, word) in listOf(
            Triple(Page(loading = true), "—", "loading"),
            Triple(Page(rows), "3", "populated"),
            Triple(Page(), "0", "empty"),
            Triple(Page(rows, loading = true), "—", "loading"),
            Triple(Page(rows, failure = ReadFailure.Failed(null)), "—", "error"),
            Triple(Page(failure = ReadFailure.Refused("notice.stop.text")), "—", "refused"),
            Triple(Page(failure = ReadFailure.NotOnThisNode()), "—", "not_on_this_node"),
        )) {
            draw(state)
            assertEquals(count to word, this["stat_adapters_count"] to this["state_adapters_list"], "$state")
        }
    }

    /** Under the rows, the empty card and a failure alike, and not beside a list that is still asked for. */
    @Test
    fun the_connectors_stand_under_every_answer_of_the_list() = page {
        for ((state, stand) in listOf(
            Page(rows) to true,
            Page() to true,
            Page(failure = ReadFailure.Failed(null)) to true,
            Page(loading = true) to false,
        )) {
            draw(state)
            assertEquals(stand, "the_connectors" in this, "$state")
        }
    }

    /** "Re-auth needed", "3 msgs" and "1 errors" were English in the code. */
    @Test
    fun every_word_of_a_row_is_in_the_persons_language() = page(PageOnScreen.german) {
        val facts = AdapterDetailsData("home_3", "home", true, metrics = AdapterMetricsData(messagesProcessed = 3, errorsCount = 1, uptimeSeconds = 7_200f))
        draw(Page(rows, open = setOf("home_3"), details = mapOf("home_3" to AdapterDetailRead.Read(facts))))
        assertEquals(listOf("Läuft", "Angehalten", "Anmeldung erforderlich"), rows.map { this["chip_adapters_adapter_state.${it.id}"] })
        assertEquals("Erneute Authentifizierung erforderlich\nIn seinen eigenen Worten: token expired", this["txt_adapters_reauth_needed.home_3"])
        assertEquals("Nachrichten: 3\nFehler: 1\nLaufzeit · 2 h", this["stat_adapters_activity.home_3"])
        assertEquals("Keine", this["txt_adapters_services_none.home_3"])
        press("btn_adapters_reauth.home_3")
        press("btn_adapters_edit_config.home_3")
        assertEquals(listOf("sign in home oauth", "edit home"), pressed)
    }

    /** An open row said "None" under Services and Tools while its read was out, and after it had failed. */
    @Test
    fun an_open_row_says_none_only_of_what_was_read() = page {
        val named = AdapterDetailsData(
            "api_1", "api", true, servicesRegistered = listOf("tool", ""),
            configParams = AdapterConfigData("api", settings = mapOf("host" to "db.local", "api_key" to "hunter2")),
            tools = listOf(ToolInfoData("send", "Sends")),
        )
        for ((read, word, block) in listOf(
            Triple(null, "idle", null),
            Triple(AdapterDetailRead.Pending, "loading", "loading"),
            Triple(AdapterDetailRead.Gone, "gone", "gone"),
            Triple(AdapterDetailRead.NotRead(ReadFailure.Failed(null)), "error", "error"),
            Triple(AdapterDetailRead.NotRead(ReadFailure.Refused("notice.stop.text")), "refused", "refused"),
            Triple(AdapterDetailRead.Read(AdapterDetailsData("api_1", "api", true)), "populated", "populated"),
            Triple(AdapterDetailRead.Read(named), "populated", "populated"),
        )) {
            draw(Page(rows, open = setOf("api_1"), details = listOfNotNull(read?.let { "api_1" to it }).toMap()))
            assertEquals(word, this["state_adapters_detail.api_1"])
            assertEquals(listOfNotNull(block?.let { "state_adapters_detail__$it.api_1" }), tags.filter { it.startsWith("state_adapters_detail__") })
            val none = read == AdapterDetailRead.Read(AdapterDetailsData("api_1", "api", true))
            assertEquals(none to none, ("txt_adapters_services_none.api_1" in this) to ("txt_adapters_tools_none.api_1" in this), "$read")
        }
        assertEquals("tool" to "send", this["txt_adapters_services.api_1"] to this["txt_adapters_tools.api_1"])
        assertFalse(tags.any { "hunter2" in this[it].orEmpty() }, "nothing that is named like a secret is drawn")
        draw(Page(rows, open = setOf("api_1"), details = mapOf("api_1" to AdapterDetailRead.NotRead(ReadFailure.Refused("notice.stop.text")))))
        assertEquals(FirstRunKit.english.getString("notice.stop.text"), this["state_adapters_detail__refused.api_1"])
    }

    /** A press that had come to nothing looked like one that did nothing. */
    @Test
    fun a_press_that_was_not_done_has_its_line() {
        val said = NotDone.Declined(words = "port 8080 is in use")
        val lines = listOf(
            AdapterActNote(AdapterAct.RELOAD, "Api", said) to ("txt_adapters_reload_declined" to "Der KI-Assistent hat Api nicht neu geladen."),
            AdapterActNote(AdapterAct.RELOAD, "Api", NotDone.Unknown) to ("txt_adapters_reload_unknown" to PageOnScreen.german.getString("mobile.invites_no_answer")),
            AdapterActNote(AdapterAct.REMOVE, "Api", NotDone.Declined(NotDone.ADMIN_ONLY)) to
                ("txt_adapters_remove_declined" to "Der KI-Assistent hat Api nicht entfernt.\nNur die Administratoren dieses KI-Assistenten können das tun."),
            AdapterActNote(AdapterAct.REMOVE, "Api", NotDone.Unknown) to ("txt_adapters_remove_unknown" to PageOnScreen.german.getString("mobile.invites_no_answer")),
        )
        page(PageOnScreen.german) {
            for ((note, line) in lines) {
                draw(Page(rows, note = note))
                assertEquals(mapOf(line), tags.filter { it.startsWith("txt_adapters_re") && "." !in it }.associateWith { this[it] })
            }
            draw(Page(rows))
            assertFalse(tags.any { it.startsWith("txt_adapters_re") && "." !in it })
        }
    }

    /** The last removal's line stood behind the question about the next one, and was still there after Cancel. */
    @Test
    fun the_question_before_a_removal_takes_the_last_line_away() = page {
        draw(Page(rows, note = AdapterActNote(AdapterAct.REMOVE, "Api", NotDone.Unknown)))
        assertTrue("txt_adapters_remove_unknown" in this)
        press("btn_adapters_remove.mcp_2")
        assertEquals(true to false, ("sheet_adapter_remove" in this) to ("txt_adapters_remove_unknown" in this))
        press("btn_adapter_remove_cancel")
        assertEquals(false to false, ("sheet_adapter_remove" in this) to ("txt_adapters_remove_unknown" in this))
        assertEquals(emptyList(), pressed, "nothing was sent")
    }

    @Test
    fun a_read_or_a_press_that_is_out_turns_refresh_off_and_says_so() = page {
        for (out in listOf(Page(loading = true), Page(rows, acting = true))) {
            draw(out)
            await("the reason") { "btn_adapters_refresh__reason" in this }
            assertFalse(canPress("btn_adapters_refresh"))
        }
        draw(Page(rows))
        press("btn_adapters_refresh")
        assertEquals(listOf("refresh"), pressed)
    }

    private val connector = ConnectorDto("c1", "sql", "Orders")
    private var connectors by mutableStateOf<ConnectorsList>(ConnectorsList.Ready(listOf(connector)))
    private var tests by mutableStateOf<Map<String, AgentRead<ConnectorTestOutcome>?>>(emptyMap())
    private var removals by mutableStateOf<Map<String, AgentRead<Nothing>>>(emptyMap())

    private fun section(use: PageOnScreen.() -> Unit) = PageOnScreen {
        AdapterConnectorsSection(
            connectors, tests, removals, onTest = { pressed += "test $it" }, onAskRemove = { removals = removals - it }, onRemove = { pressed += "remove $it" },
        )
    }.use(use)

    private fun answered(status: Int, words: String) = agentReadOf(status, """{"detail":"$words"}""", JsonObject.serializer()) as AgentRead.Failed

    /** While a test was out its button was off with no word about it. */
    @Test
    fun a_test_that_is_out_says_why_its_button_is_off() = section {
        press("btn_connector_test_0")
        assertEquals(listOf("test c1"), pressed)
        tests = mapOf("c1" to null)
        await("the reason") { "btn_connector_test_0__reason" in this }
        assertEquals(FirstRunKit.english.getString("mobile.setup_testing") to false, this["btn_connector_test_0__reason"] to canPress("btn_connector_test_0"))
        assertTrue("txt_adapters_testing.c1" in this)
    }

    // csd-case: CSD-020 connector_test=done:failing
    // csd-case: CSD-020 connector_test=done:skipped
    @Test
    fun what_a_test_came_to_is_under_its_connector() = section {
        for ((came, line) in listOf(
            AgentRead.AdminOnly to "The AI assistant didn't run this test.\nOnly this AI assistant's administrators can do this.",
            answered(404, "Connector c1 not found") to "The AI assistant didn't run this test.",
            AgentRead.Failed(ReadFailure.Failed("timeout")) to FirstRunKit.english.getString("mobile.data_act_no_answer"),
        )) {
            tests = mapOf("c1" to came)
            settle()
            assertEquals(line, this["adapters_connector_test_result_0"])
        }
        tests = mapOf("c1" to AgentRead.Ok(ConnectorTestOutcome.Failed("no route to host", null)))
        settle()
        assertTrue("no route to host" in this["adapters_connector_test_result_0"].orEmpty())
        tests = mapOf("c1" to AgentRead.Ok(ConnectorTestOutcome.NotRun("simulated", null)))
        settle()
        assertTrue("simulated" in this["adapters_connector_test_result_0"].orEmpty())
    }

    /** A removal that was declined said who can see connectors, and not that this one was still there. */
    @Test
    fun a_removal_that_was_not_done_says_so_under_its_connector() = section {
        for ((came, tag, line) in listOf(
            Triple(AgentRead.AdminOnly, "declined", "The AI assistant didn't remove Orders.\nOnly this AI assistant's administrators can do this."),
            Triple(answered(404, "Connector c1 not found"), "declined", "The AI assistant didn't remove Orders."),
            Triple(answered(500, "locked"), "unknown", FirstRunKit.english.getString("mobile.invites_no_answer")),
        )) {
            removals = mapOf("c1" to came)
            settle()
            assertEquals(mapOf("txt_adapters_connector_remove_$tag.c1" to line), tags.filter { it.startsWith("txt_adapters_connector_remove_") }.associateWith { this[it] })
        }
        removals = emptyMap()
        press("btn_connector_remove_0")
        press("btn_connector_remove_confirm")
        assertEquals(listOf("remove c1"), pressed)
    }

    /** Each connector has its own line: the question about one leaves the other's. */
    @Test
    fun the_question_before_a_connectors_removal_takes_its_last_line_away() = section {
        fun PageOnScreen.lines() = tags.filter { it.startsWith("txt_adapters_connector_remove_") }
        connectors = ConnectorsList.Ready(listOf(connector, ConnectorDto("c2", "sql", "Invoices")))
        removals = mapOf("c1" to AgentRead.AdminOnly, "c2" to AgentRead.AdminOnly)
        settle()
        assertEquals(2, lines().size)
        press("btn_connector_remove_0")
        assertEquals(true to listOf("txt_adapters_connector_remove_declined.c2"), ("sheet_connector_remove" in this) to lines())
        press("btn_connector_remove_cancel")
        assertEquals(false to listOf("txt_adapters_connector_remove_declined.c2"), ("sheet_connector_remove" in this) to lines())
        assertEquals(emptyList(), pressed, "nothing was sent")
    }

    @Test
    fun a_failed_read_of_the_connectors_keeps_the_section_and_says_why() = section {
        for ((state, word, tag) in listOf(
            Triple(ConnectorsList.Loading, "loading", "adapters_connectors_loading"),
            Triple(ConnectorsList.AdminOnly, "refused", "adapters_connectors_admin_only"),
            Triple(ConnectorsList.Failed(ReadFailure.Refused("notice.stop.text", "HTTP 423")), "refused", "state_adapters_connectors__refused"),
            Triple(ConnectorsList.Failed(ReadFailure.NotOnThisNode("HTTP 404")), "not_on_this_node", "adapters_connectors_not_on_this_node"),
            Triple(ConnectorsList.Failed(ReadFailure.Failed("HTTP 500: locked")), "error", "adapters_connectors_error"),
            Triple(ConnectorsList.Ready(emptyList()), "empty", "adapters_connectors_empty"),
            Triple(ConnectorsList.Ready(listOf(connector)), "populated", "state_adapters_connectors__populated"),
        )) {
            connectors = state
            settle()
            assertEquals(word, this["state_adapters_connectors"])
            assertTrue(tag in this, "$state: ${tags.sorted()}")
            assertFalse(tags.any { "HTTP" in this[it].orEmpty() }, "no status on the screen")
        }
    }
}
