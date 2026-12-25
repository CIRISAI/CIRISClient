package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.localization.LocalizationHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * An answer that was not a success, kept whole (CIRISClient#699).
 *
 * The device answered: it said no, or it said that it failed. Thrown as a bare status, a stopped AI assistant, an ended
 * session and a list that broke all read "Couldn't read this". [message] is the text callers have matched so far
 * (`API error: HTTP 423`); what the device said travels beside it, and [refusedBecause] names the sentence for it.
 */
class AnsweredError(
    message: String,
    /** The status, the reason id and the words of the answer. */
    val refusal: NodeRefusal,
    /** `detail.kind` of a 423: `stopped_by_owner`. */
    val heldKind: String? = null,
    /** Whether the request carried a session. A 401 says "sign in" without one, and "sign in again" with one. */
    val carriedSession: Boolean = true,
) : RuntimeException(message) {
    val status: Int get() = refusal.statusCode

    companion object {
        fun of(message: String, status: Int, body: String, carriedSession: Boolean, retryAfterSeconds: Int? = null) =
            AnsweredError(message, NodeRefusal.fromBody(status, body, retryAfterSeconds), heldKindOf(status, body), carriedSession)
    }
}

/** Who holds the AI assistant, when a 423 says so: `{"detail": {"kind": "stopped_by_owner", …}}`. */
fun heldKindOf(status: Int, body: String): String? {
    if (status != 423) return null
    val detail = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()?.get("detail") as? JsonObject
    return (detail?.get("kind") as? JsonPrimitive)?.takeIf { it.isString }?.content
}

/** The sentences for a no that carries no reason id of its own. */
object RefusedText {
    const val STOPPED = "notice.stop.text"
    const val NOT_SIGNED_IN = "auth.not_signed_in"
    const val SESSION_ENDED = "auth.session_expired"
    const val NOT_THE_OWNER = "auth.not_the_owner"
    const val TOO_MANY_REQUESTS = "mobile.state_too_many_requests"
}

/**
 * Reason ids that are said with the sentence this app has for the same answer. For the `*.refusal.not_owner` ones the
 * bundle keeps the server's own, which speaks of roles ("… require the owner (SYSTEM_ADMIN) role."): a person is shown
 * this one. The owner gate's say the same as theirs here.
 */
private val SAID_PLAINLY = mapOf(
    "auth.owner_gate.not_owner" to RefusedText.NOT_THE_OWNER,
    "admin.refusal.not_owner" to RefusedText.NOT_THE_OWNER,
    "commons_surface.refusal.not_owner" to RefusedText.NOT_THE_OWNER,
    "auth.owner_gate.invalid_session" to RefusedText.SESSION_ENDED,
    "auth.owner_gate.missing_bearer" to RefusedText.NOT_SIGNED_IN,
)

/** The bundle key that says [reasonId] to a person: its own, or the plain sentence for the few in [SAID_PLAINLY]. */
fun sentenceKeyFor(reasonId: String): String = SAID_PLAINLY[reasonId] ?: reasonId

/** Whether the bundle has a sentence under [id]. */
fun bundleHas(id: String): Boolean = LocalizationHelper.getString(id).let { it != id && it.isNotBlank() }

/**
 * Which sentence says why a read was refused, or null when the answer was not a refusal: a failure (5xx), a route that
 * is not there (a bare 404), or a 4xx nobody has words for. An id the device sent and the bundle knows wins; the
 * status decides only where there is none. Pure, but for [known], which asks the bundle.
 */
fun refusedBecause(
    refusal: NodeRefusal,
    heldKind: String? = null,
    carriedSession: Boolean = true,
    known: (String) -> Boolean = ::bundleHas,
): String? {
    val status = refusal.statusCode
    if (status !in 400..499) return null
    refusal.reasonId?.takeIf(known)?.let { return sentenceKeyFor(it) }
    return when {
        heldKind != null -> RefusedText.STOPPED
        status == 401 -> if (carriedSession) RefusedText.SESSION_ENDED else RefusedText.NOT_SIGNED_IN
        status == 403 -> RefusedText.NOT_THE_OWNER
        status == 429 -> RefusedText.TOO_MANY_REQUESTS
        else -> null
    }
}

/**
 * The sentence for a 5xx that names its cause (`memory.graph_unreadable`: the device could not read its own store), or
 * null. Not a no to this person and not a silence either: the device answered, and said what is wrong with it.
 */
fun brokeBecause(refusal: NodeRefusal, known: (String) -> Boolean = ::bundleHas): String? =
    if (refusal.statusCode >= 500) refusal.reasonId?.takeIf(known) else null

/**
 * A 5xx that says of itself that nothing was done. Any other one is no answer to a write: the AI assistant answers one for
 * a write it did make, too. The store's words are of a store that said no (`routes/memory.py`, 3.1.3); the scheduler that
 * isn't there was never asked (`routes/scheduler.py`). `scheduler.failed` is not among them: it may have failed half way.
 */
fun saysNotDone(refusal: NodeRefusal): Boolean = refusal.statusCode >= 500 && refusal.reasonId in NOT_DONE

private val NOT_DONE = setOf("scheduler.unavailable", "memory.not_stored", "memory.not_forgotten")

/**
 * Why an ACT was declined, in words to show, or null when the answer gave none. The bundle's sentence for its reason
 * first; else what the AI assistant or the device said itself, in its own language. Never a status: "HTTP 423" is no reason.
 */
fun declinedBecause(e: Throwable, text: (String) -> String = LocalizationHelper::getString): String? {
    if (e is RuntimeActionDeclined) return e.message?.takeIf { it.isNotBlank() }
    val refusal = (e as? AnsweredError)?.refusal ?: e as? NodeRefusal ?: return null
    val known = { id: String -> text(id).let { it != id && it.isNotBlank() } }
    val key = refusedBecause(refusal, (e as? AnsweredError)?.heldKind, (e as? AnsweredError)?.carriedSession ?: true, known)
        ?: brokeBecause(refusal, known)
    return key?.let(text) ?: refusal.detail?.takeIf { it.isNotBlank() }
}
