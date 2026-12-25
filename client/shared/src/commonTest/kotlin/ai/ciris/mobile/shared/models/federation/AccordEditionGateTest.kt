package ai.ciris.mobile.shared.models.federation

import ai.ciris.mobile.shared.models.capability.NodeEdition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-067 §2.5: a drill and a halt are offered once the device has said its edition, because their bodies differ by it. */
class AccordEditionGateTest {

    @Test
    fun aDrillAndAHaltWaitForTheEditionAndForNothingElse() {
        assertTrue(AccordEditionGate.offersDrillAndHalt(NodeEdition.EDITION_1))
        assertTrue(AccordEditionGate.offersDrillAndHalt(NodeEdition.EDITION_2))
        assertFalse(AccordEditionGate.offersDrillAndHalt(NodeEdition.UNKNOWN))
    }

    @Test
    fun theNoteSaysWhichOfTheTwoItIs() {
        assertNull(AccordEditionGate.noteKey(NodeEdition.EDITION_1))
        assertEquals("mobile.accord_edition2_offline_ceremony", AccordEditionGate.noteKey(NodeEdition.EDITION_2))
        assertEquals("mobile.accord_edition_unknown", AccordEditionGate.noteKey(NodeEdition.UNKNOWN))
    }
}
