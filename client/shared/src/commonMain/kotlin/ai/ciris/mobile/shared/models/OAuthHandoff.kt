package ai.ciris.mobile.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A completed browser sign-in, collected by the desktop app that started it.
 *
 * The browser and the app are two processes for one act, so the node parks this
 * against the app's nonce and hands it over exactly once. It carries the
 * identity as well as the bearer on purpose: on first run the wizard derives the
 * federation-ID name from `<provider>-<subject>`, and an app holding only a
 * session would know it was signed in without knowing as whom.
 */
@Serializable
data class OAuthHandoff(
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("token_type")
    val tokenType: String = "Bearer",
    @SerialName("expires_in")
    val expiresIn: Long = 0,
    /** The local certificate this sign-in resolved to (or created). */
    @SerialName("user_id")
    val userId: String = "",
    val role: String = "",
    val provider: String = "",
    /** The provider's stable subject — the fed-ID name is derived from it. */
    @SerialName("external_id")
    val externalId: String = "",
    val email: String? = null,
    /**
     * The provider's raw ID token, when the provider issues one (CIRISServer#434).
     *
     * CIRIS_PROXY sends this AS the LLM api_key, so without it a desktop user who
     * signed in with Google could not select the proxy at all — and was told
     * "Google sign-in is required" while signed in with Google. The node has held
     * it since the code exchange; from ciris-server 0.5.177 it forwards it.
     *
     * Nullable and defaulted on purpose: providers that issue no ID token are a
     * legitimate case, not an error, and an older node simply omits the field.
     */
    @SerialName("id_token")
    val idToken: String? = null,
)

/**
 * A HELD browser sign-in, collected by the app that started it (CIRISServer#980, 0.6.8): the node verified
 * the provider's answer and stopped. No user row, no session, no claim. [hold] is a one-use value that
 * `POST /v1/auth/native/{provider}` `{"hold": …}` turns into the ordinary sign-in answer at Apply, within
 * [expiresIn] seconds. [idToken] is the provider's ID token (the hosted-AI billing credential).
 * The secrets are left out of [toString].
 */
@Serializable
data class HeldHandoff(
    val hold: String,
    val provider: String = "",
    @SerialName("external_id")
    val externalId: String = "",
    val email: String? = null,
    val name: String? = null,
    @SerialName("id_token")
    val idToken: String? = null,
    @SerialName("expires_in")
    val expiresIn: Long = 0,
) {
    override fun toString(): String =
        "HeldHandoff(provider=$provider, hold=<held>, token=${if (idToken.isNullOrBlank()) "<none>" else "<held>"}, expiresIn=$expiresIn)"
}

/**
 * The node's terminal error body on the OAuth hand-off endpoint, e.g.
 * `{"reason_id":"auth.oauth.store_unavailable","status":"..."}`. Human message
 * is derived from [reasonId] client-side; a flow parked as failed also carries
 * the node's own words in [error], for a reason this app has no sentence for.
 */
@Serializable
data class OAuthHandoffError(
    @SerialName("reason_id")
    val reasonId: String? = null,
    val status: String? = null,
    val error: String? = null,
)

/**
 * The outcome of one poll of the desktop OAuth hand-off (#1098 follow-up).
 *
 * Distinguishes a TERMINAL node failure from "still waiting", so a failed
 * sign-in returns to Login with the node's reason instead of spinning to the
 * ~3-minute timeout.
 */
sealed class OAuthHandoffPoll {
    /** 204 — not yet; the human is still in the browser. Keep waiting. The node KNOWS this flow. */
    object Pending : OAuthHandoffPoll()

    /**
     * An answer that could not be read (a boot blip, a 5xx, no connection). Keep
     * waiting, but it says nothing about whether the node knows the flow, so it
     * is not [Pending] (CIRISClient#284).
     */
    object Unclear : OAuthHandoffPoll()

    /** The node handed the session over. */
    data class Ready(val handoff: OAuthHandoff) : OAuthHandoffPoll()

    /** A held sign-in (`status: "held"`, CIRISServer#980): verified, nothing created. Handed over once. */
    data class Held(val held: HeldHandoff) : OAuthHandoffPoll()

    /** The node reported a terminal failure for this flow. Stop and show it. */
    data class Failed(val reasonId: String?, val status: String?, val own: String? = null) : OAuthHandoffPoll()

    companion object {
        private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

        /**
         * Read one hand-off answer. The node parks a FAILED flow as a 200 too —
         * `{status: "failed", error, reason_id, provider}` (CIRISServer
         * `src/auth/oauth.rs`, handoff handler) — and hands it over exactly once.
         * Decoding every 2xx as a session threw on that body (no
         * `access_token`), the throw read as "not yet", and the next poll got
         * 410 `auth.oauth.flow_expired`: the person saw "expired" instead of the
         * node's actual reason (`no_local_identity`, `exchange_failed`, ...).
         * Anything else unreadable is Unclear (keep waiting), so a boot blip does not abort
         * a live sign-in.
         */
        fun classify(statusCode: Int, body: String): OAuthHandoffPoll {
            if (statusCode == 204) return Pending
            val err = runCatching { json.decodeFromString(OAuthHandoffError.serializer(), body) }.getOrNull()
            if (statusCode in 200..299) {
                if (err?.status == "failed") return Failed(err.reasonId, err.status, err.error)
                // A held sign-in carries no access_token, so it is read before the session shape: read as a session
                // it was Unclear, and the next poll was told the flow had expired (the node hands it over once).
                if (err?.status == "held") {
                    return runCatching { Held(json.decodeFromString(HeldHandoff.serializer(), body)) }.getOrDefault(Unclear)
                }
                return runCatching { Ready(json.decodeFromString(OAuthHandoff.serializer(), body)) }
                    .getOrDefault(Unclear)
            }
            return if (err?.reasonId != null) Failed(err.reasonId, err.status, err.error) else Unclear
        }
    }
}
