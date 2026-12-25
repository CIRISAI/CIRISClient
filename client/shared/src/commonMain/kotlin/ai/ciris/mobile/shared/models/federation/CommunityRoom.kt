package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * **A community room, as the node's fold sees it** — one row of
 * `GET /v1/communities`, or the body of `GET /v1/communities/{id}`
 * (CIRISServer `src/communities.rs::room_json`, 0.5.216; CSD-102).
 *
 * `members` is the EFFECTIVE roster (record ∪ widenings − revocations), never
 * the record's own list, so a removed member is already gone and a widened one
 * is already here. [moderators], [widenings] and [revocations] are sent only by
 * the single-room read (`detail = true`); on a list row they are absent, which
 * is why they are nullable rather than defaulted to empty — an empty list
 * would say "no moderators", which the list row never claimed.
 */
@Serializable
data class CommunityRoom(
    @SerialName("community_id")
    val communityId: String,
    val name: String = "",
    /**
     * Server 0.6.7 (CIRISServer#964): the name to show for this room: the
     * owner's own label, else in a two-person chat the other person's name,
     * else [name]. Null or absent on 0.6.6.
     */
    @SerialName("display_name")
    val servedName: String? = null,
    /** Server 0.6.7: the reader's OWN label for this room (`PUT /v1/communities/{community_id}/name`); null when none. */
    val label: String? = null,
    /**
     * The row carries a `label` member at all (null counts): the node takes a label for this room (0.6.7+).
     * Read off the row, never off a version string; set by the read ([servedMember]), not a wire member.
     */
    @kotlinx.serialization.Transient
    val labelServed: Boolean = false,
    /** `pair` (a two-person chat whose id is derived from the pair) or `room`. */
    val kind: String = KIND_ROOM,
    /** `community` or `affiliations` — the audience tier on the signed record. */
    val tier: String = TIER_COMMUNITY,
    @SerialName("cohort_scope")
    val cohortScope: String? = null,
    /** `geographic` for a local room. No node sends it yet (CIRISServer#852). */
    @SerialName("cohort_subkind")
    val cohortSubkind: String? = null,
    /** `founder_only`, `unanimous`, `majority` or `quorum:M/N`. */
    @SerialName("consensus_protocol")
    val consensusProtocol: String = "",
    @SerialName("founded_at")
    val foundedAt: String? = null,
    @SerialName("member_count")
    val memberCount: Int = 0,
    /** The caller's own role, or null when the caller is not on the roster (never, on a served row). */
    @SerialName("my_role")
    val myRole: String? = null,
    /** 0.6 only: the viewer's own key in this room (a room key in a private room). Null on 0.5. */
    @SerialName("my_key_id")
    val myKeyId: String? = null,
    /**
     * How many people the node lets this room hold, when it says (CIRISServer
     * 0.5.246: 2). Null on a node that sends none, which is not a claim that
     * there is no limit.
     */
    @SerialName("max_people")
    val maxPeople: Int? = null,
    /**
     * The room's live call, when the node lists one (CIRISServer 0.7.1 `call_summary`):
     * null when there is none, and absent on a node that does not say.
     */
    val call: RoomCall? = null,
    val members: List<CommunityRoomMember> = emptyList(),
    /** role → key ids, the same roster grouped. */
    val roles: Map<String, List<String>> = emptyMap(),
    /** Appointed `moderate` duty holders (founder-rooted `delegates_to`). Single-room read only. */
    val moderators: List<String>? = null,
    /**
     * False when the node could not read the moderator chain — CIRISServer#688
     * asks for exactly this, because `room_json` today fills [moderators] with
     * `unwrap_or_default()` and an unreadable chain arrives as `[]`. Null when
     * the node does not send it (every node today), which is not a claim either way.
     */
    /**
     * 0.6: `{duty: [key_id]}` on every room row. The holders of the `moderate`
     * duty are the moderators there; [moderators] is a 0.5 member. Null when the node sends none.
     */
    @SerialName("duty_holders")
    val dutyHolders: Map<String, List<String>>? = null,
    /** 0.6: false for a public room, which has no call (CSD-134). Null on a node that does not say. */
    @SerialName("private")
    val isPrivate: Boolean? = null,
    /** 0.6: true for a two-person chat room, whose roster is fixed. */
    @SerialName("is_pair_room")
    val isPairRoom: Boolean = false,
    /** 0.6: on a pair room, the contact's key id. */
    @SerialName("chat_with")
    val chatWith: String? = null,
    /**
     * As [InboxInvite.inviterProven], on a room that came from such an invitation: absent is true, null and false are
     * "not proven". The node sends no `chat_with` and `is_pair_room: false` for such a room until it is proven, and then
     * the same room is that contact's chat; this member is read as well, so a claim is never taken for the contact.
     */
    @SerialName("inviter_proven")
    val inviterProven: Boolean? = true,
    /**
     * Left over from an attempt to start a chat that never came to anything (from CIRISServer 0.7.7;
     * CIRISClient#646). The app offers to remove it, and never does so by itself. It is nobody's chat and no group.
     */
    @SerialName("unfinished_chat")
    val unfinishedChat: Boolean = false,
    /**
     * The room the device keeps this person's own notes in (server 0.7.9): nobody's group. Null on a server that doesn't
     * say; there the notes' own answer names it.
     */
    @SerialName("is_notes_room")
    val isNotesRoom: Boolean? = null,
    /** 0.6: what a removal needs here, as the node counted it. Null on a node that sends none. */
    val removal: CommunityRemoval? = null,
    @SerialName("moderators_readable")
    val moderatorsReadable: Boolean? = null,
    /** How many widening rows the room has. Single-room read only. */
    val widenings: Int? = null,
    /** How many revocation rows the room has. Single-room read only. */
    val revocations: Int? = null,
) {
    /** 0.6: the node says it (`is_pair_room`); 0.5 says it as `kind: pair`. Never guessed from an id. */
    val isPair: Boolean get() = isPairRoom || kind == KIND_PAIR

    /**
     * How many people the node counts in this room: `member_count`, or the members it listed
     * where it sent no count. Zero is "the node did not say", never "nobody".
     */
    val peopleCount: Int get() = maxOf(memberCount, members.size)

    /**
     * **A chat between two people, which is not a community** (CSD-110 section 2.0). True when the
     * node calls the room a pair ([isPair]), or when it counts exactly two people in it. Both are
     * what the node said about the room; the room's name is never read ("chat" and "self" are names
     * the node founds rooms under, and a person can choose either).
     *
     * The count is asked as well as the marker because the marker is one device's own record: every
     * row of a 0.6 list says `kind: room` and `tier: community`, and a node that follows a chat it did
     * not open serves it with `is_pair_room: false` (CIRISClient#414, #423).
     *
     * A room of three or more is a community. A room of one is not a chat of two, so it stays where
     * it was: the node gives nothing that tells the room it founded for notes to self from a
     * community somebody founded and nobody has joined yet (CSD-102 section 3.1).
     */
    val isTwoPersonChat: Boolean get() = isPair || peopleCount == TWO_PEOPLE

    companion object {
        const val KIND_PAIR = "pair"
        const val KIND_ROOM = "room"
        const val TIER_COMMUNITY = "community"
        const val TIER_AFFILIATIONS = "affiliations"
        const val SUBKIND_GEOGRAPHIC = "geographic"
        /** The count that makes a room a chat between two people ([isTwoPersonChat]). */
        const val TWO_PEOPLE = 2
    }
}

/** One member of the effective roster: `member_json` in `src/communities.rs`. */
@Serializable
data class CommunityRoomMember(
    @SerialName("key_id")
    val keyId: String,
    /** `founder`, `member`, or an operator-defined word. `member` is the absence of a role. */
    val role: String = "member",
    @SerialName("joined_at")
    val joinedAt: String? = null,
    /**
     * 0.6: the person behind this key, present only where the answering node knows it: always in a public
     * room (the key IS the person), for the reader's own entry, and for a private room's other member only
     * when the node opened that member's binding (CIRISServer e06b8e71 `room_json`). Null otherwise.
     */
    val person: String? = null,
    /** Server 0.6.7: this member's name, present when [person] is. */
    @SerialName("display_name")
    val servedName: String? = null,
    /** 0.6: this entry is the reader. */
    @SerialName("is_me")
    val isMe: Boolean = false,
) {
    /** The key a contact would be listed under: the person when the node said who it is, else the room key. */
    val contactKey: String get() = person ?: keyId
}

/** Every row says whether it is the notes' room, so the notes needn't be asked for it. */
fun List<CommunityRoom>.sayWhichIsNotes(): Boolean = isNotEmpty() && all { it.isNotesRoom != null }

/** `GET /v1/communities` — `{communities, total, resume}`. */
/** The room called by the node's served name where it sent one (a pair room's stays the other person's). */
fun CommunityRoom.withServedName(): CommunityRoom = if (inviterProven != true) {
    // Who it is with is a claim nobody proved: the room keeps no name and no person that came with the claim.
    copy(chatWith = null, servedName = null, name = "", members = members.map { it.copy(person = null, servedName = null) })
} else servedName?.takeIf { it.isNotBlank() && !it.startsWith("urn:") }?.let { copy(name = it) } ?: this

/** The names a room's member entries carry, by person and by room key. */
fun CommunityRoom.memberNames(): Map<String, String> = buildMap {
    for (m in members) {
        val n = m.servedName?.takeIf { it.isNotBlank() && !it.startsWith("urn:") } ?: continue
        put(m.keyId, n)
        m.person?.takeIf { it.isNotBlank() }?.let { put(it, n) }
    }
}

/**
 * A room's live call as `GET /v1/communities` lists it (CIRISServer 0.7.1). [people] is
 * null on 0.7.1, which does not count them. [openedBy] is the opener's key in the room,
 * so it equals the viewer's `my_key_id` when the viewer opened it, from any device.
 */
@Serializable
data class RoomCall(
    val live: Boolean = false,
    val video: Boolean = false,
    @SerialName("opened_by")
    val openedBy: String? = null,
    @SerialName("since_ms")
    val sinceMs: Long? = null,
    val people: Int? = null,
    @SerialName("joined_here")
    val joinedHere: Boolean? = null,
)

@Serializable
data class CommunityRoomList(
    val communities: List<CommunityRoom> = emptyList(),
    val total: Int = 0,
    val resume: String? = null,
    /** This device is still getting the person's chats from their other device: a short list is not the whole one. */
    @SerialName("catching_up") val catchingUp: ai.ciris.mobile.shared.api.CatchingUp? = null,
)

/**
 * A roster change the node APPLIED — `applied()` (add / remove / role /
 * dissolve / assemble) or `leave_room` (leave, which carries [keyId] and no
 * [members]).
 */
@Serializable
data class CommunityChangeApplied(
    @SerialName("community_id")
    val communityId: String,
    val op: String = "",
    val applied: Boolean = false,
    @SerialName("key_id")
    val keyId: String? = null,
    val members: List<CommunityRoomMember> = emptyList(),
    /** What a leave came to (0.6): `left`, `left_here`, `declined`, `invitation_dropped`, or `own_notes`, where nothing changed. */
    val state: String? = null,
    /** False: the leave is made on this device, and the others see it when it can reach them (0.6). */
    val everywhere: Boolean = true,
)

/**
 * 0.6 `removal`: the kernel's own count of how many members must sign to remove one. The client
 * draws [voicesNeeded] exactly as sent and never derives it. A null [voicesNeeded] means no
 * removal can conclude in this room (fewer than two other members).
 */
@Serializable
data class CommunityRemoval(
    @SerialName("voices_needed") val voicesNeeded: Int? = null,
    val floor: Int? = null,
    @SerialName("counted_over") val countedOver: Int? = null,
)

/**
 * **A change the room's own rule has not yet admitted** — the body of a
 * `community.quorum_pending` refusal (409) and of `POST …/changes/envelope`
 * (200). The node keeps nothing: this envelope and these signatures ARE the
 * pending change, and the client is where they live until `…/assemble`.
 *
 * [changeEnvelope] and [signatures] are carried opaque: the client never
 * builds or edits either, it only hands them back, so decoding them into a
 * typed shape would be a second definition that could only drift.
 */
@Serializable
data class CommunityPendingChange(
    @SerialName("community_id")
    val communityId: String? = null,
    /**
     * Null on a 0.6 node: its `community.quorum_pending` carries no envelope,
     * because the node signed this person's voice and sent it to the other
     * members itself. Nothing is left here to share, sign or assemble.
     */
    @SerialName("change_envelope")
    val changeEnvelope: JsonObject? = null,
    @SerialName("signing_bytes_base64")
    val signingBytesBase64: String? = null,
    val signatures: List<JsonElement> = emptyList(),
    val valid: Int = 0,
    val required: Int = 0,
    @SerialName("eligible_signers")
    val eligibleSigners: List<String> = emptyList(),
    @SerialName("consensus_protocol")
    val consensusProtocol: String = "",
    /** The English sentence the refusal carried ("1 of 2 required signature(s)…"), when it was one. */
    val error: String? = null,
)

/** `POST …/changes/cosign` — this node's owner's signature over someone else's envelope. */
@Serializable
data class CommunityCosignature(
    @SerialName("community_id")
    val communityId: String,
    val op: String = "",
    val signature: JsonElement,
)

/**
 * What a governed roster write came back as. Two outcomes that are both
 * SUCCESSFUL requests and mean different things: the change is done, or the
 * room's rule wants more signatures first. A refusal is neither — it is thrown
 * as a [ai.ciris.mobile.shared.api.NodeRefusal].
 */
sealed interface CommunityChangeOutcome {
    data class Applied(val result: CommunityChangeApplied) : CommunityChangeOutcome
    data class Pending(val change: CommunityPendingChange) : CommunityChangeOutcome
    /**
     * 0.5.218: the add was an INVITATION (`POST …/members` aliases `…/invites`
     * and answers 202 `{state: "invited"}`). Nobody joined; they will only by
     * accepting (CSD-106).
     */
    data class Invited(val invite: InviteSent) : CommunityChangeOutcome
}
