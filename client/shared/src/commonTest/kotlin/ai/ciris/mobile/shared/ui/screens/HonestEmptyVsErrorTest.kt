package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.screens.graph.GraphBody
import ai.ciris.mobile.shared.ui.screens.graph.GraphDisplayState
import ai.ciris.mobile.shared.ui.screens.graph.graphBody
import ai.ciris.mobile.shared.viewmodels.TransportScreenState
import ai.ciris.mobile.shared.viewmodels.withLoadFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The pure halves of CSD/3 §2.2 on the cards whose rendering decision lives in
 * the screen: error and empty never drawn together, a factor nobody read never
 * drawn as 1.00, and "this node doesn't have X" never drawn as "you have nothing".
 */
class HonestEmptyVsErrorTest {

    // ── ReadFailure classification ────────────────────────────────────────────

    @Test
    fun an_absent_route_is_about_the_node_and_a_failure_is_a_failure() {
        assertIs<ReadFailure.NotOnThisNode>(ReadFailure.of(RouteNotOnThisHost("/v1/audit/entries")))
        assertIs<ReadFailure.NotOnThisNode>(ReadFailure.of(RuntimeException("API error: HTTP 404")))
        assertIs<ReadFailure.NotOnThisNode>(ReadFailure.of(RuntimeException("404 Not Found")))
        assertIs<ReadFailure.Failed>(ReadFailure.of(RuntimeException("API error: HTTP 500")))
        // A number that merely contains 404 is not a 404.
        assertIs<ReadFailure.Failed>(ReadFailure.of(RuntimeException("timeout after 14045 ms")))
    }

    @Test
    fun not_on_this_node_and_failed_never_share_a_look() {
        val absent = ReadFailure.NotOnThisNode().listState("no route here", "failed", null)
        val failed = ReadFailure.Failed("boom").listState("no route here", "failed", null)
        assertIs<ListState.Empty>(absent)
        assertIs<ListState.Error>(failed)
        assertEquals("no route here", absent.message, "the absent-route copy is the node's, not 'you have nothing'")
    }

    /** "API error: HTTP 503" is for the log. A page says it in its own words, in the person's language (CSD-149 §2.2). */
    @Test
    fun what_the_system_said_is_never_drawn() {
        for (failure in listOf(ReadFailure.Failed("API error: HTTP 503"), ReadFailure.Failed("API error: HTTP 503", because = "chat.store_unavailable"))) {
            val drawn = assertIs<ListState.Error>(failure.listState("no route here", "Couldn't read this", "Try refreshing.", said = "The device's store is closed."))
            assertNull(drawn.detail)
            assertFalse("503" in drawn.title || "503" in drawn.body.orEmpty())
        }
    }

    // ── GraphMemory (CSD-028) ────────────────────────────────────────────────

    @Test
    fun graph_memory_a_failed_read_is_not_also_empty() {
        assertEquals(GraphBody.FAILED, graphBody(GraphDisplayState(asked = true, failure = ReadFailure.Failed("API error: HTTP 500"))))
        assertEquals(GraphBody.IDLE, graphBody(GraphDisplayState()), "nobody has asked yet")
        assertEquals(GraphBody.EMPTY, graphBody(GraphDisplayState(asked = true)))
        assertEquals(GraphBody.LOADING, graphBody(GraphDisplayState(asked = true, isLoading = true)))
    }

    // ── Memory (CSD-027) and Logs (CSD-029) ──────────────────────────────────

    /** What the device says of itself is no read that failed, and a 404 without a reason is one: every device serves the routes. */
    @Test
    fun memory_a_failure_is_named_as_the_cards_name_it() {
        fun word(e: Throwable) = memoryFailureWord(memoryFailure(e))
        fun answered(status: Int, reason: String?) =
            AnsweredError("API error: HTTP $status", NodeRefusal(reasonId = reason, detail = null, statusCode = status))
        assertEquals("error", word(RuntimeException("API error: HTTP 404")))
        assertEquals("error", word(answered(404, null)))
        assertEquals("error", word(RuntimeException("Connection refused")))
        assertEquals("refused", word(answered(403, null)))
        assertEquals("unknown", memoryFailureWord(ReadFailure.Failed("x", because = "memory.graph_unreadable")))
        assertEquals("error", memoryFailureWord(ReadFailure.Failed("x", because = "some.other_reason")))
    }

    @Test
    fun logs_a_failed_read_is_not_no_matching_logs() {
        assertFalse(logsShowsEmpty(LogsScreenState(error = ReadFailure.Failed("Failed to load logs: 500"))))
        assertTrue(logsShowsEmpty(LogsScreenState(answered = mapOf(ai.ciris.mobile.shared.api.LogOrigin.DEVICE to 0))))
        assertFalse(logsShowsEmpty(LogsScreenState()), "nothing was read yet")
    }

    // ── Transport (CSD-031) ──────────────────────────────────────────────────

    @Test
    fun transport_a_failed_read_is_its_own_state_not_the_forms_error() {
        val state = TransportScreenState(isLoading = true).withLoadFailure(RuntimeException("API error: HTTP 404"))
        assertIs<ReadFailure.NotOnThisNode>(state.loadFailure)
        assertNull(state.error, "the save-error slot is the form's, not the read's")
        assertFalse(state.isLoading)
    }
}
