package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.RemoveContactResponse
import ai.ciris.mobile.shared.models.federation.mergeContactsByKey
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-005 on a 0.6 node (edition 2): a removal signs nothing, and a person is one row. */
class ContactsEdition2Test {
    private val json = Json { ignoreUnknownKeys = true }
    private val person = "urn:ciris:ckt:sha-256:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"

    @Test
    fun aV06RemovalIsNeverReadAsAWithdrawnConsent() {
        val resp = json.decodeFromString(RemoveContactResponse.serializer(), """{"key_id":"$person","removed":["n1","n2"]}""")
        // Without the edition, the `removed` member alone says it.
        val r = contactRemovalOf(resp)
        assertIs<ContactRemoval.RemovedFromList>(r)
        assertEquals(2, r.nodes)
        // And the same on edition 2 whatever the members default to.
        assertIs<ContactRemoval.RemovedFromList>(contactRemovalOf(RemoveContactResponse(person), NodeEdition.EDITION_2))
    }

    @Test
    fun edition1RemovalIsUnchanged() {
        assertIs<ContactRemoval.Removed>(contactRemovalOf(RemoveContactResponse(person), NodeEdition.EDITION_1))
        assertIs<ContactRemoval.Removed>(contactRemovalOf(RemoveContactResponse(person)))
        assertIs<ContactRemoval.StillActive>(contactRemovalOf(RemoveContactResponse(person, contact = true), NodeEdition.EDITION_1))
    }

    @Test
    fun aPersonNamedByTwoNodesIsOneRowAndNothingIsDropped() {
        val wire = """{"contacts":[
            {"key_id":"$person","node":"nodeA","identity":"$person","kind":"user","dial_hints":2,"recorded_at":"2026-12-01T00:00:00.000Z","contact":true},
            {"key_id":"$person","node":"nodeB","identity":"$person","kind":"node","dial_hints":1,"recorded_at":"2026-12-02T00:00:00.000Z","contact":true},
            {"key_id":"other","node":"other","kind":"node","dial_hints":1,"contact":true}],"total":3}"""
        val resp = json.decodeFromString(ContactListResponse.serializer(), wire)
        val rows = mergeContactsByKey(resp.contacts)
        assertEquals(2, rows.size)
        assertEquals(rows.map { it.keyId }.toSet().size, rows.size)
        val p = rows.first { it.keyId == person }
        assertEquals(listOf("nodeA", "nodeB"), p.nodes)
        // The records disagree on kind and time: both values are kept.
        assertEquals(listOf("user", "node"), p.kinds)
        assertEquals(2, p.recordedAts.size)
        // A kind present on the wire is still not a missing projection.
        assertTrue(!p.projectionMissing)
    }

    @Test
    fun aListWithNoRepeatedKeyComesBackUnchanged() {
        val rows = listOf(Contact("a"), Contact("b"))
        assertEquals(rows, mergeContactsByKey(rows))
        assertNull(mergeContactsByKey(rows).first().node)
    }

    @Test
    fun aRemovalSaysHowFarItReachedAsTheNodeAnsweredIt() {
        fun words(more: String) = (contactRemovalOf(
            kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(RemoveContactResponse.serializer(), """{"key_id":"k","removed":["n1"]$more}"""),
            NodeEdition.EDITION_2,
        ) as ContactRemoval.RemovedFromList).wordsKey()
        assertEquals("mobile.contacts_removed_local", words(""), "up to 0.7.6: nothing signed, nothing sent")
        assertEquals("mobile.contacts_removed_everywhere", words(""","rows_withdrawn":2,"withdrawal_signed_by":["person_key"],"withdrawn_everywhere":true,"withdrawal_not_signed_reason":null"""))
        assertEquals("mobile.contacts_removed_here_only", words(""","rows_withdrawn":0,"withdrawal_signed_by":[],"withdrawn_everywhere":false,"withdrawal_not_signed_reason":"no key here""""))
        assertEquals("mobile.contacts_removed_local", words(""","rows_withdrawn":0,"withdrawal_signed_by":[],"withdrawn_everywhere":true"""), "a row that names no person: nothing ended anywhere else")
    }
}
