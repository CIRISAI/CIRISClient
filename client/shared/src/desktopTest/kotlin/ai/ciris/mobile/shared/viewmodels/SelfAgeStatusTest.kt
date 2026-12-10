package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.safety.AgeBand
import ai.ciris.mobile.shared.models.safety.AssuranceLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
}
