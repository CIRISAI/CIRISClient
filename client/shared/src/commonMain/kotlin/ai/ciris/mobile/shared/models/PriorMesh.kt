package ai.ciris.mobile.shared.models

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * The earlier mesh this node's home held before a clean-mesh upgrade (CSD-088 §2.3).
 *
 * Server 0.6 (v62) starts a new mesh. When it starts over a home that held a 0.5.x
 * mesh, it moves the old data aside, never reads it, and says so on
 * `GET /v1/setup/status` as `prior_mesh: {edition, reset_at, archive_until}` until
 * setup completes. When the member is absent, the install is new.
 *
 * The client shows the notice whenever the member is present. It checks no other
 * member and keeps no record of its own: the node did the reset, so the node
 * knows (CIRISServer, 2026-11-30).
 */
data class PriorMesh(
    /** The edition the home held: 1 for the 0.5.x mesh. Null if the node didn't say. */
    val edition: Int?,
    /** When the node set the old mesh aside (RFC 3339), as sent. */
    val resetAt: String?,
    /** When the node deletes the set-aside data (RFC 3339), as sent. */
    val archiveUntil: String?,
) {
    companion object {
        /**
         * `prior_mesh` from a setup-status body, flat or inside `{"data": …}`.
         * Null when absent, null, or not an object: no notice.
         */
        fun fromSetupStatus(body: JsonObject): PriorMesh? {
            val root = (body["data"] as? JsonObject) ?: body
            val o = root["prior_mesh"] as? JsonObject ?: return null
            fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            return PriorMesh(
                edition = (o["edition"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull,
                resetAt = str("reset_at"),
                archiveUntil = str("archive_until"),
            )
        }
    }
}
