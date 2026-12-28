package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.ceg.formatDate
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.models.federation.displayName
import ai.ciris.mobile.shared.models.federation.knownName
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.chatLine
import ai.ciris.mobile.shared.models.federation.ContactReach
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.Chip
import ai.ciris.mobile.shared.ui.primitives.ChipKind
import ai.ciris.mobile.shared.ui.primitives.ChipSpec
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextField
import ai.ciris.mobile.shared.ui.primitives.FieldRow
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.QrScanAction
import ai.ciris.mobile.shared.ui.primitives.Receipt
import ai.ciris.mobile.shared.ui.primitives.ReceiptSheet
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.RowFlag
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.ui.theme.tone
import ai.ciris.mobile.shared.viewmodels.AddContactOutcome
import ai.ciris.mobile.shared.viewmodels.ContactCodeState
import ai.ciris.mobile.shared.viewmodels.wordsKey
import ai.ciris.mobile.shared.viewmodels.ContactRemoval
import ai.ciris.mobile.shared.viewmodels.ContactsRead
import ai.ciris.mobile.shared.viewmodels.ContactsViewModel
import ai.ciris.mobile.shared.viewmodels.isNoAnswer
import ai.ciris.mobile.shared.viewmodels.PendingContact
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.models.capability.NodeEdition

/**
 * **People** — the node client's home surface, and wave 0's proof that the
 * nine primitives can express a real screen: a list, an empty state, a loading
 * state, and a failed read that is never drawn as an empty list.
 *
 * Two modes, and they read two different sets on purpose:
 *
 *  - **Browse mode** (default): the owner's CONTACTS (``GET /v1/contacts``) —
 *    the people a `consent:replication:v1` grant stands with, each carrying the
 *    derived `chat_community_id` for their two-person room. Tapping one opens
 *    the chat; long-press (or the hamburger) opens its receipt. When the list
 *    is EMPTY the screen lands on the add-a-contact card as the primary action,
 *    because an empty list has exactly one useful next move.
 *  - **Picker mode** ([onPeerPicked] != null): the node's KNOWN PEERS
 *    (``GET /v1/federation/peers``), each row offering a "Choose" chip. A peer
 *    listing is furniture, not a claim, so those rows carry no receipt.
 *
 * Every element is built from `ui/primitives`; the file names no colour and
 * reads no Material scheme. Test tags are the downstream contract and are
 * unchanged from the Contacts screen this replaces — see [PeopleTags].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactsScreen(
    viewModel: ContactsViewModel,
    onBack: () -> Unit,
    /**
     * Open the two-person chat with this contact, by its room's id. Browse mode only. The last is their invitation whose
     * accept was just confirmed, or null.
     */
    onOpenChat: (Contact, String, String?) -> Unit = { _, _, _ -> },
    /** When non-null the screen is in picker mode — each row shows a "Choose" button. */
    onPeerPicked: ((LocalPeerState) -> Unit)? = null,
    /** Contact requests (CSD-109), drawn above the list in browse mode. Null draws none. */
    requests: ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel? = null,
    /** The person's own federation ID by name, drawn at the top of Share my ID (CIRISClient#405). */
    ownIdentity: (@Composable () -> Unit)? = null,
    /**
     * People as the destinations shell's second place (CSD-005 §2, CSD-149; CIRISClient#383): the Groups section, the
     * camera as context and the one outcome line. Null is the contacts picker Delegations opens.
     */
    destination: PeopleDestination? = null,
    /** Looks for a contact's chat before anything opens, and holds the sheet that starts one. Null in the picker. */
    chats: ai.ciris.mobile.shared.viewmodels.ChatsViewModel? = null,
) {
    if (destination == null) {
        ContactsScreenBody(viewModel, chats, onBack, onOpenChat, onPeerPicked, requests, ownIdentity, null, {})
        return
    }
    // `camera` is context (CIRISConstitution#282, ruling 1): settled before the screen opened. A permission the
    // person grants or refuses while it is open that changes the value ends the run: the screen opens again under
    // the new value, its locals at their start (the add card as it opens, the field empty, no outcome line).
    var access by remember { mutableStateOf(destination.camera) }
    androidx.compose.runtime.key(cameraContextOf(access)) {
        ContactsScreenBody(viewModel, chats, onBack, onOpenChat, onPeerPicked, requests, ownIdentity, destination.copy(camera = access)) { access = it }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContactsScreenBody(
    viewModel: ContactsViewModel,
    chats: ai.ciris.mobile.shared.viewmodels.ChatsViewModel?,
    onBack: () -> Unit,
    openRoom: (Contact, String, String?) -> Unit,
    onPeerPicked: ((LocalPeerState) -> Unit)?,
    requests: ai.ciris.mobile.shared.viewmodels.ContactRequestsViewModel?,
    ownIdentity: (@Composable () -> Unit)?,
    destination: PeopleDestination?,
    onCamera: (ai.ciris.mobile.shared.platform.QrCameraAccess) -> Unit,
) {
    val pickerMode = onPeerPicked != null
    // The panel that blocks or unblocks (CSD-152); each row asks about its own person as it comes up. Null where the device serves no block.
    val blocking = ai.ciris.mobile.shared.ui.components.blockingOffered().takeIf { !pickerMode }
    val t = CirisTheme.tokens
    val type = CirisTheme.type

    val contacts by viewModel.contacts.collectAsState()
    val peers by viewModel.peers.collectAsState()
    val peersLoading by viewModel.loading.collectAsState()
    val contactsLoading by viewModel.contactsLoading.collectAsState()
    // The contact read has its own flag: the peer read's answer used to end the
    // shared one while the contacts were still out, so no loading was drawn.
    val loading = if (pickerMode) peersLoading else contactsLoading
    val listRead by viewModel.listRead.collectAsState()
    val error by viewModel.error.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val addBusy by viewModel.addBusy.collectAsState()
    val addRefusalReasonId by viewModel.addRefusalReasonId.collectAsState()
    val addError by viewModel.addError.collectAsState()
    val addNotKnown by viewModel.addNotKnown.collectAsState()
    val justAdded by viewModel.justAdded.collectAsState()
    val chatIneligible by viewModel.chatIneligible.collectAsState()
    val addOutcome by viewModel.addOutcome.collectAsState()
    val contactCode by viewModel.contactCode.collectAsState()
    val contactCodeNodes by viewModel.contactCodeNodes.collectAsState()
    val contactCodeTicked by viewModel.contactCodeTicked.collectAsState()
    val contactCodeRefusal by viewModel.contactCodeRefusal.collectAsState()
    val makeReachable by viewModel.makeReachable.collectAsState()
    val codeOpen = !pickerMode && contactCode != ContactCodeState.Closed
    val toggleCode = { if (codeOpen) viewModel.closeContactCode() else viewModel.openContactCode() }

    // "No contacts yet" is this visit's answer, never a held one (CSD-005 `list`: empty needs an answer). The read is
    // the app's and can still hold one from before People opened, taken before someone was added from elsewhere;
    // drawn as it is, it opens the add card over an empty list for a moment before this visit's read lands (the
    // group clip, 2026-12-21). So until that read is back, a held empty answer is drawn as the read still out.
    var visitReadBack by remember { mutableStateOf(pickerMode) }
    LaunchedEffect(Unit) {
        chats?.beginVisit()
        viewModel.load().join()
        visitReadBack = true
    }
    // The People destination asks its groups when it opens, with its contacts (CSD-005 `load`). Until it has, the
    // section draws loading, never what an earlier visit left (`visitShows`).
    var groupsAsked by remember { mutableStateOf(false) }
    if (destination != null) LaunchedEffect(Unit) {
        viewModel.loadGroups()
        groupsAsked = true
    }
    // What the last add said is about this visit: it does not outlive the screen. Leaving lets go of the outcome line too.
    DisposableEffect(Unit) { onDispose { viewModel.endVisit() } }

    // The add card is ALWAYS presented over an empty contact list — that is the
    // "land on Add a Contact" rule. Over a non-empty list it is opt-in so the
    // conversations stay the first thing on screen — opened from the header's
    // labelled "Add contact" action, which is on screen in BOTH cases
    // (CIRISClient#187: a bare glyph there was never found, and once the
    // canonical shows up as a contact, CIRISServer#775, the list is never
    // empty). It also stays up while the last add's outcome is still showing:
    // a first add from the forced card used to vanish with its "Open chat"
    // the moment the list stopped being empty.
    val pendingContacts by viewModel.pendingContacts.collectAsState()
    var addExpanded by remember { mutableStateOf(false) }
    var addKeyId by remember { mutableStateOf("") }
    // An answered add took the code: the field empties. A refused or unanswered one keeps it, to be corrected.
    if (destination != null) {
        val outcomeSeq by viewModel.outcomeSeq.collectAsState()
        LaunchedEffect(outcomeSeq) {
            val r = viewModel.outcome.value.result
            if (r == ai.ciris.mobile.shared.viewmodels.PeopleResult.ADDED || r == ai.ciris.mobile.shared.viewmodels.PeopleResult.DEVICE_CODE) addKeyId = ""
        }
    }
    val listIsEmpty = contacts.isEmpty() && pendingContacts.isEmpty() && searchQuery.isBlank()
    // Exactly one state for the list (CSD-005 `list`). A held code is a row, so a
    // list of only held codes is not empty.
    val listState = peopleListState(listRead, loading || !visitReadBack, hasRows = contacts.isNotEmpty() || pendingContacts.isNotEmpty())
    val addResult = addResultOf(
        notKnown = addNotKnown,
        refused = addRefusalReasonId != null || addError != null,
        answered = justAdded != null || addOutcome != null,
    )
    // Forced open only over a list the node ANSWERED empty: a failed, refused or
    // unfinished read says nothing about the list, so it opens nothing.
    val showAddCard = !pickerMode &&
        addCardShown(addExpanded, listState, searching = searchQuery.isNotBlank(), addLineShowing = addResult != AddResult.NONE)

    // The receipt sheet: one at a time, opened from a row's hamburger or long-press.
    var receiptFor by remember { mutableStateOf<Receipt?>(null) }
    val attesterGloss = localizedString("mobile.receipt_contact_attester_person")
    val openChatLabel = localizedString("mobile.contacts_open_chat")
    val scopeNote = localizedString("mobile.receipt_contact_scope_note")
    // "Kept on this device only. Nothing was signed." is not said where a removal ends the contact on all of this person's
    // devices: the same sheet says that ([RemoveMeans]; CSD-006 section 6, question 3).
    val localDimension = if (viewModel.removalEndsContact()) "" else localizedString("mobile.receipt_contact_local")

    // Remove a contact (CSD-005, CIRISServer#657): the receipt's act → DELETE. A way out, so one step (CC 4.5.13); the
    // receipt says what it does, and the outcome line offers to add them again.
    val removing by viewModel.removing.collectAsState()
    val removal by viewModel.removal.collectAsState()
    val outcome by viewModel.outcome.collectAsState()
    val removeLabel = localizedString("mobile.contacts_remove")
    val addAgain: (String?) -> Unit = { personId ->
        addKeyId = personId.orEmpty()
        addExpanded = true
        viewModel.clearRemoval()
        viewModel.dismissOutcome()
    }

    // Adding a person signs rows for them, so it is asked first (CSD-005 section 2.1): Add opens this sheet, and so does
    // Try again on a held code, by that code. Only a sheet's confirm sends POST /v1/contacts.
    var confirmAdd by remember { mutableStateOf(false) }
    var confirmRetry by remember { mutableStateOf<String?>(null) }

    // An invitation to talk (0.5.218): accept is behind a ConfirmSheet, decline is one step.
    val pairInvites by viewModel.pairInvites.collectAsState()
    val requestStates by viewModel.requests.collectAsState()
    val requestActsFailed by viewModel.requestActsFailed.collectAsState()
    val declining by viewModel.declining.collectAsState()
    val declineRefusal by viewModel.declineRefusal.collectAsState()
    var confirmAccept by remember { mutableStateOf<Contact?>(null) }
    // A row's sheet and its receipt stand over the list that holds the row: one that is asked again, or is no list, closes
    // them. The add's sheet stands over the card with a code in its field.
    val populated = pickerMode || listState == PeopleListState.POPULATED
    val addCardUp = if (destination == null) showAddCard
    else addCardShown(addExpanded, listState, searching = searchQuery.isNotBlank(), addLineShowing = false)
    val canAskAdd = !pickerMode && addCardUp && addKeyId.isNotBlank()
    val retryAsked = pendingContacts.firstOrNull { populated && it.code == confirmRetry }
    val acceptAsked = confirmAccept?.takeIf { populated && viewModel.invitationOf(it.keyId) != null }
    LaunchedEffect(populated, pendingContacts, pairInvites) {
        if (!populated) receiptFor = null
        if (retryAsked == null) confirmRetry = null
        if (acceptAsked == null) confirmAccept = null
    }
    LaunchedEffect(canAskAdd) { if (!canAskAdd) confirmAdd = false }
    // The list re-reads itself while it is on screen (CSD-005), and stands back while a
    // confirm or the add card is open so a row is not replaced under it. A failed quiet
    // read draws nothing.
    val sheetOpen by androidx.compose.runtime.rememberUpdatedState(
        confirmAccept != null || confirmAdd || confirmRetry != null || addExpanded || receiptFor != null,
    )
    LaunchedEffect(Unit) {
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (true) {
            pace.pause(CONTACTS_POLL_MS)
            viewModel.poll(sheetOpen = sheetOpen)?.join()
        }
    }
    // A press opens their chat, or says why it does not: it never starts one (CSD-110 section 2.0).
    val onOpenChat: (Contact) -> Unit = { c -> chats?.pick(c) { who, room -> openRoom(who, room, null) } }
    // Rows stand once this visit's read is back, so what is held before that is the last visit's.
    val lookedAt = chats?.lookedAt.readOr(null)?.takeIf { visitReadBack && !pickerMode }
    // The look found that they asked: that is answered with the accept sheet, not with a line.
    LaunchedEffect(lookedAt) {
        val asks = lookedAt?.takeIf { it.found == ai.ciris.mobile.shared.api.ChatWithPerson.INVITED_BY_THEM } ?: return@LaunchedEffect
        if (viewModel.invitationOf(asks.contactKeyId) != null) contacts.firstOrNull { it.keyId == asks.contactKeyId }?.let { confirmAccept = it }
    }
    chats?.let { StartChatSheet(it, onChat = { c, room -> openRoom(c, room, null) }) { c, made -> openRoom(c, made.communityId, null) } }
    // Someone whose invitation is waiting is answered with the accept confirm, never straight in.
    val openOrAccept: (Contact) -> Unit = { c ->
        when (contactPress(invited = pairInvites.containsKey(c.keyId), deviceOnly = c.deviceOnly)) {
            ContactPress.ACCEPT_INVITATION -> confirmAccept = c
            ContactPress.OPEN_CHAT -> onOpenChat(c)
            ContactPress.NOTHING -> Unit
        }
    }

    Scaffold(
        containerColor = t.ground,
        topBar = {
            // ONE TITLE (CSD-149 §2.1, 1): under the destinations shell the top bar already says "People", so the
            // screen publishes no title of its own there. Today's grid publishes its title as it did.
            val titleSlot = if (destination != null) null else ai.ciris.mobile.shared.ui.shell.LocalShellCardTitle.current
            androidx.compose.runtime.CompositionLocalProvider(ai.ciris.mobile.shared.ui.shell.LocalShellCardTitle provides titleSlot) {
            ScreenTopBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = t.ground,
                    scrolledContainerColor = t.ground,
                    titleContentColor = t.ink,
                    navigationIconContentColor = t.dim,
                    actionIconContentColor = t.dim,
                ),
                title = {
                    Text(
                        if (pickerMode) localizedString("mobile.contacts_title_picker")
                        else localizedString("mobile.people_title"),
                        style = type.title,
                    )
                },
                navigationIcon = {
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testableWithHandler(PeopleTags.BACK) { onBack() },
                        ) {
                            Icon(CIRISIcons.arrowBack, contentDescription = localizedString("common_back"), tint = t.dim)
                        }
                    } else {
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    if (!pickerMode) {
                        // Share my contact code (CSD-092): one card, reached from
                        // every circle's People tab.
                        // Labelled, like Add contact beside it: as a bare share
                        // glyph it went unfound (Eric, 2026-12-05), the same way
                        // the add glyph did (#187).
                        CirisTextButton(
                            label = localizedString("mobile.contact_code_open"),
                            tag = PeopleTags.CODE_OPEN,
                            // The sign of a code to be read by a camera: it shows one.
                            glyph = GlyphName.FEDCODE,
                            onClick = toggleCode,
                        )
                        // Labelled, not a bare glyph: the one add entry point
                        // that is reachable whatever the list holds (#187). A
                        // toggle — it closes the card too — and the flows'
                        // cleanup relies on that.
                        CirisTextButton(
                            label = localizedString("mobile.contacts_add_open"),
                            tag = PeopleTags.ADD_OPEN,
                            // A person with a plus. The drawing is named for the group it was made for.
                            glyph = GlyphName.NEW_GROUP,
                            onClick = { addExpanded = !addExpanded },
                        )
                    }
                    RefreshAction(PeopleTags.REFRESH, reading = loading, onRefresh = { viewModel.refresh() }) {
                        Glyph(GlyphName.REFRESH, tint = if (loading) t.mute else t.dim, contentDescription = localizedString("common_refresh"))
                    }
                },
            )
            }
        },
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            // ── Share my contact code ─────────────────────────────────────────
            // Open, it IS the body: a QR, the code and the picker do not fit
            // above a list on a phone, and this is a task with an end.
            if (codeOpen) {
                // Drivable (`testableVerticalScroll`), not a bare verticalScroll:
                // on 0.5.218, the first node to serve the code, the QR sits below
                // the fold and the harness's /scroll could not reach it (run
                // 36905352239, csd_092 `a_reachable_code`, every desktop leg).
                Column(Modifier.fillMaxSize().testableVerticalScroll(name = "contact_code")) {
                    ContactCodeCard(
                        state = contactCode,
                        nodesChoice = contactCodeNodes,
                        ticked = contactCodeTicked,
                        refusal = contactCodeRefusal,
                        makeReachable = makeReachable,
                        onChoose = viewModel::setContactCodeNodes,
                        onToggleNode = viewModel::toggleContactCodeNode,
                        onMakeReachable = viewModel::makeThisDeviceReachable,
                        onClose = viewModel::closeContactCode,
                        ownBlock = ownIdentity,
                    )
                }
                return@Column
            }

            // ── Search ────────────────────────────────────────────────────────
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                CirisTextField(
                    tag = PeopleTags.SEARCH,
                    value = searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = if (pickerMode) localizedString("mobile.contacts_search_peers_hint")
                    // A row shows a name, so the hint asks for people; a pasted key id is still matched.
                    else localizedString(if (destination != null) "mobile.people_search_hint" else "mobile.contacts_search_hint"),
                )
            }

            // ── People as a destination: one list in the card's order (PeopleDestination.kt) ──
            if (destination != null && !pickerMode) {
                PeopleDestinationBody(
                    viewModel = viewModel,
                    requests = requests,
                    host = PeopleBodyHost(
                        visitAnswered = visitReadBack,
                        lookedAt = lookedAt,
                        groupsAsked = groupsAsked,
                        addExpanded = addExpanded,
                        addKey = addKeyId,
                        onAddKey = { addKeyId = it },
                        onOpenChat = openOrAccept,
                        onOpenAdded = { c -> viewModel.dismissOutcome(); addExpanded = false; onOpenChat(c) },
                        receiptOf = { contact ->
                            contactReceipt(
                                contact, attesterGloss, openChatLabel, scopeNote,
                                onOpenChat = { receiptFor = null; openOrAccept(contact) },
                                removeLabel = removeLabel.takeIf { removing == null },
                                onRemove = { receiptFor = null; viewModel.removeContact(contact.keyId) },
                                renameLabel = localizedString("mobile.own_id_rename").takeIf { contact.nameServed },
                                onRename = { receiptFor = null; viewModel.startRename(contact) },
                                blockLabel = blocking?.let { ai.ciris.mobile.shared.ui.components.blockLabel(contact.keyId) },
                                onBlock = { receiptFor = null; blocking?.ask(contact.keyId, contact.knownName()) },
                                edition = viewModel.edition(),
                                localDimension = localDimension,
                            )
                        },
                        onOpenReceipt = { receiptFor = it },
                        onAdd = { confirmAdd = true },
                        onAddAgain = addAgain,
                        onRetryHeld = { confirmRetry = it.code },
                        camera = destination.camera,
                        onCamera = onCamera,
                        onOpenGroup = destination.onOpenGroup,
                        founding = destination.founding,
                        invitations = destination.invitations,
                        onRequestsSeen = destination.onRequestsSeen,
                    ),
                )
                return@Column
            }

            // ── Error (list-level) — an error, never mistaken for an empty list ──
            // Browse mode draws what the node said to the contact read. A read that
            // failed (no answer, or a 404 with no reason) says the node did not
            // answer and offers the retry; a refusal says the node's reason by its id.
            val refusal = (listRead as? ContactsRead.Refused)?.refusal
            val listError: ListState.Error? = when {
                pickerMode -> error?.let { ListState.Error(title = localizedString(it)) }
                listState == PeopleListState.ERROR -> ListState.Error(
                    title = localizedString("mobile.contacts_read_failed_title"),
                    body = localizedString("mobile.contacts_read_failed_body"),
                    detail = (listRead as? ContactsRead.Failed)?.detail,
                )
                // The node's reason by its id; its own English only where the bundle has no sentence for it.
                listState == PeopleListState.REFUSED && refusal != null -> ListState.Error(
                    title = ai.ciris.mobile.shared.ui.components.refusalSentence(refusal.reasonId, refusal.detail),
                )
                else -> null
            }
            val listRetry: (@Composable () -> Unit)? =
                if (pickerMode || listState != PeopleListState.ERROR) null
                else ({ CirisTextButton(localizedString("mobile.common_retry"), tag = PeopleTags.LIST_RETRY, onClick = { viewModel.refresh() }) })

            // ── What the last removal did ─────────────────────────────────────
            // The two outcome lines stay above the list, as People's outcome line
            // does under the destinations shell: a result is on screen when its
            // write ends wherever the list is scrolled to. Each is one block.
            removal?.let { r ->
                RemovalOutcome(
                    r, onDismiss = viewModel::clearRemoval,
                    onAddAgain = { addAgain((outcome as? ai.ciris.mobile.shared.viewmodels.PeopleOutcome.Removed)?.personId) },
                )
            }

            // ── A decline the node refused, by name ──────────────────────────
            declineRefusal?.let { r ->
                StateBlock(
                    ListState.Error(
                        title = if (r.isNoAnswer()) localizedString("mobile.contacts_chat_decline_not_known")
                        else ai.ciris.mobile.shared.ui.components.reasonSentence(r.reasonId)
                            ?: localizedString("mobile.contacts_chat_decline_failed"),
                        detail = r.detail,
                    ),
                    tag = PeopleTags.DECLINE_REFUSAL, inline = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    action = { CirisTextButton(localizedString("common_close"), tag = "btn_contacts_chat_decline_refusal_dismiss", onClick = viewModel::clearDeclineRefusal) },
                )
            }

            // ── Empty, beside the add card ────────────────────────────────────
            // An answered empty list is drawn as empty, never as nothing. With the
            // add card on screen the block goes above it, inline, so a short
            // window still shows both; without the card it fills the body below.
            val emptyBlock: @Composable (Boolean) -> Unit = { inline ->
                StateBlock(
                    ListState.Empty(
                        message = when {
                            searchQuery.isNotBlank() && pickerMode ->
                                localizedString("mobile.contacts_peers_no_match", "query", searchQuery)
                            searchQuery.isNotBlank() ->
                                localizedString("mobile.contacts_no_match", "query", searchQuery)
                            pickerMode -> localizedString("mobile.contacts_peers_empty")
                            else -> localizedString("mobile.contacts_empty_title")
                        },
                        glyph = GlyphName.PERSON,
                    ),
                    tag = PeopleTags.EMPTY, inline = inline,
                    modifier = if (inline) Modifier.padding(horizontal = 16.dp, vertical = 4.dp) else Modifier,
                )
            }
            // ── Add someone ───────────────────────────────────────────────────
            // The card and the requests are the list's first items, so the body
            // scrolls as one. Above a LazyColumn that takes what is left, an open
            // card on a phone left the list no height at all, and no row could be
            // scrolled to, by a person or by the harness (CIRISClient#427). Over
            // an EMPTY list they used to be drawn into the plain Column instead,
            // with nothing to scroll: on a phone the forced add card filled the
            // window and a contact request that arrived under it (someone used
            // this person's code) was drawn below the fold with no way to reach
            // it (0.6.15, Android). Every branch is now this one list.
            // Rows stand only under an answer that has them: not while the list is asked again, nor under a failed or refused read.
            val listEmptyNow = if (pickerMode) peers.isEmpty() else !populated
            val addCard: @Composable () -> Unit = {
                AddContactCard(
                    keyId = addKeyId,
                    // The card's line is about the code that was sent; a changed code lets go of it.
                    onKeyIdChange = { addKeyId = it; viewModel.clearAddOutcome() },
                    busy = addBusy,
                    emptyState = listIsEmpty,
                    refusalReasonId = addRefusalReasonId,
                    refusalDetail = addError,
                    notKnown = addNotKnown,
                    justAdded = justAdded,
                    addOutcome = addOutcome,
                    pendingWho = pendingContacts.lastOrNull()?.let { pendingWho(it) },
                    onSubmit = { confirmAdd = true },
                    onOpenChat = {
                        justAdded?.let { c ->
                            viewModel.consumeJustAdded()
                            addKeyId = ""
                            addExpanded = false
                            onOpenChat(c)
                        }
                    },
                    onDismissAdded = { viewModel.clearAddOutcome(); addKeyId = "" },
                    edition2 = viewModel.edition() == NodeEdition.EDITION_2,
                )
            }
            // ── Contact requests (CSD-109) ────────────────────────────────────
            // Above every list state: a person with no contacts yet is exactly
            // the one most likely to have someone asking to connect.
            val showRequests = !pickerMode && requests != null

            // ── The list: every branch, one drivable scroll container ─────────
            LazyColumn(
                // Drivable: `/scroll` reaches this list, not a container beside it (#427).
                state = rememberTestableLazyListState(name = PeopleTags.LIST),
                // `contacts_list` is the populated state's tag (CSD-005 `list`): an
                // empty, loading or failed list scrolls the same but is not tagged so.
                modifier = Modifier.fillMaxSize().then(if (listEmptyNow) Modifier else Modifier.testable(PeopleTags.LIST)),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // The blocks and cards carry their own 16 dp inset; they bleed
                // through the list's so they line up with the search field.
                listError?.let { e ->
                    item(key = "list_error") {
                        Box(Modifier.bleedHorizontal(16.dp)) {
                            StateBlock(
                                e, tag = PeopleTags.ERROR, inline = true,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                action = listRetry,
                            )
                        }
                    }
                }
                if (!pickerMode && listState == PeopleListState.EMPTY && showAddCard) {
                    item(key = "empty_inline") { Box(Modifier.bleedHorizontal(16.dp)) { emptyBlock(true) } }
                }
                if (showAddCard) item(key = "add_card") { Box(Modifier.bleedHorizontal(16.dp)) { addCard() } }
                if (showRequests) requests?.let { r ->
                    item(key = "contact_requests") { Box(Modifier.bleedHorizontal(16.dp)) { ContactRequestsSection(r) } }
                }
                // ── Loading / Empty ───────────────────────────────────────────
                // A pending code is a row (never a contact), so a list of only
                // pending rows is not empty. Empty is drawn only for an answer: a
                // read that failed or was refused has its block above and nothing
                // here; with the add card on screen the empty block is above it.
                if (listEmptyNow) {
                    if (loading || (!pickerMode && listState == PeopleListState.LOADING)) {
                        item(key = "loading") {
                            Box(Modifier.fillParentMaxWidth().fillParentMaxHeight(0.5f), contentAlignment = Alignment.Center) {
                                StateBlock(ListState.Loading, tag = PeopleTags.LOADING)
                            }
                        }
                    } else if (pickerMode || (listState == PeopleListState.EMPTY && !showAddCard)) {
                        item(key = "empty") {
                            Box(Modifier.fillParentMaxWidth().fillParentMaxHeight(0.5f), contentAlignment = Alignment.Center) { emptyBlock(false) }
                        }
                    }
                } else if (pickerMode) {
                    peerPickerItems(peers) { peer -> onPeerPicked?.invoke(peer) }
                } else {
                    // Codes still waiting for their key come first: they are
                    // what the person just did, and a row that says "waiting"
                    // is the whole answer to "where did my contact go" (#188).
                    items(pendingContacts, key = { "pending:" + it.code }) { pending ->
                        PendingRow(
                            pending = pending,
                            onRetry = { confirmRetry = pending.code },
                            onForget = { viewModel.forgetPending(pending.code) },
                        )
                    }
                    items(contacts, key = { "contact:" + it.keyId }) { contact ->
                        ContactRow(
                            contact = contact,
                            chatIneligible = contact.keyId in chatIneligible,
                            receipt = contactReceipt(
                                contact, attesterGloss, openChatLabel, scopeNote,
                                onOpenChat = { receiptFor = null; openOrAccept(contact) },
                                removeLabel = removeLabel.takeIf { removing == null },
                                onRemove = { receiptFor = null; viewModel.removeContact(contact.keyId) },
                                // Only where the node serves names: the row itself carries `display_name` (#380).
                                renameLabel = localizedString("mobile.own_id_rename").takeIf { contact.nameServed },
                                onRename = { receiptFor = null; viewModel.startRename(contact) },
                                blockLabel = blocking?.let { ai.ciris.mobile.shared.ui.components.blockLabel(contact.keyId) },
                                onBlock = { receiptFor = null; blocking?.ask(contact.keyId, contact.knownName()) },
                                edition = viewModel.edition(),
                                localDimension = localDimension,
                            ),
                            onOpenChat = { openOrAccept(contact) },
                            onOpenReceipt = { receiptFor = it },
                            invited = contact.keyId in pairInvites,
                            declining = declining == contact.keyId,
                            request = requestStates[contact.keyId],
                            requestFailed = requestActsFailed[contact.keyId],
                            lookedAt = lookedAt,
                            onRequestAgain = { viewModel.requestAgain(contact) },
                            onRequestCancel = { viewModel.cancelRequest(contact) },
                            onAccept = { openOrAccept(contact) },
                            onDecline = { viewModel.declinePairInvite(contact.keyId) },
                        )
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    receiptFor?.takeIf { populated }?.let { r ->
        val offersRemove = r.acts.any { it.tag == PeopleTags.receiptActRemove(r.id) }
        val of = contacts.firstOrNull { it.keyId == r.id }
        ReceiptSheet(
            receipt = r, title = of?.displayName() ?: ai.ciris.mobile.shared.ceg.unnamedPersonTitle(), onDismiss = { receiptFor = null },
            aboutActs = if (offersRemove) ({ RemoveMeans(viewModel) }) else null,
            // How this device stands to their key, in words: the row shows who it is, and here is where to check it.
            extra = of?.trust?.let { trust ->
                { FieldRow(localizedString("mobile.contacts_key_state"), tag = PeopleTags.KEY_STATE, value = trustLabel(trust), tone = trust.reading().second) }
            },
            support = listOf("trust" to of?.trust?.wire),
        )
    }
    // This visit's contact requests: read while the screen is open, with their own sheets (CSD-109).
    if (!pickerMode) requests?.let { ContactRequestsVisit(it) }

    // ── What this person calls a contact (CIRISClient#380): a label on this node, so no confirm ──
    val renaming by viewModel.rename.collectAsState()
    renaming?.let { r ->
        ai.ciris.mobile.shared.ui.primitives.RenameSheet(
            state = r,
            onDraft = viewModel::editRename,
            onSave = viewModel::saveRename,
            onCancel = viewModel::cancelRename,
            tagPrefix = PeopleTags.RENAME_PREFIX,
        )
    }

    // ── Add someone, and ask again for a held code: who, what their devices get to know, and who signs ──
    if (confirmAdd && canAskAdd) {
        ConfirmSheet(
            title = localizedString("mobile.contacts_add_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.contact_requests_fact_who"), addedWho(addKeyId)),
                ConfirmFact(localizedString("mobile.contacts_add_fact_learn_label"), theirDevicesLearn()),
                ConfirmFact(localizedString("mobile.consent_withdraw_fact_signs"), localizedString("mobile.notes_edit_signs_value")),
            ),
            confirmLabel = localizedString("mobile.contacts_add_submit"),
            // One confirm, one add: a second press on a sheet that is closing sends nothing.
            onConfirm = { if (confirmAdd) { confirmAdd = false; viewModel.addContact(addKeyId) } },
            onDismiss = { confirmAdd = false },
            // `btn_contacts_add_confirm` sends the add, nothing else does (CSD-005 `add_confirm`). Written out, not a
            // constant: the People flow presses it, and the flows' check reads a sheet's prefix where it is passed.
            tagPrefix = "contacts_add",
        )
    }
    retryAsked?.let { held ->
        ConfirmSheet(
            title = pendingWho(held)?.let { localizedString("mobile.contacts_pending_title", "who", it) } ?: localizedString("mobile.contacts_pending_title_unnamed"),
            facts = listOf(
                ConfirmFact(
                    localizedString("mobile.contact_requests_fact_who"),
                    // The code itself only where the device named nobody for it.
                    if (held.who == held.code) addedWho(held.code) else ai.ciris.mobile.shared.ceg.personFact(pendingWho(held), held.who),
                ),
                ConfirmFact(localizedString("mobile.contacts_add_fact_learn_label"), theirDevicesLearn()),
                ConfirmFact(localizedString("mobile.consent_withdraw_fact_signs"), localizedString("mobile.notes_edit_signs_value")),
            ),
            confirmLabel = localizedString("mobile.contacts_pending_retry"),
            onConfirm = { if (confirmRetry != null) { confirmRetry = null; viewModel.retryPending(held.code) } },
            onDismiss = { confirmRetry = null },
            tagPrefix = PeopleTags.RETRY_CONFIRM_PREFIX,
        )
    }

    // ── Accept an invitation to talk — three facts ──────────
    acceptAsked?.let { c ->
        val who = c.knownName() ?: ai.ciris.mobile.shared.ceg.unnamedPerson()
        ConfirmSheet(
            title = localizedString("mobile.contacts_chat_accept_title", "who", who),
            facts = listOf(
                ConfirmFact(localizedString("mobile.contacts_chat_invite_fact_from"), ai.ciris.mobile.shared.ceg.personFact(c.knownName(), c.keyId)),
                ConfirmFact(
                    localizedString("mobile.contacts_chat_invite_fact_room"),
                    localizedString("mobile.contacts_chat_invite_room_value", "who", who),
                ),
                ConfirmFact(
                    localizedString("mobile.contacts_chat_invite_fact_signs"),
                    localizedString("mobile.contacts_chat_accept_signs_value"),
                ),
            ),
            confirmLabel = localizedString("mobile.contacts_chat_accept"),
            // The chat opens and says the yes to this one invitation (CSD-091).
            onConfirm = {
                if (confirmAccept != null) {
                    confirmAccept = null
                    viewModel.acceptConfirmed(c.keyId)?.let { openRoom(c, it.groupId, it.proposalId) } ?: onOpenChat(c)
                }
            },
            onDismiss = { confirmAccept = null },
            tagPrefix = PeopleTags.ACCEPT_CONFIRM_PREFIX,
        )
    }
}

/**
 * Whom an add is for, as its sheet says it: the person an ID names, or whoever a contact code belongs to. A code holds no
 * name this app could show, so the code is said, and the device that takes it answers whose it was.
 */
@Composable
private fun addedWho(typed: String): String {
    val key = typed.trim()
    return if (key.startsWith("urn:")) ai.ciris.mobile.shared.ceg.personFact(ai.ciris.mobile.shared.ceg.PersonNames.known(key), key)
    else localizedString("mobile.contacts_add_fact_code_value", "code", shortKey(key, head = 16, tail = 6))
}

/** What an add tells the person's devices: the rows it signs for them, and the request to chat it sends with them (CIRISClient#646). */
@Composable
private fun theirDevicesLearn(): String =
    localizedString("mobile.contacts_add_fact_learn_value") + " " + localizedString("mobile.contacts_add_sends_request")

// ═════════════════════════════════════════════════════════════════════════════
// Remove someone
// ═════════════════════════════════════════════════════════════════════════════

/** What Remove does, on the receipt before it is pressed: it takes one step, so nothing else would say it. By what this node does. */
@Composable
private fun RemoveMeans(viewModel: ContactsViewModel) {
    val remove = localizedString("mobile.contacts_remove")
    val consent = !viewModel.removalEndsContact() && removalWithdrawsConsent(viewModel.edition())
    FieldRow(
        label = if (consent) remove + " · " + localizedString("mobile.consent_withdraw_fact_stops") else remove,
        value = when {
            // The node signs it and it reaches further than this device: what ends, and what does not.
            viewModel.removalEndsContact() ->
                localizedString("mobile.contacts_remove_ends_value") + " " + localizedString("mobile.contacts_remove_stays_value")
            consent -> localizedString("mobile.contacts_remove_fact_stops_value")
            // The node deletes its own records, or its edition is not read yet: nothing is signed and nothing is sent.
            else -> localizedString("mobile.contacts_remove_fact_local_value")
        },
        tag = PeopleTags.REMOVE_MEANS,
    )
}

/**
 * What a removal DID, as the node reported it ([ContactRemoval]).
 *
 * The still-active arm is the one this exists for: grants this node wrote
 * before the person signed their contacts cannot be withdrawn by them, stay
 * live, and are listed by id with that reason — in the ordinary tone, never
 * struck through, and never under a "Removed" line.
 */
@Composable
private fun RemovalOutcome(removal: ContactRemoval, onDismiss: () -> Unit, onAddAgain: () -> Unit) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val who = shortKey(removal.keyId, head = 12, tail = 0)
    val pad = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    when (removal) {
        is ContactRemoval.Removed -> Row(pad.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                localizedString("mobile.contacts_removed", "who", who),
                style = type.body, color = t.ok,
                modifier = Modifier.weight(1f).testable(PeopleTags.REMOVE_DONE),
            )
            CirisTextButton(localizedString("mobile.contacts_add_again"), tag = PeopleTags.RESULT_ADD_AGAIN, onClick = onAddAgain)
            CirisTextButton(localizedString("common_close"), tag = PeopleTags.REMOVE_DISMISS, onClick = onDismiss)
        }
        is ContactRemoval.RemovedFromList -> Row(pad.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                localizedString(removal.wordsKey(), "who", who),
                style = type.body, color = t.ok,
                modifier = Modifier.weight(1f).testable(PeopleTags.REMOVE_DONE),
            )
            CirisTextButton(localizedString("mobile.contacts_add_again"), tag = PeopleTags.RESULT_ADD_AGAIN, onClick = onAddAgain)
            CirisTextButton(localizedString("common_close"), tag = PeopleTags.REMOVE_DISMISS, onClick = onDismiss)
        }
        is ContactRemoval.StillActive -> CardShell(modifier = pad, tag = PeopleTags.REMOVE_REMAINING) {
            Text(localizedString("mobile.contacts_remove_remaining_title", "who", who), style = type.title, color = t.ink)
            Spacer(Modifier.height(4.dp))
            Text(
                localizedString("mobile.contacts_remove_remaining_body", "count", removal.withdrawn.toString()),
                style = type.body, color = t.dim,
            )
            removal.remainingGrants.forEach { grant ->
                FieldRow(
                    label = localizedString("mobile.contacts_remove_remaining_row"),
                    value = grant,
                    mono = true,
                )
            }
            CirisTextButton(localizedString("common_close"), tag = PeopleTags.REMOVE_DISMISS, onClick = onDismiss)
        }
        is ContactRemoval.Refused -> StateBlock(
            ListState.Error(
                title = ai.ciris.mobile.shared.ui.components.refusalSentence(removal.reasonId, removal.detail),
            ),
            tag = PeopleTags.REMOVE_REFUSAL, inline = true, modifier = pad,
            action = { CirisTextButton(localizedString("common_close"), tag = PeopleTags.REMOVE_DISMISS, onClick = onDismiss) },
        )
        is ContactRemoval.NotKnown -> StateBlock(
            ListState.Error(title = localizedString("mobile.contacts_remove_not_known", "who", who)),
            tag = PeopleTags.REMOVE_REFUSAL, inline = true, modifier = pad,
            action = { CirisTextButton(localizedString("common_close"), tag = PeopleTags.REMOVE_DISMISS, onClick = onDismiss) },
        )
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Add someone
// ═════════════════════════════════════════════════════════════════════════════

/**
 * The add-by-code flow, and the primary action when the contact list is empty.
 * The field takes a person's contact code (CSD-092) or a fed-ID; scanning a
 * code FILLS the field and does not submit, because adding someone writes a
 * consent grant (CC 3.3.7) and the person should see what they scanned first.
 * Paste stays on every platform: a device that cannot scan loses a shortcut,
 * not the flow.
 *
 * Refusals are rendered from the node's typed `reason_id` — not from the English
 * sentence — because two of them have remedies that point in opposite
 * directions: `contacts.unknown_fed_id` means the key must be ADMITTED first
 * (peering), and `contacts.self_contact` means the key is this node's own. The
 * server's English is kept as the detail line for any id the bundle does not
 * carry, which is the designed degradation rather than an error.
 */
@Composable
internal fun AddContactCard(
    keyId: String,
    onKeyIdChange: (String) -> Unit,
    busy: Boolean,
    emptyState: Boolean,
    refusalReasonId: String?,
    refusalDetail: String?,
    justAdded: Contact?,
    addOutcome: AddContactOutcome?,
    /** Whom the last add is waiting on, when [addOutcome] is [AddContactOutcome.PENDING]. */
    pendingWho: String?,
    onSubmit: () -> Unit,
    onOpenChat: () -> Unit,
    onDismissAdded: () -> Unit,
    /** The node is edition 2 (0.6): it looks a person up by their federation ID, and the hint says so. */
    edition2: Boolean = false,
    /** The add got no answer: it isn't known whether they were added. */
    notKnown: Boolean = false,
    /** The card's own 16 dp inset; off inside a list that already has one. */
    inset: Boolean = true,
    /**
     * Whether this device can scan, settled before the screen opened (CSD-005 `camera`). Given, the card draws the
     * scan control where it is ready and the sentence that says to paste where it is none. Null is today's
     * control, which asks the platform itself.
     */
    camera: ai.ciris.mobile.shared.platform.QrCameraAccess? = null,
    onCamera: (ai.ciris.mobile.shared.platform.QrCameraAccess) -> Unit = {},
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    CardShell(
        modifier = if (inset) Modifier.padding(horizontal = 16.dp, vertical = 8.dp) else Modifier,
        tag = PeopleTags.ADD_CARD,
        accent = t.brand,
    ) {
        Text(localizedString("mobile.contacts_add_title"), style = type.title, color = t.ink)
        Spacer(Modifier.height(4.dp))
        if (emptyState) Text(localizedString("mobile.contacts_empty_body"), style = type.body, color = t.dim)
        // From server 0.6.6 on a federation ID works like a code, also for someone this device never met: it looks them up.
        if (emptyState && edition2) Spacer(Modifier.height(4.dp))
        if (!emptyState || edition2) {
            val hint = localizedString(if (edition2) "mobile.contacts_add_hint_id" else "mobile.contacts_add_hint")
            Text(hint, style = type.body, color = t.dim, modifier = Modifier.testable(PeopleTags.ADD_HINT, hint))
        }
        Spacer(Modifier.height(6.dp))
        FieldRow(
            label = localizedString("mobile.contacts_add_field_label"),
            divider = false,
            input = {
                CirisTextField(
                    tag = PeopleTags.ADD_KEY,
                    value = keyId,
                    onValueChange = onKeyIdChange,
                    enabled = !busy,
                    mono = true,
                )
            },
        )
        if (camera == null) {
            QrScanAction(
                onScanned = { scanned -> onKeyIdChange(scanned.trim()) },
                tag = PeopleTags.SCAN,
                modifier = Modifier.padding(top = 6.dp),
            )
        } else if (cameraContextOf(camera) == CameraContext.READY) {
            QrScanAction(
                onScanned = { scanned -> onKeyIdChange(scanned.trim()) },
                tag = PeopleTags.SCAN,
                modifier = Modifier.padding(top = 6.dp),
                settled = camera,
                onAccess = onCamera,
            )
        } else {
            // No camera to scan with: the sentence that says to paste, and no button.
            val paste = localizedString(cameraNoneMessageKey(camera))
            Text(
                paste, style = type.body, color = t.dim,
                modifier = Modifier.padding(top = 6.dp).testable(PeopleTags.SCAN_PASTE, paste).testable(PeopleTags.SCAN_NONE, paste),
            )
        }

        // ── The typed refusal ─────────────────────────────────────────────────
        // No answer and a refusal are two outcomes with two tags. Each has its
        // own Close: the line is about the code that was sent, and it can be let go.
        if (notKnown) {
            StateBlock(
                ListState.Error(title = localizedString("mobile.contacts_add_not_known")),
                tag = PeopleTags.ADD_NOT_KNOWN,
                inline = true,
                modifier = Modifier.padding(top = 8.dp),
                action = { CirisTextButton(localizedString("common_close"), tag = PeopleTags.ADD_DISMISS, onClick = onDismissAdded) },
            )
        } else if (refusalReasonId != null || refusalDetail != null) {
            // The bundle's sentence for the id the node returned is the whole answer: the node's own English for the same
            // reason says it again, in English and at times in words about roles (CIRISClient#414, #718). It stands where
            // there is no sentence.
            val refusalTitle = ai.ciris.mobile.shared.ui.components.refusalSentence(refusalReasonId, refusalDetail)
            StateBlock(
                ListState.Error(title = refusalTitle),
                tag = PeopleTags.ADD_REFUSAL,
                inline = true,
                modifier = Modifier.padding(top = 8.dp),
                action = { CirisTextButton(localizedString("common_close"), tag = PeopleTags.ADD_DISMISS, onClick = onDismissAdded) },
            )
        }

        // ── Pending: accepted, NOT added (CIRISClient#188) ────────────────────
        // A 2xx with a reason_id wrote no row. Said in the ordinary tone, not
        // the error one (nothing went wrong), and with no "Open chat": there
        // is no contact to open one with. The row below the card carries on.
        if (addOutcome == AddContactOutcome.PENDING && justAdded == null) {
            Spacer(Modifier.height(8.dp))
            val line = pendingWho?.let { localizedString("mobile.contacts_add_pending", "who", it) }
                ?: localizedString("mobile.contacts_add_pending_unnamed")
            Text(line, style = type.body, color = t.dim, modifier = Modifier.testable(PeopleTags.ADD_PENDING, line))
            Row {
                CirisTextButton(localizedString("common_close"), tag = PeopleTags.ADD_DISMISS, onClick = onDismissAdded)
            }
        }

        // ── A device's code: answered, and no person (CSD-005 §3.1) ───────────
        // The node recorded the device, so this is no refusal and not the error
        // tone. No "Open chat": there is no one to open one with.
        if (addOutcome == AddContactOutcome.DEVICE_CODE && justAdded == null) {
            Spacer(Modifier.height(8.dp))
            val line = localizedString("mobile.contacts_add_device_code")
            Text(line, style = type.body, color = t.dim, modifier = Modifier.testable(PeopleTags.ADD_DEVICE_CODE, line))
            Row {
                CirisTextButton(localizedString("common_close"), tag = PeopleTags.ADD_DISMISS, onClick = onDismissAdded)
            }
        }

        // ── Success ───────────────────────────────────────────────────────────
        justAdded?.let { added ->
            Spacer(Modifier.height(8.dp))
            if (addOutcome == AddContactOutcome.ALREADY) {
                // The same person twice is a no-op on the node, not an error.
                val already = localizedString("mobile.contacts_add_already")
                Text(already, style = type.body, color = t.ok, modifier = Modifier.testable(PeopleTags.ADD_ALREADY, already))
            } else {
                // Their name when one is known; else a sentence of its own, so the line never starts
                // lowercase with "someone you haven't named yet…" (CIRISClient#414) and never shows the key (#406).
                val named = added.knownName() ?: ai.ciris.mobile.shared.ceg.PersonNames.known(added.keyId)
                Text(
                    named?.let { localizedString("mobile.contacts_saved", "who", it) }
                        ?: localizedString("mobile.contacts_saved_unnamed"),
                    style = type.body, color = t.ok,
                )
            }
            Row {
                CirisTextButton(localizedString("mobile.contacts_open_chat"), tag = PeopleTags.ADD_OPEN_CHAT, onClick = onOpenChat)
                CirisTextButton(localizedString("common_close"), tag = PeopleTags.ADD_DISMISS, onClick = onDismissAdded)
            }
        }

        Spacer(Modifier.height(12.dp))
        // What the press does beyond this device, said before it (CSD-005 `add-sends-request`).
        val sends = localizedString("mobile.contacts_add_sends_request")
        Text(sends, style = type.body, color = t.dim, modifier = Modifier.testable(PeopleTags.ADD_SENDS_REQUEST, sends))
        Spacer(Modifier.height(6.dp))
        CirisButton(
            label = if (busy) localizedString("mobile.contacts_add_submit_busy") else localizedString("mobile.contacts_add_submit"),
            tag = PeopleTags.ADD_SUBMIT,
            enabled = !busy && keyId.isNotBlank(),
            onClick = onSubmit,
        )
        // Why Add is off, drawn only while it is off because the field is blank.
        if (!busy && keyId.isBlank()) {
            val why = localizedString("mobile.contacts_add_submit_reason")
            Text(why, style = type.body, color = t.dim, modifier = Modifier.testable(PeopleTags.ADD_SUBMIT_REASON, why))
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Rows
// ═════════════════════════════════════════════════════════════════════════════

/**
 * Whom a pending row names: the person's name where this device knows it (a fed ID that is not a urn, or a
 * name the contacts list or the node served), else null and the row says "this person" (CIRISClient#406:
 * a pending row read "Waiting for urn:ietf:params:oauth:ckt:sha-256:…'s key"). The key itself is the row's
 * mono meta line, never its title.
 */
internal fun pendingWho(p: PendingContact): String? =
    p.fedId?.takeIf { it.isNotBlank() && !it.startsWith("urn:") }
        ?: listOfNotNull(p.fedId, p.keyId.takeIf { it.isNotBlank() }).firstNotNullOfOrNull { ai.ciris.mobile.shared.ceg.PersonNames.known(it) }

/**
 * A code the node accepted but could not complete yet (CIRISClient#188): "Waiting
 * for {who}'s key", the node's own sentence for the not-yet under it (by
 * `reason_id`, like every refusal), and what the loop is doing. No receipt — no
 * grant was signed, so there is nothing to show a receipt OF — and no Chat chip:
 * `POST /v1/chat` to a non-contact is `chat.not_a_contact`. Try again asks now;
 * Forget drops the code and changes nothing on the node.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PendingRow(
    pending: PendingContact,
    onRetry: () -> Unit,
    onForget: () -> Unit,
) {
    val t = CirisTheme.tokens
    val id = pending.rowId
    val who = pendingWho(pending)
    // The node's sentence for this not-yet, by id; its English if the bundle has no entry.
    val detail = localizedString(pending.reasonId).takeIf { it != pending.reasonId } ?: pending.detail ?: ""
    val refusal = pending.refusal
    val status = when {
        refusal != null -> localizedString(
            "mobile.contacts_pending_refused", "why",
            ai.ciris.mobile.shared.ui.components.refusalSentence(refusal.reasonId, refusal.detail),
        )
        pending.exhausted -> localizedString("mobile.contacts_pending_stopped")
        else -> localizedString("mobile.contacts_pending_asking", "count", pending.attempts.toString())
    }
    ItemRow(
        glyph = GlyphName.KEY,
        glyphTint = t.tone(if (refusal != null) Tone.DANGER else Tone.DIM),
        title = who?.let { localizedString("mobile.contacts_pending_title", "who", it) } ?: localizedString("mobile.contacts_pending_title_unnamed"),
        meta = shortKey(pending.who, head = 16, tail = 0),
        secondary = detail,
        flags = listOf(RowFlag(status, tag = PeopleTags.pendingStatus(id), tone = if (refusal != null) Tone.DANGER else Tone.DIM)),
        controls = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(ChipSpec(
                    label = localizedString("mobile.contacts_pending_retry"),
                    tag = PeopleTags.pendingRetry(id),
                    kind = ChipKind.CHOICE,
                    tone = Tone.BRAND,
                    onClick = onRetry,
                ))
                Chip(ChipSpec(
                    label = localizedString("mobile.contacts_pending_forget"),
                    tag = PeopleTags.pendingForget(id),
                    kind = ChipKind.CHOICE,
                    tone = Tone.DIM,
                    onClick = onForget,
                ))
            }
        },
        tag = PeopleTags.pending(id),
        onClick = null,
    )
}

/** How often the contact list reads itself again. */
private const val CONTACTS_POLL_MS = 10_000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ContactRow(
    contact: Contact,
    /**
     * The live consent grant does not cover `chat:` — messages to this contact
     * cannot replicate (CIRISServer#458). Said out loud on the row, because a
     * contact that silently cannot receive anything is the failure mode that
     * defect hid behind.
     */
    chatIneligible: Boolean,
    receipt: Receipt,
    onOpenChat: () -> Unit,
    onOpenReceipt: (Receipt) -> Unit,
    /**
     * This contact's invitation to talk is waiting (0.5.218): the row says so
     * and offers Accept, behind its ConfirmSheet, and Decline, one step, in place
     * of the Chat chip — opening the chat would accept it.
     */
    invited: Boolean = false,
    /** Its Decline takes no press now: one is out, or the row has just been moved ([rowsStand]). */
    declining: Boolean = false,
    onAccept: () -> Unit = {},
    onDecline: () -> Unit = {},
    /**
     * Whether the row shows a fragment of the key under the name. Today's grid always does. Under the destinations
     * shell only a row that needs it does ([rowsThatShowTheirKey]): the key is in the row's receipt.
     */
    keyShown: Boolean = true,
    /** The words for an open conversation. Null on People, whose "Open chat" beside it says as much. */
    chatOpenKey: String? = "mobile.contacts_chat_started",
    /** Where the request to this person stands; null when nothing was asked since the app opened. */
    request: ai.ciris.mobile.shared.viewmodels.ChatRequestState? = null,
    /** The last Cancel or Try now on that request, where it did not go through. */
    requestFailed: ai.ciris.mobile.shared.viewmodels.RequestActFailed? = null,
    /** The person pressed last, and what came of it. */
    lookedAt: ai.ciris.mobile.shared.viewmodels.LookedAt? = null,
    onRequestAgain: () -> Unit = {},
    onRequestCancel: () -> Unit = {},
) {
    val t = CirisTheme.tokens
    val name = contact.knownName()
    val isBlocked = !contact.deviceOnly && contact.keyId in ai.ciris.mobile.shared.ui.components.blockedPeople(remember(contact.keyId) { setOf(contact.keyId) })
    // Their own invitation is the row's news while it waits. And a row that says they added this person back
    // is newer than "waiting for them to accept".
    val asked = ai.ciris.mobile.shared.ui.components.requestWords(request, contact.knownName())?.takeIf {
        !invited && !contact.deviceOnly &&
            !(request?.stage == ai.ciris.mobile.shared.viewmodels.RequestStage.WAITING_FOR_THEM && contact.mutual == true)
    }
    val flags = buildList {
        if (invited) {
            add(RowFlag(localizedString("mobile.contacts_chat_invited"), tag = PeopleTags.chatInvite(contact.keyId), tone = Tone.BRAND))
            // Said before the press: Decline takes one step, and they are told of it.
            add(RowFlag(localizedString("mobile.invite_decline_tells"), tag = PeopleTags.chatDeclineTold(contact.keyId), tone = Tone.DIM))
        }
        // The de-admitted-but-still-consented arm. Said out loud rather than
        // rendered as a normal row, because the grant is real and only the
        // human can retract it.
        if (contact.projectionMissing) add(RowFlag(localizedString("mobile.contacts_projection_missing"), tag = PeopleTags.projectionMissing(contact.keyId)))
        if (chatIneligible) add(RowFlag(localizedString("mobile.contacts_chat_not_covered"), tag = PeopleTags.ineligible(contact.keyId)))
        // A device this node can dial, and no person: said under the name, and
        // the row draws no Open chat (CSD-005 `device`).
        if (contact.deviceOnly) add(RowFlag(localizedString("mobile.contacts_row_device"), tag = PeopleTags.device(contact.keyId), tone = Tone.DIM))
        // How far the add got, from `reach` and never inferred from `mutual` or
        // a route (CSD-005). Neither line ever says delivered.
        asked?.let {
            add(RowFlag(listOfNotNull(it.line, it.reason).joinToString(" "), tag = PeopleTags.request(contact.keyId), tone = it.tone))
        }
        // The last press on that request did not go through. Said also where the request itself is gone from the list since.
        ai.ciris.mobile.shared.ui.components.requestActFailedWords(requestFailed)?.let {
            add(RowFlag(it, tag = PeopleTags.requestNotDone(contact.keyId)))
        }
        // One line about how far it got: the request's own, where there is one.
        if (asked == null) when (contact.reachState) {
            ContactReach.SENT -> add(RowFlag(localizedString("mobile.contacts_reach_sent"), tag = PeopleTags.reach(contact.keyId), tone = Tone.DIM))
            ContactReach.WAITING_TO_REACH -> add(RowFlag(localizedString("mobile.contacts_reach_waiting"), tag = PeopleTags.reach(contact.keyId), tone = Tone.DIM))
            ContactReach.CONNECTED, null -> Unit
        }
        lookFlag(lookedAt, contact.keyId, PeopleTags.look(contact.keyId))?.let { add(it) }
        if (isBlocked) add(RowFlag(localizedString("mobile.block_row"), tag = PeopleTags.blocked(contact.keyId)))
        // A label only. Away and reinstalled-as-someone-new look the same from
        // here, so it says neither, and the row stays.
        contact.staleSince?.let {
            add(RowFlag(localizedString("mobile.contacts_stale_since", "date", formatDate(it)), tag = PeopleTags.stale(contact.keyId), tone = Tone.DIM))
        }
    }
    val sourceSaid = contact.sourceLine()
    val secondary = buildList {
        sourceSaid?.let { add(it) }
        // What the node said about the conversation this row opens; nothing where it did not say (#372).
        when (contact.chatLine()) {
            ai.ciris.mobile.shared.models.federation.ContactChatLine.OPEN -> chatOpenKey?.let { add(localizedString(it)) }
            ai.ciris.mobile.shared.models.federation.ContactChatLine.NONE -> add(localizedString("mobile.contacts_chat_not_started"))
            null -> Unit
        }
        if (contact.nodes.size > 1) {
            add(localizedString("mobile.contacts_nodes", "count", contact.nodes.size.toString()))
        }
        if (contact.kinds.size > 1) add(contact.kinds.joinToString(" / "))
        if (contact.occurrenceKeyIds.isNotEmpty()) {
            add(localizedString("mobile.contacts_occurrences", "count", contact.occurrenceKeyIds.size.toString()))
        }
    }.joinToString(" · ").ifEmpty { null }
    ItemRow(
        // Who it is: their letters, in the colour they have everywhere. What stands about their key is in the details, in words.
        glyph = if (contact.deviceOnly) GlyphName.DEVICES else GlyphName.PERSON,
        glyphTint = if (name != null && !contact.deviceOnly) t.raised else t.dim,
        leading = if (name == null || contact.deviceOnly) null else ({
            ai.ciris.mobile.shared.ui.primitives.InitialsCircle(contact.keyId, name, 36.dp)
        }),
        title = contact.displayName(),
        meta = if (keyShown) shortKey(contact.keyId, head = 16, tail = 0) else null,
        secondary = secondary,
        chips = trustChips(contact.canonical, contact.trust, tag = PeopleTags.rowTrust(contact.keyId)),
        flags = flags,
        receipt = receipt,
        // Under the text, each whole on a phone too: one press on Decline is final.
        controls = if (!invited) null else ({
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(ChipSpec(
                    label = localizedString("mobile.contacts_chat_accept"),
                    tag = PeopleTags.chatAccept(contact.keyId),
                    kind = ChipKind.CHOICE,
                    tone = Tone.BRAND,
                    onClick = onAccept,
                ))
                Chip(ChipSpec(
                    label = localizedString("mobile.contacts_chat_decline"),
                    tag = PeopleTags.chatDecline(contact.keyId),
                    kind = ChipKind.CHOICE,
                    tone = Tone.DIM,
                    onClick = if (declining) null else onDecline,
                ))
            }
        }),
        trailing = if (invited) null else ({
            if (!contact.deviceOnly) {
                // One under another: three chips do not fit beside a name on a phone.
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (asked?.canRetry == true) {
                        Chip(ChipSpec(
                            label = localizedString("mobile.common_try_again"),
                            tag = PeopleTags.requestRetry(contact.keyId),
                            kind = ChipKind.CHOICE,
                            tone = Tone.BRAND,
                            onClick = onRequestAgain,
                        ))
                    }
                    if (asked?.canCancel == true) {
                        Chip(ChipSpec(
                            label = localizedString("mobile.add_device_cancel"),
                            tag = PeopleTags.requestCancel(contact.keyId),
                            kind = ChipKind.CHOICE,
                            tone = Tone.DIM,
                            onClick = onRequestCancel,
                        ))
                    }
                    Chip(ChipSpec(
                        label = localizedString("mobile.contacts_open_chat"),
                        tag = PeopleTags.chat(contact.keyId),
                        kind = ChipKind.CHOICE,
                        tone = Tone.BRAND,
                        onClick = onOpenChat,
                    ))
                }
            }
        }),
        tag = PeopleTags.row(contact.keyId),
        onClick = if (contact.deviceOnly) null else onOpenChat,
        onOpenReceipt = onOpenReceipt,
    )
}

/** The canonical badge and the trust state as READING MATTER, not the wire token. */
@Composable
internal fun trustChips(canonical: Boolean, trust: PeerTrustState?, tag: String? = null): List<ChipSpec> = buildList {
    if (canonical) add(ChipSpec(localizedString("mobile.contacts_badge_canonical"), tone = Tone.BRAND))
    // Tagged per row (`contacts_row_trust_<keyId>`, CSD-005) so the gate can
    // read a contact's trust state without opening the receipt.
    // Only a state the node sent. A 0.6 contact row carries no trust, and
    // "Key not decided" beside a working chat is a claim nobody made (#372).
    if (trust != null) add(ChipSpec(trustLabel(trust), tag = tag, tone = trust.reading().second))
}

/**
 * The node's own stance on this contact's KEY (`x_private:trust_state`), in words that
 * say so. "Trusted" on a person's row read as "I trust this person", and a contact is not
 * a trust edge: "trust" in a person's face means a row in their trust set (CC,
 * 2026-11-27). The network screens keep their transport words.
 */
@Composable
internal fun trustLabel(trust: PeerTrustState): String = when (trust) {
    PeerTrustState.TRUSTED -> localizedString("mobile.contacts_key_accepted")
    PeerTrustState.UNTRUSTED -> localizedString("mobile.contacts_key_not_accepted")
    PeerTrustState.BLOCKED -> localizedString("mobile.contacts_key_blocked")
    PeerTrustState.UNKNOWN -> localizedString("mobile.contacts_key_undecided")
}

/**
 * Widen this by [h] on each side, through a parent's horizontal content padding: a
 * block that carries its own inset lines up inside a padded LazyColumn as it does
 * outside one (CIRISClient#427).
 */
private fun Modifier.bleedHorizontal(h: Dp): Modifier = layout { measurable, constraints ->
    val extra = h.roundToPx() * 2
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = constraints.minWidth + extra,
            maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth,
        ),
    )
    layout(placeable.width - extra, placeable.height) { placeable.place(-h.roundToPx(), 0) }
}
