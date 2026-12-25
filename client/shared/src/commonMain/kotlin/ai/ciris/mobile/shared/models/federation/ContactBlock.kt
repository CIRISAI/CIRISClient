package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What a block came to (`block` in the answer of `PUT /v1/federation/peers/{key_id}/trust`, server 0.7.9,
 * `src/peer_block.rs`; CSD-152). Every member is optional: an answer without one says nothing of it.
 */
@Serializable
data class BlockAnswer(
    /** Whether this device refuses the person now. */
    val refused: Boolean? = null,
    /** The rooms with only the two in them, which this device has left. */
    @SerialName("left_rooms") val leftRooms: List<String> = emptyList(),
    /** Rooms with only the two in them that could not be left. NOT the larger ones: those are [stillTogether]. */
    @SerialName("rooms_not_left") val roomsNotLeft: List<RoomNotLeft> = emptyList(),
    /**
     * The larger rooms both are still in. One can be missing (somebody this device can't tell), none is wrong. Null on a
     * server that does not send it: then the rooms' own rows are asked ([sharedWith]).
     */
    @SerialName("still_together") val stillTogether: List<String>? = null,
    /** Invitations from the person that were here before the block. They stay in the list, and can be declined there. */
    @SerialName("held_invitations") val heldInvitations: List<HeldInvitation> = emptyList(),
)

/** `GET /v1/self/blocked`: everybody this device refuses, and no one else (server 0.7.9). An answer without the list is no answer. */
@Serializable
data class BlockedPeople(val blocked: List<BlockedPerson>)

@Serializable
data class BlockedPerson(
    @SerialName("key_id") val keyId: String,
    @SerialName("display_name") val displayName: String? = null,
    /** When the block was made: a time of the server's, in words or in milliseconds. Read [sinceWhen]. */
    val since: kotlinx.serialization.json.JsonPrimitive? = null,
) {
    /** Null where it can't be read: then the row says nothing of a time. */
    fun sinceWhen(): kotlinx.datetime.Instant? = since?.content?.let { said ->
        runCatching { said.toLongOrNull()?.let(kotlinx.datetime.Instant::fromEpochMilliseconds) ?: kotlinx.datetime.Instant.parse(said) }.getOrNull()
    }
}

@Serializable
data class RoomNotLeft(
    /** Null where the list of rooms itself could not be read. */
    @SerialName("community_id") val communityId: String? = null,
    @SerialName("reason_id") val reasonId: String? = null,
)

@Serializable
data class HeldInvitation(@SerialName("proposal_id") val proposalId: String = "")

/** The larger rooms the viewer and [person] are both in, as far as the rows name their members. */
fun List<CommunityRoom>.sharedWith(person: String): List<CommunityRoom> =
    filter { r -> !r.isPair && r.peopleCount > 2 && r.members.any { it.isMe != true && (it.person ?: it.keyId) == person } }

/** What this person calls the room, else its name; null for a row that has none. */
fun CommunityRoom.calledHere(): String? = listOf(label, servedName, name).firstOrNull { !it.isNullOrBlank() }
