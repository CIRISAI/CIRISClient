package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.safety.AgeBand
import ai.ciris.mobile.shared.models.safety.AssuranceLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `GET /v1/self/age`'s band as the Safety card's posture, on a 0.6 node. */
class SelfAgeStatusTest {
    @Test
    fun everyMinorBandTheNodeReadsIsMinor() {
        for (band in listOf("minor", "under_13", "13_15", "16_17")) {
            val a = selfAgeStatus("k", band).ageAssurance
            assertEquals(AgeBand.MINOR, a?.band, band)
            assertEquals(AssuranceLevel.SELF_DECLARED, a?.level, band)
        }
    }

    @Test
    fun adultIsAdult() = assertEquals(AgeBand.ADULT, selfAgeStatus("k", "adult").ageAssurance?.band)

    @Test
    fun unknownOrAnythingElseIsNoBandNeverAGuess() {
        assertNull(selfAgeStatus("k", "unknown").ageAssurance)
        assertNull(selfAgeStatus("k", "18_plus").ageAssurance)
    }

    // CIRISClient#379: before 0.6.10 a node reads `unknown` for an owner who stated 18 or older, so that
    // reading is never worded "treated protectively (as a minor)", and says no more than that nothing is on record.
    @Test
    fun noBandFromTheOwnStatementReadIsNotWordedAsAMinor() {
        val read = selfAgeStatus("k", "unknown")
        assertTrue(read.ownStatementOnly)
        assertEquals("mobile.child_safety_posture_nothing_recorded", postureLineKey(read.ageAssurance?.band, read.ownStatementOnly))
    }

    @Test
    fun theAggregateReadKeepsItsProtectiveDefaultAndABandKeepsItsLine() {
        assertEquals("mobile.child_safety_posture_unknown", postureLineKey(null, ownStatementOnly = false))
        assertEquals("mobile.child_safety_posture_adult", postureLineKey(AgeBand.ADULT, ownStatementOnly = true))
        assertEquals("mobile.child_safety_posture_minor", postureLineKey(AgeBand.MINOR, ownStatementOnly = true))
        // The screen never turns the node's `unknown` into adult.
        assertNull(selfAgeStatus("k", "unknown").ageAssurance)
    }
}
