package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.ceg.cohortScopeOf
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.knownName
import ai.ciris.mobile.shared.platform.QrCameraAccess
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.Receipt
import ai.ciris.mobile.shared.ui.primitives.ScopePill
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.ui.theme.tone
import ai.ciris.mobile.shared.viewmodels.AddContactOutcome
import ai.ciris.mobile.shared.viewmodels.wordsKey
import ai.ciris.mobile.shared.viewmodels.ContactRemoval
import ai.ciris.mobile.shared.viewmodels.ContactsRead
import ai.ciris.mobile.shared.viewmodels.ContactsViewModel
import ai.ciris.mobile.shared.viewmodels.GroupsRead
import ai.ciris.mobile.shared.viewmodels.NotesRoomsRead
import ai.ciris.mobile.shared.viewmodels.PeopleOutcome
import ai.ciris.mobile.shared.viewmodels.PeopleResult
import ai.ciris.mobile.shared.viewmodels.groupName
import ai.ciris.mobile.shared.viewmodels.groupRows
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.ui.components.refusalSentence

/**
 * PEOPLE AS A DESTINATION (CSD-005 §2 and §2.1; CSD-149 §2.2; CIRISClient#383). What the shell hands the People list
 * when it is the destinations shell's second place: whether this device can scan, settled before the screen opened
 * (the context key `camera`), and where a group's row goes (that group's page, CSD-103). Null for today's grid,
 * which draws the screen as it always has.
 */
data class PeopleDestination(
    val camera: QrCameraAccess,
    val onOpenGroup: (CommunityRoom) -> Unit,
    /** Founding a group is CSD-102's write, drawn on People as one card ("New group"); this is the model that sends it. */
    val founding: ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel? = null,
    /** Whether this node founds a room alone and invites the others (CSD-106), as the founding card needs to know. */
    val invitations: ai.ciris.mobile.shared.viewmodels.InvitationsViewModel? = null,
    /** Who wants to connect stands on the page, in sight: the shell's line has nothing left to say of them. */
    val onRequestsSeen: () -> Unit = {},
)

/** What the destination's body needs of the screen that hosts it: the locals and the sheets stay the screen's. */
internal class PeopleBodyHost(
    val addExpanded: Boolean,
    val addKey: String,
    val onAddKey: (String) -> Unit,
    val onOpenChat: (Contact) -> Unit,
    val onOpenAdded: (Contact) -> Unit,
    val receiptOf: @Composable (Contact) -> Receipt,
    val onOpenReceipt: (Receipt) -> Unit,
    /** Add was pressed: the screen's sheet asks first, and only its confirm sends. */
    val onAdd: () -> Unit,
    /** The way back from a removal: the add card, with this ID in its field, or empty where there is none. */
    val onAddAgain: (String?) -> Unit,
    /** Try again on a held code: the screen's sheet asks first. */
    val onRetryHeld: (ai.ciris.mobile.shared.viewmodels.PendingContact) -> Unit,
    val camera: QrCameraAccess,
    val onCamera: (QrCameraAccess) -> Unit,
    val onOpenGroup: (CommunityRoom) -> Unit,
    val founding: ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel? = null,
    val invitations: ai.ciris.mobile.shared.viewmodels.InvitationsViewModel? = null,
    /** This visit's contacts read is back. Until then a held empty answer is not this visit's to draw. */
    val visitAnswered: Boolean = true,
    /** The person pressed last, and what came of it. */
    val lookedAt: ai.ciris.mobile.shared.viewmodels.LookedAt? = null,
    /** This visit has asked its groups ([visitShows]). */
    val groupsAsked: Boolean = true,
    val onRequestsSeen: () -> Unit = {},
)

/**
 * The body of People under the destinations shell, one scrolling list in the card's order: the one outcome line,
 * whoever wants to connect, the Groups section, then the contacts with their own state and the add card. A groups read that
 * failed never hides the contacts, nor the reverse: each section draws from its own read.
 */
@Composable
internal fun PeopleDestinationBody(
    viewModel: ContactsViewModel,
    requests: ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel?,
    host: PeopleBodyHost,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val contacts by viewModel.contacts.collectAsState()
    val pendingContacts by viewModel.pendingContacts.collectAsState()
    val loading by viewModel.contactsLoading.collectAsState()
    val listRead by viewModel.listRead.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val addBusy by viewModel.addBusy.collectAsState()
    val chatIneligible by viewModel.chatIneligible.collectAsState()
    val pairInvites by viewModel.pairInvites.collectAsState()
    val requestStates by viewModel.requests.collectAsState()
    val requestActsFailed by viewModel.requestActsFailed.collectAsState()
    val declining by viewModel.declining.collectAsState()
    val groupsRead by viewModel.groupsRead.collectAsState()
    val notesRooms by viewModel.notesRooms.collectAsState()
    val outcome by viewModel.outcome.collectAsState()
    val catchingUp by viewModel.catchingUp.collectAsState()

    // The view model is the app's and can hold an answer from before this visit: drawn, a list read empty before
    // someone was added elsewhere is "No contacts yet" and the add card for a moment (the group clip, 2026-12-21).
    val listState = peopleListState(listRead, loading || !host.visitAnswered, hasRows = contacts.isNotEmpty() || pendingContacts.isNotEmpty())
    // The outcome line is not part of the add card and does not hold it open (CSD-005 `add_card`).
    val showAddCard = addCardShown(host.addExpanded, listState, searching = searchQuery.isNotBlank(), addLineShowing = false)
    val populated = listState == PeopleListState.POPULATED
    // Whatever comes or goes above a row moves it: the outcome line over the requests, then they, the groups, and the rows before it.
    var groupsHeight by remember { mutableStateOf(0) }
    var requestsHeight by remember { mutableStateOf(0) }
    val above = listOf(outcome, groupsHeight, listState, showAddCard, catchingUp?.reachable)
    val listScroll = rememberTestableLazyListState(name = "people")
    val letIn = requests?.let { requestsLetIn(it, listScroll) }
    val requestsWait = requests != null && requestsWaitHere(requests, letIn)
    val stand = rowsStand(above, requestsWait, requestsHeight, pendingContacts.size, contacts.map { it.keyId }, pairInvites.keys)

    // ── The one outcome line: one place, under the header and above the Groups section. Outside the list, so a
    // result is on screen when its write ends wherever the list is scrolled to. ──
    if (outcome.result != PeopleResult.NONE) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            PeopleOutcomeLine(
                outcome = outcome,
                edition = viewModel.edition(),
                request = (outcome as? PeopleOutcome.Added)?.contact?.let { requestStates[it.keyId] },
                onOpenChat = host.onOpenAdded,
                onAddAgain = host.onAddAgain,
                onDismiss = viewModel::dismissOutcome,
            )
        }
    }
    // AFTER A REFUSED ADD THE FIELD STAYS IN VIEW. The outcome line is drawn above the list, so its arrival pushes
    // the whole list down by its height, and on a phone the add card (under the groups and the contacts) went below
    // the fold with the code the person has to fix in it (Android harness, csd_005 federation-ID re-add). An add's
    // result that leaves the card open scrolls the list to the card.
    LaunchedEffect(outcome) {
        if (keepAddCardInView(outcome.result, showAddCard)) listScroll.animateScrollToItem(addCardIndex(listState, requestsWait))
    }
    // "Add contact" is in the header and its card is an item under the groups: on a small phone it opened below the fold.
    LaunchedEffect(host.addExpanded) {
        if (host.addExpanded && showAddCard) listScroll.animateScrollToItem(addCardIndex(listState, requestsWait))
    }
    LazyColumn(
        state = listScroll,
        modifier = Modifier.fillMaxSize().then(if (populated) Modifier.testable(PeopleTags.LIST_POPULATED) else Modifier)
            .testable(PeopleTags.LIST_STATE, listState.name.lowercase()),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {

        // ── Who wants to connect ── the first thing on the page, and no part of it where nobody does (CSD-109).
        if (requests != null && requestsWait) item(key = "contact_requests_waiting") {
            Box(Modifier.onSizeChanged { requestsHeight = it.height }) { ContactRequestsWaiting(requests, above = outcome, letIn = letIn, onDrawn = host.onRequestsSeen) }
        }

        // ── Groups ──
        item(key = "groups") {
            PeopleGroupsSection(
                read = visitShows(groupsRead, host.groupsAsked),
                notes = notesRooms,
                onOpen = host.onOpenGroup,
                onRetry = viewModel::loadGroups,
                founding = host.founding,
                invitations = host.invitations,
                // A group founded from here is a row of this section: read the groups again once the node applied it, or gave no answer.
                onFounded = viewModel::loadGroups,
                modifier = Modifier.onSizeChanged { groupsHeight = it.height },
            )
        }

        // ── Contacts ──
        item(key = "contacts_title") { PeopleSectionTitle(localizedString("mobile.contacts_title")) }
        when (listState) {
            PeopleListState.ERROR -> item(key = "contacts_error") {
                StateBlock(
                    ListState.Error(
                        title = localizedString("mobile.contacts_read_failed_title"),
                        body = localizedString("mobile.contacts_read_failed_body"),
                        detail = (listRead as? ContactsRead.Failed)?.detail,
                    ),
                    tag = PeopleTags.LIST_ERROR, inline = true,
                    action = { CirisTextButton(localizedString("mobile.common_retry"), tag = PeopleTags.LIST_RETRY, onClick = { viewModel.refresh() }) },
                )
            }
            PeopleListState.REFUSED -> item(key = "contacts_error") {
                // Why, in the bundle's words; the node's own English only where the bundle has none for its reason.
                val refusal = (listRead as? ContactsRead.Refused)?.refusal
                StateBlock(
                    ListState.Error(title = refusalSentence(refusal?.reasonId, refusal?.detail)),
                    tag = PeopleTags.LIST_REFUSED, inline = true,
                )
            }
            PeopleListState.LOADING -> item(key = "contacts_loading") { StateBlock(ListState.Loading, tag = PeopleTags.LIST_LOADING, inline = true) }
            // Still getting them from the other device: that is said below, and never "none".
            PeopleListState.EMPTY -> if (catchingUp == null) item(key = "contacts_empty") {
                StateBlock(
                    ListState.Empty(
                        message = if (searchQuery.isNotBlank()) localizedString("mobile.contacts_no_match", "query", searchQuery)
                        else localizedString("mobile.contacts_empty_title"),
                        glyph = GlyphName.PERSON,
                    ),
                    tag = PeopleTags.LIST_EMPTY, inline = true,
                )
            }
            PeopleListState.IDLE, PeopleListState.POPULATED -> Unit
        }
        if (showAddCard) {
            item(key = "add_card") {
                AddContactCard(
                    keyId = host.addKey,
                    // A changed code changes nothing else: the outcome line stays until the next result or Close.
                    onKeyIdChange = host.onAddKey,
                    busy = addBusy,
                    emptyState = listState == PeopleListState.EMPTY && searchQuery.isBlank(),
                    // The card draws no result of its own: the outcome line above is where every result is said.
                    refusalReasonId = null,
                    refusalDetail = null,
                    justAdded = null,
                    addOutcome = null,
                    pendingWho = null,
                    onSubmit = host.onAdd,
                    onOpenChat = {},
                    onDismissAdded = {},
                    edition2 = viewModel.edition() == NodeEdition.EDITION_2,
                    inset = false,
                    camera = host.camera,
                    onCamera = host.onCamera,
                )
            }
        }
        catchingUp?.let { getting ->
            item(key = "catching_up") {
                val text = localizedString(gettingKey(getting.reachable))
                Text(text, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = Modifier.testable(PeopleTags.CATCHING_UP, text))
            }
        }
        if (requests != null) item(key = "contact_requests") {
            ContactRequestsRest(requests)
        }
        // Rows stand only under an answer that has them: not while the list is asked again, nor under a failed or refused read.
        if (populated) items(pendingContacts, key = { "pending:" + it.code }) { pending ->
            PendingRow(
                pending = pending,
                onRetry = { host.onRetryHeld(pending) },
                onForget = { viewModel.forgetPending(pending.code) },
            )
        }
        // A row shows a name. The key's fragment stays only where it tells rows apart (no name, or a shared one).
        val keyed = rowsThatShowTheirKey(contacts.map { it.knownName() })
        if (populated) itemsIndexed(contacts, key = { _, c -> "contact:" + c.keyId }) { index, contact ->
            ContactRow(
                keyShown = index in keyed,
                chatOpenKey = null,
                contact = contact,
                chatIneligible = contact.keyId in chatIneligible,
                receipt = host.receiptOf(contact),
                onOpenChat = { host.onOpenChat(contact) },
                onOpenReceipt = host.onOpenReceipt,
                invited = contact.keyId in pairInvites,
                declining = !stand || declining == contact.keyId,
                request = requestStates[contact.keyId],
                requestFailed = requestActsFailed[contact.keyId],
                lookedAt = host.lookedAt,
                onRequestAgain = { viewModel.requestAgain(contact) },
                onRequestCancel = { viewModel.cancelRequest(contact) },
                onAccept = { host.onOpenChat(contact) },
                onDecline = { viewModel.declinePairInvite(contact.keyId) },
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/**
 * Whose request is drawn now, by id. What the page's first answer brings is there at once. One that comes later would push everything
 * under it down, so it is drawn only once the person's hands are off the page; until then the count on People says it. Whoever reads
 * further down keeps their place: it comes above that.
 */
@Composable
private fun requestsLetIn(requests: ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel, list: androidx.compose.foundation.lazy.LazyListState): Set<String> {
    val read by requests.read.collectAsState()
    val unproven by requests.unproven.collectAsState()
    val listed = read as? ai.ciris.mobile.shared.viewmodels.ContactRequestsRead.Loaded
    val waiting = listed?.requests.orEmpty().map { it.grantAttestationId } + unproven.map { it.proposalId }
    val hands = ai.ciris.mobile.shared.ui.shell.LocalHands.current
    var letIn by remember(requests) { mutableStateOf<Set<String>?>(null) }
    val now = letIn ?: waiting.toSet()
    LaunchedEffect(waiting, read) {
        // A visit that has asked nothing yet: what it is told first is there at once, whatever the visit before had drawn.
        if (read == ai.ciris.mobile.shared.viewmodels.ContactRequestsRead.NotAsked) { letIn = null; return@LaunchedEffect }
        if (letIn == null && listed == null) return@LaunchedEffect
        val news = letIn == null && waiting.isNotEmpty() || waiting.any { it !in letIn.orEmpty() }
        if (letIn != null && news) hands.untilOff()
        // The list keeps the item that was its first where it stood, so whoever stood at the top would have the new one out of sight above.
        val atTheTop = list.firstVisibleItemIndex <= 1 && list.firstVisibleItemScrollOffset == 0
        letIn = waiting.toSet()
        if (news && atTheTop) repeat(2) {
            androidx.compose.runtime.withFrameNanos {}
            list.scrollToItem(0)
        }
    }
    return now
}

@Composable
private fun PeopleSectionTitle(title: String, note: String? = null) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = type.title, color = t.ink)
        if (note != null) Text(note, style = type.body, color = t.mute)
    }
}

/**
 * The Groups section (CSD-005 §2): one row per group the person is in, each opening that group's page. Its own
 * read and its own states; a failed or refused read has its own line and its own Try again.
 */
@Composable
internal fun PeopleGroupsSection(
    read: GroupsRead,
    notes: NotesRoomsRead,
    onOpen: (CommunityRoom) -> Unit,
    onRetry: () -> Unit,
    founding: ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel? = null,
    invitations: ai.ciris.mobile.shared.viewmodels.InvitationsViewModel? = null,
    onFounded: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    // Kept like what the card holds: the section is one item of the page's list, and an item out of view is taken apart (CSD-102 §2.2).
    var foundOpen by rememberSaveable { mutableStateOf(false) }
    val retry: @Composable () -> Unit = {
        CirisTextButton(localizedString("mobile.common_try_again"), tag = PeopleTags.GROUPS_RETRY, onClick = onRetry)
    }
    val state = groupsSectionState(read)
    Column(
        modifier.fillMaxWidth().testable(PeopleTags.GROUPS_STATE, state.name.lowercase()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The rows are in the order of their names, and the section says so above them (CSD-149 §2.6, 4).
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                PeopleSectionTitle(
                    localizedString("mobile.people_groups_title"),
                    note = localizedString("mobile.people_groups_order").takeIf { state == GroupsSectionState.POPULATED },
                )
            }
            // "New group": CSD-102's founding card, drawn here. A private room, founded by this person; no public option.
            if (founding != null && !foundOpen) {
                CirisTextButton(
                    localizedString("mobile.people_group_new"),
                    tag = PeopleTags.GROUP_NEW,
                    // Several people: the person with a plus is Add contact's.
                    glyph = GlyphName.PEOPLE,
                    onClick = { founding.clearOutcome(); foundOpen = true },
                )
            }
        }
        if (founding != null) PeopleFounding(founding, invitations, foundOpen, onClose = { foundOpen = false }, onFounded = onFounded)
        when (state) {
            // Not asked yet: the frame, and no sentence.
            GroupsSectionState.IDLE -> Unit
            GroupsSectionState.LOADING -> StateBlock(ListState.Loading, tag = PeopleTags.GROUPS_LOADING, inline = true)
            GroupsSectionState.ERROR -> StateBlock(
                ListState.Error(
                    title = localizedString("mobile.people_groups_read_failed"),
                    detail = (read as? GroupsRead.Failed)?.detail,
                ),
                tag = PeopleTags.GROUPS_ERROR, inline = true, action = retry,
            )
            GroupsSectionState.REFUSED -> {
                val refusal = (read as GroupsRead.Refused).refusal
                StateBlock(
                    ListState.Error(title = refusalSentence(refusal.reasonId, refusal.detail)),
                    tag = PeopleTags.GROUPS_REFUSED, inline = true, action = retry,
                )
            }
            GroupsSectionState.EMPTY -> StateBlock(
                ListState.Empty(localizedString("mobile.people_groups_empty"), glyph = GlyphName.PEOPLE),
                tag = PeopleTags.GROUPS_EMPTY, inline = true,
            )
            GroupsSectionState.POPULATED -> {
                val rows = groupRows((read as GroupsRead.Listed).groups, notes)
                Column(
                    Modifier.fillMaxWidth().testable(PeopleTags.GROUPS_POPULATED),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (room in rows) GroupRow(room, onOpen = { onOpen(room) })
                    // Every listed room was the notes room: nothing is left to list, and the section says so.
                    if (rows.isEmpty()) Text(localizedString("mobile.people_groups_empty"), style = type.body, color = t.mute)
                }
                // The notes read got no answer: the notes room cannot be told from a group of one, and is drawn as one.
                if (notes == NotesRoomsRead.Failed) {
                    val line = localizedString("mobile.people_notes_unread")
                    Text(line, style = type.body, color = t.dim, modifier = Modifier.testable(PeopleTags.NOTES_UNREAD, line))
                }
            }
        }
    }
}

/**
 * CSD-102's founding card on People (CSD-005 `founding`): the same card, write and outcome lines as on Chats and on
 * the circle's hub, under the words "New group". What the node said to the write is drawn under the card's place.
 */
@Composable
private fun PeopleFounding(
    founding: ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel,
    invitations: ai.ciris.mobile.shared.viewmodels.InvitationsViewModel?,
    open: Boolean,
    onClose: () -> Unit,
    onFounded: () -> Unit,
) {
    val busy by founding.busy.collectAsState()
    val refusal by founding.refusal.collectAsState()
    val applied by founding.applied.collectAsState()
    val contacts by founding.contacts.collectAsState()
    val edition by founding.edition.collectAsState()
    val support = invitations?.support.readOr(InviteSupport.UNKNOWN)
    // The card's picker lists the person's contacts, and the card reads the edition: asked when it opens.
    LaunchedEffect(open) { if (open) founding.refresh() }
    LaunchedEffect(applied) { if (applied != null) onFounded() }
    // No answer is not a no: the group may be there (CSD-102 §2.2).
    LaunchedEffect(refusal) { if (refusal?.answered == false) onFounded() }
    if (open) {
        Column(Modifier.fillMaxWidth().testable(PeopleTags.FOUNDING)) {
            CreateCommunityCard(
                tierKey = "",
                contacts = contacts,
                foundAlone = support == InviteSupport.INVITES,
                busy = busy,
                onCreate = { name, members, protocol ->
                    founding.create(name, members, protocol)
                    onClose()
                },
                onCancel = onClose,
                edition = edition,
                title = localizedString("mobile.people_group_new"),
            )
        }
    }
    RefusalLine(refusal)
    AppliedLine(applied)
}

@Composable
private fun GroupRow(room: CommunityRoom, onOpen: () -> Unit) {
    val id = room.communityId
    // The circle the read serves for this group (CSD-149 §2.3): never a grouping of the client's own.
    val scope = (room.cohortScope ?: room.tier).let { cohortScopeOf(it) }
    ItemRow(
        glyph = GlyphName.PEOPLE,
        title = groupName(room).ifBlank { localizedString("mobile.group_name_unknown") },
        // How many people the node counts in it; nothing where it sent no count. Never the group's id.
        secondary = groupPeopleLine(room.peopleCount)?.let { (key, n) ->
            if (n == null) localizedString(key) else localizedString(key, "count", n)
        },
        tag = PeopleTags.group(id),
        // Under the name: beside it, a long circle's name left "Open" no room on a phone.
        controls = if (scope == null) null else ({ ScopePill(scope, tag = PeopleTags.groupScope(id)) }),
        trailing = {
            Chip(ChipSpec(
                label = localizedString("mobile.files_open"),
                tag = PeopleTags.groupOpen(id),
                kind = ChipKind.CHOICE,
                tone = Tone.BRAND,
                onClick = onOpen,
            ))
        },
        onClick = onOpen,
    )
}

/**
 * THE ONE OUTCOME LINE (CSD-005 `result`; CIRISConstitution#282, ruling 2): what the last add, remove or decline
 * left. It names the act it answers, says a refusal by its reason id and no answer as no answer, and has one Close
 * that puts it away and changes nothing else. "Open chat" is offered while it says a person was added, and "Add them
 * again", the way back, while it says one was removed.
 */
@Composable
internal fun PeopleOutcomeLine(
    outcome: PeopleOutcome,
    edition: NodeEdition,
    /** Where the request to the person just added stands. It moves while the line is up, so the line never outlives it. */
    request: ai.ciris.mobile.shared.viewmodels.ChatRequestState? = null,
    onOpenChat: (Contact) -> Unit,
    onAddAgain: (String?) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val tag = outcomeTag(outcome.result) ?: return
    val act = outcomeActKey(outcome.result)?.let { localizedString(it) }.orEmpty()
    val words = outcomeWords(outcome)
    val tone = when (outcome.result) {
        PeopleResult.ADD_REFUSED, PeopleResult.ADD_FAILED, PeopleResult.REMOVE_REFUSED, PeopleResult.REMOVE_FAILED,
        PeopleResult.DECLINE_REFUSED, PeopleResult.DECLINE_FAILED,
        -> Tone.DANGER
        PeopleResult.ADDED -> if ((outcome as PeopleOutcome.Added).how == AddContactOutcome.PENDING) Tone.DIM else Tone.OK
        PeopleResult.REMOVED -> if ((outcome as PeopleOutcome.Removed).removal is ContactRemoval.StillActive) Tone.INK else Tone.OK
        else -> Tone.DIM
    }
    val line = t.tone(tone)
    Column(
        Modifier.fillMaxWidth()
            .clip(CirisShape.card)
            .background(t.raised)
            .border(CirisShape.hairlineWidth, if (tone == Tone.DANGER) line else t.hairline, CirisShape.card)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(act.uppercase(), style = type.label, color = t.mute)
        Text(words.line, style = type.body, color = line, modifier = Modifier.testable(tag, words.line))
        words.detail?.let { Text(it, style = type.body, color = t.dim) }
        // Saved here is one fact and the request is another (CIRISClient#646). Its Try again is on the person's row.
        (outcome as? PeopleOutcome.Added)?.contact?.let { c ->
            ai.ciris.mobile.shared.ui.components.requestWords(request, c.knownName() ?: ai.ciris.mobile.shared.ceg.PersonNames.known(c.keyId))
        }?.let { Text(listOfNotNull(it.line, it.reason).joinToString(" "), style = type.body, color = t.tone(it.tone)) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val added = (outcome as? PeopleOutcome.Added)?.contact
            if (added != null) {
                CirisTextButton(localizedString("mobile.contacts_open_chat"), tag = PeopleTags.ADD_OPEN_CHAT, onClick = { onOpenChat(added) })
            }
            val removed = (outcome as? PeopleOutcome.Removed)?.takeIf { it.canAddAgain }
            if (removed != null) {
                CirisTextButton(localizedString("mobile.contacts_add_again"), tag = PeopleTags.RESULT_ADD_AGAIN, onClick = { onAddAgain(removed.personId) })
            }
            CirisTextButton(localizedString("common_close"), tag = PeopleTags.RESULT_DISMISS, onClick = onDismiss)
        }
    }
}

/** Whom a removal's line names: what they were called while they were listed, else a name this device knows, never their key (CIRISClient#406). */
private fun personOf(name: String?, keyId: String): String =
    name ?: ai.ciris.mobile.shared.ceg.PersonNames.known(keyId) ?: ai.ciris.mobile.shared.ceg.unnamedPerson()

private class OutcomeWords(val line: String, val detail: String? = null)

/** A refusal's words: the bundle's sentence for the reason id, else the node's own English, which says nothing the sentence doesn't. */
@Composable
private fun refusalWords(reasonId: String?, detail: String?, fallbackKey: String): OutcomeWords =
    OutcomeWords(if (reasonId == null && detail.isNullOrBlank()) localizedString(fallbackKey) else refusalSentence(reasonId, detail))

@Composable
private fun outcomeWords(outcome: PeopleOutcome): OutcomeWords = when (outcome) {
    PeopleOutcome.None -> OutcomeWords("")
    is PeopleOutcome.Added -> when (outcome.how) {
        AddContactOutcome.ALREADY -> OutcomeWords(localizedString("mobile.contacts_add_already"))
        AddContactOutcome.PENDING -> OutcomeWords(localizedString("mobile.contacts_add_pending_unnamed"))
        else -> {
            // Their name when one is known; else a sentence of its own. Never the key (CIRISClient#406, #414).
            val named = outcome.contact?.let { it.knownName() ?: ai.ciris.mobile.shared.ceg.PersonNames.known(it.keyId) }
            OutcomeWords(
                named?.let { localizedString("mobile.contacts_saved", "who", it) } ?: localizedString("mobile.contacts_saved_unnamed"),
            )
        }
    }
    PeopleOutcome.DeviceCode -> OutcomeWords(localizedString("mobile.contacts_add_device_code"))
    is PeopleOutcome.AddRefused -> refusalWords(outcome.reasonId, outcome.detail, "mobile.contacts_add_not_known")
    PeopleOutcome.AddFailed -> OutcomeWords(localizedString("mobile.contacts_add_not_known"))
    is PeopleOutcome.Removed -> {
        val who = personOf(outcome.name, outcome.removal.keyId)
        when (val r = outcome.removal) {
            is ContactRemoval.StillActive -> OutcomeWords(
                localizedString("mobile.contacts_remove_remaining_title", "who", who),
                (listOf(localizedString("mobile.contacts_remove_remaining_body", "count", r.withdrawn.toString())) + r.remainingGrants)
                    .joinToString("\n"),
            )
            is ContactRemoval.RemovedFromList -> OutcomeWords(localizedString(r.wordsKey(), "who", who))
            else -> OutcomeWords(localizedString("mobile.contacts_removed", "who", who))
        }
    }
    is PeopleOutcome.RemoveRefused -> refusalWords(outcome.reasonId, outcome.detail, "mobile.contacts_remove_not_known")
    is PeopleOutcome.RemoveFailed ->
        OutcomeWords(localizedString("mobile.contacts_remove_not_known", "who", personOf(outcome.name, outcome.keyId)))
    is PeopleOutcome.DeclineRefused -> refusalWords(outcome.reasonId, outcome.detail, "mobile.contacts_chat_decline_failed")
    PeopleOutcome.DeclineFailed -> OutcomeWords(localizedString("mobile.contacts_chat_decline_not_known"))
}
