package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.ToolInfoData
import ai.ciris.mobile.shared.api.ToolParameterData
import ai.ciris.mobile.shared.api.ToolsResult
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.ToolsScreenState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the tools page draws for each answer to its read (CSD-014). */
class ToolsScreenDrawnTest {
    private fun tool(name: String, cost: Double? = 0.0, parameters: List<ToolParameterData> = emptyList()) =
        ToolInfoData(name, "Reads a file", "FileService", "files", cost, "When a file is named", parameters)

    private fun answered(vararg tools: ToolInfoData, total: Int? = tools.size) =
        Reading.Answered(ToolsResult(tools.toList(), listOf("FileService"), providerCount = 1, totalTools = total))

    private fun <T> page(state: ToolsScreenState, filtered: List<ToolInfoData> = state.tools, use: DrawnPage.() -> T): T = DrawnPage {
        ToolsScreen(state, filtered, listOf("files"), listOf("FileService"), {}, {}, {}, {})
    }.use(use)

    private val aboutTheTools = listOf(
        "stat_tools_total", "stat_tools_providers", "input_tools_query", "opt_tools_category", "opt_tools_provider", "stat_tools_count",
    )

    @Test
    fun each_state_is_drawn_as_itself_and_the_filters_only_over_tools() {
        val blocks = listOf("tools_loading", "tools_error", "state_tools_list__refused", "tools_not_on_this_node", "tools_empty", "tool_read_file")
        val states = listOf(
            Triple(Reading.Idle, "idle", null),
            Triple(Reading.Pending, "loading", "tools_loading"),
            Triple(Reading.NotAnswered(ReadFailure.Failed(null)), "error", "tools_error"),
            Triple(Reading.NotAnswered(ReadFailure.Refused("mobile.state_too_many_requests")), "refused", "state_tools_list__refused"),
            Triple(Reading.NotAnswered(ReadFailure.NotOnThisNode()), "not_on_this_node", "tools_not_on_this_node"),
            Triple(answered(), "empty", "tools_empty"),
            Triple(answered(tool("read_file")), "populated", "tool_read_file"),
        )
        for ((read, word, block) in states) page(ToolsScreenState(list = read)) {
            assertEquals(word, text("state_tools_list"))
            assertEquals(listOfNotNull(block), blocks.filter { has(it) }, word)
            val expected = when (word) {
                "populated" -> aboutTheTools
                "empty" -> aboutTheTools.take(2) // counted, and nothing to search
                else -> emptyList()
            }
            assertEquals(expected, aboutTheTools.filter { has(it) }, word)
        }
    }

    @Test
    fun a_failure_is_said_in_the_bundles_words() {
        page(ToolsScreenState(list = Reading.NotAnswered(ReadFailure.Failed(null)))) {
            assertTrue(text("tools_error").startsWith("Couldn't read this"), text("tools_error"))
        }
        page(ToolsScreenState(list = Reading.NotAnswered(ReadFailure.Refused("mobile.state_too_many_requests")))) {
            assertEquals("Too many requests just now. Wait a moment, then try again.", text("state_tools_list__refused"))
        }
    }

    /** An empty list read "No tools match your filters" while a filter was set. */
    @Test
    fun no_tools_and_no_match_are_two_things() {
        val filtering = ToolsScreenState(list = answered(), searchQuery = "xyz")
        page(filtering) {
            assertEquals("No tools available", text("tools_empty"))
            assertTrue(!has("txt_tools_no_match"))
        }
        page(filtering.copy(list = answered(tool("read_file"))), filtered = emptyList()) {
            assertEquals("No tools match your filters", text("txt_tools_no_match"))
            assertTrue(!has("tools_empty"))
            assertEquals("0", text("stat_tools_count"))
            assertEquals("populated", text("state_tools_list"), "the AI assistant did list tools")
        }
    }

    @Test
    fun an_open_tool_names_its_parameters() {
        val path = ToolParameterData("path", required = true)
        val encoding = ToolParameterData("encoding", required = false)
        page(ToolsScreenState(list = answered(tool("read_file", parameters = listOf(path, encoding)), tool("free")))) {
            press("btn_tools_expand.read_file")
            assertEquals("path (Required)\nencoding", text("txt_tools_tool_parameters.read_file"))
            assertEquals("When a file is named", text("txt_tools_tool_when_to_use.read_file"))
            press("btn_tools_expand.free")
            assertTrue(!has("txt_tools_tool_parameters.free"))
        }
    }

    @Test
    fun a_cost_is_the_number_that_was_sent_without_a_unit() {
        page(ToolsScreenState(list = answered(tool("read_file", 1.5), tool("free"), tool("unsaid", null)))) {
            press("btn_tools_expand.read_file")
            assertEquals("1.5", text("stat_tools_tool_cost.read_file"))
            press("btn_tools_expand.free")
            assertTrue(!has("stat_tools_tool_cost.free"), "a 0 may stand for a cost nobody stated, and is not drawn")
            press("btn_tools_expand.unsaid")
            assertEquals(NOT_READ, text("stat_tools_tool_cost.unsaid"))
        }
    }

    @Test
    fun a_number_that_was_not_sent_is_a_dash() = page(ToolsScreenState(list = answered(tool("read_file"), total = null))) {
        assertEquals(NOT_READ, text("stat_tools_total"))
        assertEquals("1", text("stat_tools_providers"))
    }

    @Test
    fun there_is_no_arrow_back() = page(ToolsScreenState(list = answered(tool("read_file")))) {
        assertTrue(!has("btn_tools_back"), "the shell's own arrow leaves the page")
    }

    @Test
    fun refresh_says_why_it_is_off() {
        page(ToolsScreenState(list = Reading.Pending)) {
            assertTrue(has("btn_tools_refresh") && !canPress("btn_tools_refresh"))
            until("btn_tools_refresh__reason")
            assertEquals("Loading...", text("btn_tools_refresh__reason"))
        }
        page(ToolsScreenState(list = answered(tool("read_file")))) {
            assertTrue(canPress("btn_tools_refresh") && !has("btn_tools_refresh__reason"))
        }
    }
}
