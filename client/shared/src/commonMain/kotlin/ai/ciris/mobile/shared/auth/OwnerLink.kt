package ai.ciris.mobile.shared.auth

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * **THE SIGN-IN CHOSEN AT SETUP REACHES THE OWNER** (CIRISClient#436, CIRISServer#992).
 *
 * A device joined by code, or claimed with a held web sign-in, held a Google sign-in the node never tied to the
 * owner: after the session lapsed, that Google account reached an Observer. Right after the owner session
 * exists (the add-device session, or the claim's), the sign-in is linked to the owner:
 *
 *  - a provider: `POST /v1/auth/oauth/link`, Bearer = the owner session, `{provider, hold}` (the held web
 *    sign-in, 30 minutes, one use: so at the join, never later) or `{provider, id_token}` (a native token);
 *    an Observer that held that provider account gives it up. Harmless when already linked;
 *  - a local account: `POST /v1/auth/owner/password` `{password, username?}`; `/v1/auth/login` then gives
 *    the owner's session.
 *
 * Both routes are loopback only and advertised as `auth_link` ([AuthCapability.LINK]); 404 on older nodes,
 * which the client takes silently ([OwnerLinkAnswer.NotServed]).
 */
sealed interface OwnerLinkAnswer {
    /** 200 `{linked, wa_id, provider}` or `{password_set, wa_id}`. */
    data class Linked(val waId: String?, val provider: String?) : OwnerLinkAnswer
    /** The node said no, by its id. Every one of these is final for the credential presented. */
    data class Refused(val reasonId: String, val status: Int) : OwnerLinkAnswer
    /** 404/405: an older node. Today's behaviour; no line. */
    data object NotServed : OwnerLinkAnswer
    /** No answer. */
    data object Unanswered : OwnerLinkAnswer
}

/**
 * The refusal ids the link and owner-password routes answer with, each mapped to a line of the link's own
 * (`mobile.signin_link_*`). Server 0.6.11 (CIRISServer#992) gave each id one text, renaming the route's own
 * refusals (`auth.oauth.link_not_owner`, `auth.owner_password.not_owner`, …); the earlier ids stay mapped for a
 * node that still sends them.
 */
object OwnerLinkRefusal {
    /** That provider account is linked to another account here. */
    const val LINK_TAKEN = "auth.oauth.link_taken"
    /** 0.6.11: the owner already carries a different provider (one per owner on 0.6.11). */
    const val LINK_OWNER_HAS_ONE = "auth.oauth.link_owner_has_one"
    const val LINK_NOT_OWNER = "auth.oauth.link_not_owner"
    const val LINK_MISSING_PROOF = "auth.oauth.link_missing_proof"
    const val LINK_BAD_REQUEST = "auth.oauth.link_bad_request"
    const val LINK_STORE_UNAVAILABLE = "auth.oauth.link_store_unavailable"
    const val HOLD_EXPIRED = "auth.oauth.hold_expired"
    const val HOLD_UNKNOWN = "auth.oauth.hold_unknown"
    const val HOLD_WRONG_PROVIDER = "auth.oauth.hold_wrong_provider"
    const val NATIVE_TOKEN_INVALID = "auth.oauth.native_token_invalid"
    /** Before 0.6.11 the link's owner refusal; still the owner gate's elsewhere. */
    const val NOT_OWNER = "auth.owner_gate.not_owner"
    const val INVALID_SESSION = "auth.owner_gate.invalid_session"
    const val MISSING_BEARER = "auth.owner_gate.missing_bearer"
    const val LOOPBACK_ONLY = "auth.loopback_only"
    const val PASSWORD_TOO_SHORT = "auth.owner_password.too_short"
    const val USERNAME_TAKEN = "auth.owner_password.username_taken"
    const val PASSWORD_NOT_OWNER = "auth.owner_password.not_owner"
    const val PASSWORD_BAD_REQUEST = "auth.owner_password.bad_request"
    const val OWNER_PENDING_ID = OWNER_PENDING

    private val LINES: Map<String, String> = mapOf(
        LINK_TAKEN to "link_taken",
        LINK_OWNER_HAS_ONE to "owner_has_one",
        LINK_NOT_OWNER to "not_owner",
        NOT_OWNER to "not_owner",
        PASSWORD_NOT_OWNER to "not_owner",
        LINK_MISSING_PROOF to "missing_proof",
        LINK_BAD_REQUEST to "bad_request",
        PASSWORD_BAD_REQUEST to "bad_request",
        LINK_STORE_UNAVAILABLE to "store_unavailable",
        HOLD_EXPIRED to "hold_expired",
        HOLD_UNKNOWN to "hold_unknown",
        HOLD_WRONG_PROVIDER to "hold_wrong_provider",
        NATIVE_TOKEN_INVALID to "native_token_invalid",
        OWNER_PENDING_ID to "owner_pending",
        INVALID_SESSION to "invalid_session",
        MISSING_BEARER to "missing_bearer",
        LOOPBACK_ONLY to "loopback_only",
        PASSWORD_TOO_SHORT to "too_short",
        USERNAME_TAKEN to "username_taken",
    )

    val ALL: List<String> = LINES.keys.toList()

    /**
     * The bundle key the link line draws a refusal by (`mobile.signin_link_*`). Not the node's own `auth.*`
     * entry: `auth.owner_gate.not_owner` there says "contacts and chat are owner surfaces", which is not what a
     * refused link means. Null for an id this client has no line for (the line then says "the node said no",
     * never the raw id).
     */
    fun key(id: String?): String? = id?.let { LINES[it] }?.let { "mobile.signin_link_$it" }
}

private val linkWire = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * The client's id for a native sign-in the node HELD instead of answering with a session (CIRISServer#992): on a
 * personal node with no owner yet, `POST /v1/auth/native/{provider}` answers 200 `{held: true, hold, …}` and no
 * access token ("No observer should have ever been created", Eric). Not a failure and not a sign-in: the node
 * writes it onto the owner when the claim or the join gives it one. Drawn by `mobile.signin_held_until_owner`.
 */
const val HELD_UNTIL_OWNER = "mobile.signin_held_until_owner"

/** `auth.oauth.owner_pending` (409): a hold applied, or a sign-in made over the network, before the node has an owner. */
const val OWNER_PENDING = "auth.oauth.owner_pending"

/** A 2xx native-sign-in body that is a held sign-in, as a typed refusal by [HELD_UNTIL_OWNER]; null for anything else. */
fun heldInsteadOfSession(raw: String?): ai.ciris.mobile.shared.api.NodeRefusal? {
    val o = try {
        raw?.takeIf { it.isNotBlank() }?.let { linkWire.parseToJsonElement(it) as? JsonObject }
    } catch (_: Exception) { null } ?: return null
    val held = (o["held"] as? JsonPrimitive)?.booleanOrNull == true
    val token = (o["access_token"] as? JsonPrimitive)?.contentOrNull
    return if (held && token.isNullOrBlank()) ai.ciris.mobile.shared.api.NodeRefusal(HELD_UNTIL_OWNER, null, 200) else null
}

/** Classify a link or owner-password answer. Pure. */
fun ownerLinkAnswerFrom(status: Int, body: String?): OwnerLinkAnswer = when {
    status in 200..299 -> {
        val o = try {
            body?.takeIf { it.isNotBlank() }?.let { linkWire.parseToJsonElement(it) as? JsonObject }?.let { (it["data"] as? JsonObject) ?: it }
        } catch (_: Exception) { null }
        fun s(k: String) = (o?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        fun b(k: String) = (o?.get(k) as? JsonPrimitive)?.booleanOrNull
        when {
            o == null -> OwnerLinkAnswer.Unanswered
            b("linked") == false || b("password_set") == false -> OwnerLinkAnswer.Unanswered
            else -> OwnerLinkAnswer.Linked(s("wa_id"), s("provider"))
        }
    }
    (status == 404 || status == 405) && authReasonId(body) == null -> OwnerLinkAnswer.NotServed
    status in 400..499 -> OwnerLinkAnswer.Refused(authReasonId(body) ?: "http.$status", status)
    else -> OwnerLinkAnswer.Unanswered
}
