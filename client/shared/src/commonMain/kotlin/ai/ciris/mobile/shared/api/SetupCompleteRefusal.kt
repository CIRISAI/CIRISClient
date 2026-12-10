package ai.ciris.mobile.shared.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * A named refusal of the agent's `POST /v1/setup/complete` (CSD-082, CSD-083).
 *
 * PROVISIONAL: shapes from the agent owner's word on the 0.6 branch, not run on a
 * released wheel.
 *
 *  - 409 `{error: "owner_not_verifiable" | "node_unclaimed", reason, checked, ...}`.
 *    `reason` is a node token passed through, or one of three the agent supplies
 *    when the node was not asked (`checked: false`): `owner_standing_unreadable`
 *    (asking again can succeed), `owner_standing_unavailable` and `no_node`
 *    (asking again can never succeed).
 *  - 423 `{detail: {kind: "stopped_by_owner", message, since}}`.
 *
 * `message` is for logs; it is never read here, so it can never reach a screen.
 */
internal data class SetupCompleteRefusal(
    val refusal: String,
    val reason: String? = null,
    val checked: Boolean? = null,
)

private val refusalJson = Json { ignoreUnknownKeys = true; isLenient = true }

internal fun readSetupCompleteRefusal(status: Int, body: String): SetupCompleteRefusal? {
    val root = runCatching { refusalJson.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
    fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
    return when (status) {
        423 -> {
            // Wrapped under `detail` (the agent's typed body); the bare form is tolerated.
            val detail = (root["detail"] as? JsonObject) ?: root
            // Any named kind is a hold (stopped_by_owner, paused, halted,
            // setup_incomplete); `message` and `since` are not kept.
            detail.str("kind")?.takeIf { it.matches(Regex("[a-z0-9_]+")) }?.let { SetupCompleteRefusal(it) }
        }
        409 -> {
            // A FastAPI front door may nest the same object under `detail`.
            val o = (root["detail"] as? JsonObject)?.takeIf { it["error"] != null } ?: root
            val name = o.str("error")
            if (name == "owner_not_verifiable" || name == "node_unclaimed") {
                SetupCompleteRefusal(
                    refusal = name,
                    reason = o.str("reason"),
                    checked = (o["checked"] as? JsonPrimitive)?.booleanOrNull,
                )
            } else null
        }
        else -> null
    }
}
