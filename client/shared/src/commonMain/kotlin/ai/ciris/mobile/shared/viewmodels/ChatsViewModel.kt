package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.mayStart
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.knownName
import ai.ciris.mobile.shared.models.federation.oneChatOf
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.nav.CohortScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/**
 * What the Chats list asks of the node (CSD-110 section 3), behind one seam so the list is tested without a node.
 * Each call is one route; a refusal is thrown as [NodeRefusal], as the client throws it.
 */
interface ChatsApi {
    /** `GET /v1/communities`: every room the person is in, two-person chats included. */
    suspend fun rooms(): List<CommunityRoom>

    /** `GET /v1/notes`: the notes to self, and the room the node keeps them in. */
    suspend fun notes(): NoteListing

    /** `GET /v1/agent/history`: asked only where an AI assistant is attached; the answer is that it answered. */
    suspend fun agentHistory()

    /** `GET /v1/contacts`. */
    suspend fun contacts(): List<Contact>

    /**
     * `POST /v1/chat {key_id}`: founds the two-person chat with that person and invites them. The app answers it
     * through [ContactOpens], so a request already out for that person is joined and never sent twice.
     */
    suspend fun startChat(keyId: String): ChatCommunity

    /** Whether there is a chat with that person. Founds nothing and invites nobody ([ContactOpens.look]). */
    suspend fun find(keyId: String): FoundChat

    /** A request to that person was made here and is not finished: their chat's screen says where it stands. */
    fun asked(keyId: String): Boolean = false

    /** What the last answered [rooms] said beside the list: this device is still getting the person's chats. */
    val catchingUp: ai.ciris.mobile.shared.api.CatchingUp? get() = null

    /** `POST /v1/communities/{id}/leave`: how a room left over from a lost attempt is removed. */
    suspend fun leave(communityId: String): Unit = throw UnsupportedOperationException("leave")
}

/**
 * One read of the list, in the states CSD-110 section 2.1 gives each (`idle`, `loading`, an answer, `error`). A
 * refusal is an answer; [Failed] is nothing readable arriving. They never draw alike.
 */
sealed interface ChatsRead<out T> {
    data object NotAsked : ChatsRead<Nothing>
    data object Loading : ChatsRead<Nothing>
    data class Ok<T>(val value: T) : ChatsRead<T>

    /** The node answered no, with its reason id. */
    data class Refused(val reasonId: String, val detail: String?) : ChatsRead<Nothing>

    /** An id-less 404: the route is not on this node. The rooms read's `not_on_this_node`. */
    data object NotMounted : ChatsRead<Nothing>

    /** No answer, a 5xx, or a status with no reason id. */
    data class Failed(val message: String?) : ChatsRead<Nothing>
}

/** What the last start left on the list (CSD-110 `start_result`). */
/** What came of pressing a person: null while it is being looked at, else why neither their chat nor the sheet opened. */
data class LookedAt(val contactKeyId: String, val found: ChatWithPerson? = null)

sealed interface ChatStart {
    data object None : ChatStart

    /** The node answered no. Nothing was founded. */
    data class Refused(val reasonId: String?, val detail: String?) : ChatStart

    /** No answer: it is not known whether the chat was founded, so the rooms were read again. */
    data class NotKnown(val contact: Contact) : ChatStart
}

/** What the last removal of an unfinished chat left on the list (CSD-110 `remove_result`). An answered one leaves its row gone. */
sealed interface ChatRemove {
    data object None : ChatRemove
    data class Refused(val reasonId: String?, val detail: String?) : ChatRemove
    /** No answer: the rooms were read again, and say. */
    data object NotKnown : ChatRemove
}

/** A row of the Chats list. [circle] is where the conversation is, drawn as its pill on every row. */
sealed interface ChatsRow {
    val circle: CohortScope

    /** The AI assistant's conversation: only where one is attached, and marked as an AI. */
    data object Agent : ChatsRow {
        override val circle: CohortScope = CohortScope.AGENT
    }

    /** Notes to self: one row whenever the notes read answered, before the first note too. */
    data class Notes(val room: String, val any: Boolean) : ChatsRow {
        override val circle: CohortScope = CohortScope.AGENT
    }

    /** A room: a chat between two people, or a room of any other size. */
    data class Room(
        val room: CommunityRoom,
        /** The contact a chat of two is with, where the contacts say. */
        val contact: Contact?,
        /** The title as drawn: a name or the stated fallback, with the key's head where two rows read alike. */
        val title: String,
        override val circle: CohortScope,
        /** A chat of two with no contact behind it opens by its room's id, as any room does ([ChatsList.roomRows]). */
        val opensByRoom: Boolean = false,
    ) : ChatsRow {
        val people: ChatPeople get() = CommunitiesViewModel.chatPeople(room)

        /**
         * A pair whose contact is gone opens where the node says a removal leaves the chat ([opensByRoom]), and does not
         * on an older one (CSD-110 `open_pair`, disabled with its sentence).
         */
        val opens: Boolean get() = !room.unfinishedChat && (!room.isPair || contact != null || opensByRoom)
    }
}

/** The list as a function of its reads: pure, so every state is a unit test (CSD-110 sections 2.0 and 2.1). */
object ChatsList {

    /**
     * The circles the filter offers after All, in [CohortScope]'s order: those a conversation can be in today. Local
     * community is not served by any node (CSD-102 section 1) and nothing on this list is open to everyone (rooms
     * are private), so neither is an option until a row can be in it.
     */
    val FILTERS: List<CohortScope> = listOf(CohortScope.AGENT, CohortScope.FAMILY, CohortScope.GLOBAL_COMMUNITIES)

    /**
     * The room's circle, as its own row serves it (`cohort_scope`). A 0.5 row sends none: its `tier` (community or
     * affiliations) is the Communities circle, where both tiers have always been drawn.
     */
    fun circleOf(room: CommunityRoom): CohortScope =
        CohortScope.entries.firstOrNull { it.cegScope != null && it.cegScope == room.cohortScope }
            ?: CohortScope.GLOBAL_COMMUNITIES

    /**
     * The room rows, in order of the title drawn (then the room's id, so the order never depends on the answer's).
     * No read serves the time of a room's last message (CIRISServer#1028), so the list is not newest first; the
     * screen states this rule above the rows (CSD-149 section 2.6, 4).
     *
     * [selfRoom] is the room the notes answer named; null while that read has not answered. That room is the notes
     * row and is never also a room row.
     *
     * One row per person, whatever the node lists ([oneEach]).
     *
     * [removalKeepsChat]: this node ends a contact and leaves the chat of two, which both still write in
     * (`Capability.CONTACTS_REMOVE_ENDS_CONTACT`). Such a chat opens as a room. While the contacts are not read
     * ([contactsKnown]) one that nobody but this person is in yet may still be a contact's, asked and waiting, so it waits.
     */
    fun roomRows(
        rooms: List<CommunityRoom>,
        contacts: List<Contact>,
        selfRoom: String?,
        unnamedPerson: String,
        unnamedRoom: String,
        removalKeepsChat: Boolean = false,
        contactsKnown: Boolean = true,
    ): List<ChatsRow.Room> {
        fun byRoom(room: CommunityRoom, contact: Contact?) = removalKeepsChat && room.isPair && contact == null &&
            (contactsKnown || room.peopleCount >= CommunityRoom.TWO_PEOPLE)
        val shown = rooms.filter { it.isNotesRoom != true && (selfRoom.isNullOrEmpty() || it.communityId != selfRoom) }
        val found = oneEach(shown.map { room -> room to CommunitiesViewModel.chatContact(room, contacts) })
        val titles = CommunitiesViewModel.tellApart(
            found.map { (room, contact) ->
                // A name or the stated fallback, never a key (CIRISClient#414). The key only tells two rows apart.
                val shown = CommunitiesViewModel.chatRowTitle(room, contact)
                    // The name this app still holds for a person who is no contact any more.
                    ?: room.chatWith?.takeIf { byRoom(room, contact) }?.let { ai.ciris.mobile.shared.ceg.PersonNames.known(it) }
                    ?: if (room.isPair || contact != null) unnamedPerson else unnamedRoom
                val behind = contact?.keyId ?: room.chatWith ?: room.communityId
                Pair(shown, behind)
            },
        )
        return found.mapIndexed { i, (room, contact) -> ChatsRow.Room(room, contact, titles[i], circleOf(room), byRoom(room, contact)) }
            .sortedWith(compareBy<ChatsRow.Room> { it.title.lowercase() }.thenBy { it.room.communityId })
    }

    /**
     * Every row the answered reads give: the AI assistant's conversation where one is attached and its read
     * answered, notes to self where that read answered, then the rooms. A read that has not answered gives no row.
     * [filter] null is All.
     */
    fun rows(
        hasAgent: Boolean,
        agent: ChatsRead<Unit>,
        notes: ChatsRead<NoteListing>,
        rooms: ChatsRead<List<CommunityRoom>>,
        contacts: List<Contact>,
        filter: CohortScope?,
        unnamedPerson: String,
        unnamedRoom: String,
        removalKeepsChat: Boolean = false,
        contactsKnown: Boolean = true,
    ): List<ChatsRow> = buildList {
        if (hasAgent && agent is ChatsRead.Ok) add(ChatsRow.Agent)
        val listing = (notes as? ChatsRead.Ok)?.value
        if (listing != null) add(ChatsRow.Notes(listing.room, listing.notes.isNotEmpty()))
        if (rooms is ChatsRead.Ok) addAll(roomRows(rooms.value, contacts, listing?.room, unnamedPerson, unnamedRoom, removalKeepsChat, contactsKnown))
    }.filter { filter == null || it.circle == filter }

    /**
     * The model's `nothing`: every conversation read answered with nothing, so the list's own sentence may be drawn.
     * Never while a read is out or failed, and never with an AI assistant attached, whose conversation is a row.
     */
    fun nothing(hasAgent: Boolean, notes: ChatsRead<NoteListing>, rooms: ChatsRead<List<CommunityRoom>>): Boolean =
        !hasAgent && rooms is ChatsRead.Ok && rooms.value.none { it.isNotesRoom != true && it.communityId != (notes as? ChatsRead.Ok)?.value?.room } &&
            notes is ChatsRead.Ok && notes.value.notes.isEmpty()

    /** Every read behind the rows has answered: only then may a picked circle say it holds nothing. */
    fun answered(
        hasAgent: Boolean,
        agent: ChatsRead<Unit>,
        notes: ChatsRead<NoteListing>,
        rooms: ChatsRead<List<CommunityRoom>>,
    ): Boolean = rooms is ChatsRead.Ok && notes is ChatsRead.Ok && (!hasAgent || agent is ChatsRead.Ok)

    /**
     * The chat that exists with [contact]: a room of two whose contact they are (the model's `has_chat`). Null when
     * there is none. Only an answered rooms read can say either, so the caller asks this of [ChatsRead.Ok] alone.
     */
    fun chatWith(contact: Contact, rooms: List<CommunityRoom>, contacts: List<Contact>): CommunityRoom? =
        oneChatOf(
            rooms.filter { it.isTwoPersonChat && !it.unfinishedChat && CommunitiesViewModel.chatContact(it, contacts)?.keyId == contact.keyId },
            contact.chatCommunityId,
        )

    /**
     * One room per person ([oneChatOf]), the others left out; a room that is nobody's chat stays as it is. A person is
     * the contact, or, for a chat whose contact was removed, whom the node says it is with.
     */
    private fun oneEach(found: List<Pair<CommunityRoom, Contact?>>): List<Pair<CommunityRoom, Contact?>> {
        fun person(p: Pair<CommunityRoom, Contact?>) = p.second?.keyId ?: p.first.chatWith?.takeIf { p.first.isPair && it.isNotBlank() }
        val chosen = found.filter { person(it) != null }.groupBy { person(it) }.values
            .mapNotNull { same -> oneChatOf(same.map { it.first }, same.firstNotNullOfOrNull { it.second }?.chatCommunityId.orEmpty())?.communityId }.toSet()
        return found.filter { person(it) == null || it.first.communityId in chosen }.distinctBy { it.first.communityId }
    }

    /** Why a read gave no answer. Only the rooms read tells a route that is not mounted from a failure. */
    fun <T> failure(e: Throwable, mountable: Boolean = false): ChatsRead<T> = when {
        mountable && e is RouteNotOnThisHost -> ChatsRead.NotMounted
        mountable && e is NodeRefusal && e.statusCode == 404 && e.reasonId == null -> ChatsRead.NotMounted
        e is NodeRefusal && e.reasonId != null -> ChatsRead.Refused(e.reasonId, e.detail)
        // The exception is in the log (`ask`), with whatever the node wrote under a bare status: neither is a sentence for the person.
        else -> ChatsRead.Failed(null)
    }
}

/**
 * The Chats list (CSD-110): every conversation the person is in, read from the node in separate reads so one that
 * failed is said in its own line beside the rows the others gave (CIRISClient#382), the Chats destination's
 * first page (CSD-149).
 */
class ChatsViewModel(
    private val api: ChatsApi,
    /** How long until a line that says "wait" is asked about again. */
    private val lookMs: Long = POLL_MS,
    /** Whether an AI assistant is attached (the probed mode), read at each refresh. */
    private val hasAgent: () -> Boolean,
) : ViewModel() {

    private val log = "ChatsVM"

    /** Advanced by [clearSessionState]; an answer for an earlier session is dropped. */
    private var epoch = 0L

    /** How many times each read was asked for by the person: an answer to an ask before the newest is dropped (CIRISClient#647). */
    private val asks = mutableMapOf<Any, Long>()
    private fun asked(into: Any): Long = asks[into] ?: 0L
    private fun askedAgain(into: Any): Long = (asked(into) + 1).also { asks[into] = it }

    /** The quiet reads that are out: the rooms and the names ([poll]), the notes and the assistant ([pollBeside]). */
    private var polling: Job? = null
    private var pollingBeside: Job? = null

    /** The names read [refresh] has out. */
    private var naming: Job? = null

    private val _rooms = MutableStateFlow<ChatsRead<List<CommunityRoom>>>(ChatsRead.NotAsked)
    val rooms: StateFlow<ChatsRead<List<CommunityRoom>>> = _rooms.asStateFlow()

    private val _left = MutableStateFlow<ai.ciris.mobile.shared.models.chat.LeftChat?>(null)

    /** The chat that was just left: the list says so once, until it is dismissed or the person goes on. */
    val left: StateFlow<ai.ciris.mobile.shared.models.chat.LeftChat?> = _left.asStateFlow()

    fun tellLeft(chat: ai.ciris.mobile.shared.models.chat.LeftChat) { _left.value = chat }
    fun leftSeen() { _left.value = null }

    private val _notes = MutableStateFlow<ChatsRead<NoteListing>>(ChatsRead.NotAsked)
    val notes: StateFlow<ChatsRead<NoteListing>> = _notes.asStateFlow()

    private val _agent = MutableStateFlow<ChatsRead<Unit>>(ChatsRead.NotAsked)
    val agent: StateFlow<ChatsRead<Unit>> = _agent.asStateFlow()

    private val _names = MutableStateFlow<List<Contact>>(emptyList())
    /** The contacts, for a chat's title. Best effort: a failure here is no name, and hides no row. */
    val names: StateFlow<List<Contact>> = _names.asStateFlow()

    private val _namesRead = MutableStateFlow(false)
    /** The contacts were answered at least once: a chat of two with no contact in [names] really has none. */
    val namesRead: StateFlow<Boolean> = _namesRead.asStateFlow()

    private val _filter = MutableStateFlow<CohortScope?>(null)
    /** The circle picked, or null for All. Local: picking asks nothing and sends nothing. */
    val filter: StateFlow<CohortScope?> = _filter.asStateFlow()

    private val _picking = MutableStateFlow(false)
    /** New chat's list of people is open. */
    val picking: StateFlow<Boolean> = _picking.asStateFlow()

    private val _people = MutableStateFlow<ChatsRead<List<Contact>>>(ChatsRead.NotAsked)
    /** The people New chat picks from, asked when it opens. */
    val people: StateFlow<ChatsRead<List<Contact>>> = _people.asStateFlow()

    private val _confirming = MutableStateFlow<Contact?>(null)
    /** The person whose new chat the sheet is asking about, or null. */
    val confirming: StateFlow<Contact?> = _confirming.asStateFlow()

    private val _lookedAt = MutableStateFlow<LookedAt?>(null)
    /** The person pressed last whose chat did not open: one line on their row, here and on People. */
    val lookedAt: StateFlow<LookedAt?> = _lookedAt.asStateFlow()
    private var looking: Job? = null

    private val _otherDeviceSilent = MutableStateFlow(false)
    /** The sheet is open while the person's other device does not answer: it may have a chat with them already. */
    val otherDeviceSilent: StateFlow<Boolean> = _otherDeviceSilent.asStateFlow()

    private val _catchingUp = MutableStateFlow<ai.ciris.mobile.shared.api.CatchingUp?>(null)
    /** This device is still getting the person's chats: a short list is not the whole one. */
    val catchingUp: StateFlow<ai.ciris.mobile.shared.api.CatchingUp?> = _catchingUp.asStateFlow()

    private val _removing = MutableStateFlow<String?>(null)
    /** The unfinished chat being removed right now, or null. */
    val removing: StateFlow<String?> = _removing.asStateFlow()

    private val _removeResult = MutableStateFlow<ChatRemove>(ChatRemove.None)
    val removeResult: StateFlow<ChatRemove> = _removeResult.asStateFlow()

    /** The reads whose rows are still the answer before the last one asked for: [quiet] got none. */
    private val missed = mutableSetOf<Any>()
    private val _notRefreshed = MutableStateFlow(false)
    /** The list reads itself, and its last such read brought nothing: what is drawn may be out of date, and the list says so. */
    val notRefreshed: StateFlow<Boolean> = _notRefreshed.asStateFlow()

    private fun refreshed(into: Any, yes: Boolean) {
        if (yes) missed -= into else missed += into
        _notRefreshed.value = missed.isNotEmpty()
    }

    /** Advanced by [beginVisit]: what the last visit's press came to is not said in this one. */
    private var visit = 0L

    /**
     * Chats opened. What the person picked, opened or was told on the last visit is that visit's (CIRISClient#701): the
     * list starts at All, New chat closed and with no line about a press. A write still out goes on. Then everything is read.
     */
    fun enter() {
        beginVisit()
        _filter.value = null
        _removeResult.value = ChatRemove.None
        refresh()
    }

    /**
     * A page that asks for a person's chat through here opened, Chats or People. What a press came to on the last one,
     * the line on the row or a question that stood open, is that visit's (CIRISClient#701). A write still out goes on.
     */
    fun beginVisit() {
        visit++
        looking?.cancel()
        _lookedAt.value = null
        _otherDeviceSilent.value = false
        closeNewChat()
    }

    /**
     * The person pressed Remove on a room the node calls unfinished: a way out, one step (CC 4.5.13). Never called for
     * them, and never for another room.
     */
    fun removeUnfinished(communityId: String) {
        val listed = (_rooms.value as? ChatsRead.Ok)?.value.orEmpty()
        if (_removing.value != null || listed.none { it.communityId == communityId && it.unfinishedChat }) return
        val at = epoch
        val v = visit
        _removing.value = communityId
        _removeResult.value = ChatRemove.None
        viewModelScope.launch {
            val result = try {
                api.leave(communityId)
                ChatRemove.None
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                PlatformLogger.w(log, "[removeUnfinished] ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
                if (e is NodeRefusal && e.reasonId != null) ChatRemove.Refused(e.reasonId, e.detail) else ChatRemove.NotKnown
            }
            if (at != epoch) return@launch
            _removing.value = null
            if (v == visit) _removeResult.value = result
            askRooms()
        }
    }

    private val _starting = MutableStateFlow<Set<String>>(emptySet())
    /** The people a start is out for, by key: their sheet says so and takes no second press. One for someone else doesn't wait for it. */
    val starting: StateFlow<Set<String>> = _starting.asStateFlow()

    private val _startResult = MutableStateFlow<ChatStart>(ChatStart.None)
    val startResult: StateFlow<ChatStart> = _startResult.asStateFlow()

    /** Ask every read behind the rows again. A read that is out is loading, never the list it had. */
    fun refresh() {
        askRooms()
        ask(_notes) { api.notes() }
        if (hasAgent()) ask(_agent) { api.agentHistory() } else { _agent.value = ChatsRead.NotAsked; refreshed(_agent, true) }
        val at = epoch
        val turn = askedAgain(_names)
        naming = viewModelScope.launch {
            val list = try { api.contacts() } catch (e: Exception) {
                if (e is CancellationException) throw e
                PlatformLogger.i(log, "[contacts] names unavailable: ${errorForLog(e)}")
                return@launch
            }
            if (at == epoch && turn == asked(_names)) { _names.value = list; _namesRead.value = true; countLists() }
        }
    }

    private fun askRooms() = ask(_rooms, mountable = true) { api.rooms() }

    /**
     * The list reading itself again while it is on screen ([POLL_MS] after the last quiet read answered; the node has
     * no push for a new chat or a new name). A quiet read: the rows stay while it is out, its answer replaces them, and
     * one that fails keeps them and says so ([notRefreshed]), so a blip does not blank the list and a list that went
     * stale is not taken for a fresh one. A read the person asked for ([refresh]) is not overtaken. One at a time: while a quiet read is out this returns that one, and the caller waits for it.
     *
     * The rooms and their names only. The notes and the AI assistant's conversation are [pollBeside]'s, so an
     * assistant that does not answer never holds back a new chat.
     */
    fun poll(): Job {
        polling?.takeIf { it.isActive }?.let { return it }
        return viewModelScope.launch {
            val at = epoch
            val turn = asked(_names)
            joinAll(
                launch { quiet(_rooms) { api.rooms() } },
                launch {
                    // The names are asked for already: that answer is this tick's too.
                    naming?.takeIf { it.isActive }?.let { it.join(); return@launch }
                    val list = try { api.contacts() } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        return@launch
                    }
                    if (at == epoch && turn == asked(_names)) { _names.value = list; _namesRead.value = true; countLists() }
                },
            )
        }.also { polling = it }
    }

    /** [poll] for the two rows that are not rooms: the notes to self and the AI assistant's conversation. */
    fun pollBeside(): Job {
        pollingBeside?.takeIf { it.isActive }?.let { return it }
        return viewModelScope.launch {
            joinAll(
                launch { quiet(_notes) { api.notes() } },
                launch { if (hasAgent()) quiet(_agent) { api.agentHistory() } },
            )
        }.also { pollingBeside = it }
    }

    private suspend fun <T> quiet(into: MutableStateFlow<ChatsRead<T>>, read: suspend () -> T) {
        val at = epoch
        val turn = asked(into)
        if (into.value is ChatsRead.Loading || into.value is ChatsRead.NotAsked) return
        val value = try { read() } catch (e: Exception) {
            if (e is CancellationException) throw e
            // A read that had failed already says so in its own line; only rows that are drawn can be out of date.
            if (at == epoch && turn == asked(into) && into.value is ChatsRead.Ok) refreshed(into, false)
            return
        }
        // Asked by the person since, even if already answered: that answer is the newer one.
        if (at == epoch && turn == asked(into)) { into.value = ChatsRead.Ok(value); refreshed(into, true); if (into === _rooms) countLists() }
    }

    private fun <T> ask(into: MutableStateFlow<ChatsRead<T>>, mountable: Boolean = false, read: suspend () -> T) {
        val at = epoch
        val turn = askedAgain(into)
        into.value = ChatsRead.Loading
        refreshed(into, true)
        viewModelScope.launch {
            val next: ChatsRead<T> = try { ChatsRead.Ok(read()) } catch (e: Exception) {
                if (e is CancellationException) throw e
                PlatformLogger.w(log, "[read] ${errorForLog(e)}")
                ChatsList.failure(e, mountable)
            }
            if (at == epoch && turn == asked(into)) { into.value = next; if (into === _rooms) countLists() }
        }
    }

    /** How many of what the lists answered, for the log: no name, key or id. Said when it changes. */
    private var counted: String? = null

    private fun count(what: String) {
        if (what == counted) return
        counted = what
        PlatformLogger.i(log, what)
    }

    private fun countLists() {
        val listed = (_rooms.value as? ChatsRead.Ok)?.value?.size
        _catchingUp.value = api.catchingUp.takeIf { listed != null } ?: _catchingUp.value.takeIf { listed == null }
        count("[lists] rooms=${listed ?: "not read"} contacts=${if (_namesRead.value) _names.value.size else "not read"} " +
            "nameless=${if (_namesRead.value) _names.value.count { it.knownName() == null } else "not read"} catching_up=${_catchingUp.value != null}")
    }

    fun setFilter(circle: CohortScope?) { _filter.value = circle }

    /** New chat: open the people and ask for them. */
    fun newChat() {
        _picking.value = true
        ask(_people) { api.contacts() }
    }

    /** Close New chat: the people read and what the last start left go with it. */
    fun closeNewChat() {
        _picking.value = false
        _confirming.value = null
        _people.value = ChatsRead.NotAsked
        _startResult.value = ChatStart.None
    }

    fun retryPeople() = ask(_people) { api.contacts() }

    /**
     * A PERSON WAS PRESSED, here, on People, or in New chat. Their chat opens ([onChat], with its room's id) where there
     * is one. Where the node says there is none the sheet opens, and only its confirm invites them. Anything else is one
     * line on their row and nothing opens: that there is no chat is said by an answer, never by its absence.
     */
    fun pick(contact: Contact, onChat: (Contact, String) -> Unit) {
        looking?.cancel()
        _startResult.value = ChatStart.None
        val listed = (_rooms.value as? ChatsRead.Ok)?.value
        val contacts = (_people.value as? ChatsRead.Ok)?.value ?: _names.value
        // One that only this person is in may be beside an invitation of theirs: that is looked at.
        val here = listed?.let { ChatsList.chatWith(contact, it, contacts) }?.takeIf { it.peopleCount >= CommunityRoom.TWO_PEOPLE }
        if (here != null || api.asked(contact.keyId)) {
            _lookedAt.value = null
            return onChat(contact, here?.communityId ?: contact.chatCommunityId)
        }
        val at = epoch
        _lookedAt.value = LookedAt(contact.keyId)
        looking = viewModelScope.launch {
            val found = api.find(contact.keyId)
            if (at != epoch) return@launch
            val silent = found.state == ChatWithPerson.GETTING_CHATS && found.catchingUp?.reachable == false
            _lookedAt.value = null
            when {
                found.state in OPENS && found.communityId != null ->
                    onChat(contact, found.communityId)
                found.state.mayStart || silent -> askToStart(contact, silent)
                else -> {
                    _lookedAt.value = LookedAt(contact.keyId, found.state)
                    if (found.state in WAITS) lookUntilItIsOver(contact.keyId, at)
                }
            }
        }
    }

    /**
     * "Still getting your chats" is true for a while only, and it stood on the row for good. The node is asked again until
     * it says something else. The press is long past by then: the line goes or changes, and nothing opens by itself.
     */
    private suspend fun lookUntilItIsOver(keyId: String, at: Long) {
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (true) {
            pace.pause(lookMs)
            val now = api.find(keyId).state
            if (at != epoch) return
            _lookedAt.value = if (now in OPENS || now.mayStart) null else LookedAt(keyId, now)
            if (now !in WAITS && now != ChatWithPerson.NOT_KNOWN) return
        }
    }

    /** The sheet, for a person a look found no chat with; the chat's own screen asks through here too. */
    fun askToStart(contact: Contact, otherDeviceSilent: Boolean = false) {
        _otherDeviceSilent.value = otherDeviceSilent
        _confirming.value = contact
    }

    /**
     * "There is none" can be over while the sheet stands: the chat came from the person's other device 12 s later, and
     * the sheet went on asking whether to start one (seen on real nodes). A chat that has come is where the press was
     * going, so it opens in the sheet's place. An answer that may not start one closes the sheet and is the row's line.
     * Run by the sheet, so that nobody is taken anywhere once it is off the screen.
     */
    suspend fun lookWhileAsking(contact: Contact, onChat: (Contact, String) -> Unit) {
        val at = epoch
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        var instead: ChatWithPerson? = null
        while (instead == null) {
            pace.pause(lookMs)
            val found = api.find(contact.keyId)
            if (at != epoch || _confirming.value != contact || contact.keyId in _starting.value) return
            val silent = found.state == ChatWithPerson.GETTING_CHATS && found.catchingUp?.reachable == false
            when {
                found.state in OPENS && found.communityId != null -> {
                    closeNewChat()
                    return onChat(contact, found.communityId)
                }
                found.state.mayStart || silent -> _otherDeviceSilent.value = silent
                // Nobody could say: what the sheet was opened on stands.
                found.state in OPENS || found.state == ChatWithPerson.NOT_KNOWN -> Unit
                else -> instead = found.state
            }
        }
        _confirming.value = null
        _lookedAt.value = LookedAt(contact.keyId, instead)
        looking?.cancel()
        if (instead in WAITS) looking = viewModelScope.launch { lookUntilItIsOver(contact.keyId, at) }
    }

    fun cancelStart() { _confirming.value = null }

    /**
     * The sheet's confirm: found the chat with the person it names. On the node's yes the list closes New chat and
     * [onStarted] leaves for the chat. Where the sheet was put away meanwhile, or Chats opened again, nobody is taken
     * there: the rooms are read again, and the chat is in the list. A refusal stays on the list with its reason; no
     * answer says so and reads the rooms again. Neither is said in a later visit.
     */
    fun confirmStart(onNot: () -> Unit = {}, onStarted: (Contact, ChatCommunity) -> Unit) {
        val contact = _confirming.value ?: return
        if (contact.keyId in _starting.value) return
        val at = epoch
        val v = visit
        _starting.value += contact.keyId
        viewModelScope.launch {
            try {
                val made = api.startChat(contact.keyId)
                if (at != epoch) return@launch
                val stands = _confirming.value == contact
                if (stands) { closeNewChat(); onStarted(contact, made) } else askRooms()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (at != epoch) return@launch
                val no = (e as? NodeRefusal)?.takeIf { it.reasonId != null }
                if (no == null) {
                    PlatformLogger.w(log, "[startChat] no answer: ${errorForLog(e)}")
                    askRooms()
                }
                if (v != visit) return@launch
                if (_confirming.value == contact) _confirming.value = null
                _startResult.value = if (no != null) ChatStart.Refused(no.reasonId, no.detail) else ChatStart.NotKnown(contact)
                onNot()
            } finally {
                if (at == epoch) _starting.value -= contact.keyId
            }
        }
    }

    companion object {
        /** What a press opens: the chat's own screen says what it waits for. */
        private val OPENS = setOf(ChatWithPerson.CHAT, ChatWithPerson.WAITING_FOR_THEM, ChatWithPerson.ACCEPTED)

        /** What is so for a while only, and ends without the person. */
        private val WAITS = setOf(ChatWithPerson.GETTING_CHATS, ChatWithPerson.WAITING_FOR_DETAILS)

        /** How long after an answer the list reads itself again while it is on screen: People's interval (CSD-005). */
        const val POLL_MS = 10_000L
    }

    /** Sign-out: nothing of one session is drawn in the next. */
    fun clearSessionState() {
        epoch++
        polling?.cancel()
        pollingBeside?.cancel()
        _left.value = null
        _rooms.value = ChatsRead.NotAsked
        _notes.value = ChatsRead.NotAsked
        _agent.value = ChatsRead.NotAsked
        _names.value = emptyList()
        _namesRead.value = false
        _filter.value = null
        _starting.value = emptySet()
        _removing.value = null
        _removeResult.value = ChatRemove.None
        missed.clear()
        _notRefreshed.value = false
        looking?.cancel()
        _lookedAt.value = null
        _otherDeviceSilent.value = false
        _catchingUp.value = null
        closeNewChat()
    }
}
