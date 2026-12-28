package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.brokeBecause
import ai.ciris.mobile.shared.api.bundleHas
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.CommunityPendingChange
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.knownName
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.components.reasonSentence
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextField
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.FieldRow
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.RowFlag
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.viewmodels.ChatPeople
import ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel
import ai.ciris.mobile.shared.viewmodels.InviteContactsRead
import ai.ciris.mobile.shared.viewmodels.CommunityActRefusal
import ai.ciris.mobile.shared.viewmodels.CommunityDetailRead
import ai.ciris.mobile.shared.viewmodels.CommunityListRead
import ai.ciris.mobile.shared.viewmodels.CommunityReadFailure
import ai.ciris.mobile.shared.viewmodels.GroupInvitesRead
import ai.ciris.mobile.shared.viewmodels.InvitationsViewModel
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.InviteState
import kotlinx.coroutines.launch
import kotlinx.datetime.toLocalDateTime
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

/**
 * **Communities and affiliations** — three cards over one [CommunitiesViewModel]
 * per tier (CSD-102, CSD-103).
 *
 *  - [CommunityGovernanceSection] — the community itself: found one, its rule,
 *    its roles, its moderators, the change its rule is holding, leave and
 *    dissolve. Mounted INSIDE the circle's existing Rules hub
 *    (`LayerHubScreen`, Neighbours and Communities and Businesses) rather than
 *    as a card beside it: the hub is the card that already stands for "this
 *    circle", and a second one would be the same card under another name.
 *  - [CommunityRosterScreen] — who is in each room, in People.
 *  - [CommunityChatsScreen] — the rooms you talk in, in Chats.
 *
 * Tags are the downstream contract; every one is in [CommunityTags].
 */
object CommunityTags {
    fun slug(communityId: String): String = communityId.substringAfterLast(':')

    // ── Rules: the governance section on the hub ──
    const val SECTION = "section_communities"
    const val LIST = "communities_list"
    const val LOADING = "communities_loading"
    const val EMPTY = "communities_empty"
    const val ERROR = "communities_error"
    const val NOT_ON_THIS_NODE = "communities_not_on_this_node"
    fun row(id: String) = "community_row_${slug(id)}"
    const val CREATE_OPEN = "btn_community_create_open"
    const val CREATE_CARD = "card_community_create"
    const val CREATE_NAME = "input_community_name"
    fun createMember(key: String) = "chip_community_create_member_$key"
    fun protocolOption(p: String) = "opt_community_protocol_$p"
    const val CREATE_QUORUM_M = "input_community_quorum_m"
    const val CREATE_SUBMIT = "btn_community_create_submit"
    /** The roots whose text is the state's name: the list, one room's read (CSD-102), and the roster's group (CSD-103). */
    const val ROOMS_STATE = "state_layer_global_communities_rooms"
    const val DETAIL_STATE = "state_layer_global_communities_detail"
    const val ROSTER_GROUP_STATE = "state_community_roster_group"
    const val DETAIL = "card_community_detail"
    const val DETAIL_NAME = "txt_community_name"
    const val DETAIL_PROTOCOL = "txt_community_protocol"
    const val DETAIL_MY_ROLE = "txt_community_my_role"
    const val DETAIL_COUNT = "txt_community_member_count"
    const val DETAIL_CLOSE = "btn_community_detail_close"
    const val DETAIL_LOADING = "community_detail_loading"
    const val DETAIL_ERROR = "community_detail_error"
    const val DETAIL_NOT_ON_THIS_NODE = "community_detail_not_on_this_node"
    const val DETAIL_NOT_FOUND = "community_detail_not_found"
    fun roleRow(key: String) = "row_community_role_$key"
    fun roleEdit(key: String) = "btn_community_role_edit_$key"
    const val ROLE_INPUT = "input_community_role"
    const val ROLE_SUBMIT = "btn_community_role_submit"
    fun moderatorRow(key: String) = "row_community_moderator_$key"
    const val MODERATORS_NONE = "txt_community_moderators_none"
    const val MODERATORS_UNREADABLE = "txt_community_moderators_unreadable"
    const val MODERATORS_NOT_SENT = "txt_community_moderators_not_sent"
    const val OPEN_MODERATION = "btn_community_open_moderation"
    const val MODERATION_PICKER = "community_moderation_picker"
    const val MODERATION_PICKER_NONE = "txt_community_moderation_pick_none"
    const val MODERATION_PICKER_UNREADABLE = "txt_community_moderation_pick_unreadable"
    fun moderationPick(id: String) = "chip_community_moderation_$id"
    const val APPOINT_UNAVAILABLE = "txt_community_appoint_unavailable"
    const val TERMS_UNAVAILABLE = "txt_affiliations_terms_unavailable"
    const val LEAVE = "btn_community_leave"
    /** What leaving means, beside the one press it takes. */
    const val LEAVE_NOTE = "txt_layer_global_communities_leave_note"
    const val DISSOLVE = "btn_community_dissolve"
    const val PENDING = "card_community_pending"
    const val PENDING_COUNT = "txt_community_pending_count"
    const val PENDING_PROTOCOL = "txt_community_pending_protocol"
    const val PENDING_ELIGIBLE = "txt_community_pending_eligible"
    const val PENDING_ENVELOPE = "txt_community_pending_envelope"
    const val PENDING_COPY = "btn_community_pending_copy"
    const val PENDING_SIGNATURE = "input_community_pending_signature"
    const val PENDING_ADD_SIGNATURE = "btn_community_pending_add_signature"
    const val PENDING_ASSEMBLE = "btn_community_pending_assemble"
    const val PENDING_DISCARD = "btn_community_pending_discard"
    const val COSIGN = "card_community_cosign"
    const val COSIGN_ENVELOPE = "input_community_cosign_envelope"
    const val COSIGN_SUBMIT = "btn_community_cosign_submit"
    const val COSIGNATURE = "txt_community_cosignature"
    const val COSIGNATURE_COPY = "btn_community_cosignature_copy"
    const val REFUSAL = "txt_community_refusal"
    const val WRITE_UNKNOWN = "txt_community_roster_write_unknown"
    const val APPLIED = "txt_community_applied"

    // ── People: the roster ──
    const val ROSTER = "screen_community_roster"
    const val ROSTER_LOADING = "community_roster_loading"
    const val ROSTER_EMPTY = "community_roster_empty"
    const val ROSTER_ERROR = "community_roster_error"
    /** The populated state: the group's section, and under it the group itself. */
    const val ROSTER_LIST = "community_roster_list"
    const val ROSTER_REFRESH = "btn_community_roster_refresh"
    /**
     * The roster's one notice line: "Invitation sent." (CSD-103 `invited`, whose derived tag this is), and until
     * they are modelled the lines for a withdrawal and a seat, which the same Text draws. It was
     * `InviteTags.INBOX_NOTICE + "_roster"` (`invitation_notice_roster`): a `+` no tag scan could read, so no card
     * claimed it and a run that drove the card looked for a tag the screen never drew.
     */
    const val ROSTER_NOTICE = "txt_community_roster_invited"
    fun rosterSection(id: String) = "community_roster_section_${slug(id)}"
    fun member(id: String, key: String) = "row_community_member_${slug(id)}_$key"
    fun memberLate(id: String, key: String) = "txt_community_roster_member_late.${slug(id)}_$key"
    fun memberRemove(id: String, key: String) = "btn_community_member_remove_${slug(id)}_$key"
    // A held removal of the member (CSD-103 `member_removal*`), each line from the node's pending row.
    fun memberRemoval(id: String, key: String) = "txt_community_roster_member_removal.${slug(id)}_$key"
    fun memberRemovalVoices(id: String, key: String) = "txt_community_roster_member_removal_voices.${slug(id)}_$key"
    fun memberRemovalNeeded(id: String, key: String) = "txt_community_roster_member_removal_needed.${slug(id)}_$key"
    fun memberRemovalOthers(id: String, key: String) = "txt_community_roster_member_removal_others.${slug(id)}_$key"
    fun addOpen(id: String) = "btn_community_add_member_open_${slug(id)}"
    const val ADD_KEY = "input_community_add_member"
    fun addContact(key: String) = "row_community_add_contact_$key"
    const val ADD_CONTACTS_LOADING = "txt_community_add_contacts_loading"
    const val ADD_CONTACTS_FAILED = "txt_community_add_contacts_failed"
    const val ADD_CONTACTS_RETRY = "btn_community_add_contacts_retry"
    const val ADD_NO_CANDIDATES = "txt_community_add_no_candidates"
    const val ADD_SUBMIT = "btn_community_add_member_submit"
    const val LIMIT_WIDENED = "txt_community_limit_widened_reads"
    const val GROUP_BOOK = "txt_community_group_book_unavailable"

    // (The Chats list's tags are ChatsScreen.kt's, CSD-110; the old grid's list of one tier went in CIRISClient#547.)
}

@Composable
private fun s(key: String): String = localizedString("mobile.$key")

@Composable
private fun s(key: String, name: String, value: String): String = localizedString("mobile.$key", name, value)

@Composable
private fun s(key: String, params: Map<String, String>): String = localizedString("mobile.$key", params)

/** `2026-12-05 14:30`, in the reader's zone: a short window needs the time, not just the day. Null when it can't be read. */
private fun readableTime(raw: String?): String? = raw?.let {
    runCatching {
        val at = kotlinx.datetime.Instant.parse(it).toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault())
        "${at.date} ${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}"
    }.getOrNull()
}

/**
 * A name for a key: the contact's name, else a name this device knows for it, else "Someone you haven't
 * named yet". Never the key (CIRISClient#414); a row that needs telling apart carries the key as its meta.
 */
private fun nameOf(key: String, contacts: List<Contact>): String =
    knownNameOf(key, contacts) ?: ai.ciris.mobile.shared.ceg.unnamedPersonTitle()

/** The name this device knows a member by, or null where it knows none. */
private fun knownNameOf(key: String, contacts: List<Contact>): String? =
    contacts.firstOrNull { it.keyId == key }?.knownName() ?: ai.ciris.mobile.shared.ceg.PersonNames.known(key)

/** The key as an invitation's row shows it, for somebody this device knows no name for; null for anybody else. */
private fun keyOfUnnamed(key: String, contacts: List<Contact>): String? =
    if (knownNameOf(key, contacts) == null) shortKey(key, head = 16, tail = 4) else null

// ═════════════════════════════════════════════════════════════════════════════
// The list read, drawn the same way on all three cards
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Draws the list read's non-populated states and returns the rooms when there
 * are some. Loading, empty, a failed read and a node without the route are
 * four blocks with four tags; none of them is ever the empty sentence for
 * another. A list not asked for yet draws nothing: nothing is on its way.
 */
@Composable
private fun roomsOrState(
    read: CommunityListRead,
    rooms: (List<CommunityRoom>) -> List<CommunityRoom>,
    loadingTag: String,
    emptyTag: String,
    errorTag: String,
    notOnThisNodeTag: String,
    emptyMessage: String,
): List<CommunityRoom>? = when (read) {
    CommunityListRead.NotAsked -> null
    CommunityListRead.Loading -> {
        StateBlock(ListState.Loading, tag = loadingTag, inline = true)
        null
    }
    is CommunityListRead.Failed -> {
        CommunityFailureBlock(read.failure, errorTag, notOnThisNodeTag)
        null
    }
    is CommunityListRead.Loaded -> {
        val mine = rooms(read.rooms)
        if (mine.isEmpty()) {
            StateBlock(ListState.Empty(emptyMessage, glyph = GlyphName.NEW_GROUP), tag = emptyTag, inline = true)
            null
        } else mine
    }
}

/** A failed read in one word: "refused" only where the node said no. One that broke while answering refused nothing. */
private fun communityFailureState(failure: CommunityReadFailure): String = when (failure) {
    CommunityReadFailure.NotOnThisNode -> "not_on_this_node"
    is CommunityReadFailure.Refused -> groupReadFailure(failure).stateWord()
    CommunityReadFailure.Failed -> "error"
}

/** What [roomsOrState] draws of a list read, in one word (CSD-102). [rooms] picks the ones shown here, as it does there. */
private fun communityRoomsState(read: CommunityListRead, rooms: (List<CommunityRoom>) -> List<CommunityRoom>): String = when (read) {
    CommunityListRead.NotAsked -> "idle"
    CommunityListRead.Loading -> "loading"
    is CommunityListRead.Failed -> communityFailureState(read.failure)
    is CommunityListRead.Loaded -> if (rooms(read.rooms).isEmpty()) "empty" else "populated"
}

/** Where one group's page stands with its own read, in one word (CSD-103 `group`): a group the person is not in (any more) is gone. */
internal fun communityGroupState(read: CommunityDetailRead): String = when (read) {
    CommunityDetailRead.NotAsked -> "idle"
    CommunityDetailRead.Loading -> "loading"
    is CommunityDetailRead.Loaded -> "populated"
    CommunityDetailRead.NotFound -> "gone"
    is CommunityDetailRead.Failed -> if (CommunitiesViewModel.goneBecause(read) != null) "gone" else groupReadFailure(read.failure).stateWord()
}

/**
 * Why one group could not be read, as every page says it ([ReadFailure]). Every node this page meets serves the route, so
 * a bare 404 is a failed read here, and no fact about the node.
 */
internal fun groupReadFailure(
    failure: CommunityReadFailure,
    known: (String) -> Boolean = ::bundleHas,
): ReadFailure {
    val said = failure as? CommunityReadFailure.Refused ?: return ReadFailure.Failed(null)
    val refusal = NodeRefusal(said.reasonId, said.detail, said.statusCode)
    refusedBecause(refusal, known = known)?.let { return ReadFailure.Refused(it, said.detail) }
    // The bundle's sentence for this id is about opening the chats; what broke is the store they are in.
    val because = if (said.reasonId == "chat.store_unavailable") "mobile.community_list_store_unavailable" else brokeBecause(refusal, known)
    return ReadFailure.Failed(said.detail, because)
}

/** What one room's card draws, in one word (CSD-102). */
private fun communityDetailState(read: CommunityDetailRead): String = when (read) {
    CommunityDetailRead.NotAsked, CommunityDetailRead.Loading -> "loading"
    CommunityDetailRead.NotFound -> "gone"
    is CommunityDetailRead.Failed -> communityFailureState(read.failure)
    is CommunityDetailRead.Loaded -> "populated"
}

/**
 * [notOnThisNodeTag] for a node without `/v1/communities`; [errorTag] for a refused
 * or failed read. Both LITERAL at every call site: a tag built from a prefix is
 * invisible to `testing/test_csd_state_tags.py`, so a CSD could declare it and
 * nothing would notice when the screen stopped drawing it.
 */
@Composable
private fun CommunityFailureBlock(failure: CommunityReadFailure, errorTag: String, notOnThisNodeTag: String) {
    when (failure) {
        CommunityReadFailure.NotOnThisNode -> StateBlock(
            ListState.Empty(s("community_not_on_this_node"), glyph = GlyphName.INFO),
            tag = notOnThisNodeTag,
            inline = true,
        )
        is CommunityReadFailure.Refused -> StateBlock(
            ListState.Error(
                title = when (val id = failure.reasonId) {
                    null -> s("community_read_failed")
                    // The id's own sentence is about opening the chats; this read is the room list.
                    "chat.store_unavailable" -> s("community_list_store_unavailable")
                    // An id newer than this app has no sentence here: what is known is that the read failed.
                    else -> if (bundleHas(id)) localizedString(id) else s("community_read_failed")
                },
            ),
            tag = errorTag,
            inline = true,
        )
        CommunityReadFailure.Failed -> StateBlock(
            ListState.Error(title = s("community_read_failed"), body = s("community_read_failed_body")),
            tag = errorTag,
            inline = true,
        )
    }
}

/**
 * The viewer's own row: leaving is the person's own act and never waits on the
 * room's rule, and the node reads a removal that names yourself as leaving, so
 * the row offers no Remove (Leave is on the room's Rules). On 0.6 the row
 * carries `my_key_id`; on 0.5 the person key from `owned-nodes` is the room key.
 * When `my_key_id` is null on 0.6 the owner key never equals a room key, which
 * is harmless: the node then cannot write as the person either. Do not "fix" it.
 */
internal fun isOwnRow(room: CommunityRoom, member: CommunityRoomMember, ownerKeyId: String?): Boolean =
    if (room.myKeyId != null) member.keyId == room.myKeyId
    else ownerKeyId != null && member.keyId == ownerKeyId

/**
 * The refusal's title. An id with no English is never drawn raw: the id's own sentence, else the generic
 * line (`mobile.community_act_failed`), with the node's detail beneath it ([RefusalLine]). That fallback is
 * what the add refusal of a node before CIRISServer 0.7.7 draws, which sends neither
 * `community.not_a_contact` nor `community.already_member` (CSD-103 §3, CSD-106 R3).
 */
internal fun refusalTitle(refusal: CommunityActRefusal, idText: String?, notServed: String, actFailed: String): String =
    refusal.reasonId?.let { id -> idText?.takeIf { it != id && it.isNotBlank() } }
        // A bare 404 on a write: this node does not serve that change (not "the node refused").
        ?: if (refusal.statusCode == 404) notServed else actFailed

/**
 * The key of the sentence for [refusal]. `community.not_a_member` is said of the person a removal names; to an approval the
 * node says it of the reader, who is out of the group.
 */
private fun sentenceIdOf(refusal: CommunityActRefusal): String? =
    if (refusal.op == "approve_seat" && refusal.reasonId == "community.not_a_member") "drive.not_a_member" else refusal.reasonId

/** The node's refusal of an act: the bundle's sentence for its id, alone. The node's own words stand only where there is none. */
@Composable
internal fun RefusalLine(refusal: CommunityActRefusal?) {
    refusal ?: return
    if (!refusal.answered) {
        // No answer: the change may or may not have been made. Never the node's refusal.
        Text(
            s("community_write_unknown"), style = CirisTheme.type.body, color = CirisTheme.tokens.dim,
            modifier = Modifier.testable(CommunityTags.WRITE_UNKNOWN).padding(vertical = 4.dp),
        )
        return
    }
    val sentence = reasonSentence(sentenceIdOf(refusal))
    StateBlock(
        ListState.Error(
            title = refusalTitle(
                refusal,
                idText = sentence,
                notServed = s("community_write_not_served"),
                actFailed = s("community_act_failed"),
            ),
            detail = refusal.detail?.takeIf { sentence == null && it.isNotBlank() },
        ),
        tag = CommunityTags.REFUSAL,
        inline = true,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

/** "{count} members · your role: {role}", and "1 member · …" for a room of one (CIRISClient#423: "1 members"). */
@Composable
private fun membersAndRole(count: Int, role: String?): String =
    if (count == 1) s("community_row_secondary_one", "role", role ?: "—")
    else s("community_row_secondary", mapOf("count" to count.toString(), "role" to (role ?: "—")))

/**
 * The sentence for a change that was made: what was done, never the wire's word for it (CIRISClient#423). [onItsPage]: the
 * group's own page, which says by itself that the person left ("You left this room.", CSD-103 `gone`), so not twice.
 */
internal fun appliedLineKey(op: String, onItsPage: Boolean = false): String = when (op) {
    "create" -> "mobile.community_applied_create"
    "dissolve" -> "mobile.community_applied_dissolve"
    "add" -> "mobile.invites_notice_seated"
    "remove" -> "households.notice_removed"
    "role" -> "households.notice_role_changed"
    "leave" -> if (onItsPage) "households.notice_applied" else CommunitiesViewModel.LEFT
    CommunitiesViewModel.LEFT_HERE -> "mobile.community_left_here"
    CommunitiesViewModel.OWN_NOTES -> "mobile.community_own_notes"
    else -> "households.notice_applied"
}

@Composable
internal fun AppliedLine(op: String?, onItsPage: Boolean = false) {
    op ?: return
    val text = localizedString(appliedLineKey(op, onItsPage))
    Text(
        text, style = CirisTheme.type.body, color = CirisTheme.tokens.ok,
        modifier = Modifier.testable(CommunityTags.APPLIED, text).padding(vertical = 4.dp),
    )
}

// ═════════════════════════════════════════════════════════════════════════════
// Rules — the community itself, on the circle's hub
// ═════════════════════════════════════════════════════════════════════════════

/**
 * The governance half of the community card, mounted in the circle's Rules
 * hub. Not scrollable itself: the hub scrolls, and a second scroller inside it
 * would be a nested scroll that cannot measure.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunityGovernanceSection(
    viewModel: CommunitiesViewModel,
    /**
     * Moderation (CSD-065) — where a room's duty-holders act, and where the
     * named-moderator verdict is asked. Handed the room's id, which Moderation's
     * community picker preselects (its lookup and the quarantine rung's scope).
     */
    onOpenModeration: ((communityId: String) -> Unit)? = null,
    /**
     * The invitee's inbox (CSD-106): community invitations addressed to this
     * owner, on the hub because they are not in the room yet. The inbox row
     * does not say a room's tier, so both community hubs show it (CSD-106 §6).
     */
    invitations: InvitationsViewModel? = null,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val founding = invitations?.support.readOr(InviteSupport.UNKNOWN)
    val read by viewModel.rooms.collectAsState()
    val contacts by viewModel.contacts.collectAsState()
    val selected by viewModel.selected.collectAsState()
    val detail by viewModel.detail.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val refusal by viewModel.refusal.collectAsState()
    val applied by viewModel.applied.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val cosignature by viewModel.cosignature.collectAsState()
    val tierKey = tierKey(viewModel)

    LaunchedEffect(Unit) { viewModel.refresh() }

    var createOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth().testable(CommunityTags.SECTION),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(
                    s("community_section_title$tierKey"),
                    style = type.title, color = t.ink,
                )
                Text(
                    s("community_section_body$tierKey"),
                    style = type.body, color = t.dim,
                )
            }
        }
        invitations?.let { inv -> InvitationsInbox(inv, InboxInvite.KIND_COMMUNITY, hubTier = viewModel.tier, nameOf = { nameOf(it, contacts) }) }
        RefusalLine(refusal)
        AppliedLine(applied)

        // ── The list ──
        val ofThisTier = { all: List<CommunityRoom> -> CommunitiesViewModel.roomsFor(all, viewModel.tier, includePairs = false) }
        Column(Modifier.fillMaxWidth().testable(CommunityTags.ROOMS_STATE, communityRoomsState(read, ofThisTier))) {
        val rooms = roomsOrState(
            read = read,
            rooms = ofThisTier,
            loadingTag = CommunityTags.LOADING,
            emptyTag = CommunityTags.EMPTY,
            errorTag = CommunityTags.ERROR,
            notOnThisNodeTag = CommunityTags.NOT_ON_THIS_NODE,
            emptyMessage = s("community_empty$tierKey"),
        )
        if (rooms != null) {
            Column(
                modifier = Modifier.fillMaxWidth().testable(CommunityTags.LIST),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (room in rooms) {
                    ItemRow(
                        glyph = GlyphName.NEW_GROUP,
                        title = room.name.ifBlank { s("chat_title_fallback") },
                        meta = room.consensusProtocol,
                        secondary = membersAndRole(room.memberCount, room.myRole),
                        flags = if (room.communityId in pending) listOf(RowFlag(s("community_row_pending"), tone = Tone.BRAND)) else emptyList(),
                        tag = CommunityTags.row(room.communityId),
                        onClick = { viewModel.select(room.communityId) },
                    )
                }
            }
        }
        }

        // ── One room ──
        val editionNow = viewModel.edition.collectAsState().value
        val governedNow = CommunitiesViewModel.governanceServed(editionNow, viewModel.notIn06.collectAsState().value)
        selected?.let { id ->
            CommunityDetailCard(
                communityId = id,
                read = detail,
                contacts = contacts,
                affiliations = viewModel.tier == CommunityRoom.TIER_AFFILIATIONS,
                busy = busy,
                pending = pending[id],
                onClose = { viewModel.clearSelection() },
                onChangeRole = { key, role -> viewModel.changeRole(id, key, role) },
                onLeave = { viewModel.leave(id) },
                onDissolve = { viewModel.dissolve(id) },
                onOpenModeration = onOpenModeration?.let { open -> { open(id) } },
                editionTwo = editionNow == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2,
                governedServed = governedNow,
            )
            // A change to copy, sign and apply, and a card to sign one someone sent, are not in 0.6.0. What is held there
            // is a removal the node keeps, and the card says so.
            pending[id]?.takeIf { governedNow || !CommunitiesViewModel.heldHere(it) }?.let { p ->
                PendingChangeCard(
                    change = p,
                    contacts = contacts,
                    busy = busy,
                    onAddSignature = { text -> viewModel.addSignature(id, text) },
                    onAssemble = { viewModel.assemble(id) },
                    onDiscard = { viewModel.discardPending(id) },
                )
            }
            if (governedNow && detail is CommunityDetailRead.Loaded) {
                CosignCard(
                    busy = busy,
                    cosignature = cosignature,
                    onCosign = { text -> viewModel.cosign(id, text) },
                    onDone = { viewModel.clearCosignature() },
                )
            }
        }

        // ── Found one ──
        if (createOpen) {
            CreateCommunityCard(
                tierKey = tierKey,
                contacts = contacts,
                foundAlone = founding == InviteSupport.INVITES,
                busy = busy,
                onCreate = { name, members, protocol ->
                    viewModel.create(name, members, protocol)
                    createOpen = false
                },
                onCancel = { createOpen = false },
                edition = viewModel.edition.collectAsState().value,
            )
        } else {
            CirisTextButton(
                s("community_create_open$tierKey"),
                tag = CommunityTags.CREATE_OPEN,
                onClick = { viewModel.clearOutcome(); createOpen = true },
            )
        }
    }
}

/**
 * **The community picker Moderation takes** (`ModerationScreen(communityPicker =
 * …)`, CSD-065): one chip per room the person is in, at every tier they
 * stand in, handing back the room's id — which is the `community_key_id` the
 * named-moderator lookup and the quarantine rung are scoped by. A chat between
 * two people is left out, whether the node calls it a pair or counts two people
 * in it ([CommunitiesViewModel.roomsFor]): it has no moderation duty to look up.
 *
 * [preselect] is the room whose card opened Moderation; it is handed back once,
 * so the person arrives with that room already filled in.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunityModerationPicker(
    tiers: List<CommunitiesViewModel>,
    preselect: String?,
    onPick: (communityId: String) -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    var picked by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(preselect) {
        if (preselect != null) { picked = preselect; onPick(preselect) }
    }
    val reads = tiers.map { vm -> vm.rooms.collectAsState().value }
    LaunchedEffect(Unit) {
        tiers.forEachIndexed { i, vm -> if (reads[i] is CommunityListRead.NotAsked) vm.refresh() }
    }
    val rooms = tiers.indices.flatMap { i ->
        (reads[i] as? CommunityListRead.Loaded)?.rooms.orEmpty().let { CommunitiesViewModel.roomsFor(it, tiers[i].tier, includePairs = false) }
    }
    Column(modifier = Modifier.fillMaxWidth().testable(CommunityTags.MODERATION_PICKER, rooms.size.toString())) {
        Text(s("community_moderation_pick"), style = type.label, color = t.mute)
        when {
            rooms.isNotEmpty() -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (room in rooms) {
                    Chip(ChipSpec(
                        label = room.name.ifBlank { s("chat_title_fallback") },
                        tag = CommunityTags.moderationPick(room.communityId),
                        kind = ChipKind.CHOICE,
                        selected = picked == room.communityId,
                        onClick = { picked = room.communityId; onPick(room.communityId) },
                    ))
                }
            }
            // A read that failed is not "you are in none": the typed field above stays the way in.
            reads.any { it is CommunityListRead.Failed } -> Text(
                s("community_moderation_pick_unreadable"), style = type.body, color = t.dim,
                modifier = Modifier.testable(CommunityTags.MODERATION_PICKER_UNREADABLE),
            )
            reads.any { it is CommunityListRead.Loading || it is CommunityListRead.NotAsked } -> Unit
            else -> Text(
                s("community_moderation_pick_none"), style = type.body, color = t.dim,
                modifier = Modifier.testable(CommunityTags.MODERATION_PICKER_NONE),
            )
        }
    }
}

/** The string suffix for a list's tier: Communities has none. */
private fun tierKey(viewModel: CommunitiesViewModel): String = when {
    viewModel.tier == CommunityRoom.TIER_AFFILIATIONS -> "_affiliations"
    else -> ""
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreateCommunityCard(
    tierKey: String,
    contacts: List<Contact>,
    /** 0.5.218+: a room is founded by its founder alone, and the others are invited (CSD-106). */
    foundAlone: Boolean,
    busy: Boolean,
    onCreate: (name: String, members: List<String>, protocol: String?) -> Unit,
    onCancel: () -> Unit,
    /** Which mesh the node is on. The rule is chosen only on edition 1; edition 2 runs its own, and unread offers none. */
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN,
    /** The card's own words for what is founded: "New group" under the destinations shell. Null is the tier's title. */
    title: String? = null,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val chooseRule = edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1
    // What was typed and picked outlives the card's place in a list: scrolled out of view, a card is taken apart.
    var name by rememberSaveable { mutableStateOf("") }
    var members by rememberSaveable(stateSaver = listSaver(save = { it.toList() }, restore = { it.toSet() })) { mutableStateOf(setOf<String>()) }
    var choice by rememberSaveable { mutableStateOf("founder_only") }
    var quorumM by rememberSaveable { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    // A node of edition 2 seats the founder alone, whatever is known of its invitations (CSD-102 `found_alone`).
    val alone = foundAlone || edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2
    val heading = title ?: s("community_create_title$tierKey")
    val protocol = if (chooseRule) CommunitiesViewModel.protocolFor(choice, quorumM.toIntOrNull(), members.size) else null
    val quorumIncomplete = chooseRule && choice == "quorum" && protocol == null

    CardShell(tag = CommunityTags.CREATE_CARD, accent = t.brand) {
        Text(heading, style = type.title, color = t.ink)
        Spacer(Modifier.height(6.dp))
        FieldRow(
            label = s("community_create_name"),
            divider = false,
            // At most the 200 characters the node takes: a longer name is refused as if there were none (CSD-102 §3.1).
            input = { CirisTextField(tag = CommunityTags.CREATE_NAME, value = name, onValueChange = { name = it.take(200) }, enabled = !busy) },
        )
        ai.ciris.mobile.shared.ui.components.OwnNameLine()
        Text(s("community_create_members"), style = type.label, color = t.mute)
        if (edition == ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN) {
            // Edition unread: fail closed. No member chips, and the room is founded with the name alone.
        } else if (alone) {
            // persist seats only who signed the founding record, and this node
            // signs it with the founder alone (`membership.founding_member_unsigned`).
            val text = localizedString("membership.founding_member_unsigned")
            Text(text, style = type.body, color = t.dim, modifier = Modifier.testable(InviteTags.FOUND_ALONE_COMMUNITY, text))
        } else if (contacts.isEmpty()) {
            Text(s("community_create_members_none"), style = type.body, color = t.dim)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in contacts) {
                    val on = c.keyId in members
                    Chip(ChipSpec(
                        label = nameOf(c.keyId, contacts),
                        tag = CommunityTags.createMember(c.keyId),
                        kind = ChipKind.FILTER,
                        selected = on,
                        onClick = { members = if (on) members - c.keyId else members + c.keyId },
                    ))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) {
            Text(s("community_found_node_rule"), style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_found_node_rule"))
        }
        if (chooseRule) Text(s("community_create_rule"), style = type.label, color = t.mute)
        if (chooseRule) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (p in listOf("founder_only", "unanimous", "majority", "quorum")) {
                Chip(ChipSpec(
                    label = s("community_protocol_$p"),
                    tag = CommunityTags.protocolOption(p),
                    kind = ChipKind.CHOICE,
                    selected = choice == p,
                    onClick = { choice = p },
                ))
            }
        }
        if (chooseRule) Text(s("community_protocol_${choice}_body"), style = type.body, color = t.dim)
        if (chooseRule && choice == "quorum") {
            FieldRow(
                label = s("community_create_quorum_m", "n", (members.size + 1).toString()),
                divider = false,
                input = { CirisTextField(tag = CommunityTags.CREATE_QUORUM_M, value = quorumM, onValueChange = { quorumM = it.filter(Char::isDigit) }, enabled = !busy) },
            )
        }
        Spacer(Modifier.height(10.dp))
        // Why "Found it" is disabled, drawn only while it is.
        if (!busy && name.isBlank()) Text(localizedString("community.name_empty"), style = type.body, color = t.mute)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CirisTextButton(localizedString("mobile.confirm_cancel"), tag = "btn_community_create_cancel", onClick = onCancel)
            CirisButton(
                label = s("community_create_submit"),
                tag = CommunityTags.CREATE_SUBMIT,
                enabled = !busy && name.isNotBlank() && !quorumIncomplete,
                onClick = { asking = true },
            )
        }
    }
    if (asking) {
        // Founding is the first row of the group's roster, and that is always confirmed (CSD-102 §2.1).
        val seated = foundMembers(edition, foundAlone, members)
        val who = if (seated.isEmpty()) localizedString("membership.founding_member_unsigned") else seated.map { nameOf(it, contacts) }.joinToString(", ")
        val rule = if (chooseRule) s("community_protocol_${choice}_body") else null
        ConfirmSheet(
            title = heading,
            facts = listOf(
                ConfirmFact(s("community_confirm_who"), name.trim()),
                ConfirmFact(s("community_confirm_what"), listOfNotNull(who, rule).joinToString("\n")),
                ConfirmFact(s("community_confirm_signs"), s("community_found_signs")),
            ),
            confirmLabel = s("community_create_submit"),
            tagPrefix = "community_found",
            onConfirm = { asking = false; onCreate(name, seated, protocol) },
            onDismiss = { asking = false },
        )
    }
}

@Composable
private fun CommunityDetailCard(
    communityId: String,
    read: CommunityDetailRead,
    contacts: List<Contact>,
    affiliations: Boolean,
    busy: Boolean,
    pending: CommunityPendingChange?,
    /** Null on one group's page, which is that group's and has nothing to close back to (CSD-103 §1). */
    onClose: (() -> Unit)?,
    onChangeRole: (key: String, role: String) -> Unit,
    onLeave: () -> Unit,
    onDissolve: () -> Unit,
    onOpenModeration: (() -> Unit)?,
    /** The node is on edition 2 (0.6): it runs one rule for every room and the client picks none. */
    editionTwo: Boolean = false,
    /** Edition 1 only: change role and dissolve are not in 0.6.0 (501 `community.changes_not_in_0_6`). */
    governedServed: Boolean = false,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    var roleFor by remember(communityId) { mutableStateOf<String?>(null) }
    var roleText by remember(communityId) { mutableStateOf("") }
    var dissolving by remember(communityId) { mutableStateOf(false) }

    CardShell(tag = CommunityTags.DETAIL) {
        Column(Modifier.fillMaxWidth().testable(CommunityTags.DETAIL_STATE, communityDetailState(read))) {
        when (read) {
            CommunityDetailRead.NotAsked, CommunityDetailRead.Loading ->
                StateBlock(ListState.Loading, tag = CommunityTags.DETAIL_LOADING, inline = true)
            CommunityDetailRead.NotFound -> StateBlock(
                ListState.Empty(s("community_detail_not_found"), glyph = GlyphName.INFO),
                tag = CommunityTags.DETAIL_NOT_FOUND, inline = true,
            )
            is CommunityDetailRead.Failed -> CommunityFailureBlock(read.failure, CommunityTags.DETAIL_ERROR, CommunityTags.DETAIL_NOT_ON_THIS_NODE)
            is CommunityDetailRead.Loaded -> {
                val room = read.room
                Text(
                    room.name.ifBlank { s("chat_title_fallback") }, style = type.title, color = t.ink,
                    modifier = Modifier.testable(CommunityTags.DETAIL_NAME, room.name),
                )
                if (editionTwo) {
                    // The node's own rule, in words: the threshold is the kernel's and the client keeps no copy.
                    Text(s("community_protocol_majority_node_body"), style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_rule_node_body"))
                    // The kernel's own count, as the node sent it; a node that sends none keeps the words-only line.
                    room.removal?.let { r ->
                        val line = r.voicesNeeded?.let { s("community_removal_voices_needed", "n", it.toString()) } ?: s("community_removal_cannot_conclude")
                        Text(line, style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_removal_voices", line))
                    }
                } else {
                    FieldRow(label = s("community_detail_rule"), value = room.consensusProtocol, mono = true, tag = CommunityTags.DETAIL_PROTOCOL)
                    Text(s("community_protocol_${protocolFamily(room.consensusProtocol)}_body"), style = type.body, color = t.dim)
                }
                FieldRow(label = s("community_detail_my_role"), value = room.myRole ?: "—", tag = CommunityTags.DETAIL_MY_ROLE)
                FieldRow(label = s("community_detail_members"), value = room.memberCount.toString(), tag = CommunityTags.DETAIL_COUNT, divider = false)

                if (affiliations) {
                    Text(
                        s("community_affiliations_terms_unavailable"), style = type.body, color = t.dim,
                        modifier = Modifier.testable(CommunityTags.TERMS_UNAVAILABLE).padding(vertical = 6.dp),
                    )
                }

                // ── Roles: the roster's word. Moderation is a duty, never a role (CC 4.5.5). ──
                Spacer(Modifier.height(8.dp))
                Text(s("community_detail_roles"), style = type.label, color = t.mute)
                for (m in room.members) {
                    ItemRow(
                        glyph = if (m.role == "founder") GlyphName.KEY else GlyphName.PERSON,
                        title = nameOf(m.contactKey, contacts),
                        meta = m.role,
                        tag = CommunityTags.roleRow(m.keyId),
                        trailing = if (!governedServed) null else ({
                            Chip(ChipSpec(
                                label = s("community_role_change"),
                                tag = CommunityTags.roleEdit(m.keyId),
                                kind = ChipKind.CHOICE,
                                onClick = { roleFor = m.keyId; roleText = m.role },
                            ))
                        }),
                    )
                }
                if (!governedServed && editionTwo) {
                    // Said once, in place of the doors: this node does not change a role or dissolve a room. While the
                    // node's edition isn't known, nothing is said of what it does.
                    Text(s("community_governed_pending"), style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_governed_pending"))
                }
                roleFor?.takeIf { governedServed }?.let { key ->
                    FieldRow(
                        label = s("community_role_for", "who", nameOf(key, contacts)),
                        divider = false,
                        input = { CirisTextField(tag = CommunityTags.ROLE_INPUT, value = roleText, onValueChange = { roleText = it }, enabled = !busy) },
                    )
                    Text(s("community_role_body"), style = type.body, color = t.dim)
                    if (!busy && roleText.isBlank()) Text(s("community_role_blank"), style = type.body, color = t.mute)
                    CirisButton(
                        label = s("community_role_submit"),
                        tag = CommunityTags.ROLE_SUBMIT,
                        enabled = !busy && roleText.isNotBlank(),
                        onClick = { onChangeRole(key, roleText); roleFor = null },
                    )
                }

                // ── Moderators: shown, and acted through CSD-065, never rebuilt here. ──
                Spacer(Modifier.height(8.dp))
                Text(s("community_detail_moderators"), style = type.label, color = t.mute)
                // Unreadable and none are two facts (CIRISServer#688): the first is
                // said in the danger tone, never as the "nobody" sentence.
                when (val shown = moderatorsShown(room)) {
                    ModeratorsShown.Unreadable -> Text(
                        s("community_moderators_unreadable"), style = type.body, color = t.danger,
                        modifier = Modifier.testable(CommunityTags.MODERATORS_UNREADABLE),
                    )
                    ModeratorsShown.NotSent -> Text(
                        s("community_moderators_not_sent"), style = type.body, color = t.dim,
                        modifier = Modifier.testable(CommunityTags.MODERATORS_NOT_SENT),
                    )
                    ModeratorsShown.None -> Text(s("community_moderators_none"), style = type.body, color = t.dim, modifier = Modifier.testable(CommunityTags.MODERATORS_NONE))
                    is ModeratorsShown.Holders -> for (k in shown.keys) {
                        // A holder is named as the member rows name them: by the person a member key stands for
                        // (`person`), so the owner's own row reads the owner's name here too, not the room's label.
                        val who = room.members.firstOrNull { it.keyId == k }?.contactKey ?: k
                        ItemRow(glyph = GlyphName.SAFETY, title = nameOf(who, contacts), meta = shortKey(k), tag = CommunityTags.moderatorRow(k))
                    }
                }
                Text(
                    s("community_appoint_unavailable"), style = type.body, color = t.mute,
                    modifier = Modifier.testable(CommunityTags.APPOINT_UNAVAILABLE),
                )
                if (onOpenModeration != null) {
                    CirisTextButton(s("community_open_moderation"), tag = CommunityTags.OPEN_MODERATION, onClick = onOpenModeration)
                }

                // ── Leaving and dissolving ──
                Spacer(Modifier.height(8.dp))
                // Said only of a change that waits here for signatures; one the node holds has nothing to sign below.
                if (pending != null && CommunitiesViewModel.heldHere(pending)) {
                    Text(s("community_detail_pending_note"), style = type.body, color = t.brand)
                }
                // Leaving is the person's own act and a way out: one press, no sheet in front of it (CC 4.5.13). What it means,
                // and that only a member can add them back, stands beside it before it is pressed.
                Text(s("community_leave_means"), style = type.label, color = t.mute)
                val leaving = s("community_confirm_leave_what")
                Text(leaving, style = type.body, color = t.dim, modifier = Modifier.testable(CommunityTags.LEAVE_NOTE, leaving))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CirisTextButton(s("community_leave"), tag = CommunityTags.LEAVE, enabled = !busy, onClick = onLeave)
                    if (governedServed) CirisTextButton(s("community_dissolve"), tag = CommunityTags.DISSOLVE, enabled = !busy, danger = true, onClick = { dissolving = true })
                }
                if (dissolving) ConfirmSheet(
                    title = s("community_confirm_dissolve_title", "name", room.name),
                    facts = listOf(
                        ConfirmFact(s("community_confirm_who"), room.name.ifBlank { s("chat_title_fallback") }),
                        ConfirmFact(s("community_confirm_what"), s("community_confirm_dissolve_what")),
                        ConfirmFact(s("community_confirm_signs"), s("community_confirm_signs_governed", "rule", room.consensusProtocol)),
                    ),
                    confirmLabel = s("community_confirm_dissolve_go"),
                    destructive = true,
                    tagPrefix = "community_dissolve",
                    onConfirm = { dissolving = false; onDissolve() },
                    onDismiss = { dissolving = false },
                )
            }
        }
        }
        if (onClose != null) CirisTextButton(s("community_detail_close"), tag = CommunityTags.DETAIL_CLOSE, onClick = onClose)
    }
}

/** Who a new room is founded with: nobody but the founder while the edition is unread, on edition 2, or where the others are invited. */
internal fun foundMembers(
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
    foundAlone: Boolean,
    chosen: Set<String>,
): List<String> =
    if (foundAlone || edition != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1) emptyList() else chosen.toList()

/** What the moderators row says. Four facts, four renderings (CSD-102 §3.1). */
sealed interface ModeratorsShown {
    /** The node did not send the list (a list row, or a node that omits it). */
    data object NotSent : ModeratorsShown
    /** The node said it could not read the chain (`moderators_readable: false`, CIRISServer#688). */
    data object Unreadable : ModeratorsShown
    /** Read, and nobody is appointed. */
    data object None : ModeratorsShown
    data class Holders(val keys: List<String>) : ModeratorsShown
}

internal fun moderatorsShown(room: CommunityRoom): ModeratorsShown {
    // 0.6 sends `duty_holders`; the moderators are who holds `moderate`. A map without that entry is "none on record".
    val mods = room.moderators ?: room.dutyHolders?.let { it["moderate"] ?: emptyList() }
    return when {
        room.moderatorsReadable == false -> ModeratorsShown.Unreadable
        mods == null -> ModeratorsShown.NotSent
        mods.isEmpty() -> ModeratorsShown.None
        else -> ModeratorsShown.Holders(mods)
    }
}

/** `founder_only`, `unanimous`, `majority`, `quorum` — the family a declared rule belongs to, for its sentence. */
internal fun protocolFamily(protocol: String): String = when {
    protocol.startsWith("quorum:") -> "quorum"
    protocol in setOf("founder_only", "unanimous", "majority") -> protocol
    else -> "other"
}

/**
 * **The change the room's rule is holding.** The node keeps nothing: the
 * envelope below is the only copy, and it goes to the other signers by
 * whatever channel the people already use. Each signs it on THEIR node
 * (`…/changes/cosign`) and sends back a signature, pasted here; assemble
 * counts them against the rule and applies the change when it is met.
 */
@Composable
private fun PendingChangeCard(
    change: CommunityPendingChange,
    contacts: List<Contact>,
    busy: Boolean,
    onAddSignature: (String) -> Boolean,
    onAssemble: () -> Unit,
    onDiscard: () -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val clipboard = LocalClipboardManager.current
    var sigText by remember { mutableStateOf("") }
    val share = CommunitiesViewModel.shareText(change)
    CardShell(tag = CommunityTags.PENDING, accent = t.brand) {
        Text(s("community_pending_title"), style = type.title, color = t.ink)
        if (!CommunitiesViewModel.heldHere(change)) {
            // 0.6: the node signed this person's voice and sent it on. It sends no count, rule or signer
            // list, so none is drawn ("0 of 0" would read as met). Nothing here to sign or assemble.
            Text(s("community_removal_held"), style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_removal_held"))
            return@CardShell
        }
        Text(
            s("community_pending_count", mapOf("valid" to change.signatures.size.toString(), "required" to change.required.toString())),
            style = type.body, color = t.ink,
            modifier = Modifier.testable(CommunityTags.PENDING_COUNT, "${change.signatures.size}/${change.required}"),
        )
        FieldRow(label = s("community_detail_rule"), value = change.consensusProtocol, mono = true, tag = CommunityTags.PENDING_PROTOCOL)
        FieldRow(
            label = s("community_pending_eligible"),
            value = change.eligibleSigners.joinToString(", ") { nameOf(it, contacts) },
            tag = CommunityTags.PENDING_ELIGIBLE,
        )
        Text(s("community_pending_how"), style = type.body, color = t.dim)
        Text(share, style = type.signed, color = t.mute, maxLines = 4, modifier = Modifier.testable(CommunityTags.PENDING_ENVELOPE, share))
        CirisTextButton(s("community_copy"), tag = CommunityTags.PENDING_COPY, onClick = { clipboard.setText(AnnotatedString(share)) })
        FieldRow(
            label = s("community_pending_signature"),
            divider = false,
            input = { CirisTextField(tag = CommunityTags.PENDING_SIGNATURE, value = sigText, onValueChange = { sigText = it }, enabled = !busy, singleLine = false, mono = true) },
        )
        if (!busy && change.signatures.size < change.required) Text(s("community_pending_short"), style = type.body, color = t.mute)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CirisTextButton(
                s("community_pending_add_signature"), tag = CommunityTags.PENDING_ADD_SIGNATURE,
                enabled = !busy && sigText.isNotBlank(),
                onClick = { if (onAddSignature(sigText)) sigText = "" },
            )
            CirisButton(
                s("community_pending_assemble"), tag = CommunityTags.PENDING_ASSEMBLE,
                enabled = !busy && change.signatures.size >= change.required,
                onClick = onAssemble,
            )
        }
        CirisTextButton(s("community_pending_discard"), tag = CommunityTags.PENDING_DISCARD, danger = true, onClick = onDiscard)
    }
}

/** Sign a change another member built — on this node, with this owner's pen. Nothing is applied here. */
@Composable
private fun CosignCard(
    busy: Boolean,
    cosignature: String?,
    onCosign: (String) -> Unit,
    onDone: () -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val clipboard = LocalClipboardManager.current
    var envelope by remember { mutableStateOf("") }
    CardShell(tag = CommunityTags.COSIGN) {
        Text(s("community_cosign_title"), style = type.title, color = t.ink)
        Text(s("community_cosign_body"), style = type.body, color = t.dim)
        if (cosignature == null) {
            FieldRow(
                label = s("community_cosign_envelope"),
                divider = false,
                input = { CirisTextField(tag = CommunityTags.COSIGN_ENVELOPE, value = envelope, onValueChange = { envelope = it }, enabled = !busy, singleLine = false, mono = true) },
            )
            if (!busy && envelope.isBlank()) Text(s("community_cosign_blank"), style = type.body, color = t.mute)
            CirisButton(
                s("community_cosign_submit"), tag = CommunityTags.COSIGN_SUBMIT,
                enabled = !busy && envelope.isNotBlank(),
                onClick = { onCosign(envelope) },
            )
        } else {
            Text(s("community_cosign_done"), style = type.body, color = t.ok)
            Text(cosignature, style = type.signed, color = t.mute, maxLines = 4, modifier = Modifier.testable(CommunityTags.COSIGNATURE, cosignature))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CirisTextButton(s("community_copy"), tag = CommunityTags.COSIGNATURE_COPY, onClick = { clipboard.setText(AnnotatedString(cosignature)) })
                CirisTextButton(localizedString("common_close"), tag = "btn_community_cosign_close", onClick = { envelope = ""; onDone() })
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// People — who is in each room
// ═════════════════════════════════════════════════════════════════════════════

/**
 * One group's own part of its page (CSD-102, drawn on CSD-103's page, from the read the page asked for): the group's rule,
 * roles, moderators, Moderation, Leave and, where served, Dissolve; and the held change and the co-signature cards a
 * governed room needs. The same cards the Rules hub draws for the room picked there, for this one group.
 */
@Composable
private fun GroupItself(
    viewModel: CommunitiesViewModel,
    group: String,
    read: CommunityDetailRead.Loaded,
    contacts: List<Contact>,
    busy: Boolean,
    pending: CommunityPendingChange?,
    onOpenModeration: ((communityId: String) -> Unit)?,
) {
    val cosignature by viewModel.cosignature.collectAsState()
    val edition = viewModel.edition.collectAsState().value
    val governed = CommunitiesViewModel.governanceServed(edition, viewModel.notIn06.collectAsState().value)
    CommunityDetailCard(
        communityId = group,
        read = read,
        contacts = contacts,
        affiliations = viewModel.tier == CommunityRoom.TIER_AFFILIATIONS,
        busy = busy,
        pending = pending,
        onClose = null,
        onChangeRole = { key, role -> viewModel.changeRole(group, key, role) },
        onLeave = { viewModel.leave(group) },
        onDissolve = { viewModel.dissolve(group) },
        onOpenModeration = onOpenModeration?.let { open -> { open(group) } },
        editionTwo = edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2,
        governedServed = governed,
    )
    // A change held here is copied, signed and applied (edition 1); one the node holds says that it waits.
    pending?.takeIf { governed || !CommunitiesViewModel.heldHere(it) }?.let { p ->
        PendingChangeCard(
            change = p,
            contacts = contacts,
            busy = busy,
            onAddSignature = { text -> viewModel.addSignature(group, text) },
            onAssemble = { viewModel.assemble(group) },
            onDiscard = { viewModel.discardPending(group) },
        )
    }
    if (governed) {
        CosignCard(
            busy = busy,
            cosignature = cosignature,
            onCosign = { text -> viewModel.cosign(group, text) },
            onDone = { viewModel.clearCosignature() },
        )
    }
}

/**
 * One group's page: who is in it, as the fold has it NOW. It is not the group book (CIRISServer#650): who admitted each
 * member, and what changed when, are not served, and this card does not reconstruct them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunityRosterScreen(
    viewModel: CommunitiesViewModel,
    /**
     * THE ONE GROUP THIS PAGE IS FOR (CSD-103 §1; CIRISClient#383): the group whose row on People opened it. The page
     * draws that group alone, from the group's own read: its members, its invitations, Invite or Add, and Remove.
     */
    group: String,
    /**
     * Moderation (CSD-065) for this group, from the group itself on its page (CSD-103 §1, CSD-149 §2.7): handed the
     * group's id, which Moderation's picker preselects. Only on one group's page.
     */
    onOpenModeration: ((communityId: String) -> Unit)? = null,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val selected by viewModel.selected.collectAsState()
    val detail by viewModel.detail.collectAsState()
    // The view model reads one room at a time: what it holds of another room is no answer about this group.
    val read = if (selected == group) detail else CommunityDetailRead.NotAsked
    val contactsRead by viewModel.contactsRead.collectAsState()
    val contacts by viewModel.contacts.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val outcomeOf by viewModel.outcomeOf.collectAsState()
    val refusal by viewModel.refusal.collectAsState()
    val applied by viewModel.applied.collectAsState()
    val pending by viewModel.pending.collectAsState()
    val invites by viewModel.invites.collectAsState()
    val decisions by viewModel.decisions.collectAsState()
    val roomPendingRead by viewModel.roomPending.collectAsState()
    val inviteSupport by viewModel.inviteSupport.collectAsState()
    val inviteNotice by viewModel.inviteNotice.collectAsState()
    val peopleLimit by viewModel.peopleLimit.collectAsState()
    val myKeyId by viewModel.myKeyId.collectAsState()
    var adding by remember(group) { mutableStateOf(false) }
    var addKey by remember(group) { mutableStateOf("") }
    var removing by remember(group) { mutableStateOf<Pair<CommunityRoom, CommunityRoomMember>?>(null) }
    var inviting by remember(group) { mutableStateOf<Pair<CommunityRoom, String>?>(null) }
    var withdrawing by remember(group) { mutableStateOf<Pair<CommunityRoom, ai.ciris.mobile.shared.models.federation.GroupInvite>?>(null) }
    var approvingRow by remember(group) { mutableStateOf<Pair<CommunityRoom, ai.ciris.mobile.shared.models.federation.RoomPendingRow>?>(null) }
    var approving by remember(group) { mutableStateOf<Triple<CommunityRoom, ai.ciris.mobile.shared.models.federation.GroupInvite, ai.ciris.mobile.shared.models.federation.NodeDecision>?>(null) }
    // Counts the presses on Refresh. A quick node answers before the page has drawn that it is asking, and the same group is
    // then no news to the reads that follow it.
    var refreshed by remember(group) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val gone = CommunitiesViewModel.goneBecause(read)

    LaunchedEffect(group) { viewModel.openGroup(group) }
    LaunchedEffect(group) { viewModel.followSeating(group) }
    DisposableEffect(group) { onDispose { viewModel.closeGroup(group) } }

    Column(Modifier.fillMaxSize().testable(CommunityTags.ROSTER)) {
        // What an act came to, and only an act done to this group. It stands above what scrolls: Remove and Leave are pressed
        // further down than the first screenful.
        if (outcomeOf == group && (refusal != null || applied != null || inviteNotice != null)) Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
        ) {
            RefusalLine(refusal)
            // The page says by itself that the person left only where the node still knows that they did.
            AppliedLine(applied, onItsPage = gone == CommunitiesViewModel.LEFT)
            val carryUntil = readableTime(viewModel.inviteCarryUntil.collectAsState().value)
            inviteNotice?.let { n ->
                val text = if (n == CommunitiesViewModel.NOTICE_INVITED && carryUntil != null) {
                    // The time comes from the node's answer, never a fixed lifetime (CSD-106).
                    s("invites_notice_invited_until", "time", carryUntil)
                } else s(when (n) {
                    CommunitiesViewModel.NOTICE_WITHDRAWN -> "invites_notice_withdrawn"
                    CommunitiesViewModel.NOTICE_SEATED -> "invites_notice_seated"
                    CommunitiesViewModel.NOTICE_SEAT_AWAITING -> "invites_notice_seat_awaiting"
                    else -> "invites_notice_invited"
                })
                Text(text, style = type.body, color = t.ok, modifier = Modifier.testable(CommunityTags.ROSTER_NOTICE, text))
            }
        }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberTestableScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        // ONE TITLE (CSD-149 §2.1, 1): the shell's top bar names the page, with the group's name; the page draws no
        // heading of its own.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            CirisTextButton(localizedString("common_refresh"), tag = CommunityTags.ROSTER_REFRESH, onClick = { refreshed++; viewModel.openGroup(group) })
        }
        // The two standing notes: plain sentences that name no repository and no issue. The first only where somebody was
        // added after the founding and can't read yet: a node from 0.6 on dates no member, and lets a new one read.
        if ((read as? CommunityDetailRead.Loaded)?.room?.let { r -> r.members.any { CommunitiesViewModel.addedAfterFounding(it, r) == true } } == true) {
            Text(s("group_page_late_note"), style = type.body, color = t.dim, modifier = Modifier.testable(CommunityTags.LIMIT_WIDENED))
        }
        Text(s("group_page_history_note"), style = type.body, color = t.mute, modifier = Modifier.testable(CommunityTags.GROUP_BOOK))

        // What the group's own read came to and, once it is here, the group: one container that says the read's state.
        Column(
            Modifier.fillMaxWidth().testable(CommunityTags.ROSTER_GROUP_STATE, communityGroupState(read)),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
        when {
            // Not asked yet: nothing is on its way, and nothing is said.
            read == CommunityDetailRead.NotAsked -> Unit
            read == CommunityDetailRead.Loading -> StateBlock(ListState.Loading, tag = CommunityTags.ROSTER_LOADING, inline = true)
            // The person is not in this group (any more), or it is not there: in the sentence of the id the node answered.
            gone != null -> StateBlock(
                ListState.Empty(localizedString(gone), glyph = GlyphName.NEW_GROUP),
                tag = CommunityTags.ROSTER_EMPTY, inline = true,
            )
            read is CommunityDetailRead.Failed -> ReadFailureBlock(
                groupReadFailure(read.failure),
                tagPrefix = "community_roster",
                refusedTag = CommunityTags.ROSTER_ERROR,
                inline = true,
            )
        }

        // The populated state, as one literal tag over the group's section and the group itself.
        if (read is CommunityDetailRead.Loaded) Column(Modifier.fillMaxWidth().testable(CommunityTags.ROSTER_LIST), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val room = read.room
            val roomInvites = invites[room.communityId] ?: GroupInvitesRead.NotAsked
            // Whose row is the reader's own. A group from 0.6 on names their key in it; before, the node says it with the
            // invitations, or its owner's key is asked for with them. Until then no row offers Remove: the node takes a
            // removal of oneself for leaving.
            val me = viewerOf(roomInvites, myKeyId)
            val readerKnown = room.myKeyId != null || me != null || (roomInvites != GroupInvitesRead.NotAsked && roomInvites != GroupInvitesRead.Loading)
            CardShell(tag = CommunityTags.rosterSection(room.communityId)) {
                Text(
                    membersAndRole(room.memberCount, room.myRole),
                    style = type.body, color = t.dim,
                )
                // A member row shows a name, and its key's fragment only where that tells rows apart
                // (no known name, or a name another member shares).
                val keyed = rowsThatShowTheirKey(room.members.map { knownNameOf(it.contactKey, contacts) })
                for ((memberIndex, m) in room.members.withIndex()) {
                    val late = CommunitiesViewModel.addedAfterFounding(m, room) == true
                    // A removal of this member the node holds (the client lead's ruling, CIRISClient#605): flagged on
                    // the row with the voices as the room's pending list sent them, and how many the rule needs as
                    // the room row counted it. Remove is not offered again while it waits; CSD-121 has no act that
                    // adds a voice to a held removal, so nothing is offered in its place.
                    val wait = ai.ciris.mobile.shared.viewmodels.removalWait(roomPendingRead[room.communityId], m.keyId)
                    val removalFlags = if (wait !is ai.ciris.mobile.shared.viewmodels.RemovalWait.Waiting) emptyList() else listOfNotNull(
                        RowFlag(s("community_member_removal_waiting"), tag = CommunityTags.memberRemoval(room.communityId, m.keyId), tone = Tone.DANGER),
                        wait.voices.takeIf { it.isNotEmpty() }?.let { v ->
                            RowFlag(
                                localizedString("mobile.accord_halt_signers", "signers", v.joinToString(", ") { nameOf(it, contacts) }),
                                tag = CommunityTags.memberRemovalVoices(room.communityId, m.keyId), tone = Tone.DIM,
                            )
                        },
                        room.removal?.voicesNeeded?.let { n ->
                            RowFlag(s("community_removal_voices_needed", "n", n.toString()), tag = CommunityTags.memberRemovalNeeded(room.communityId, m.keyId), tone = Tone.DIM)
                        },
                        RowFlag(s("community_member_removal_others"), tag = CommunityTags.memberRemovalOthers(room.communityId, m.keyId), tone = Tone.DIM),
                    )
                    ItemRow(
                        glyph = if (m.role == "founder") GlyphName.KEY else GlyphName.PERSON,
                        title = nameOf(m.contactKey, contacts),
                        meta = if (memberIndex in keyed) shortKey(m.keyId, head = 16, tail = 0) else null,
                        chips = listOf(ChipSpec(m.role, tone = if (m.role == "founder") Tone.BRAND else Tone.INK)),
                        flags = (if (late) listOf(RowFlag(s("community_member_late"), tag = CommunityTags.memberLate(room.communityId, m.keyId), tone = Tone.DIM)) else emptyList()) + removalFlags,
                        tag = CommunityTags.member(room.communityId, m.keyId),
                        trailing = if (!readerKnown || isOwnRow(room, m, me) || !wait.removeOffered) null else ({
                            Chip(ChipSpec(
                                label = s("community_member_remove"),
                                tag = CommunityTags.memberRemove(room.communityId, m.keyId),
                                kind = ChipKind.CHOICE,
                                tone = Tone.DANGER,
                                // One act at a time, as every other control of the page: what comes back is said of the act it answers.
                                onClick = if (busy) null else ({ removing = room to m }),
                            ))
                        }),
                    )
                }
                // Invitations (CSD-106): read once the group is here, drawn under its members
                // and never counted as one of them.
                val rosterEdition = viewModel.edition.collectAsState().value
                val goneIds = viewModel.notIn06.collectAsState().value
                LaunchedEffect(room.communityId, rosterEdition, refreshed) {
                    viewModel.awaitEdition()
                    // It has just come: this runs anew with it.
                    if (viewModel.edition.value != rosterEdition) return@LaunchedEffect
                    viewModel.loadInvites(room.communityId)
                    viewModel.loadDecisions(room.communityId)
                }
                val roomDecisions = decisions[room.communityId] ?: ai.ciris.mobile.shared.viewmodels.DecisionsRead.NotAsked
                Column(Modifier.fillMaxWidth().rosterInvitesRoot(roomInvites, rosterEdition)) {
                PendingInvites(
                    read = roomInvites,
                    ownerKeyId = myKeyId,
                    quorum = protocolFamily(room.consensusProtocol) != "founder_only",
                    busy = busy,
                    nameOf = { nameOf(it, contacts) },
                    edition = rosterEdition,
                    withdrawGone = ai.ciris.mobile.shared.api.NotIn06.INVITE_WITHDRAW in goneIds,
                    onWithdraw = { inv -> withdrawing = room to inv },
                    // A room's accepted invitee is seated through the node's
                    // decision queue (`/v1/self/decisions`): the node says who
                    // may approve and how many voices the rule needs. Where the
                    // queue was not read, the old line stands.
                    onSeat = null,
                    seatLimit = s("invites_community_seat_limit"),
                    seatStatusOf = { inv -> ai.ciris.mobile.shared.viewmodels.seatStatus(inv, roomDecisions) },
                    onApprove = { d, inv -> approving = Triple(room, inv, d) },
                    joiningOpen = (roomPendingRead[room.communityId] as? ai.ciris.mobile.shared.viewmodels.RoomPendingRead.Loaded)?.widenings.orEmpty().isNotEmpty(),
                    onInviteAgain = { inv -> viewModel.clearOutcome(); inviting = room to inv.inviteeKeyId },
                )
                }
                // Edition 2: the held seats are the room's own pending widenings, one row each.
                if (rosterEdition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) {
                    RoomPendingRows(
                        communityId = room.communityId,
                        read = roomPendingRead[room.communityId] ?: ai.ciris.mobile.shared.viewmodels.RoomPendingRead.NotAsked,
                        busy = busy,
                        nameOf = { nameOf(it, contacts) },
                        onApprove = { row -> approvingRow = room to row },
                        onReload = { viewModel.loadRoomPending(room.communityId) },
                    )
                }
                // A failed read of the queue draws a line and a way to ask again, never nothing.
                if (roomDecisions is ai.ciris.mobile.shared.viewmodels.DecisionsRead.Failed) {
                    val failedLine = s("invites_seat_read_failed")
                    Text(failedLine, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.testable(InviteTags.SEAT_READ_FAILED, failedLine))
                    CirisTextButton(
                        s("invites_seat_reload"), tag = InviteTags.seatReload(room.communityId),
                        onClick = { viewModel.loadDecisions(room.communityId) }, enabled = !busy,
                    )
                }
                val legacy = inviteSupport == InviteSupport.LEGACY
                val openInvitations = (roomInvites as? GroupInvitesRead.Loaded)?.invites.orEmpty()
                    .count { it.state == InviteState.PENDING || it.state == InviteState.ACCEPTED }
                val full = CommunitiesViewModel.roomIsFull(room, openInvitations, peopleLimit)
                if (full) {
                    // A full room offers no Invite: the node would refuse it, and the line says why.
                    // "Two people for now" only where the limit IS two; a larger room is just full.
                    val text = localizedString(CommunitiesViewModel.fullRoomLine(room, peopleLimit))
                    Text(text, style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_room_full_" + room.communityId, text))
                } else if (adding) {
                    // The picker is the first thing drawn: the person's contacts, each by name with its short
                    // key under it. Typing a full key is the fallback beneath it, for someone who is not a
                    // contact yet (CSD-102 section 3). A contacts read that failed says so, with a retry.
                    val asked = (roomInvites as? GroupInvitesRead.Loaded)?.invites.orEmpty()
                        .filter { (it.state == InviteState.PENDING && !it.yesLapsed) || it.state == InviteState.ACCEPTED }
                        .map { it.inviteeKeyId }.toSet()
                    val candidates = contacts.filter { c -> room.members.none { it.keyId == c.keyId || it.contactKey == c.keyId } && c.keyId !in asked }
                    when (contactsRead) {
                        InviteContactsRead.NOT_ASKED, InviteContactsRead.LOADING ->
                            Text(s("community_add_contacts_loading"), style = type.body, color = t.dim, modifier = Modifier.testable(CommunityTags.ADD_CONTACTS_LOADING))
                        InviteContactsRead.FAILED -> {
                            Text(s("community_add_contacts_failed"), style = type.body, color = t.danger, modifier = Modifier.testable(CommunityTags.ADD_CONTACTS_FAILED))
                            CirisTextButton(s("community_add_contacts_retry"), tag = CommunityTags.ADD_CONTACTS_RETRY, onClick = { viewModel.retryContacts() })
                        }
                        InviteContactsRead.LOADED ->
                            if (candidates.isEmpty()) {
                                Text(s("community_add_no_candidates"), style = type.body, color = t.dim, modifier = Modifier.testable(CommunityTags.ADD_NO_CANDIDATES))
                            } else {
                                for (c in candidates) {
                                    ItemRow(
                                        glyph = GlyphName.IDENTITY,
                                        glyphTint = if (addKey == c.keyId) t.brand else t.dim,
                                        title = nameOf(c.keyId, contacts),
                                        meta = shortKey(c.keyId, head = 12, tail = 0),
                                        secondary = if (addKey == c.keyId) s("community_add_selected") else null,
                                        tag = CommunityTags.addContact(c.keyId),
                                        onClick = { addKey = c.keyId },
                                    )
                                }
                            }
                    }
                    FieldRow(
                        label = s("community_add_type_key"),
                        divider = false,
                        input = { CirisTextField(tag = CommunityTags.ADD_KEY, value = addKey, onValueChange = { addKey = it }, enabled = !busy, mono = true) },
                    )
                    Text(
                        s(when {
                            legacy -> "community_add_body"
                            // From 0.6 on a node invites the person's contacts only (`community.not_a_contact`).
                            rosterEdition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2 -> "invites_community_add_body_contact"
                            else -> "invites_community_add_body"
                        }),
                        style = type.body, color = t.dim,
                    )
                    // Why the button is disabled, drawn only while it is.
                    if (!busy && addKey.isBlank()) Text(s("community_add_key_needed"), style = type.body, color = t.mute)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CirisTextButton(localizedString("mobile.confirm_cancel"), tag = "btn_community_add_member_cancel", onClick = { adding = false; addKey = "" })
                        CirisButton(
                            s(if (legacy) "community_add_submit" else "invites_community_invite_submit"), tag = CommunityTags.ADD_SUBMIT,
                            enabled = !busy && addKey.isNotBlank(),
                            onClick = {
                                // The node decides the door: an invitation (behind its own confirm, with this
                                // control open under it) on 0.5.218+, the direct add on a node without the
                                // invites route.
                                if (legacy) {
                                    viewModel.addMember(room.communityId, addKey)
                                    adding = false; addKey = ""
                                } else inviting = room to addKey.trim()
                            },
                        )
                    }
                } else if (!room.isPair) {
                    // A pair room's roster is fixed (community.pair_room_fixed): no Add, no Invite.
                    CirisTextButton(
                        s(if (legacy) "community_add_open" else "invites_invite_open"), tag = CommunityTags.addOpen(room.communityId),
                        onClick = { viewModel.clearOutcome(); adding = true; addKey = "" },
                    )
                }
            }
            // THE GROUP ITSELF, on its one page (CSD-103 §1; CSD-149 §2.7, "the group's one page"): its rule, its roles and
            // moderators, the change its rule is holding, Moderation, and Leave, each CSD-102's, under the members. This
            // page is the shell's one door to them (CIRISClient#547).
            GroupItself(viewModel, group, read, contacts, busy, pending[group], onOpenModeration)
        }
        }
        }
    }

    removing?.let { (room, m) ->
        ConfirmSheet(
            title = s("community_confirm_remove_title", "who", nameOf(m.contactKey, contacts)),
            facts = listOf(
                // "Which room": the room; the title names the person.
                ConfirmFact(s("community_confirm_who"), room.name.ifBlank { s("chat_title_fallback") }),
                ConfirmFact(s("community_confirm_what"), s("community_confirm_remove_what")),
                ConfirmFact(s("community_confirm_signs"), s("community_confirm_signs_governed", "rule", room.consensusProtocol)),
            ),
            confirmLabel = s("community_confirm_remove_go"),
            destructive = true,
            tagPrefix = "community_remove",
            onConfirm = { removing = null; viewModel.removeMember(room.communityId, m.keyId) },
            onDismiss = { removing = null },
        )
    }

    inviting?.let { (room, key) ->
        val who = nameOf(key, contacts)
        val roomName = room.name.ifBlank { s("chat_title_fallback") }
        ConfirmSheet(
            title = s("invites_community_invite_title", mapOf("name" to who, "room" to roomName)),
            facts = listOf(
                // "Which room": the room; the title names the person ("Invite Sam to Book club?").
                ConfirmFact(s("community_confirm_who"), roomName),
                // What changes includes what they can read: the roster decides read access (CC 5.2), so a late
                // joiner gets earlier rows. A ConfirmSheet has three fact slots, so it is one fact (CSD/5 slots).
                ConfirmFact(s("community_confirm_what"), s("invites_community_invite_what") + " " + s("invites_community_invite_reads")),
                ConfirmFact(s("community_confirm_signs"), s("invites_community_signs", "rule", room.consensusProtocol)),
            ),
            confirmLabel = s("invites_confirm_send"),
            tagPrefix = InviteTags.COMMUNITY_CONFIRM_INVITE,
            onConfirm = {
                inviting = null
                scope.launch {
                    // The control under the sheet closes when the node has answered, or has not (CSD-103). One that was given
                    // up meanwhile, or that names somebody else by now, is the person's next act and stays as it is.
                    viewModel.invite(room.communityId, key).join()
                    if (addKey.trim() == key) { adding = false; addKey = "" }
                }
            },
            onDismiss = { inviting = null },
        )
    }

    withdrawing?.let { (room, inv) ->
        val who = nameOf(inv.inviteeKeyId, contacts)
        ConfirmSheet(
            title = s("invites_withdraw_title", "name", who),
            facts = listOf(
                // "Which room": the room; the title names the person.
                ConfirmFact(s("community_confirm_who"), room.name.ifBlank { s("chat_title_fallback") }),
                ConfirmFact(s("community_confirm_what"), s("invites_withdraw_what")),
                ConfirmFact(s("community_confirm_signs"), s("invites_signs_proposer")),
            ),
            confirmLabel = s("invites_confirm_withdraw"),
            destructive = true,
            tagPrefix = InviteTags.COMMUNITY_CONFIRM_WITHDRAW,
            onConfirm = { withdrawing = null; viewModel.withdrawInvite(room.communityId, inv.proposalId) },
            onDismiss = { withdrawing = null },
        )
    }

    approvingRow?.let { (room, row) ->
        SeatApproveConfirm(
            name = row.member?.let { nameOf(it, contacts) } ?: s("invites_seat_unnamed"),
            key = row.member?.let { keyOfUnnamed(it, contacts) },
            room = room.name.ifBlank { s("chat_title_fallback") },
            required = null,
            onConfirm = { approvingRow = null; viewModel.voiceRoomPending(room.communityId, row.row) },
            onDismiss = { approvingRow = null },
        )
    }

    approving?.let { (room, inv, d) ->
        SeatApproveConfirm(
            name = nameOf(inv.inviteeKeyId, contacts),
            key = keyOfUnnamed(inv.inviteeKeyId, contacts),
            room = room.name.ifBlank { s("chat_title_fallback") },
            required = d.required,
            onConfirm = { approving = null; viewModel.approveSeat(room.communityId, d.decisionId) },
            onDismiss = { approving = null },
        )
    }
}
