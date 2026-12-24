package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.ceg.Dim
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.ui.screens.contactReceipt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the receipt says of each fact, and of what the device did not send (CSD-006), drawn in English. */
class ReceiptSheetDrawnTest {

    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    /** The words each row of the sheet carries. */
    private fun drawn(receipt: Receipt): Map<String, String?> =
        FirstRunKit.Scene(420, 1400, 1f) { FirstRunKit.Themed { ReceiptSheet(receipt, onDismiss = {}) } }.use { s ->
            s.frames(60) // the sheet slides in
            FirstRunKit.registered.mapValues { it.value.text }
        }

    private fun receipt(scope: Fact = Fact.NotSent, notes: List<ReceiptNote>? = null) = Receipt(
        id = "r-1", subject = Fact.Wire("k-1"), attester = Fact.NotSent, scope = scope,
        dimension = Dim.consentKind, dimensionValue = Fact.NotSent, rule = Fact.NotSent, notes = notes,
    )

    @Test
    fun notesTheDeviceDidNotSendAreNotNoNotes() {
        assertEquals("This was not provided.", drawn(receipt())["receipt_notes"])
        assertEquals("Nobody has left a note.", drawn(receipt(notes = emptyList()))["receipt_notes"])
        assertEquals("Ann: met her in person", drawn(receipt(notes = listOf(ReceiptNote("Ann", "met her in person"))))["receipt_notes"])
    }

    /** Communities and affiliations are two circles; species and biosphere have none and are said in words; an unknown word is shown as sent. */
    @Test
    fun whoCanSeeItNamesTheCircleThatWasSent() {
        val said = mapOf(
            "self" to "Just me", "family" to "Family", "community" to "Communities", "affiliations" to "Affiliations",
            "federation" to "Everyone", "species" to "Everyone (species)", "biosphere" to "All living things (biosphere)",
            "planet" to "planet",
        )
        assertEquals(said, said.keys.associateWith { drawn(receipt(scope = Fact.Wire(it)))["receipt_scope"] })
    }

    // csd-case: CSD-006 row=ok
    @Test
    fun aContactsReceiptSaysWhatWasNotSentAndPutsOurOwnWordsUnderThat() {
        val ours = FirstRunKit.english.getString("mobile.receipt_contact_local")
        val seen = drawn(
            contactReceipt(
                Contact(keyId = "k-ann", kind = "user"), attesterGloss = "p", openChatLabel = "Open chat", scopeNote = "note",
                onOpenChat = {}, edition = NodeEdition.EDITION_2, localDimension = ours,
            ),
        )
        assertEquals("k-ann", seen["receipt_subject"])
        assertEquals("This was not provided. $ours", seen["receipt_dimension"])
        for (tag in listOf("receipt_attester", "receipt_scope", "receipt_rule", "receipt_holders", "receipt_notes")) {
            assertEquals("This was not provided.", seen[tag], tag)
        }
        assertEquals(false, "receipt_for_agent" in seen, "a row without a grant names no AI assistant")
    }
}
