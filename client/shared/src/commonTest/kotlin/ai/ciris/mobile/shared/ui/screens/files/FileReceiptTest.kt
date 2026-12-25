package ai.ciris.mobile.shared.ui.screens.files

import ai.ciris.mobile.shared.models.drive.V62Drive
import ai.ciris.mobile.shared.models.drive.V62FileRow
import ai.ciris.mobile.shared.ui.primitives.Fact
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What a file's receipt says, fact by fact, from the row a ciris-server 0.7.1 node serves
 * (`src/communities.rs` `file_json`, read at tag v0.7.1). CSD-006 and CSD-007 section 3.3: a fact is
 * sent, fixed by the rule, or said to be not provided. It is never blank and never a guess.
 */
class FileReceiptTest {
    private val json = Json { ignoreUnknownKeys = true }

    /** One row of `GET /v1/drive` on 0.7.1, member for member. A private room's size and hashes are null (CIRISServer#1014). */
    private val drive071 = """
        {"self_rooms": ["room-self"], "total": 1, "files": [
          {"attestation_id": "a1", "community_id": "room-self", "author": "voice-key-1", "name": "notes.txt",
           "format": "text/plain", "size": null, "sha256": null, "digest": null, "status": "live",
           "unopened_reason": null, "asserted_at": "2026-12-16T10:00:00+00:00", "bytes_in_row": true}
        ]}
    """.trimIndent()

    private fun row() = json.decodeFromString(V62Drive.serializer(), drive071).files.single()

    // csd-case: CSD-007 drive=ok
    @Test
    fun whatItIsIsFixedByTheRuleForAFileRowAndSaysSo() {
        val receipt = fileReceipt(row().toEntry("self"), emptyList())
        // Every row these routes serve is a `file:v1` row (the server filters on it), and the row has
        // no `dimension` member: fixed by the rule, with the section, never "not provided".
        assertEquals(Fact.ByRule("file:v1", "CC 3.1.3.4"), receipt.dimensionValue)
    }

    @Test
    fun whoSentItIsTheRowsAuthorAndARowWithNoneSaysSo() {
        assertEquals(Fact.Wire("voice-key-1"), fileReceipt(row().toEntry("self"), emptyList()).attester)
        // `author` absent: "This was not provided.", not an empty value under the label.
        val unsigned = V62FileRow(attestationId = "a2", communityId = "room-self")
        assertEquals(Fact.Missing, fileReceipt(unsigned.toEntry("self"), emptyList()).attester, "a file somebody added has somebody who added it")
    }

    @Test
    fun whoItIsAboutAndTheRuleAreNotServedAndAreNeverGuessed() {
        val receipt = fileReceipt(row().toEntry("self"), emptyList())
        // No file row carries `subject_key_ids` or a consent scope on 0.7.1 (CSD-007 gaps
        // receipt-subject-not-served, receipt-rule-not-served).
        assertEquals(Fact.NotSent, receipt.subject)
        assertEquals(Fact.NotSent, receipt.rule)
    }

    @Test
    fun aListingNoRuleFixesTheDimensionForStillSaysNotProvided() {
        // A 0.5 drive row: nothing here fixes its dimension, so nothing is claimed.
        val entry = ai.ciris.mobile.shared.models.drive.DriveEntry(
            cohort = "self", roomId = "me", attestationId = "a3", authorKeyId = "k", assertedAt = "2026-09-24T10:00:00Z", bytes = "here",
        )
        assertEquals(Fact.NotSent, fileReceipt(entry, emptyList()).dimensionValue)
    }
}
