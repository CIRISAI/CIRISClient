package ai.ciris.mobile.shared.models.federation

import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.viewmodels.AccordRead

/**
 * WHICH SENTENCE A READ'S RESULT MAY BE DRAWN WITH (CSD-003 §2.2, CSD-067).
 *
 * "None" and "not configured" are drawn only for a read the node ANSWERED. A read
 * that is still going, that failed, that the node refused, or that the node does
 * not serve is drawn as exactly that. Pure functions so every cell is tested.
 */
object AccordReadDraw {
    /** The family chip on the Constitutional card. */
    fun familyChipKey(familyPresent: Boolean, read: AccordRead, edition: NodeEdition): String = when {
        familyPresent -> "mobile.constitutional_family_live"
        read == AccordRead.ASKING -> "mobile.state_loading"
        read == AccordRead.FAILED || read == AccordRead.REFUSED || read == AccordRead.NOT_JUDGED ->
            "mobile.constitutional_family_unknown"
        read == AccordRead.NOT_ON_NODE -> "mobile.constitutional_family_not_on_node"
        // A bare 404 is an answer ("no family") only on the earlier mesh; elsewhere the route is not served.
        edition == NodeEdition.EDITION_1 -> "mobile.constitutional_family_not_configured"
        else -> "mobile.constitutional_family_not_on_node"
    }

    /**
     * The holders line when no roster is listed. On edition 2 the trust root seats the holders, so a device that lists
     * none says that nobody is seated; "registered" is what a holder was on the earlier mesh.
     */
    fun holdersLineKey(read: AccordRead, edition: NodeEdition): String = when (read) {
        AccordRead.ASKING -> "mobile.state_loading"
        AccordRead.FAILED -> "mobile.constitutional_holders_error"
        AccordRead.REFUSED -> "mobile.constitutional_holders_refused"
        AccordRead.NOT_ON_NODE -> "mobile.constitutional_holders_not_on_node"
        AccordRead.NOT_JUDGED -> "mobile.constitutional_holders_not_judged"
        AccordRead.ANSWERED ->
            if (edition == NodeEdition.EDITION_2) "mobile.constitutional_holders_none_seated"
            else "mobile.constitutional_holders_none"
    }

    /** The Accord screen's roster when the node listed nobody: the same two facts as [holdersLineKey]. */
    fun rosterEmptyKey(edition: NodeEdition): String =
        if (edition == NodeEdition.EDITION_2) "mobile.constitutional_holders_none_seated" else "mobile.accord_holders_empty"

    /**
     * The one sentence a section of the Accord screen draws instead of its list, or
     * null when the list (or its own "none") is drawn. [ANSWERED] and [ASKING] draw
     * no note here.
     */
    fun sectionNoteKey(read: AccordRead): String? = when (read) {
        AccordRead.FAILED, AccordRead.REFUSED -> "mobile.accord_section_error"
        AccordRead.NOT_ON_NODE -> "mobile.accord_section_not_on_node"
        AccordRead.NOT_JUDGED -> "mobile.accord_holders_not_judged"
        AccordRead.ASKING, AccordRead.ANSWERED -> null
    }

    /**
     * The history section's note where this app does not read the history: every node but the earlier mesh's. Never
     * "this device does not list this": a 0.7.7 node lists it (`accord:history`), and it is this app that does not.
     */
    fun historyNoteKey(edition: NodeEdition): String? =
        if (edition == NodeEdition.EDITION_1) null else "mobile.attestation_unavailable"

    /** The Accord screen's family section when no family is held. Null while asking. */
    fun familyAbsentKey(read: AccordRead, edition: NodeEdition): String? =
        sectionNoteKey(read) ?: if (read == AccordRead.ANSWERED) {
            if (edition == NodeEdition.EDITION_1) "mobile.accord_family_empty" else "mobile.accord_section_not_on_node"
        } else {
            null
        }
}
