package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 0.6 contact rows and add answers (CIRISServer 33768fc7, `contacts_chat.rs`). */
class ContactV62Test {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun a_06_row_without_keys_is_not_a_lost_key() {
        val c = json.decodeFromString(Contact.serializer(), """
            {"contact":true,"dial_hints":1,"identity":"urn:p","key_id":"urn:p","kind":"user","node":"urn:n","recorded_at":"2026-12-02T08:59:51.982Z"}
        """.trimIndent())
        assertFalse(c.projectionMissing)
    }

    @Test
    fun a_05_row_without_keys_still_warns() {
        val c = json.decodeFromString(Contact.serializer(), """{"key_id":"urn:p","contact":true}""")
        assertTrue(c.projectionMissing)
    }

    @Test
    fun a_06_add_reads_as_added() {
        val a = json.decodeFromString(AddContactResponse.serializer(), """
            {"key_id":"urn:p","identity":"urn:p","kind":"user","nodes":[{"node":"urn:n","dial_hints":1}],"recorded_at":"2026-12-02T08:59:51.982Z","contact":true}
        """.trimIndent())
        assertTrue(a.readsAsAdded)
    }

    @Test
    fun a_05_readd_still_reads_as_already() {
        val a = json.decodeFromString(AddContactResponse.serializer(), """{"key_id":"urn:p","freshly_emitted":false}""")
        assertFalse(a.readsAsAdded)
    }
}
