package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.ConnectRequestsApi
import ai.ciris.mobile.shared.api.FindChat
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.PairPhase
import ai.ciris.mobile.shared.models.chat.pairPhase
import ai.ciris.mobile.shared.models.chat.pairRooms
import ai.ciris.mobile.shared.models.federation.ConnectRequest
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.InviteInbox
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlin.random.Random
import kotlin.time.TimeSource

/** Where the request to one contact stands, as far as this device was told. None of these says "delivered". */
enum class RequestStage {
    /** `POST /v1/chat` is out and has not answered. */
    SENDING,

    /** The node answered, and the request did not leave: [ChatRequestState.reasonId] says why when the node did. */
    NOT_SENT,

    /** No answer, or one that could not be read: it may or may not have left. */
    NOT_KNOWN,

    /** The node took it; the room waits on someone ([ChatRequestState.phase] says whom). */
    WAITING_FOR_THEM,

    /** They said no. Only a node that keeps requests says so. */
    DECLINED,

    /** The conversation is there. Nothing is drawn. */
    OPEN,
}

/**
 * The one value the contact's row, the add's line and the chat draw a request from (CSD-005, CSD-091; drawn by
 * `ui/components/ContactRequestLine.kt`). It is held in memory only. A node that keeps requests (from
 * CIRISServer 0.7.7) feeds the same type from its own stages ([ofNode]), and then [nodeRequestId] is set.
 */
data class ChatRequestState(
    val stage: RequestStage,
    val requestId: String,
    val reasonId: String? = null,
    val detail: String? = null,
    val phase: PairPhase = PairPhase.OPEN,
    /** The derived id of the pair's room where it is known: a 0.5 invitation names only that. */
    val roomId: String? = null,
    /** The node keeps this request and goes on by itself: Try now and Cancel name it by this. */
    val nodeRequestId: String? = null,
    /** The node's own word for where it is: several of them are one [stage] here, and the log names each. */
    val nodeStage: String? = null,
    /** The node is waiting before it tries again. */
    val nextTryAt: String? = null,
) {
    /** Can asking again now help? */
    val canRetry: Boolean
        get() = stage == RequestStage.NOT_SENT || stage == RequestStage.NOT_KNOWN ||
            (stage == RequestStage.SENDING && nodeRequestId != null && nextTryAt != null)

    /**
     * While the node is at it and nothing has left. An invitation a mail node already has cannot be called back, and one
     * that stopped (this person cancelled it, or the node gave up) has nothing to cancel: it has Try again alone.
     */
    val canCancel: Boolean
        get() = nodeRequestId != null && stage == RequestStage.SENDING

    companion object {
        /** The node's own stage as this app says it, or null for a word this app does not know: then nothing changes. */
        fun ofNode(r: ConnectRequest): ChatRequestState? {
            val stage = when (r.stage) {
                "preparing", "finding_keys", "sending" -> RequestStage.SENDING
                "held_for_them", "delivered" -> RequestStage.WAITING_FOR_THEM
                "accepted" -> RequestStage.OPEN
                "declined" -> RequestStage.DECLINED
                "stopped" -> RequestStage.NOT_SENT
                else -> return null
            }
            return ChatRequestState(
                stage, r.requestId, r.reasonId,
                phase = if (stage == RequestStage.WAITING_FOR_THEM) PairPhase.WAITING_FOR_THEM else PairPhase.OPEN,
                roomId = r.communityId, nodeRequestId = r.requestId, nodeStage = r.stage, nextTryAt = r.nextTryAt,
            )
        }
    }
}

/**
 * WHY `POST /v1/chat` IS SENT. It founds a chat and invites the person, so each of these is something the person pressed
 * and was told about, and there is no other: opening a chat, its re-reads, Refresh and the return to the front ask with
 * [ContactOpens.look], which founds nothing (CSD-091 section 2.3.1; held by `NobodyIsInvitedUnaskedTest`).
 */
enum class OpenWhy(
    val word: String,
    /** The press was not about the chat itself: an invitation waiting from that person must not be accepted by it. */
    val unopened: Boolean,
) {
    /** A person added, or their contact request accepted: the page says it sends them a request. */
    ADD("add", true),

    /** "Try again" under a request the person had already made. Without one it is not sent. */
    RETRY("try_again", true),

    /** The confirm of the sheet that asks whether to start a chat. */
    NEW_CHAT("new_chat", false),

    /**
     * Not a press. On a 0.5 node the asker's own POST is what lets the other person in once they have accepted, and the
     * room's id is made from the two people, so asking again cannot found another. Sent there alone, and only for a chat
     * that is waiting ([ContactOpens.finishes]).
     */
    FINISH("finish", false),
}

/**
 * A press on a request the node keeps, Cancel or Try now, that did not go through (CSD-005, CSD-091): the node said no, for
 * [reasonId] or in [detail], or nothing readable came back ([answered] false) and it isn't known whether it was done. Said
 * on the person's row and in their chat until the next press, or until the request moves on.
 */
data class RequestActFailed(val cancel: Boolean, val answered: Boolean, val reasonId: String? = null, val detail: String? = null)

/** How one open ended. */
sealed interface OpenOutcome {
    data class Answered(val community: ChatCommunity) : OpenOutcome

    /** The node said no, with its reason id. */
    data class Refused(val refusal: NodeRefusal) : OpenOutcome

    /** Nothing readable came back. [unreadable]: the node did answer, and this app could not read it. */
    data class NoAnswer(val cause: Throwable?, val unreadable: Boolean = false) : OpenOutcome

    /** Signed out, or another node: there is nothing to publish, and nothing is asked after it. */
    data object Dropped : OpenOutcome

    /** Nothing was sent: their own invitation is waiting for this person's answer, or this person asked for nothing here. What there is, can be looked at. */
    data object NotAsked : OpenOutcome
}

/** Eight characters, a-z0-9: ties the two calls of one attempt together in both sides' logs, and names nobody. */
fun newRequestId(random: Random = Random.Default): String =
    buildString { repeat(8) { append("abcdefghijklmnopqrstuvwxyz0123456789"[random.nextInt(36)]) } }

/** One line of a request's history. Never a name, a code, a whole key or any text of a message. */
internal fun logRequest(requestId: String, step: String) = PlatformLogger.i("ContactRequest", "request=$requestId $step")

/**
 * Is an invitation PROVEN to be from [contactKeyId] waiting for this person's answer? Matched by `chat_with`, or the pair's
 * room id. One that only says it is from them is not theirs and stops nothing: a node that tells the two apart accepts only a
 * proven one by itself, and a stranger must not be able to keep this person from reaching the real one.
 */
fun InviteInbox.waitsFrom(contactKeyId: String, roomId: String?): Boolean =
    pairRooms.any { it.chatWith == contactKeyId || (!roomId.isNullOrBlank() && it.groupId == roomId) }

/** A request was made and is not settled: neither open, nor declined, after which the person can start again. */
fun ChatRequestState?.isUnfinished(): Boolean = this != null && stage != RequestStage.OPEN && stage != RequestStage.DECLINED

/** The list says this conversation exists and they added this person back: a slow answer says nothing about a request. */
fun Contact.conversationKnownOpen(): Boolean = chatStarted == true && mutual != false

/**
 * **ONE OPEN PER CONTACT, HELD ABOVE THE SCREENS** (CIRISClient#646).
 *
 * `POST /v1/chat` founds the two-person room and sends the invitation. It used to belong to the chat screen, which
 * cancelled it whenever a chat was left, reopened or another one opened; the cancel closed the connection and the
 * node's work ended with it, so the other person never got a request and nobody was told.
 *
 * Here the call belongs to the app: whoever asks for the same (node, contact) while one is out JOINS it. A caller
 * that goes away stops waiting and stops nothing. The answer always updates [states]; whether it may be drawn as the
 * open room is the caller's own check (`UserChatViewModel.entryEpoch`). [clear] (sign-out, another node) ends all.
 */
class ContactOpens(
    /** The node names `contacts:connect-request`: it keeps requests. Asked each time; never a version. */
    val nodeKeeps: () -> Boolean = { false },
    /** The requests the node keeps; read only where [nodeKeeps]. */
    private val kept: ConnectRequestsApi? = null,
    private val invitedBy: suspend (node: String, contactKeyId: String, roomId: String?) -> Boolean = { _, _, _ -> false },
    /** Whether there is a chat with a person. Founds nothing. */
    private val find: FindChat,
    /** A 0.5 node (edition 1): see [OpenWhy.FINISH]. */
    private val asksToFinish: () -> Boolean = { false },
    /** Whose life the calls have, where these opens are one view model's own; null: their own, above the screens. */
    private val owner: CoroutineScope? = null,
    private val post: suspend (node: String, contactKeyId: String, requestId: String) -> ChatCommunity,
) : ViewModel() {

    data class Key(val node: String, val contactKeyId: String)

    private val work: CoroutineScope get() = owner ?: viewModelScope

    private class Running(val requestId: String, val job: Deferred<OpenOutcome>)

    private val running = mutableMapOf<Key, Running>()
    private var session = 0L

    private val _states = MutableStateFlow<Map<Key, ChatRequestState>>(emptyMap())
    val states: StateFlow<Map<Key, ChatRequestState>> = _states.asStateFlow()

    fun isRunning(node: String, contactKeyId: String): Boolean = running[Key(node, contactKeyId)] != null

    /** Ask, or join the ask that is out, and wait. Cancelling the caller cancels only its waiting. */
    suspend fun open(
        node: String,
        contactKeyId: String,
        why: OpenWhy,
        roomId: String? = null,
        requestId: String? = null,
    ): OpenOutcome {
        val job = start(node, contactKeyId, why, roomId, requestId)
        return try {
            job.await()
        } catch (e: CancellationException) {
            // The caller's own cancellation goes on; the request ended by [clear] is an outcome.
            currentCoroutineContext().ensureActive()
            OpenOutcome.Dropped
        }
    }

    /** [open] for a caller that takes the answer or the exception (`ChatsApi.startChat`). */
    suspend fun openOrThrow(node: String, contactKeyId: String, why: OpenWhy): ChatCommunity =
        when (val outcome = open(node, contactKeyId, why)) {
            is OpenOutcome.Answered -> outcome.community
            is OpenOutcome.Refused -> throw outcome.refusal
            is OpenOutcome.NoAnswer -> throw outcome.cause ?: NodeRefusal(null, null, 0)
            OpenOutcome.Dropped, OpenOutcome.NotAsked -> throw CancellationException("the request ended with the session")
        }

    /** [open] without waiting. */
    fun start(
        node: String,
        contactKeyId: String,
        why: OpenWhy,
        roomId: String? = null,
        requestId: String? = null,
    ): Deferred<OpenOutcome> {
        val key = Key(node, contactKeyId)
        running[key]?.let {
            logRequest(it.requestId, "joined a running open why=${why.word}")
            return it.job
        }
        _failedActs.update { it - key }
        val id = requestId ?: newRequestId()
        val asked = session
        val job = work.async(start = CoroutineStart.LAZY) {
            try {
                ask(key, id, why, roomId, asked)
            } finally {
                if (running[key]?.requestId == id) running.remove(key)
            }
        }
        running[key] = Running(id, job)
        job.start()
        return job
    }

    private suspend fun ask(key: Key, id: String, why: OpenWhy, roomId: String?, asked: Long): OpenOutcome {
        val before = _states.value[key]
        if ((why == OpenWhy.RETRY && before == null) || (why == OpenWhy.FINISH && !finishes(key.node, key.contactKeyId))) {
            logRequest(id, "not sent why=${why.word}: the person has asked for nothing here")
            return OpenOutcome.NotAsked
        }
        // Once the node said the request went, or that it keeps it, a later call that fails does not unsay it.
        val went = before?.stage == RequestStage.WAITING_FOR_THEM || before?.stage == RequestStage.OPEN || before?.nodeRequestId != null
        val room = roomId?.takeIf { it.isNotBlank() } ?: before?.roomId
        fun put(state: ChatRequestState?) {
            if (asked != session) return
            _states.update { if (state == null) it - key else it + (key to state) }
        }
        fun failed(state: ChatRequestState) = put(if (went) before else state)

        if (!went) put(ChatRequestState(RequestStage.SENDING, id, roomId = room))
        if (why.unopened) {
            val waiting = try {
                invitedBy(key.node, key.contactKeyId, room)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                // A node with no inbox route (a bare 404) holds no invitations.
                if (e is NodeRefusal && e.statusCode == 404 && e.reasonId == null) false else {
                    logRequest(id, "not asked why=${why.word}: the invitations could not be read (${e::class.simpleName})")
                    put(before ?: ChatRequestState(RequestStage.NOT_SENT, id, roomId = room))
                    return OpenOutcome.NoAnswer(e)
                }
            }
            if (waiting) {
                // Asking now would ACCEPT it, and accepting has its own sheet (CSD-005).
                logRequest(id, "not asked why=${why.word}: their own invitation is waiting for an answer")
                put(if (went) before else null)
                return OpenOutcome.NotAsked
            }
        }
        val began = TimeSource.Monotonic.markNow()
        fun ms() = began.elapsedNow().inWholeMilliseconds
        logRequest(id, "open started why=${why.word}")
        return try {
            val made = post(key.node, key.contactKeyId, id)
            val state = stateOf(made, id, room)
            logRequest(id, "answered after ${ms()} ms state=${made.state ?: "none"} fresh=${made.freshlyCreated} stage=${state.stage}" +
                (state.reasonId?.let { " invitation refused reason_id=$it" } ?: ""))
            if (state.nodeRequestId != null) keptNews++
            put(state)
            OpenOutcome.Answered(made)
        } catch (e: NodeRefusal) {
            if (e.reasonId != null) {
                logRequest(id, "refused after ${ms()} ms reason_id=${e.reasonId} status=${e.statusCode}")
                failed(ChatRequestState(RequestStage.NOT_SENT, id, e.reasonId, e.detail, roomId = room))
                OpenOutcome.Refused(e)
            } else {
                logRequest(id, "no answer after ${ms()} ms (status=${e.statusCode}, no reason)")
                failed(ChatRequestState(RequestStage.NOT_KNOWN, id, roomId = room))
                OpenOutcome.NoAnswer(e)
            }
        } catch (e: SerializationException) {
            logRequest(id, "answered after ${ms()} ms, and the answer could not be read")
            failed(ChatRequestState(RequestStage.NOT_KNOWN, id, roomId = room))
            OpenOutcome.NoAnswer(e, unreadable = true)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            logRequest(id, "no answer after ${ms()} ms (${e::class.simpleName})")
            failed(ChatRequestState(RequestStage.NOT_KNOWN, id, roomId = room))
            OpenOutcome.NoAnswer(e)
        }
    }

    /** The request to this person that is out now, waited for; null when none is, or when nothing was sent after all. */
    suspend fun joinRunning(node: String, contactKeyId: String): OpenOutcome? {
        val out = running[Key(node, contactKeyId)] ?: return null
        val outcome = try { out.job.await() } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            OpenOutcome.Dropped
        }
        return outcome.takeUnless { it == OpenOutcome.NotAsked }
    }

    private val looks = mutableMapOf<Key, Deferred<FoundChat>>()

    /**
     * WHETHER THERE IS A CHAT with this person, for everything that opens, re-reads or returns to one. Founds nothing and
     * invites nobody. One at a time per person: a caller joins the look that is out. What it finds is also the request's
     * line: a chat that is there, or one that waits for them.
     */
    suspend fun look(node: String, contactKeyId: String): FoundChat {
        val key = Key(node, contactKeyId)
        val job = looks[key]?.takeIf { it.isActive } ?: work.async(start = CoroutineStart.LAZY) {
            val asked = session
            val found = try { find.find(node, contactKeyId) } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                FoundChat(ChatWithPerson.NOT_KNOWN)
            }
            if (asked != session) return@async FoundChat(ChatWithPerson.NOT_KNOWN)
            if (key !in running) learn(key, found)
            found
        }.also { looks[key] = it; it.start() }
        return try { job.await() } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            FoundChat(ChatWithPerson.NOT_KNOWN)
        }
    }

    private fun learn(key: Key, found: FoundChat) {
        val before = _states.value[key]
        val next = when (found.state) {
            ChatWithPerson.CHAT -> ChatRequestState(RequestStage.OPEN, before?.requestId.orEmpty(), roomId = found.communityId)
            // An invitation the node refused to send, a request it keeps, or a yes this person already gave, is said better than by the room standing there.
            ChatWithPerson.WAITING_FOR_THEM -> if (before?.nodeRequestId != null || before?.stage == RequestStage.NOT_SENT || before?.stage == RequestStage.WAITING_FOR_THEM) return
            else ChatRequestState(RequestStage.WAITING_FOR_THEM, before?.requestId.orEmpty(), phase = PairPhase.WAITING_FOR_THEM, roomId = found.communityId)
            ChatWithPerson.ACCEPTED ->
                ChatRequestState(RequestStage.WAITING_FOR_THEM, before?.requestId.orEmpty(), phase = PairPhase.JOINING, roomId = found.communityId)
            // What was said to wait on them waits on nobody.
            ChatWithPerson.INVITATION_ENDED -> if (before?.stage == RequestStage.WAITING_FOR_THEM && before.nodeRequestId == null) { _states.update { it - key }; return } else return
            else -> return
        }
        if (next.stage != before?.stage) PlatformLogger.i("ContactRequest", "a look found ${found.state} (was ${before?.stage ?: "nothing"})")
        _states.update { it + (key to next) }
    }

    /** The yes to each invitation this app has said yes to, out or answered: null is the node's yes, else what came instead. */
    private val yeses = mutableMapOf<String, Deferred<Exception?>>()

    private val _saidYes = MutableStateFlow<Set<String>>(emptySet())

    /**
     * The invitations this person said yes to, by proposal id, from the moment that yes went out until the inbox is read
     * after the node took it ([askingInbox]). What was read before still names one, and the contact's row must not offer
     * Accept and Decline for it again (CSD-005). A yes the node refused, or that got no answer, is taken out: the row
     * offers it while the node lists it.
     */
    val saidYes: StateFlow<Set<String>> = _saidYes.asStateFlow()

    /**
     * The inbox is about to be read; whoever reads it calls what this returns once the answer is published. The node drops
     * an invitation before it says that it took the yes. So a list asked for after that names only a new one, which has
     * the same id where that id is the room's (server 0.6), and is offered like any other.
     */
    fun askingInbox(): () -> Unit {
        val taken = yeses.filterValues { it.isCompleted }
        return { _saidYes.update { said -> said - taken.filter { (id, yes) -> yeses[id] === yes }.keys } }
    }

    /** The accept sheet for [proposalId] was confirmed: the next [sayYes] to it is an act of its own, also after one that failed. */
    fun yesConfirmed(proposalId: String) {
        if (yeses[proposalId]?.isActive != true) yeses -= proposalId
    }

    /**
     * Send the yes to their invitation [proposalId] to [roomId], through [send], and wait for what came of it: null when the
     * node took it. Once per confirm: whoever asks again, a chat entered a second time, is told of the same yes. Like an open
     * it belongs to the app, so leaving the chat while it is out ends the waiting and not the yes.
     */
    suspend fun sayYes(node: String, contactKeyId: String, roomId: String, proposalId: String, send: suspend () -> Unit): Exception? {
        val job = yeses[proposalId] ?: run {
            val asked = session
            _saidYes.update { it + proposalId }
            work.async(start = CoroutineStart.LAZY) {
                val failed = try { send(); null } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    e
                }
                if (asked == session) {
                    if (failed == null) accepted(node, contactKeyId, roomId) else _saidYes.update { it - proposalId }
                }
                failed
            }.also { yeses[proposalId] = it; it.start() }
        }
        return job.await()
    }

    /** This person's own yes to an invitation of theirs is signed: the chat opens once both devices have it. */
    internal fun accepted(node: String, contactKeyId: String, roomId: String) {
        _states.update {
            it + (Key(node, contactKeyId) to ChatRequestState(RequestStage.WAITING_FOR_THEM, newRequestId(), phase = PairPhase.JOINING, roomId = roomId))
        }
    }

    /** Whether asking again is how this chat gets finished: a 0.5 node, and a chat that is waiting ([OpenWhy.FINISH]). */
    fun finishes(node: String, contactKeyId: String): Boolean =
        asksToFinish() && _states.value[Key(node, contactKeyId)]?.let { it.stage == RequestStage.WAITING_FOR_THEM && !it.roomId.isNullOrBlank() } == true

    /** The app is in front again: look ONCE for each contact whose request did not leave, or may not have. Nothing is sent. */
    fun onAppForeground() {
        _states.value.filter { (key, s) ->
            // One the node keeps goes on by itself.
            s.nodeRequestId == null && (s.stage == RequestStage.NOT_SENT || s.stage == RequestStage.NOT_KNOWN) && key !in running
        }.keys.forEach { key -> work.launch { look(key.node, key.contactKeyId) } }
    }

    /**
     * Take what the node says of a request it keeps. A request of this app that is out is newer than any list, and an
     * open conversation stays open.
     */
    private fun take(node: String, r: ConnectRequest) {
        if (r.direction == IN || r.keyId.isBlank()) return
        val key = Key(node, r.keyId)
        val now = ChatRequestState.ofNode(r) ?: return
        val before = _states.value[key]
        if (key in running || before?.stage == RequestStage.OPEN) return
        if (before?.nodeRequestId != r.requestId || before.nodeStage != r.stage || before.reasonId != now.reasonId) {
            logRequest(
                r.requestId,
                "the node says stage=${r.stage} reason_id=${r.reasonId ?: "none"} tries=${r.tries} " +
                    "waits_on=${r.waitsOn.joinToString(",") { "${it.who}:${it.answer}" }.ifEmpty { "none" }}",
            )
        }
        // The request moved on: what an earlier press met with is about where it was.
        if (before?.nodeRequestId != r.requestId || before.nodeStage != r.stage) _failedActs.update { it - key }
        _states.update { it + (key to now) }
    }

    /** An add answered with the request it started. */
    fun follow(node: String, request: ConnectRequest) {
        keptNews++
        take(node, request)
    }

    /** A read of one node's list that is out; [news] is what [keptNews] was when it was asked. */
    private class KeptRead(val news: Long, val job: Job)

    private val keptReads = mutableMapOf<String, KeptRead>()

    /**
     * Bumped by whatever is newer than a list asked before it: a press of Try again or Cancel and its answer, an add's or
     * an open's answer that names the node's request, a contact removed. An older list is dropped (CIRISClient#647).
     */
    private var keptNews = 0L

    /**
     * Read the requests the node keeps, beside the contact rows and on their schedule: it has no poll of its own. A read
     * that fails changes nothing. One that is gone from the list has ended.
     *
     * **One open read per node, whoever asks** (CIRISClient#647): a caller joins the one that is out. Where that one was
     * asked before something newer ([keptNews]), the caller waits for it to end and then asks once more, so what a press
     * shows is never an answer from before the press.
     */
    suspend fun readKept(node: String) {
        val api = kept ?: return
        if (!nodeKeeps()) return
        val asked = session
        val since = keptNews
        while (asked == session) {
            val read = keptReads[node]?.takeIf { it.job.isActive } ?: startKept(api, node)
            read.job.join()
            if (read.news >= since) return
        }
    }

    private fun startKept(api: ConnectRequestsApi, node: String): KeptRead {
        val news = keptNews
        val read = KeptRead(news, work.launch(start = CoroutineStart.LAZY) { askKept(api, node, news) })
        keptReads[node] = read
        read.job.start()
        return read
    }

    private suspend fun askKept(api: ConnectRequestsApi, node: String, news: Long) {
        val asked = session
        val list = try { api.list(node) } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            PlatformLogger.w("ContactRequest", "the kept requests were not read: ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
            return
        }
        if (asked != session || news != keptNews) return
        val out = list.filter { it.direction != IN && it.keyId.isNotBlank() }
            .groupBy { it.keyId }.mapNotNull { (_, all) -> all.maxByOrNull { it.startedAt ?: it.since.orEmpty() } }
        val listed = out.mapTo(mutableSetOf()) { it.keyId }
        _states.update { all -> all.filterNot { (k, s) -> k.node == node && s.nodeRequestId != null && k !in running && k.contactKeyId !in listed } }
        out.forEach { take(node, it) }
    }

    /** "Try again": the node's own request is tried now; one it does not keep is asked again. */
    fun tryAgain(node: String, contactKeyId: String, why: OpenWhy, roomId: String? = null) {
        val id = _states.value[Key(node, contactKeyId)]?.nodeRequestId
        val api = kept
        if (id == null || api == null) { start(node, contactKeyId, why, roomId); return }
        act(Key(node, contactKeyId), id, cancel = false) { api.tryNow(node, id) }
    }

    /** Cancel a request the node keeps ([ChatRequestState.canCancel]). The node's list says what became of it. */
    fun cancel(node: String, contactKeyId: String) {
        val id = _states.value[Key(node, contactKeyId)]?.nodeRequestId ?: return
        val api = kept ?: return
        act(Key(node, contactKeyId), id, cancel = true) { api.cancel(node, id) }
    }

    private val _failedActs = MutableStateFlow<Map<Key, RequestActFailed>>(emptyMap())

    /** The last Cancel or Try now on a request that did not go through, by contact. */
    val failedActs: StateFlow<Map<Key, RequestActFailed>> = _failedActs.asStateFlow()

    /** People opened: what an earlier visit's press met with is not said again. */
    fun forgetFailedActs() { _failedActs.value = emptyMap() }

    /** The newest press on a request, by contact. [out]: it has not answered, and the same press again is the same act. */
    private class Press(val cancel: Boolean, var out: Boolean = true)

    private val presses = mutableMapOf<Key, Press>()

    private fun act(key: Key, id: String, cancel: Boolean, block: suspend () -> Unit) {
        if (presses[key]?.let { it.out && it.cancel == cancel } == true) return
        val press = Press(cancel).also { presses[key] = it }
        val what = if (cancel) "cancel" else "try now"
        logRequest(id, "$what pressed")
        keptNews++
        _failedActs.update { it - key }
        val asked = session
        work.launch {
            val failed = try { block(); null } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                logRequest(id, "$what failed: ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
                val refusal = (e as? NodeRefusal)?.takeUnless { it.isNoAnswer() }
                RequestActFailed(cancel, answered = refusal != null, reasonId = refusal?.reasonId, detail = refusal?.detail)
            }
            press.out = false
            if (asked != session) return@launch
            fun say() { if (failed != null && asked == session && presses[key] === press) _failedActs.update { it + (key to failed) } }
            say()
            // Asked again after the act's own answer: a list asked while it was out may be from before it landed.
            keptNews++
            readKept(key.node)
            // Where that list has moved the request on, what the press met with is still the newer thing.
            say()
        }
    }

    /** The lists already say this conversation exists: a slow answer is then no news about a request. */
    fun knownOpen(node: String, contactKeyId: String) {
        val key = Key(node, contactKeyId)
        _states.update { if (key in it) it else it + (key to ChatRequestState(RequestStage.OPEN, "")) }
    }

    /** The contact was removed: what is known of a request to them goes with it. */
    fun forget(node: String, contactKeyId: String) {
        keptNews++
        _states.update { it - Key(node, contactKeyId) }
        _failedActs.update { it - Key(node, contactKeyId) }
    }

    private var node: String? = null

    /** The node the app is on now. Another one than before ends what the old one was asked. */
    fun nodeIs(url: String) {
        val moved = node != null && node != url
        node = url
        if (moved) clear()
    }

    /** Sign-out, or another node: every request ends and nothing of it is drawn again. */
    fun clear() {
        session += 1
        val jobs = running.values.map { it.job } + keptReads.values.map { it.job } + looks.values + yeses.values
        running.clear()
        looks.clear()
        keptReads.clear()
        presses.clear()
        jobs.forEach { it.cancel() }
        _states.value = emptyMap()
        _failedActs.value = emptyMap()
        yeses.clear()
        _saidYes.value = emptySet()
    }

    companion object {
        /** The node's `invitation_refused` with no reason id is read as this one (CSD-091 section 2.4). */
        const val NO_BINDING_KEY = "membership.invitee_has_no_binding_key"

        /** The other direction: an invitation, which is read as one and never as a request of this person's. */
        private const val IN = "in"

        /** What the node's answer says about the request. */
        fun stateOf(made: ChatCommunity, requestId: String, roomId: String? = null): ChatRequestState {
            val phase = made.pairPhase()
            val room = roomId ?: made.communityId.takeIf { it.isNotBlank() }
            made.invitationRefused?.let {
                return ChatRequestState(RequestStage.NOT_SENT, requestId, it.reasonId ?: NO_BINDING_KEY, roomId = room)
            }
            // A node that keeps the request says where it stands.
            made.request?.let { ChatRequestState.ofNode(it) }?.let { return it.copy(roomId = room) }
            if (made.communityId.isBlank()) return ChatRequestState(RequestStage.SENDING, requestId, nodeRequestId = made.request?.requestId)
            // A 0.6 opener's answer has no `state` and names only this person. In the answer that FOUNDED the room the
            // invitation has just left, so it waits on them; in any later one the node does not say who joined.
            val justInvited = made.state == null && made.freshlyCreated && made.memberKeyIds.distinct().size == 1
            return when {
                phase != PairPhase.OPEN -> ChatRequestState(RequestStage.WAITING_FOR_THEM, requestId, phase = phase, roomId = room)
                justInvited -> ChatRequestState(RequestStage.WAITING_FOR_THEM, requestId, phase = PairPhase.WAITING_FOR_THEM, roomId = room)
                else -> ChatRequestState(RequestStage.OPEN, requestId, roomId = room)
            }
        }
    }
}
