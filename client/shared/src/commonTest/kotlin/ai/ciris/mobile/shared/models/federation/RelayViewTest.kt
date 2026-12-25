package ai.ciris.mobile.shared.models.federation

import ai.ciris.mobile.shared.models.capability.NodeEdition
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RelayViewTest {
    @Test
    fun viewIsOfferedOnEditionOneAtTheRelayVersion() {
        assertTrue(offersViewNode(NodeEdition.EDITION_1, "0.5.245"))
    }

    @Test
    fun viewIsNotOfferedBeforeTheRelayVersion() {
        assertFalse(offersViewNode(NodeEdition.EDITION_1, "0.5.244"))
        assertFalse(offersViewNode(NodeEdition.EDITION_1, null))
    }

    @Test
    fun viewIsNotOfferedOnEditionTwoOrAnUnknownEditionWhateverTheVersion() {
        assertFalse(offersViewNode(NodeEdition.EDITION_2, "0.6.0"))
        assertFalse(offersViewNode(NodeEdition.EDITION_2, "0.5.300"))
        assertFalse(offersViewNode(NodeEdition.UNKNOWN, "0.5.300"))
    }
}
