package ai.ciris.mobile.shared.models.chat

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How a room's moderators stand on one item, a message or a room file
 * (`room_moderation::ModerationView`, server 0.5.243, CC 4.5.5). Absent from a
 * row nobody ever flagged. [flag] is null once the flag was cleared or
 * reversed, while the rest stays as history. With no standing flag (server
 * 0.7.7) [flagAttestationId] and [flaggedBy] are null too.
 */
@Serializable
data class RoomModeration(
    /** `infohazard` | `reported`, or null once cleared. */
    val flag: String? = null,
    /** What a reveal consents to: this row, or an earlier version of a message. */
    @SerialName("item_attestation_id")
    val itemAttestationId: String = "",
    @SerialName("flag_attestation_id")
    val flagAttestationId: String? = null,
    @SerialName("flagged_by")
    val flaggedBy: String? = null,
    /** Flagged and not revealed: the body or bytes are held back from THIS viewer. */
    val withheld: Boolean = false,
    /** This viewer consented to view it. */
    val revealed: Boolean = false,
    /** `filed` | `upheld` | `partial` | `reversed`, when the flag was appealed. */
    val reconsideration: String? = null,
    @SerialName("reconsideration_attestation_id")
    val reconsiderationAttestationId: String? = null,
    /** 0.7.7: why it is held: `flag` | `gated` | `removed` | `undecided`. Null on an older node ([heldWords]). */
    @SerialName("held_reason")
    val heldReason: String? = null,
    /** 0.7.7: the classes a choice to see it must cover. Ids, never drawn. */
    val classes: List<String> = emptyList(),
    /** 0.7.7: this viewer can choose to see it. Null on an older node, which is read as before ([canReveal]). */
    @SerialName("may_reveal")
    val mayReveal: Boolean? = null,
    /** 0.7.7: every flag that holds it now. Empty for a viewer who chose to see it: then only the room's list says who flagged it. */
    val flags: List<HoldingFlag> = emptyList(),
) {
    /** [key]'s own flag holds it: only whoever flagged can clear it. */
    fun heldBy(key: String?): Boolean = key != null && flags.any { it.flaggedBy == key }

    /** This viewer chose to see it, and can have it held again for themselves. */
    val shownByChoice: Boolean get() = revealed && !withheld
}

@Serializable
data class HoldingFlag(
    @SerialName("flag_attestation_id") val flagAttestationId: String = "",
    @SerialName("flagged_by") val flaggedBy: String = "",
    @SerialName("class") val contentClass: String = "",
)
