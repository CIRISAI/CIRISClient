package ai.ciris.mobile.shared.models.federation

import ai.ciris.mobile.shared.models.capability.NodeEdition

/**
 * WHAT THE ACCORD PAGE OFFERS WHILE IT DOESN'T KNOW THE DEVICE'S EDITION (CSD-067, CSD-003).
 *
 * A drill and a halt have a body of their own on each edition: 0.5.x takes the invocation
 * id and the holder's key, a later server the token label and the holder's `identity_ref`
 * (`POST /v1/accord/drill` and `/halt`). A device that has not said its edition is asked
 * for neither, because one of the two bodies would be the wrong one.
 */
object AccordEditionGate {
    /** Whether `[+ New]` offers a drill and a halt on a node of [edition]. */
    fun offersDrillAndHalt(edition: NodeEdition): Boolean = edition != NodeEdition.UNKNOWN

    /** The note under the head of the page, or null when none is due. */
    fun noteKey(edition: NodeEdition): String? = when (edition) {
        NodeEdition.EDITION_1 -> null
        NodeEdition.EDITION_2 -> "mobile.accord_edition2_offline_ceremony"
        NodeEdition.UNKNOWN -> "mobile.accord_edition_unknown"
    }
}
