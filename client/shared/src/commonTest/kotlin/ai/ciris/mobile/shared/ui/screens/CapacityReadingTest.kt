package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CapacityData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * **A score is the answer's own or it is not there** (CSD-004, CSD-044): whose numbers an answer carries is for the answer
 * to say, and nothing this app holds stands in for one that did not come (CIRISClient#709).
 */
class CapacityReadingTest {

    private fun answer(scope: String?, s: Double = 0.75, fragility: Double? = 0.4, category: String? = "healthy", template: String = "Ally") = CapacityData(
        agentName = template, compositeScore = 0.72, fragilityIndex = fragility, category = category,
        c = 0.8, iInt = 0.9, r = 0.7, iInc = 0.6, s = s,
        windowStart = null, windowEnd = null, cached = false, localScore = 0.18, localCategory = "high_fragility", scope = scope,
    )

    private fun numbers(reading: CapacityReading) =
        listOf(reading.scored { it.composite }, reading.scored { it.c }, reading.scored { it.iInt }, reading.scored { it.r }, reading.scored { it.iInc }, reading.scored { it.s })

    @Test
    fun the_scoring_services_numbers_are_drawn_as_sent() {
        val read = capacityReading(answer("both"))
        assertEquals("populated", read.stateWord())
        assertEquals(listOf("0.72", "0.80", "0.90", "0.70", "0.60", "0.75"), numbers(read))
        assertEquals("0.18", scoreWord(assertIs<CapacityReading.Scored>(read).localScore!!))
    }

    /** The fallback has the shape of a full reading: its own score in the composite's place and in all five factors'. */
    @Test
    fun the_ai_assistants_own_score_is_not_drawn_as_the_scoring_services() {
        val read = capacityReading(answer("local_fallback"))
        assertEquals("unknown", read.stateWord())
        assertEquals(List(6) { NOT_READ }, numbers(read))
        assertEquals(CapacityReading.OwnScoreOnly(0.18), read)
    }

    @Test
    fun an_answer_that_does_not_say_whose_numbers_it_has_is_no_reading() {
        for (scope in listOf(null, "", "fleet")) assertEquals("error", capacityReading(answer(scope)).stateWord(), "$scope")
    }

    @Test
    fun nothing_asked_nothing_answered_and_a_no_are_no_number() {
        for (reading in listOf(CapacityReading.Idle, CapacityReading.Loading, CapacityReading.NotRead(ReadFailure.Failed("HTTP 500")), CapacityReading.NotRead(ReadFailure.Refused("auth.not_the_owner")))) {
            assertEquals(List(6) { NOT_READ }, numbers(reading), "$reading")
        }
        assertEquals(listOf("idle", "loading", "error", "refused"), listOf(
            CapacityReading.Idle, CapacityReading.Loading, CapacityReading.NotRead(ReadFailure.Failed(null)), CapacityReading.NotRead(ReadFailure.Refused("k")),
        ).map { it.stateWord() })
    }

    /** A factor is signed (CC 3.1.8.1): one below zero is not 0.00, and what rounds to nothing carries no minus. */
    @Test
    fun a_factor_below_zero_is_drawn_below_zero() {
        assertEquals("-0.35", capacityReading(answer("both", s = -0.35)).scored { it.s })
        assertEquals(listOf("0.00", "0.00", "1.00", "-1.00", "1.13", "-0.05", "0.01"), listOf(0.0, -0.001, 1.0, -1.0, 1.1346, -0.05, 0.0051).map(::scoreWord))
    }

    /** What the answer left out stays out: no 0.0 for a missing index, no "moderate" for a missing category, no template of this app's. */
    @Test
    fun what_was_not_sent_has_no_stand_in() {
        val read = assertIs<CapacityReading.Scored>(capacityReading(answer("both", fragility = null, category = null, template = "")))
        assertEquals(null, read.fragilityIndex)
        assertEquals(null, read.category)
        assertEquals(null, read.template)
    }

    /** The score is that of the template the answer names, whatever this AI assistant was made from. */
    @Test
    fun the_reading_says_which_template_it_is_of() {
        assertEquals("Ally", assertIs<CapacityReading.Scored>(capacityReading(answer("both"))).template)
    }
}
