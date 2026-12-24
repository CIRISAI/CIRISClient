package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * This device's own federation identity card: ``GET /v1/federation/identity``, inside the
 * standard ``{"data": {...}}`` envelope. The device answers it itself (CIRISServer
 * `src/federation_surface.rs`, `identity`); the shape began as the AI assistant's
 * ``FederationIdentityResponse``.
 *
 * Does NOT include the global ``agent_mode`` — that ships separately on
 * ``GET /v1/system/agent-mode``.
 */
@Serializable
data class FederationIdentity(
    /** Null when the device cannot read its own key and no mesh runs: an answer, not a read that failed. */
    @SerialName("signer_key_id")
    val signerKeyId: String? = null,
    @SerialName("crate_version")
    val crateVersion: String,
    /** The two counts go to the device's operator only; anyone else gets the answer without them. */
    @SerialName("peer_count_total")
    val peerCountTotal: Int? = null,
    @SerialName("peer_count_canonical")
    val peerCountCanonical: Int? = null,
    /**
     * Federation-surface capability strings advertised by the agent.
     * Mirrors the fixed literal list the route exposes on Edge 1.0.
     */
    val capabilities: List<String> = emptyList(),
    /**
     * What the two counts above are: `measured`; `mesh_not_running`, when nothing was counted and both zeros say
     * so; or `store_unavailable`, when the peers were counted and which of them are canonical could not be read
     * (`peer_counts`, the same file). "A zero that cannot say why it is zero is not evidence" (CIRISServer#372).
     * Null on a device that predates it.
     */
    @SerialName("peer_counts_standing")
    val peerCountsStanding: String? = null,
)

/** The key this device named, or null when it answered that it can't read one. */
val FederationIdentity.ownKey: String? get() = signerKeyId?.takeIf { it.isNotBlank() }

/** Whether both counts are readings: the device says it measured them, or is too old to say. */
val FederationIdentity.peerCountsMeasured: Boolean
    get() = peerCountTotal != null && (peerCountsStanding == null || peerCountsStanding == "measured")

/**
 * How many peers there are, as it may be drawn; null when that is not a reading, which a page draws as
 * [ai.ciris.mobile.shared.ui.screens.NOT_READ]. An unreadable store leaves only the canonical count unread.
 */
fun FederationIdentity.peersTotalReading(): String? =
    peerCountTotal?.takeIf { peerCountsMeasured || peerCountsStanding == "store_unavailable" }?.toString()

/** How many of them are canonical, as it may be drawn; null when that is not a reading. */
fun FederationIdentity.peersCanonicalReading(): String? = peerCountCanonical?.takeIf { peerCountsMeasured }?.toString()
