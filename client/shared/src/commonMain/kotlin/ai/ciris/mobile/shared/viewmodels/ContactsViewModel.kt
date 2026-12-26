package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.federation.displayName
import ai.ciris.mobile.shared.models.federation.knownName
import ai.ciris.mobile.shared.models.federation.withChatsFrom
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientConsentWithdraw
import ai.ciris.mobile.shared.api.ClientContactsApi
import ai.ciris.mobile.shared.api.ConsentWithdrawApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.util.ContactCodeFormat
import ai.ciris.mobile.shared.api.isRouteMissing
import ai.ciris.mobile.shared.models.federation.ContactCodeResponse
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.RemoveContactResponse
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.mergeContactsByKey
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.chat.pairRooms
import ai.ciris.mobile.shared.models.federation.InboxInvite
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.sayWhichIsNotes
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlin.coroutines.cancellation.CancellationException

/**
 * Drives the **Contacts** screen, which serves two different questions from two
 * different routes — deliberately, because they are two different sets.
 *
 *  - **Browse mode** — ``GET /v1/contacts``: the people the owner has actually
 *    consented to replicate with. This is the node client's HOME surface, so
 *    "who can I talk to" must not be answered with "every key this node has
 *    ever seen announced".
 *  - **Picker mode** (Delegations) — ``GET /v1/federation/peers``: any KNOWN
 *    identity. A delegation target need not be a contact, and narrowing the
 *    picker to contacts would silently remove valid targets.
 *
 * Contacts ⊂ peers, so the two lists are not interchangeable in either
 * direction. The contact set is persist's revocation-FOLDED consent peer set —
 * a withdrawn grant is already absent, so after [removeContact] the list is
 * RE-READ rather than edited: the node's fold is the answer, not our guess.
 *
 * It also drives the **Share my contact code** card (CSD-092): the person's
 * own code from `GET /v1/self/contact-code`, the device picker, and the rule
 * that a code reaching no one is not shown.
 *
 * @param nodeUrl where the NODE is right now. The contact list, adding a
 *   contact, the contact code and removal are all node routes; on a with-AI
 *   install `baseUrl` is the agent, which did not proxy them (CIRISAgent#1213),
 *   and the route gate charges a `$baseUrl` read to the agent front door. A
 *   provider, not a value, because the active node can be switched while this
 *   app-scoped model lives.
 * @param api every contact/code call this view model makes; a fake in tests.
 * @param withdraw the removal call; a fake in tests.
 * @param pendingWait how the pending re-POST loop waits out a backoff step;
 *   `delay` by default, a recorder in tests (so a test sees the schedule and
 *   waits for none of it).
 */
class ContactsViewModel(
    apiClient: CIRISApiClient,
    private val nodeUrl: () -> String = { CIRISApiClient.LOCAL_NODE_URL },
    private val api: ContactsApi = ClientContactsApi(apiClient),
    private val withdraw: ConsentWithdrawApi = ClientConsentWithdraw(apiClient),
    /** The list read. [api]'s by default; a test's fake counts re-reads. */
    private val readContacts: suspend () -> ContactListResponse = { api.listContacts(nodeUrl()) },
    private val pendingWait: suspend (ms: Long) -> Unit = { delay(it) },
    /** The node's edition, read when asked (never the version string); unread is [NodeEdition.UNKNOWN]. */
    private val edition: () -> NodeEdition = { NodeEdition.UNKNOWN },
    /**
     * The rooms this person is in (`GET /v1/communities`), asked only when a contact row left
     * `chat_started` out: a two-person room with that contact is their open conversation (#372).
     */
    private val readRooms: suspend () -> List<ai.ciris.mobile.shared.models.federation.CommunityRoom> =
        { api.listRooms(nodeUrl()) },
    /** The rooms the notes answer names (`GET /v1/notes` `self_rooms`), asked only for People's Groups section. */
    private val readNotesRooms: suspend () -> List<String> = { api.notesRooms(nodeUrl()) },
    /** The app's one open per contact: a person just added is asked through it, and every row draws from it. */
    private val opens: ContactOpens? = null,
    /** The node says a removal ends the contact (`Capability.CONTACTS_REMOVE_ENDS_CONTACT`): what the receipt says beside Remove, before the press. */
    val removalEndsContact: () -> Boolean = { false },
) : BaseFederationViewModel(apiClient) {

    /** The node's edition now. Edition 2 is a 0.6 node, where a contact is a local entry. */
    fun edition(): NodeEdition = edition.invoke()

    override val tag: String = "ContactsVM"

    // ── Contacts (browse mode — GET /v1/contacts) ────────────────────────────

    /**
     * Session epoch: advanced by [clearSessionState]. Every coroutine that
     * publishes into this ViewModel captures it at LAUNCH and re-checks before
     * publishing — the clear empties the flows exactly once, and without the
     * gate an authenticated request still in flight at logout repopulates them
     * afterward, exposing the previous owner's contacts to the signed-out
     * screen or the next user (codex, fresh evidence after the first clear fix).
     */
    private var sessionEpoch: Long = 0L

    /**
     * The node the DISPLAYED contact list came from, or null before any list
     * has been published. A removal is bound to it: `DELETE /v1/contacts/{key}`
     * names a row the person is looking at, and that row is a fact about the
     * node that listed it. This model is app-scoped and the active node can be
     * switched under it (Codex, PR #115), so [removeContact] compares the
     * provider's answer NOW with the node that supplied the list, and a
     * mismatch is a re-read, never a DELETE at the new node.
     */
    private var listNodeUrl: String? = null

    /**
     * Where the request to each contact of this node stands ([ContactOpens]), by the contact's key: what a row and
     * the add's line draw. Empty where nothing was asked since the app opened.
     */
    val requests: StateFlow<Map<String, ChatRequestState>> = (opens?.states ?: MutableStateFlow(emptyMap()))
        .map { all -> all.filterKeys { it.node == nodeUrl() }.mapKeys { it.key.contactKeyId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** The last Cancel or Try now on a request to a contact of this node that did not go through, by the contact's key: said on the row. */
    val requestActsFailed: StateFlow<Map<String, RequestActFailed>> = (opens?.failedActs ?: MutableStateFlow(emptyMap()))
        .map { all -> all.filterKeys { it.node == nodeUrl() }.mapKeys { it.key.contactKeyId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** "Try again" on a contact's row, for a request that did not leave or may not have. */
    fun requestAgain(contact: Contact) {
        opens?.tryAgain(nodeUrl(), contact.keyId, OpenWhy.RETRY, contact.chatCommunityId)
    }

    private val _catchingUp = MutableStateFlow<ai.ciris.mobile.shared.api.CatchingUp?>(null)

    /** The last answered list said that this device is still getting contacts from the person's other device. */
    val catchingUp: StateFlow<ai.ciris.mobile.shared.api.CatchingUp?> = _catchingUp.asStateFlow()

    private suspend fun readList(): ContactListResponse = readContacts().also { _catchingUp.value = it.catchingUp }

    fun cancelRequest(contact: Contact) {
        opens?.cancel(nodeUrl(), contact.keyId)
    }

    /** The add itself asks for the request where the node keeps them; the answer's `request` is then the one to follow. */
    private suspend fun add(url: String, code: String, requestId: String?): AddContactResponse = when {
        opens?.nodeKeeps?.invoke() == true -> api.addAndConnect(url, code, requestId ?: newRequestId())
        requestId != null -> api.addContact(url, code, requestId)
        else -> api.addContact(url, code)
    }

    /** The id each add's attempt carries in both sides' logs, by the code that was added: a held code keeps its own. */
    private val requestIds = mutableMapOf<String, String>()

    /** The node the most recent list READ was issued to — de-duplicates [nodeChanged]. */
    private var requestedNodeUrl: String? = null

    private val _allContacts = MutableStateFlow<List<Contact>>(emptyList())

    private val _endedContacts = MutableStateFlow<Set<String>>(emptySet())

    /**
     * People this node listed as contacts and lists no more: removed here or on another of the person's devices. Their
     * chat goes on without them being a contact (`Capability.CONTACTS_REMOVE_ENDS_CONTACT`), so an open one is a room now
     * and nothing asks for them again. Only a list that no longer names them says so, or the answer to a removal here,
     * never a list that is not read yet.
     */
    val endedContacts: StateFlow<Set<String>> = _endedContacts.asStateFlow()

    private fun listed(list: List<Contact>) {
        val now = list.mapTo(mutableSetOf()) { it.keyId }
        _endedContacts.value = _endedContacts.value + _allContacts.value.map { it.keyId } - now
        _allContacts.value = list
    }

    /** The person is a contact again, before this model's own list says so (added here, or listed by the Chats list). */
    fun contactAgain(keyId: String) { _endedContacts.value -= keyId }

    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()

    /** True once a contacts load has completed — tells "empty" from "not asked yet". */
    private val _contactsLoaded = MutableStateFlow(false)
    val contactsLoaded: StateFlow<Boolean> = _contactsLoaded.asStateFlow()

    /**
     * What the node said to the last `GET /v1/contacts` (CSD-005 §2.1, the `contacts` read).
     *
     * A refusal is an answer with a reason id. Everything else that is not a list is
     * [ContactsRead.Failed]: no answer, an unreadable one, or a status with no id. A bare
     * 404 is one of those. Every node serves this route, so a 404 with no id is a read
     * that failed, never a kind of node and never "no contacts".
     */
    private val _listRead = MutableStateFlow<ContactsRead>(ContactsRead.NotAsked)
    val listRead: StateFlow<ContactsRead> = _listRead.asStateFlow()

    /**
     * The contact list is being read right now. Its own flag: [loading] is shared with
     * the peer read, whose answer used to switch it off while the contacts were still
     * out, so the first read drew no loading state.
     */
    private val _contactsLoading = MutableStateFlow(false)
    val contactsLoading: StateFlow<Boolean> = _contactsLoading.asStateFlow()

    /**
     * A contact whose live grant does NOT cover `chat:` — messages to them
     * cannot replicate (CIRISServer#458). Keyed by key_id.
     *
     * BELT AND SUSPENDERS, deliberately. The server tightened `GET /v1/contacts`
     * to list only peers whose LIVE grant covers `chat:` — a contact IS someone
     * you can actually message — so on a current node this set stays empty and a
     * successful `POST /v1/contacts` always comes back carrying `chat:`. It is
     * kept because the client must not depend on that: an older node still
     * serves the wider set, and a narrow grant arriving from anywhere must be
     * SAID rather than rendered as an ordinary contact. Silence about it is
     * exactly how #458 stayed invisible.
     */
    private val _chatIneligible = MutableStateFlow<Set<String>>(emptySet())
    val chatIneligible: StateFlow<Set<String>> = _chatIneligible.asStateFlow()

    // ── Invitations to talk (0.5.218, CIRISServer#706) ───────────────────────

    /**
     * A pair-room invitation waiting for this person, keyed by the CONTACT it
     * comes from. Since persist v52 a two-person room is founded by one side
     * and the other joins by accepting; the invitation rides the same inbox
     * as a household's (`GET /v1/self/invites`, `is_pair_room`). It is shown
     * where a person looks to talk to someone — their row on People — and
     * matched by the room id, which IS the contact's derived
     * `chat_community_id`; the proposal's attester is the other person's
     * NODE, not them, so it cannot be the key.
     *
     * Empty on a node older than 0.5.218 (its bare 404 is "no invitations"),
     * and empty for an invitation from someone who is not a contact: a room
     * with a non-contact cannot carry a message (`chat.not_a_contact`), and
     * the hubs' inbox (CSD-106) is where every other invitation is answered.
     */
    private val _pairInvites = MutableStateFlow<Map<String, InboxInvite>>(emptyMap())

    /** The invitations whose yes went out ([ContactOpens.saidYes]), which [_pairInvites] names until the inbox is read again. */
    private val saidYes: StateFlow<Set<String>> = opens?.saidYes ?: MutableStateFlow(emptySet())

    /** [_pairInvites] as the rows offer them: one this person has said yes to offers neither Accept nor Decline, unless the yes failed. */
    val pairInvites: StateFlow<Map<String, InboxInvite>> =
        combine(_pairInvites, saidYes) { listed, said -> listed.filterValues { it.proposalId !in said } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /**
     * Their proven invitations the node marks `superseded`, by contact. No row offers one. A node before 0.7.8 also marked
     * one from a person who had started over, so where a look at such a node finds no chat but this
     * ([ai.ciris.mobile.shared.api.findInLists]), the accept sheet is about it.
     */
    private var startedOver: Map<String, InboxInvite> = emptyMap()

    private fun ai.ciris.mobile.shared.models.federation.InviteInbox.startedOver() =
        invites.filter { it.superseded && it.isPairRoom }.mapNotNull { i -> i.chatWith?.let { it to i } }.toMap()

    /** The invitation the accept sheet for [contactKeyId] is about. Null once its yes went out. */
    fun invitationOf(contactKeyId: String): InboxInvite? =
        (_pairInvites.value[contactKeyId] ?: startedOver[contactKeyId])?.takeIf { it.proposalId !in saidYes.value }

    /** The accept sheet was confirmed: the invitation the chat that opens says yes to, once; null when none waits any more. */
    fun acceptConfirmed(contactKeyId: String): InboxInvite? = invitationOf(contactKeyId)?.also { opens?.yesConfirmed(it.proposalId) }

    /** The contact whose invitation is being declined right now, or null. */
    private val _declining = MutableStateFlow<String?>(null)
    val declining: StateFlow<String?> = _declining.asStateFlow()

    /** The node's refusal of the last decline, by id. */
    private val _declineRefusal = MutableStateFlow<NodeRefusal?>(null)
    val declineRefusal: StateFlow<NodeRefusal?> = _declineRefusal.asStateFlow()

    // ── Raw peer list (picker mode — all, unsearched) ────────────────────────

    private val _allPeers = MutableStateFlow<List<LocalPeerState>>(emptyList())

    // ── Search query (applies to whichever list is showing) ──────────────────

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // ── Filtered peer view (recomputed whenever _allPeers or _searchQuery changes) ─

    private val _peers = MutableStateFlow<List<LocalPeerState>>(emptyList())
    val peers: StateFlow<List<LocalPeerState>> = _peers.asStateFlow()

    // ── Selection (used in picker mode) ──────────────────────────────────────

    private val _selectedPeer = MutableStateFlow<LocalPeerState?>(null)
    val selectedPeer: StateFlow<LocalPeerState?> = _selectedPeer.asStateFlow()

    // ── Add-a-contact ────────────────────────────────────────────────────────

    private val _addBusy = MutableStateFlow(false)
    val addBusy: StateFlow<Boolean> = _addBusy.asStateFlow()

    /**
     * The node's typed `reason_id` for the last add refusal, or null.
     *
     * Kept BESIDE [addError] rather than folded into it: the id is what lets the
     * screen tell `contacts.unknown_fed_id` ("admit the key first") from
     * `contacts.self_contact` ("that is you") from `contacts.store_unavailable`
     * ("the node could not answer"), and those have nothing in common but the
     * colour red.
     */
    private val _addRefusalReasonId = MutableStateFlow<String?>(null)
    val addRefusalReasonId: StateFlow<String?> = _addRefusalReasonId.asStateFlow()

    /** The node's English fallback for the last add refusal, or null. */
    private val _addError = MutableStateFlow<String?>(null)
    val addError: StateFlow<String?> = _addError.asStateFlow()

    /** The contact key_id most recently added — one-shot, consumed by the screen. */
    private val _justAdded = MutableStateFlow<Contact?>(null)
    val justAdded: StateFlow<Contact?> = _justAdded.asStateFlow()

    /**
     * Whether [justAdded] was a new grant or the person was already a contact
     * (`freshly_emitted: false`). Adding the same person twice is a no-op on
     * the node, and it is said as one — never as an error.
     */
    private val _addOutcome = MutableStateFlow<AddContactOutcome?>(null)
    val addOutcome: StateFlow<AddContactOutcome?> = _addOutcome.asStateFlow()

    // ── Pending contacts (CIRISClient#188) ───────────────────────────────────

    /**
     * Codes the node accepted but could not complete (a 2xx with a
     * `reason_id`): kept here, shown as rows of their own, and POSTed again.
     * See [PendingContact]. Every entry; [pendingContacts] is the searched view.
     */
    private val _allPending = MutableStateFlow<List<PendingContact>>(emptyList())

    private val _pendingContacts = MutableStateFlow<List<PendingContact>>(emptyList())
    val pendingContacts: StateFlow<List<PendingContact>> = _pendingContacts.asStateFlow()

    /** The re-POST loop per pending code; cancelled when the entry leaves. */
    private val pendingJobs = mutableMapOf<String, Job>()

    /** Bumped by every published list read; a pending loop waiting out a backoff wakes on it. */
    private val listGeneration = MutableStateFlow(0L)

    // ── Share my contact code (CSD-092) ──────────────────────────────────────

    private val _contactCode = MutableStateFlow<ContactCodeState>(ContactCodeState.Closed)
    val contactCode: StateFlow<ContactCodeState> = _contactCode.asStateFlow()

    private val _contactCodeNodes = MutableStateFlow(ContactCodeNodes.ALL)
    val contactCodeNodes: StateFlow<ContactCodeNodes> = _contactCodeNodes.asStateFlow()

    /**
     * The ticked devices for [ContactCodeNodes.LIST]. Every available device is
     * ticked the first time the list arrives (the default is all of them); after
     * that it only loses devices the node stops offering.
     */
    private val _contactCodeTicked = MutableStateFlow<Set<String>>(emptySet())
    val contactCodeTicked: StateFlow<Set<String>> = _contactCodeTicked.asStateFlow()
    private var tickedSeeded = false

    /**
     * `self.node_not_announced`, when the picker's list went stale (a device was
     * made private after the card loaded). Kept beside a reloaded code, not in
     * place of it: the card says what happened and shows what is true now.
     */
    private val _contactCodeRefusal = MutableStateFlow<NodeRefusal?>(null)
    val contactCodeRefusal: StateFlow<NodeRefusal?> = _contactCodeRefusal.asStateFlow()

    private val _makeReachable = MutableStateFlow<MakeReachableState>(MakeReachableState.Idle)
    val makeReachable: StateFlow<MakeReachableState> = _makeReachable.asStateFlow()

    /** Bumped per contact-code request, so a slow answer to an old choice is dropped. */
    private var codeRequest = 0L

    // NOTE: no read in init (CIRISClient#554, as DelegationsViewModel, #117). This model is app-scoped and built at
    // startup, before the owner has signed in, so a read here went out with no bearer: the node answered 401
    // `auth.owner_gate.missing_bearer`, and that refusal was what Contacts drew until a later read answered. The
    // first read is the screen's when it opens (CSD-005 `load`), or the session's when it arrives
    // ([sessionStarted]), whichever comes first; [nodeChanged] reads only after one of them.

    // ── Groups (CSD-005 §2: People under the destinations shell, CIRISClient#383) ──

    /**
     * What the node said to the Groups section's read, `GET /v1/communities` (CSD-005 §2.1, `groups`). Its own read:
     * nothing here is drawn from the contacts read, nor the reverse. [GroupsRead.NotAsked] until the People
     * destination asks ([loadGroups]); today's grid never does, so it reads no groups and no notes.
     */
    private val _groupsRead = MutableStateFlow<GroupsRead>(GroupsRead.NotAsked)
    val groupsRead: StateFlow<GroupsRead> = _groupsRead.asStateFlow()

    /**
     * Which listed rooms the notes answer names (`GET /v1/notes` `self_rooms`, CSD-005 `notes`): read only to keep the
     * notes room out of Groups until the room row says what a room is (CIRISServer#1027). Asked once the groups
     * answered with any group; every ask of the groups lets it go.
     */
    private val _notesRooms = MutableStateFlow<NotesRoomsRead>(NotesRoomsRead.NotAsked)
    val notesRooms: StateFlow<NotesRoomsRead> = _notesRooms.asStateFlow()

    /** The People destination asked for the groups once: [refresh] asks them again with the contacts. */
    private var groupsWanted = false

    /** Bumped per groups read, so an answer to an older ask is dropped. */
    private var groupsRequest = 0L

    /**
     * Ask the groups (CSD-005 `load`, `refresh`, `groups_retry`). The last answer is dropped first, and the notes
     * answer with it: the section draws loading until the node answers. A non-2xx with a reason id is a refusal;
     * anything else that is not a list (no answer, a 5xx, a bare 404) is a read that failed, never a kind of node.
     */
    fun loadGroups() {
        groupsWanted = true
        val epoch = sessionEpoch
        val url = nodeUrl()
        val request = ++groupsRequest
        _groupsRead.value = GroupsRead.Loading
        _notesRooms.value = NotesRoomsRead.NotAsked
        viewModelScope.launch {
            fun mine() = current(epoch, url) && request == groupsRequest
            try {
                val rooms = readRooms()
                val groups = peopleGroups(rooms)
                if (!mine()) return@launch
                _groupsRead.value = GroupsRead.Listed(groups)
                // Only a list that holds a group can hold the notes room (CSD-005 `load_notes`).
                if (groups.isNotEmpty() && !rooms.sayWhichIsNotes()) loadNotesRooms(::mine)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                if (!mine()) return@launch
                _groupsRead.value = if (e.reasonId != null) GroupsRead.Refused(e) else GroupsRead.Failed(null)
                PlatformLogger.w(tag, "[loadGroups] ${if (e.reasonId != null) "refused" else "failed"} reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
            } catch (e: Exception) {
                if (!mine()) return@launch
                _groupsRead.value = GroupsRead.Failed(null)
                PlatformLogger.w(tag, "[loadGroups] failed: ${e::class.simpleName}")
            }
        }
    }

    private suspend fun loadNotesRooms(mine: () -> Boolean) {
        _notesRooms.value = NotesRoomsRead.Loading
        try {
            val named = readNotesRooms().toSet()
            if (mine()) _notesRooms.value = NotesRoomsRead.Answered(named)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not answered: the notes room cannot be told from a group of one, and the section says so.
            if (mine()) _notesRooms.value = NotesRoomsRead.Failed
            PlatformLogger.w(tag, "[loadGroups] notes not read: ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
        }
    }

    private fun dropGroups() {
        groupsRequest += 1
        _groupsRead.value = GroupsRead.NotAsked
        _notesRooms.value = NotesRoomsRead.NotAsked
    }

    // ── The one outcome line (CSD-005 `result`, CIRISConstitution#282 ruling 2) ──

    /**
     * What the last add, remove or decline left, as it was when that write ended: the next one's result replaces it.
     * A snapshot, so nothing that happens later (a held code's retry, a quiet read) rewrites it. Drawn by the People
     * destination only; today's grid draws the three flows each write also publishes, unchanged.
     */
    private val _outcome = MutableStateFlow<PeopleOutcome>(PeopleOutcome.None)
    val outcome: StateFlow<PeopleOutcome> = _outcome.asStateFlow()

    /** Bumped with every [outcome] a write publishes, so the screen can act once per result (an answered add empties the field). */
    private val _outcomeSeq = MutableStateFlow(0L)
    val outcomeSeq: StateFlow<Long> = _outcomeSeq.asStateFlow()

    /** Advanced when People is left, and when it opens: what a write of an earlier visit came to is not said in this one. */
    private var visit = 0L

    private fun publishOutcome(o: PeopleOutcome, pressedIn: Long = visit) {
        if (pressedIn != visit) return
        _outcome.value = o
        _outcomeSeq.value += 1
    }

    /** The line's one Close (CSD-005 `result_dismiss`), and leaving the screen: it puts the line away and changes nothing else. */
    fun dismissOutcome() {
        _outcome.value = PeopleOutcome.None
    }

    /**
     * People is left (CIRISClient#701). The search, the open rename, this person's code and every line about a press go
     * with the visit. A write that is still out goes on: what it did is in the list, and is not said on a later visit.
     */
    fun endVisit() {
        visit += 1
        clearAddOutcome()
        dismissOutcome()
        clearRemoval()
        clearDeclineRefusal()
        _rename.value = null
        closeContactCode()
        setSearchQuery("")
        opens?.forgetFailedActs()
    }

    /** The first read, and the screen's on entry: a visit of its own. Returns the contacts read, so the screen can wait for this visit's answer. */
    fun load(): kotlinx.coroutines.Job {
        endVisit()
        return refresh()
    }

    /**
     * A session arrived (the owner signed in, or a stored session was restored). The contacts are owner-gated, so
     * this is the earliest a read can be answered; reading now also gives the names the incoming-call banner draws
     * before Contacts is opened.
     */
    fun sessionStarted() {
        refresh()
    }

    /** Pull a fresh contact list AND peer list from the node. Returns the contacts read. */
    fun refresh(): kotlinx.coroutines.Job {
        val contactsRead = refreshContacts()
        refreshPeers()
        // People under the destinations shell reads its groups with its contacts (CSD-005 `refresh`).
        if (groupsWanted) loadGroups()
        return contactsRead
    }

    /**
     * Pull a fresh contact list (browse mode). Returns the read, which ends once its answer is published. [quiet] is the
     * read after a removal or a new name: the rows, and the person's place among them, stay while it is out. One that
     * fails is said, whoever asked it.
     */
    fun refreshContacts(quiet: Boolean = false): kotlinx.coroutines.Job {
        val epoch = sessionEpoch
        val url = nodeUrl()
        val request = ++contactsRequest
        requestedNodeUrl = url
        if (listNodeUrl != null && listNodeUrl != url) {
            // The list on screen is another node's. Drop it now rather than
            // leave it up (and removable) until the new node answers.
            PlatformLogger.i(tag, "[refreshContacts] node changed $listNodeUrl → $url; dropping the old list")
            dropList()
        }
        return viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            fun mine() = current(epoch, url) && request == contactsRequest
            if (epoch != sessionEpoch) return@launch
            // [loading] and [error] are the peers picker's, and only the peers read writes them.
            if (!quiet) _contactsLoading.value = true
            try {
                val resp = readList()
                // THE gate that matters: the await above is where a logout
                // interleaves. The clear emptied the flows once; publishing A's
                // response now would repopulate them for the signed-out screen
                // or the next user.
                if (!current(epoch, url)) {
                    // The node moved while this read was in flight: the answer
                    // is about a node the screen no longer shows.
                    PlatformLogger.i(tag, "[refreshContacts] node changed during the read; not publishing $url's list")
                    return@launch
                }
                // Asked again since (a change was made): this answer is from before it, and the newer read's is the list.
                if (!mine()) return@launch
                _listRead.value = ContactsRead.Answered
                listed(sortedContacts(mergeContactsByKey(resp.contacts)))
                // The one source of what people are called (CIRISClient#373).
                ai.ciris.mobile.shared.ceg.PersonNames.learn(
                    _allContacts.value.mapNotNull { c -> c.knownName()?.let { c.keyId to it } }.toMap()
                )
                listNodeUrl = url
                // A pending code whose key is NOW in the list completed without
                // us: ciris-server 0.5.231 finishes a v3 contact itself when the
                // key body arrives (`pending_contacts`, CIRISServer#777). The
                // list is the fact; the row leaves. The rest are asked again —
                // a refresh is the person's own "try now" (CIRISClient#188).
                settlePendingAgainst(_allContacts.value)
                applySearch()
                // Which of these people asked to talk: read once the rows
                // exist, because an invitation is shown ON a contact's row.
                refreshPairInvites(epoch, url)
                fillChatsFromRooms(epoch, url)
                // Where each request the node keeps stands: read with the rows it is drawn on.
                opens?.readKept(url)
                // Wake every pending loop (see [waitOrListRead]): a refresh is
                // the person's own "ask now". A signal, not a call into the add
                // path — the list read must not be where a POST starts.
                listGeneration.value += 1
            } catch (e: NodeRefusal) {
                // A late refusal from the node switched away from is not a fact
                // about the node on screen (Codex, PR #116).
                if (!mine()) return@launch
                // A reason id makes it a refusal, the node's answer. Without one
                // (a bare 404, a 5xx, a proxy's page) nothing readable arrived:
                // the read failed, and the screen says so with a retry, in its own words.
                _listRead.value = if (e.reasonId != null) ContactsRead.Refused(e) else ContactsRead.Failed(null)
                PlatformLogger.w(
                    tag,
                    "[listContacts] ${if (e.reasonId != null) "refused" else "failed"} reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}",
                )
            } catch (e: Exception) {
                if (!mine()) return@launch
                _listRead.value = ContactsRead.Failed(null)
                PlatformLogger.e(tag, "[listContacts] ${errorForLog(e)}")
            } finally {
                // The new node's own read (nodeChanged → refresh) owns these
                // flags once the node has moved; this read's completion says
                // nothing about it. Nor does a read another was asked after.
                if (mine()) {
                    _contactsLoading.value = false
                    // Loaded means "the question was asked", success or not — an
                    // empty list after a failed call must not render as "you have
                    // no contacts".
                    _contactsLoaded.value = true
                }
            }
            // Whoever waits for this read waits for a published answer: the newest read's, where there is one.
            if (!mine() && current(epoch, url)) newestRead?.join()
        }.also { newestRead = it; it.start() }
    }

    /** Bumped per list read, so an answer to an older ask is dropped (CIRISClient#647). */
    private var contactsRequest = 0L
    private var newestRead: Job? = null

    /** Bumped per inbox read, for the same reason. */
    private var invitesRequest = 0L

    /** The quiet re-read that is out. One at a time. */
    private var polling: Job? = null

    /**
     * The list re-reads itself (CSD-005): the contacts and the invitations to talk, read
     * again without the spinner, for the node and session on screen. Published only if
     * both are still current and the answer differs from what is shown. A poll that fails
     * or is refused changes NOTHING on screen: the list, the invitations and the list's
     * state stay, and the person's own Refresh is where a failure is reported.
     *
     * Acts only on a list that has been answered, with no read, add, decline or remove in
     * flight and no other poll out. [sheetOpen] is the screen's: while a confirm or the
     * add card is open the rows are not read, so none is replaced under an open sheet; the
     * requests the node keeps are ([ContactOpens.readKept]).
     *
     * Returns the quiet read that is out, for the screen's loop to wait for, or null when nothing was read.
     */
    fun poll(sheetOpen: Boolean = false): Job? {
        polling?.takeIf { it.isActive }?.let { return it }
        // The add card holds the rows still, and its own line says where the request it just sent stands.
        if (sheetOpen) return opens?.let { o -> viewModelScope.launch { o.readKept(nodeUrl()) }.also { polling = it } }
        if (_listRead.value != ContactsRead.Answered) return null
        if (newestRead?.isActive == true || _addBusy.value || _declining.value != null || _removing.value != null) return null
        val epoch = sessionEpoch
        val url = nodeUrl()
        // A list from another node is the full refresh's to replace (nodeChanged), never a quiet read's.
        if (listNodeUrl != url) return null
        val request = contactsRequest
        val inbox = invitesRequest
        return viewModelScope.launch {
            try {
                val list = sortedContacts(mergeContactsByKey(readList().contacts))
                val byRoom = list.filter { it.chatCommunityId.isNotBlank() }.associateBy { it.chatCommunityId }
                val byKey = list.associateBy { it.keyId }
                // The inbox is part of the same quiet read: if it does not answer, neither half is published,
                // so a row is never drawn without the invitation the node holds for it.
                val inboxShown = opens?.askingInbox()
                val invites = try {
                    api.pairRoomInvites(url).also { startedOver = it.startedOver() }.pairRooms.mapNotNull { invite ->
                        (byRoom[invite.groupId] ?: invite.chatWith?.let { byKey[it] })?.let { contact -> contact.keyId to invite }
                    }.toMap()
                } catch (e: NodeRefusal) {
                    // A node with no inbox route (bare 404) has no invitations, as in [refreshPairInvites].
                    if (e.statusCode == 404 && e.reasonId == null) emptyMap() else throw e
                }
                // The session, the node, or a read or act that started meanwhile owns the screen now.
                if (!current(epoch, url) || _listRead.value != ContactsRead.Answered) return@launch
                if (_contactsLoading.value || _addBusy.value || _declining.value != null || _removing.value != null) return@launch
                // Or one that started AND ended meanwhile: what it read is newer than this.
                if (request != contactsRequest || inbox != invitesRequest) return@launch
                if (list != _allContacts.value) {
                    listed(list)
                    settlePendingAgainst(list)
                    applySearch()
                }
                if (invites != _pairInvites.value) _pairInvites.value = invites
                inboxShown?.invoke()
                opens?.readKept(url)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                PlatformLogger.w(tag, "[poll] quiet read refused: status=${e.statusCode} reason_id=${e.reasonId ?: "<none>"}")
            } catch (e: Exception) {
                PlatformLogger.w(tag, "[poll] quiet read failed: ${e::class.simpleName}")
            }
        }.also { polling = it }
    }

    /**
     * Read the pair-room invitations and key each by its contact (see
     * [pairInvites]). Quiet on failure — the rows are still the rows, and an
     * unread inbox must not blank the list — but logged, and the previous
     * map is dropped rather than left standing for a node that no longer says it.
     */
    private suspend fun refreshPairInvites(epoch: Long, url: String) {
        val request = ++invitesRequest
        val byRoom = _allContacts.value.filter { it.chatCommunityId.isNotBlank() }.associateBy { it.chatCommunityId }
        val inboxShown = opens?.askingInbox()
        val found = try {
            val byKey = _allContacts.value.associateBy { it.keyId }
            val inbox = api.pairRoomInvites(url)
            startedOver = inbox.startedOver()
            inbox.pairRooms.mapNotNull { invite ->
                // 0.5: the derived room id. 0.6: `chat_with`, the opener's person key.
                (byRoom[invite.groupId] ?: invite.chatWith?.let { byKey[it] })?.let { contact -> contact.keyId to invite }
            }.toMap()
        } catch (e: NodeRefusal) {
            if (!(e.statusCode == 404 && e.reasonId == null)) {
                PlatformLogger.w(tag, "[pairRoomInvites] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
            }
            emptyMap()
        } catch (e: Exception) {
            PlatformLogger.w(tag, "[pairRoomInvites] ${errorForLog(e)}")
            emptyMap()
        }
        if (!current(epoch, url) || request != invitesRequest) return
        _pairInvites.value = found
        inboxShown?.invoke()
    }

    /**
     * Decline [contactKeyId]'s invitation to talk — the person's own signed
     * decline (`POST /v1/self/invites/{id}/decline`), final for that
     * invitation; they can invite again. A way out, so one step (CC 4.5.13):
     * the row's press calls this, and the row says beforehand that they are
     * told. The inbox is re-read afterwards: the node's answer, not
     * our edit, is what the row shows.
     */
    fun declinePairInvite(contactKeyId: String) {
        val invite = _pairInvites.value[contactKeyId]?.takeIf { it.proposalId !in saidYes.value } ?: return
        val url = listNodeUrl ?: nodeUrl()
        val epoch = sessionEpoch
        if (_declining.value != null) return
        val v = visit
        _declining.value = contactKeyId
        _declineRefusal.value = null
        viewModelScope.launch {
            try {
                api.declinePairRoomInvite(url, invite.proposalId)
                if (!current(epoch, url)) return@launch
                _pairInvites.value = _pairInvites.value - contactKeyId
                // Answered: no line of its own. The invitation leaving the row is what shows it.
                publishOutcome(PeopleOutcome.None, v)
                refreshPairInvites(epoch, url)
            } catch (e: NodeRefusal) {
                if (!current(epoch, url)) return@launch
                if (v == visit) _declineRefusal.value = e
                publishOutcome(if (e.isNoAnswer()) PeopleOutcome.DeclineFailed else PeopleOutcome.DeclineRefused(e.reasonId, e.detail), v)
                if (e.isNoAnswer()) refreshPairInvites(epoch, url)
                PlatformLogger.w(tag, "[declinePairInvite] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!current(epoch, url)) return@launch
                // No answer: the decline may already be signed and recorded. Say it
                // isn't known, and re-read what is still waiting.
                if (v == visit) _declineRefusal.value = NodeRefusal(null, null, 0)
                publishOutcome(PeopleOutcome.DeclineFailed, v)
                refreshPairInvites(epoch, url)
                PlatformLogger.e(tag, "[declinePairInvite] ${errorForLog(e)}")
            } finally {
                if (epoch == sessionEpoch) _declining.value = null
            }
        }
    }

    fun clearDeclineRefusal() {
        _declineRefusal.value = null
    }

    /**
     * Pull a fresh peer list from the node (picker mode).
     *
     * Not through [runApi]: its catch publishes any failure into [error] with
     * no session or node guard, so a peer read that failed late — after the
     * node was switched away from — landed its error on the NEW node's screen
     * (and, on CI, on a test's assertion: #122, #123). Every path here, success
     * and failure and completion, asks [current] first, as the contact read does.
     */
    fun refreshPeers() {
        val epoch = sessionEpoch
        val url = nodeUrl()
        viewModelScope.launch {
            _loading.value = true
            _error.value = null
            try {
                val resp = api.listPeers()
                if (!current(epoch, url)) return@launch
                _allPeers.value = sortedPeers(resp.peers)
                applySearch()
            } catch (e: Exception) {
                if (!current(epoch, url)) return@launch
                _error.value = READ_FAILED
                PlatformLogger.e(tag, "[listFederationPeers] ${errorForLog(e)}")
            } finally {
                if (current(epoch, url)) _loading.value = false
            }
        }
    }

    /**
     * The active node changed under this app-scoped model. Re-read from the
     * node the provider names now; the list on screen is dropped first
     * ([refreshContacts]). A no-op when the last read already went there, so
     * the screen's first composition does not double the initial load.
     */
    fun nodeChanged() {
        // Nothing asked yet: the app's first composition announces the node before any session exists, and the
        // first read is the screen's or the session's (CIRISClient#554), never this one. An open contact code is
        // still the old node's, so it closes either way.
        if (requestedNodeUrl == null) {
            dropContactCode()
            return
        }
        if (requestedNodeUrl == nodeUrl()) return
        // The contact code is the OLD node's too: shown, it stays shareable as
        // if it were the new node's, and a request still out to the old node
        // would land on the new node's card (Codex, PR #116). Close it; the
        // person reopens it and it loads from the node on screen.
        dropContactCode()
        refresh()
    }

    /** Is this coroutine's session still the session, and its node still the node? */
    private fun current(epoch: Long, url: String): Boolean = epoch == sessionEpoch && nodeUrl() == url

    /** Close the contact-code card and orphan every request it has out. */
    private fun dropContactCode() {
        codeRequest += 1
        _contactCode.value = ContactCodeState.Closed
        _contactCodeNodes.value = ContactCodeNodes.ALL
        _contactCodeTicked.value = emptySet()
        tickedSeeded = false
        _contactCodeRefusal.value = null
        _makeReachable.value = MakeReachableState.Idle
    }

    /** Forget the displayed contact list and everything derived from it. */
    private fun dropList() {
        listNodeUrl = null
        polling?.cancel()
        _allContacts.value = emptyList()
        _endedContacts.value = emptySet()
        _contacts.value = emptyList()
        _contactsLoaded.value = false
        _listRead.value = ContactsRead.NotAsked
        _chatIneligible.value = emptySet()
        _pairInvites.value = emptyMap()
        _declineRefusal.value = null
        _removal.value = null
        _outcome.value = PeopleOutcome.None
        dropGroups()
        // A pending code was pasted on the node that answered 202; POSTing it
        // at another node would add the contact THERE. Dropped, like the list.
        dropPending()
    }

    private fun dropPending() {
        pendingJobs.values.forEach { it.cancel() }
        pendingJobs.clear()
        requestIds.clear()
        _allPending.value = emptyList()
        _pendingContacts.value = emptyList()
    }

    /** Update the search query and refilter both lists locally. */
    fun setSearchQuery(q: String) {
        _searchQuery.value = q
        applySearch()
    }

    /** Set (or clear) the picked identity. */
    fun selectPeer(peer: LocalPeerState?) {
        _selectedPeer.value = peer
    }

    /**
     * Add a contact by contact code (pasted or scanned) or fedID. On success the
     * list is refreshed and [justAdded] carries the contact so the screen can
     * offer to open the chat; [addOutcome] says whether they were already one.
     *
     * A 2xx WITH a `reason_id` is neither (CIRISClient#188): the node accepted
     * the code and wrote nothing — a v3 code names a key this node does not
     * hold yet (202 `contacts.awaiting_key_body`). The code is kept as a
     * [PendingContact], [addOutcome] is [AddContactOutcome.PENDING], [justAdded]
     * stays null (there is no contact to open a chat with), and
     * [startPendingLoop] POSTs the same code again on a bounded backoff until
     * the node answers without a `reason_id` or refuses.
     *
     * Refusals land in [addRefusalReasonId] + [addError] rather than the shared
     * [error] channel, so a failed add does not blank the list the user is
     * looking at.
     */
    /**
     * The last add got no answer (no response, a timeout, a 5xx with no id): the
     * node may have recorded it, so the line says it isn't known and the list is re-read.
     */
    private val _addNotKnown = MutableStateFlow(false)
    val addNotKnown: StateFlow<Boolean> = _addNotKnown.asStateFlow()

    /** The add confirm was pressed (CSD-005 `add_confirm`): nothing else calls this. One add at a time. */
    fun addContact(keyId: String) {
        val trimmed = keyId.trim()
        if (trimmed.isEmpty() || _addBusy.value) return
        val epoch = sessionEpoch
        val url = nodeUrl()
        // CIRISClient#406: adding a person by federation ID who is ALREADY a contact is that contact, not a
        // second, pending row that never resolves (Windows, 2026-12-11). Matched on the person key, in a list the
        // node answered: rows from before a read that failed do not say who is a contact now, and the node does.
        if (trimmed.startsWith("urn:") && _listRead.value == ContactsRead.Answered) {
            contactForPerson(_allContacts.value, trimmed, null)?.let { existing ->
                PlatformLogger.i(tag, "[addContact] already a contact; no request, no pending row")
                _addRefusalReasonId.value = null
                _addError.value = null
                _addNotKnown.value = false
                _justAdded.value = existing
                _addOutcome.value = AddContactOutcome.ALREADY
                publishOutcome(PeopleOutcome.Added(existing, AddContactOutcome.ALREADY))
                return
            }
        }
        val requestId = newRequestId()
        requestIds[trimmed] = requestId
        logRequest(requestId, "add pressed")
        val v = visit
        _addBusy.value = true
        viewModelScope.launch {
            _addRefusalReasonId.value = null
            _addError.value = null
            _addNotKnown.value = false
            _addOutcome.value = null
            try {
                val added = add(url, trimmed, requestId)
                if (epoch != sessionEpoch) return@launch
                // A not-yet that names a person this list already holds is that contact (#406).
                val existing = if (added.pending) contactForPerson(_allContacts.value, added.keyId, added.fedId) else null
                if (existing != null) {
                    requestIds.remove(trimmed)
                    PlatformLogger.i(tag, "[addContact] the node's not-yet names a listed contact; shown as that contact")
                    _justAdded.value = existing
                    _addOutcome.value = AddContactOutcome.ALREADY
                    publishOutcome(PeopleOutcome.Added(existing, AddContactOutcome.ALREADY), v)
                } else if (added.pending) {
                    recordPending(trimmed, added)
                    _addOutcome.value = AddContactOutcome.PENDING
                    publishOutcome(PeopleOutcome.Added(null, AddContactOutcome.PENDING, heldCode = trimmed), v)
                    startPendingLoop(trimmed, immediate = false)
                } else {
                    publishAdded(trimmed, added)
                    publishOutcome(
                        if (added.namesADevice) PeopleOutcome.DeviceCode
                        else PeopleOutcome.Added(_justAdded.value, _addOutcome.value ?: AddContactOutcome.ADDED),
                        v,
                    )
                }
            } catch (e: NodeRefusal) {
                if (epoch != sessionEpoch) return@launch
                requestIds.remove(trimmed)
                if (e.isNoAnswer()) {
                    logRequest(requestId, "the add got no answer (status=${e.statusCode})")
                    _addNotKnown.value = true
                    publishOutcome(PeopleOutcome.AddFailed, v)
                    refreshContacts()
                    return@launch
                }
                // A whole code in a newer format is refused by today's node as
                // "didn't come through whole" (CIRISClient#409); said as what it is.
                _addRefusalReasonId.value =
                    if (ContactCodeFormat.refusalMeansNewer(e.reasonId, ContactCodeFormat.tokenOf(e.body), trimmed)) ContactCodeFormat.NEWER_LINE
                    else e.reasonId
                _addError.value = e.detail
                publishOutcome(PeopleOutcome.AddRefused(_addRefusalReasonId.value, e.detail), v)
                PlatformLogger.w(
                    tag,
                    "[addContact] request=$requestId refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != sessionEpoch) return@launch
                requestIds.remove(trimmed)
                logRequest(requestId, "the add got no answer (${e::class.simpleName})")
                _addNotKnown.value = true
                publishOutcome(PeopleOutcome.AddFailed, v)
                refreshContacts()
            } finally {
                if (epoch == sessionEpoch) {
                    _addBusy.value = false
                    if (v != visit) clearAddOutcome()
                }
            }
        }
    }

    /**
     * The node answered WITHOUT a `reason_id`: a grant row stands (written now,
     * or already standing). The one place "added" is said, for the first paste
     * and for a pending code's re-POST alike.
     */
    private fun publishAdded(code: String, added: AddContactResponse) {
        val requestId = requestIds.remove(code) ?: newRequestId()
        PlatformLogger.i(
            tag,
            "[addContact] request=$requestId wrote_row=${added.freshlyEmitted} " +
                "superseded=${added.supersededAttestationId?.take(16) ?: "none"} " +
                "prefixes=${added.consentPrefixes.joinToString(",")}",
        )
        // CIRISServer#458: a contact whose grant does not cover `chat:`
        // is added, green, and unable to receive a single message. Record
        // it so the row can SAY so — silence here is how #458 hid.
        _chatIneligible.value = if (added.chatEligible) {
            _chatIneligible.value - added.keyId
        } else {
            PlatformLogger.w(
                tag,
                "[addContact] ${added.keyId.take(16)}… grant does NOT cover chat: " +
                    "(prefixes=${added.consentPrefixes.joinToString(",")})",
            )
            _chatIneligible.value + added.keyId
        }
        removePending(code)
        contactAgain(added.keyId)
        refreshContacts()
        // A device's code: recorded by the node, and no person. No contact is
        // published, so the card offers no chat (CSD-005 §3.1).
        if (added.namesADevice) {
            _justAdded.value = null
            _addOutcome.value = AddContactOutcome.DEVICE_CODE
            return
        }
        // The contact first, the outcome second: whoever reacts to ADDED (the
        // card's "Open chat", a test) reads justAdded on that same change, and
        // in the other order it is still null (PendingContactWireTest, PR #200).
        _justAdded.value = Contact(
            keyId = added.keyId,
            chatCommunityId = added.chatCommunityId,
            occurrenceKeyIds = added.occurrenceKeyIds,
        )
        logRequest(requestId, if (added.readsAsAdded) "contact saved" else "already a contact")
        // THE ADD SENDS THE REQUEST (CIRISClient#646). A contact on this device is known to nobody else: what reaches
        // the other person is the open of the two-person room, which used to wait for the chat to be opened.
        // A node that keeps requests was asked in the add: it answers with the request, or with none where there is
        // nothing to send (a device's code, or both already in the chat).
        if (opens?.nodeKeeps?.invoke() == true) added.request?.let { opens.follow(nodeUrl(), it) }
        else if (added.readsAsAdded) sendRequest(added.keyId, added.chatCommunityId, requestId)
        _addOutcome.value = if (added.readsAsAdded) AddContactOutcome.ADDED else AddContactOutcome.ALREADY
    }

    private fun sendRequest(keyId: String, roomId: String?, requestId: String) {
        if (keyId.isNotBlank()) opens?.start(nodeUrl(), keyId, OpenWhy.ADD, roomId, requestId)
    }

    /**
     * A row whose `chat_started` the node left out says nothing about its chat until the rooms are read
     * (CIRISClient#372). A read that fails leaves the rows as they are: unsaid, never "No messages yet".
     */
    private suspend fun fillChatsFromRooms(epoch: Long, url: String) {
        if (_allContacts.value.none { it.chatStarted == null && !it.deviceOnly }) return
        val rooms = try {
            readRooms()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(tag, "[refreshContacts] rooms not read; the rows say nothing about their chats: ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
            return
        }
        if (!current(epoch, url)) return
        val filled = _allContacts.value.withChatsFrom(rooms)
        if (filled != _allContacts.value) {
            _allContacts.value = sortedContacts(filled)
            applySearch()
        }
    }

    // ── What this person calls a contact (CIRISClient#380) ───────────────────

    private val _rename = MutableStateFlow<ai.ciris.mobile.shared.ui.primitives.LabelRename?>(null)
    /** The rename sheet, open on one contact; null when closed. */
    val rename: StateFlow<ai.ciris.mobile.shared.ui.primitives.LabelRename?> = _rename.asStateFlow()

    /**
     * Open the rename on [contact]: the field starts from the owner's own label (`alias`), empty when
     * there is none, so the person's own name is never mistaken for a label the owner typed. Offered only
     * for a row whose node serves names ([Contact.nameServed]).
     */
    fun startRename(contact: Contact) {
        if (!contact.nameServed) return
        _rename.value = ai.ciris.mobile.shared.ui.primitives.LabelRename(
            target = contact.keyId,
            who = contact.givenName?.takeIf { it.isNotBlank() } ?: contact.displayName(),
            draft = contact.alias.orEmpty(),
        )
    }

    fun editRename(text: String) {
        _rename.value = _rename.value?.takeIf { !it.saving }?.copy(draft = text, refusal = null) ?: _rename.value
    }

    fun cancelRename() {
        if (_rename.value?.saving != true) _rename.value = null
    }

    /**
     * `PUT /v1/contacts/{key_id}/name`: the label stays on this node and nothing is sent to the person. An
     * empty name clears it. The list is read again on success, so every surface that names the person
     * (the row, the chat's title, a sender line) reads the node's answer and not a local guess.
     */
    fun saveRename() {
        val r = _rename.value?.takeIf { !it.saving } ?: return
        val epoch = sessionEpoch
        val url = nodeUrl()
        val v = visit
        _rename.value = r.copy(saving = true, refusal = null)
        viewModelScope.launch {
            try {
                api.setContactName(url, r.target, r.draft.trim().takeIf { it.isNotEmpty() })
                if (epoch != sessionEpoch) return@launch
                if (v == visit) _rename.value = null
                refreshContacts(quiet = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != sessionEpoch) return@launch
                val reason = (e as? NodeRefusal)?.reasonId
                PlatformLogger.w(tag, "[rename] not saved reason_id=${reason ?: "<none>"}")
                if (v == visit) _rename.value = r.copy(saving = false, refusal = reason ?: ai.ciris.mobile.shared.viewmodels.CHAT_NO_ANSWER)
            }
        }
    }

    // ── Pending contacts: keep the code, ask again (CIRISClient#188) ─────────

    /** Record (or refresh) the pending entry for [code] from the node's not-yet. */
    private fun recordPending(code: String, answer: AddContactResponse) {
        val reason = answer.reasonId ?: return
        PlatformLogger.i(
            tag,
            "[addContact] request=${requestIds[code] ?: "none"} PENDING reason_id=$reason status=${answer.httpStatus} " +
                "converges_on_its_own=${answer.convergesOnItsOwn} key_id=${answer.keyId.take(16)}… wrote_row=false",
        )
        val existing = _allPending.value.firstOrNull { it.code == code }
        val entry = PendingContact(
            code = code,
            keyId = answer.keyId.ifBlank { existing?.keyId.orEmpty() },
            fedId = answer.fedId ?: existing?.fedId,
            reasonId = reason,
            detail = answer.error,
            convergesOnItsOwn = answer.convergesOnItsOwn,
            attempts = (existing?.attempts ?: 0) + 1,
        )
        _allPending.value = _allPending.value.filterNot { it.code == code } + entry
        applySearch()
    }

    private fun updatePending(code: String, change: (PendingContact) -> PendingContact) {
        _allPending.value = _allPending.value.map { if (it.code == code) change(it) else it }
        applySearch()
    }

    private fun removePending(code: String) {
        pendingJobs.remove(code)?.cancel()
        if (_allPending.value.none { it.code == code }) return
        _allPending.value = _allPending.value.filterNot { it.code == code }
        applySearch()
    }

    /** Drop every pending entry whose key the list now holds: the node completed it. */
    private fun settlePendingAgainst(listed: List<Contact>) {
        val done = _allPending.value.filter { p -> contactForPerson(listed, p.keyId, p.fedId) != null }
        done.forEach {
            val requestId = requestIds.remove(it.code) ?: newRequestId()
            logRequest(requestId, "contact saved: the node completed a held code")
            removePending(it.code)
            contactForPerson(listed, it.keyId, it.fedId)?.takeIf { c -> !c.deviceOnly && !c.conversationKnownOpen() }
                ?.let { c -> sendRequest(c.keyId, c.chatCommunityId, requestId) }
        }
    }

    /**
     * POST [code] again until the node answers without a `reason_id` (added)
     * or refuses. One loop per code; starting it again replaces the last.
     *
     * Bounded two ways: each wait is [pendingRetryDelayMs] (2 s doubling to a
     * 60 s cap), and after [PENDING_MAX_ATTEMPTS] POSTs the row says it has
     * stopped and the loop waits for the person — a list refresh wakes it with
     * the count reset ([waitOrListRead]); Try again restarts it. A refresh
     * during a backoff wait ends the wait early, so "re-POST on each refresh"
     * holds without the list read ever calling the add path. A transport
     * failure counts as an attempt and the loop goes on; a [NodeRefusal] ends
     * it and is kept on the row. On ciris-server 0.5.231 the node completes
     * the contact itself when the key arrives and [settlePendingAgainst] drops
     * the row at the next list read; this loop is what makes the older node
     * (0.5.221) and a restarted newer one converge too.
     */
    private fun startPendingLoop(code: String, immediate: Boolean, rereadOnNoAnswer: Boolean = false) {
        pendingJobs.remove(code)?.cancel()
        val epoch = sessionEpoch
        val url = nodeUrl()
        pendingJobs[code] = viewModelScope.launch {
            var first = immediate
            // Try again's first ask that gets no answer re-reads the list once: the node may have recorded it.
            var rereadOnce = rereadOnNoAnswer
            while (true) {
                val entry = _allPending.value.firstOrNull { it.code == code } ?: return@launch
                if (entry.refusal != null) return@launch
                val gen = listGeneration.value
                if (entry.attempts >= PENDING_MAX_ATTEMPTS) {
                    if (!entry.exhausted) {
                        PlatformLogger.w(tag, "[pending] request=${requestIds[code] ?: "none"} still pending after ${entry.attempts} asks; stopping until a refresh")
                        updatePending(code) { it.copy(exhausted = true) }
                    }
                    // Stopped. Only the person's own refresh starts it over.
                    listGeneration.first { it != gen }
                    if (!current(epoch, url)) return@launch
                    updatePending(code) { it.copy(exhausted = false, attempts = 0) }
                    first = true
                    continue
                }
                if (!first) waitOrListRead(pendingRetryDelayMs(entry.attempts), gen)
                first = false
                if (!current(epoch, url)) return@launch
                if (_allPending.value.none { it.code == code }) return@launch
                try {
                    val answer = add(url, code, requestIds[code])
                    if (!current(epoch, url)) return@launch
                    if (answer.pending) {
                        recordPending(code, answer)
                        continue
                    }
                    publishAdded(code, answer)
                    return@launch
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NodeRefusal) {
                    if (!current(epoch, url)) return@launch
                    PlatformLogger.w(tag, "[pending] request=${requestIds[code] ?: "none"} refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}; not asking again")
                    updatePending(code) {
                        it.copy(attempts = it.attempts + 1, refusal = NodeRefusalFact(e.reasonId, e.detail, e.statusCode))
                    }
                    return@launch
                } catch (e: Exception) {
                    if (!current(epoch, url)) return@launch
                    PlatformLogger.w(tag, "[pending] request=${requestIds[code] ?: "none"} ask failed: ${errorForLog(e)}; will ask again")
                    updatePending(code) { it.copy(attempts = it.attempts + 1) }
                    if (rereadOnce) { rereadOnce = false; refreshContacts() }
                }
            }
        }
    }

    /** Wait out [ms] of backoff, or less: a list read published meanwhile ([listGeneration] moved past [gen]) ends it. */
    private suspend fun waitOrListRead(ms: Long, gen: Long) = coroutineScope {
        val wait = async { pendingWait(ms) }
        val read = async { listGeneration.first { it != gen } }
        select<Unit> {
            wait.onAwait { }
            read.onAwait { }
        }
        wait.cancel()
        read.cancel()
    }

    /** Try again, now, confirmed on the held row's sheet (CSD-005 `retry_confirm`), also after the loop stopped. Clears a refusal and starts over. */
    fun retryPending(code: String) {
        if (_allPending.value.none { it.code == code }) return
        updatePending(code) { it.copy(exhausted = false, refusal = null, attempts = 0) }
        startPendingLoop(code, immediate = true, rereadOnNoAnswer = true)
    }

    /** Forget a pending code. Nothing on the node changes: it never wrote a row. */
    fun forgetPending(code: String) {
        requestIds.remove(code)
        removePending(code)
        if (_addOutcome.value == AddContactOutcome.PENDING && _allPending.value.isEmpty()) _addOutcome.value = null
    }

    // ── Remove a contact (CIRISServer#657) ───────────────────────────────────

    /** The key being removed right now, or null. */
    private val _removing = MutableStateFlow<String?>(null)
    val removing: StateFlow<String?> = _removing.asStateFlow()

    /** What the last removal actually did — see [ContactRemoval]. */
    private val _removal = MutableStateFlow<ContactRemoval?>(null)
    val removal: StateFlow<ContactRemoval?> = _removal.asStateFlow()

    /**
     * Withdraw the person's consent to [keyId] — `DELETE /v1/contacts/{key_id}`
     * on the NODE, signed by the person.
     *
     * The outcome is what the node SAID ([contactRemovalOf]), and the list is
     * re-read afterwards whatever it said, including the still-active arm: a
     * partial withdrawal changed the grants, and only the node's fold knows how.
     *
     * A way out, so one step (CC 4.5.13): the receipt's press calls this, and the
     * outcome line offers the way back ([PeopleOutcome.Removed.personId]).
     */
    fun removeContact(keyId: String) {
        val trimmed = keyId.trim()
        if (trimmed.isEmpty() || _removing.value != null) return
        val epoch = sessionEpoch
        val url = nodeUrl()
        if (listNodeUrl != url) {
            // The row the person tapped was listed by a different node than the
            // one a DELETE would go to now. Sending it would withdraw consent on
            // a node that never showed this contact. Re-read instead.
            PlatformLogger.w(
                tag,
                "[removeContact] list came from ${listNodeUrl ?: "<none>"} but the node is now $url — re-reading, not removing",
            )
            refreshContacts()
            return
        }
        // Taken before the removal: the list read after it names them no more.
        val row = _allContacts.value.firstOrNull { it.keyId == trimmed }
        val name = row?.knownName()
        val personId = row?.takeIf { !it.deviceOnly }?.let { it.identity ?: it.fedId ?: it.keyId }?.takeIf { it.startsWith("urn:") }
        val v = visit
        _removing.value = trimmed
        viewModelScope.launch {
            _removal.value = null
            try {
                val resp = withdraw.removeContact(url, trimmed)
                if (epoch != sessionEpoch) return@launch
                opens?.forget(url, trimmed)
                val did = contactRemovalOf(resp, edition())
                if (v == visit) _removal.value = did
                publishOutcome(PeopleOutcome.Removed(did, name, personId), v)
                PlatformLogger.i(
                    tag,
                    "[removeContact] ${trimmed.take(16)}… withdrawn=${resp.withdrawn.size} " +
                        "remaining=${resp.remainingGrants.size} contact=${resp.contact} " +
                        "everywhere=${resp.withdrawnEverywhere ?: "not said"} signed_by=${resp.withdrawalSignedBy.joinToString(",").ifEmpty { "none" }}" +
                        (resp.withdrawalNotSignedReason?.let { " not signed: $it" } ?: ""),
                )
                // The answer took them off the list, whatever the read after it comes to: adding them again is an add.
                if (did !is ContactRemoval.StillActive && listNodeUrl == url) {
                    listed(_allContacts.value.filterNot { it.keyId == trimmed })
                    applySearch()
                }
                refreshContacts(quiet = true)
            } catch (e: NodeRefusal) {
                if (epoch != sessionEpoch) return@launch
                // A bare 404 is not an answer either: every node serves this route,
                // so it is read as "not known" and the list is read again.
                val met = if (e.isNoAnswer() || e.isRouteMissing()) {
                    refreshContacts(quiet = true)
                    ContactRemoval.NotKnown(trimmed)
                } else {
                    ContactRemoval.Refused(trimmed, e.reasonId, e.detail)
                }
                if (v == visit) _removal.value = met
                publishOutcome(
                    if (e.isNoAnswer() || e.isRouteMissing()) PeopleOutcome.RemoveFailed(trimmed, name)
                    else PeopleOutcome.RemoveRefused(trimmed, e.reasonId, e.detail),
                    v,
                )
                PlatformLogger.w(tag, "[removeContact] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != sessionEpoch) return@launch
                if (v == visit) _removal.value = ContactRemoval.NotKnown(trimmed)
                publishOutcome(PeopleOutcome.RemoveFailed(trimmed, name), v)
                refreshContacts(quiet = true)
                PlatformLogger.e(tag, "[removeContact] ${errorForLog(e)}")
            } finally {
                if (epoch == sessionEpoch) _removing.value = null
            }
        }
    }

    /** Acknowledge a removal outcome. Dismissing the still-active block changes no grant. */
    fun clearRemoval() {
        _removal.value = null
    }

    /** Acknowledge the one-shot [justAdded] after the screen has acted on it. */
    fun consumeJustAdded() {
        _justAdded.value = null
        _addOutcome.value = null
    }

    // ── Share my contact code ────────────────────────────────────────────────

    /** Open the card and ask for the code, unless it is already open. */
    fun openContactCode() {
        if (_contactCode.value == ContactCodeState.Closed) loadContactCode()
    }

    fun closeContactCode() {
        codeRequest += 1
        _contactCode.value = ContactCodeState.Closed
        _contactCodeRefusal.value = null
        // An announce that is still out is not sent again by an opening that forgot it.
        if (_makeReachable.value != MakeReachableState.Busy) _makeReachable.value = MakeReachableState.Idle
    }

    /** Choose all / a list / no devices. Each choice is a new code, read back from the node. */
    fun setContactCodeNodes(mode: ContactCodeNodes) {
        _contactCodeNodes.value = mode
        _contactCodeRefusal.value = null
        loadContactCode()
    }

    /**
     * Tick or untick one device, never past [CONTACT_CODE_MAX_NODES]. Touching a
     * device IS choosing devices: from "all" or "none" the ticks start from what
     * that choice meant, the choice becomes the list, and the code is re-read.
     */
    fun toggleContactCodeNode(nodeKeyId: String) {
        val offered = (_contactCode.value as? ContactCodeState.Ready)
            ?.code?.availableNodes?.map { it.nodeKeyId }.orEmpty()
        val now = when (_contactCodeNodes.value) {
            ContactCodeNodes.ALL -> offered.take(CONTACT_CODE_MAX_NODES).toSet()
            ContactCodeNodes.NONE -> emptySet()
            ContactCodeNodes.LIST -> _contactCodeTicked.value
        }
        _contactCodeTicked.value = when {
            nodeKeyId in now -> now - nodeKeyId
            now.size >= CONTACT_CODE_MAX_NODES -> return
            else -> now + nodeKeyId
        }
        _contactCodeNodes.value = ContactCodeNodes.LIST
        _contactCodeRefusal.value = null
        loadContactCode()
    }

    /** Ask the node for the code the current picker choice describes. */
    fun loadContactCode() {
        val epoch = sessionEpoch
        val request = ++codeRequest
        val url = nodeUrl()
        val mode = _contactCodeNodes.value
        val query = contactCodeNodesQuery(mode, _contactCodeTicked.value)
        _contactCode.value = ContactCodeState.Loading
        viewModelScope.launch {
            try {
                val code = api.contactCode(url, query)
                if (isCurrent(epoch, request)) publishContactCode(code)
            } catch (e: NodeRefusal) {
                if (!isCurrent(epoch, request)) return@launch
                when {
                    e.reasonId == NODE_NOT_ANNOUNCED -> recoverFromStalePicker(e, url, mode, epoch, request)
                    else -> {
                        _contactCode.value = codeNotRead(e)
                        PlatformLogger.w(
                            tag,
                            "[contactCode] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}",
                        )
                    }
                }
            } catch (e: Exception) {
                if (!isCurrent(epoch, request)) return@launch
                _contactCode.value = ContactCodeState.Failed
                PlatformLogger.e(tag, "[contactCode] ${errorForLog(e)}")
            }
        }
    }

    private fun isCurrent(epoch: Long, request: Long) = epoch == sessionEpoch && request == codeRequest

    /** A no has an id. Without one (a bare 404 too: every node serves this route) the read failed. */
    private fun codeNotRead(e: Exception): ContactCodeState =
        (e as? NodeRefusal)?.reasonId?.let { ContactCodeState.Refused(it) } ?: ContactCodeState.Failed

    /**
     * `self.node_not_announced`: a ticked device is no longer announced. The
     * picker never offers a private device, so its list went stale. Re-read
     * what may be offered, drop what went private, show the code for what is
     * left, and keep the refusal on screen so the change is said.
     */
    private suspend fun recoverFromStalePicker(
        refusal: NodeRefusal,
        url: String,
        mode: ContactCodeNodes,
        epoch: Long,
        request: Long,
    ) {
        PlatformLogger.w(tag, "[contactCode] ${refusal.reasonId}: a ticked device is not announced; reloading the list")
        _contactCodeRefusal.value = refusal
        try {
            val fresh = api.contactCode(url, null)
            if (!isCurrent(epoch, request)) return
            val offered = fresh.availableNodes.map { it.nodeKeyId }.toSet()
            _contactCodeTicked.value = _contactCodeTicked.value intersect offered
            val code = if (mode == ContactCodeNodes.LIST) {
                api.contactCode(url, contactCodeNodesQuery(mode, _contactCodeTicked.value))
            } else {
                fresh
            }
            if (!isCurrent(epoch, request)) return
            publishContactCode(code)
        } catch (e: Exception) {
            if (!isCurrent(epoch, request)) return
            _contactCode.value = codeNotRead(e)
            PlatformLogger.w(tag, "[contactCode] the list was not read again: ${errorForLog(e)}")
        }
    }

    private fun publishContactCode(code: ContactCodeResponse) {
        code.availableNodes.forEach { n -> ai.ciris.mobile.shared.ceg.DeviceNames.learn(n.nodeKeyId, n.label) }
        val offered = code.availableNodes.map { it.nodeKeyId }
        _contactCodeTicked.value = if (!tickedSeeded && offered.isNotEmpty()) {
            tickedSeeded = true
            offered.take(CONTACT_CODE_MAX_NODES).toSet()
        } else {
            _contactCodeTicked.value intersect offered.toSet()
        }
        // THE HONESTY RULE (CSD-092 `empty`). No announced device means every
        // code the node can mint names no device and resolves through a
        // directory that does not list this person: it reaches no one. The
        // node would mint it; the card does not hand it out.
        _contactCode.value = if (offered.isEmpty()) {
            ContactCodeState.Unreachable
        } else {
            ContactCodeState.Ready(code)
        }
        PlatformLogger.i(
            tag,
            "[contactCode] available=${offered.size} included=${code.includedNodes.size} shown=${offered.isNotEmpty()}",
        )
    }

    /**
     * Make THIS device reachable (`POST /v1/federation/announce`), the way out
     * of [ContactCodeState.Unreachable]. Called by the confirm's yes and by
     * nothing else (CIRISClient#682): the owner's binding of this device is
     * stated to the whole federation. A no and no answer are told apart, and
     * after no answer the node is asked what it holds; nothing is sent again.
     */
    fun makeThisDeviceReachable() {
        if (_makeReachable.value == MakeReachableState.Busy) return
        val epoch = sessionEpoch
        val url = nodeUrl()
        _makeReachable.value = MakeReachableState.Busy
        viewModelScope.launch {
            val ended = try {
                MakeReachableState.Done(nextStartAnnounced = api.announceThisDevice(url).nextStartAnnounced == true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val refusal = (e as? NodeRefusal)?.takeUnless { it.isNoAnswer() }
                PlatformLogger.w(tag, "[announce] reason_id=${refusal?.reasonId ?: "<none>"} status=${refusal?.statusCode} ${e::class.simpleName}")
                if (refusal != null) MakeReachableState.Refused(refusal.reasonId) else MakeReachableState.NotKnown()
            }
            if (epoch != sessionEpoch) return@launch
            if (_contactCode.value == ContactCodeState.Closed) {
                // Closed while the answer was out: it stays closed, and the next opening asks afresh.
                _makeReachable.value = MakeReachableState.Idle
                return@launch
            }
            _makeReachable.value = ended
            when (ended) {
                is MakeReachableState.Done -> loadContactCode()
                is MakeReachableState.NotKnown -> {
                    val listed = try {
                        api.thisDeviceIsAnnounced(url)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    // Only on the announce it is about: the card may have closed, or the person pressed again.
                    _makeReachable.update { if (it === ended) MakeReachableState.NotKnown(listed) else it }
                }
                else -> Unit
            }
        }
    }

    /** Acknowledge an add refusal after the user sees it. */
    fun clearAddError() {
        _addRefusalReasonId.value = null
        _addError.value = null
        _addNotKnown.value = false
    }

    /**
     * Let go of whatever the last add said: added, already, waiting, refused, or
     * not known (CSD-005 `add_dismiss`, and the add field's `on_change`). Called
     * when the person closes the line, edits the code, or leaves the screen: the
     * line is about the code that was sent, and it does not outlive the screen.
     * A held code stays a row; only the card's line goes.
     */
    fun clearAddOutcome() {
        clearAddError()
        _justAdded.value = null
        _addOutcome.value = null
    }

    // ─── Internals ────────────────────────────────────────────────────────────

    private fun applySearch() {
        val q = _searchQuery.value.trim().lowercase()
        _peers.value = if (q.isEmpty()) {
            _allPeers.value
        } else {
            _allPeers.value.filter { peer ->
                peer.keyId.lowercase().contains(q) ||
                    (peer.aliasOverride?.lowercase()?.contains(q) == true) ||
                    (peer.notes?.lowercase()?.contains(q) == true) ||
                    peer.shownTrust.wire.contains(q) ||
                    peer.pubkeyEd25519Base64.lowercase().contains(q)
            }
        }
        _contacts.value = if (q.isEmpty()) {
            _allContacts.value
        } else {
            _allContacts.value.filter { c ->
                c.keyId.lowercase().contains(q) ||
                    (c.aliasOverride?.lowercase()?.contains(q) == true) ||
                    (c.notes?.lowercase()?.contains(q) == true) ||
                    (c.trust?.wire?.contains(q) == true) ||
                    (c.pubkeyEd25519Base64?.lowercase()?.contains(q) == true)
            }
        }
        _pendingContacts.value = if (q.isEmpty()) {
            _allPending.value
        } else {
            _allPending.value.filter { p ->
                p.keyId.lowercase().contains(q) || (p.fedId?.lowercase()?.contains(q) == true)
            }
        }
        PlatformLogger.d(
            tag,
            "applySearch q=${q.length} characters → ${_peers.value.size}/${_allPeers.value.size} peers, " +
                "${_contacts.value.size}/${_allContacts.value.size} contacts",
        )
    }

    companion object {
        /** A device named for a contact code is not announced (CC 2.6.8 constraint 2). */
        const val NODE_NOT_ANNOUNCED = "self.node_not_announced"

        /** The pending re-POST loop: first wait, the cap each wait doubles up to, and how many asks before it stops. */
        const val PENDING_BACKOFF_BASE_MS = 2_000L
        const val PENDING_BACKOFF_CAP_MS = 60_000L
        const val PENDING_MAX_ATTEMPTS = 20

        /**
         * The wait before the next ask, given how many have been made: 2 s,
         * 4 s, 8 s, 16 s, 32 s, then 60 s. Twenty asks is ~15 minutes — long
         * enough for a key body to cross the mesh (the node's own pass runs
         * every 10 s for 24 h), short enough that a code the mesh will never
         * answer does not ask forever.
         */
        fun pendingRetryDelayMs(attemptsSoFar: Int): Long {
            val step = (attemptsSoFar - 1).coerceIn(0, 30)
            return (PENDING_BACKOFF_BASE_MS shl step).coerceAtMost(PENDING_BACKOFF_CAP_MS)
        }

        /**
         * Canonical peers first; within each group sort trusted > unknown >
         * untrusted > blocked, then most-recently-seen first.
         */
        private fun trustPriority(peer: LocalPeerState): Int = when (peer.shownTrust) {
            ai.ciris.mobile.shared.models.federation.PeerTrustState.TRUSTED -> 0
            ai.ciris.mobile.shared.models.federation.PeerTrustState.UNKNOWN -> 1
            ai.ciris.mobile.shared.models.federation.PeerTrustState.UNTRUSTED -> 2
            ai.ciris.mobile.shared.models.federation.PeerTrustState.BLOCKED -> 3
        }

        fun sortedPeers(peers: List<LocalPeerState>): List<LocalPeerState> =
            peers.sortedWith(
                compareByDescending<LocalPeerState> { it.canonical }
                    .thenBy { trustPriority(it) }
                    .thenByDescending { it.lastSeen?.toEpochMilliseconds() ?: 0L },
            )

        /**
         * Open conversations first (a started chat is the thing the user came
         * for), then most-recently-seen, then by key_id so the order is stable
         * across refreshes when nothing else separates two rows.
         */
        fun sortedContacts(contacts: List<Contact>): List<Contact> =
            contacts.sortedWith(
                compareByDescending<Contact> { it.chatStarted == true }
                    .thenByDescending { it.lastSeen?.toEpochMilliseconds() ?: 0L }
                    .thenBy { it.keyId },
            )
    }

    /**
     * Clear every piece of session-owned state (logout).
     *
     * This ViewModel is CIRISApp-scoped and survives the login session — the
     * same shape as the approvals ViewModel's leak: after owner A logs out,
     * A's contact list stayed visible to the next signer-in until (unless) a
     * new fetch succeeded; for an observer, the owner-gated list stayed
     * exposed indefinitely.
     */
    fun clearSessionState() {
        sessionEpoch += 1
        polling?.cancel()
        _rename.value = null
        ai.ciris.mobile.shared.ceg.PersonNames.forgetRoomMembers()
        listNodeUrl = null
        requestedNodeUrl = null
        _allContacts.value = emptyList()
        _endedContacts.value = emptySet()
        _contacts.value = emptyList()
        _contactsLoaded.value = false
        _listRead.value = ContactsRead.NotAsked
        _contactsLoading.value = false
        _chatIneligible.value = emptySet()
        _pairInvites.value = emptyMap()
        _declining.value = null
        _declineRefusal.value = null
        _allPeers.value = emptyList()
        _peers.value = emptyList()
        _searchQuery.value = ""
        _selectedPeer.value = null
        _addBusy.value = false
        _addRefusalReasonId.value = null
        _addError.value = null
        _addNotKnown.value = false
        _justAdded.value = null
        _addOutcome.value = null
        dropPending()
        dropContactCode()
        _removing.value = null
        _removal.value = null
        _outcome.value = PeopleOutcome.None
        groupsWanted = false
        dropGroups()
    }
}

/**
 * What a removal DID — never what was asked for.
 *
 * CC 1.5 has a flip side: a UI must not claim a withdrawal that did not happen.
 * Grants this node wrote before the person re-signed them are not the person's
 * to withdraw, stay live, and come back as `remaining_grants`; while any stand
 * the person is still a contact and the answer is [StillActive], never [Removed].
 */
/** What the node said to `GET /v1/contacts`. Exactly one at a time (CSD-005 §2.1). */
sealed interface ContactsRead {
    /** Not asked yet, or the list was dropped because the node changed. */
    data object NotAsked : ContactsRead

    /** The node answered with a list, which may be empty. */
    data object Answered : ContactsRead

    /** The node answered no, with a reason id. */
    data class Refused(val refusal: NodeRefusal) : ContactsRead

    /** Nothing readable arrived: no answer, a 5xx, or a status with no reason id (a bare 404 included). */
    data class Failed(val detail: String?) : ContactsRead
}

sealed interface ContactRemoval {
    val keyId: String

    /** Every grant withdrawn, and the node no longer calls them a contact. */
    data class Removed(override val keyId: String, val withdrawn: Int) : ContactRemoval

    /** Some or none withdrawn; these grants are still active, because the node wrote them. */
    data class StillActive(
        override val keyId: String,
        val withdrawn: Int,
        val remainingGrants: List<String>,
    ) : ContactRemoval

    /** The node refused; nothing about the grants changed. */
    data class Refused(override val keyId: String, val reasonId: String?, val detail: String?) : ContactRemoval

    /**
     * From 0.6: the node deleted its own records of this contact. [everywhere] null: nothing was signed and nothing was
     * sent to them. True: the contact ended on all this person's devices. False: it stayed on this device only.
     */
    data class RemovedFromList(override val keyId: String, val nodes: Int, val everywhere: Boolean? = null) : ContactRemoval

    /** No answer (no response, a timeout, a 5xx or a 404 with no id): it is not known whether they were removed. */
    data class NotKnown(override val keyId: String) : ContactRemoval
}

/** What a removal that took the contact off a list says, by how far the node says it reached. */
fun ContactRemoval.RemovedFromList.wordsKey(): String = when (everywhere) {
    true -> "mobile.contacts_removed_everywhere"
    false -> "mobile.contacts_removed_here_only"
    null -> "mobile.contacts_removed_local"
}

/**
 * No answer: no response at all (status 0), or a 5xx that carries no `reason_id`.
 * A refusal with an id is an answer and stays a refusal. A write that got no
 * answer may still have been recorded, so the caller says "not known" and re-reads.
 */
fun NodeRefusal.isNoAnswer(): Boolean = reasonId == null && (statusCode == 0 || statusCode >= 500)

/** What a list that got no readable answer says. An exception's own text is for the log, never for the person. */
internal const val READ_FAILED: String = "mobile.state_read_failed"

/**
 * The listed contact that IS the person [keyId] / [fedId] name, matched on the person key whichever member
 * carries it (`key_id`, `fed_id` or `identity`: a 0.6.7 row may list the node under `key_id` and the person
 * under `fed_id`). Null when neither is given or nobody matches (CIRISClient#406).
 */
fun contactForPerson(listed: List<Contact>, keyId: String?, fedId: String?): Contact? {
    val ids = listOfNotNull(keyId, fedId).filter { it.isNotBlank() }.toSet()
    if (ids.isEmpty()) return null
    return listed.firstOrNull { c -> listOfNotNull(c.keyId, c.fedId, c.identity).any { it in ids } }
}

/**
 * The one reading of a removal response: `complete`, or it is not removed.
 *
 * On edition 2, or when the answer names `removed` nodes, the node only deleted
 * its local records: the reading is [ContactRemoval.RemovedFromList], never
 * "consent withdrawn", whatever the other members default to.
 */
fun contactRemovalOf(resp: RemoveContactResponse, edition: NodeEdition = NodeEdition.UNKNOWN): ContactRemoval =
    if (edition == NodeEdition.EDITION_2 || resp.removedLocally) {
        // "Everywhere" with nobody who signed is a row that names no person: there was no contact to end anywhere else.
        val everywhere = resp.withdrawnEverywhere.takeIf { it != true || resp.withdrawalSignedBy.isNotEmpty() }
        ContactRemoval.RemovedFromList(resp.keyId, resp.removed?.size ?: 0, everywhere)
    } else if (resp.complete) {
        ContactRemoval.Removed(resp.keyId, resp.withdrawn.size)
    } else {
        ContactRemoval.StillActive(resp.keyId, resp.withdrawn.size, resp.remainingGrants)
    }

// ── People under the destinations shell (CSD-005 §2, §2.1; CIRISClient#383) ──────────────────────────────────────

/** What the node said to the Groups section's read, `GET /v1/communities` (CSD-005 `groups`). Exactly one at a time. */
sealed interface GroupsRead {
    data object NotAsked : GroupsRead
    data object Loading : GroupsRead

    /** The node answered with its rooms; [groups] is the ones People lists ([peopleGroups]), which may be none. */
    data class Listed(val groups: List<ai.ciris.mobile.shared.models.federation.CommunityRoom>) : GroupsRead

    /** The node answered no, with a reason id. */
    data class Refused(val refusal: NodeRefusal) : GroupsRead

    /** Nothing readable arrived: no answer, a 5xx, or a status with no reason id (a bare 404 included). */
    data class Failed(val detail: String?) : GroupsRead
}

/** What the notes read said about which rooms are the notes room (CSD-005 `notes`). */
sealed interface NotesRoomsRead {
    data object NotAsked : NotesRoomsRead
    data object Loading : NotesRoomsRead
    data class Answered(val rooms: Set<String>) : NotesRoomsRead
    data object Failed : NotesRoomsRead
}

/**
 * Which rooms are groups on People (CSD-005 §2, "Which rooms are groups"): every room the node does not call a pair,
 * a room of two included, in the order of their names and one without a name last, across tiers: People spans circles. Each opens its own page (CSD-103).
 */
fun peopleGroups(
    rooms: List<ai.ciris.mobile.shared.models.federation.CommunityRoom>,
): List<ai.ciris.mobile.shared.models.federation.CommunityRoom> =
    rooms.filter { !it.isPair && !it.unfinishedChat && it.isNotesRoom != true }.sortedWith(compareBy({ groupName(it).isBlank() }, { groupName(it).lowercase() }, { it.communityId }))

/** A group's name as the node serves it: its `display_name` where the row has one, else its `name`. */
fun groupName(room: ai.ciris.mobile.shared.models.federation.CommunityRoom): String =
    room.servedName?.takeIf { it.isNotBlank() } ?: room.name

/**
 * The groups drawn as rows (CSD-005 `group_row`): every listed group but a room the notes ANSWER names. While the
 * notes read is out, or where it did not answer, the notes room cannot be told from a group of one and is drawn.
 */
fun groupRows(
    groups: List<ai.ciris.mobile.shared.models.federation.CommunityRoom>,
    notes: NotesRoomsRead,
): List<ai.ciris.mobile.shared.models.federation.CommunityRoom> =
    if (notes is NotesRoomsRead.Answered) groups.filter { it.communityId !in notes.rooms } else groups

/** The card's `result` values (CSD-005 `csd:inputs`), one per outcome a write can leave on the line. */
enum class PeopleResult {
    NONE, ADDED, DEVICE_CODE, ADD_REFUSED, ADD_FAILED, REMOVED, REMOVE_REFUSED, REMOVE_FAILED, DECLINE_REFUSED, DECLINE_FAILED
}

/**
 * What the one outcome line holds (CSD-005 `result`). Each value is one act's outcome, so the line is attributable
 * to one write; no answer (`*Failed`) is its own value and never a refusal.
 */
sealed interface PeopleOutcome {
    val result: PeopleResult

    data object None : PeopleOutcome { override val result = PeopleResult.NONE }

    /**
     * The add's `kind: user` answer, in one of its three wordings ([how]): added, already a contact, or accepted and
     * waiting for their key ([heldCode] is then the code the held row carries). [contact] is whom "Open chat" opens;
     * null while waiting, when there is no contact yet.
     */
    data class Added(val contact: Contact?, val how: AddContactOutcome, val heldCode: String? = null) : PeopleOutcome {
        override val result = PeopleResult.ADDED
    }

    /** The add's `kind: node` answer: a device's code, not a person's. */
    data object DeviceCode : PeopleOutcome { override val result = PeopleResult.DEVICE_CODE }

    data class AddRefused(val reasonId: String?, val detail: String?) : PeopleOutcome {
        override val result = PeopleResult.ADD_REFUSED
    }

    data object AddFailed : PeopleOutcome { override val result = PeopleResult.ADD_FAILED }

    /**
     * The removal's answer, as the node reported it (removed, removed from this device's list, or some grants still active).
     * [name] is what they were called while they were listed: the list read after it names them no more. [personId] is the
     * person's own ID, which an add takes: the way back. Null for a row that is a device, or that carries none.
     */
    data class Removed(val removal: ContactRemoval, val name: String? = null, val personId: String? = null) : PeopleOutcome {
        override val result = PeopleResult.REMOVED

        /** They are off the list, so adding them again is the way back. */
        val canAddAgain: Boolean get() = removal is ContactRemoval.Removed || removal is ContactRemoval.RemovedFromList
    }

    data class RemoveRefused(val keyId: String, val reasonId: String?, val detail: String?) : PeopleOutcome {
        override val result = PeopleResult.REMOVE_REFUSED
    }

    data class RemoveFailed(val keyId: String, val name: String? = null) : PeopleOutcome { override val result = PeopleResult.REMOVE_FAILED }

    data class DeclineRefused(val reasonId: String?, val detail: String?) : PeopleOutcome {
        override val result = PeopleResult.DECLINE_REFUSED
    }

    data object DeclineFailed : PeopleOutcome { override val result = PeopleResult.DECLINE_FAILED }
}
