package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.federation.withServedName
import ai.ciris.mobile.shared.models.federation.memberNames
import ai.ciris.mobile.shared.ui.components.AttHistory
import ai.ciris.mobile.shared.ui.components.HistoryEntry
import ai.ciris.mobile.shared.ui.components.HistoryStep
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.ClientChatApi
import ai.ciris.mobile.shared.api.ClientDrive
import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.PairPhase
import ai.ciris.mobile.shared.models.chat.RoomRosterRead
import ai.ciris.mobile.shared.models.chat.WithdrawEffect
import ai.ciris.mobile.shared.models.chat.pairPhase
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Drives the **user-to-user chat** — a two-member community whose messages ARE
 * CEG attestations (`src/contacts_chat.rs`).
 *
 * The transcript arrives OLDEST FIRST with each row's structural composers
 * already folded into its `status`, so this holds the server's order verbatim
 * and never re-sorts: `asserted_at` is a signed field, and a client that
 * re-ordered on a locally-parsed timestamp would disagree with the other member
 * about what was said when.
 *
 * Two ways in (CSD-091). A PAIR room is opened through `POST /v1/chat` with the
 * contact's key ([enter]); a room of more than two is entered by its id
 * ([enterRoom]) — `GET/POST /v1/chat/{id}/messages` serve N-member rooms
 * (CIRISServer#594) and `POST /v1/chat` is pair-only by construction.
 *
 * @param nodeUrl where the NODE is right now. Every chat route is the node's
 *   (`src/contacts_chat.rs`); on a with-AI install `baseUrl` is the agent
 *   (CIRISAgent#1213). A provider, because the active node can be switched
 *   while this app-scoped model lives. Read ONCE per room, on entering it:
 *   every operation of that room goes to the node it was opened on.
 * @param chat every chat call this view model makes; a fake in tests.
 */
/** One page of a room's file listing, and how many pages the chat reads for its "added a file" rows. */
private const val ROOM_FILE_PAGE = 100
private const val ROOM_FILE_PAGES = 20

/** The open room's own row is read once per this many polls of 5 s, where the room was entered by its id. */
internal const val ROOM_ROW_EVERY = 6

/**
 * The same where a chat stands open with somebody who has no name yet: on a device that was just added the chat is there
 * at once and the name follows about a minute later (server 0.7.9). Sooner in the first two minutes, then as every room.
 */
internal const val UNNAMED_ROW_EVERY = 2
internal const val UNNAMED_SOON_POLLS = 24

/** The line drawn when a chat read or act got no readable answer. Not a node reason id. */
const val CHAT_NO_ANSWER: String = "mobile.chat_no_answer"

/** An act on a message that got no answer: whether it was done is not known. */
private const val ACT_NOT_KNOWN: String = "mobile.data_act_no_answer"

/** The note after a leave that got no answer: not known whether it went through; the room was read again. */
const val LEAVE_UNKNOWN: String = "mobile.chat_leave_unknown"

/** How long a chat may wait on screen before the screen says that it takes long and offers Look again. */
const val WAIT_SAYS_MS: Long = 120_000

class UserChatViewModel(
    apiClient: CIRISApiClient,
    private val nodeUrl: () -> String = { CIRISApiClient.LOCAL_NODE_URL },
    private val chat: ChatApi = ClientChatApi(apiClient),
    /** Which mesh the node is on, read at call time (0.6 is `EDITION_2`). */
    private val edition: () -> ai.ciris.mobile.shared.models.capability.NodeEdition =
        { ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN },
    /** The drive at a given node: the room's files are read from the node the room was opened on, never the active one. */
    private val driveAt: (String) -> DriveApi = { node -> ClientDrive(apiClient, edition) { node } },
    /** The room's own row at a node (`GET /v1/communities/{id}`): who is in it, and what this person calls it. */
    private val roomRow: suspend (node: String, communityId: String) -> ai.ciris.mobile.shared.models.federation.CommunityRoom =
        { node, id -> apiClient.getCommunity(id, node) },
    /** The names this person's contacts go by at a node (key id to name), for the room's member lines. */
    private val contactNames: suspend (node: String) -> Map<String, String> = { node ->
        apiClient.listContacts(node).contacts.mapNotNull { c -> c.aliasOverride?.takeIf { it.isNotBlank() }?.let { c.keyId to it } }.toMap()
    },
    /** `PUT /v1/communities/{id}/name`: this person's own label for the room; null clears it (server 0.6.7+). */
    private val labelRoom: suspend (node: String, communityId: String, name: String?) -> Unit =
        { node, id, name -> apiClient.putRoomName(id, name, node) },
    /** The device holds a flagged message back for its room (`room:moderation`), read at call time. Without it a 0.6 device takes no flag from here. */
    private val moderationServed: () -> Boolean = { false },
    /** The app's one open per contact. The app passes the one People and Chats use; the default is this model's own, and ends with it. */
    opens: ContactOpens? = null,
) : BaseFederationViewModel(apiClient) {

    override val tag: String = "UserChatVM"

    private val opens: ContactOpens = opens
        ?: ContactOpens(find = { node, key -> chat.find(node, key) }, owner = viewModelScope) { node, key, requestId -> chat.open(node, key, requestId) }

    private val _community = MutableStateFlow<ChatCommunity?>(null)
    val community: StateFlow<ChatCommunity?> = _community.asStateFlow()

    /**
     * How many people are in the room, when the room row said so and the
     * transcript cannot: `GET /v1/chat/{id}/messages` carries no roster, and an
     * N-member room is never opened through `POST /v1/chat`, which is the only
     * read that returns one. Null for a pair, whose count is the roster.
     */
    private val _memberCount = MutableStateFlow<Int?>(null)
    val memberCount: StateFlow<Int?> = _memberCount.asStateFlow()

    private val _roster = MutableStateFlow<RoomRosterRead>(RoomRosterRead.NotAsked)

    /**
     * Where the read of this room's own row stands (CSD-110 section 2.3). On 0.6 neither the chat answer nor
     * the transcript carries a roster; the room row does, with the names this person gave the contacts. Not
     * asked on a 0.5 node ([readsRoomRow]), which keeps the roster its chat answer carries.
     */
    val roster: StateFlow<RoomRosterRead> = _roster.asStateFlow()
    private var rosterJob: Job? = null

    /** Nothing read so far names the other person of this chat of two. */
    private fun otherIsUnnamed(): Boolean {
        val read = _roster.value as? RoomRosterRead.Known ?: return true
        return listOfNotNull(read.room.chatWith, roomContactKeyId).none { !read.aliases[it].isNullOrBlank() }
    }

    private fun loadRoster(node: String, communityId: String, epoch: Long, quiet: Boolean = false) {
        if (!readsRoomRow) return
        if (_roster.value !is RoomRosterRead.Known) _roster.value = RoomRosterRead.Loading
        rosterJob?.cancel()
        rosterJob = viewModelScope.launch {
            val room = try { roomRow(node, communityId) } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                PlatformLogger.w(tag, "[roster] room row unavailable: ${e::class.simpleName}")
                null
            }
            // Names are best effort: a failed contacts read leaves every member unnamed, never the room unread.
            val aliases = if (room == null) emptyMap() else try {
                contactNames(node)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                emptyMap()
            }
            if (epoch != entryEpoch) return@launch
            // A quiet read that failed changes nothing: who is in the room is what was last read of it.
            if (room == null && quiet && _roster.value is RoomRosterRead.Known) return@launch
            if (room != null) adopt(room.communityId)
            // The contacts' names win; a member the owner has not saved is named by the room's own entry (0.6.7).
            _roster.value = if (room == null) RoomRosterRead.Failed else RoomRosterRead.Known(room, room.memberNames() + aliases)
        }
    }

    /**
     * Where a PAIR room's two-step join stands (ciris-server 0.5.218,
     * CIRISServer#706), decided by [pairPhase] from `POST /v1/chat`'s answer.
     * [PairPhase.OPEN] for a room of more than two and for every answer from a
     * 0.5.217 node, which never sends `state` — that node behaves as before.
     *
     * Anything but OPEN is NOT an empty room: the screen shows who the room is
     * waiting on, no composer, and no transcript read (the room cannot carry a
     * message until both people are seated, and a read of a room this person
     * is not seated in is a refusal, not a conversation).
     */
    private val _pairPhase = MutableStateFlow(PairPhase.OPEN)
    val pairPhase: StateFlow<PairPhase> = _pairPhase.asStateFlow()

    /**
     * Pair rooms whose invitation THIS session accepted (`POST /v1/chat`
     * answered `accepted`). At 0.5.218 the joiner's next `POST /v1/chat`
     * answers `awaiting_invitation` — the invitation it accepted is no longer
     * pending — and without this the person who just said yes would be told
     * the other side has not opened the room yet.
     */
    private val acceptedHere = mutableSetOf<String>()

    /** The contact of the open pair room, for [recheck]; null for a room of more than two. */
    private var roomContactKeyId: String? = null

    private val _pairKey = MutableStateFlow<ContactOpens.Key?>(null)

    /**
     * Where the request to this pair's other person stands, from the same value their row draws
     * ([ContactOpens.states]). Null for a room of more than two, and before anything was asked.
     */
    val request: StateFlow<ChatRequestState?> = combine(this.opens.states, _pairKey) { all, key -> key?.let { all[it] } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The last Cancel or Try now on that request, made in this visit, that did not go through ([ContactOpens.failedActs]). */
    val requestActFailed: StateFlow<RequestActFailed?> = combine(this.opens.failedActs, _pairKey) { all, key -> key?.let { all[it] } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The entry whose open is being waited for, so one entry never waits twice and publishes twice. */
    private var openAwaited: Long? = null

    /** The line on screen is the last open's: the next one that is answered takes it down. */
    private var openFailed = false

    /** Polls since the open room's own row was read ([ROOM_ROW_EVERY]). */
    private var rowTicks = 0

    private val _messages = MutableStateFlow<List<CegChatMessage>>(emptyList())
    val messages: StateFlow<List<CegChatMessage>> = _messages.asStateFlow()

    /**
     * The room's own files, for the "added a file" rows. Read after the
     * transcript, from the same node. A failed read leaves this empty and
     * draws no file rows: the transcript says nothing about files, so an
     * absent row is not a claim that none were added.
     */
    private val _roomFiles = MutableStateFlow<List<DriveEntry>>(emptyList())

    /** The transcript with the room's added files placed in time ([roomTimeline]). */
    val timeline: StateFlow<List<RoomRow>> = combine(_messages, _roomFiles, _community, _roster) { m, f, c, r ->
        val room = c?.communityId
        val row = (r as? RoomRosterRead.Known)?.room
        val own = row?.let { it.members.filter { k -> k.isMe }.map { k -> k.keyId } + listOfNotNull(it.myKeyId) }.orEmpty()
        if (room == null) m.map { RoomRow.Message(it) } else roomTimeline(room, m, f, own.filter { it.isNotBlank() }.toSet())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * WHAT THE NODE REFUSED TO TAKE (CIRISClient#371). A send the node refuses wrote nothing, and the words
     * used to go back to the composer under a banner, or (before 0.6.7's retry) simply vanish. They are held
     * here, per room, and drawn in the conversation as "Not sent" with the node's reason, a "Try again" and a
     * "Remove". Kept for the life of the view model: leaving the room and coming back shows them again.
     */
    private val _unsentAll = MutableStateFlow<List<UnsentMessage>>(emptyList())

    /**
     * The node said this person is no longer in the open room: [ROOM_LEFT] or [ROOM_REMOVED], whichever it
     * answered (server 0.6.10), from a read or from a send. Final: the room is not read again by itself and no
     * held message is tried again. Null while the person is in the room, as far as this device was told.
     */
    private val _roomGone = MutableStateFlow<String?>(null)
    val roomGone: StateFlow<String?> = _roomGone.asStateFlow()

    /** This room's unsent messages, oldest first. */
    val unsent: StateFlow<List<UnsentMessage>> = combine(_unsentAll, _community) { all, c ->
        val room = c?.communityId
        if (room == null) emptyList() else all.filter { it.roomId == room }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var unsentSeq = 0

    private fun hold(roomId: String, body: String, attached: AttachedFile?, e: NodeRefusal?, sending: Boolean, replyTo: String? = null): String {
        unsentSeq += 1
        val id = "u$unsentSeq"
        _unsentAll.value = _unsentAll.value + UnsentMessage(
            id = id, roomId = theOneId(roomId), body = body, attached = attached,
            reasonId = e?.reasonId ?: CHAT_NO_ANSWER, detail = e?.takeIf { it.reasonId != null && !roomIsGone(it.reasonId) }?.detail, sending = sending,
            replyTo = replyTo,
        )
        return id
    }

    private fun markUnsent(id: String, reasonId: String?, detail: String?) {
        _unsentAll.value = _unsentAll.value.map {
            if (it.id == id) it.copy(reasonId = reasonId ?: CHAT_NO_ANSWER, detail = detail.takeIf { reasonId != null && !roomIsGone(reasonId) }, sending = false) else it
        }
    }

    private fun dropUnsent(id: String) {
        _unsentAll.value = _unsentAll.value.filterNot { it.id == id }
    }

    /**
     * A Replace that got no answer, or was refused with [refused], and whose words found no room in the box: the person
     * was in another chat, or had begun something else in this one. It is no message, so it is no "Not sent" row.
     */
    private class UndoneEdit(val roomId: String, val message: CegChatMessage, val text: String, val refused: NodeRefusal?)

    private val undoneEdits = mutableListOf<UndoneEdit>()

    /** An [UndoneEdit] of the open chat goes back into its empty box, with the message it changes and what became of it. */
    private fun giveBackEdit() {
        if (_draft.value.isNotBlank() || _editing.value != null || _attached.value != null) return
        val edit = undoneEdits.firstOrNull { theOneId(it.roomId) == _community.value?.communityId } ?: return
        undoneEdits -= edit
        _editing.value = edit.message
        _draft.value = edit.text
        if (edit.refused != null) recordRefusal("send", edit.refused) else _reviseNote.value = "mobile.chat_send_unknown"
    }

    /** "Remove": the held words are let go. Nothing was written, so nothing is withdrawn. */
    fun removeUnsent(id: String) {
        if (_unsentAll.value.firstOrNull { it.id == id }?.sending == true) return
        dropUnsent(id)
    }

    /**
     * "Try again": the same words to the same room. A refusal keeps the row with the new reason. No answer at
     * all leaves it "Not sent" with the no-answer sentence and reads the room again, because the message may
     * have landed: the person looks before pressing again, and nothing is sent again by itself.
     */
    fun retryUnsent(id: String) {
        val u = _unsentAll.value.firstOrNull { it.id == id } ?: return
        if (u.sending || u.final || _roomGone.value != null) return
        if (_community.value?.communityId != u.roomId || _pairPhase.value != PairPhase.OPEN) return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        _unsentAll.value = _unsentAll.value.map { if (it.id == id) it.copy(sending = true) else it }
        viewModelScope.launch {
            try {
                sendWithRetry {
                    if (u.attached != null) chat.sendAttachment(node, u.roomId, u.body, u.attached.attestationId)
                    else if (u.replyTo != null) chat.reply(node, u.roomId, u.body, u.replyTo)
                    else chat.send(node, u.roomId, u.body)
                }
                dropUnsent(id)
                loadMessages(node, u.roomId, epoch, quiet = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                PlatformLogger.w(tag, "[send again] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                markUnsent(id, e.reasonId, e.detail)
                if (e.reasonId == null) loadMessages(node, u.roomId, epoch, quiet = true)
            } catch (e: Exception) {
                PlatformLogger.e(tag, "[send again] ${errorForLog(e)}")
                markUnsent(id, null, null)
                loadMessages(node, u.roomId, epoch, quiet = true)
            }
        }
    }

    // ── What this person calls the room (CIRISClient#380) ─────────────────────

    private val _roomRename = MutableStateFlow<ai.ciris.mobile.shared.ui.primitives.LabelRename?>(null)
    /** The room's rename sheet; null when closed. */
    val roomRename: StateFlow<ai.ciris.mobile.shared.ui.primitives.LabelRename?> = _roomRename.asStateFlow()

    /**
     * Whether "Rename" is offered: a room of more than two whose own row carries `label` (the node takes one,
     * 0.6.7+). A two-person chat is named by renaming the person, on People.
     */
    fun canRenameRoom(): Boolean = (_roster.value as? RoomRosterRead.Known)?.room?.let { roomTakesLabel(it) } == true

    fun startRoomRename() {
        val room = (_roster.value as? RoomRosterRead.Known)?.room?.takeIf { roomTakesLabel(it) } ?: return
        _roomRename.value = ai.ciris.mobile.shared.ui.primitives.LabelRename(target = room.communityId, who = room.name, draft = room.label.orEmpty())
    }

    fun editRoomRename(text: String) {
        _roomRename.value = _roomRename.value?.takeIf { !it.saving }?.copy(draft = text, refusal = null) ?: _roomRename.value
    }

    fun cancelRoomRename() {
        if (_roomRename.value?.saving != true) _roomRename.value = null
    }

    /** The label stays on this node; the room's shared name is its founding's. The room row is read again on success. */
    fun saveRoomRename() {
        val r = _roomRename.value?.takeIf { !it.saving } ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        _roomRename.value = r.copy(saving = true, refusal = null)
        viewModelScope.launch {
            try {
                labelRoom(node, r.target, r.draft.trim().takeIf { it.isNotEmpty() })
                if (epoch != entryEpoch) return@launch
                _roomRename.value = null
                loadRoster(node, r.target, epoch)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (epoch != entryEpoch) return@launch
                val reason = (e as? NodeRefusal)?.reasonId
                PlatformLogger.w(tag, "[room rename] not saved reason_id=${reason ?: "<none>"}")
                _roomRename.value = r.copy(saving = false, refusal = reason ?: CHAT_NO_ANSWER)
            }
        }
    }

    /** True once a transcript load has completed — tells "empty" from "not asked yet". */
    private val _transcriptLoaded = MutableStateFlow(false)
    val transcriptLoaded: StateFlow<Boolean> = _transcriptLoaded.asStateFlow()

    private val _readBefore = MutableStateFlow(false)

    /** A read of this visit has come to an end, whatever it came to: only the next one reads the room "again". */
    val readBefore: StateFlow<Boolean> = _readBefore.asStateFlow()

    /** The draft the composer is holding. Owned here so a refusal does not eat it. */
    private val _draft = MutableStateFlow("")
    val draft: StateFlow<String> = _draft.asStateFlow()

    /** Something here is typed, picked or held and not sent: a draft, a changed message, a file, photos, a message that did not leave. */
    val hasUnsent: Boolean
        get() = _draft.value.let { it.isNotBlank() && it != _editing.value?.body } || _attached.value != null ||
            _unsentAll.value.isNotEmpty() || undoneEdits.isNotEmpty() || photosOf.values.any { it.photos.value.isNotEmpty() || it.reading.value > 0 }

    /** The chats a message is on its way in, by room id: one at a time in each, and no other chat waits for it. */
    private val _sendingIn = MutableStateFlow<Set<String>>(emptySet())

    /** A message is on its way in the chat on screen: its box and its Send wait for it. */
    val sending: StateFlow<Boolean> = combine(_sendingIn, _community) { rooms, open -> open != null && open.communityId in rooms }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private fun sendingHere(): Boolean = _community.value?.let { it.communityId in _sendingIn.value } == true

    /**
     * The node's typed `reason_id` for the last refusal on this surface.
     *
     * `chat.not_a_contact`, `chat.not_a_member` (from CIRISServer 0.7.7;
     * an older node's detail instead) and `chat.message_too_large` all arrive as
     * red text otherwise, and each names a different next move. An empty
     * message is never sent ([send] returns on a blank draft), so there is no
     * `chat.empty_message` to key.
     */
    /**
     * 0.6: the opener's `POST /v1/chat` answered `invitation_refused`: the room
     * exists but the other person was not invited, so nothing sent here reaches
     * them. Held for the room, not cleared by a send (CIRISServer d05e8183).
     */
    private val _inviteNotSent = MutableStateFlow<String?>(null)
    val inviteNotSent: StateFlow<String?> = _inviteNotSent.asStateFlow()

    private val _refusalReasonId = MutableStateFlow<String?>(null)
    val refusalReasonId: StateFlow<String?> = _refusalReasonId.asStateFlow()

    /** The node's English fallback for the last refusal, or null. */
    private val _refusalDetail = MutableStateFlow<String?>(null)
    val refusalDetail: StateFlow<String?> = _refusalDetail.asStateFlow()

    /** The refusal on the screen answers Leave, not the room's read or the request to open it: what the room says of itself stands. */
    private val _leaveRefused = MutableStateFlow(false)
    val leaveRefused: StateFlow<Boolean> = _leaveRefused.asStateFlow()

    /**
     * **THE PUBLICATION GUARD. Nothing may write [_community] or [_messages]
     * without checking it.**
     *
     * The synchronous reset in [enter] closes the case where a room is entered
     * AFTER a previous one settled. It does nothing for the case where two
     * entries are IN FLIGHT AT ONCE: open A, open B before A's `startChat`
     * round-trip returns, and A's late response publishes over B — after B is
     * already the visible conversation. `send()` addresses `_community.value`,
     * so the draft the user typed under B's name is then signed, promoted to the
     * community tier and replicated into the room with A. A message is an
     * attestation: there is no unsend. The transcript load has the same shape and
     * would paint A's history under B's header.
     *
     * An open is never cancelled for this: it goes on in [ContactOpens], and a late answer
     * is known there and discarded here. Cancelling [entryJob] ends only the waiting. It is
     * the tidy half but CANNOT be the correctness half —
     * cancellation is cooperative, so a job already past its last suspension
     * point still runs to its assignment. So every publication is gated on this
     * counter instead: each [enter] / [refresh] takes a ticket, and a result
     * whose ticket is no longer current is DISCARDED rather than published.
     *
     * Confined to the main dispatcher by `viewModelScope`, so a plain `Long` is
     * sufficient — every read and write happens on one thread.
     *
     * The chat calls go through [ChatApi], which a test can fake
     * (`UserChatViewModelTest`); the race itself is still not driven there —
     * the guard is small and the invariant is written HERE, at the thing it
     * protects, rather than only in a test file.
     */
    private var entryEpoch: Long = 0L

    /** The entry's waiting and its transcript read, cancelled when a newer one supersedes it; never the open itself. */
    private var entryJob: Job? = null

    /**
     * The node the open room lives on, captured ONCE on entering it
     * (Codex, PR #126). The provider answers "where is the node NOW", and the
     * active node can be switched while `open()` is suspended; reading it per
     * operation opened the room on A and then read and SENT on B. Every
     * operation of a room — open, transcript, refresh, send — uses this.
     */
    private var roomNodeUrl: String? = null

    private val _page = MutableStateFlow<ChatPage?>(null)

    /**
     * **The page everything here is about.** One view model serves every chat, and a page is drawn once before it has
     * entered its own: until then all of this, the names, the messages, the draft and the room a send goes to, is still
     * the chat before. So a page takes nothing from here while this is not itself. Set in the same step as the reset of
     * an entry, after it.
     */
    val page: StateFlow<ChatPage?> = _page.asStateFlow()

    /** Take a ticket; every later publication must still hold the current one. */
    private fun nextEpoch(): Long {
        _left.value = null
        entryEpoch += 1
        // The last entry's own asks: their answers would be dropped, and this entry's must not wait for them. The
        // recheck is let go of and not cancelled: on a 0.5 node it is a POST.
        polling?.cancel()
        rechecking = null
        return entryEpoch
    }

    /**
     * Enter the room with [contactKeyId], then load the transcript.
     *
     * # It looks, and never founds
     *
     * The open used to be `POST /v1/chat`, which opens the chat that is there and FOUNDS one, with an invitation to the
     * person, where there is none. A tap on a contact whose chat had not reached this device yet invited somebody. Now it
     * asks whether there is a chat ([ContactOpens.look]) and enters that one by its id. Where there is none, or nobody
     * can say, the screen says that ([looked]) and starting one is a press with its own sheet (CSD-110).
     *
     * The answer names the chat; [communityId] is what the caller's list had and is only used where the look could not
     * tell. The composer is live from the first frame and a message is an attestation, with no unsend, so nothing is
     * addressed before the room is known.
     *
     * The reset below is SYNCHRONOUS and happens before the first suspension
     * point: between navigating and `startChat` returning there is a window in
     * which the composer is live, and a stale [_community] in that window is
     * the same wrong-room send by another route.
     */
    fun enter(communityId: String, contactKeyId: String, accept: String? = null) {
        // Both of these are SYNCHRONOUS and happen before any suspension point.
        val epoch = nextEpoch()
        entryJob?.cancel()
        val node = nodeUrl()
        // The same person's chat is the same chat, whatever room the caller's list named.
        if (roomContactKeyId != contactKeyId || roomNodeUrl != node || _community.value == null) resetIfAnotherRoom(communityId)
        beginVisit()
        roomNodeUrl = node
        roomContactKeyId = contactKeyId
        opens.forgetFailedActs()
        _pairKey.value = ContactOpens.Key(node, contactKeyId)
        // A pair's count is the roster POST /v1/chat returns, never a room's.
        _memberCount.value = null
        _page.value = ChatPage(communityId, contactKeyId)
        entryJob = viewModelScope.launch {
            clearRefusal()
            if (accept != null && !sayYes(node, contactKeyId, epoch, accept, communityId)) return@launch
            lookFor(node, contactKeyId, epoch, communityId)
        }
    }

    /**
     * The contact of this chat was removed, here or on another device, and the chat stays: it is a room now. The one on
     * screen goes on as it is, its words, draft and sends untouched; one that is not open is entered by its id. Nothing
     * asks for the person again: `POST /v1/chat` founds and invites, and would ask them back. [onScreen] is false where
     * the chat is only being opened now: what its last visit read is not this one's answer, so it is read again.
     */
    fun contactEnded(communityId: String, contactKeyId: String, name: String, memberCount: Int?, onScreen: Boolean = true) {
        val open = _community.value
        if (open != null && roomContactKeyId == contactKeyId && roomNodeUrl == nodeUrl()) {
            roomContactKeyId = null
            _pairKey.value = null
            _following.value = false
            _looked.value = null
            endWait()
            _inviteNotSent.value = null
            val waited = _pairPhase.value != PairPhase.OPEN
            if (!onScreen) beginVisit()
            if (waited || !onScreen) {
                _pairPhase.value = PairPhase.OPEN
                refresh()
            }
            endedRooms[contactKeyId] = open.communityId
            _page.value = ChatPage(communityId, contactKeyId)
            PlatformLogger.i(tag, "[contactEnded] the open chat goes on as a room")
        } else {
            // The room the node answered for them, where this chat was open; a contact row can name another, or none.
            (endedRooms[contactKeyId] ?: communityId).takeIf { it.isNotBlank() }?.let { enterById(theOneId(it), name, memberCount, ChatPage(communityId, contactKeyId)) }
        }
    }

    /** Contact key to the room their chat was in when they stopped being a contact. */
    private val endedRooms = mutableMapOf<String, String>()

    /**
     * Look again at a chat that waits, or that was not there: a no-op for an open one, whose [poll] reads it. Founds
     * nothing. On a 0.5 node a waiting chat is finished by asking, and is asked ([OpenWhy.FINISH]). The screen asks this
     * by itself, so what is drawn stays until the answer is here; [lookNow] is the same look, asked by the person.
     */
    fun recheck(): Job? = lookWhereItStands(quiet = true)

    private fun lookNow(): Job? = lookWhereItStands(quiet = false)

    private fun lookWhereItStands(quiet: Boolean): Job? {
        if (!waits()) return null
        val contact = roomContactKeyId ?: return null
        val node = roomNodeUrl ?: return null
        val epoch = entryEpoch
        // One at a time: the ask that is out for this entry is the answer to this one (CIRISClient#647).
        rechecking?.takeIf { it.isActive }?.let {
            if (!quiet && openAwaited == epoch) _loading.value = true
            return it
        }
        return viewModelScope.launch {
            if (opens.finishes(node, contact)) askFor(node, contact, epoch, OpenWhy.FINISH, quiet)
            else lookFor(node, contact, epoch, _community.value?.communityId.orEmpty(), quiet)
        }.also { rechecking = it }
    }

    private fun waits(): Boolean = _pairPhase.value != PairPhase.OPEN || _following.value || _looked.value != null

    /** "Look again": the wait it answers begins anew. */
    fun lookAgain() {
        beginWait()
        lookNow()
    }

    /**
     * "Try again" under a request that did not leave, or may not have. The person made that request, so this one sends it.
     * Where they made none it looks. A no-op in a room of more than two. The look the screen asks for by itself may be out:
     * it sends nothing, and the press waits for it.
     */
    fun requestAgain() {
        val contact = roomContactKeyId ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        val look = rechecking?.takeIf { it.isActive }
        if (openAwaited == epoch && look == null) return
        // One the node keeps is tried now; what it says next is the same line.
        if (request.value?.nodeRequestId != null) { opens.tryAgain(node, contact, OpenWhy.RETRY); return }
        val made = request.value?.canRetry == true
        clearRefusal()
        if (look != null) _loading.value = true
        viewModelScope.launch {
            look?.join()
            if (epoch != entryEpoch) return@launch
            // The look may have found the chat, or a second press come after one that is answered: then nothing is sent.
            if (!made) lookFor(node, contact, epoch, "") else if (request.value?.canRetry == true) askFor(node, contact, epoch, OpenWhy.RETRY)
        }
    }

    private val _looked = MutableStateFlow<FoundChat?>(null)

    /** There is no chat to show with this person, and why: none, not known, or this device is still getting them. */
    val looked: StateFlow<FoundChat?> = _looked.asStateFlow()

    private val _waitedLong = MutableStateFlow(false)

    /** What is on screen has waited [WAIT_SAYS_MS]: the screen says so, and offers Look again (CSD-091 section 2.3). */
    val waitedLong: StateFlow<Boolean> = _waitedLong.asStateFlow()
    private var waiting: Job? = null

    private fun beginWait() {
        waiting?.cancel()
        _waitedLong.value = false
        waiting = viewModelScope.launch {
            kotlinx.coroutines.delay(WAIT_SAYS_MS)
            _waitedLong.value = true
        }
    }

    private fun endWait() {
        waiting?.cancel()
        waiting = null
        _waitedLong.value = false
    }

    private val _following = MutableStateFlow(false)

    /**
     * The node keeps this pair's request and has no room yet (202, `community_id: null`): [request] says where it stands,
     * and the screen asks again as it does for a room that waits ([recheck]).
     */
    val following: StateFlow<Boolean> = _following.asStateFlow()

    fun cancelRequest() {
        opens.cancel(roomNodeUrl ?: return, roomContactKeyId ?: return)
    }

    private val _readFailed = MutableStateFlow(false)
    /** The line on screen is the room's own read, refused or not answered: Try again reads it once more. */
    val readFailed: StateFlow<Boolean> = _readFailed.asStateFlow()

    /** "Try again" under a read that failed: [refresh], without the line it answers. */
    fun readAgain() {
        clearRefusal()
        refresh()
    }

    /** The app is in front again: a chat that waits is looked at now, not at the next tick. */
    fun onAppForeground() { recheck() }

    /** The [recheck] that is out; another entry lets go of it ([nextEpoch]). */
    private var rechecking: Job? = null

    /** Whether the answer of an ask that began under [epoch] may still be drawn. */
    private fun stands(contactKeyId: String, epoch: Long, operation: String): Boolean {
        if (epoch != entryEpoch) {
            // A newer room was entered while this one was opening. Publishing now, an answer or a refusal, is
            // the wrong-room send. The contact's own state has it (ContactOpens).
            PlatformLogger.i(tag, "[$operation] discarding a stale open (epoch $epoch != $entryEpoch)")
            return false
        }
        // The contact ended while this was out ([contactEnded]): the room on screen is that chat, and stays.
        return roomContactKeyId == contactKeyId
    }

    private suspend fun <T> awaited(epoch: Long, quiet: Boolean = false, ask: suspend () -> T): T {
        openAwaited = epoch
        if (!quiet) _loading.value = true
        return try { ask() } finally {
            if (openAwaited == epoch) openAwaited = null
            // A newer entry owns the spinner.
            if (epoch == entryEpoch) _loading.value = false
        }
    }

    /**
     * The person confirmed the sheet that accepts [proposalId], their invitation to [room] (CSD-005 `accept`). That one
     * invitation is accepted and nothing else is asked: `POST /v1/chat` would accept whichever it found, or found a chat.
     */
    private suspend fun sayYes(node: String, contactKeyId: String, epoch: Long, proposalId: String, room: String): Boolean {
        // One yes per confirm: the screen can enter the same chat again.
        val failed = awaited(epoch) { opens.sayYes(node, contactKeyId, room, proposalId) { chat.accept(node, proposalId) } } ?: return true
        // It may have been taken: what there is, is looked at. A no is said.
        val refused = (failed as? NodeRefusal)?.takeIf { it.reasonId != null }
        PlatformLogger.w(tag, "[accept] ${refused?.reasonId ?: "no answer"}")
        if (refused != null && epoch == entryEpoch) { openFailed = true; recordRefusal("accept", refused) }
        return refused == null
    }

    /**
     * Is there a chat with this person: enter it, or say what there is instead. Published only under [epoch]. [quiet]:
     * the screen asks by itself, and what is drawn stays until the answer is here.
     */
    private suspend fun lookFor(node: String, contactKeyId: String, epoch: Long, listed: String, quiet: Boolean = false) {
        // This entry is already waiting for an answer that is out.
        if (openAwaited == epoch) return
        val waited = waits()
        val (outcome, found) = awaited(epoch, quiet) {
            // A request the person has just made is out: its answer names the chat. Where it names none, what there is, is
            // looked at.
            opens.joinRunning(node, contactKeyId)?.let { it to null } ?: (null to opens.look(node, contactKeyId))
        }
        if (outcome != null) return publish(node, contactKeyId, epoch, OpenWhy.NEW_CHAT.word, outcome)
        if (found == null || !stands(contactKeyId, epoch, "look")) return
        val asked = opens.states.value[ContactOpens.Key(node, contactKeyId)]
        val open = _community.value
        // Said yes to, or waiting on the other side's start: a look sees only that somebody is missing.
        val step = asked?.takeIf { it.stage == RequestStage.WAITING_FOR_THEM }?.phase ?: PairPhase.WAITING_FOR_THEM
        if (step == PairPhase.JOINING) asked?.roomId?.let { acceptedHere += it }
        // What is known of a chat the look says nothing about: its request waits, or it is a chat like any other.
        val known = if (asked?.stage == RequestStage.WAITING_FOR_THEM) step else PairPhase.OPEN
        fun room(id: String) = open?.takeIf { theOneId(id) == it.communityId } ?: ChatCommunity(communityId = id)
        when {
            found.state == ChatWithPerson.CHAT -> show(node, epoch, room(found.communityId!!), PairPhase.OPEN)
            found.state == ChatWithPerson.WAITING_FOR_THEM -> {
                _inviteNotSent.value = asked?.takeIf { it.stage == RequestStage.NOT_SENT }?.reasonId
                show(node, epoch, room(found.communityId!!), step)
            }
            found.state == ChatWithPerson.ACCEPTED -> show(node, epoch, room(found.communityId!!), PairPhase.JOINING)
            // They said yes to an invitation, and the room is not here yet.
            step != PairPhase.WAITING_FOR_THEM && asked?.roomId != null -> show(node, epoch, room(asked.roomId), step)
            // Their request is on its way, or did not go: that line, and what can be done about it.
            asked != null && asked.stage != RequestStage.OPEN && asked.stage != RequestStage.WAITING_FOR_THEM -> { _looked.value = null; _following.value = true }
            // A chat already open is not taken away by an answer that says nothing about it: it is read by its id, or
            // goes on waiting where its request is known to wait.
            found.state == ChatWithPerson.NOT_KNOWN && open != null -> if (!waits()) show(node, epoch, open, known)
            // A list named the room: reading it founds nothing, and the read says what it is.
            found.state == ChatWithPerson.NOT_KNOWN && listed.isNotBlank() -> show(node, epoch, ChatCommunity(communityId = listed), known)
            else -> { _following.value = false; _looked.value = found }
        }
        if (waits()) { if (!waited || waiting == null) beginWait() } else endWait()
    }

    /** Send the request ([ContactOpens.open]), and enter what it answers. Published only under [epoch]. */
    private suspend fun askFor(node: String, contactKeyId: String, epoch: Long, why: OpenWhy, quiet: Boolean = false) {
        if (openAwaited == epoch) return
        val outcome = awaited(epoch, quiet) { opens.open(node, contactKeyId, why) }
        // Nothing was sent, because their own invitation is here: that is what there is to show, and no request is on its way.
        if (outcome == OpenOutcome.NotAsked && stands(contactKeyId, epoch, why.word)) return lookFor(node, contactKeyId, epoch, "", quiet)
        publish(node, contactKeyId, epoch, why.word, outcome)
    }

    private suspend fun show(node: String, epoch: Long, room: ChatCommunity, phase: PairPhase) {
        _looked.value = null
        _following.value = false
        adopt(room.communityId)
        _community.value = room
        _pairPhase.value = phase
        if (phase == PairPhase.OPEN) _inviteNotSent.value = null
        if (openFailed) {
            openFailed = false
            clearRefusal()
        }
        loadRoster(node, room.communityId, epoch)
        if (phase != PairPhase.OPEN) {
            // Not an empty room and not a refused read: nothing to read yet.
            _messages.value = emptyList()
            _roomFiles.value = emptyList()
            _transcriptLoaded.value = false
        } else loadMessages(node, room.communityId, epoch)
    }

    /** What an answered request says, on screen. */
    private suspend fun publish(node: String, contactKeyId: String, epoch: Long, operation: String, outcome: OpenOutcome) {
        if (!stands(contactKeyId, epoch, operation)) return
        val opened = when (outcome) {
            is OpenOutcome.Answered -> outcome.community
            is OpenOutcome.Refused -> { openFailed = true; recordRefusal("startChat", outcome.refusal); return }
            is OpenOutcome.NoAnswer -> { openFailed = true; noAnswer(); return }
            OpenOutcome.Dropped, OpenOutcome.NotAsked -> return
        }
        if (openFailed) {
            openFailed = false
            clearRefusal()
        }
        _looked.value = null
        _following.value = opened.communityId.isBlank()
        if (_following.value) { if (waiting == null) beginWait(); return }
        // The node can answer another room for the same person than the one on screen: it is their one chat, and what
        // the person had there stays.
        adopt(opened.communityId)
        if (opened.state == ChatCommunity.STATE_ACCEPTED) acceptedHere += opened.communityId
        val phase = opened.pairPhase(acceptedHere = opened.communityId in acceptedHere)
        _community.value = opened
        _inviteNotSent.value = opened.invitationRefused?.let { it.reasonId ?: ContactOpens.NO_BINDING_KEY }
        _pairPhase.value = phase
        loadRoster(node, opened.communityId, epoch)
        PlatformLogger.i(
            tag,
            "[$operation] community=${opened.communityId.take(24)}… fresh=${opened.freshlyCreated} " +
                "state=${opened.state ?: "<none>"} phase=$phase",
        )
        if (phase == PairPhase.OPEN) {
            endWait()
            loadMessages(node, opened.communityId, epoch)
        } else {
            if (waiting == null) beginWait()
            // Not an empty room and not a refused read: nothing to read yet.
            _messages.value = emptyList()
            _roomFiles.value = emptyList()
            _transcriptLoaded.value = false
        }
    }

    /**
     * Enter a room of more than two BY ITS ID — no `POST /v1/chat`, which is
     * pair-only (`start_chat`: "the two-member community for (owner, contact)")
     * and would refuse or, worse, open a pair with whoever's key was passed.
     * `GET /v1/chat/{id}/messages` reads an N-member room (CIRISServer#594):
     * persist's admission is the membership gate, and a non-member is refused
     * `chat.not_a_member`, which renders as a refusal and not as an empty room.
     *
     * [name] and [memberCount] come from the room row (`GET /v1/communities`):
     * the transcript carries no roster, so the header is told what the list
     * knew. The same epoch guard as [enter] applies — a late transcript for a
     * room the person has since left is discarded, never painted.
     */
    fun enterRoom(communityId: String, name: String, memberCount: Int?, files: Boolean = true) =
        enterById(theOneId(communityId), name, memberCount, ChatPage(communityId, contactKeyId = null), files)

    private fun enterById(communityId: String, name: String, memberCount: Int?, page: ChatPage, files: Boolean = true) {
        val epoch = nextEpoch()
        entryJob?.cancel()
        resetIfAnotherRoom(communityId)
        beginVisit()
        val node = nodeUrl()
        roomNodeUrl = node
        roomContactKeyId = null
        _pairKey.value = null
        // A room of more than two is founded and joined through CSD-102's
        // routes; by the time it is listed, it is a room.
        _pairPhase.value = PairPhase.OPEN
        _memberCount.value = memberCount
        _community.value = ChatCommunity(communityId = communityId, communityName = name)
        _page.value = page
        loadRoster(node, communityId, epoch)
        PlatformLogger.i(tag, "[enterRoom] community=${communityId.take(24)}… members=${memberCount ?: "?"}")
        entryJob = viewModelScope.launch {
            clearRefusal()
            loadMessages(node, communityId, epoch, files = files)
        }
    }

    /** An id this chat had, to the id it goes by now ([adopt]): an act that began under the old one ends in the same chat. */
    private val nowKnownAs = mutableMapOf<String, String>()

    private fun theOneId(id: String): String = nowKnownAs[id] ?: id

    /**
     * **The chat on screen goes by another id** (CSD-091 section 2.3): a node that keeps one chat per person can answer an
     * open, a read or a send with the id of the room the chat is in now. It is the same chat, so nothing on screen
     * changes: the words, the draft, the attachment and the messages held as not sent stay, and what is asked next
     * names the new id.
     */
    private fun adopt(id: String) {
        val open = _community.value ?: return
        val old = open.communityId
        if (id.isBlank() || id == old) return
        for ((from, to) in nowKnownAs.toMap()) if (to == old) nowKnownAs[from] = id
        nowKnownAs[old] = id
        nowKnownAs.remove(id)
        _unsentAll.value = _unsentAll.value.map { if (it.roomId == old) it.copy(roomId = id) else it }
        if (old in _sendingIn.value) _sendingIn.value = _sendingIn.value - old + id
        for ((contact, room) in endedRooms.toMap()) if (room == old) endedRooms[contact] = id
        if (old in acceptedHere) acceptedHere += id
        _community.value = open.copy(communityId = id)
        PlatformLogger.i(tag, "[adopt] the open chat goes by another id now")
    }

    /** SYNCHRONOUS, before any suspension point — see [enter]. */
    private fun resetIfAnotherRoom(communityId: String) {
        if (_community.value?.communityId != theOneId(communityId)) {
            _community.value = null
            openFailed = false
            _following.value = false
            _looked.value = null
            endWait()
            _readFailed.value = false
            rosterJob?.cancel()
            _roster.value = RoomRosterRead.NotAsked
            rowTicks = 0
            // Until the node says otherwise, a new room is not known to be
            // waiting on anyone — and must not inherit the last room's wait.
            _pairPhase.value = PairPhase.OPEN
            _messages.value = emptyList()
            _roomFiles.value = emptyList()
            _transcriptLoaded.value = false
            // The draft belongs to the room it was written in, not to the screen; and so do the message it replaces and
            // the file it carries, which another room does not hold.
            _draft.value = ""
            _editing.value = null
            _replying.value = null
            _attached.value = null
            _inviteNotSent.value = null
            _reviseNote.value = null
            _withdrawEffect.value = null
            _viewerDuties.value = null
            _acceptsAttachments.value = false
            _roomRename.value = null
            _roomGone.value = null
        }
    }

    /**
     * SYNCHRONOUS, on every opening of the screen: what the last visit to this same chat was answered is not this one's
     * answer (CIRISClient#701), so the chat opens as not asked yet and is asked. The room, the draft and the messages held
     * as not sent stay: they are the person's.
     */
    private fun beginVisit() {
        dropReadLine()
        _messages.value = emptyList()
        _roomFiles.value = emptyList()
        _transcriptLoaded.value = false
        _readBefore.value = false
        _pairPhase.value = PairPhase.OPEN
        _following.value = false
        _looked.value = null
        endWait()
        _inviteNotSent.value = null
        _reviseNote.value = null
        _history.value = null
        _roomGone.value = null
    }

    /** The line that a failed read left goes with the read that follows it. One that answers Leave is not the read's, and stays. */
    private fun dropReadLine() {
        if (_readFailed.value && !_leaveRefused.value) clearRefusal()
        _readFailed.value = false
    }

    /**
     * Re-read the transcript for the community currently open — or, for a pair
     * room still joining, ask the node where the join stands ([lookNow]).
     */
    fun refresh() {
        if (waits()) {
            lookNow()
            return
        }
        // A pair whose open got no answer has no room to read: Refresh looks for it. It sends no request.
        val id = _community.value?.communityId ?: return lookOnce()
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        loadRoster(node, id, epoch)
        viewModelScope.launch { loadMessages(node, id, epoch) }
    }

    private fun lookOnce() {
        val contact = roomContactKeyId ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        viewModelScope.launch { lookFor(node, contact, epoch, "") }
    }

    fun setDraft(text: String) {
        _draft.value = text
    }

    private val photosOf = mutableMapOf<String, PhotosToSend>()

    /**
     * The photos chosen for the chat that is open (CSD-091 section 2.6). They are that chat's: another one has its own, and what is on
     * its way goes on when the person looks at another. Null while no chat is open.
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    fun photosToSend(): PhotosToSend? {
        val room = _community.value?.communityId ?: return null
        val node = roomNodeUrl ?: return null
        // By any id this chat had: what was chosen under an old one is still there.
        photosOf.entries.firstOrNull { theOneId(it.key) == room }?.let { return it.value }
        return photosOf.getOrPut(room) {
            PhotosToSend(
                viewModelScope,
                write = { name, type, bytes ->
                    driveAt(node).writeFile(ai.ciris.mobile.shared.models.drive.FileWrite("community", theOneId(room), kotlin.io.encoding.Base64.encode(bytes), type, name))
                },
                sent = { if (theOneId(room) == _community.value?.communityId) refreshRoomFiles() },
            )
        }
    }

    /** Carry [file] on the next send. It must already be in this room's drive; the node refuses otherwise. */
    fun attach(file: AttachedFile) {
        _attached.value = file
    }

    fun clearAttachment() {
        _attached.value = null
    }

    /** See one flagged item: this viewer's own consent, then the transcript again with what it opened. */
    fun reveal(itemId: String) {
        val id = _community.value?.communityId ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        viewModelScope.launch { actOnMessage("reveal", itemId, node, id, epoch) { chat.reveal(node, id, itemId) } }
    }

    /** Whether a flag set here holds the message back ([moderationServed]). */
    val flagsHold: Boolean get() = moderationServed()

    /** Take back the choice to see one held message: held again, for this viewer alone. One step. */
    fun hideAgain(itemId: String) {
        val id = _community.value?.communityId ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        viewModelScope.launch { actOnMessage("hide", itemId, node, id, epoch) { chat.hide(node, id, itemId) } }
    }

    /**
     * A moderator's flag on one message, signed by the person's own key: every
     * reader then sees a notice in its place until they reveal it. The transcript
     * is read again, so the note under the message is the node's.
     */
    fun flagItem(itemId: String, contentClass: String) = moderate(itemId, contentClass)

    /** Lift the live flag, by the version that carries it (`moderation.item_attestation_id`). Its history stays. */
    fun clearFlag(itemId: String) = moderate(itemId, null)

    /** The author's (or a reviewer's) appeal of a flag, by the version that carries it. A reviewer then rules. */
    fun appealFlag(itemId: String, grounds: String) = appeal(itemId, grounds, null)

    /** A reviewer's ruling on a filed appeal: `upheld`, `partial` or `reversed`. */
    fun ruleOnAppeal(itemId: String, outcome: String) = appeal(itemId, null, outcome)

    private fun appeal(itemId: String, grounds: String?, outcome: String?) {
        // 0.6 serves no item routes: the screen draws the items unavailable, and nothing is sent from here either.
        if (onEdition2) return
        val id = _community.value?.communityId ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        viewModelScope.launch {
            actOnMessage(if (grounds != null) "appealFlag" else "ruleOnAppeal", "$itemId ${grounds ?: outcome}", node, id, epoch) {
                chat.appealItem(node, id, itemId, grounds, outcome)
            }
        }
    }

    private fun moderate(itemId: String, contentClass: String?) {
        if (onEdition2 && !flagsHold) return
        val id = _community.value?.communityId ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        viewModelScope.launch {
            actOnMessage(if (contentClass == null) "clearFlag" else "flagItem", "$itemId $contentClass", node, id, epoch) {
                chat.moderateItem(node, id, itemId, contentClass)
            }
        }
    }

    /**
     * Send the draft.
     *
     * A `null` `message` in the response is a SUCCESS — the row landed and only
     * the read-back projection did not resolve — so the draft is cleared and the
     * list refreshed either way. Reporting a failed send there would be a lie
     * about a committed write.
     */
    fun send() {
        // One at a time in a chat: a second press before Send has gone grey is the same message.
        if (sendingHere()) return
        // A pair room that is not open has nobody to carry a message to.
        if (_pairPhase.value != PairPhase.OPEN) return
        val id = _community.value?.communityId ?: return
        // The room's node, captured with the room — never the provider's answer now.
        val node = roomNodeUrl ?: return
        val text = _draft.value
        val editing = _editing.value
        val attached = _attached.value.takeIf { editing == null }
        val answering = _replying.value.takeIf { editing == null }
        val answered = answering?.attestationId
        if (text.isBlank() && attached == null) return
        // Captured at SEND TIME, not at completion. Reading `entryEpoch` after
        // the round-trip compares against whatever room is CURRENT — so a send
        // finishing after the user entered room B passed the guard and painted
        // A's transcript under B's header, while A's completion also cleared
        // B's freshly-typed draft. The message itself still lands in A (the id
        // was captured) — only the local after-effects must be discarded.
        val epochAtSend = entryEpoch
        // The chat it was sent in, left and opened again meanwhile, is still that chat: its box is emptied, its line
        // said and its messages read again. Any other chat is not touched.
        fun here(): Boolean = theOneId(id) == _community.value?.communityId && node == roomNodeUrl
        fun ticket(): Long = if (here()) entryEpoch else epochAtSend
        // What was sent leaves the box. A Replace pressed while it was out has put that message's words there, and they stay.
        fun emptyBox() {
            if (!here()) return
            if (editing == null) _attached.value = null
            if (_replying.value == answering) _replying.value = null
            if (_editing.value == editing) {
                _draft.value = ""
                _editing.value = null
            }
        }
        viewModelScope.launch {
            _sendingIn.value += id
            clearRefusal()
            _reviseNote.value = null
            // The row this send is held in while the node says "not yet", if it came to that.
            var heldId: String? = null
            // Out of the box and into the conversation, once: the box is free for the next message.
            fun moveToConversation(e: NodeRefusal, sending: Boolean) {
                val h = heldId
                if (h != null) {
                    if (!sending) markUnsent(h, e.reasonId, e.detail)
                    return
                }
                heldId = hold(id, text, attached, e, sending, answered)
                emptyBox()
            }
            // No answer after the words left the box: back into the box if it is empty, so the "not known"
            // sentence ("your text is still in the box") stays true and nothing is sent again by itself. Where the
            // box holds the next message, or the person is in another chat, the words stay in this one's
            // conversation with the no-answer sentence, and are not lost. Those of a Replace, refused ones too, wait
            // for this chat's box ([giveBackEdit]).
            fun backToBox(refused: NodeRefusal? = null) {
                val h = heldId
                when {
                    h == null && here() && _draft.value == text -> Unit
                    here() && _draft.value.isBlank() && _attached.value == null && (_editing.value == null || _editing.value == editing) -> {
                        h?.let { dropUnsent(it) }
                        _draft.value = text
                        _attached.value = attached
                        _editing.value = editing
                        _replying.value = answering
                    }
                    h != null -> markUnsent(h, null, null)
                    // On 0.6 the file already stands as its own row: only the words are held.
                    editing == null -> hold(id, text, attached.takeIf { !onEdition2 }, null, sending = false, replyTo = answered)
                    else -> undoneEdits += UndoneEdit(id, editing, text, refused)
                }
            }
            try {
                if (editing != null) {
                    // Replace: a supersede of the original, never a new message.
                    chat.revise(node, id, editing.attestationId, "supersede", body = text)
                    undoneEdits.removeAll { undone -> undone.message.attestationId == editing.attestationId }
                    emptyBox()
                    loadMessages(node, id, ticket(), quiet = true)
                    return@launch
                }
                // On 0.6 the file is already a `file:v1` row in this room (it
                // was written there to be attached) and a message cannot cite
                // it until the rc23 re-pin (`refs.also.cites`); the node would
                // drop `attachment_attestation_id` (CIRISServer#922). So the
                // file stands as its own row, listed beside the messages, and
                // only the words, if any, are sent.
                if (attached != null && edition() == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) {
                    if (text.isNotBlank()) {
                        try {
                            if (answered != null) chat.reply(node, id, text, answered) else chat.send(node, id, text)
                        } catch (e: NodeRefusal) {
                            if (e.statusCode >= 500 && e.reasonId == null) throw e
                            // The words were refused; the file already stands as its own row. Held as not sent.
                            heldId = hold(id, text, null, e, sending = false, replyTo = answered)
                            emptyBox()
                            loadRoomFiles(node, id, ticket())
                            return@launch
                        }
                    }
                    emptyBox()
                    loadMessages(node, id, ticket(), quiet = true)
                    loadRoomFiles(node, id, ticket())
                    return@launch
                }
                val result = try {
                    sendWithRetry(onNotYet = { e -> moveToConversation(e, sending = true) }) {
                        if (attached != null) chat.sendAttachment(node, id, text, attached.attestationId)
                        else if (answered != null) chat.reply(node, id, text, answered)
                        else chat.send(node, id, text)
                    }
                } catch (e: NodeRefusal) {
                    // A status with no reason is "not known" and is handled below. A reason is the node's
                    // answer: nothing was written, and the message stays in the conversation as not sent
                    // (CIRISClient#371), with that reason and a way to try again.
                    if (e.statusCode >= 500 && e.reasonId == null) throw e
                    PlatformLogger.w(tag, "[send] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}; held as not sent")
                    moveToConversation(e, sending = false)
                    // The room is read again after a refused send: whatever refused the words is the room's
                    // state too (a person who left reads "You left this room." on the room, not only on the message).
                    loadMessages(node, id, ticket(), quiet = true)
                    return@launch
                }
                heldId?.let { dropUnsent(it) }
                if (here()) adopt(result.communityId)
                if (heldId == null) emptyBox()
                if (result.message != null) {
                    PlatformLogger.i(tag, "[send] ${result.attestationId.take(24)}… projected")
                } else {
                    PlatformLogger.i(
                        tag,
                        "[send] ${result.attestationId.take(24)}… landed; read-back deferred — refreshing",
                    )
                }
                loadMessages(node, id, ticket(), quiet = true)
            } catch (e: NodeRefusal) {
                if (e.statusCode >= 500 && e.reasonId == null) {
                    backToBox()
                    sendNotKnown(node, id, ticket())
                } else {
                    // Only a Replace comes here: a refused message is held as not sent above.
                    backToBox(e)
                    if (here()) recordRefusal("send", e)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // No answer (a timeout, a dropped connection): the message may have landed.
                PlatformLogger.e(tag, "[send] ${errorForLog(e)}")
                backToBox()
                sendNotKnown(node, id, ticket())
            } finally {
                // Wherever the person is by now: its own chat's, and no other's.
                _sendingIn.value -= theOneId(id)
            }
        }
    }

    /**
     * A send (or a Replace) that got no answer is NOT KNOWN: not "failed", not
     * "refused". The draft stays where it is (nothing is sent again by itself), and
     * the room is read again, since the message may have landed.
     */
    private suspend fun sendNotKnown(node: String, communityId: String, epoch: Long) {
        if (epoch == entryEpoch) _reviseNote.value = "mobile.chat_send_unknown"
        loadMessages(node, communityId, epoch, quiet = true)
    }

    /**
     * Try a send again while the node says "not yet" (CIRISClient#371).
     *
     * Right after a pair-room invitation is accepted the node refuses sends
     * with `community.not_found` until the seat is confirmed, about 25 s in the
     * field report (CIRISServer#960). The send stays "sending" across those
     * tries, and from the first "not yet" the message is in the conversation as
     * "Sending…" ([onNotYet]); if the tries run out it stays there as "Not sent"
     * with the node's reason, so nothing a person typed is lost.
     *
     * Only a refusal is retried. The node refused, so nothing was written and a
     * second try cannot duplicate. A transport failure is NOT retried here: the
     * write may have landed, and trying again could post the message twice.
     * The wait is the node's `Retry-After` when it sent one (at most
     * [SEND_RETRY_AFTER_CAP_S] seconds), else [sendRetryDelayMs].
     */
    private suspend fun <T> sendWithRetry(onNotYet: (NodeRefusal) -> Unit = {}, attempt: suspend () -> T): T {
        var tries = 0
        while (true) {
            try {
                return attempt()
            } catch (e: NodeRefusal) {
                tries += 1
                if (!sendIsRetryable(e) || tries >= SEND_RETRY_TRIES) throw e
                PlatformLogger.i(tag, "[send] not yet (${e.statusCode} ${e.reasonId}); retry $tries")
                onNotYet(e)
                kotlinx.coroutines.delay(sendRetryWaitMs(e.retryAfterSeconds, sendRetryDelayMs))
            }
        }
    }

    /** Between tries. A field, so a test does not wait five real seconds. */
    internal var sendRetryDelayMs: Long = 5_000

    private val _attached = MutableStateFlow<AttachedFile?>(null)
    /** The room file the next send carries, if any. */
    val attached: StateFlow<AttachedFile?> = _attached.asStateFlow()

    private val _acceptsAttachments = MutableStateFlow(false)
    /** The transcript's `accepts_attachments`: an older node would drop the file, so Attach is not offered. */
    val acceptsAttachments: StateFlow<Boolean> = _acceptsAttachments.asStateFlow()

    private val _viewerDuties = MutableStateFlow<List<String>?>(null)
    /** The node's `viewer_duties` for this room, or null when it does not say. */
    val viewerDuties: StateFlow<List<String>?> = _viewerDuties.asStateFlow()

    // ─── History and revisions ─────────────────────────────────────────────────

    private val _history = MutableStateFlow<AttHistory?>(null)
    /** The open History dialog's content, or null when it is closed. */
    val history: StateFlow<AttHistory?> = _history.asStateFlow()

    /**
     * Open [message]'s history: the node's chain when it serves one, otherwise
     * what the row itself records, marked incomplete. Never the details view.
     */
    fun openHistory(message: CegChatMessage) {
        val id = _community.value?.communityId ?: return
        val node = roomNodeUrl ?: return
        // 0.6 retired the history route (a GET on that path is answered 405): the
        // row's own record is shown, marked incomplete, and the node is not asked.
        val own = if (edition() == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2) messageRowHistory(message) else null
        if (own != null) {
            _history.value = own
            return
        }
        _history.value = AttHistory.Loading
        viewModelScope.launch {
            _history.value = try {
                chat.history(node, id, message.attestationId)
                    ?.let { h -> AttHistory.Loaded(h.chain.map { it.toHistoryEntry() }, complete = true) }
                    ?: messageRowHistory(message)
            } catch (e: NodeRefusal) {
                PlatformLogger.w(tag, "[history] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                AttHistory.Failed(e.reasonId ?: e.detail ?: CHAT_NO_ANSWER)
            } catch (e: Exception) {
                PlatformLogger.w(tag, "[history] no answer: ${errorForLog(e)}")
                AttHistory.Failed(CHAT_NO_ANSWER)
            }
        }
    }

    fun closeHistory() {
        _history.value = null
    }

    private val _editing = MutableStateFlow<CegChatMessage?>(null)
    /** The message being replaced: the composer holds its text and Send supersedes it. */
    val editing: StateFlow<CegChatMessage?> = _editing.asStateFlow()

    /** Replace: the composer takes the message's text, and Send writes a supersede. */
    private val _replying = MutableStateFlow<CegChatMessage?>(null)

    /** The message the next one answers. */
    val replying: StateFlow<CegChatMessage?> = _replying.asStateFlow()

    fun startReply(message: CegChatMessage) {
        if (_editing.value != null) cancelEdit()
        _replying.value = message
    }

    fun cancelReply() { _replying.value = null }

    fun startEdit(message: CegChatMessage) {
        _replying.value = null
        _editing.value = message
        _draft.value = message.body
    }

    fun cancelEdit() {
        _editing.value = null
        _draft.value = ""
    }

    /** True on a 0.6 node, read from the conformance probe's edition and never from a version string. */
    val onEdition2: Boolean
        get() = edition() == ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2

    /** Who is in the room is read from the room's own row: on every node but one known to be 0.5, so before the edition is known too. */
    val readsRoomRow: Boolean
        get() = edition() != ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1

    private val _withdrawEffect = MutableStateFlow<WithdrawEffect?>(null)

    private val _reviseNote = MutableStateFlow<String?>(null)
    /**
     * The bundle key of the sentence said AFTER a withdraw or recant, or null. A
     * message withdraw is one step with no question in front of it, so what it
     * did is told once it is done: the sentence follows the transcript's
     * `withdraw_effect`, and an unknown value takes the cautious wording
     * ([WithdrawEffect.messageSentenceKey]).
     */
    val reviseNote: StateFlow<String?> = _reviseNote.asStateFlow()

    fun dismissReviseNote() {
        _reviseNote.value = null
    }

    /**
     * Withdraw or recant one of the owner's messages, in ONE step (the owner's
     * ruling, 2026-12-02: the signer keeps their own copy, which is the way back).
     * The node judges who may (`viewer_ops`) and refuses anyone else; [reason] is
     * a code from [ai.ciris.mobile.shared.models.chat.ChatRevisionReason], or null.
     * A 0.6 node reads no reason from either op, so none is sent there.
     *
     * A write that gets no answer (a timeout, a 5xx with no reason) is NOT KNOWN,
     * never "failed": the room is read again, and what the row says is the answer.
     */
    fun revise(message: CegChatMessage, op: String, reason: String? = null) {
        val id = _community.value?.communityId ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        val sent = if (onEdition2) null else reason
        viewModelScope.launch {
            clearRefusal()
            _reviseNote.value = null
            revising += 1
            try {
                chat.revise(node, id, message.attestationId, op, reason = sent)
                // Said in the visit it was pressed in: another chat's page says nothing of it.
                if (epoch == entryEpoch) _reviseNote.value = when (op) {
                    "withdraw" -> WithdrawEffect.messageSentenceKey(_withdrawEffect.value)
                    "recant" -> "mobile.chat_recant_done"
                    else -> null
                }
                loadMessages(node, id, epoch, quiet = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                if (e.statusCode >= 500 && e.reasonId == null) {
                    if (epoch == entryEpoch) _reviseNote.value = "mobile.chat_revise_unknown"
                    loadMessages(node, id, epoch, quiet = true)
                } else if (epoch == entryEpoch) recordRefusal("revise:$op", e)
            } catch (e: Exception) {
                PlatformLogger.e(tag, "[revise:$op] ${errorForLog(e)}")
                if (epoch == entryEpoch) _reviseNote.value = "mobile.chat_revise_unknown"
                loadMessages(node, id, epoch, quiet = true)
            } finally {
                revising -= 1
            }
        }
    }

    /** Acts on a message in flight, with the read after each; [poll] stands back while there is one. */
    private var revising: Int = 0

    /** Reads of the transcript that are out, the quiet ones included; [poll] stands back while there is one. */
    private var reading: Int = 0

    /** A quiet re-read is out. One at a time. */
    private var polling: Job? = null

    /** Bumped per transcript read, and per read of the room's files: an answer to an older ask is dropped (CIRISClient#647). */
    private var transcriptRequest = 0L
    private var filesRequest = 0L

    /** For [poll]: the files are asked for, and the transcript changed since they were read. */
    private var filesWanted = false
    private var filesOwed = false

    /**
     * The open room re-reads itself (CSD-091): the transcript, read again without the
     * spinner, published only under the same entry and only when it differs from what is
     * shown. Acts only in an OPEN room with no transcript read, send, edit or withdraw in
     * flight, and one poll at a time. A poll that fails or is refused changes NOTHING on
     * screen: no refusal, no detail, the transcript kept. The person's own Refresh is
     * where a failure is reported, and the poll that is answered after it takes that line away.
     *
     * [files] false: nobody sees the chat, only its messages are counted (a call with the chat closed), so its files are not
     * read. Such a read and the open chat's own can be out at once, and one of them waits for the other: what either
     * wants is read.
     */
    fun poll(files: Boolean = true): Job? {
        if (files) filesWanted = true
        polling?.takeIf { it.isActive }?.let { return it }
        // A room this person left or was removed from is not read again by itself: the answer is final.
        if (_roomGone.value != null) return null
        if (_pairPhase.value != PairPhase.OPEN) return null
        if (_loading.value || sendingHere() || revising > 0 || reading > 0) return null
        val id = _community.value?.communityId ?: return null
        val node = roomNodeUrl ?: return null
        val epoch = entryEpoch
        // A room entered by its id can become a contact's chat while it is open, once who invited is proven; and a
        // contact's chat can be open before the contact has a name. It is the same room: its own row is read again now
        // and then, and only its title follows. Never beside a read of it that is out, and part of this quiet read, so
        // the next one waits for it too (CIRISClient#647).
        val unnamed = roomContactKeyId != null && otherIsUnnamed()
        if (roomContactKeyId == null || unnamed) rowTicks++
        val every = if (unnamed && rowTicks <= UNNAMED_SOON_POLLS) UNNAMED_ROW_EVERY else ROOM_ROW_EVERY
        val row = if ((roomContactKeyId == null || unnamed) && rowTicks % every == 0 && rosterJob?.isActive != true) {
            loadRoster(node, id, epoch, quiet = true)
            rosterJob
        } else null
        val request = transcriptRequest
        return viewModelScope.launch {
            try {
                val transcript = chat.transcript(node, id)
                // Another entry, or a read or write that started meanwhile, owns the screen now.
                if (epoch != entryEpoch || _loading.value || sendingHere() || revising > 0 || reading > 0) return@launch
                // Or one that started AND ended meanwhile (a message sent): what it read is newer than this.
                if (request != transcriptRequest) return@launch
                dropReadLine()
                adopt(transcript.communityId)
                val messagesChanged = transcript.messages != _messages.value
                if (messagesChanged) _messages.value = transcript.messages
                if (transcript.viewerDuties != _viewerDuties.value) _viewerDuties.value = transcript.viewerDuties
                if (transcript.acceptsAttachments != _acceptsAttachments.value) _acceptsAttachments.value = transcript.acceptsAttachments
                if (transcript.withdrawEffect != _withdrawEffect.value) _withdrawEffect.value = transcript.withdrawEffect
                // As loadMessages does: a changed transcript may carry a file row the list does not have yet.
                // Part of this quiet read, so the next one waits for it too. A 0.6 transcript has no file rows, so a file
                // added, held or shown again changes nothing in it: there the files are read every time, and a held
                // file's name leaves the open screen with this read.
                if (messagesChanged) filesOwed = true
                if (filesWanted) {
                    filesWanted = false
                    if (filesOwed || onEdition2) { filesOwed = false; loadRoomFiles(node, theOneId(id), epoch) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                PlatformLogger.w(tag, "[poll] quiet read refused: status=${e.statusCode} reason_id=${e.reasonId ?: "<none>"}")
            } catch (e: Exception) {
                PlatformLogger.w(tag, "[poll] quiet read failed: ${e::class.simpleName}")
            } finally {
                row?.join()
            }
        }.also { polling = it }
    }

    // ─── Leaving the room ──────────────────────────────────────────────────────

    private val _leaving = MutableStateFlow(false)
    /** A leave is in flight: Leave is not pressed twice. */
    val leaving: StateFlow<Boolean> = _leaving.asStateFlow()

    private val _left = MutableStateFlow<String?>(null)
    /** The room this person just left (the node answered 200); the screen goes back to the list. */
    val left: StateFlow<String?> = _left.asStateFlow()

    /**
     * Leave the open room: `POST /v1/communities/{id}/leave`, this person's own resignation
     * (`membership:{stage}` attest at stage `resignation`). One step, no sheet: CC's cell is
     * `confirm: false` there, a way out (CSD-091, CSD-102). Offered on every room the app lists,
     * a two-person chat included: a person can always leave a room (the owner's ruling,
     * CIRISServer#1071), so no refusal id is keyed here. A refusal is drawn by its id, with the
     * node's words where it has no sentence; no answer is not a refusal: the room is read again and the note says it is
     * not known whether the leave went through.
     */
    fun leaveRoom() {
        if (_leaving.value) return
        val id = _community.value?.communityId ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        _leaving.value = true
        clearRefusal()
        _reviseNote.value = null
        viewModelScope.launch {
            try {
                chat.leave(node, id)
                PlatformLogger.i(tag, "[leave] left room=${id.take(24)}")
                if (epoch == entryEpoch) _left.value = id
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                if (epoch != entryEpoch) return@launch
                PlatformLogger.w(tag, "[leave] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                if (e.statusCode >= 500) {
                    _reviseNote.value = LEAVE_UNKNOWN
                    refresh()
                } else {
                    _refusalReasonId.value = e.reasonId ?: "mobile.community_act_failed"
                    _refusalDetail.value = e.detail
                    _leaveRefused.value = true
                }
            } catch (e: Exception) {
                if (epoch != entryEpoch) return@launch
                PlatformLogger.w(tag, "[leave] no answer (${e::class.simpleName}): reading the room again")
                _reviseNote.value = LEAVE_UNKNOWN
                refresh()
            } finally {
                _leaving.value = false
            }
        }
    }

    /** Acknowledge a refusal after the user sees it. */
    fun clearRefusal() {
        _refusalReasonId.value = null
        _refusalDetail.value = null
        _leaveRefused.value = false
    }

    // ─── Internals ────────────────────────────────────────────────────────────

    /**
     * Read the transcript for [communityId] and publish it ONLY if [epoch] is
     * still the current entry (see [entryEpoch]) — otherwise A's history paints
     * under B's header.
     *
     * A read the person asks for (opening the chat, Refresh, Try again) begins by dropping the last answer: the room is
     * loading until the node answers, and its old rows are not drawn as that answer (CSD-091, CSD/5 L3). [quiet] is the
     * read after the person's own act (a message sent, one withdrawn): the rows stay while it is out, as in [poll]. One
     * that fails is said and takes the rows away, whoever asked it.
     */
    private suspend fun loadMessages(node: String, asked: String, epoch: Long, quiet: Boolean = false, files: Boolean = true) {
        val communityId = theOneId(asked)
        if (epoch != entryEpoch) return
        val request = ++transcriptRequest
        if (!quiet) {
            _loading.value = true
            dropReadLine()
            _messages.value = emptyList()
            _transcriptLoaded.value = false
            giveBackEdit()
        }
        reading += 1
        try {
            val transcript = chat.transcript(node, communityId)
            if (epoch != entryEpoch) {
                PlatformLogger.i(
                    tag,
                    "[listChatMessages] discarding stale transcript for " +
                        "${communityId.take(24)}… (epoch $epoch != $entryEpoch)",
                )
                return
            }
            // Asked again since (a message was sent, one was changed): the newer read's answer is the transcript.
            if (request != transcriptRequest) return
            dropReadLine()
            // The room is read, so the person is in it: one who was added again after leaving, too.
            _roomGone.value = null
            adopt(transcript.communityId)
            // Server order, verbatim: oldest first, by the SIGNED asserted_at.
            _messages.value = transcript.messages
            _viewerDuties.value = transcript.viewerDuties
            _acceptsAttachments.value = transcript.acceptsAttachments
            _withdrawEffect.value = transcript.withdrawEffect
            // Its own job: the transcript is loaded now, whatever the drive read does.
            if (files) viewModelScope.launch { loadRoomFiles(node, theOneId(communityId), epoch) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: NodeRefusal) {
            if (epoch == entryEpoch && request == transcriptRequest) { readNotAnswered(); recordRefusal("listChatMessages", e) }
        } catch (e: Exception) {
            if (epoch == entryEpoch && request == transcriptRequest) {
                readNotAnswered()
                noAnswer()
                PlatformLogger.e(tag, "[listChatMessages] ${errorForLog(e)}")
            }
        } finally {
            reading -= 1
            // A superseded load must not clear the NEW room's spinner or claim
            // its transcript arrived; nor may a read another was asked after.
            if (epoch == entryEpoch && request == transcriptRequest) {
                _loading.value = false
                _transcriptLoaded.value = true
                _readBefore.value = true
            }
        }
    }

    private fun readNotAnswered() {
        _readFailed.value = true
        _messages.value = emptyList()
    }

    /**
     * Read the open room's files again, after the room's files panel may have
     * changed them. The transcript is not re-read.
     */
    fun refreshRoomFiles() {
        val id = _community.value?.communityId ?: return
        val node = roomNodeUrl ?: return
        val epoch = entryEpoch
        viewModelScope.launch { loadRoomFiles(node, id, epoch) }
    }

    /**
     * Best effort, never an error on screen: see [_roomFiles]. Every page of
     * the room's listing, up to [ROOM_FILE_PAGES] (a cursor that never ends is
     * the node's bug, not a hang here), from [node], the room's own node.
     */
    private suspend fun loadRoomFiles(node: String, communityId: String, epoch: Long) {
        val drive = driveAt(node)
        val request = ++filesRequest
        val entries = mutableListOf<DriveEntry>()
        try {
            var after: String? = null
            for (page in 1..ROOM_FILE_PAGES) {
                val read = drive.readDrive(cohort = "community", roomId = communityId, limit = ROOM_FILE_PAGE, after = after)
                // A file listed under an id this chat had is this chat's.
                entries += read.entries.map { e -> theOneId(e.roomId).let { if (it == e.roomId) e else e.copy(roomId = it) } }
                after = read.resume ?: break
                if (page == ROOM_FILE_PAGES) PlatformLogger.w(tag, "[roomFiles] still had pages after $ROOM_FILE_PAGES; showing what was read")
            }
        } catch (e: Exception) {
            PlatformLogger.i(tag, "[roomFiles] not read for ${communityId.take(24)}…: ${errorForLog(e)}")
            return
        }
        if (epoch == entryEpoch && request == filesRequest) _roomFiles.value = entries
    }

    /**
     * One act on a message (a flag, an appeal, a reveal), and the read that shows what it did. The rows stay on the page
     * while it is out: the room is not being asked. What it met with is said in the visit it was pressed in. No answer is
     * not a no: it is said as not known, and the rows are read again, which show whether it was done. [of]: the item and
     * what was chosen for it; confirmed again while it is out, it is the same act and is not sent a second time.
     */
    private suspend fun actOnMessage(operation: String, of: String, node: String, communityId: String, epoch: Long, act: suspend () -> Unit) {
        val out = "$communityId $operation $of"
        if (!actsOut.add(out)) return
        revising += 1
        try {
            act()
            loadMessages(node, communityId, epoch, quiet = true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: NodeRefusal) {
            if (epoch == entryEpoch) recordRefusal(operation, e)
            if (e.isNoAnswer()) actNotKnown(node, communityId, epoch)
        } catch (e: Exception) {
            PlatformLogger.e(tag, "[$operation] ${errorForLog(e)}")
            if (epoch == entryEpoch) noAnswer()
            actNotKnown(node, communityId, epoch)
        } finally {
            actsOut -= out
            revising -= 1
        }
    }

    /** The acts on messages that are out: chat, act, item and choice. */
    private val actsOut = mutableSetOf<String>()

    private suspend fun actNotKnown(node: String, communityId: String, epoch: Long) {
        if (epoch == entryEpoch) _refusalReasonId.value = ACT_NOT_KNOWN
        loadMessages(node, communityId, epoch, quiet = true)
    }

    /**
     * No readable answer (a dropped connection, a timeout, a transport error): a sentence for the person,
     * never the transport's own text ("Connection refused (connect failed)").
     */
    private fun noAnswer() {
        _refusalReasonId.value = CHAT_NO_ANSWER
        _refusalDetail.value = null
        _leaveRefused.value = false
    }

    private fun recordRefusal(operation: String, e: NodeRefusal) {
        // A status with no reason id names nothing: it is a read that got no answer, drawn as one.
        _refusalReasonId.value = e.reasonId ?: CHAT_NO_ANSWER
        _leaveRefused.value = false
        // Out of the room for good: the line is the whole answer ("You left this room."); the node's English
        // for it ("you left room urn:…") would put the room's id on the screen.
        _refusalDetail.value = if (e.reasonId == null || roomIsGone(e.reasonId)) null else e.detail
        if (roomIsGone(e.reasonId)) _roomGone.value = e.reasonId
        PlatformLogger.w(
            tag,
            "[$operation] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}",
        )
    }
}

/** A chain step as the shared History dialog draws it. */
/**
 * Whether Rename is offered for [room]: its row carries `label` (the node takes one), it is not a two-person
 * chat, and it counts more than two people. The count is asked as well because a node can serve a chat of two
 * without `is_pair_room` (CIRISClient#423: Rename was offered in a two-person room).
 */
fun roomTakesLabel(room: ai.ciris.mobile.shared.models.federation.CommunityRoom): Boolean =
    room.labelServed && !room.isPair && maxOf(room.memberCount, room.members.size) > 2

/** A room file chosen for the next send. */
data class AttachedFile(val attestationId: String, val name: String?)

/** A chat's page, by what it was opened with: the room's id as the caller had it, and the contact of a chat of two ([UserChatViewModel.page]). */
data class ChatPage(val communityId: String, val contactKeyId: String?)

/**
 * A message the node did not take (CIRISClient#371), held in the conversation. [reasonId] is the node's
 * `reason_id` (a bundle key), or the no-answer sentence's key; [detail] is the node's English beside it.
 * [sending] is true while it is being tried: the first "not yet" tries of a send, or a "Try again".
 */
data class UnsentMessage(
    val id: String,
    val roomId: String,
    val body: String,
    val attached: AttachedFile?,
    val reasonId: String,
    val detail: String?,
    val sending: Boolean = false,
    /** The message it answers. */
    val replyTo: String? = null,
) {
    /** The node said the person is no longer in the room: there is nothing to try again (Remove is still offered). */
    val final: Boolean get() = roomIsGone(reasonId)
}

private fun ai.ciris.mobile.shared.models.chat.ChatHistoryStep.toHistoryEntry() = HistoryEntry(
    attestationId = attestationId,
    step = when (op) {
        "supersede" -> HistoryStep.Supersede
        "withdraw" -> HistoryStep.Withdraw
        "recant" -> HistoryStep.Recant
        else -> HistoryStep.Original
    },
    attesterKeyId = attestingKeyId,
    authorKeyId = author,
    at = assertedAt,
    note = listOfNotNull(body, reason?.let { "reason: $it" }).joinToString(" · ").ifBlank { null },
)

/**
 * What a message row records about its own lifecycle when the node serves no
 * chain: the original, and the step that ended it, whose signer and time the
 * row does not carry.
 */
internal fun messageRowHistory(m: CegChatMessage): AttHistory.Loaded {
    val later = when (m.status) {
        CegChatMessage.STATUS_SUPERSEDED -> HistoryStep.Supersede
        CegChatMessage.STATUS_WITHDRAWN -> HistoryStep.Withdraw
        CegChatMessage.STATUS_RECANTED -> HistoryStep.Recant
        else -> null
    }
    return AttHistory.Loaded(
        listOfNotNull(
            HistoryEntry(m.attestationId, HistoryStep.Original, m.attestingKeyId.ifBlank { null }, m.author, m.assertedAt.ifBlank { null }),
            later?.let { HistoryEntry(m.statusAttestationId ?: "", it) },
        ),
        complete = false,
    )
}

/** Tries in all, 5 s apart: 40 s, past the ~25 s seat confirmation in CIRISServer#960. */
internal const val SEND_RETRY_TRIES = 9

/**
 * THE PERSON IS NO LONGER IN THE ROOM (server 0.6.10). The room's member routes on their node answer 404
 * `community.left` when the node holds the person's own resignation, and 404 `community.removed` when it holds
 * the room's removal of them. Both are FINAL and carry no `Retry-After`: nothing is tried again, a held message
 * says why and offers no "Try again", and the open room says the same line. The reason is read from rows on
 * the answering node, so a second device that has not yet received a resignation made elsewhere answers
 * `community.not_found` until the row arrives.
 */
const val ROOM_LEFT: String = "community.left"
const val ROOM_REMOVED: String = "community.removed"

/** True for a refusal that says the person is out of the room for good ([ROOM_LEFT], [ROOM_REMOVED]). */
fun roomIsGone(reasonId: String?): Boolean = reasonId == ROOM_LEFT || reasonId == ROOM_REMOVED

/**
 * A refusal that means "not yet" rather than "no": the room's seat is still
 * being confirmed. From server 0.6.7 on the ONLY not-yet is 409 `community.seating`
 * with `Retry-After` (CIRISServer#960).
 *
 * The bare 404 `community.not_found` is kept ONLY as the 0.6.6 fallback: that node
 * answered it while a seat was being confirmed, and no member on the answer tells a
 * 0.6.6 "not yet" from a later node's "never a member here", so it is still tried
 * for about 40 s on every node. No version string is read. (It can also happen
 * briefly on a second device after a leave made on another one, before the
 * resignation row arrives and the answer becomes `community.left`.)
 *
 * Every one of these carries a reason, so the node did refuse and nothing was
 * written. A 5xx with no reason is "not known" (see `sendNotKnown`) and is never
 * sent again by itself. [roomIsGone] is never retried.
 */
internal fun sendIsRetryable(e: NodeRefusal): Boolean =
    !roomIsGone(e.reasonId) && (
        (e.reasonId == "community.seating" && e.statusCode == 409) ||
            (e.reasonId == "community.not_found" && e.statusCode in setOf(404, 409)) ||
            // The node's own mark of "not yet": a reasoned 409 or 503 that carries `Retry-After`.
            (e.reasonId != null && e.retryAfterSeconds != null && e.statusCode in setOf(409, 503))
        )

/** The longest a `Retry-After` is honoured for between tries of one send. */
internal const val SEND_RETRY_AFTER_CAP_S = 30

/** How long to wait before the next try: the node's `Retry-After` (capped), else [fallbackMs]. */
internal fun sendRetryWaitMs(retryAfterSeconds: Int?, fallbackMs: Long): Long =
    if (retryAfterSeconds == null || fallbackMs == 0L) fallbackMs
    else retryAfterSeconds.coerceIn(1, SEND_RETRY_AFTER_CAP_S) * 1000L
