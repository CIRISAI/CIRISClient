package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * **Invitations into a household or a community** — CIRISServer 0.5.218,
 * `src/membership_invites.rs` (the invitee's side, `/v1/self/invites`) and the
 * `invite` / `list_invites` / `withdraw_invite` handlers in `src/family_api.rs`
 * and `src/communities.rs` (the group's side). CSD-106.
 *
 * Nobody joins without saying yes (the maintainer's ruling of 2026-09-30,
 * CIRISConstitution#133; persist v52, CIRISPersist#955): one inviter signs a
 * `membership:proposal:v1`, the invitee signs an acceptance or a decline with
 * their own key, and the group seats them with a widening that persist admits
 * only on that acceptance. Accepted is NOT joined: under a quorum rule the
 * group still has to sign. Only [GroupInvite.state] `joined` says membership.
 *
 * Every member but the id is optional-with-default, as in [FamilyDto]: one row
 * a reader cannot decode must not cost the whole list.
 */

/** The six states the server reports (`INVITE_STATES`, `membership_invites.rs`). */
object InviteState {
    const val PENDING = "pending"
    /** Accepted; the group has not seated them yet. */
    const val ACCEPTED = "accepted"
    /** Accepted AND on the roster now. The only state that is membership. */
    const val JOINED = "joined"
    const val DECLINED = "declined"
    const val EXPIRED = "expired"
    const val WITHDRAWN = "withdrawn"
}

/**
 * `POST …/{families,communities}/{id}/invites` (and, on 0.5.218, the
 * `…/members` alias) → **202** `{state: "invited", proposal_id, group_kind,
 * group_id, invitee_key_id, role, expires_at}`. `state` is always `invited`,
 * so no caller mistakes an invitation for a membership.
 */
@Serializable
data class InviteSent(
    val state: String = "",
    @SerialName("proposal_id") val proposalId: String = "",
    @SerialName("group_kind") val groupKind: String? = null,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("invitee_key_id") val inviteeKeyId: String? = null,
    val role: String? = null,
    /** 0.6, today's wheel: when the sealed invitation stops being carried to the invitee's device (about two hours). */
    @SerialName("expires_at") val expiresAt: String? = null,
    /** The next wheel's name for that same clock (CIRISServer, 2026-12-05); either one is read, never a fixed lifetime. */
    @SerialName("carry_expires_at") val carryExpiresAt: String? = null,
    /** The next wheel: how long the invitee has to accept once it reaches them. Absent today: no date is drawn for it. */
    @SerialName("proposal_expires_at") val proposalExpiresAt: String? = null,
) {
    /** When the invitation stops being carried, from whichever member the node used. */
    val carryUntil: String? get() = carryExpiresAt ?: expiresAt

    companion object {
        const val STATE_INVITED = "invited"
    }
}

/** One invitation into a group, as its members see it (`InviteView`). */
@Serializable
data class GroupInvite(
    @SerialName("proposal_id") val proposalId: String,
    @SerialName("invitee_key_id") val inviteeKeyId: String = "",
    val role: String? = null,
    @SerialName("proposer_key_id") val proposerKeyId: String = "",
    @SerialName("proposed_at") val proposedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    /** One of [InviteState]. */
    val state: String = InviteState.PENDING,
    @SerialName("reply_id") val replyId: String? = null,
    /** They had said yes, and that yes can't be used any more: only a new invitation brings them in. An older server doesn't say it. */
    @SerialName("accepted_lapsed") val acceptedLapsed: Boolean = false,
    /**
     * 0.6 sends a household's held widening as `{proposal_id, voices}` and
     * nothing else: no invitee, no proposer, no state. Present only then.
     */
    val voices: List<String>? = null,
) {
    /**
     * A change the household holds for more voices (0.6), not an invitation:
     * an invitation always names its invitee, so on edition 2 a row that names nobody is a change (a 0.5.x pending row may carry no invitee and stays an invitation): nobody has been asked to accept it.
     */
    fun isHeldChange(edition: ai.ciris.mobile.shared.models.capability.NodeEdition): Boolean =
        edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2 && inviteeKeyId.isBlank()

    /** [acceptedLapsed], where it still counts: it goes with a new yes, and whoever is in or has said no since is said to be that. */
    val yesLapsed: Boolean get() = acceptedLapsed && (state == InviteState.PENDING || state == InviteState.EXPIRED)
}

/**
 * `GET …/{families,communities}/{id}/invites` → `{invites, seated_now}` (a
 * household adds `family_id` and `dek_rewrap`, a community `community_id`).
 * `seated_now` is who THIS read seated: under `founder_only` a founder's list
 * is when an accepted invitee is widened in, if the bridge has not done it.
 */
@Serializable
data class GroupInviteList(
    val invites: List<GroupInvite> = emptyList(),
    @SerialName("seated_now") val seatedNow: List<String> = emptyList(),
    /**
     * The caller's own key, as the node read it from the session (0.5.219+;
     * absent on 0.5.218). Compared with [GroupInvite.proposerKeyId] to offer
     * Withdraw on your own invitations only.
     */
    @SerialName("viewer_key_id") val viewerKeyId: String? = null,
)

/** One row of the invitee's inbox, `GET /v1/self/invites`. */
@Serializable
data class InboxInvite(
    @SerialName("proposal_id") val proposalId: String,
    /** `family`, `community`, or (0.5.222+) `affiliations`. */
    @SerialName("group_kind") val groupKind: String = "",
    @SerialName("group_id") val groupId: String = "",
    /**
     * Null when this node does not hold the group's record (the invitee is not in it yet). FREE TEXT whoever invited chose:
     * drawn only through `invitedGroupName`.
     */
    @SerialName("group_name") val groupName: String? = null,
    /** A two-person chat's invitation; answered by opening the chat (CSD-091), not here. */
    @SerialName("is_pair_room") val isPairRoom: Boolean = false,
    /**
     * A pair invitation that lost the both-opened race (CIRISServer 0.6 d6314573):
     * each person founded a room before the other's invitation arrived, and the
     * nodes settled on the other room. Nothing is left to accept; the person is
     * already seated, or about to be, in the room that won.
     */
    val superseded: Boolean = false,
    /**
     * 0.6 (CIRISServer d05e8183): the opener's PERSON key on a pair room's
     * invitation. `proposer_key_id` is their room key there, so a 0.6 pair
     * invitation is matched to a contact by this, not by the proposer.
     */
    @SerialName("chat_with") val claimedChatWith: String? = null,
    val role: String? = null,
    @SerialName("proposer_key_id") val claimedProposerKeyId: String = "",
    @SerialName("proposed_at") val proposedAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
    /**
     * Did the node prove that the person this invitation names sent it? (from CIRISServer 0.7.7; CIRISClient#646.)
     * Absent on every node before it, which is read as today: true. An explicit null and false are one answer, "not
     * proven": the node does not say why it is null, so nothing here does. Read [proven], never this.
     */
    @SerialName("inviter_proven") val inviterProven: Boolean? = true,
    /** 0.7.7: whom an UNPROVEN invitation says it is from (`chat_with` is sent only once it is proven). A claim, for its words alone. */
    @SerialName("claims_to_be") val claimsToBe: String? = null,
    /**
     * 0.7.9: the person who invites, to a group as well, once it is proven to be from them, else null. A server before it
     * sends no such member ([PERSON_NOT_SENT]). Read [inviter], never this.
     */
    @SerialName("inviter_person") val sentInviterPerson: String? = PERSON_NOT_SENT,
    /**
     * `community` or `affiliations` — the room's audience tier (0.5.219+; null
     * for a household, a pair room, and on 0.5.218, which does not send it).
     * When present, each community hub shows only its own tier's invitations.
     */
    val tier: String? = null,
    /**
     * Whether the group is a private room, as every group is that this app founds. A node from 0.6 on says it on every
     * row; null is a node that doesn't. In a private room everybody has a key of that room alone, so the key that
     * invited names nobody.
     */
    @SerialName("private") val privateRoom: Boolean? = null,
) {
    /** Proven, or a node that does not say. Null and false are alike. */
    val proven: Boolean get() = inviterProven == true

    /**
     * **THE PERSON, ONLY WHERE THE NODE PROVED THEM.** Anybody can write another person's key into an invitation, so
     * what an unproven one says ([claimsToBe]) is a CLAIM and these two are null: no
     * path that matches an invitation to a contact, or names its sender, can take the claim for the person. The key that
     * invited is a person's only outside a private room ([privateRoom]).
     */
    val chatWith: String? get() = claimedChatWith.takeIf { proven }
    val proposerKeyId: String? get() = claimedProposerKeyId.takeIf { proven && privateRoom != true && it.isNotBlank() }

    /** The person who invites, where the device proved it: its own word for them, else the key that invited where that is a person's. */
    val inviter: String? get() =
        sentInviterPerson?.takeIf { proven && it.isNotBlank() && it != PERSON_NOT_SENT } ?: proposerKeyId

    /**
     * The device found no proof that it is from the person it names (`inviter_proven: false`: its rows say otherwise, or
     * nothing vouches for the claim, and the server doesn't say which). Null is "not known yet", which is another answer; and where it names nobody there is nobody to deny: then it can't be told who sent it.
     */
    val notFromThem: Boolean get() = inviterProven == false && !claimsToBe.isNullOrBlank()

    /** Not known yet: rows that decide it have not come, so a later read can say more. */
    val stillChecked: Boolean get() = inviterProven == null

    /**
     * After a no, a new invitation by the same person into the same group is shown again (server 0.7.9). No word names it,
     * so it goes by the member the same server began to send on every row.
     */
    val asksAgain: Boolean get() = sentInviterPerson != PERSON_NOT_SENT

    companion object {
        const val KIND_FAMILY = "family"
        const val KIND_COMMUNITY = "community"
        /** An affiliation's invitation (CIRISServer 0.5.222+); see `hubKindOf`. */
        const val KIND_AFFILIATIONS = "affiliations"
        /** Stands for an `inviter_person` that was not sent; no key is empty. */
        const val PERSON_NOT_SENT = ""
    }
}

/** `GET /v1/self/invites` → `{invitee_key_id, invites}`. */
@Serializable
data class InviteInbox(
    @SerialName("invitee_key_id") val inviteeKeyId: String? = null,
    val invites: List<InboxInvite> = emptyList(),
)

/**
 * `POST /v1/self/invites/{proposal_id}/{accept,decline}` → `{state, proposal_id,
 * reply_id, group_kind, group_id, awaiting}`. `awaiting` is set on an accept:
 * the group's widening still has to seat them. [state] is `accepted`, `declined`
 * or [DECLINED_HERE].
 */
@Serializable
data class InviteAnswer(
    val state: String = "",
    @SerialName("proposal_id") val proposalId: String = "",
    @SerialName("reply_id") val replyId: String? = null,
    @SerialName("group_kind") val groupKind: String? = null,
    @SerialName("group_id") val groupId: String? = null,
    val awaiting: String? = null,
) {
    companion object {
        /** The invitation is dropped on this device and nobody was told: the person had no key to answer with. */
        const val DECLINED_HERE = "declined_here"
    }
}

/** `DELETE …/invites/{proposal_id}` → `{state: "withdrawn", proposal_id, withdrawal_id}`. */
@Serializable
data class InviteWithdrawn(
    val state: String = "",
    @SerialName("proposal_id") val proposalId: String = "",
    @SerialName("withdrawal_id") val withdrawalId: String? = null,
)
