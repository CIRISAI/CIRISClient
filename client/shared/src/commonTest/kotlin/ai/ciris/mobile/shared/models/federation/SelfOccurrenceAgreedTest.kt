package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CSD-037, CIRISClient#605 item 4: the roster's `agreed` and `audience`, as v0.7.5 sends them
 * (`src/auth/occurrence.rs`, `OccurrenceView`). A listed row the device never agreed to is not yet the
 * person (CC 3.3.6); a row with no `agreed` is a node that did not say, which is not `false`.
 */
class SelfOccurrenceAgreedTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun a_listed_row_the_device_never_agreed_to_is_not_yet_the_person() {
        val r = json.decodeFromString(
            SelfOccurrencesResponse.serializer(),
            """{"identity_key_id":"me","audience":"owner","occurrences":[
               {"occurrence_key_id":"a","device_class":"phone","has_encryption_pubkeys":true,"asserted_at":"t","revoked":false,"agreed":true},
               {"occurrence_key_id":"b","device_class":"laptop","has_encryption_pubkeys":false,"asserted_at":"t","revoked":false,"agreed":false},
               {"occurrence_key_id":"c","device_class":"laptop","has_encryption_pubkeys":false,"asserted_at":"t","revoked":true,"agreed":false},
               {"occurrence_key_id":"d","device_class":"laptop"}]}""",
        )
        assertEquals("owner", r.audience)
        val (a, b, c, d) = r.occurrences
        assertFalse(a.notYetAgreed)
        assertTrue(b.notYetAgreed, "agreed false on an active row: not yet the person")
        assertFalse(c.notYetAgreed, "a revoked row is always agreed false; it is drawn as revoked, not as waiting")
        assertNull(d.agreed)
        assertFalse(d.notYetAgreed, "a node that did not say is not a no")
    }

    @Test
    fun a_public_answer_says_so() {
        val r = json.decodeFromString(SelfOccurrencesResponse.serializer(), """{"audience":"public","occurrences":[]}""")
        assertEquals("public", r.audience)
        assertNull(json.decodeFromString(SelfOccurrencesResponse.serializer(), """{"occurrences":[]}""").audience)
    }
}
