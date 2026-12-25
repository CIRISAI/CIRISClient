package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.ceg.Dim
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.ui.screens.contactReceipt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What "Details" says in words, what it keeps for support, and what it says of a fact that did not come (CSD-006), drawn in English. */
class ReceiptSheetDrawnTest {

    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() { PersonNames.forgetAll(); FirstRunKit.disarm() }

    private data class Seen(val said: Map<String, String?>, val top: Map<String, Int>)

    private fun drawn(receipt: Receipt, title: String = "Ann"): Seen =
        FirstRunKit.Scene(420, 1600, 1f) { FirstRunKit.Themed { ReceiptSheet(receipt, title, onDismiss = {}) } }.use { s ->
            s.frames(60) // the sheet slides in
            Seen(FirstRunKit.registered.mapValues { it.value.text }, FirstRunKit.registered.mapValues { it.value.y })
        }

    private fun receipt(scope: Fact = Fact.NotSent, attester: Fact = Fact.NotSent, acts: List<ReceiptAct> = emptyList()) = Receipt(
        id = "r-1", subject = Fact.Wire("k-1"), attester = attester, scope = scope,
        dimension = Dim.consentKind, dimensionValue = Fact.Wire("consent:replication:v1"), rule = Fact.Wire("chat:"), acts = acts,
    )

    /** Communities and affiliations are two circles; species and biosphere have none and are said in words; an unknown word is shown as sent. */
    @Test
    fun whoCanSeeItNamesTheCircleThatWasSent() {
        val said = mapOf(
            "self" to "Just me", "family" to "Family", "community" to "Communities", "affiliations" to "Affiliations",
            "federation" to "Everyone", "species" to "Everyone (species)", "biosphere" to "All living things (biosphere)",
            "planet" to "planet",
        )
        assertEquals(said, said.keys.associateWith { drawn(receipt(scope = Fact.Wire(it))).said["receipt_scope"] })
    }

    /** A person's words above; every value as it came, whole, and under its own name, once and below. */
    @Test
    fun theFactsAreInWordsAndTheValuesStandForSupport() {
        PersonNames.learn(mapOf("k-1" to "Ann", "k-bob" to "Bob"))
        val r = receipt(scope = Fact.Wire("self"), attester = Fact.Wire("k-bob"), acts = listOf(ReceiptAct("Open chat", "btn_act")))
        val (said, top) = drawn(r)
        assertEquals("Ann", said[ReceiptTags.TITLE])
        assertFalse("receipt_subject" in said, "the title says whom it is about")
        assertEquals("Bob", said["receipt_attester"]); assertEquals("Consent", said["receipt_dimension"])
        assertEquals(
            "subject_key_ids: k-1\nattesting_key_id: k-bob\ncohort_scope: self\ndimension: consent:replication:v1\nconsent:scope: chat:", said[ReceiptTags.SUPPORT],
        )
        assertFalse(ReceiptTags.NOT_PROVIDED in said)
        val order = listOf(ReceiptTags.TITLE, "btn_act", "receipt_attester", "receipt_scope", "receipt_dimension", ReceiptTags.SUPPORT)
        assertEquals(order, order.sortedBy { top.getValue(it) }, "what one can do stands first, the raw values last: $top")
        assertEquals("Bob", drawn(r, title = "Hill").said["receipt_attester"]); assertEquals("Ann", drawn(r, title = "Hill").said["receipt_subject"])
    }

    // csd-case: CSD-006 row=ok
    /** A fact that didn't come has no line of its own, and is not kept quiet: it is named once, for whoever checks. */
    @Test
    fun whatDidNotComeIsNamedOnceForSupport() {
        val ours = FirstRunKit.english.getString("mobile.receipt_contact_local")
        fun contact(words: String) = drawn(
            contactReceipt(
                Contact(keyId = "k-ann", kind = "user"), attesterGloss = "p", openChatLabel = "Open chat", scopeNote = "note",
                onOpenChat = {}, edition = NodeEdition.EDITION_2, localDimension = words,
            ),
        ).said
        val seen = contact(ours)
        assertEquals(ours, seen["receipt_dimension"])
        for (tag in listOf("receipt_attester", "receipt_scope", "receipt_for_agent")) assertFalse(tag in seen, tag)
        assertEquals("Not provided: attesting_key_id, cohort_scope, dimension, consent:scope", seen[ReceiptTags.NOT_PROVIDED], "our own words are no value that was sent")
        assertFalse("receipt_dimension" in contact(""))
        assertTrue(seen.values.none { "This was not provided" in it.orEmpty() }, "$seen")
    }

    /** The one absence that is said where it is: nobody signed what has to be signed. */
    @Test
    fun aSignerThatHasToBeThereAndIsNotIsSaid() {
        val seen = drawn(receipt(attester = Fact.Missing)).said
        assertEquals("This is missing here, and it has to be there.", seen["receipt_attester"])
        assertTrue("attesting_key_id" in seen[ReceiptTags.NOT_PROVIDED].orEmpty())
    }
}
