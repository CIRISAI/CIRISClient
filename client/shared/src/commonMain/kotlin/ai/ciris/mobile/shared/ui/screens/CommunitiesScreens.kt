package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.CommunityPendingChange
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.knownName
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.platform.testable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
    const val ROSTER_NOT_ON_THIS_NODE = "community_roster_not_on_this_node"
    /** The populated state: the column of per-room sections, present only when there is at least one. */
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

    // ── Chats: the rooms ──
    const val CHATS = "screen_community_chats"
    const val CHATS_LIST = "community_chats_list"
    const val CHATS_LOADING = "community_chats_loading"
    const val CHATS_EMPTY = "community_chats_empty"
    const val CHATS_ERROR = "community_chats_error"
    const val CHATS_NOT_ON_THIS_NODE = "community_chats_not_on_this_node"
    const val CHATS_REFRESH = "btn_community_chats_refresh"
    fun chatRow(id: String) = "community_chat_row_${slug(id)}"
    fun chatUnopenable(id: String) = "flag_community_chat_room_unopenable_${slug(id)}"
    fun chatNotAContact(id: String) = "txt_community_chats_not_a_contact.${slug(id)}"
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

// ═════════════════════════════════════════════════════════════════════════════
// The list read, drawn the same way on all three cards
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Draws the list read's non-populated states and returns the rooms when there
 * are some. Loading, empty, a failed read and a node without the route are
 * four blocks with four tags; none of them is ever the empty sentence for
 * another.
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
    CommunityListRead.NotAsked, CommunityListRead.Loading -> {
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
                    // The generic sentence blames a key record; this read is the room list.
                    "chat.store_unavailable" -> s("community_list_store_unavailable")
                    else -> localizedString(id)
                },
                body = s("community_read_failed_body"),
                detail = failure.detail,
            ),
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

/** The node's refusal of an act, by its id, with the node's English under it. */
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
    StateBlock(
        ListState.Error(
            // An id with no English is never drawn raw: the node's own sentence, then the generic line.
            title = refusal.reasonId?.let { id -> localizedString(id).takeIf { it != id } }
                // A bare 404 on a write: this node does not serve that change (not "the node refused").
                ?: if (refusal.statusCode == 404) s("community_write_not_served") else s("community_act_failed"),
            detail = refusal.detail?.takeIf { it.isNotBlank() },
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

@Composable
internal fun AppliedLine(op: String?) {
    op ?: return
    val t = CirisTheme.tokens
    Text(
        // "Done: create." named the wire's word for it (CIRISClient#423).
        if (op == "create") s("community_applied_create") else s("community_applied", "op", op),
        style = CirisTheme.type.body,
        color = t.ok,
        modifier = Modifier.testable(CommunityTags.APPLIED, op).padding(vertical = 4.dp),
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
    val founding = invitations?.support?.collectAsState()?.value ?: InviteSupport.UNKNOWN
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
        val rooms = roomsOrState(
            read = read,
            rooms = { CommunitiesViewModel.roomsFor(it, viewModel.tier, includePairs = false) },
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
            // A held change to copy, sign and apply, and a card to sign one someone sent, are not in 0.6.0.
            if (governedNow) pending[id]?.let { p ->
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
                onClick = { viewModel.clearRefusal(); viewModel.consumeApplied(); createOpen = true },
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
    var name by remember { mutableStateOf("") }
    var members by remember { mutableStateOf(setOf<String>()) }
    var choice by remember { mutableStateOf("founder_only") }
    var quorumM by remember { mutableStateOf("") }
    val protocol = if (chooseRule) CommunitiesViewModel.protocolFor(choice, quorumM.toIntOrNull(), members.size) else null
    val quorumIncomplete = chooseRule && choice == "quorum" && protocol == null

    CardShell(tag = CommunityTags.CREATE_CARD, accent = t.brand) {
        Text(title ?: s("community_create_title$tierKey"), style = type.title, color = t.ink)
        Spacer(Modifier.height(6.dp))
        FieldRow(
            label = s("community_create_name"),
            divider = false,
            input = { CirisTextField(tag = CommunityTags.CREATE_NAME, value = name, onValueChange = { name = it }, enabled = !busy) },
        )
        Text(s("community_create_members"), style = type.label, color = t.mute)
        if (edition == ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN) {
            // Edition unread: fail closed. No member chips, and the room is founded with the name alone.
        } else if (foundAlone) {
            // persist seats only who signed the founding record, and this node
            // signs it with the founder alone (`membership.founding_member_unsigned`).
            val text = s("invites_found_alone_community")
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
                onClick = { onCreate(name, foundMembers(edition, foundAlone, members), protocol) },
            )
        }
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
    var confirm by remember(communityId) { mutableStateOf<String?>(null) }

    CardShell(tag = CommunityTags.DETAIL) {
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
                if (!governedServed) {
                    // Said once, in place of the doors: this node does not change a role or dissolve a room.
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
                if (pending != null) {
                    Text(s("community_detail_pending_note"), style = type.body, color = t.brand)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CirisTextButton(s("community_leave"), tag = CommunityTags.LEAVE, enabled = !busy, onClick = { confirm = "leave" })
                    if (governedServed) CirisTextButton(s("community_dissolve"), tag = CommunityTags.DISSOLVE, enabled = !busy, danger = true, onClick = { confirm = "dissolve" })
                }
                confirm?.let { which ->
                    val whoSigns = if (editionTwo && which != "leave") s("community_confirm_signs_node")
                    else s("community_confirm_signs_${if (which == "leave") "leave" else "governed"}", "rule", room.consensusProtocol)
                    ConfirmSheet(
                        title = s("community_confirm_${which}_title", "name", room.name),
                        facts = listOf(
                            ConfirmFact(s("community_confirm_who"), room.name.ifBlank { s("chat_title_fallback") }),
                            ConfirmFact(s("community_confirm_what"), s("community_confirm_${which}_what")),
                            ConfirmFact(s("community_confirm_signs"), whoSigns),
                        ),
                        confirmLabel = s("community_confirm_${which}_go"),
                        destructive = true,
                        tagPrefix = "community_$which",
                        onConfirm = { confirm = null; if (which == "leave") onLeave() else onDissolve() },
                        onDismiss = { confirm = null },
                    )
                }
            }
        }
        if (onClose != null) CirisTextButton(s("community_detail_close"), tag = CommunityTags.DETAIL_CLOSE, onClick = onClose)
    }
}

/** Who a new room is founded with: the name alone while the edition is unread or the node seats only the founder. */
internal fun foundMembers(
    edition: ai.ciris.mobile.shared.models.capability.NodeEdition,
    foundAlone: Boolean,
    chosen: Set<String>,
): List<String> =
    if (foundAlone || edition == ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN) emptyList() else chosen.toList()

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
 * One group's own part of its page (CSD-102, drawn on CSD-103's page): the single-room read, with the group's rule,
 * roles, moderators, Moderation, Leave and, where served, Dissolve; and the held change and the co-signature cards a
 * governed room needs. The same cards the Rules hub draws for the room picked there, for this one group.
 */
@Composable
private fun GroupItself(
    viewModel: CommunitiesViewModel,
    group: String,
    contacts: List<Contact>,
    busy: Boolean,
    pending: CommunityPendingChange?,
    onOpenModeration: ((communityId: String) -> Unit)?,
) {
    val detail by viewModel.detail.collectAsState()
    val cosignature by viewModel.cosignature.collectAsState()
    val edition = viewModel.edition.collectAsState().value
    val governed = CommunitiesViewModel.governanceServed(edition, viewModel.notIn06.collectAsState().value)
    LaunchedEffect(group) { viewModel.select(group) }
    CommunityDetailCard(
        communityId = group,
        read = detail,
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
    if (governed) pending?.let { p ->
        PendingChangeCard(
            change = p,
            contacts = contacts,
            busy = busy,
            onAddSignature = { text -> viewModel.addSignature(group, text) },
            onAssemble = { viewModel.assemble(group) },
            onDiscard = { viewModel.discardPending(group) },
        )
    }
    if (governed && detail is CommunityDetailRead.Loaded) {
        CosignCard(
            busy = busy,
            cosignature = cosignature,
            onCosign = { text -> viewModel.cosign(group, text) },
            onDone = { viewModel.clearCosignature() },
        )
    }
}

/**
 * The roster of every room at this tier, as the fold has it NOW. It is not
 * the group book (CIRISServer#650): who admitted each member, and what
 * changed when, are not served, and this card does not reconstruct them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunityRosterScreen(
    viewModel: CommunitiesViewModel,
    /**
     * THE ONE GROUP THIS PAGE IS FOR (CSD-103 §1; CIRISClient#383): the group whose row on People opened it, under
     * the destinations shell. Given, the page draws that group alone: its members, its invitations, Invite or Add,
     * and Remove. Null is today's roster, every room of the tier in its own section (gap `one-group-per-page`).
     */
    group: String? = null,
    /**
     * Moderation (CSD-065) for this group, from the group itself on its page (CSD-103 §1, CSD-149 §2.7): handed the
     * group's id, which Moderation's picker preselects. Only on one group's page.
     */
    onOpenModeration: ((communityId: String) -> Unit)? = null,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val read by viewModel.rooms.collectAsState()
    val contactsRead by viewModel.contactsRead.collectAsState()
    val contacts by viewModel.contacts.collectAsState()
    val busy by viewModel.busy.collectAsState()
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
    var addFor by remember { mutableStateOf<String?>(null) }
    var addKey by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<Pair<CommunityRoom, CommunityRoomMember>?>(null) }
    var inviting by remember { mutableStateOf<Pair<CommunityRoom, String>?>(null) }
    var withdrawing by remember { mutableStateOf<Pair<CommunityRoom, ai.ciris.mobile.shared.models.federation.GroupInvite>?>(null) }
    var approvingRow by remember { mutableStateOf<Pair<CommunityRoom, ai.ciris.mobile.shared.models.federation.RoomPendingRow>?>(null) }
    var approving by remember { mutableStateOf<Triple<CommunityRoom, ai.ciris.mobile.shared.models.federation.GroupInvite, ai.ciris.mobile.shared.models.federation.NodeDecision>?>(null) }

    // One group's page says `gone` only from its own read (CSD-103 §2.1, the group StateBlock: loading until the node
    // answers). The list read is the app's, and it can still hold an answer from before the page opened, taken before
    // the group was made, say; drawn as it is, it says "no room by that name" for a moment before the page's own read
    // lands (the group clip, 2026-12-21). So until that read is back, a group missing from the held answer is loading.
    var ownReadBack by remember { mutableStateOf(group == null) }
    LaunchedEffect(Unit) {
        viewModel.refresh().join()
        ownReadBack = true
    }

    Column(
        modifier = Modifier.fillMaxSize().testable(CommunityTags.ROSTER)
            .verticalScroll(rememberTestableScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            // ONE TITLE (CSD-149 §2.1, 1): one group's page is named once, by the shell's top bar, with the group's
            // name; the page draws no heading of its own. Today's roster keeps its title.
            if (group == null) Text(s("community_roster_title"), style = type.title, color = t.ink, modifier = Modifier.weight(1f))
            else Spacer(Modifier.weight(1f))
            CirisTextButton(localizedString("common_refresh"), tag = CommunityTags.ROSTER_REFRESH, onClick = { viewModel.refresh() })
        }
        // The two standing notes. On one group's page they are plain sentences that name no repository and no issue.
        Text(
            if (group != null) localizedString("mobile.group_page_late_note") else s("community_limit_widened_reads"), style = type.body, color = t.dim,
            modifier = Modifier.testable(CommunityTags.LIMIT_WIDENED),
        )
        Text(
            if (group != null) localizedString("mobile.group_page_history_note") else s("community_group_book_unavailable"), style = type.body, color = t.mute,
            modifier = Modifier.testable(CommunityTags.GROUP_BOOK),
        )
        RefusalLine(refusal)
        AppliedLine(applied)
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
        if (pending.values.any { CommunitiesViewModel.heldHere(it) }) Text(s("community_roster_pending_note"), style = type.body, color = t.brand)

        val heldWithoutGroup = group != null && !ownReadBack && read is CommunityListRead.Loaded &&
            (read as CommunityListRead.Loaded).rooms.none { it.communityId == group && !it.isPair }
        val rooms = roomsOrState(
            read = if (heldWithoutGroup) CommunityListRead.Loading else read,
            // One group's page: that group, whatever its tier (a pair's roster is fixed and has no page, CSD-103 §1).
            // Today's roster: every room of the tier.
            rooms = { all ->
                if (group != null) all.filter { it.communityId == group && !it.isPair }
                else CommunitiesViewModel.rosterRoomsFor(all, viewModel.tier)
            },
            loadingTag = CommunityTags.ROSTER_LOADING,
            // On one group's page this is `gone`: the person is not in the group (any more), or it is not there.
            emptyTag = CommunityTags.ROSTER_EMPTY,
            errorTag = CommunityTags.ROSTER_ERROR,
            notOnThisNodeTag = CommunityTags.ROSTER_NOT_ON_THIS_NODE,
            emptyMessage = if (group != null) localizedString("community.not_found") else s("community_roster_empty"),
        ) ?: return@Column

        // The populated state, as one literal tag over the per-room sections.
        Column(Modifier.fillMaxWidth().testable(CommunityTags.ROSTER_LIST), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (room in rooms) {
            CardShell(tag = CommunityTags.rosterSection(room.communityId)) {
                // On one group's page the top bar already reads the group's name.
                if (group == null) Text(room.name.ifBlank { s("chat_title_fallback") }, style = type.title, color = t.ink)
                Text(
                    membersAndRole(room.memberCount, room.myRole),
                    style = type.body, color = t.dim,
                )
                // One group's page: a member row shows a name, and its key's fragment only where that tells rows apart
                // (no known name, or a name another member shares). Today's roster shows it on every row.
                val keyed = if (group == null) room.members.indices.toSet()
                else rowsThatShowTheirKey(room.members.map { knownNameOf(it.contactKey, contacts) })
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
                        trailing = if (isOwnRow(room, m, myKeyId) || !wait.removeOffered) null else ({
                            Chip(ChipSpec(
                                label = s("community_member_remove"),
                                tag = CommunityTags.memberRemove(room.communityId, m.keyId),
                                kind = ChipKind.CHOICE,
                                tone = Tone.DANGER,
                                onClick = { removing = room to m },
                            ))
                        }),
                    )
                }
                // Invitations (CSD-106): read per room, drawn under its members
                // and never counted as one of them.
                val rosterEdition = viewModel.edition.collectAsState().value
                val goneIds = viewModel.notIn06.collectAsState().value
                LaunchedEffect(room.communityId, rosterEdition) {
                    viewModel.loadInvites(room.communityId)
                    viewModel.loadDecisions(room.communityId)
                }
                val roomInvites = invites[room.communityId] ?: GroupInvitesRead.NotAsked
                val roomDecisions = decisions[room.communityId] ?: ai.ciris.mobile.shared.viewmodels.DecisionsRead.NotAsked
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
                )
                // Edition 2: the held seats are the room's own pending widenings, one row each.
                if (rosterEdition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) {
                    RoomPendingRows(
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
                } else if (addFor == room.communityId) {
                    // The picker is the first thing drawn: the person's contacts, each by name with its short
                    // key under it. Typing a full key is the fallback beneath it, for someone who is not a
                    // contact yet (CSD-102 section 3). A contacts read that failed says so, with a retry.
                    val asked = (roomInvites as? GroupInvitesRead.Loaded)?.invites.orEmpty()
                        .filter { it.state == InviteState.PENDING || it.state == InviteState.ACCEPTED }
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
                    Text(s(if (legacy) "community_add_body" else "invites_community_add_body"), style = type.body, color = t.dim)
                    // Why the button is disabled, drawn only while it is.
                    if (!busy && addKey.isBlank()) Text(s("community_add_key_needed"), style = type.body, color = t.mute)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CirisTextButton(localizedString("mobile.confirm_cancel"), tag = "btn_community_add_member_cancel", onClick = { addFor = null; addKey = "" })
                        CirisButton(
                            s(if (legacy) "community_add_submit" else "invites_community_invite_submit"), tag = CommunityTags.ADD_SUBMIT,
                            enabled = !busy && addKey.isNotBlank(),
                            onClick = {
                                // The node decides the door: an invitation (behind
                                // its own confirm) on 0.5.218+, the direct add on
                                // a node without the invites route.
                                if (legacy) viewModel.addMember(room.communityId, addKey) else inviting = room to addKey.trim()
                                addFor = null; addKey = ""
                            },
                        )
                    }
                } else if (!room.isPair) {
                    // A pair room's roster is fixed (community.pair_room_fixed): no Add, no Invite.
                    CirisTextButton(
                        s(if (legacy) "community_add_open" else "invites_invite_open"), tag = CommunityTags.addOpen(room.communityId),
                        onClick = { viewModel.clearRefusal(); viewModel.consumeApplied(); viewModel.consumeInviteNotice(); addFor = room.communityId; addKey = "" },
                    )
                }
            }
        }
        }
        // THE GROUP ITSELF, on its one page (CSD-103 §1; CSD-149 §2.7, "the group's one page"): its rule, its roles and
        // moderators, the change its rule is holding, Moderation, and Leave, each CSD-102's, under the members. Under
        // the destinations shell this page is the only door to them (CIRISClient#547); the grid's Rules hub keeps its
        // own copy until the grid goes.
        if (group != null && rooms.isNotEmpty()) GroupItself(viewModel, group, contacts, busy, pending[group], onOpenModeration)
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
            onConfirm = { inviting = null; viewModel.invite(room.communityId, key) },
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
            room = room.name.ifBlank { s("chat_title_fallback") },
            required = null,
            onConfirm = { approvingRow = null; viewModel.voiceRoomPending(room.communityId, row.row) },
            onDismiss = { approvingRow = null },
        )
    }

    approving?.let { (room, inv, d) ->
        SeatApproveConfirm(
            name = nameOf(inv.inviteeKeyId, contacts),
            room = room.name.ifBlank { s("chat_title_fallback") },
            required = d.required,
            onConfirm = { approving = null; viewModel.approveSeat(room.communityId, d.decisionId) },
            onDismiss = { approving = null },
        )
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Chats — the rooms you talk in
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Every room at this tier, in two groups that are named apart: the tier's
 * communities, then the chats between two people
 * ([CommunityRoom.isTwoPersonChat]: the node calls the room a pair, or counts
 * exactly two people in it). A chat with one person is not a community, so it
 * is never drawn under that heading (CSD-110 section 2.0); the page itself is
 * "Chats". A pair room opens the chat through its contact (CSD-091); any other
 * room opens BY ID — `GET/POST /v1/chat/{id}/messages` serve N-member rooms
 * (CIRISServer#594), and `POST /v1/chat` is never asked for one. A pair room
 * whose contact this node no longer lists cannot be opened through a contact
 * and says so.
 */
@Composable
fun CommunityChatsScreen(
    viewModel: CommunitiesViewModel,
    onOpenPairChat: (room: CommunityRoom, contact: Contact) -> Unit,
    /** A room of more than two, entered by its id (CSD-091). */
    onOpenRoom: (room: CommunityRoom) -> Unit,
    /** The invitee's inbox (CSD-106): an invitation is shown where its rooms are looked for. */
    invitations: InvitationsViewModel? = null,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val read by viewModel.rooms.collectAsState()
    val contacts by viewModel.contacts.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val refusal by viewModel.refusal.collectAsState()
    val applied by viewModel.applied.collectAsState()
    val founding = invitations?.support?.collectAsState()?.value ?: InviteSupport.UNKNOWN
    val tierKey = tierKey(viewModel)
    var createOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    Column(
        modifier = Modifier.fillMaxSize().testable(CommunityTags.CHATS)
            .verticalScroll(rememberTestableScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            // The page is the Chats tab. "Your communities" heads only the rooms that are communities, below.
            Text(
                localizedString("nav.tab.chats"),
                style = type.title, color = t.ink, modifier = Modifier.weight(1f),
            )
            CirisTextButton(localizedString("common_refresh"), tag = CommunityTags.CHATS_REFRESH, onClick = { viewModel.refresh() })
        }
        invitations?.let { inv -> InvitationsInbox(inv, InboxInvite.KIND_COMMUNITY, hubTier = viewModel.tier, nameOf = { nameOf(it, contacts) }) }
        RefusalLine(refusal)
        AppliedLine(applied)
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
                onClick = { viewModel.clearRefusal(); viewModel.consumeApplied(); createOpen = true },
            )
        }
        val rooms = roomsOrState(
            read = read,
            rooms = { CommunitiesViewModel.roomsFor(it, viewModel.tier, includePairs = true) },
            loadingTag = CommunityTags.CHATS_LOADING,
            emptyTag = CommunityTags.CHATS_EMPTY,
            errorTag = CommunityTags.CHATS_ERROR,
            notOnThisNodeTag = CommunityTags.CHATS_NOT_ON_THIS_NODE,
            emptyMessage = s("community_empty$tierKey"),
        ) ?: return@Column
        Column(Modifier.fillMaxWidth().testable(CommunityTags.CHATS_LIST), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val unnamedTitle = ai.ciris.mobile.shared.ceg.unnamedPersonTitle()
            val roomFallback = s("chat_title_fallback")
            // A name, or the stated fallback: never a key or the room's id (CIRISClient#414). Two rows that
            // would read the same carry the head of the person's (or the room's) key beside the name (#380).
            val titles = CommunitiesViewModel.tellApart(
                rooms.map { room ->
                    val contact = CommunitiesViewModel.chatContact(room, contacts)
                    val shown = CommunitiesViewModel.chatRowTitle(room, contact)
                        ?: if (room.isPair || contact != null) unnamedTitle else roomFallback
                    Pair(shown, contact?.keyId ?: room.chatWith ?: room.communityId)
                },
            )
            // The list is in two groups, communities first (roomsFor's order). Each group is headed by what
            // it holds, so a chat between two people is never drawn under "Your communities".
            val firstChat = rooms.indexOfFirst { it.isTwoPersonChat }
            for ((index, room) in rooms.withIndex()) {
                if (index == 0 && !room.isTwoPersonChat) {
                    Text(s("community_section_title$tierKey"), style = type.label, color = t.mute)
                }
                if (index == firstChat) {
                    Text(localizedString("nav.tab.people"), style = type.label, color = t.mute)
                }
                val contact = CommunitiesViewModel.chatContact(room, contacts)
                val rowTitle = titles[index]
                val flags = when {
                    !room.isPair -> emptyList()
                    contact == null -> listOf(RowFlag(s("community_chat_not_a_contact"), tag = CommunityTags.chatNotAContact(room.communityId)))
                    else -> emptyList()
                }
                ItemRow(
                    glyph = if (room.isTwoPersonChat) GlyphName.SEND else GlyphName.NEW_GROUP,
                    title = rowTitle,
                    meta = when (val people = CommunitiesViewModel.chatPeople(room)) {
                        ChatPeople.Two -> s("community_chat_pair")
                        ChatPeople.NotKnown -> s("community_chat_roster_unknown")
                        ChatPeople.One -> s("community_chat_room_one")
                        is ChatPeople.Counted -> s("community_chat_room", "count", people.count.toString())
                    },
                    metaMono = false,
                    flags = flags,
                    tag = CommunityTags.chatRow(room.communityId),
                    onClick = when {
                        // A room the node does not call a pair is entered by id, under the title its row shows.
                        !room.isPair -> ({ onOpenRoom(if (contact != null) room.copy(name = rowTitle) else room) })
                        contact != null -> ({ onOpenPairChat(room, contact) })
                        else -> null
                    },
                )
            }
        }
    }
}
