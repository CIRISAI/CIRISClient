package ai.ciris.mobile.shared.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `GET /v1/system/tools` as the AI assistant sends it (CSD-014). */
class ToolsBodyTest {
    private fun listing(more: String) = parseToolsBody(
        """{"data":[{"name":"read_file","description":"Reads a file","provider":"FileService","category":"files"$more}],
            "metadata":{"timestamp":"2026-12-24T09:00:00Z","providers":["FileService"],"provider_count":1,"total_tools":1}}"""
    )

    @Test
    fun the_parameters_are_names_and_say_which_must_be_given() {
        val schema = ""","parameters":{"type":"object","properties":{"path":{"type":"string"},"encoding":{"type":"string"}},"required":["path"]}"""
        assertEquals(
            listOf(ToolParameterData("path", required = true), ToolParameterData("encoding", required = false)),
            listing(schema).tools.single().parameters,
        )
    }

    /** One tool with null parameters failed the whole list. */
    @Test
    fun a_tool_that_takes_no_parameters_is_listed() {
        for (none in listOf(""","parameters":null""", "", ""","parameters":{"type":"object","properties":{},"required":[]}""")) {
            assertEquals(emptyList(), listing(none).tools.single().parameters, "'$none'")
        }
    }

    @Test
    fun a_number_that_was_not_sent_is_no_zero() {
        val bare = parseToolsBody("""{"data":[{"name":"a"},{"name":"b","cost":null}],"metadata":{}}""")
        assertNull(bare.providerCount)
        assertNull(bare.totalTools)
        assertTrue(bare.tools.all { it.cost == null })
        val sent = listing(""","cost":0.0""")
        assertEquals(listOf<Any?>(1, 1, 0.0), listOf(sent.providerCount, sent.totalTools, sent.tools.single().cost))
    }

    @Test
    fun an_answer_without_a_list_does_not_say_that_there_are_no_tools() {
        for (body in listOf("""{"data":null,"metadata":{}}""", """{"metadata":{"total_tools":3}}""", "{}")) {
            assertFailsWith<RuntimeException>(body) { parseToolsBody(body) }
        }
        assertTrue(parseToolsBody("""{"data":[],"metadata":{"providers":[],"provider_count":0,"total_tools":0}}""").tools.isEmpty())
    }
}
