package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.ceg.formatDate
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.GroupInvite
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.InviteState
import ai.ciris.mobile.shared.models.federation.NodeDecision
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.components.inviteRowText
import ai.ciris.mobile.shared.ui.components.invitedGroupName
import ai.ciris.mobile.shared.ui.components.unprovenInviter
import ai.ciris.mobile.shared.ui.components.unprovenWarning
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.RowFlag
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.viewmodels.GroupInvitesRead
import ai.ciris.mobile.shared.viewmodels.InboxRead
import ai.ciris.mobile.shared.viewmodels.InvitationsViewModel
import ai.ciris.mobile.shared.viewmodels.SeatStatus
import ai.ciris.mobile.shared.viewmodels.isNoAnswer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.datetime.Instant

/**
 * **Invitations** (CSD-106) — the invitee's inbox, drawn on a hub, and the
 * inviter's pending rows, drawn on a roster.
 *
 * The inbox is on the hub because the person invited is not in the group yet:
 * the roster has nothing to show them, and the hub is where "You're not in a
 * household yet" already stands. [kind] picks which invitations this hub
 * shows (`family` on Family › Rules, `community` on each community hub).
 *
 * Accepted is not joined. The answer's notice says "accepted, waiting for the
 * group", and a quorum group still has to sign the widening that seats them.
 */
@Composable
fun InvitationsInbox(
    viewModel: InvitationsViewModel,
    kind: String,
    /**
     * A community hub's tier (`community` / `affiliations`). Rows that carry
     * `tier` (0.5.219+) are shown on their own hub only; rows without it on
     * every community hub. Null for the household hub.
     */
    hubTier: String? = null,
    /** A key as this owner knows it (a contact's alias), else a short key. */
    nameOf: (String) -> String = { shortKey(it, head = 12, tail = 0) },
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val inbox by viewModel.inbox.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val refusal by viewModel.refusal.collectAsState()
    val answered by viewModel.answered.collectAsState()
    val confirming by viewModel.confirming.collectAsState()

    LaunchedEffect(Unit) { viewModel.load() }
    // The inbox is read again, quietly, while it is on screen: an invitation that comes now appears without a press, and whom
    // one is from can be proven later than it came.
    LaunchedEffect(Unit) {
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (true) {
            pace.pause(inboxAgainMs)
            viewModel.recheck().join()
        }
    }
    // What an answer came to is news for the visit it was given in. One that arrives while the page is away is still said once.
    DisposableEffect(Unit) { onDispose { viewModel.clearMessages() } }

    Column(
        modifier = Modifier.fillMaxWidth().testable(InviteTags.INBOX_STATE, inboxState(inbox, kind, hubTier)),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        refusal?.let {
            // No answer is not a refusal: it isn't known whether the answer went out. That the list was read again is said
            // only where it was.
            val title = when {
                !it.isNoAnswer() -> inviteRefusalText(it)
                inbox is InboxRead.Loaded -> localizedString("mobile.invites_no_answer")
                else -> localizedString("mobile.data_act_no_answer")
            }
            StateBlock(ListState.Error(title = title), tag = InviteTags.INBOX_REFUSAL, inline = true)
        }
        answered?.let { a ->
            if (hubKindOf(a.invite) == kind) {
                val text = localizedString(when {
                    a.accepted -> "mobile.invites_notice_accepted"
                    a.toldNobody -> "mobile.invites_notice_declined_here"
                    else -> "mobile.invites_notice_declined"
                })
                Text(text, style = type.body, color = t.ok, modifier = Modifier.testable(InviteTags.INBOX_NOTICE, text))
            }
        }
        when (val r = inbox) {
            // Not asked for yet: nothing is on its way, and nothing is said.
            InboxRead.NotAsked -> Unit
            InboxRead.Loading -> LateLoading(InviteTags.INBOX_LOADING)
            InboxRead.NotOnThisNode -> StateBlock(
                ListState.Empty(localizedString("mobile.invites_not_on_this_node"), glyph = GlyphName.INFO),
                tag = InviteTags.INBOX_NOT_ON_THIS_NODE, inline = true,
            )
            is InboxRead.Failed -> StateBlock(
                ListState.Error(
                    title = localizedString("mobile.invites_read_failed"),
                    detail = r.refusal?.let { inviteRefusalText(it) } ?: r.detail,
                ),
                tag = InviteTags.INBOX_ERROR, inline = true,
            )
            is InboxRead.Loaded -> {
                val mine = inboxFor(r.invites, kind, hubTier)
                if (mine.isEmpty()) {
                    // No invitations is the normal case and says nothing: the
                    // hub's own empty state speaks. The tag is for the flows.
                    Spacer(Modifier.height(0.dp).testable(InviteTags.INBOX_EMPTY))
                } else {
                    ai.ciris.mobile.shared.ui.components.blockedPeople(mine.mapNotNull { it.inviter }.toSet())
                    Text(localizedString("mobile.invites_inbox_title"), style = type.title, color = t.ink)
                    // Declining is a way out and takes one press (CC 4.5.13), so what it means stands here before it is pressed.
                    // From 0.6 on a no also holds for whatever the same person sends into that group later; before, a new
                    // invitation arrived like the first one.
                    // A device from 0.7.9 on shows a new invitation after a no, and says so.
                    val declining = if (mine.any { it.asksAgain }) localizedString("mobile.invites_decline_asks_again")
                    else if (mine.any { it.privateRoom != null }) localizedString("mobile.invites_decline_final")
                    else localizedString("mobile.invites_decline_means") + " " + localizedString("mobile.invite_decline_told")
                    ai.ciris.mobile.shared.ui.components.OwnNameLine()
                    Text(localizedString("mobile.invites_confirm_means_decline"), style = type.label, color = t.mute)
                    Text(declining, style = type.body, color = t.dim, modifier = Modifier.testable(InviteTags.DECLINE_MEANS, declining))
                    Column(
                        modifier = Modifier.fillMaxWidth().testable(InviteTags.INBOX_LIST, mine.size.toString()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // An answered row goes and the next one stands where it stood. A second press meant for the first would
                        // decline that one for good, so a list that has just changed takes no Decline for a moment.
                        var stands by remember(mine) { mutableStateOf(false) }
                        LaunchedEffect(mine) {
                            delay(DECLINE_AFTER_MS)
                            stands = true
                        }
                        for (inv in mine) {
                            InboxRow(
                                invite = inv,
                                inviter = inviterOf(inv, nameOf),
                                busy = busy,
                                declines = stands,
                                onAccept = { viewModel.askToAccept(inv) },
                                onDecline = { viewModel.decline(inv) },
                            )
                        }
                    }
                }
            }
        }
    }

    confirming?.let { ask ->
        // By the hub the row is drawn on: an affiliation's invitation stands with the communities'.
        if (hubKindOf(ask.invite) == kind) {
            AcceptConfirm(
                invite = ask.invite,
                inviter = inviterOf(ask.invite, nameOf),
                onConfirm = viewModel::confirm,
                onDismiss = viewModel::cancelConfirm,
            )
        }
    }
}

/** Where the inbox stands for this hub, in one word (CSD-106): what the read came to, and which of its rows are drawn here. */
private fun inboxState(inbox: InboxRead, kind: String, hubTier: String?): String = when (inbox) {
    InboxRead.NotAsked -> "idle"
    InboxRead.Loading -> "loading"
    InboxRead.NotOnThisNode -> "not_on_this_node"
    is InboxRead.Failed -> failureWord(inbox.refusal)
    is InboxRead.Loaded -> if (inboxFor(inbox.invites, kind, hubTier).isEmpty()) "empty" else "populated"
}

/** A no is a 4xx. A node that broke (5xx) or never answered has not said no. */
private fun failureWord(refusal: NodeRefusal?): String = if (refusal != null && refusal.statusCode in 400..499) "refused" else "error"

/**
 * The loading line of a block inside a page that is already drawn, once the read has been out for a moment: one that
 * answers at once must not make the page jump. The block's root says `loading` from the start.
 */
@Composable
private fun LateLoading(tag: String) {
    var said by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_LINE_AFTER_MS)
        said = true
    }
    if (said) StateBlock(ListState.Loading, tag = tag, inline = true)
}

private const val LOADING_LINE_AFTER_MS = 300L

/** How often the inbox is read again while it is on screen, as often as the list of chats is; a test has less time. */
internal var inboxAgainMs = 10_000L

/** How long the list of invitations has to stand unchanged before it takes a Decline. */
private const val DECLINE_AFTER_MS = 700L

/**
 * Who invited, by the name this person has for them. Null where this device can't tell who it was: an invitation into a
 * private room names a key of that room and no person, and an unproven one may claim to be from nobody known here.
 */
@Composable
private fun inviterOf(invite: InboxInvite, nameOf: (String) -> String): String? = when {
    !invite.proven -> unprovenInviter(invite)
    invite.inviter != null -> invite.inviter?.let(nameOf)
    invite.privateRoom == true -> null
    else -> ai.ciris.mobile.shared.ceg.unnamedPersonTitle()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InboxRow(
    invite: InboxInvite,
    inviter: String?,
    busy: Boolean,
    /** The list has stood long enough for a Decline. */
    declines: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val blocking = ai.ciris.mobile.shared.ui.components.blockingOffered()
    val role = invite.role?.let { roleWord(it) }
    val localization = ai.ciris.mobile.shared.localization.LocalLocalization.current
    val text = inviteRowText(
        invite,
        whoInvited = when {
            inviter == null -> localizedString("mobile.invites_row_unknown")
            role != null -> localizedString("mobile.invites_row_from", mapOf("who" to inviter, "role" to role))
            else -> localizedString("mobile.invites_row_from_norole", "who", inviter)
        },
        called = { localization?.getString("mobile.invites_group_called", mapOf("group" to it)) ?: it },
    )
    ItemRow(
        glyph = GlyphName.INVITE,
        glyphTint = CirisTheme.tokens.brand,
        title = text.title,
        titleLines = 2,
        meta = shortKey(invite.groupId, head = 16, tail = 4),
        // The whole of what the group is called, however long: it is all that says which group this is.
        flags = listOfNotNull(
            text.secondary?.let { RowFlag(it, tone = Tone.DIM) },
            when {
                invite.notFromThem -> RowFlag(unprovenWarning(invite), tag = InviteTags.notFromThem(invite.proposalId), tone = Tone.DANGER)
                inviter == null -> RowFlag(localizedString("mobile.invites_who_unknown"), tone = if (invite.proven) Tone.DIM else Tone.DANGER)
                invite.proven -> null
                else -> RowFlag(unprovenWarning(invite))
            },
            readableDate(invite.expiresAt)?.let {
                RowFlag(localizedString("mobile.invites_until", "date", it), tag = InviteTags.expires(invite.proposalId), tone = Tone.DIM)
            },
        ),
        tag = InviteTags.row(invite.proposalId),
        controls = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CirisTextButton(
                    localizedString("mobile.invites_decline"), tag = InviteTags.decline(invite.proposalId),
                    onClick = onDecline, enabled = !busy && declines, danger = true,
                )
                // Not from the person it names: a yes stays possible, and is never the button that stands out.
                if (invite.notFromThem) Chip(ChipSpec(
                    localizedString("mobile.invites_accept"), tag = InviteTags.accept(invite.proposalId),
                    kind = ChipKind.CHOICE, tone = Tone.DIM, onClick = if (busy) null else onAccept,
                )) else CirisTextButton(
                    localizedString("mobile.invites_accept"), tag = InviteTags.accept(invite.proposalId),
                    onClick = onAccept, enabled = !busy,
                )
                // Only the person the device proved: a claim is nobody to block. After a no they can ask again, and this ends it.
                val person = invite.inviter
                if (blocking != null && person != null) Chip(ChipSpec(
                    ai.ciris.mobile.shared.ui.components.blockLabel(person), tag = InviteTags.block(invite.proposalId),
                    kind = ChipKind.CHOICE, tone = Tone.MUTE,
                    onClick = if (busy) null else ({ blocking.ask(person, inviter) }),
                ))
            }
        },
    )
}

/**
 * The three facts accepting confirms: who invites me, into what, and what accepting means. It widens who can read what,
 * so it is confirmed; Decline is one press.
 */
@Composable
private fun AcceptConfirm(
    invite: InboxInvite,
    inviter: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val group = groupLabel(invite)
    val kindWord = localizedString(
        if (invite.groupKind == InboxInvite.KIND_FAMILY) "mobile.invites_kind_family" else "mobile.invites_kind_community",
    )
    val into = localizedString(
        "mobile.invites_into_value",
        mapOf("group" to group, "kind" to kindWord, "role" to (invite.role?.let { roleWord(it) } ?: roleWord(ROLE_MEMBER))),
    )
    val means = localizedString(
        if (invite.groupKind == InboxInvite.KIND_FAMILY) "mobile.invites_accept_means_family" else "mobile.invites_accept_means_community",
    )
    ConfirmSheet(
        title = localizedString("mobile.invites_accept_title", "group", group),
        facts = listOf(
            ConfirmFact(
                localizedString("mobile.invites_confirm_who"),
                when {
                    invite.notFromThem -> unprovenWarning(invite)
                    inviter == null -> localizedString("mobile.invites_who_unknown")
                    invite.proven -> inviter
                    else -> "$inviter. ${unprovenWarning(invite)}"
                },
            ),
            ConfirmFact(localizedString("mobile.invites_confirm_into"), into),
            ConfirmFact(localizedString("mobile.invites_confirm_means"), means),
        ),
        confirmLabel = localizedString("mobile.invites_accept_go"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        tagPrefix = InviteTags.CONFIRM_ACCEPT,
    )
}

// ═════════════════════════════════════════════════════════════════════════════
// The inviter's side: pending rows on a roster
// ═════════════════════════════════════════════════════════════════════════════

/**
 * The root of a roster's invitations (CSD-106), for the container the roster draws them in: its text is where their
 * read stands, from the moment it is asked.
 */
internal fun Modifier.rosterInvitesRoot(
    read: GroupInvitesRead,
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN,
): Modifier = testable(InviteTags.ROSTER_STATE, rosterInvitesState(read, edition))

private fun rosterInvitesState(read: GroupInvitesRead, edition: ai.ciris.mobile.shared.models.capability.NodeEdition): String = when (read) {
    GroupInvitesRead.NotAsked -> "idle"
    GroupInvitesRead.Loading -> "loading"
    GroupInvitesRead.NotOnThisNode -> "not_on_this_node"
    is GroupInvitesRead.Failed -> failureWord(read.refusal)
    is GroupInvitesRead.Loaded -> if (rosterInvites(read.invites, joined = edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2).isEmpty()) "empty" else "populated"
}

/**
 * The invitations a roster draws under its members, each as the node reports
 * it and none counted as a member. [quorum] says how an accepted invitee is
 * seated: by the members' signatures, or by the founder's node on its own.
 * [onSeat] is offered on an accepted row only when this card can start that
 * signing (a quorum household's envelope); null otherwise.
 */
@Composable
fun PendingInvites(
    read: GroupInvitesRead,
    /**
     * The owner's key as the card read it (`owned-nodes`), or null. The node's
     * own `viewer_key_id` on the list (0.5.219+) is preferred when it sent one
     * ([viewerOf]); with neither, Withdraw falls back to every pending row
     * ([withdrawShown]).
     */
    ownerKeyId: String?,
    quorum: Boolean,
    busy: Boolean,
    nameOf: (String) -> String,
    /** The node's edition: on edition 2 a row naming no invitee is a held change, not an invitation. */
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN,
    /** The node answered `community.invite_withdraw_not_in_0_6`: no Withdraw is drawn. */
    withdrawGone: Boolean = false,
    onWithdraw: (GroupInvite) -> Unit,
    onSeat: ((GroupInvite) -> Unit)?,
    /** Said on an accepted row when nobody here can seat them (a quorum room: CSD-103 §3.1). */
    seatLimit: String? = null,
    /**
     * The node's own answer, per accepted row, to whether THIS person may
     * approve seating them (`/v1/self/decisions`, a community room). Null where
     * the card reads no queue (a household): the row keeps [onSeat]/[seatLimit].
     */
    seatStatusOf: ((GroupInvite) -> SeatStatus)? = null,
    /** Approve seating the person a [SeatStatus.CanApprove] row names, behind its confirm. */
    onApprove: ((NodeDecision, GroupInvite) -> Unit)? = null,
    /**
     * Somebody's joining is being decided in this room. A device may take them one after the other (CIRISServer#1124): whoever else has
     * accepted is not listed as that until then, so nothing here says that they haven't answered.
     */
    joiningOpen: Boolean = false,
    /** Invite the person of a row again whose yes can't be used any more ([GroupInvite.yesLapsed]); null where the page has no such act. */
    onInviteAgain: ((GroupInvite) -> Unit)? = null,
) {
    when (read) {
        is GroupInvitesRead.Loaded -> {
            val shown = rosterInvites(read.invites, joined = edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2)
            val me = viewerOf(read, ownerKeyId)
            if (shown.isEmpty() && !joiningOpen) {
                // A device before 0.7.9 answers `[]` for every room, and a later one lists what it sent itself since then, so an
                // empty list there is no answer to "who is invited", and is never said as one.
                val none = localizedString(
                    if (edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1) "mobile.invites_roster_none"
                    else "mobile.invites_roster_not_listed",
                )
                Text(none, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.testable(InviteTags.ROSTER_EMPTY, none))
            }
            for (inv in shown) {
                // A held change (0.6) has no proposer to withdraw it and names no invitee.
                val withdraw = withdrawShown(inv, me, edition, withdrawGone)
                val seat = seatStatusOf?.invoke(inv) ?: SeatStatus.Unknown
                PendingInviteRow(inv, nameOf(inv.inviteeKeyId), withdraw, inv.isHeldChange(edition), quorum, busy, onWithdraw, onSeat, seatLimit.takeIf { edition != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2 }, seat, onApprove, joiningOpen, edition, onInviteAgain)
            }
        }
        is GroupInvitesRead.Failed -> StateBlock(
            ListState.Error(
                title = localizedString("mobile.invites_roster_read_failed"),
                detail = read.refusal?.let { inviteRefusalText(it) } ?: read.detail,
            ),
            tag = InviteTags.ROSTER_INVITES_ERROR, inline = true,
        )
        // Not asked for yet: nothing is on its way, and nothing is said.
        GroupInvitesRead.NotAsked -> Unit
        GroupInvitesRead.Loading -> LateLoading(InviteTags.ROSTER_LOADING)
        GroupInvitesRead.NotOnThisNode -> {
            val older = localizedString("mobile.invites_not_on_this_node")
            Text(older, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.testable(InviteTags.ROSTER_NOT_ON_THIS_NODE, older))
        }
    }
}

/**
 * Edition 2: a room's accepted invitees are the held widenings of its pending list, each its own row keyed
 * by the row id and named by its member key. The node sends the keys that have voiced and no count the
 * rule needs, so none is drawn. `may_voice` offers Approve (confirmed by the caller); `voiced` says so;
 * anything else waits. A read that failed or was not on this node draws that, never "nothing waiting".
 */
@Composable
fun RoomPendingRows(
    communityId: String,
    read: ai.ciris.mobile.shared.viewmodels.RoomPendingRead,
    busy: Boolean,
    nameOf: (String) -> String,
    onApprove: (ai.ciris.mobile.shared.models.federation.RoomPendingRow) -> Unit,
    onReload: () -> Unit,
) {
    when (read) {
        is ai.ciris.mobile.shared.viewmodels.RoomPendingRead.Loaded -> for (row in read.widenings) {
            val who = row.member?.let { nameOf(it) } ?: localizedString("mobile.invites_seat_unnamed")
            val flag = when {
                row.voiced -> RowFlag(localizedString("mobile.invites_seat_approved"), tag = InviteTags.seatApproved(row.row), tone = Tone.DIM)
                row.mayVoice -> null
                else -> RowFlag(localizedString("mobile.invites_seat_waiting"), tag = InviteTags.seatWaiting(row.row), tone = Tone.DIM)
            }
            ItemRow(
                glyph = GlyphName.INVITE,
                title = who,
                meta = row.member?.let { shortKey(it, head = 16, tail = 4) },
                secondary = localizedString("mobile.invites_pending_accepted_quorum"),
                flags = listOfNotNull(flag),
                tag = InviteTags.pending(row.row),
                trailing = if (!row.mayVoice) null else ({
                    CirisTextButton(
                        localizedString("mobile.invites_seat_approve"), tag = InviteTags.seatApprove(row.row),
                        onClick = { onApprove(row) }, enabled = !busy,
                    )
                }),
            )
        }
        is ai.ciris.mobile.shared.viewmodels.RoomPendingRead.Failed -> {
            val failedLine = localizedString("mobile.invites_seat_read_failed")
            Text(failedLine, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.testable(InviteTags.SEAT_READ_FAILED, failedLine))
            CirisTextButton(localizedString("mobile.invites_seat_reload"), tag = InviteTags.seatReload(communityId), onClick = onReload, enabled = !busy)
        }
        // Seats to approve are extra rows under the invitations, whose own line says where the page stands: no line of theirs
        // while they are asked for, and none on a node without the route, which has no seats to show.
        ai.ciris.mobile.shared.viewmodels.RoomPendingRead.NotAsked,
        ai.ciris.mobile.shared.viewmodels.RoomPendingRead.Loading,
        ai.ciris.mobile.shared.viewmodels.RoomPendingRead.NotOnThisNode -> Unit
    }
}

@Composable
private fun PendingInviteRow(
    invite: GroupInvite,
    name: String,
    withdraw: Boolean,
    held: Boolean,
    quorum: Boolean,
    busy: Boolean,
    onWithdraw: (GroupInvite) -> Unit,
    onSeat: ((GroupInvite) -> Unit)?,
    seatLimit: String?,
    seatStatus: SeatStatus = SeatStatus.Unknown,
    onApprove: ((NodeDecision, GroupInvite) -> Unit)? = null,
    joiningOpen: Boolean = false,
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN,
    onInviteAgain: ((GroupInvite) -> Unit)? = null,
) {
    val accepted = invite.state == InviteState.ACCEPTED
    val status = when {
        held -> localizedString("mobile.invites_pending_held")
        invite.yesLapsed -> localizedString("mobile.invites_pending_fell_back")
        else -> when (invite.state) {
        InviteState.PENDING -> localizedString(if (joiningOpen) "mobile.invites_notice_invited" else "mobile.invites_pending_invited")
        // From 0.6 on this is one word for two waits: for their turn, and for the members. The second has its own row (RoomPendingRows).
        InviteState.ACCEPTED -> localizedString(if (quorum && edition != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) "mobile.invites_pending_accepted_quorum" else "mobile.invites_pending_accepted")
        InviteState.DECLINED -> localizedString("mobile.invites_pending_declined")
        InviteState.EXPIRED -> localizedString("mobile.invites_pending_expired")
        InviteState.JOINED -> localizedString("mobile.invites_pending_joined")
        else -> invite.state
        }
    }
    val flags = buildList {
        if (invite.state == InviteState.PENDING && !held && !invite.yesLapsed) {
            readableDate(invite.expiresAt)?.let {
                add(RowFlag(localizedString("mobile.invites_expires", "date", it), tag = InviteTags.expires(invite.proposalId), tone = Tone.DIM))
            }
        }
        // What the node's queue said about seating them, when it was read: the
        // node's own count, never this app's reading of the room's rule.
        when (seatStatus) {
            is SeatStatus.Approved -> add(RowFlag(
                seatApprovedLine(seatStatus.signed, seatStatus.required),
                tag = InviteTags.seatApproved(invite.proposalId), tone = Tone.DIM,
            ))
            SeatStatus.Declined -> add(RowFlag(
                localizedString("mobile.invites_seat_declined"),
                tag = InviteTags.seatApproved(invite.proposalId), tone = Tone.DIM,
            ))
            SeatStatus.Waiting -> add(RowFlag(
                localizedString("mobile.invites_seat_waiting"),
                tag = InviteTags.seatWaiting(invite.proposalId), tone = Tone.DIM,
            ))
            is SeatStatus.CanApprove -> {
                val d = seatStatus.decision
                if (d.signed != null && d.required != null && d.required > 1) add(RowFlag(
                    localizedString("mobile.ceremony_signed_of", mapOf("signed" to d.signed.toString(), "needed" to d.required.toString())),
                    tag = InviteTags.seatApproved(invite.proposalId), tone = Tone.DIM,
                ))
            }
            // The queue was not read (or this node has none): the old line stands.
            SeatStatus.Unknown, SeatStatus.NotApplicable ->
                if (accepted && onSeat == null && quorum && seatLimit != null) add(RowFlag(seatLimit, tone = Tone.DIM))
        }
    }
    val approve = (seatStatus as? SeatStatus.CanApprove)?.decision?.takeIf { onApprove != null }
    val seat = accepted && quorum && onSeat != null
    val again = onInviteAgain?.takeIf { invite.yesLapsed && !held }
    ItemRow(
        glyph = GlyphName.INVITE,
        title = if (held) status else name,
        meta = if (held) null else shortKey(invite.inviteeKeyId, head = 16, tail = 4),
        secondary = if (held) null else status,
        secondaryTag = if (held) null else InviteTags.status(invite.proposalId),
        chips = listOf(ChipSpec(
            status,
            tone = when (invite.state) {
                InviteState.PENDING, InviteState.ACCEPTED -> if (invite.yesLapsed) Tone.MUTE else Tone.BRAND
                InviteState.DECLINED -> Tone.DANGER
                else -> Tone.MUTE
            },
        )),
        flags = flags,
        tag = InviteTags.pending(invite.proposalId),
        trailing = if (!withdraw && !seat && approve == null && again == null) null else {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (approve != null && onApprove != null) {
                        CirisTextButton(
                            localizedString("mobile.invites_seat_approve"), tag = InviteTags.seatApprove(invite.proposalId),
                            onClick = { onApprove(approve, invite) }, enabled = !busy,
                        )
                    }
                    if (seat && onSeat != null) {
                        CirisTextButton(
                            localizedString("mobile.invites_seat"), tag = InviteTags.seat(invite.proposalId),
                            onClick = { onSeat(invite) }, enabled = !busy,
                        )
                    }
                    if (again != null) {
                        CirisTextButton(
                            localizedString("mobile.invites_community_invite_submit"), tag = InviteTags.again(invite.proposalId),
                            onClick = { again(invite) }, enabled = !busy,
                        )
                    }
                    if (withdraw) {
                        CirisTextButton(
                            localizedString("mobile.invites_withdraw"), tag = InviteTags.withdraw(invite.proposalId),
                            onClick = { onWithdraw(invite) }, enabled = !busy, danger = true,
                        )
                    }
                }
            }
        },
    )
}

// ═════════════════════════════════════════════════════════════════════════════
// Small pieces
// ═════════════════════════════════════════════════════════════════════════════

/** "You approved", with the node's count when the rule needs more than one voice. */
@Composable
private fun seatApprovedLine(signed: Int?, required: Int?): String =
    if (signed != null && required != null && required > 1) {
        localizedString("mobile.invites_seat_approved_of", mapOf("signed" to signed.toString(), "required" to required.toString()))
    } else {
        localizedString("mobile.invites_seat_approved")
    }

/**
 * The confirm before approving a seat. Seating someone WIDENS the room — they
 * read what it holds from then on — so it is confirmed (CC transitions.json
 * `confirm`: widens). [required] is the node's count of voices the rule needs.
 */
@Composable
fun SeatApproveConfirm(
    name: String,
    /** Their key as the row shows it, where this device knows no name for them: two such people read alike without it. */
    key: String?,
    room: String,
    required: Int?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmSheet(
        title = localizedString("mobile.invites_seat_confirm_title", "name", name),
        facts = listOf(
            ConfirmFact(localizedString("mobile.invites_confirm_joins"), if (key == null) name else "$name · $key"),
            ConfirmFact(localizedString("mobile.community_confirm_who"), room),
            ConfirmFact(
                localizedString("mobile.community_confirm_what"),
                if (required != null && required > 1) {
                    localizedString("mobile.invites_seat_confirm_means_quorum", "required", required.toString())
                } else {
                    localizedString("mobile.invites_seat_confirm_means")
                },
            ),
        ),
        confirmLabel = localizedString("mobile.invites_seat_approve"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        tagPrefix = InviteTags.CONFIRM_SEAT,
    )
}

@Composable
private fun groupLabel(invite: InboxInvite): String =
    invitedGroupName(invite) ?: shortKey(invite.groupId, head = 16, tail = 4)

@Composable
private fun roleWord(role: String): String = when (role) {
    ROLE_FOUNDER -> localizedString("households.role_founder")
    ROLE_MEMBER -> localizedString("households.role_member")
    else -> role
}

private fun readableDate(raw: String?): String? =
    raw?.let { runCatching { formatDate(Instant.parse(it)) }.getOrDefault(it) }

/** A node's `membership.*` refusal in the reader's language, else its English, else the status. Never a raw id. */
@Composable
internal fun inviteRefusalText(r: NodeRefusal): String {
    val id = r.reasonId
    // The bundle's own sentences for these two speak of a message, and of opening the chats.
    when (id) {
        "chat.write_failed" -> return localizedString("mobile.invites_answer_not_saved")
        "chat.store_unavailable" -> return localizedString("mobile.community_list_store_unavailable")
    }
    if (id != null) {
        val text = localizedString(id)
        if (text != id && text.isNotBlank()) return text
    }
    return r.detail ?: id ?: localizedString("households.refusal_status", "status", r.statusCode.toString())
}
