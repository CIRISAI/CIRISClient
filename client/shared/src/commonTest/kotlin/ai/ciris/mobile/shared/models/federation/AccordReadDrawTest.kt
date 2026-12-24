package ai.ciris.mobile.shared.models.federation

import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.viewmodels.AccordRead
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** CSD-003 §2.2 / CSD-067: "none" and "not configured" are drawn only for a read the node answered. */
class AccordReadDrawTest {

    @Test
    fun theFamilyChipOnEveryReadAndEdition() {
        for (e in NodeEdition.entries) {
            assertEquals("mobile.constitutional_family_live", AccordReadDraw.familyChipKey(true, AccordRead.ANSWERED, e))
            assertEquals("mobile.state_loading", AccordReadDraw.familyChipKey(false, AccordRead.ASKING, e))
            assertEquals("mobile.constitutional_family_unknown", AccordReadDraw.familyChipKey(false, AccordRead.FAILED, e))
            assertEquals("mobile.constitutional_family_unknown", AccordReadDraw.familyChipKey(false, AccordRead.REFUSED, e))
            assertEquals("mobile.constitutional_family_not_on_node", AccordReadDraw.familyChipKey(false, AccordRead.NOT_ON_NODE, e))
        }
        assertEquals(
            "mobile.constitutional_family_not_configured",
            AccordReadDraw.familyChipKey(false, AccordRead.ANSWERED, NodeEdition.EDITION_1),
        )
        // A bare 404 on a v62 or unknown node is "not served", never "not configured".
        for (e in listOf(NodeEdition.EDITION_2, NodeEdition.UNKNOWN)) {
            assertEquals("mobile.constitutional_family_not_on_node", AccordReadDraw.familyChipKey(false, AccordRead.ANSWERED, e))
        }
    }

    @Test
    fun theHoldersLineIsNoneOnlyForAnAnsweredRead() {
        for (e in NodeEdition.entries) {
            val none = if (e == NodeEdition.EDITION_2) "mobile.constitutional_holders_none_seated" else "mobile.constitutional_holders_none"
            for (r in AccordRead.entries) {
                val key = AccordReadDraw.holdersLineKey(r, e)
                if (r == AccordRead.ANSWERED) assertEquals(none, key, "$e")
                else assertFalse(key.startsWith("mobile.constitutional_holders_none"), "$r $e: $key")
            }
            assertEquals("mobile.constitutional_holders_error", AccordReadDraw.holdersLineKey(AccordRead.FAILED, e))
            assertEquals("mobile.constitutional_holders_refused", AccordReadDraw.holdersLineKey(AccordRead.REFUSED, e))
            assertEquals("mobile.constitutional_holders_not_on_node", AccordReadDraw.holdersLineKey(AccordRead.NOT_ON_NODE, e))
            assertEquals("mobile.constitutional_holders_not_judged", AccordReadDraw.holdersLineKey(AccordRead.NOT_JUDGED, e))
        }
    }

    /** Edition 2's holders are seated by the trust root: neither page speaks of a registry there. */
    @Test
    fun nobodyIsSaidToBeUnregisteredWhereHoldersAreSeated() {
        for (key in listOf(
            AccordReadDraw.holdersLineKey(AccordRead.ANSWERED, NodeEdition.EDITION_2),
            AccordReadDraw.rosterEmptyKey(NodeEdition.EDITION_2),
        )) assertEquals("mobile.constitutional_holders_none_seated", key)
        assertEquals("mobile.accord_holders_empty", AccordReadDraw.rosterEmptyKey(NodeEdition.EDITION_1))
    }

    @Test
    fun theAccordSectionsDrawANoteOnlyForAReadThatIsNotAnAnswer() {
        assertNull(AccordReadDraw.sectionNoteKey(AccordRead.ASKING))
        assertNull(AccordReadDraw.sectionNoteKey(AccordRead.ANSWERED))
        assertEquals("mobile.accord_section_error", AccordReadDraw.sectionNoteKey(AccordRead.FAILED))
        assertEquals("mobile.accord_section_error", AccordReadDraw.sectionNoteKey(AccordRead.REFUSED))
        assertEquals("mobile.accord_section_not_on_node", AccordReadDraw.sectionNoteKey(AccordRead.NOT_ON_NODE))
        assertEquals("mobile.accord_holders_not_judged", AccordReadDraw.sectionNoteKey(AccordRead.NOT_JUDGED))
    }

    @Test
    fun theFamilySectionSaysNoneOnlyOnEditionOneWhenAnswered() {
        assertEquals("mobile.accord_family_empty", AccordReadDraw.familyAbsentKey(AccordRead.ANSWERED, NodeEdition.EDITION_1))
        for (e in listOf(NodeEdition.EDITION_2, NodeEdition.UNKNOWN)) {
            assertEquals("mobile.accord_section_not_on_node", AccordReadDraw.familyAbsentKey(AccordRead.ANSWERED, e))
        }
        for (e in NodeEdition.entries) {
            assertNull(AccordReadDraw.familyAbsentKey(AccordRead.ASKING, e))
            for (r in listOf(AccordRead.FAILED, AccordRead.REFUSED, AccordRead.NOT_ON_NODE)) {
                assertNotEquals("mobile.accord_family_empty", AccordReadDraw.familyAbsentKey(r, e), "$r $e")
            }
        }
    }

    /** A 0.7.7 node lists its history and this app does not read it: the note is about here, never that none is listed. */
    @Test
    fun theHistoryNoteNeverSaysTheDeviceListsNone() {
        assertEquals(null, AccordReadDraw.historyNoteKey(NodeEdition.EDITION_1))
        for (e in listOf(NodeEdition.EDITION_2, NodeEdition.UNKNOWN)) assertEquals("mobile.attestation_unavailable", AccordReadDraw.historyNoteKey(e))
    }
}
