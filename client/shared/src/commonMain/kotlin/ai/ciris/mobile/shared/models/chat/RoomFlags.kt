package ai.ciris.mobile.shared.models.chat

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `GET /v1/chat/{id}/flags` (server 0.7.9, `src/room_moderation.rs`; CSD-153): every flagged item of a room. */
@Serializable
data class RoomFlags(val items: List<FlaggedItem> = emptyList())

@Serializable
data class FlaggedItem(
    @SerialName("community_id") val communityId: String = "",
    @SerialName("item_attestation_id") val itemAttestationId: String,
    val flags: List<ItemFlag> = emptyList(),
) {
    /** It is held back for the room: a moderator's flag stands. */
    val held: Boolean get() = flags.any { it.stands && it.byModerator }

    /** [key]'s own flag stands: only whoever flagged can clear it. */
    fun clearedBy(key: String?): Boolean = key != null && flags.any { it.stands && it.flaggedBy == key }
}

@Serializable
data class ItemFlag(
    @SerialName("flag_attestation_id") val flagAttestationId: String = "",
    @SerialName("class") val contentClass: String = "",
    /** The key that signed it: a key of this room alone, in a private one. */
    @SerialName("flagged_by") val flaggedBy: String = "",
    /** Who signed it moderated the room then. A flag by anybody else is on record and holds nothing. */
    @SerialName("by_moderator") val byModerator: Boolean = false,
    val cleared: Boolean = false,
    /** 0 where the device doesn't hold the flag's own row. */
    @SerialName("asserted_at_ms") val assertedAtMs: Long = 0,
) {
    val stands: Boolean get() = !cleared
}
