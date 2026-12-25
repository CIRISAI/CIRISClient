package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.NotIn06
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.models.federation.CommunityChangeOutcome
import ai.ciris.mobile.shared.models.federation.CommunityPendingChange
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.sayWhichIsNotes
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.knownName
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.ui.screens.InviteSupport
import ai.ciris.mobile.shared.ui.screens.MEMBERSHIP_CONSENT_REQUIRED
import ai.ciris.mobile.shared.ui.screens.isInviteRouteMissing
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * **One tier's communities** — the rooms the owner is active in at
 * `community` (Neighbours) or `affiliations` (Communities and Businesses),
 * read from the NODE's `/v1/communities` (CSD-102, CSD-103).
 *
 * One instance per tier, app-scoped, shared by that circle's three cards: the
 * community itself (Rules), who is in it (People) and the rooms you talk in
 * (Chats). Shared because a change started in one is finished in another: an
 * add in People that the room's rule holds for more signatures is collected
 * and assembled from Rules, and the envelope is held HERE — the node keeps
 * nothing between `…/envelope` and `…/assemble`.
 *
 * # Four reads, never two
 *
 * A read that failed, a node without the route, a room you are not in, and a
 * tier with no rooms are four different facts. The list read is
 * [CommunityListRead]; the single room is [CommunityDetailRead], where
 * `community.not_found` is its own state because the node answers it for a
 * room that does not exist AND for one you are not in — deliberately the same
 * (`communities.rs::not_found`), so the screen says both, not either.
 */
/** The contacts read behind the add-member picker: four states, so a failed read is not an empty list. */
enum class InviteContactsRead { NOT_ASKED, LOADING, LOADED, FAILED }

class CommunitiesViewModel(
    apiClient: CIRISApiClient,
    /** `community` or `affiliations` — this instance's tier, fixed for its life. */
    val tier: String,
    /** The node these routes live on. Node-owned: never the agent's base URL (CIRISAgent#1213). */
    private val nodeUrl: () -> String = { CIRISApiClient.LOCAL_NODE_URL },
) : BaseFederationViewModel(apiClient) {

    override val tag: String = "CommunitiesVM[$tier]"

    /** Advanced by [clearSessionState]; every publish after an await re-checks it (ContactsViewModel's rule). */
    private var sessionEpoch: Long = 0L

    private val _rooms = MutableStateFlow<CommunityListRead>(CommunityListRead.NotAsked)
    /** Every room the node listed for the caller, BEFORE the tier filter; screens filter with [roomsFor]. */
    val rooms: StateFlow<CommunityListRead> = _rooms.asStateFlow()

    private val _contactsRead = MutableStateFlow(InviteContactsRead.NOT_ASKED)
    /** Where the contacts read stands, so the add card says why it lists nobody (CSD-102 section 3). */
    val contactsRead: StateFlow<InviteContactsRead> = _contactsRead.asStateFlow()

    private val _contacts = MutableStateFlow<List<Contact>>(emptyList())
    /** Best effort, for names and the add-member picker. A failure here hides nothing the node said. */
    val contacts: StateFlow<List<Contact>> = _contacts.asStateFlow()

    private val _selected = MutableStateFlow<String?>(null)
    val selected: StateFlow<String?> = _selected.asStateFlow()

    private val _detail = MutableStateFlow<CommunityDetailRead>(CommunityDetailRead.NotAsked)
    val detail: StateFlow<CommunityDetailRead> = _detail.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _peopleLimit = MutableStateFlow<Int?>(null)
    /**
     * The room size this node enforces, learned from its refusal
     * (`community.two_people_only`, CIRISServer 0.5.246). Null until the node has
     * said so, and a room that carries its own `max_people` does not need it.
     */
    val peopleLimit: StateFlow<Int?> = _peopleLimit.asStateFlow()

    /**
     * The group the last act was done to; null when it founded one. What an act came to is said on that group's page and on
     * the lists, never on another group's page, which can be open by the time the node answers.
     */
    private val _outcomeOf = MutableStateFlow<String?>(null)
    val outcomeOf: StateFlow<String?> = _outcomeOf.asStateFlow()

    private val _refusal = MutableStateFlow<CommunityActRefusal?>(null)
    /** The last act the node refused, with its id — never folded into the list's error. */
    val refusal: StateFlow<CommunityActRefusal?> = _refusal.asStateFlow()

    private val _applied = MutableStateFlow<String?>(null)
    /** The op name of the last change the node applied (`add`, `remove`, `role`, `leave`, `dissolve`), one-shot. */
    val applied: StateFlow<String?> = _applied.asStateFlow()

    private val _pending = MutableStateFlow<Map<String, CommunityPendingChange>>(emptyMap())
    /** Community id → the change its rule is holding for signatures. Lives only here. */
    val pending: StateFlow<Map<String, CommunityPendingChange>> = _pending.asStateFlow()

    private val _cosignature = MutableStateFlow<String?>(null)
    /** The signature this node's owner just made over someone else's envelope, as JSON to send back. */
    val cosignature: StateFlow<String?> = _cosignature.asStateFlow()

    private val _invites = MutableStateFlow<Map<String, GroupInvitesRead>>(emptyMap())
    /** Community id → its invitations (CSD-106), read per room section on the roster. */
    val invites: StateFlow<Map<String, GroupInvitesRead>> = _invites.asStateFlow()

    private val _inviteSupport = MutableStateFlow(InviteSupport.UNKNOWN)
    /** Whether adding someone is inviting them on this node — answered by the invites route (CSD-106). */
    val inviteSupport: StateFlow<InviteSupport> = _inviteSupport.asStateFlow()

    private val _edition = MutableStateFlow(ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN)
    /**
     * Which mesh the node is on (`GET /v1/federation/conformance` -> `edition`), read on refresh.
     * UNKNOWN until answered; a screen that gates on it fails closed.
     */
    val edition: StateFlow<ai.ciris.mobile.shared.models.capability.NodeEdition> = _edition.asStateFlow()

    private val _notIn06 = MutableStateFlow<Set<String>>(emptySet())
    /**
     * The named 0.6 "not in this node" ids the node has answered (see [NotIn06]). A door whose id is here is
     * not drawn again, whatever the edition read said.
     */
    val notIn06: StateFlow<Set<String>> = _notIn06.asStateFlow()

    /** Tests only: set the edition the node reported. */
    internal fun editionForTests(e: ai.ciris.mobile.shared.models.capability.NodeEdition) { _edition.value = e }

    private val _roomPending = MutableStateFlow<Map<String, RoomPendingRead>>(emptyMap())
    /**
     * Edition 2: room id → its held widenings and removals (`GET /v1/chat/{room}/pending`), the 0.6 queue
     * that `/v1/self/decisions` is on 0.5. Read beside the room's invitations.
     */
    val roomPending: StateFlow<Map<String, RoomPendingRead>> = _roomPending.asStateFlow()

    private val _myKeyId = MutableStateFlow<String?>(null)
    /**
     * The owner's person key (`GET /v1/setup/owned-nodes` → `owner`, the same
     * source the household roster uses), read once, and only when a room's
     * invitations arrive without the node's own `viewer_key_id` (0.5.218), or
     * don't arrive.
     * Null when unreadable: Withdraw then falls back to every pending row.
     */
    val myKeyId: StateFlow<String?> = _myKeyId.asStateFlow()

    private val _decisions = MutableStateFlow<Map<String, DecisionsRead>>(emptyMap())
    /**
     * Room id → what the signed-in person can decide in it, from the node's
     * queue (`/v1/self/decisions?circle=`), read beside the room's invitations.
     * Who may approve a seat and how many voices it needs come from here.
     */
    val decisions: StateFlow<Map<String, DecisionsRead>> = _decisions.asStateFlow()

    private val _inviteNotice = MutableStateFlow<String?>(null)
    /**
     * One-shot: [NOTICE_INVITED], [NOTICE_WITHDRAWN], [NOTICE_SEATED] or
     * [NOTICE_SEAT_AWAITING]. An invitation is never reported as an applied add,
     * and an approval that still needs other voices is never reported as a seat.
     */
    val inviteNotice: StateFlow<String?> = _inviteNotice.asStateFlow()

    private val _inviteCarryUntil = MutableStateFlow<String?>(null)
    /** When the node said it stops carrying the invitation just sent (`carry_expires_at`, else `expires_at`); null when it said nothing. */
    val inviteCarryUntil: StateFlow<String?> = _inviteCarryUntil.asStateFlow()

    // ── Reads ────────────────────────────────────────────────────────────────

    /** Bumped per read, so an answer to an older ask is dropped (CIRISClient#647). */
    private var roomsRequest = 0L
    private var contactsRequest = 0L
    private var newestRooms: kotlinx.coroutines.Job? = null

    /**
     * Read the rooms (and the edition and contacts) again. Returns the rooms read, so a page can wait for its own answer.
     * The rooms already read stay drawn until the new answer (CSD-102 §2.2, "A re-read in flight").
     */
    fun refresh(): kotlinx.coroutines.Job {
        val epoch = sessionEpoch
        val request = ++roomsRequest
        val roomsRead = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            if (_rooms.value !is CommunityListRead.Loaded) _rooms.value = CommunityListRead.Loading
            val next = try {
                CommunityListRead.Loaded(withoutOwnNotes(apiClient.listCommunities(nodeUrl()).communities))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                PlatformLogger.w(tag, "[listCommunities] ${errorForLog(e)}")
                CommunityListRead.Failed(classify(e))
            }
            if (epoch != sessionEpoch) return@launch
            // Asked again since: the newer read's answer is the list, and whoever waits for this one waits for that.
            if (request != roomsRequest) { newestRooms?.join(); return@launch }
            _rooms.value = next
        }
        newestRooms = roomsRead
        roomsRead.start()
        readEdition(epoch)
        loadContacts(epoch)
        return roomsRead
    }

    /**
     * The node lists the person's own notes as a room of one, and says so on the row from 0.7.9 on. Before, the notes' answer names it, and only that tells it from a
     * group nobody has joined yet, so it is asked where the list holds a room of one. Not answered, the room stays listed.
     */
    private suspend fun withoutOwnNotes(rooms: List<CommunityRoom>): List<CommunityRoom> {
        if (rooms.sayWhichIsNotes()) return rooms.filter { it.isNotesRoom != true }
        if (rooms.none { it.peopleCount == 1 }) return rooms
        val notes = try {
            apiClient.readNotes(nodeUrl()).selfRooms.toSet()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(tag, "[readNotes] the notes room isn't known: ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
            return rooms
        }
        return rooms.filter { it.communityId !in notes }
    }

    /** The node's edition, asked until it is known: it doesn't change while the app runs. */
    private fun readEdition(epoch: Long) {
        if (_edition.value == ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN) editionRead = viewModelScope.launch {
            val e = try { apiClient.getNodeCapabilities(nodeUrl()).edition } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN
            }
            // Two asks can be out at once: one that failed takes away nothing the other has learnt.
            if (epoch == sessionEpoch && e != ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN) _edition.value = e
        }
    }

    private var editionRead: kotlinx.coroutines.Job? = null

    /**
     * Until the edition is known, its read has failed, or a slow one has had its time. What stands under a group goes by
     * the edition: read before it, it was asked for a second time as soon as the edition came.
     */
    suspend fun awaitEdition() {
        if (_edition.value == ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN) kotlinx.coroutines.withTimeoutOrNull(EDITION_WAIT_MS) { editionRead?.join() }
    }

    /** Ask for the contacts again, from the add card's Try again. */
    fun retryContacts() = loadContacts(sessionEpoch)

    private fun loadContacts(epoch: Long) {
        val request = ++contactsRequest
        viewModelScope.launch {
            _contactsRead.value = InviteContactsRead.LOADING
            val list = try { apiClient.listContacts(nodeUrl()).contacts } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                PlatformLogger.i(tag, "[listContacts] names unavailable: ${errorForLog(e)}")
                null
            }
            if (epoch != sessionEpoch || request != contactsRequest) return@launch
            if (list == null) { _contactsRead.value = InviteContactsRead.FAILED; return@launch }
            _contacts.value = list
            _contactsRead.value = InviteContactsRead.LOADED
        }
    }

    /** Open one room: the single-room read carries the appointed moderators and the plane counts. */
    fun select(communityId: String) {
        if (_selected.value != communityId) clearCosignature()
        _selected.value = communityId
        loadDetail(communityId)
    }

    /** The group whose page is open (CSD-103), or null. */
    private var pageOf: String? = null

    /**
     * One group's page (CSD-103): the group by its own read, the contacts that name its people, and the edition its doors
     * go by. Its Refresh is the same ask, so what the page drew before goes until the node has answered. A page just
     * opened says nothing about an act done before: what the last one came to belongs to the visit it was done in.
     */
    fun openGroup(communityId: String) {
        if (pageOf != communityId) {
            forgetOutcome(communityId)
            pageOf = communityId
        }
        readEdition(sessionEpoch)
        loadContacts(sessionEpoch)
        select(communityId)
    }

    /** The page of [communityId] is left: nothing of it stays selected, or said, for the page that comes next. */
    fun closeGroup(communityId: String) {
        if (pageOf != communityId) return
        pageOf = null
        forgetOutcome(communityId)
        if (_selected.value == communityId) clearSelection()
    }

    /** What the last act came to goes, if it was this group's. An act still under way says its own when it is answered. */
    private fun forgetOutcome(communityId: String) {
        if (_outcomeOf.value == communityId) clearOutcome()
    }

    /**
     * While the open group answers that the person is still being seated (409 `community.seating`), ask the same read again
     * after the time the node gave. Its sentence stays drawn meanwhile. For the page to run while it is on screen.
     */
    suspend fun followSeating(communityId: String) {
        while (true) {
            var wait: Long? = detail.mapNotNull { seatingWaitMs(it) }.first()
            // From here on: how long the page has been open before says nothing about how fast the node answers.
            val pace = PollPace()
            while (wait != null) {
                pace.pause(wait)
                if (_selected.value == communityId) loadDetail(communityId, keep = true).join()
                wait = seatingWaitMs(detail.value)
            }
        }
    }

    fun clearSelection() {
        clearCosignature()
        _selected.value = null
        _detail.value = CommunityDetailRead.NotAsked
    }

    /** Bumped per read of one room, so an answer to an older ask is dropped. */
    private var detailRequest = 0L

    /** [keep]: what is drawn stays until the new answer, for the read after a write (CSD-102 §2.2) and while seating. */
    private fun loadDetail(communityId: String, keep: Boolean = false): kotlinx.coroutines.Job {
        val epoch = sessionEpoch
        val request = ++detailRequest
        return viewModelScope.launch {
            if (!keep || _detail.value is CommunityDetailRead.NotAsked) _detail.value = CommunityDetailRead.Loading
            val next = try {
                CommunityDetailRead.Loaded(apiClient.getCommunity(communityId, nodeUrl()))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                detailFailure(e)
            }
            if (epoch != sessionEpoch || request != detailRequest || _selected.value != communityId) return@launch
            _detail.value = next
        }
    }

    // ── Writes ───────────────────────────────────────────────────────────────

    /**
     * Found a room at this instance's tier. [protocol] is the room's rule; a
     * quorum's N is the founding roster (the caller plus [members]), which is
     * why the screen derives it rather than asking.
     */
    fun create(name: String, members: List<String>, protocol: String?) {
        act("create", null) {
            val room = apiClient.createCommunity(
                name.trim(), tier, members, protocol,
                nodeUrl = nodeUrl(),
            )
            _applied.value = "create"
            refresh()
            // The hub opens what was founded. A group's page that was opened meanwhile keeps its own group.
            if (pageOf == null) select(room.communityId)
        }
    }

    /**
     * The direct add a 0.5.216–0.5.217 node serves. A 202 `{state: "invited"}`
     * (0.5.218's alias) comes back as an invitation, and a 409
     * `membership.consent_required` (the interim build) re-reads the room's
     * invites route so the roster offers Invite if the node serves it.
     */
    fun addMember(communityId: String, keyId: String, role: String? = null) =
        governed("add", communityId) {
            try {
                apiClient.addCommunityMember(communityId, keyId.trim(), role, nodeUrl())
            } catch (e: NodeRefusal) {
                if (e.reasonId == MEMBERSHIP_CONSENT_REQUIRED) {
                    _inviteSupport.value = InviteSupport.UNKNOWN
                    loadInvites(communityId)
                }
                throw e
            }
        }

    /**
     * Read one room's invitations. Also the node's answer to whether it
     * carries invitations at all: a bare 404 is an older node, where the room
     * keeps today's direct add. What was read before goes at once: a row just answered or withdrawn never offers itself
     * again while the node is asked (CSD-106).
     */
    fun loadInvites(communityId: String): kotlinx.coroutines.Job {
        val epoch = sessionEpoch
        val request = (invitesRequest[communityId] ?: 0) + 1
        invitesRequest[communityId] = request
        return viewModelScope.launch {
            _invites.value = _invites.value + (communityId to GroupInvitesRead.Loading)
            val next = try {
                val list = apiClient.listCommunityInvites(communityId, nodeUrl())
                GroupInvitesRead.Loaded(list.invites, list.viewerKeyId)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                PlatformLogger.w(tag, "[listCommunityInvites] ${errorForLog(e)}")
                GroupInvitesRead.of(e)
            }
            // Whatever became of the invitations: the page can't tell the reader's own row without it.
            if ((next as? GroupInvitesRead.Loaded)?.viewerKeyId.isNullOrBlank() && _myKeyId.value == null) {
                val mine = ownerKey()
                if (epoch == sessionEpoch) _myKeyId.value = mine
            }
            if (epoch != sessionEpoch || request != invitesRequest[communityId]) return@launch
            _invites.value = _invites.value + (communityId to next)
            when (next) {
                is GroupInvitesRead.Loaded -> _inviteSupport.value = InviteSupport.INVITES
                GroupInvitesRead.NotOnThisNode -> _inviteSupport.value = InviteSupport.LEGACY
                else -> {}
            }
        }
    }

    /** The owner's person key, or null where the node doesn't say. */
    private suspend fun ownerKey(): String? = try {
        apiClient.getOwnedNodes(nodeUrl()).owner?.takeIf { it.isNotBlank() }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        PlatformLogger.w(tag, "[getOwnedNodes] the reader's own key isn't known: ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
        null
    }

    /** Bumped per read of a room's invitations, so an answer to an older ask is dropped. */
    private val invitesRequest = mutableMapOf<String, Int>()

    /**
     * Invite [keyId] into the room (0.5.218+). A bare 404 sends nothing in its
     * place — the direct add is a different act — and the roster switches to
     * offering it, saying why ([INVITES_NOT_ON_THIS_NODE]). The job returned ends when the node has answered, or has
     * not, so the page closes its add control then (CSD-103).
     */
    fun invite(communityId: String, keyId: String): kotlinx.coroutines.Job =
        act("invite", communityId) {
            val sent = try {
                apiClient.inviteCommunityMember(communityId, keyId.trim(), null, nodeUrl())
            } catch (e: NodeRefusal) {
                if (isNoAnswer(e)) loadInvites(communityId)
                if (!isInviteRouteMissing(e)) throw e
                _inviteSupport.value = InviteSupport.LEGACY
                _invites.value = _invites.value + (communityId to GroupInvitesRead.NotOnThisNode)
                throw NodeRefusal(INVITES_NOT_ON_THIS_NODE, e.detail, e.statusCode)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // No answer (a timeout, a dropped connection): the invitation may have gone out.
                loadInvites(communityId)
                throw e
            }
            _inviteSupport.value = InviteSupport.INVITES
            _inviteCarryUntil.value = sent.carryUntil
            _inviteNotice.value = NOTICE_INVITED
            loadInvites(communityId)
        }

    /** Bumped by every ask and when an approval is sent, so an answer to anything asked for earlier is dropped. */
    private val decisionsGeneration = mutableMapOf<String, Int>()

    /** Read the node's decision queue for one room. A failure is its own state, never "nothing to decide". */
    fun loadDecisions(communityId: String) {
        // Edition 1 reads the node's decision queue; edition 2 reads the room's own pending list; an
        // unread edition asks nothing (it fails closed).
        when (_edition.value) {
            ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2 -> { loadRoomPending(communityId); return }
            ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 -> {}
            else -> return
        }
        if (NotIn06.DECISIONS in _notIn06.value) return
        val epoch = sessionEpoch
        val generation = (decisionsGeneration[communityId] ?: 0) + 1
        decisionsGeneration[communityId] = generation
        viewModelScope.launch {
            // Asked again, the last answer goes at once: an Approve already given is never offered a second time (CSD-106).
            _decisions.value = _decisions.value + (communityId to DecisionsRead.Loading)
            val next = try {
                DecisionsRead.Loaded(apiClient.listMyDecisions(communityId, nodeUrl()).decisions)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(tag, "[listMyDecisions] ${errorForLog(e)}")
                NotIn06.idOf(e)?.let { _notIn06.value = _notIn06.value + it }
                DecisionsRead.of(e)
            }
            if (epoch != sessionEpoch) return@launch
            // An answer asked for before the person approved still says "can approve": drop it.
            if (generation != (decisionsGeneration[communityId] ?: 0)) return@launch
            _decisions.value = _decisions.value + (communityId to next)
        }
    }

    /** Bumped by every ask and when a voice is sent, so an answer to anything asked for earlier is dropped. */
    private val pendingGeneration = mutableMapOf<String, Int>()

    /**
     * Edition 2: read one room's held widenings and removals. A failure is its own state, never "nothing waiting". What was
     * read before goes at once, as with the invitations: nobody is asked twice for a voice already given (CSD-106).
     */
    fun loadRoomPending(communityId: String): kotlinx.coroutines.Job {
        val epoch = sessionEpoch
        val generation = (pendingGeneration[communityId] ?: 0) + 1
        pendingGeneration[communityId] = generation
        return viewModelScope.launch {
            _roomPending.value = _roomPending.value + (communityId to RoomPendingRead.Loading)
            val next = try {
                RoomPendingRead.Loaded(apiClient.listRoomPending(communityId, nodeUrl()).pending)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(tag, "[listRoomPending] ${errorForLog(e)}")
                RoomPendingRead.of(e)
            }
            if (epoch != sessionEpoch) return@launch
            if (generation != (pendingGeneration[communityId] ?: 0)) return@launch
            _roomPending.value = _roomPending.value + (communityId to next)
            // A change the node holds itself waits only as long as the room's own list says so: made, or taken back, it goes.
            // The list keeps naming a removal whose person has left by themselves since, and it names other people's too.
            val held = _pending.value[communityId]
            if (held != null && !heldHere(held) && next is RoomPendingRead.Loaded) {
                val here = (_detail.value as? CommunityDetailRead.Loaded)?.room?.takeIf { it.communityId == communityId }?.members?.map { it.keyId }
                if (next.removals.none { it.voiced && (here == null || it.member in here) }) _pending.value = _pending.value - communityId
            }
        }
    }

    /**
     * Edition 2: add this person's voice to a held widening ([row] is the pending row's id). The node
     * signs it; `concluded` true means the person is seated. From the press on, what the list said
     * before is stale whatever the answer: it is drawn as unread until it is read again.
     */
    fun voiceRoomPending(communityId: String, row: String) {
        if (_edition.value != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) {
            PlatformLogger.w(tag, "[voiceRoomPending] not edition 2; nothing sent")
            return
        }
        act("approve_seat", communityId) {
            pendingGeneration[communityId] = (pendingGeneration[communityId] ?: 0) + 1
            _roomPending.value = _roomPending.value + (communityId to RoomPendingRead.Loading)
            try {
                val out = apiClient.voiceRoomPending(communityId, row, nodeUrl())
                if (out.concluded) {
                    _inviteNotice.value = NOTICE_SEATED
                    if (_selected.value == communityId) loadDetail(communityId, keep = true)
                    refresh()
                } else {
                    _inviteNotice.value = NOTICE_SEAT_AWAITING
                }
            } finally {
                loadRoomPending(communityId)
            }
        }
    }

    /**
     * Approve seating the person a seat decision names. The node signs this
     * person's voice (a cosignature held in the mesh when the rule needs more
     * than one) and seats ONLY that person once the rule is met. 200 `applied`
     * is a seat; 202 `awaiting_members` is a recorded answer, not a seat.
     */
    fun approveSeat(communityId: String, decisionId: String) {
        // Edition 2 has no decision queue: the same approval is a voice on the room's pending row.
        if (_edition.value == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) { voiceRoomPending(communityId, decisionId); return }
        if (_edition.value != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 || NotIn06.DECISIONS in _notIn06.value) return
        act("approve_seat", communityId) {
            // From the press on, what the queue said before is stale whatever the POST's
            // outcome (a timeout may still have recorded the voice): draw it as unread (no
            // Approve), drop any read in flight, and re-read when the call is over.
            decisionsGeneration[communityId] = (decisionsGeneration[communityId] ?: 0) + 1
            _decisions.value = _decisions.value + (communityId to DecisionsRead.Loading)
            try {
                val out = apiClient.answerDecision(decisionId, approve = true, nodeUrl = nodeUrl())
                if (out.applied) {
                    _inviteNotice.value = NOTICE_SEATED
                    if (_selected.value == communityId) loadDetail(communityId, keep = true)
                    refresh()
                } else {
                    _inviteNotice.value = NOTICE_SEAT_AWAITING
                }
            } finally {
                loadInvites(communityId)
                loadDecisions(communityId)
            }
        }
    }

    /** Withdraw an invitation nobody has answered. The node refuses anyone but its proposer. */
    fun withdrawInvite(communityId: String, proposalId: String) {
        // 0.6.0 has no withdraw verb; nothing is sent there, or once the node has said so.
        if (_edition.value != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 || NotIn06.INVITE_WITHDRAW in _notIn06.value) {
            PlatformLogger.w(tag, "[withdraw] not served on this node; nothing sent")
            return
        }
        act("withdraw", communityId) {
            try {
                apiClient.withdrawCommunityInvite(communityId, proposalId, nodeUrl())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // re-read the invitations after a withdraw that got no answer
                if (isNoAnswer(e)) loadInvites(communityId)
                throw e
            }
            _inviteNotice.value = NOTICE_WITHDRAWN
            loadInvites(communityId)
        }
    }

    fun removeMember(communityId: String, keyId: String) =
        governed("remove", communityId) {
            apiClient.removeCommunityMember(communityId, keyId, nodeUrl()).also {
                // Edition 2: the room's pending list is what says a removal is held, and on whose voices
                // (CSD-103 `member_removal`), so it is read again after every answer to Remove.
                if (_edition.value == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) loadRoomPending(communityId)
            }
        }

    fun changeRole(communityId: String, keyId: String, role: String) {
        if (!governedServed("role", communityId)) return
        governed("role", communityId) { apiClient.changeCommunityRole(communityId, keyId, role.trim(), nodeUrl()) }
    }

    fun dissolve(communityId: String) {
        if (!governedServed("dissolve", communityId)) return
        governed("dissolve", communityId) { apiClient.dissolveCommunity(communityId, nodeUrl()) }
    }

    /**
     * Role change, dissolve and the co-signing of a held change are not in 0.6.0 (they answer 501
     * `community.changes_not_in_0_6`). They are sent on edition 1 only; on edition 2 the act says so and
     * sends nothing, and an unread edition asks nothing.
     */
    private fun governedServed(op: String, communityId: String): Boolean {
        if (governanceServed(_edition.value, _notIn06.value)) return true
        if (_edition.value == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2 || NotIn06.COMMUNITY_CHANGES in _notIn06.value) {
            startOutcome(communityId)
            _refusal.value = CommunityActRefusal(op, NotIn06.COMMUNITY_CHANGES, null, 501, answered = true)
        }
        PlatformLogger.w(tag, "[$op] not served on this node; nothing sent")
        return false
    }

    /** Leave: always your own act, never held for a quorum. */
    fun leave(communityId: String) {
        act("leave", communityId) {
            val left = apiClient.leaveCommunity(communityId, nodeUrl())
            _applied.value = when {
                left.state == OWN_NOTES -> OWN_NOTES
                left.everywhere -> "leave"
                else -> LEFT_HERE
            }
            _pending.value = _pending.value - communityId
            afterLeaving(communityId)
            refresh()
        }
    }

    /**
     * The person is out of the group, or it is dissolved: its own page asks once more and says so in the node's words
     * (CSD-103 `gone`); the hub's open card closes. Another group's page, open by the time the node answers, stays.
     */
    private fun afterLeaving(communityId: String) {
        if (pageOf == communityId) loadDetail(communityId) else if (_selected.value == communityId) clearSelection()
    }

    /**
     * Sign a change another member built. [envelopeText] is what they sent: the
     * pending body or the bare envelope. The result is a signature to send BACK
     * to them — this node applies nothing.
     */
    fun cosign(communityId: String, envelopeText: String) {
        if (!governedServed("cosign", communityId)) return
        val envelope = parseEnvelope(envelopeText)
        if (envelope == null) {
            startOutcome(communityId)
            _refusal.value = CommunityActRefusal("cosign", MALFORMED_PASTE, null)
            return
        }
        act("cosign", communityId) {
            val sig = apiClient.cosignCommunityChange(communityId, envelope, nodeUrl())
            // It answers what was pasted on this group's card, and is drawn there alone.
            if (_selected.value == communityId) _cosignature.value = sigJson.encodeToString(JsonElement.serializer(), sig.signature)
        }
    }

    /** Add a co-signature someone sent back to the change pending on [communityId]. */
    fun addSignature(communityId: String, signatureText: String): Boolean {
        val p = _pending.value[communityId] ?: return false
        val sig = parseSignature(signatureText)
        if (sig == null) {
            startOutcome(communityId)
            _refusal.value = CommunityActRefusal("assemble", MALFORMED_PASTE, null)
            return false
        }
        if (sig in p.signatures) return true
        _pending.value = _pending.value + (communityId to p.copy(signatures = p.signatures + sig))
        return true
    }

    fun assemble(communityId: String) {
        if (!governedServed("assemble", communityId)) return
        val p = _pending.value[communityId] ?: return
        // A 0.6 node holds the removal itself; there is no envelope to assemble.
        val envelope = p.changeEnvelope ?: return
        governed("assemble", communityId) {
            apiClient.assembleCommunityChange(communityId, envelope, p.signatures, nodeUrl())
        }
    }

    fun discardPending(communityId: String) {
        _pending.value = _pending.value - communityId
    }

    /**
     * ONE OUTCOME IS SAID AT A TIME (CSD-102 and CSD-103 `result`): whatever the last act came to is no longer said. One
     * that is still under way keeps its group ([outcomeOf]) and says its own when the node answers.
     */
    fun clearOutcome() {
        _refusal.value = null
        _applied.value = null
        _inviteNotice.value = null
        _inviteCarryUntil.value = null
    }

    /** The next act starts, done to the group [of]: what the last one came to goes, whichever line said it. */
    private fun startOutcome(of: String?) {
        clearOutcome()
        _outcomeOf.value = of
    }

    fun clearCosignature() { _cosignature.value = null }

    private fun governed(op: String, communityId: String, call: suspend () -> CommunityChangeOutcome) {
        act(op, communityId) {
            when (val out = call()) {
                is CommunityChangeOutcome.Applied -> {
                    _pending.value = _pending.value - communityId
                    _applied.value = out.result.op.ifBlank { op }
                    if (out.result.op == "dissolve") afterLeaving(communityId) else if (_selected.value == communityId) loadDetail(communityId, keep = true)
                    refresh()
                }
                is CommunityChangeOutcome.Pending -> {
                    // Keep the signatures already collected: the node returns
                    // exactly what it was given, so this is a no-op for assemble
                    // and the caller's own share for a direct write.
                    _pending.value = _pending.value + (communityId to out.change)
                    PlatformLogger.i(tag, "[$op] held: ${out.change.valid} of ${out.change.required} under ${out.change.consensusProtocol}")
                }
                is CommunityChangeOutcome.Invited -> {
                    // 0.5.218's `…/members` alias invited them: nobody joined.
                    _inviteSupport.value = InviteSupport.INVITES
                    _inviteNotice.value = NOTICE_INVITED
                    loadInvites(communityId)
                }
            }
        }
    }

    /** [communityId]: the group the act is done to ([outcomeOf]). */
    private fun act(op: String, communityId: String?, block: suspend () -> Unit): kotlinx.coroutines.Job {
        val epoch = sessionEpoch
        return viewModelScope.launch {
            _busy.value = true
            startOutcome(communityId)
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                if (epoch != sessionEpoch) return@launch
                // The node said its rooms hold two people: every full room on it stops offering Invite.
                if (e.reasonId == TWO_PEOPLE_ONLY) _peopleLimit.value = TWO_PEOPLE
                NotIn06.idOf(e)?.let { _notIn06.value = _notIn06.value + it }
                // A named "not in 0.6" 501 is the node's answer: nothing was done, and nothing is read again.
                val named = NotIn06.idOf(e) != null
                _refusal.value = CommunityActRefusal(op, e.reasonId, e.detail, e.statusCode, answered = e.statusCode < 500 || named)
                // A 5xx is no answer: the write may have happened.
                if (e.statusCode >= 500 && !named) { refresh(); _selected.value?.let { loadDetail(it, keep = true) } }
                PlatformLogger.w(tag, "[$op] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
            } catch (e: Exception) {
                if (epoch != sessionEpoch) return@launch
                // No answer (a timeout, a dropped connection, an unreadable reply): not a refusal, and the
                // write may have happened, so the room is read again.
                _refusal.value = CommunityActRefusal(op, null, null, answered = false)
                refresh()
                // The open room too: a role, a co-sign or an assembly may have changed it.
                _selected.value?.let { loadDetail(it, keep = true) }
                PlatformLogger.e(tag, "[$op] ${errorForLog(e)}")
            } finally {
                if (epoch == sessionEpoch) _busy.value = false
            }
        }
    }

    /** Logout: the rooms, the pending envelopes and the names are owner-gated content. */
    fun clearSessionState() {
        sessionEpoch += 1
        _rooms.value = CommunityListRead.NotAsked
        _contacts.value = emptyList()
        _contactsRead.value = InviteContactsRead.NOT_ASKED
        _selected.value = null
        _detail.value = CommunityDetailRead.NotAsked
        pageOf = null
        _busy.value = false
        startOutcome(null)
        _pending.value = emptyMap()
        _cosignature.value = null
        _invites.value = emptyMap()
        _decisions.value = emptyMap()
        _roomPending.value = emptyMap()
        _notIn06.value = emptySet()
        _inviteSupport.value = InviteSupport.UNKNOWN
        _myKeyId.value = null
        _edition.value = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN
    }

    companion object {
        /** How long the page waits for the edition before it asks without it. */
        private const val EDITION_WAIT_MS = 3_000L
        const val NOTICE_INVITED = "invited"
        const val NOTICE_WITHDRAWN = "withdrawn"
        /** The approval met the room's rule: the person is seated. */
        const val NOTICE_SEATED = "seated"
        /** The approval is recorded; other members still have to approve. */
        const val NOTICE_SEAT_AWAITING = "seat_awaiting"

        /** A paste that is not JSON of the expected shape. The client's own id, never the node's. */
        const val MALFORMED_PASTE = "mobile.community_paste_malformed"
        const val NOT_FOUND = "community.not_found"
        /** Server 0.6.10 on: the room is one the person left, or was removed from. */
        const val LEFT = "community.left"
        /** [applied]: the person left, and the others don't know it yet. */
        const val LEFT_HERE = "left_here"
        /** [applied]: the group is the person's own notes, which nobody leaves. The node changed nothing. */
        const val OWN_NOTES = "own_notes"
        const val REMOVED = "community.removed"
        /** 409 with `Retry-After` (server 0.6.7 on): the invitation is accepted and the room has not seated the person yet. */
        const val SEATING = "community.seating"
        private const val SEATING_WAIT_S = 2

        /** How long to wait before a room that is still seating the person is asked again; null for every other answer. */
        fun seatingWaitMs(read: CommunityDetailRead): Long? =
            ((read as? CommunityDetailRead.Failed)?.failure as? CommunityReadFailure.Refused)
                ?.takeIf { it.reasonId == SEATING }
                ?.let { (it.retryAfterSeconds ?: SEATING_WAIT_S).coerceAtLeast(1) * 1000L }

        /**
         * Why the person is not in this group (any more), as the node's reason id: they left it, they were removed from it,
         * or it isn't there, which up to server 0.6.9 was its one answer for all three. Null for every other read.
         */
        fun goneBecause(read: CommunityDetailRead): String? = when (read) {
            CommunityDetailRead.NotFound -> NOT_FOUND
            is CommunityDetailRead.Failed -> (read.failure as? CommunityReadFailure.Refused)?.reasonId?.takeIf { it == LEFT || it == REMOVED }
            else -> null
        }

        /** CIRISServer 0.5.246: "A room holds two people for now." (Eric, 2026-11-11; quorum rooms are 0.6). */
        const val TWO_PEOPLE_ONLY = "community.two_people_only"
        const val TWO_PEOPLE = 2
        /** CIRISServer 0.5.247+: "This room is full." — a room whose limit is not two. */
        const val ROOM_FULL = "community.room_full"

        /**
         * The line a full room draws in place of Invite. "Two people for now"
         * only where the limit is two (the room's own `max_people`, else what
         * the node's refusal taught); otherwise the room is simply full.
         */
        fun fullRoomLine(room: CommunityRoom, learnedLimit: Int?): String {
            val limit = room.maxPeople ?: learnedLimit
            return if (limit == null || limit == TWO_PEOPLE) TWO_PEOPLE_ONLY else ROOM_FULL
        }

        /**
         * Whether [room] can take nobody else: its members plus its open
         * invitations (pending or accepted, not yet seated) already make the
         * limit. The limit is the room's own `max_people` when the node sends
         * it, else [learnedLimit] from this node's refusal. With neither, the
         * answer is "not known to be full" and Invite stays: an older node's
         * rooms can take more, and the node refuses for itself when it will not.
         */
        fun roomIsFull(room: CommunityRoom, openInvitations: Int, learnedLimit: Int?): Boolean {
            val limit = room.maxPeople ?: learnedLimit ?: return false
            return maxOf(room.members.size, room.memberCount) + openInvitations >= limit
        }

        private val sigJson = Json { prettyPrint = false }
        private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

        /**
         * Why a read produced no reading. A bare 404 (no `reason_id`) is the
         * route missing on this node — every refusal `communities.rs` authors
         * carries an id, so an id-less 404 is axum saying nothing is mounted.
         */
        fun classify(e: Throwable): CommunityReadFailure = when {
            e is RouteNotOnThisHost -> CommunityReadFailure.NotOnThisNode
            e is NodeRefusal && e.statusCode == 404 && e.reasonId == null -> CommunityReadFailure.NotOnThisNode
            e is NodeRefusal -> CommunityReadFailure.Refused(e.reasonId, e.detail, e.statusCode, e.retryAfterSeconds)
            else -> CommunityReadFailure.Failed
        }

        fun detailFailure(e: Throwable): CommunityDetailRead =
            if (e is NodeRefusal && e.reasonId == NOT_FOUND) CommunityDetailRead.NotFound
            else CommunityDetailRead.Failed(classify(e))

        /**
         * The rooms a card of this tier shows, by what the node said of each room and never by its name.
         *
         * - The community itself ([includePairs] false: "Your communities" on Rules, and the moderation
         *   picker) is every room of the tier that is not a chat between two people
         *   ([CommunityRoom.isTwoPersonChat]: the node calls it a pair, or counts exactly two people in
         *   it). A room of three or more is listed. So is a room of one: a community just founded has
         *   only its founder until somebody accepts.
         * - Chats ([includePairs] true) shows every room of the tier: the communities first, then the
         *   chats between two people.
         */
        fun roomsFor(
            rooms: List<CommunityRoom>,
            tier: String,
            includePairs: Boolean,
        ): List<CommunityRoom> =
            // A room is listed by its tier and whether it is a chat of two, nothing else: a room a node marks
            // geographic is still a community room, so it is under Communities (CSD-102 section 1).
            rooms.filter { room -> room.tier == tier && (includePairs || !room.isTwoPersonChat) }
                .sortedWith(compareBy<CommunityRoom> { it.isTwoPersonChat }.thenBy { it.name.lowercase() }.thenBy { it.communityId })

        /**
         * How many people a Chats row says are in the room. One count is read for every line of it,
         * [CommunityRoom.peopleCount] (`member_count`, or the `members` the node listed when it sent
         * no count), the same one the row was sorted by: a row with three members listed and no count
         * says three people, not that who is in it isn't known. "Two people" only when the node counts
         * two: an opener's one-member pair (0.5) and a widened pair are drawn as what they are.
         */
        fun chatPeople(room: CommunityRoom): ChatPeople = when {
            room.isTwoPersonChat && room.peopleCount == CommunityRoom.TWO_PEOPLE -> ChatPeople.Two
            room.peopleCount <= 0 -> ChatPeople.NotKnown
            room.peopleCount == 1 -> ChatPeople.One
            else -> ChatPeople.Counted(room.peopleCount)
        }

        /** The contact a pair room is with: the contact whose derived pair id IS the room's id. */
        fun pairContact(room: CommunityRoom, contacts: List<Contact>): Contact? =
            if (!room.isPair || room.inviterProven != true) null
            else contacts.firstOrNull { room.chatWith != null && it.keyId == room.chatWith }
                ?: contacts.firstOrNull { it.chatCommunityId == room.communityId }

        /**
         * The contact whose chat this room is, whatever the room row says about being a pair
         * (CIRISClient#414). A contact row names its chat (`chat_community_id`, and `chat_started` unless
         * the node says false; server 0.6.7), and a device that follows the room without having opened it is served the room with
         * `is_pair_room: false` and the founding name "chat", which nobody chose.
         */
        fun chatContact(room: CommunityRoom, contacts: List<Contact>): Contact? =
            if (room.inviterProven != true) null
            else pairContact(room, contacts)
                ?: contacts.firstOrNull { it.chatStarted != false && it.chatCommunityId.isNotBlank() && it.chatCommunityId == room.communityId }

        /**
         * The titles of a list with the key's head added to each title that another row shares (CIRISClient#380:
         * after a phone was wiped and set up again, two contacts were both "Eric iPhone"). A name is a label,
         * not an identity; the head is what tells two rows apart, and it is added only where it is needed.
         * [rows] is (title, key of the person or room behind it).
         */
        fun tellApart(rows: List<Pair<String, String>>): List<String> {
            val shared = rows.groupingBy { it.first }.eachCount().filterValues { it > 1 }.keys
            return rows.map { (title, key) ->
                val head = ai.ciris.mobile.shared.ceg.keyBody(key).take(8)
                if (title in shared && head.isNotEmpty()) "$title · $head…" else title
            }
        }

        /**
         * What a Chats row is titled, or null where the screen says its stated fallback ("Someone you
         * haven't named yet" for a two-person chat, "Conversation" for a room). Never a key and never
         * the room's id (CIRISClient#414: a row read `JNQtJsMCAIVq…`). A two-person chat is called by the
         * person: its founding name is the node's own word, so only the name the node SERVED for it counts.
         */
        fun chatRowTitle(room: CommunityRoom, contact: Contact?): String? {
            fun String?.name() = this?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("urn:") }
            contact?.knownName().name()?.let { return it }
            if (room.isPair) return room.servedName.name()
            // Its contact's chat, served as a plain room: the name served for it is the founding name.
            if (contact != null) return null
            return room.servedName.name() ?: room.name.name()
        }

        /**
         * A member who joined after the room was founded: on the widening plane,
         * listed and sealed to, and refused the message read until
         * CIRISPersist#907. Null when either instant does not parse — unknown is
         * not "late".
         */
        fun addedAfterFounding(member: CommunityRoomMember, room: CommunityRoom): Boolean? {
            val joined = member.joinedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
            val founded = room.foundedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
            return joined > founded
        }

        /**
         * The rule a new room declares. `quorum` needs its M; N is the founding
         * roster (the founder plus [memberCount]), and the node refuses a strict
         * minority (`2M > N`), so this does not pre-empt it.
         */
        fun protocolFor(choice: String, quorumM: Int?, memberCount: Int): String? = when (choice) {
            "founder_only" -> null
            "unanimous", "majority" -> choice
            "quorum" -> quorumM?.let { "quorum:$it/${memberCount + 1}" }
            else -> null
        }

        /** An envelope from a paste: the whole pending body, or the envelope itself. */
        /** Role change, dissolve and the held-change cards are drawn on edition 1 only, and not once the node said no. */
        fun governanceServed(edition: ai.ciris.mobile.shared.models.capability.NodeEdition, notIn06: Set<String>): Boolean =
            edition == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 && NotIn06.COMMUNITY_CHANGES !in notIn06

        fun parseEnvelope(text: String): JsonObject? {
            val obj = runCatching { lenient.parseToJsonElement(text.trim()) as? JsonObject }.getOrNull() ?: return null
            val inner = obj["change_envelope"] as? JsonObject
            return inner ?: obj.takeIf { it.isNotEmpty() }
        }

        /** A signature from a paste: the cosign response (`{signature: …}`) or the signature itself. */
        fun parseSignature(text: String): JsonElement? {
            val obj = runCatching { lenient.parseToJsonElement(text.trim()) as? JsonObject }.getOrNull() ?: return null
            return obj["signature"] ?: obj.takeIf { it.isNotEmpty() }
        }

        /** The pending envelope as the text a member sends to the others. */
        fun shareText(p: CommunityPendingChange): String =
            p.changeEnvelope?.let { sigJson.encodeToString(JsonObject.serializer(), it) } ?: ""

        /** A pending change this app holds to be signed and assembled (a 0.5 envelope), not one the node holds. */
        fun heldHere(p: CommunityPendingChange): Boolean = p.changeEnvelope != null
    }
}

/** The list read. Four states that must never draw alike. */
sealed interface CommunityListRead {
    data object NotAsked : CommunityListRead
    data object Loading : CommunityListRead
    data class Loaded(val rooms: List<CommunityRoom>) : CommunityListRead
    data class Failed(val failure: CommunityReadFailure) : CommunityListRead
}

/** The single-room read. [NotFound] is "not a room you are in, or not a room" — the node says both at once. */
sealed interface CommunityDetailRead {
    data object NotAsked : CommunityDetailRead
    data object Loading : CommunityDetailRead
    data class Loaded(val room: CommunityRoom) : CommunityDetailRead
    data object NotFound : CommunityDetailRead
    data class Failed(val failure: CommunityReadFailure) : CommunityDetailRead
}

sealed interface CommunityReadFailure {
    /** This node does not serve `/v1/communities` (it predates 0.5.216). A fact about the node. */
    data object NotOnThisNode : CommunityReadFailure
    /** The node answered, and the answer is not the list; [reasonId] is its typed id when it sent one, [retryAfterSeconds] its `Retry-After`. */
    data class Refused(val reasonId: String?, val detail: String?, val statusCode: Int, val retryAfterSeconds: Int? = null) : CommunityReadFailure
    /** Nothing readable came back. */
    data object Failed : CommunityReadFailure
}

/** A refused act, kept with the op that asked, so the screen can say which. */
data class CommunityActRefusal(
    val op: String,
    val reasonId: String?,
    val detail: String?,
    val statusCode: Int? = null,
    /** False when the node gave no answer (timeout, 5xx, unreadable reply): not known, never a refusal. */
    val answered: Boolean = true,
)

/** What a Chats row says about who is in its room ([CommunitiesViewModel.chatPeople]). */
sealed interface ChatPeople {
    /** The node counts two people. */
    data object Two : ChatPeople

    /** The node counts one: the person whose device this is. */
    data object One : ChatPeople

    /** The node counts [count] people, three or more. */
    data class Counted(val count: Int) : ChatPeople

    /** The node sent no count and listed no members. */
    data object NotKnown : ChatPeople
}
