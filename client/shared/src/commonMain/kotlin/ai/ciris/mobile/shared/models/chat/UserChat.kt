package ai.ciris.mobile.shared.models.chat

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer

/**
 * **User-to-user chat — the CEG object model, not a message model.**
 *
 * A chat message IS a `scores` attestation on `chat:message:v1`, authored by the
 * owner's federation identity and placed at the `community` cohort scope. The
 * server projects it (`src/contacts_chat.rs::ChatMessage`) with its CEG identity
 * intact — `attestation_id`, `attesting_key_id`, `cohort_scope`, and the folded
 * `status` — precisely so the client can render it with the SAME
 * `AttestationCard` + `AttestationHamburger` it uses for every other attestation.
 *
 * Do not add a `{from, text, at}` convenience shape here. A second, weaker
 * object model for rows that are ordinary attestations is exactly what the
 * server's own doc comment refuses to ship.
 */
@Serializable
data class CegChatMessage(
    @SerialName("attestation_id")
    val attestationId: String,
    /**
     * **WHAT SIGNED IT — the NODE's engine key, not the person.**
     *
     * Do NOT render this as "who wrote this". Messages are authored by a human
     * and signed by the box they used; reading the sender off this field labels
     * every message with the node, on your own messages and the far side's
     * alike. That is the one-name-two-axes mistake this codebase keeps paying
     * for. [author] is the other axis.
     */
    @SerialName("attesting_key_id")
    val attestingKeyId: String = "",
    /**
     * **WHO WROTE IT** — the human's fed-ID, recovered by the server from the
     * signed envelope's `on_behalf_of_key_id`, so it is covered by the signature
     * rather than asserted beside it.
     *
     * Null on rows from a node that predates the split. Callers fall back to
     * [attestingKeyId] and must NOT mark such a row broken — an old row is not a
     * bad row, and the two fields genuinely coincided before the node key became
     * the attester.
     */
    val author: String? = null,
    /**
     * 0.6 (F7, CIRISServer 2026-12-05): the fed-ID behind [author] when this node has
     * opened that room key's binding, or the room is public. Absent otherwise — never
     * the room key repeated. For NAMING only; who is who stays [speakerKeyId].
     */
    @SerialName("author_person")
    val authorPerson: String? = null,
    /** Server 0.6.7 (CIRISServer#964): the author's name, present when [authorPerson] is. A label only. */
    @SerialName("author_name")
    val authorName: String? = null,
    @SerialName("attested_key_id")
    val attestedKeyId: String = "",
    @SerialName("attestation_type")
    val attestationType: String = "scores",
    @SerialName("subject_key_ids")
    val subjectKeyIds: List<String> = emptyList(),
    @SerialName("cohort_scope")
    val cohortScope: String = COHORT_SCOPE_COMMUNITY,
    @SerialName("community_id")
    val communityId: String = "",
    /** `live` | `superseded` | `withdrawn` | `recanted` — persist's own vocabulary. */
    val status: String = STATUS_LIVE,
    /** The composer row that produced a non-`live` [status]; omitted when live. */
    @SerialName("status_attestation_id")
    val statusAttestationId: String? = null,
    /**
     * The revisions THIS viewer may make to THIS row, as the node judges them
     * (`supersede` | `withdraw` | `recant`: author-only, live-only). Null on a
     * node that predates the revision routes — not "none allowed".
     */
    @SerialName("viewer_ops")
    val viewerOps: List<String>? = null,
    /**
     * Empty for a row that has no words. 0.6 sends `"body": null` for one (a
     * call's `chat:call:v1` row), and one such row must not cost the transcript.
     */
    @Serializable(with = NullAsEmptyString::class)
    val body: String = "",
    /** The row's dimension where the node sends it (0.6): `chat:call:v1` is a call opening, not a message. */
    val dimension: String? = null,
    @SerialName("content_type")
    val contentType: String = "text/plain",
    /** RFC3339. The transcript is ordered by this, ascending (OLDEST FIRST). */
    @SerialName("asserted_at")
    val assertedAt: String = "",
    /**
     * `true` when this node's owner is the AUTHOR — the same source as [author],
     * NOT the attester. Drives alignment and viewer authority.
     */
    val mine: Boolean = false,

    // ── CIRISClient#37: two axes, not one role ────────────────────────────

    /**
     * What this entry IS: `message` | `system` | `error`.
     *
     * A system note belongs IN the transcript, in order — not a toast, not a
     * dialog. "The room's key exchange has not finished" is part of the story of
     * the conversation, and lifting it out of sequence loses when it happened.
     */
    val kind: String = KIND_MESSAGE,

    /**
     * What the author IS: `person` | `agent` | `node` | `other` | `unknown`.
     *
     * A fact about the entry, identical for every viewer. Crucially separate
     * from [relation], which is not.
     */
    @SerialName("author_kind")
    val authorKind: String = AUTHOR_KIND_UNKNOWN,

    /**
     * Roster metadata: `founder` | `member` | operator-defined. DISPLAY ONLY.
     *
     * **Never derive moderation from this.** Moderation is a delegable duty, not
     * a role (CC §4.5.x): a founder appoints a moderator with a scoped
     * `delegates_to`, so a plain `member` can hold real authority while a
     * `founder` holds none. Reading a mod badge off this field renders the first
     * as an ordinary participant and the second as a moderator, both wrongly.
     * [authorDuties] is the signal.
     *
     * The vocabulary is OPEN, so an unrecognised value is an ordinary member,
     * never an error.
     */
    @SerialName("author_role")
    val authorRole: String? = null,

    /**
     * What the author actually HOLDS in this community: `moderate`, `takedown`,
     * `review`. Backed by persist's `admission::is_named_moderator` — a live
     * scope-bearing delegation chain, fail-closed.
     *
     * Open-ended: ignore entries you do not recognise rather than failing, since
     * new duty scopes may be added.
     *
     * Empty on someone the roster calls a founder is a LEGITIMATE state, not a
     * bug — it means no live steward-bound chain currently reaches them.
     */
    @SerialName("author_duties")
    val authorDuties: List<String> = emptyList(),

    /**
     * The viewer's relationship to the author: `self` | `own_agent` | `other` |
     * `none`.
     *
     * VIEWER-DEPENDENT, and the only field here that is. The rows themselves
     * replicate byte-identically to every member, so this is the server's
     * convenience for THIS reader — which is exactly why it cannot be fused
     * with [authorKind] into one flat enum.
     */
    val relation: String? = null,

    /** Localization key for a `system`/`error` entry; absent on a `message`. */
    @SerialName("message_id")
    val messageId: String? = null,

    /**
     * Why the row could not be opened, when [body] is absent — a TOKEN, one of
     * `contacts_chat.rs::UNOPENED_REASONS` (`not_fetched`, `not_granted`,
     * `evicted`, `seal_mismatch`, `malformed_row`, `not_text`, `substrate`)
     * since ciris-server 0.5.218 (CIRISServer#602). Branch on this; show
     * [unopenedDetail]. A 0.5.217 node sent edge's `Display` text here instead
     * (`"not_fetched: <sentence>"`); [unopenedText] reads both shapes.
     */
    @SerialName("unopened_reason")
    val unopenedReason: String? = null,
    /** The substrate's own sentence for [unopenedReason] — for a person or a log, never for branching. */
    @SerialName("unopened_detail")
    val unopenedDetail: String? = null,
    /** The room file this message carries (0.5.243), its body the caption. An edit keeps it. */
    val attachment: String? = null,
    /** Absent when no moderator ever flagged this message. */
    val moderation: RoomModeration? = null,
    /**
     * 0.6: a file sent INSIDE this message (`{name, mime, size, sha256}`), its
     * [body] `""`. Its bytes are not in the transcript. Null on 0.5, whose file
     * rides as [attachment].
     */
    val file: ChatInlineFile? = null,
    /** 0.6: the row id (64 hex) this message answers, as that row was named then ([answeredWords]). */
    @SerialName("reply_to")
    val replyTo: String? = null,
    /** 0.6: the emoji, on a row that is a reaction. Read so that the row is known for what it is; it is not drawn ([isWordless]). */
    val reaction: String? = null,
    /** 0.6: the id this message had before its last edit. [attestationId] is the edit's own. */
    val edits: String? = null,
) {
    val isLive: Boolean get() = status == STATUS_LIVE

    /**
     * Who to NAME as the speaker. [author] when the node sent one, else the
     * attester — the pre-split shape, where the two coincided.
     */
    val speakerKeyId: String get() = author?.takeIf { it.isNotBlank() } ?: attestingKeyId

    /** The key to NAME the speaker by: their fed-ID when the node sent it, else [speakerKeyId]. */
    val nameKeyId: String get() = authorPerson?.takeIf { it.isNotBlank() } ?: speakerKeyId

    /**
     * The signature and the authorship are genuinely different parties, so both
     * are worth showing. False on an old row, where naming them separately would
     * invent a distinction the row does not carry.
     */
    val authorDiffersFromAttester: Boolean
        get() = author?.takeIf { it.isNotBlank() }?.let { it != attestingKeyId } ?: false

    /** A system note or an error — rendered in the transcript, never as a bubble. */
    val isSystemEntry: Boolean get() = kind == KIND_SYSTEM || kind == KIND_ERROR

    /** The row a call's opener writes (CSD-134): shown as a line saying who started a call. */
    val isCallRow: Boolean get() = dimension == DIMENSION_CALL

    /**
     * A live row this build has nothing to show for: no words, and it is not a
     * call, a file, or a row that did not open. 0.6 sends these for a reaction
     * and for any inner kind the node does not render yet (CIRISServer,
     * 2026-12-02). It is left out of the transcript, never drawn as an empty bubble.
     */
    val isWordless: Boolean get() = !isSystemEntry && !isCallRow && body.isEmpty() &&
        status == STATUS_LIVE && unopenedReason == null && attachment == null && file == null &&
        dimension != null && dimension != DIMENSION_FILE

    /**
     * Show a moderator indicator?
     *
     * Duties, never role. See [authorDuties]. Empty is an ordinary member —
     * including for a roster founder, which is a legitimate state.
     */
    val moderates: Boolean get() = authorDuties.isNotEmpty()

    /**
     * The author is an agent this viewer owns.
     *
     * NOT the same as [mine], and the difference is the point: an own-agent row
     * shares an OWNER with the viewer but is not the viewer SPEAKING. Rendering
     * it as the user's own message attributes a machine's words to a human.
     */
    val isOwnAgent: Boolean
        get() = authorKind == AUTHOR_KIND_AGENT && relation == RELATION_OWN_AGENT

    /**
     * Directory resolution has not answered yet. Render NEUTRALLY and re-resolve
     * later; falling back to `person` states something the row does not say, and
     * is the same absence-as-negative mistake as #21 and #34.
     */
    val authorIsUnresolved: Boolean get() = authorKind == AUTHOR_KIND_UNKNOWN

    companion object {
        const val KIND_MESSAGE = "message"
        const val KIND_SYSTEM = "system"
        const val DIMENSION_CALL = "chat:call:v1"
        const val DIMENSION_FILE = "file:v1"
        const val KIND_ERROR = "error"
        const val AUTHOR_KIND_PERSON = "person"
        const val AUTHOR_KIND_AGENT = "agent"
        const val AUTHOR_KIND_NODE = "node"
        const val AUTHOR_KIND_OTHER = "other"
        const val AUTHOR_KIND_UNKNOWN = "unknown"
        const val RELATION_SELF = "self"
        const val RELATION_OWN_AGENT = "own_agent"
        const val RELATION_OTHER = "other"
        const val RELATION_NONE = "none"
        const val DUTY_MODERATE = "moderate"
        const val DUTY_TAKEDOWN = "takedown"
        const val DUTY_REVIEW = "review"
        const val STATUS_LIVE = "live"
        const val STATUS_SUPERSEDED = "superseded"
        const val STATUS_WITHDRAWN = "withdrawn"
        const val STATUS_RECANTED = "recanted"
        const val COHORT_SCOPE_COMMUNITY = "community"
    }
}

/** The longest a quoted message is, in characters. */
private const val QUOTE_LENGTH = 80

/**
 * What this message answers, in the words of that one, or its file's name. Null where it answers none, and where this
 * transcript has no words for it: it is not there, it was taken back, it is held, or it did not open. The answer names
 * the row as it was then: a message edited since goes by a new id, and says the one it had before in [CegChatMessage.edits].
 */
fun CegChatMessage.answeredWords(transcript: List<CegChatMessage>): String? {
    val id = replyTo?.takeIf { it.isNotBlank() } ?: return null
    val said = transcript.firstOrNull { it.attestationId == id } ?: transcript.firstOrNull { it.edits == id } ?: return null
    if (!said.isLive || said.isSystemEntry || said.unopenedReason != null || isHeld(said.unopenedReason, said.moderation)) return null
    val words = said.body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: said.file?.name?.trim().orEmpty()
    if (words.length <= QUOTE_LENGTH) return words.ifEmpty { null }
    // Never through the middle of a character that takes two units.
    val end = if (words[QUOTE_LENGTH - 2].isHighSurrogate()) QUOTE_LENGTH - 2 else QUOTE_LENGTH - 1
    return words.take(end).trimEnd() + "…"
}

/** 0.6: the file a message carries inside itself. */
@Serializable
data class ChatInlineFile(
    val name: String = "",
    val mime: String? = null,
    val size: Long = 0,
    val sha256: String? = null,
    /** `bytes_in_row`: true when the bytes travel with the row. Null when the node did not say. */
    @SerialName("bytes_in_row") val bytesInRow: Boolean? = null,
)

/** ``POST /v1/chat`` body — open (or re-open) the two-member room with `key_id`. */
/** One step of a message's lifecycle (`GET …/messages/{id}/history`), oldest first. */
@Serializable
data class ChatHistoryStep(
    @SerialName("attestation_id")
    val attestationId: String,
    /** `post` | `supersede` | `withdraw` | `recant`. */
    val op: String,
    @SerialName("attesting_key_id")
    val attestingKeyId: String? = null,
    val author: String? = null,
    @SerialName("asserted_at")
    val assertedAt: String? = null,
    val body: String? = null,
    /** A withdraw's or recant's reason code; an unknown code is shown as is. */
    val reason: String? = null,
)

/**
 * The reason codes a revision may carry (edge `chat::ComposerReason`), sent as
 * lowercase strings. A code from the other op is refused `chat.reason_invalid`.
 * The reason is plaintext to every room holder.
 */
object ChatRevisionReason {
    val WITHDRAW = listOf("unspecified", "sent_in_error", "privacy", "outdated")
    val RECANT = listOf("unspecified", "incorrect")
}

@Serializable
data class ChatMessageHistory(val chain: List<ChatHistoryStep> = emptyList())

@Serializable
data class StartChatRequest(
    @SerialName("key_id")
    val keyId: String,
)

/**
 * ``POST /v1/chat`` → the pair community.
 *
 * [communityId] is DERIVED from the two `key_id`s sorted, so both ends dial the
 * same room without agreeing on who initiated; [freshlyCreated] is `false` when
 * the existing row was returned rather than re-authored.
 */
@Serializable
data class ChatCommunity(
    /** Blank only on a 202 from a node that keeps requests: no room yet, and [request] is what to follow. */
    @SerialName("community_id")
    val communityId: String = "",
    @SerialName("community_name")
    val communityName: String = "",
    @SerialName("member_key_ids")
    val memberKeyIds: List<String> = emptyList(),
    @SerialName("cohort_scope")
    val cohortScope: String = CegChatMessage.COHORT_SCOPE_COMMUNITY,
    @SerialName("freshly_created")
    val freshlyCreated: Boolean = false,
    /** 0.6: this person was already seated in the room, so the answer is a read and nothing was written. */
    @SerialName("already_member")
    val alreadyMember: Boolean = false,
    /**
     * Where the two-step join stands (ciris-server 0.5.218, CIRISServer#706):
     * `open` / `invited` / `accepted` / `awaiting_invitation`. Since persist
     * v52 a pair room is founded by ONE person and the other joins by
     * accepting an invitation, so a room can exist with one member and
     * nothing wrong. NULL on a 0.5.217 node, which never sends it — and then
     * the room behaves exactly as it always did ([pairPhase]).
     */
    val state: String? = null,
    /** The invitation's id (`membership:proposal:v1`), when there is one. */
    @SerialName("proposal_id")
    val proposalId: String? = null,
    /**
     * 0.6 (CIRISServer d05e8183): why the invitation did not leave, or null
     * when it did. The room exists either way, but until this clears the
     * other person has not been invited and will not see a message.
     */
    @SerialName("invitation_refused")
    val invitationRefused: InvitationRefused? = null,
    /** The request the node keeps for this person (`contacts:connect-request`); null where both are already in the chat. */
    val request: ai.ciris.mobile.shared.models.federation.ConnectRequest? = null,
) {
    companion object {
        const val STATE_OPEN = "open"
        /** This side opened it and invited the other person; they have not accepted. */
        const val STATE_INVITED = "invited"
        /** The invitation is accepted; the opener's node has not seated the joiner yet. */
        const val STATE_ACCEPTED = "accepted"
        /** The other person's side founds the room; their invitation has not reached here yet. */
        const val STATE_AWAITING_INVITATION = "awaiting_invitation"
    }
}

/**
 * **What a pair room IS right now, for the person looking at it** — one of four
 * phases, decided from the server's answer and nothing else.
 *
 * The order of the checks is the point:
 *
 *  1. No `state` (a 0.5.217 node) → [PairPhase.OPEN]: that node opens a room in
 *     one step and the client behaves exactly as it did.
 *  2. Both people on the active roster → [PairPhase.OPEN], whatever `state`
 *     says. The roster is the fold; `state` is the route's account of the
 *     join, and at 0.5.218 the JOINER's `POST /v1/chat` answers
 *     `awaiting_invitation` even after it has been seated (the joiner branch
 *     returns before it looks at the room) — a seated person must never be
 *     told to wait.
 *  3. `invited` → [PairPhase.WAITING_FOR_THEM]; `accepted` → [PairPhase.JOINING].
 *  4. `awaiting_invitation` → [PairPhase.JOINING] when this person already
 *     accepted here (the same route answers it after an accept, because the
 *     invitation it accepted is no longer pending), else
 *     [PairPhase.WAITING_FOR_THEIR_SIDE].
 *  5. A token this client does not know → [PairPhase.OPEN], as on 0.5.217:
 *     a word nobody documented must not lock a person out of a room.
 */
enum class PairPhase {
    /** A normal room: the transcript and the composer. */
    OPEN,
    /** I opened it; the other person has not accepted the invitation. */
    WAITING_FOR_THEM,
    /** The invitation is accepted; the room opens when both devices have caught up. */
    JOINING,
    /** The other person's side opens it; my request is kept until their invitation arrives. */
    WAITING_FOR_THEIR_SIDE,
}

fun ChatCommunity.pairPhase(acceptedHere: Boolean = false): PairPhase = when {
    state == null -> PairPhase.OPEN
    memberKeyIds.distinct().size >= 2 -> PairPhase.OPEN
    state == ChatCommunity.STATE_OPEN -> PairPhase.OPEN
    state == ChatCommunity.STATE_INVITED -> PairPhase.WAITING_FOR_THEM
    state == ChatCommunity.STATE_ACCEPTED -> PairPhase.JOINING
    state == ChatCommunity.STATE_AWAITING_INVITATION ->
        if (acceptedHere) PairPhase.JOINING else PairPhase.WAITING_FOR_THEIR_SIDE
    else -> PairPhase.OPEN
}

/** The `chat:pair:v1:` id prefix — edge's `PAIR_COMMUNITY_PREFIX`. */
const val PAIR_ROOM_PREFIX = "chat:pair:v1:"

/**
 * The PAIR-ROOM rows of `GET /v1/self/invites` (ciris-server 0.5.218), read
 * through CSD-106's one inbox model ([ai.ciris.mobile.shared.models.federation.InviteInbox]).
 * The hubs' inbox leaves these out; People shows each on its contact's row.
 * `is_pair_room` is the server's word; the id prefix is the same fact,
 * checked too, so a family's or community's invitation is never taken for a
 * conversation. `proposer_key_id` on these rows is the other person's NODE
 * (edge founds a pair room with the node signer), so a row is matched to a
 * contact by `group_id` — that contact's derived `chat_community_id` — never
 * by the proposer.
 */
val ai.ciris.mobile.shared.models.federation.InviteInbox.pairRooms: List<ai.ciris.mobile.shared.models.federation.InboxInvite>
    get() = invites.filter { it.proven && !it.superseded && it.isPairRoom && (it.groupId.startsWith(PAIR_ROOM_PREFIX) || !it.chatWith.isNullOrBlank()) }

/**
 * The two-person invitations whose sender the node did NOT prove (CIRISClient#646). One whose row is not marked a pair
 * is in the groups' inbox, in the same words. Never in [pairRooms], so never on a
 * contact's row: they are drawn apart, as "Someone who says they are …" (CSD-109).
 */
val ai.ciris.mobile.shared.models.federation.InviteInbox.unprovenPairRooms: List<ai.ciris.mobile.shared.models.federation.InboxInvite>
    get() = invites.filter { !it.proven && !it.superseded && it.isPairRoom }

/** ``GET /v1/chat/{community_id}/messages`` → the transcript, OLDEST FIRST. */
@Serializable
data class ChatTranscript(
    @SerialName("community_id")
    val communityId: String = "",
    /**
     * The duties THIS viewer holds in the room (`moderate`, `takedown`, …), as
     * the node's duty gate computes them. Null on a node that does not say;
     * the client then reads the viewer's own messages' `author_duties`.
     */
    @SerialName("viewer_duties")
    val viewerDuties: List<String>? = null,
    /** This node takes an attachment on the send (0.5.243). Absent on an older node, which would drop the file. */
    @SerialName("accepts_attachments")
    val acceptsAttachments: Boolean = false,
    @SerialName("cohort_scope")
    val cohortScope: String = CegChatMessage.COHORT_SCOPE_COMMUNITY,
    val messages: List<CegChatMessage> = emptyList(),
    /**
     * How many people SAID something. System notes are excluded, so an unstarted
     * conversation is `total: 0` with one entry in [messages].
     *
     * Drive unread badges off this, never off `messages.size` — a room that has
     * only ever emitted "waiting for them to join" would otherwise show as
     * having unread traffic (CIRISClient#37).
     */
    val total: Int = 0,
    /**
     * The room is usable end to end.
     *
     * Distinct from "no error": a room can be waiting on a peer with nothing
     * wrong.
     */
    val ready: Boolean = false,
    /**
     * This state resolves WITHOUT the user doing anything.
     *
     * When true there must be NO retry button. Both waiting states clear when
     * the peer's row replicates; a human pressing retry changes nothing, and
     * offering the control says otherwise — it converts patience into a
     * suspicion that something is broken.
     */
    @SerialName("converges_on_its_own")
    val convergesOnItsOwn: Boolean = false,
    /**
     * 0.6: what a withdraw does on THIS node, `{message, file}`. Absent on 0.5,
     * which is read as the 62.0.2 reading (see [WithdrawEffect]).
     */
    @SerialName("withdraw_effect")
    val withdrawEffect: WithdrawEffect? = null,
)

/**
 * The transcript's `withdraw_effect` (CSD-091 §2.3.1). [message] is `body_kept`
 * (persist 62.0.2, and a 0.5 node) or `words_removed_except_signer` (62.0.3);
 * [file] is `bytes_cut_at_author` or `bytes_removed_except_signer`. Any other
 * value is unknown, and the screen falls back to the cautious wording.
 */
@Serializable
data class WithdrawEffect(val message: String? = null, val file: String? = null) {
    companion object {
        const val BODY_KEPT = "body_kept"
        const val WORDS_REMOVED = "words_removed_except_signer"
        const val BYTES_REMOVED = "bytes_removed_except_signer"

        /**
         * The bundle key of the sentence said after a FILE withdraw, from `withdraw_effect.file`.
         * No effect read (0.5, or a 0.6 read that did not carry it): the sentence that says only
         * who no longer sees it. An unknown value takes a sentence that claims nothing of the
         * bytes. The node's copy is never said to be destroyed: the signer keeps its own.
         */
        fun fileSentenceKey(effect: WithdrawEffect?): String = when (effect?.file) {
            null -> "mobile.files_act_withdrawn"
            BYTES_REMOVED -> "mobile.files_act_withdrawn_bytes_removed"
            else -> "mobile.files_act_withdrawn_unknown"
        }

        /**
         * The bundle key of the sentence said after a message withdraw. [effect]
         * (or one with no `message`) is a node that sends none (0.5): read as `body_kept`. An unknown
         * value is NOT read as either: it takes the cautious sentence, which claims
         * neither that the words are kept nor that they are removed.
         */
        fun messageSentenceKey(effect: WithdrawEffect?): String = when (effect?.message ?: BODY_KEPT) {
            BODY_KEPT -> "mobile.chat_withdraw_effect_body_kept"
            WORDS_REMOVED -> "mobile.chat_withdraw_effect_words_removed"
            else -> "mobile.chat_withdraw_effect_unknown"
        }
    }
}

/** ``POST /v1/chat/{community_id}/messages`` body. */
@Serializable
data class SendChatMessageRequest(
    val body: String,
    @SerialName("content_type")
    val contentType: String? = null,
)

/**
 * ``POST /v1/chat/{community_id}/messages`` → the emitted attestation.
 *
 * [message] is `null` when the row LANDED but the read-back projection did not
 * resolve. That is a SUCCESS, not a failure — the server says so explicitly
 * rather than reporting a failed send. Treat it as sent and refresh the list.
 */
@Serializable
data class SendChatMessageResult(
    @SerialName("attestation_id")
    val attestationId: String,
    @SerialName("community_id")
    val communityId: String = "",
    @SerialName("cohort_scope")
    val cohortScope: String = CegChatMessage.COHORT_SCOPE_COMMUNITY,
    val message: CegChatMessage? = null,
)

/** `invitation_refused` on a 0.6 `POST /v1/chat` answer. */
@Serializable
data class InvitationRefused(
    @SerialName("reason_id") val reasonId: String? = null,
    val error: String? = null,
)

/** A JSON `null` read as the empty string, for a text member a node may send as null. */
object NullAsEmptyString : kotlinx.serialization.KSerializer<String> {
    private val inner: kotlinx.serialization.KSerializer<String?> = String.serializer().nullable
    override val descriptor = inner.descriptor
    override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): String = inner.deserialize(decoder).orEmpty()
    override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: String) = inner.serialize(encoder, value)
}

/**
 * Who is in a PAIR room, as far as this client can honestly say (CSD-091, who can see this).
 *
 * A pair room is "you and them" only until somebody is added: a 0.6 node lists a
 * two-person room as an ordinary room and reopens it by the same call whatever its
 * roster has become, and its `POST /v1/chat` answer names only this person's room
 * key. So on 0.6 the roster is NOT KNOWN from that answer, and the header says so
 * rather than assume two. Anyone besides the viewer who has written here is
 * evidence of more: two or more such people means the room is not one-to-one.
 */
sealed interface PairRoster {
    /** The node's own roster, counted. */
    data class Count(val people: Int) : PairRoster
    /** The node did not say who is in the room. Never drawn as two. */
    data object Unknown : PairRoster
    /** More than the viewer and one other: [people] is a floor (readers who never wrote are not seen); [others] are who wrote. */
    data class Widened(val people: Int, val others: List<String>) : PairRoster
}

fun pairRoster(memberKeyIds: List<String>, messages: List<CegChatMessage>, edition2: Boolean): PairRoster {
    val roster = memberKeyIds.distinct().size
    // Not the viewer, not a system line, not a call: people who wrote here. By the person where the node names them: one
    // person has another key in each room, and their one chat can hold the messages of several (`chat:one-per-person`).
    val others = messages.filter { !it.isSystemEntry && !it.isCallRow && !it.mine }
        .map { it.nameKeyId }.filter { it.isNotBlank() }.distinct()
    return when {
        roster >= 3 -> PairRoster.Widened(roster, others)
        others.size >= 2 -> PairRoster.Widened(maxOf(roster, others.size + 1), others)
        edition2 && roster < 2 -> PairRoster.Unknown
        roster > 0 -> PairRoster.Count(roster)
        else -> PairRoster.Unknown
    }
}
