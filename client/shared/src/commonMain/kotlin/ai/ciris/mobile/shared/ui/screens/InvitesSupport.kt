package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.models.federation.GroupInvite
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.InviteState

/**
 * The pure half of invitations (CSD-106): tags, which node this is, and what a
 * roster or a hub shows of an invitation. No Compose, so each rule is tested
 * directly.
 *
 * The inbox sits on the hubs (CSD-100's Family › Rules, CSD-102's two community
 * Rules hubs), because the person invited is not in the group yet and its
 * roster has nothing to show them. The pending rows and the Invite action sit
 * on the rosters (CSD-101, CSD-103), the screens that called the add routes.
 */
object InviteTags {
    // ── The inbox, on a hub ──
    const val INBOX_LIST = "invitations_list"
    const val INBOX_EMPTY = "invitations_empty"
    const val INBOX_LOADING = "invitations_loading"
    const val INBOX_ERROR = "invitations_error"
    const val INBOX_NOT_ON_THIS_NODE = "invitations_not_on_this_node"
    const val INBOX_REFUSAL = "invitation_refusal"
    const val INBOX_NOTICE = "invitation_notice"
    fun row(proposalId: String) = "invitation_row_${slug(proposalId)}"
    fun accept(proposalId: String) = "btn_invitation_accept_${slug(proposalId)}"
    fun decline(proposalId: String) = "btn_invitation_decline_${slug(proposalId)}"
    /** "This invitation says it's from {who}, but this device found no proof of that." */
    fun notFromThem(proposalId: String) = "txt_layer_family_not_from_them.${slug(proposalId)}"
    fun block(proposalId: String) = "btn_layer_family_block.${slug(proposalId)}"
    fun expires(proposalId: String) = "invitation_expires_${slug(proposalId)}"
    /** What declining means, beside the one press it takes. */
    const val DECLINE_MEANS = "txt_layer_family_decline_means"
    /** ConfirmSheet prefixes: `sheet_invitation_answer_accept`, `btn_invitation_answer_accept_confirm`, … */
    const val CONFIRM_ACCEPT = "invitation_answer_accept"
    const val CONFIRM_SEAT = "invitation_seat_approve"

    // ── The pending rows, on a roster ──
    /** What became of it, in words. */
    fun status(proposalId: String) = "txt_layer_family_pending_status.${slug(proposalId)}"
    fun pending(proposalId: String) = "row_layer_family_pending.${slug(proposalId)}"
    fun withdraw(proposalId: String) = "btn_invitation_withdraw_${slug(proposalId)}"
    /** Under a quorum rule: propose seating someone who accepted (the household's existing envelope). */
    fun seat(proposalId: String) = "btn_invitation_seat_${slug(proposalId)}"
    /** Invite them again: their yes can't be used any more. */
    fun again(proposalId: String) = "btn_invitation_again_${slug(proposalId)}"
    const val SEAT_READ_FAILED = "txt_invitation_seat_read_failed"
    /** The two roots whose text is the state's name: the inbox, on every hub that draws it, and a roster's invitations. */
    const val INBOX_STATE = "state_layer_family_inbox"
    const val ROSTER_STATE = "state_layer_family_roster"
    fun seatReload(communityId: String) = "btn_invitation_seat_reload_${slug(communityId)}"
    fun seatApprove(proposalId: String) = "btn_invitation_seat_approve_${slug(proposalId)}"
    fun seatApproved(proposalId: String) = "txt_invitation_seat_approved_${slug(proposalId)}"
    fun seatWaiting(proposalId: String) = "txt_invitation_seat_waiting_${slug(proposalId)}"
    const val ROSTER_INVITES_ERROR = "invitations_roster_error"
    const val ROSTER_LOADING = "state_layer_family_roster__loading"
    const val ROSTER_EMPTY = "state_layer_family_roster__empty"
    const val ROSTER_NOT_ON_THIS_NODE = "state_layer_family_roster__not_on_this_node"
    /** CSD-103's room sections: one confirm for an invitation sent from a room, one for withdrawing it. */
    const val COMMUNITY_CONFIRM_INVITE = "community_invite"
    const val COMMUNITY_CONFIRM_WITHDRAW = "community_invite_withdraw"

    /** The founding cards' sentence, on a node that admits only the founder at creation. */
    const val FOUND_ALONE_HOUSEHOLD = "household_create_found_alone"
    const val FOUND_ALONE_COMMUNITY = "community_create_found_alone"

    fun slug(id: String): String = id.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
}

/**
 * Does this node carry invitations? Answered by the ROUTE, never by a version
 * string: a bare 404 (no `reason_id`) on an invites route is a node older than
 * 0.5.218, where today's direct add still stands. A refusal WITH an id
 * (`family.not_found`, `membership.owner_session_required`, …) is a node that
 * has the route and said no, which is a different fact.
 */
enum class InviteSupport {
    /** Not asked yet, or the read failed for another reason. Act-time detection still applies. */
    UNKNOWN,
    /** 0.5.218+: adding someone is inviting them. */
    INVITES,
    /** 0.5.216–0.5.217: no invites routes; the direct add is what the node serves. */
    LEGACY,
}

/** The interim build (CIRISServer#700, never released) closed every roster door with this id. */
const val MEMBERSHIP_CONSENT_REQUIRED = "membership.consent_required"

/** An invites route that is not there: an id-less 404, or a host the client knew had no such route. */
fun isInviteRouteMissing(e: Throwable): Boolean =
    e is RouteNotOnThisHost || (e is NodeRefusal && e.statusCode == 404 && e.reasonId == null) ||
        // 0.6: the routes it does not carry answer a named 501 (self.decisions_not_in_0_6, …): the same "not on this node".
        ai.ciris.mobile.shared.api.NotIn06.idOf(e) != null

/**
 * Which invitations a roster draws. `joined` is already a member row, and a
 * `withdrawn` one is gone; every other state is shown as the node says it,
 * and none of them is counted as a member.
 *
 * [joined]: from 0.6 on the list is the person's own, what this device sent and what became of it, so somebody who
 * joined closes it, last, as the answer to "what came of my invitation".
 */
fun rosterInvites(invites: List<GroupInvite>, joined: Boolean = false): List<GroupInvite> =
    invites.filter { (joined || it.state != InviteState.JOINED) && it.state != InviteState.WITHDRAWN }
        .sortedWith(compareBy<GroupInvite> { stateOrder(it.state) }.thenByDescending { it.proposedAt.orEmpty() })

private fun stateOrder(state: String): Int = when (state) {
    InviteState.ACCEPTED -> 0
    InviteState.PENDING -> 1
    InviteState.DECLINED -> 2
    InviteState.EXPIRED -> 3
    InviteState.JOINED -> 5
    else -> 4
}

/**
 * The invitations one hub shows. The household hub shows `family`; each
 * community hub shows `community`. A pair room's invitation is left out: a
 * two-person chat is answered by opening it (CSD-091), not here.
 */
fun inboxFor(invites: List<InboxInvite>, kind: String, hubTier: String? = null): List<InboxInvite> =
    invites.filter { !it.isPairRoom && hubKindOf(it) == kind && tierMatches(it, hubTier) }
        .sortedByDescending { it.proposedAt.orEmpty() }

/**
 * The hub kind a row belongs to. Since CIRISServer 0.5.222 (persist v54 /
 * edge v41.0.1, CC 4.4.3.2.8) an affiliation's invitation is filed under its
 * own scope and `group_kind` says `affiliations` — the community machinery at
 * its own tier. Matched literally, those rows belonged to no hub and the
 * invitation was never shown; they are community-hub rows of tier
 * `affiliations`.
 */
fun hubKindOf(invite: InboxInvite): String =
    if (invite.groupKind == InboxInvite.KIND_AFFILIATIONS) InboxInvite.KIND_COMMUNITY else invite.groupKind

/**
 * A row's `tier` (0.5.219+) places it on one community hub. A row without one
 * (0.5.218, which does not send it) is shown on every community hub: the
 * client cannot tell which circle it belongs to, and hiding it would hide an
 * invitation the person has to answer.
 */
private fun tierMatches(invite: InboxInvite, hubTier: String?): Boolean {
    val tier = invite.tier
        ?: InboxInvite.KIND_AFFILIATIONS.takeIf { invite.groupKind == InboxInvite.KIND_AFFILIATIONS }
    return hubTier == null || tier == null || tier == hubTier
}

/** May this person withdraw it? Only its proposer, and only while nobody has answered. */
fun canWithdraw(invite: GroupInvite, me: String?): Boolean =
    me != null && invite.proposerKeyId == me && invite.state == InviteState.PENDING

/**
 * Is Withdraw offered on this row? With a known [me], on your own pending
 * invitations only (`proposer_key_id == me`). With none — the node sent no
 * `viewer_key_id` and `owned-nodes` was unreadable — on every pending row,
 * and the node refuses anyone but the proposer by id
 * (`membership.not_the_proposer`), which is the better failure than hiding
 * the only way to take back an invitation you sent.
 */
fun withdrawShown(
    invite: GroupInvite,
    me: String?,
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN,
    /** The node already answered `community.invite_withdraw_not_in_0_6`. */
    withdrawGone: Boolean = false,
): Boolean {
    // 0.6.0 has no withdraw verb: a sent invitation lapses or is declined. Only edition 1 offers the door,
    // and an unread edition fails closed.
    if (edition != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 || withdrawGone) return false
    if (invite.isHeldChange(edition)) return false
    return if (me == null) invite.state == InviteState.PENDING else canWithdraw(invite, me)
}

/** Who "me" is on a roster: the node's `viewer_key_id` when sent (0.5.219+), else the owner key the card read. */
fun viewerOf(read: ai.ciris.mobile.shared.viewmodels.GroupInvitesRead, ownerKeyId: String?): String? =
    ((read as? ai.ciris.mobile.shared.viewmodels.GroupInvitesRead.Loaded)?.viewerKeyId)
        ?.takeIf { it.isNotBlank() } ?: ownerKeyId?.takeIf { it.isNotBlank() }
