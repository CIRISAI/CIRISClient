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

    /** Server 0.7.8: a text that did not come with its row is asked for again. That is "on another device", not "can't be opened". */
    @Test
    fun a_text_still_on_its_way_is_on_another_device() {
        val file = V62FileRow(attestationId = "x", unopenedReason = "not_fetched").toEntry("community")
        assertEquals(ByteState.NOT_FETCHED, file.byteState)
        assertTrue(file.nameUnread)
        val note = V62NoteRow(attestationId = "n", author = "urn:p", unopenedReason = "not_fetched").toNote()
        assertEquals(ByteState.NOT_FETCHED, note.byteState)
        assertEquals(ByteState.UNOPENED, V62NoteRow(attestationId = "n", unopenedReason = "open_failed").toNote().byteState)
    }

    /** Sign-off 2026-12-05 (F5): a row the node couldn't open was drawn "Untitled". Its name is unread, not absent. */
    @Test
    fun an_unopened_row_has_an_unread_name_not_a_missing_one() {
        val wire = json.decodeFromString(V62FileRow.serializer(), """
            {"attestation_id":"x","community_id":"r","name":null,"format":null,"status":"live","unopened_reason":"malformed_body"}
        """.trimIndent()).toEntry("community")
        assertTrue(wire.nameUnread)
        assertTrue(wire.filename == null)
        // An opened row with no name really is untitled; a withdrawn one is not unread either.
        assertTrue(!V62FileRow(attestationId = "y").toEntry("community").nameUnread)
        assertTrue(!V62FileRow(attestationId = "z", status = "withdrawn").toEntry("community").nameUnread)
        // A row whose name came on the wire shows that name.
        assertTrue(!V62FileRow(attestationId = "w", name = "a.txt", unopenedReason = "key_not_held").toEntry("community").nameUnread)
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

    /**
     * CSD-006, CIRISClient#605 item 3: the note's receipt draws the scope and dimension the node SENT. v0.7.5's
     * `message_json` sends `cohort_scope: community` for the self room; the receipt drew `self`, a scope never sent.
     */
    @Test
    fun a_notes_receipt_draws_the_scope_and_dimension_the_node_sent() {
        val notes = json.decodeFromString(V62Notes.serializer(), """
            {"self_rooms":["group-self"],"notes":[
             {"attestation_id":"d2","author":"urn:p","body":"mine","status":"live","cohort_scope":"community","dimension":"chat:message:v1"},
             {"attestation_id":"d3","author":"urn:p","body":"an older node","status":"live"}],"total":2}
        """.trimIndent()).toListing().notes
        val sent = ai.ciris.mobile.shared.ui.screens.files.noteReceipt(notes[0], emptyList())
        assertEquals(ai.ciris.mobile.shared.ui.primitives.Fact.Wire("community"), sent.scope)
        assertEquals(ai.ciris.mobile.shared.ui.primitives.Fact.Wire("chat:message:v1"), sent.dimensionValue)
        val unsent = ai.ciris.mobile.shared.ui.screens.files.noteReceipt(notes[1], emptyList())
        assertEquals(ai.ciris.mobile.shared.ui.primitives.Fact.NotSent, unsent.scope, "no scope sent is not sent, never `self`")
        assertEquals(ai.ciris.mobile.shared.ui.primitives.Fact.NotSent, unsent.dimensionValue)
    }

    /** CSD-008: Edit and Delete are offered from the row's `viewer_ops`, never from who the client thinks wrote it. */
    // csd-case: CSD-008 notes=ok
    @Test
    fun a_notes_viewer_ops_say_whether_it_can_be_edited_or_deleted() {
        val n = json.decodeFromString(V62Notes.serializer(), """
            {"self_rooms":["group-self"],"notes":[
             {"attestation_id":"d2","author":"urn:p","body":"mine","status":"live","mine":true,"viewer_ops":["supersede","withdraw","recant"]},
             {"attestation_id":"d3","author":"urn:q","body":"not mine","status":"live","mine":false,"viewer_ops":[]},
             {"attestation_id":"d4","author":"urn:p","body":"an older node","status":"live"}],"total":3}
        """.trimIndent()).toListing().notes
        assertTrue(n[0].canEdit && n[0].canDelete)
        assertTrue(!n[1].canEdit && !n[1].canDelete)
        assertTrue(!n[2].canEdit && !n[2].canDelete, "no viewer_ops on the wire is no permission, never a guess")
    }

    /** CSD-007: `GET /v1/files/{id}/meta` is a row of the listing without its bytes; the receipt reads these members. */
    // csd-case: CSD-007 meta=ok
    @Test
    fun a_meta_row_reads_as_the_receipts_details() {
        val d = json.decodeFromString(V62FileRow.serializer(), """
            {"attestation_id":"ab12","community_id":"room-self","author":"urn:p","name":"a.txt","format":"text/plain","size":5,
             "sha256":"2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824","digest":"sha256:00","status":"live",
             "unopened_reason":null,"asserted_at":"2026-12-02T00:00:00Z"}
        """.trimIndent()).toDetails()
        assertEquals(5L, d.size)
        assertEquals("text/plain", d.format)
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", d.sha256)
        assertEquals("2026-12-02T00:00:00Z", d.assertedAt)
        assertTrue(d.live)
        // A file withdrawn since the list was read says so, and a member the node left out stays absent.
        val gone = V62FileRow(attestationId = "y", status = "withdrawn").toDetails()
        assertTrue(!gone.live)
        assertEquals(null, gone.size)
        assertEquals(null, gone.sha256)
    }

    /**
     * CSD-007 §3.1: "This file may not open on other devices yet." is drawn exactly when the
     * row says `bytes_in_row: false` AND the policy names `files_cross_devices_max_bytes`.
     */
    private fun policy(member: String) = MediaPolicy.fromWire(
        json.parseToJsonElement("""{"policy_version":1,"tier_a":{}$member}""") as kotlinx.serialization.json.JsonObject,
    )
    private fun row(member: String) = json.decodeFromString(
        V62FileRow.serializer(), """{"attestation_id":"x","status":"live"$member}""",
    ).toEntry("community")

    @Test
    fun a_row_whose_bytes_are_not_in_it_under_a_policy_with_a_limit_draws_the_line() {
        val limited = policy(""","files_cross_devices_max_bytes":1048576""")
        assertEquals(1_048_576L, limited.filesCrossDevicesMaxBytes)
        assertTrue(mayNotOpenOnOtherDevices(row(""","bytes_in_row":false""").bytesInRow, limited))
        // The same through the built-in table narrowed by the node's, which is what the screen holds.
        assertTrue(mayNotOpenOnOtherDevices(false, MediaPolicy.RECOMMENDED.narrowedBy(limited)))
        // And on the write's answer and the meta row.
        val written = json.decodeFromString(V62FileWritten.serializer(), """{"attestation_id":"x","bytes_in_row":false}""").toWritten("community")
        assertTrue(mayNotOpenOnOtherDevices(written.bytesInRow, limited))
        val meta = json.decodeFromString(V62FileRow.serializer(), """{"attestation_id":"x","bytes_in_row":false}""").toDetails()
        assertTrue(mayNotOpenOnOtherDevices(meta.bytesInRow, limited))
    }

    @Test
    fun a_row_whose_bytes_travel_with_it_draws_nothing() {
        val limited = policy(""","files_cross_devices_max_bytes":1048576""")
        assertTrue(!mayNotOpenOnOtherDevices(row(""","bytes_in_row":true""").bytesInRow, limited))
    }

    @Test
    fun an_absent_member_or_a_null_limit_draws_nothing() {
        val limited = policy(""","files_cross_devices_max_bytes":1048576""")
        // The row does not say: an older node.
        assertEquals(null, row("").bytesInRow)
        assertTrue(!mayNotOpenOnOtherDevices(row("").bytesInRow, limited))
        // The policy does not say, or says null (larger files cross now).
        assertEquals(null, policy("").filesCrossDevicesMaxBytes)
        assertEquals(null, policy(""","files_cross_devices_max_bytes":null""").filesCrossDevicesMaxBytes)
        assertTrue(!mayNotOpenOnOtherDevices(false, policy("")))
        assertTrue(!mayNotOpenOnOtherDevices(false, policy(""","files_cross_devices_max_bytes":null""")))
        // The compiled-in table names no limit of its own.
        assertTrue(!mayNotOpenOnOtherDevices(false, MediaPolicy.RECOMMENDED))
    }
}
