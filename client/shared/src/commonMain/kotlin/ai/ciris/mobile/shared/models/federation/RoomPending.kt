package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One held widening or removal of a room, from `GET /v1/chat/{room}/pending` (0.6; CSD-106 R7).
 * [voices] are the KEYS that have voiced; the node sends no count the rule needs, so none is drawn.
 */
@Serializable
data class RoomPendingRow(
    val row: String = "",
    /** `widening` (a seat) or `removal`. */
    val leaf: String = "",
    /** The key the change names; nullable. In a private room it is the person's room key. */
    val member: String? = null,
    val voices: List<String> = emptyList(),
    val voiced: Boolean = false,
    /** True when this person has not voiced it and is not its subject. */
    @SerialName("may_voice") val mayVoice: Boolean = false,
) {
    val isWidening: Boolean get() = leaf == LEAF_WIDENING
    val isRemoval: Boolean get() = leaf == LEAF_REMOVAL

    companion object {
        const val LEAF_WIDENING = "widening"
        const val LEAF_REMOVAL = "removal"
    }
}

@Serializable
data class RoomPendingList(
    @SerialName("community_id") val communityId: String = "",
    val pending: List<RoomPendingRow> = emptyList(),
    @SerialName("waiting_on_you") val waitingOnYou: Int? = null,
)

/** `POST /v1/chat/{room}/pending/{row}/voice` → 200 (CSD-106 R8). `concluded` true seats (or removes) the person. */
@Serializable
data class RoomVoiced(
    @SerialName("community_id") val communityId: String = "",
    @SerialName("attestation_id") val attestationId: String = "",
    val leaf: String = "",
    val concluded: Boolean = false,
    val voices: List<String> = emptyList(),
)
