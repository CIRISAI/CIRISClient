package ai.ciris.mobile.shared.models

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.SystemWarning
import ai.ciris.mobile.shared.api.declinedBecause
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.EnvironmentWrite
import ai.ciris.mobile.shared.viewmodels.environmentWriteOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What an AI assistant warns of (CSD-010 section 2.4) and why it says no (CSD-012, CSD-002), in the app's own words. */
class HealthWarningWordsTest {
    private val english: (String) -> String = { FirstRunKit.english.getString(it) }

    @Test
    fun aKnownCodeIsSaidInTheAppsWordsAndAnUnknownOneIsSaidToBeOne() {
        assertEquals(13, WARNINGS_WITH_WORDS.size)
        for (code in WARNINGS_WITH_WORDS) {
            val said = SystemWarning(code, "English for a log").says(english)
            assertTrue(said != "English for a log" && !said.startsWith("mobile."), "$code: $said")
        }
        assertEquals("This device's disk is almost full: less than 200 MB are free.", SystemWarning("disk_almost_full", "x").says(english))
        // About its AI provider it writes in the person's language already, and names it.
        for (code in listOf("llm_key_rejected", "no_llm_provider")) assertEquals("its own", SystemWarning(code, "its own").says(english))
        assertEquals("This device's disk is very slow right now, so CIRIS answers late.", SystemWarning("io_stall", "fsync took 4 s").says(english))
        assertEquals("This device reports something this app has no words for yet (something_new).", SystemWarning("something_new", "Traceback: x").says(english))
    }

    @Test
    fun everyReasonOfTheSchedulerAndTheMemoryHasWords() {
        fun of(status: Int, id: String) = AnsweredError.of("m", status, """{"detail":{"reason_id":"$id","message":"for the log"}}""", carriedSession = true)
        for ((id, status) in listOf(
            "scheduler.unavailable" to 503, "scheduler.time_both_given" to 400, "scheduler.time_missing" to 400, "scheduler.cron_invalid" to 400,
            "scheduler.defer_until_invalid" to 400, "scheduler.task_not_found" to 404, "scheduler.dream_not_cancellable" to 409, "scheduler.failed" to 500,
            "memory.not_found" to 404, "memory.not_forgotten" to 500, "memory.not_stored" to 500,
        )) {
            val said = declinedBecause(of(status, id), english)
            assertTrue(said != null && said != "for the log" && said != id, "$id: $said")
        }
        // The environment page adds and removes in that memory: a store that said no is a no, and any other 5xx tells nothing.
        assertTrue(environmentWriteOf(of(500, "memory.not_stored")) is EnvironmentWrite.Declined)
        assertTrue(environmentWriteOf(of(404, "memory.not_found")) is EnvironmentWrite.Declined)
        assertEquals(EnvironmentWrite.Unknown, environmentWriteOf(of(500, "memory.graph_unreadable")))
    }
}
