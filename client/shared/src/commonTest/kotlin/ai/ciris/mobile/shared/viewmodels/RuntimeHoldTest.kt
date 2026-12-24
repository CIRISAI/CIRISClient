package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** CSD-010: what the Interact screen's stop reads from the agent's runtime. */
class RuntimeHoldTest {
    @Test
    fun only_paused_is_paused() {
        assertEquals(RuntimeHold.PAUSED, RuntimeHold.of("paused"))
        assertEquals(RuntimeHold.PAUSED, RuntimeHold.of("PAUSED"))
        assertEquals(RuntimeHold.RUNNING, RuntimeHold.of("active"))
        assertEquals(RuntimeHold.RUNNING, RuntimeHold.of("running"))
        assertEquals(RuntimeHold.RUNNING, RuntimeHold.of("unknown"))
        assertEquals(RuntimeHold.RUNNING, RuntimeHold.of(null))
    }

    @Test
    fun only_a_refused_read_hides_the_brake() {
        assertTrue(RuntimeHold.forbidden(AnsweredError.of("API error: HTTP 403", 403, "", carriedSession = true)))
        assertFalse(RuntimeHold.forbidden(AnsweredError.of("API error: HTTP 500", 500, "", carriedSession = true)))
        // The status is read from the answer, never out of a text that happens to hold the number.
        assertFalse(RuntimeHold.forbidden(RuntimeException("Connection reset after 403 ms")))
    }
}
