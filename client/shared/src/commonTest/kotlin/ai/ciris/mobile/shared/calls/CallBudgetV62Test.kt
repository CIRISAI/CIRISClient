package ai.ciris.mobile.shared.calls

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CIRISServer 0.6 sends `frame_budget_bytes: null` for an audio-only join
 * (`src/call_routes.rs` `frame_budget`). That is "no per-frame cap", and a
 * `ready` carrying it must still make the call ready, or a voice call never
 * sends a frame.
 */
class CallBudgetV62Test {
    @Test
    fun a_ready_with_a_null_budget_is_ready_with_no_cap() {
        val e = CallEvent.parse("""{"type":"ready","frame_budget_bytes":null}""")
        assertTrue(e is CallEvent.Ready, "got $e")
        assertEquals(NO_FRAME_BUDGET, e.frameBudgetBytes)
    }

    @Test
    fun a_numeric_budget_is_kept() {
        val e = CallEvent.parse("""{"type":"ready","frame_budget_bytes":1048576,"fragmenting":true}""")
        assertTrue(e is CallEvent.Ready && e.frameBudgetBytes == 1_048_576 && e.fragmenting, "got $e")
    }

    @Test
    fun a_ready_with_no_budget_member_is_still_not_read() {
        assertNull(CallEvent.parse("""{"type":"ready"}"""))
    }

    @Test
    fun a_join_answer_with_a_null_budget_has_no_cap() {
        val o = Json.parseToJsonElement("""{"call_id":"c","stream_id":"s","frame_budget_bytes":null}""").jsonObject
        assertEquals(NO_FRAME_BUDGET, CallJoinAnswer.parse(o).frameBudgetBytes)
    }
}
