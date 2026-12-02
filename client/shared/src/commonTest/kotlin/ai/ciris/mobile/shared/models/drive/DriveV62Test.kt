package ai.ciris.mobile.shared.models.drive

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The 0.6 drive and room-file shapes (CIRISServer `src/communities.rs` `file_json`, `read_drive`, `download_file`). */
class DriveV62Test {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun drive_rows_read_as_self_entries() {
        val d = json.decodeFromString(V62Drive.serializer(), """
            {"self_rooms":["room-self"],"files":[{"attestation_id":"ab12","community_id":"room-self","author":"urn:p",
             "name":"a.txt","format":"text/plain","size":5,"sha256":null,"digest":"sha256:00","status":"live",
             "unopened_reason":null,"asserted_at":"2026-12-02T00:00:00Z"}],"total":1}
        """.trimIndent())
        assertEquals(listOf("room-self"), d.selfRooms)
        val e = d.files.single().toEntry("self")
        assertEquals("room-self", e.roomId)
        assertEquals("a.txt", e.filename)
        assertEquals(ByteState.HERE, e.byteState)
    }

    @Test
    fun an_unopened_or_withdrawn_row_is_never_here() {
        val unopened = V62FileRow(attestationId = "x", unopenedReason = "key_not_held").toEntry("community")
        assertTrue(unopened.byteState != ByteState.HERE)
        assertEquals("key_not_held", unopened.detail)
        val withdrawn = V62FileRow(attestationId = "y", status = "withdrawn").toEntry("community")
        assertTrue(withdrawn.byteState != ByteState.HERE)
    }

    @Test
    fun bytes_carry_the_plaintext_digest_for_the_check() {
        val b = json.decodeFromString(V62FileBytes.serializer(), """
            {"attestation_id":"ab12","community_id":"r","name":"a.txt","format":"text/plain","size":5,
             "sha256":"2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824","data_base64":"aGVsbG8="}
        """.trimIndent())
        val opened = b.toOpened()
        assertEquals("aGVsbG8=", opened.bytesBase64)
        assertEquals(DigestCheck.SHA_256, opened.contentDigestAlg)
        val check = DigestCheck.of(opened, "hello".encodeToByteArray())
        assertTrue(check is DigestCheck.Verified, "got $check")
    }

    @Test
    fun a_write_is_a_row_on_the_node_never_only_on_this_device() {
        val w = json.decodeFromString(V62FileWritten.serializer(), """{"attestation_id":"ab","community_id":"r","size":20,"inline":false}""")
        val written = w.toWritten("community")
        assertTrue(written.crossed)
        assertTrue(written.excluded.isEmpty())
        assertEquals("r", written.room)
        assertEquals("blob", written.tier)
    }

    @Test
    fun notes_read_from_the_06_message_shape() {
        val n = json.decodeFromString(V62Notes.serializer(), """
            {"self_rooms":["group-self"],"notes":[{"asserted_at":"2026-12-02T07:57:03.589+00:00","attestation_id":"d2",
             "attestation_type":"scores","attested_key_id":"urn:p","attesting_key_id":"urn:p","author":"urn:p","body":"first note",
             "community_id":"group-self","status":"live","unopened_reason":null,"content_type":"text/plain"},
             {"attestation_id":"d3","author":"urn:p","body":null,"unopened_reason":"key_not_held"}],"total":2}
        """.trimIndent()).toListing()
        assertEquals("group-self", n.room)
        assertEquals(ByteState.HERE, n.notes[0].byteState)
        assertEquals("first note", n.notes[0].body)
        assertEquals("urn:p", n.notes[0].authorKeyId)
        assertTrue(n.notes[1].byteState != ByteState.HERE)
        assertEquals("key_not_held", n.notes[1].detail)
    }
}
