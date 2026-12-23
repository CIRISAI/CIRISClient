package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.PairPhase
import ai.ciris.mobile.shared.models.chat.pairPhase
import ai.ciris.mobile.shared.models.chat.pairRooms
import ai.ciris.mobile.shared.models.chat.unprovenPairRooms
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.InviteInbox
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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

    /** The conversation is there. Nothing is drawn. */
    OPEN,
}

/**
 * The one value the contact's row, the add's line and the chat draw a request from (CSD-005, CSD-091; drawn by
 * `ui/components/ContactRequestLine.kt`). It is held in memory only. A node that reports stages of its own
 * (0.7.7: pending (CIRISServer)) is to feed this type, not a second one.
 */
data class ChatRequestState(
    val stage: RequestStage,
    val requestId: String,
    val reasonId: String? = null,
    val detail: String? = null,
    val phase: PairPhase = PairPhase.OPEN,
    /** The derived id of the pair's room where it is known: a 0.5 invitation names only that. */
    val roomId: String? = null,
)

/** Why a request is asked. */
enum class OpenWhy(
    val word: String,
    /** Nobody pressed "open this chat": an invitation waiting from that person must not be accepted by it. */
    val unopened: Boolean,
) {
    ADD("add", true),
    RETRY("try_again_on_row", true),
    RETURN("return_to_front", true),
    CHAT("chat_opened", false),
    RECHECK("chat_recheck", false),
    NEW_CHAT("new_chat", false),
}

/** How one open ended. */
sealed interface OpenOutcome {
    data class Answered(val community: ChatCommunity) : OpenOutcome

    /** The node said no, with its reason id. */
    data class Refused(val refusal: NodeRefusal) : OpenOutcome

    /** Nothing readable came back. [unreadable]: the node did answer, and this app could not read it. */
    data class NoAnswer(val cause: Throwable?, val unreadable: Boolean = false) : OpenOutcome

    /** Nothing was sent: an unproven invitation in this person's name waits for its own answer first. */
    data object Held : OpenOutcome

    /** Signed out, another node, or their own invitation is waiting: there is nothing to publish. */
    data object Dropped : OpenOutcome
}

/** Eight characters, a-z0-9: ties the two calls of one attempt together in both sides' logs, and names nobody. */
fun newRequestId(random: Random = Random.Default): String =
    buildString { repeat(8) { append("abcdefghijklmnopqrstuvwxyz0123456789"[random.nextInt(36)]) } }

/** One line of a request's history. Never a name, a code, a whole key or any text of a message. */
internal fun logRequest(requestId: String, step: String) = PlatformLogger.i("ContactRequest", "request=$requestId $step")

/** An invitation in this person's name that waits for an answer. */
enum class WaitingInvite { NONE, PROVEN, UNPROVEN }

/**
 * Is an invitation from [contactKeyId], or one that only SAYS it is, waiting for this person's answer? Matched by
 * `chat_with`, or the pair's room id. An unproven one answers first: `POST /v1/chat` can accept what waits in that
 * person's name, and an unproven one is accepted only behind its own confirm (CSD-109).
 */
fun InviteInbox.waitsFrom(contactKeyId: String, roomId: String?): WaitingInvite {
    fun ai.ciris.mobile.shared.models.federation.InboxInvite.isThatRoom() = !roomId.isNullOrBlank() && groupId == roomId
    return when {
        unprovenPairRooms.any { it.claimsToBe == contactKeyId || it.claimedChatWith == contactKeyId || it.isThatRoom() } -> WaitingInvite.UNPROVEN
        pairRooms.any { it.chatWith == contactKeyId || it.isThatRoom() } -> WaitingInvite.PROVEN
        else -> WaitingInvite.NONE
    }
}

/** What stops a request while an unproven invitation waits in that person's name (a bundle key, not a node's id). */
const val UNPROVEN_WAITING = "mobile.request_unproven_waiting"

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
    /** The node keeps requests and proves who sent an invitation: then no open goes out while the invitations are unread. */
    private val failClosed: () -> Boolean = { false },
    private val invitedBy: suspend (node: String, contactKeyId: String, roomId: String?) -> WaitingInvite = { _, _, _ -> WaitingInvite.NONE },
    private val post: suspend (node: String, contactKeyId: String, requestId: String) -> ChatCommunity,
) : ViewModel() {

    data class Key(val node: String, val contactKeyId: String)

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
            OpenOutcome.Held -> throw NodeRefusal(UNPROVEN_WAITING, null, 0)
            OpenOutcome.Dropped -> throw CancellationException("the request ended with the session")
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
        val id = requestId ?: newRequestId()
        val asked = session
        val job = viewModelScope.async(start = CoroutineStart.LAZY) {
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
        // Once the node said the request went, a later call that fails does not unsay it.
        val went = before?.stage == RequestStage.WAITING_FOR_THEM || before?.stage == RequestStage.OPEN
        val room = roomId?.takeIf { it.isNotBlank() } ?: before?.roomId
        fun put(state: ChatRequestState?) {
            if (asked != session) return
            _states.update { if (state == null) it - key else it + (key to state) }
        }
        fun failed(state: ChatRequestState) = put(if (went) before else state)

        if (!went) put(ChatRequestState(RequestStage.SENDING, id, roomId = room))
        val waiting = try {
            invitedBy(key.node, key.contactKeyId, room)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            when {
                // A node with no inbox route (a bare 404) holds no invitations.
                e is NodeRefusal && e.statusCode == 404 && e.reasonId == null -> WaitingInvite.NONE
                // The person pressed "open this chat" on a node that proves nobody: as it always was.
                !why.unopened && !failClosed() -> WaitingInvite.NONE
                else -> {
                    logRequest(id, "not asked why=${why.word}: the invitations could not be read (${e::class.simpleName})")
                    put(before ?: ChatRequestState(RequestStage.NOT_SENT, id, roomId = room))
                    return OpenOutcome.NoAnswer(e)
                }
            }
        }
        if (waiting == WaitingInvite.UNPROVEN) {
            logRequest(id, "not asked why=${why.word}: an unproven invitation in their name is waiting for an answer")
            failed(ChatRequestState(RequestStage.NOT_SENT, id, UNPROVEN_WAITING, roomId = room))
            return OpenOutcome.Held
        }
        if (waiting == WaitingInvite.PROVEN && why.unopened) {
            // Asking now would ACCEPT it, and accepting has its own sheet (CSD-005).
            logRequest(id, "not asked why=${why.word}: their own invitation is waiting for an answer")
            put(if (went) before else null)
            return OpenOutcome.Dropped
        }
        val began = TimeSource.Monotonic.markNow()
        fun ms() = began.elapsedNow().inWholeMilliseconds
        logRequest(id, "open started why=${why.word}")
        return try {
            val made = post(key.node, key.contactKeyId, id)
            val state = stateOf(made, id, room)
            logRequest(id, "answered after ${ms()} ms state=${made.state ?: "none"} fresh=${made.freshlyCreated} stage=${state.stage}" +
                (state.reasonId?.let { " invitation refused reason_id=$it" } ?: ""))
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

    /**
     * The app is in front again: ask ONCE for each contact whose request did not leave, or may not have. Whatever
     * that answers, nothing is asked again until the next return; one that is out is left alone.
     */
    fun onAppForeground() {
        _states.value.filter { (key, s) ->
            (s.stage == RequestStage.NOT_SENT || s.stage == RequestStage.NOT_KNOWN) && key !in running
        }.forEach { (key, s) ->
            val id = newRequestId()
            logRequest(id, "asked again on return after=${s.requestId}")
            start(key.node, key.contactKeyId, OpenWhy.RETURN, s.roomId, id)
        }
    }

    /** The lists already say this conversation exists: a slow answer is then no news about a request. */
    fun knownOpen(node: String, contactKeyId: String) {
        val key = Key(node, contactKeyId)
        _states.update { if (key in it) it else it + (key to ChatRequestState(RequestStage.OPEN, "")) }
    }

    /** The contact was removed: what is known of a request to them goes with it. */
    fun forget(node: String, contactKeyId: String) {
        _states.update { it - Key(node, contactKeyId) }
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
        val jobs = running.values.map { it.job }
        running.clear()
        jobs.forEach { it.cancel() }
        _states.value = emptyMap()
    }

    companion object {
        /** The node's `invitation_refused` with no reason id is read as this one (CSD-091 section 2.4). */
        const val NO_BINDING_KEY = "membership.invitee_has_no_binding_key"

        /** What the node's answer says about the request. */
        fun stateOf(made: ChatCommunity, requestId: String, roomId: String? = null): ChatRequestState {
            val phase = made.pairPhase()
            val room = roomId ?: made.communityId.takeIf { it.isNotBlank() }
            made.invitationRefused?.let {
                return ChatRequestState(RequestStage.NOT_SENT, requestId, it.reasonId ?: NO_BINDING_KEY, roomId = room)
            }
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
