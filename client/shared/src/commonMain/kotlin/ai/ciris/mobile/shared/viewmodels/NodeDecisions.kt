package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.GroupInvite
import ai.ciris.mobile.shared.models.federation.InviteState
import ai.ciris.mobile.shared.models.federation.NodeDecision
import ai.ciris.mobile.shared.ui.screens.isInviteRouteMissing

/**
 * One read of the node's decision queue (`GET /v1/self/decisions`), in the
 * same five states as every other read here: a failure is never drawn as "no
 * decisions", and a node without the route is its own state.
 */
sealed interface DecisionsRead {
    data object NotAsked : DecisionsRead
    data object Loading : DecisionsRead
    data class Loaded(val decisions: List<NodeDecision>) : DecisionsRead
    /** A bare 404: a node older than the queue. The room keeps its old line. */
    data object NotOnThisNode : DecisionsRead
    data class Failed(val refusal: NodeRefusal?, val detail: String?) : DecisionsRead

    companion object {
        fun of(e: Throwable): DecisionsRead = when {
            isInviteRouteMissing(e) -> NotOnThisNode
            e is NodeRefusal -> Failed(e, e.detail)
            else -> Failed(null, e.message ?: e::class.simpleName)
        }
    }
}

/**
 * One read of a room's held widenings and removals (`GET /v1/chat/{room}/pending`, 0.6): the same five
 * states as every other read here. A failure is never drawn as "nothing waiting".
 */
sealed interface RoomPendingRead {
    data object NotAsked : RoomPendingRead
    data object Loading : RoomPendingRead
    data class Loaded(val rows: List<ai.ciris.mobile.shared.models.federation.RoomPendingRow>) : RoomPendingRead {
        /** The held seats, which are the accepted invitees of an edition-2 roster. */
        val widenings: List<ai.ciris.mobile.shared.models.federation.RoomPendingRow> get() = rows.filter { it.isWidening }

        /**
         * The held removals (`leaf == "removal"`), each with the voices the node has counted for it so far
         * (CIRISClient#605, item 2). Kept here, never dropped, so the member a removal concerns can be told
         * it waits ([removalWait], CSD-103 `member_removal`).
         */
        val removals: List<ai.ciris.mobile.shared.models.federation.RoomPendingRow> get() = rows.filter { it.isRemoval }

        /** The held removal that names [memberKey], if the node holds one. */
        fun removalFor(memberKey: String): ai.ciris.mobile.shared.models.federation.RoomPendingRow? =
            removals.firstOrNull { it.member == memberKey }
    }
    data object NotOnThisNode : RoomPendingRead
    data class Failed(val refusal: NodeRefusal?, val detail: String?) : RoomPendingRead

    companion object {
        fun of(e: Throwable): RoomPendingRead = when {
            isInviteRouteMissing(e) -> NotOnThisNode
            e is NodeRefusal -> Failed(e, e.detail)
            else -> Failed(null, e.message ?: e::class.simpleName)
        }
    }
}

/**
 * Whether a removal of one member is held, as the room's pending list says it (CSD-103 `member_removal`; the client
 * lead's ruling on CIRISClient#605 item 2). Read from the node's row and nothing else: who has signed is the row's
 * `voices`, and whether the reader is one of them is its `voiced`. How many the rule needs is the room row's
 * `removal.voices_needed`, which the caller draws as sent.
 */
sealed interface RemovalWait {
    /** No held removal of this member was read: the list was not read, failed, or names none. Remove is offered. */
    data object None : RemovalWait

    /**
     * A removal of this member is held. Remove is not offered again. CSD-121 has no act that adds a voice to a held
     * removal, so nothing is offered in its place, whether or not the reader has voiced it, and the row says it
     * waits for the others.
     */
    data class Waiting(val voices: List<String>, val readerVoiced: Boolean) : RemovalWait

    /** Remove is offered only where no removal of the member is held. */
    val removeOffered: Boolean get() = this is None
}

fun removalWait(read: RoomPendingRead?, memberKey: String): RemovalWait {
    val row = (read as? RoomPendingRead.Loaded)?.removalFor(memberKey) ?: return RemovalWait.None
    return RemovalWait.Waiting(voices = row.voices, readerVoiced = row.voiced)
}

/**
 * What an ACCEPTED invitation's row says about seating them, read from the
 * node's own queue and never computed here: who may approve and how many
 * voices the rule needs are the node's answer (`eligible`, `required`,
 * `signed`), not this app's reading of the room's rule.
 */
sealed interface SeatStatus {
    /** This person may approve and has not. Carries the decision to answer. */
    data class CanApprove(val decision: NodeDecision) : SeatStatus
    /** This person approved; [signed] of [required] when the node counts them. */
    data class Approved(val signed: Int?, val required: Int?) : SeatStatus
    /** This person declined. */
    data object Declined : SeatStatus
    /**
     * The queue was read and holds no decision for this person on this seat:
     * it is not theirs to make, or the inviter's proposal has not reached this
     * node yet. Both read the same from here, so the row says both.
     */
    data object Waiting : SeatStatus
    /** The queue was not read, failed, or this node has none: say nothing new. */
    data object Unknown : SeatStatus
    /** Not an accepted invitation: no seat question. */
    data object NotApplicable : SeatStatus
}

fun seatStatus(invite: GroupInvite, read: DecisionsRead): SeatStatus {
    if (invite.state != InviteState.ACCEPTED) return SeatStatus.NotApplicable
    val decisions = (read as? DecisionsRead.Loaded)?.decisions ?: return SeatStatus.Unknown
    val id = NodeDecision.seatDecisionId(invite.proposalId)
    val d = decisions.firstOrNull { it.kind == NodeDecision.KIND_QUORUM_COSIGN && it.decisionId == id }
        ?: return SeatStatus.Waiting
    return when (d.myAnswer) {
        null, "" -> SeatStatus.CanApprove(d)
        NodeDecision.APPROVE -> SeatStatus.Approved(d.signed, d.required)
        else -> SeatStatus.Declined
    }
}
