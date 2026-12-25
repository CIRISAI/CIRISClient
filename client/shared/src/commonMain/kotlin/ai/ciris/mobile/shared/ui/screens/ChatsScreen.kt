package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.knownName
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.displayName
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.nav.NavTags
import ai.ciris.mobile.shared.ui.nav.CohortScope
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.RowFlag
import ai.ciris.mobile.shared.ui.primitives.ScopePill
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.circleName
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.viewmodels.ChatPeople
import ai.ciris.mobile.shared.viewmodels.ChatRemove
import ai.ciris.mobile.shared.viewmodels.ChatStart
import ai.ciris.mobile.shared.viewmodels.ChatsList
import ai.ciris.mobile.shared.viewmodels.ChatsRead
import ai.ciris.mobile.shared.viewmodels.ChatsRow
import ai.ciris.mobile.shared.viewmodels.ChatsViewModel
import ai.ciris.mobile.shared.viewmodels.LookedAt
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel
import ai.ciris.mobile.shared.viewmodels.InvitationsViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The key a room's tags carry: the room id's last part, as today's rows (`CommunityTags.slug`). */
private fun roomKey(id: String): String = CommunityTags.slug(id)

internal object ChatsTags {
    /** Remove on an unfinished chat; while it is off, why is drawn under `<this>__reason`. */
    fun unfinishedRemove(key: String) = "btn_community_chats_unfinished_remove.$key"
}

/** The key a person's tags carry: their key id, in a tag's letters. */
private fun personKey(keyId: String): String = InviteTags.slug(keyId)

/** The state a read's block is in, as CSD-110 names them. The block's own tag carries it as its value. */
private fun <T> stateOf(read: ChatsRead<T>, rooms: Boolean = false, empty: (T) -> Boolean): String = when (read) {
    ChatsRead.NotAsked -> "idle"
    ChatsRead.Loading -> "loading"
    is ChatsRead.Failed -> "error"
    // Only the rooms block tells a refusal and a route that is not mounted from a failure (CSD-110 section 2.1).
    is ChatsRead.Refused -> if (rooms) "refused" else "error"
    ChatsRead.NotMounted -> if (rooms) "not_on_this_node" else "error"
    is ChatsRead.Ok -> if (empty(read.value)) "empty" else "populated"
}

/** The node's sentence for a refusal, by its id; its own English when the bundle has none. */
@Composable
private fun refusalLine(reasonId: String?, detail: String?): String =
    ai.ciris.mobile.shared.ui.components.refusalSentence(reasonId, detail)

/**
 * CHATS (CSD-110): every conversation the person is in, in one list (CIRISClient#382), the Chats destination's
 * first page (CSD-149). The old grid's per-tier list went with the grid in phase 2 of CIRISClient#547.
 *
 * A chat between two people, a room of any other size, notes to self and, where one is attached, the AI assistant's
 * conversation are rows of the one list. Each row draws its circle, whatever filter is picked. Each read is drawn in
 * its own state: one that failed says so in its own line, beside the rows the others gave, and the list's sentence
 * for nothing is drawn only when every read answered with nothing. The page's name is the frame's, in the top bar.
 *
 * The rows are in order of name, and the screen says so: no node serves the time of a room's last message yet
 * (CIRISServer#1028). No unread marker is drawn, for the same reason (CIRISConstitution#281).
 *
 * Opening a row signs nothing. New chat lists the person's contacts: one with a chat opens it; one without meets a
 * sheet that says who will be able to read it, and only its confirm founds the chat.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatsScreen(
    viewModel: ChatsViewModel,
    /** Founding a group is CSD-102's write, drawn here as one card; this is the view model that sends it. */
    founding: CommunitiesViewModel,
    hasAgent: Boolean,
    onOpenPairChat: (room: CommunityRoom, contact: Contact) -> Unit,
    onOpenRoom: (room: CommunityRoom) -> Unit,
    onOpenNotes: () -> Unit,
    onOpenAgent: () -> Unit,
    /** The node founded the chat: leave for it. */
    onStarted: (contact: Contact, chat: ChatCommunity) -> Unit,
    /** The invitee's inbox (CSD-106), drawn above the list until Waiting for you is built. */
    invitations: InvitationsViewModel? = null,
    /** `Capability.CONTACTS_REMOVE_ENDS_CONTACT`: the chat of two outlives the contact, and opens as a room. */
    removalKeepsChat: Boolean = false,
    /** When this device was added to its person's others, where that was just now and calls ring on this server. */
    addedAt: kotlin.time.TimeMark? = null,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val rooms by viewModel.rooms.collectAsState()
    val notes by viewModel.notes.collectAsState()
    val agent by viewModel.agent.collectAsState()
    val names by viewModel.names.collectAsState()
    val namesRead by viewModel.namesRead.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val picking by viewModel.picking.collectAsState()
    val people by viewModel.people.collectAsState()
    val lookedAt by viewModel.lookedAt.collectAsState()
    val catchingUp by viewModel.catchingUp.collectAsState()
    val startResult by viewModel.startResult.collectAsState()
    val removing by viewModel.removing.collectAsState()
    val removeResult by viewModel.removeResult.collectAsState()
    val notRefreshed by viewModel.notRefreshed.collectAsState()
    val foundBusy by founding.busy.collectAsState()
    val foundRefusal by founding.refusal.collectAsState()
    val foundApplied by founding.applied.collectAsState()
    val foundContacts by founding.contacts.collectAsState()
    val foundSupport = invitations?.support?.collectAsState()?.value ?: InviteSupport.UNKNOWN
    var foundOpen by remember { mutableStateOf(false) }
    val left by viewModel.left.collectAsState()
    // Said once: whoever goes on to another page has seen it.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { viewModel.leftSeen() } }

    LaunchedEffect(Unit) {
        viewModel.enter(); founding.refresh()
        // The list reads itself again while it is on screen: a chat somebody else started appears without a press.
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (true) {
            pace.pause(ChatsViewModel.POLL_MS)
            viewModel.poll().join()
        }
    }
    // A loop of its own: an AI assistant that does not answer must not hold back the rooms.
    LaunchedEffect(Unit) {
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (true) {
            pace.pause(ChatsViewModel.POLL_MS)
            viewModel.pollBeside().join()
        }
    }
    // A group founded from here is a room of this list: read the rooms again once the node applied it.
    LaunchedEffect(foundApplied) { if (foundApplied != null) viewModel.refresh() }

    // The chat a press led to, straight away or while the start sheet was asking.
    val goToChat: (Contact, String) -> Unit = { who, roomId ->
        val room = (viewModel.rooms.value as? ChatsRead.Ok)?.value?.firstOrNull { it.communityId == roomId }
        viewModel.closeNewChat()
        if (room != null && !room.isPair) onOpenRoom(room.copy(name = who.displayName()))
        else onOpenPairChat(room ?: CommunityRoom(communityId = roomId, isPairRoom = true, chatWith = who.keyId), who)
    }

    val unnamedPerson = ai.ciris.mobile.shared.ceg.unnamedPersonTitle()
    val unnamedRoom = localizedString("mobile.chat_title_fallback")
    val rows = ChatsList.rows(hasAgent, agent, notes, rooms, names, filter, unnamedPerson, unnamedRoom, removalKeepsChat, namesRead)

    Column(
        modifier = Modifier.fillMaxSize().testable("screen_community_chats")
            .verticalScroll(rememberTestableScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        left?.let { l ->
            val said = localizedString(l.back.key, "name", l.name)
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(said, style = type.body, color = t.ink, modifier = Modifier.weight(1f).testable("txt_community_chats_left", said))
                CirisTextButton(localizedString("mobile.chat_revise_note_dismiss"), tag = "btn_community_chats_left_dismiss", onClick = viewModel::leftSeen)
            }
        }
        // ── What the person can start, and the read again ──
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (!picking && !foundOpen) {
                CirisButton(localizedString("mobile.chats_new_chat"), tag = "btn_community_chats_new_chat", onClick = { viewModel.newChat() })
                CirisTextButton(
                    // "New group": the plain words for starting one, beside New chat (CSD-110 §2.0). A private room.
                    localizedString("mobile.people_group_new"),
                    tag = "btn_community_chats_found_open",
                    onClick = { founding.clearOutcome(); foundOpen = true },
                )
            }
            CirisTextButton(localizedString("common_refresh"), tag = "btn_community_chats_refresh", onClick = { viewModel.refresh() })
        }
        if (foundOpen) {
            CreateCommunityCard(
                tierKey = "",
                contacts = foundContacts,
                foundAlone = foundSupport == InviteSupport.INVITES,
                busy = foundBusy,
                onCreate = { name, members, protocol ->
                    founding.create(name, members, protocol)
                    foundOpen = false
                },
                onCancel = { foundOpen = false },
                edition = founding.edition.collectAsState().value,
                title = localizedString("mobile.people_group_new"),
            )
        }
        RefusalLine(foundRefusal)
        AppliedLine(foundApplied)

        if (picking) {
            NewChat(
                people = people,
                rooms = rooms,
                names = names,
                startResult = startResult,
                lookedAt = lookedAt,
                onClose = { viewModel.closeNewChat() },
                onRetry = { viewModel.retryPeople() },
                onPick = { contact -> viewModel.pick(contact, goToChat) },
            )
        }

        ai.ciris.mobile.shared.ui.components.JustAddedLine(addedAt)

        // ── What waits for the person's answer: today the invitations to a room (CSD-106) ──
        invitations?.let { inv ->
            InvitationsInbox(inv, InboxInvite.KIND_COMMUNITY, nameOf = { key -> names.firstOrNull { it.keyId == key }?.displayName() ?: unnamedPerson })
        }

        // ── The circle filter: local, asks nothing, and never the statement (every row keeps its pill) ──
        FlowRow(
            modifier = Modifier.fillMaxWidth().testable("opt_community_chats_filter", filter?.let { NavTags.slug(it.id) } ?: "all"),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Chip(
                ChipSpec(
                    localizedString("mobile.filter_all"), tag = "opt_community_chats_filter.all",
                    kind = ChipKind.FILTER, selected = filter == null, onClick = { viewModel.setFilter(null) },
                ),
            )
            for (circle in ChatsList.FILTERS) {
                val key = NavTags.slug(circle.id)
                Chip(
                    ChipSpec(
                        circleName(circle), tag = "opt_community_chats_filter.$key",
                        kind = ChipKind.FILTER, selected = filter == circle, onClick = { viewModel.setFilter(circle) },
                    ),
                )
            }
        }

        // ── The AI assistant's conversation: its own read, only where one is attached ──
        if (hasAgent) {
            Column(Modifier.fillMaxWidth().testable("state_community_chats_agent", stateOf(agent) { false })) {
                when (val read = agent) {
                    ChatsRead.Loading -> StateBlock(ListState.Loading, tag = "state_community_chats_agent__loading", inline = true)
                    is ChatsRead.Failed, is ChatsRead.Refused, ChatsRead.NotMounted -> StateBlock(
                        ListState.Error(
                            title = localizedString("mobile.chats_agent_read_failed"),
                            detail = (read as? ChatsRead.Refused)?.let { refusalLine(it.reasonId, it.detail) } ?: (read as? ChatsRead.Failed)?.message,
                        ),
                        tag = "state_community_chats_agent__error", inline = true,
                    )
                    else -> {}
                }
            }
        }
        // ── Notes to self: its own read ──
        Column(Modifier.fillMaxWidth().testable("state_community_chats_notes", stateOf(notes) { it.notes.isEmpty() })) {
            when (val read = notes) {
                ChatsRead.Loading -> StateBlock(ListState.Loading, tag = "state_community_chats_notes__loading", inline = true)
                is ChatsRead.Failed, is ChatsRead.Refused, ChatsRead.NotMounted -> StateBlock(
                    ListState.Error(
                        title = localizedString("mobile.notes_read_failed_title"),
                        body = localizedString("mobile.notes_read_failed_body"),
                        detail = (read as? ChatsRead.Refused)?.let { refusalLine(it.reasonId, it.detail) } ?: (read as? ChatsRead.Failed)?.message,
                    ),
                    tag = "state_community_chats_notes__error", inline = true,
                )
                else -> {}
            }
        }
        // ── The rooms: their own read ──
        Column(Modifier.fillMaxWidth().testable("state_community_chats_rooms", stateOf(rooms, rooms = true) { it.isEmpty() })) {
            when (val read = rooms) {
                ChatsRead.Loading -> StateBlock(ListState.Loading, tag = "state_community_chats_rooms__loading", inline = true)
                ChatsRead.NotMounted -> StateBlock(
                    ListState.Empty(localizedString("mobile.community_not_on_this_node"), glyph = GlyphName.INFO),
                    tag = "state_community_chats_rooms__not_on_this_node", inline = true,
                )
                // The node answered no: its reason, in its words.
                is ChatsRead.Refused -> StateBlock(
                    ListState.Error(title = refusalLine(read.reasonId, read.detail)),
                    tag = "state_community_chats_rooms__refused", inline = true,
                )
                // Nothing readable arrived: said as no answer, never as "none".
                is ChatsRead.Failed -> StateBlock(
                    ListState.Error(
                        title = localizedString("mobile.chats_read_failed"),
                        body = localizedString("mobile.community_read_failed_body"),
                        detail = read.message,
                    ),
                    tag = "state_community_chats_rooms__error", inline = true,
                )
                else -> {}
            }
        }

        // ── The rows every answered read gave, in the order the line above them states ──
        // What the last Remove on an unfinished chat left, when it is still there.
        val notRemoved = when (val r = removeResult) {
            ChatRemove.None -> null
            is ChatRemove.Refused -> refusalLine(r.reasonId, r.detail)
            ChatRemove.NotKnown -> localizedString("mobile.data_act_no_answer")
        }
        notRemoved?.let { Text(it, style = type.body, color = t.danger, modifier = Modifier.testable("txt_community_chats_remove_result", it)) }
        // The list's own read got no answer: the rows are the ones before it.
        if (notRefreshed) {
            val text = localizedString("mobile.chats_not_refreshed")
            Text(text, style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_chats_not_refreshed", text))
        }
        if (rows.any { it is ChatsRow.Room }) {
            val rule = localizedString("mobile.chats_order_by_name")
            Text(rule, style = type.label, color = t.mute, modifier = Modifier.testable("txt_community_chats_order", rule))
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (row in rows) {
                when (row) {
                    ChatsRow.Agent -> Box(Modifier.testable("row_community_chats_agent_row.agent")) {
                        ItemRow(
                            glyph = GlyphName.AGENT,
                            title = localizedString("mobile.chat_your_agent"),
                            // The AI mark (CC 3.4.14): this row never reads as a person.
                            chips = listOf(ChipSpec(localizedString("mobile.source_agent"), tag = "chip_community_chats_agent_ai", tone = Tone.BRAND)),
                            trailing = { ScopePill(row.circle, tag = "scope_community_chats_agent_scope") },
                            tag = "btn_community_chats_open_agent",
                            onClick = onOpenAgent,
                        )
                    }
                    is ChatsRow.Notes -> {
                        val key = if (row.room.isEmpty()) "self" else roomKey(row.room)
                        Box(Modifier.testable("row_community_chats_note.$key")) {
                            ItemRow(
                                glyph = GlyphName.FILE,
                                title = localizedString("mobile.notes_title"),
                                meta = if (row.any) null else localizedString("mobile.notes_empty"),
                                metaMono = false,
                                trailing = { ScopePill(row.circle, tag = "scope_community_chats_note_scope.$key") },
                                tag = "btn_community_chats_open_note.$key",
                                onClick = onOpenNotes,
                            )
                        }
                    }
                    is ChatsRow.Room -> RoomRow(row, onOpenPairChat, onOpenRoom, onRemove = { viewModel.removeUnfinished(row.room.communityId) }, removing = removing != null)
                }
            }
        }

        // ── Still getting them from the other device: a short list is not the whole one, and an empty one is not "none" ──
        val getting = catchingUp
        if (getting != null) {
            val text = localizedString(gettingKey(getting.reachable))
            Text(text, style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_chats_catching_up", text))
        }
        // ── The list's sentence for nothing: only when every read answered ──
        // The rows for Notes and the assistant are there whatever is still coming: they do not make "No chats yet." true.
        if (getting != null && (filter == null || rows.isEmpty())) Unit
        else if (filter == null && ChatsList.nothing(hasAgent, notes, rooms)) {
            val text = localizedString("mobile.chats_empty")
            Text(text, style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_chats_list_empty", text))
        } else if (filter != null && rows.isEmpty() && ChatsList.answered(hasAgent, agent, notes, rooms)) {
            val text = localizedString("mobile.chats_filter_empty", "circle", circleName(filter!!))
            Text(text, style = type.body, color = t.dim, modifier = Modifier.testable("txt_community_chats_filter_empty", text))
        }
    }

    StartChatSheet(viewModel, onChat = goToChat, onStarted = onStarted)
}

/** The sheet that asks whether to start a chat with the person pressed, on Chats and on People. Only its confirm invites. */
@Composable
internal fun StartChatSheet(
    viewModel: ChatsViewModel,
    /** Their chat came while the sheet was asking. */
    onChat: (contact: Contact, roomId: String) -> Unit,
    onNot: () -> Unit = {},
    onStarted: (contact: Contact, chat: ChatCommunity) -> Unit,
) {
    val confirming by viewModel.confirming.collectAsState()
    val starting by viewModel.starting.collectAsState()
    val silent by viewModel.otherDeviceSilent.collectAsState()
    val goToChat by androidx.compose.runtime.rememberUpdatedState(onChat)
    confirming?.let { contact ->
        androidx.compose.runtime.LaunchedEffect(contact) { viewModel.lookWhileAsking(contact) { who, room -> goToChat(who, room) } }
        val who = contact.displayName()
        ConfirmSheet(
            title = localizedString("mobile.contacts_chat_accept_title", "who", who),
            facts = listOf(
                // Who will be able to read it, said before the chat is founded (CSD-149 section 2.4, 3).
                ConfirmFact(
                    localizedString("mobile.contacts_chat_invite_fact_room"),
                    localizedString("mobile.contacts_chat_invite_room_value", "who", who),
                ),
                ConfirmFact(
                    localizedString("mobile.contacts_chat_invite_fact_effect"),
                    // The person's other device is not answering: what it may already have is said before they decide.
                    listOfNotNull(
                        localizedString("mobile.chats_start_effect", "who", who),
                        if (silent) localizedString("mobile.chats_other_device_silent") else null,
                    ).joinToString(" "),
                ),
                ConfirmFact(
                    localizedString("mobile.contacts_chat_invite_fact_signs"),
                    localizedString("mobile.chats_start_signs"),
                ),
            ),
            confirmLabel = localizedString("mobile.chats_start_confirm"),
            onConfirm = { viewModel.confirmStart(onNot, onStarted) },
            onDismiss = { viewModel.cancelStart() },
            tagPrefix = "community_chats_start",
            note = localizedString("mobile.chats_start_way_back"),
            // On its way: said where the two buttons were, so there is no second press. Closing the sheet stops nothing.
            outcome = if (contact.keyId !in starting) null else ({
                val text = localizedString("mobile.request_sending")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(text, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.weight(1f).testable("txt_community_chats_start_sending", text))
                    CirisTextButton(localizedString("mobile.common_close"), tag = "btn_community_chats_start_cancel", onClick = { viewModel.cancelStart() })
                }
            }),
        )
    }
}

/** The line under a person who was pressed and whose chat did not open ([ChatsViewModel.pick]). */
@Composable
internal fun lookFlag(lookedAt: LookedAt?, contactKeyId: String, tag: String): RowFlag? =
    lookedAt?.takeIf { it.contactKeyId == contactKeyId }?.let {
        RowFlag(localizedString(it.found?.let { f -> lookKey(f) } ?: "mobile.common_loading"), tag = tag, tone = Tone.DIM)
    }

/**
 * For a contact this device has no name for: that, and where they came from when the node says so (`contacts:source`).
 * Null for one with a name. Their key is never the name.
 */
@Composable
internal fun Contact.sourceLine(): String? {
    if (knownName() != null) return null
    val none = localizedString("mobile.own_id_name_none")
    val from = sourceKey(source)?.let { localizedString(it, "device", source?.device.orEmpty()) } ?: return none
    return "$none · $from"
}

/** Null where the node said nothing, or a word this app does not know. */
fun sourceKey(source: ai.ciris.mobile.shared.models.federation.ContactSource?): String? = when (source?.how) {
    "contact_request" -> "mobile.contact_source_request"
    "other_device" -> if (source.device.isNullOrBlank()) "mobile.contact_source_other_device" else "mobile.contact_source_device"
    "code" -> "mobile.contact_source_code"
    "group" -> "mobile.contact_source_group"
    "id" -> "mobile.contact_source_id"
    else -> null
}

/** One room's row: its title, how many people the node counts in it, its circle, and the press that opens it. */
@Composable
private fun RoomRow(
    row: ChatsRow.Room,
    onOpenPairChat: (room: CommunityRoom, contact: Contact) -> Unit,
    onOpenRoom: (room: CommunityRoom) -> Unit,
    onRemove: () -> Unit,
    removing: Boolean,
) {
    val room = row.room
    val key = roomKey(room.communityId)
    val contact = row.contact
    val people = when (val p = row.people) {
        ChatPeople.Two -> localizedString("mobile.community_chat_pair")
        ChatPeople.NotKnown -> localizedString("mobile.community_chat_roster_unknown")
        ChatPeople.One -> localizedString("mobile.community_chat_room_one")
        is ChatPeople.Counted -> localizedString("mobile.community_chat_room", "count", p.count.toString())
    }
    Box(Modifier.testable("row_community_chats_room.$key", row.title)) {
        ItemRow(
            glyph = if (room.isTwoPersonChat) GlyphName.SEND else GlyphName.NEW_GROUP,
            title = row.title,
            chips = listOf(ChipSpec(people, tag = if (room.isTwoPersonChat) "txt_community_chats_two_people.$key" else "txt_community_chats_room_people.$key")),
            flags = when {
                row.opens -> emptyList()
                // Left over from a lost attempt: said, and removed only when the person presses Remove (one step, CC 4.5.13).
                room.unfinishedChat -> listOf(RowFlag(localizedString("mobile.chats_unfinished"), tag = "txt_community_chats_unfinished.$key", tone = Tone.DIM))
                else -> listOf(RowFlag(localizedString("mobile.community_chat_not_a_contact"), tag = "txt_community_chats_not_a_contact.$key"))
            },
            trailing = {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ScopePill(row.circle, tag = "scope_community_chats_room_scope.$key")
                    if (room.unfinishedChat) {
                        CirisTextButton(
                            localizedString("mobile.common_remove"), tag = ChatsTags.unfinishedRemove(key),
                            onClick = onRemove, enabled = !removing,
                        )
                        OffReason(ChatsTags.unfinishedRemove(key), off = removing, reason = localizedString("mobile.files_act_working"))
                    }
                }
            },
            tag = if (room.isPair) "btn_community_chats_open_pair.$key" else "btn_community_chats_open_room.$key",
            onClick = when {
                // Opening it would open the chat that did come to something.
                room.unfinishedChat -> null
                // A room the node does not call a pair is entered by its id, under the title its row shows.
                !room.isPair -> ({ onOpenRoom(if (contact != null) room.copy(name = row.title) else room) })
                contact != null -> ({ onOpenPairChat(room, contact) })
                // Its contact was removed and the chat stays: entered by its id, under the title its row shows.
                row.opensByRoom -> ({ onOpenRoom(room.copy(name = row.title)) })
                else -> null
            },
        )
    }
}

/**
 * New chat: the people the person has as contacts. A person with a chat opens it. A person without one opens the
 * sheet. Until the rooms read has answered, a person's row says that it is not known which, and offers neither.
 */
@Composable
private fun NewChat(
    people: ChatsRead<List<Contact>>,
    rooms: ChatsRead<List<CommunityRoom>>,
    names: List<Contact>,
    startResult: ChatStart,
    lookedAt: LookedAt?,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onPick: (Contact) -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    CardShell(accent = t.brand) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(localizedString("mobile.chats_new_chat"), style = type.title, color = t.ink, modifier = Modifier.weight(1f))
            CirisTextButton(localizedString("mobile.common_close"), tag = "btn_community_chats_new_chat_close", onClick = onClose)
        }
        when (startResult) {
            ChatStart.None -> {}
            is ChatStart.Refused -> {
                val text = refusalLine(startResult.reasonId, startResult.detail)
                Text(text, style = type.body, color = t.danger, modifier = Modifier.testable("txt_community_chats_start_refused", text))
            }
            is ChatStart.NotKnown -> {
                val text = startResult.contact.knownName()?.let { localizedString("mobile.request_not_known", "who", it) }
                    ?: localizedString("mobile.request_not_known_unnamed")
                Text(text, style = type.body, color = t.danger, modifier = Modifier.testable("txt_community_chats_start_unknown", text))
            }
        }
        val listed = (rooms as? ChatsRead.Ok)?.value
        Column(
            Modifier.fillMaxWidth().testable("state_community_chats_people", stateOf(people) { it.isEmpty() }),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (people) {
                ChatsRead.NotAsked, ChatsRead.Loading -> StateBlock(ListState.Loading, tag = "state_community_chats_people__loading", inline = true)
                is ChatsRead.Ok -> if (people.value.isEmpty()) {
                    StateBlock(
                        ListState.Empty(localizedString("mobile.contacts_empty_body"), glyph = GlyphName.PERSON),
                        tag = "state_community_chats_people__empty", inline = true,
                    )
                } else {
                    val titles = CommunitiesViewModel.tellApart(people.value.map { Pair(it.displayName(), it.keyId) })
                    for ((i, contact) in people.value.withIndex()) {
                        val key = personKey(contact.keyId)
                        val has = listed?.let { ChatsList.chatWith(contact, it, people.value.ifEmpty { names }) != null }
                        val unknown = localizedString("mobile.chats_person_unknown")
                        if (has == null) {
                            // Whether a chat with them exists is not known: the row says so and offers neither press.
                            ItemRow(
                                glyph = GlyphName.PERSON,
                                title = titles[i],
                                flags = listOf(RowFlag(unknown, tag = "txt_community_chats_person_unknown.$key", tone = Tone.DIM)),
                                tag = "row_community_chats_person.$key",
                            )
                        } else {
                            Box(Modifier.testable("row_community_chats_person.$key", titles[i])) {
                                ItemRow(
                                    glyph = GlyphName.PERSON,
                                    title = titles[i],
                                    meta = contact.sourceLine(),
                                    metaMono = false,
                                    flags = listOfNotNull(lookFlag(lookedAt, contact.keyId, tag = "txt_community_chats_person_look.$key")),
                                    tag = if (has) "btn_community_chats_pick_open.$key" else "btn_community_chats_pick_new.$key",
                                    onClick = { onPick(contact) },
                                )
                            }
                        }
                    }
                }
                else -> StateBlock(
                    ListState.Error(
                        title = localizedString("mobile.contacts_read_failed_body"),
                        detail = (people as? ChatsRead.Refused)?.let { refusalLine(it.reasonId, it.detail) } ?: (people as? ChatsRead.Failed)?.message,
                    ),
                    tag = "state_community_chats_people__error", inline = true,
                    action = { CirisTextButton(localizedString("mobile.common_try_again"), tag = "btn_community_chats_people_retry", onClick = onRetry) },
                )
            }
        }
    }
}
