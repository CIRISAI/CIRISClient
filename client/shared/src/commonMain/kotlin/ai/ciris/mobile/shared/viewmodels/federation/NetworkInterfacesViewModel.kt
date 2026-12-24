package ai.ciris.mobile.shared.viewmodels.federation

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.federation.FederationMetricsResponse
import ai.ciris.mobile.shared.viewmodels.BaseFederationViewModel
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.readingOf
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import ai.ciris.mobile.shared.platform.PollPace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Per-transport row aggregated from the flat [FederationMetricsResponse].
 *
 * The metrics envelope ships counters keyed by transport identifier; we
 * collate those into a per-transport view so the rnstatus-style cards can
 * render without re-iterating every render pass.
 *
 * - [bytesIn] / [bytesOut]: cumulative session totals from
 *   ``transport_bytes_in_total`` / ``transport_bytes_out_total``; ``null``
 *   where that family does not name the transport, which is not zero.
 * - [reachRatio] / [peerCount]: derived from the ``peer_reachability_ratio``
 *   sub-keys that end in the transport identifier
 *   (``"{peer_key_id}:{transport}"``); both ``null`` where none does.
 * - [rssiDbm] / [snrDb]: radio-only metrics surfaced by RNode-style
 *   transports; the families ``rssi_dbm`` and ``snr_db`` are open-ended
 *   and may not be present on every release of Edge. Nullable by design.
 */
data class TransportRow(
    val id: String,
    val bytesIn: Long?,
    val bytesOut: Long?,
    val reachRatio: Double?,
    val peerCount: Int?,
    val rssiDbm: Double? = null,
    val snrDb: Double? = null,
)

/**
 * Activity status derived from per-transport bytes in/out.
 *
 * Heuristic only — the metrics snapshot lacks a per-transport timestamp,
 * so we infer "active" from non-zero throughput and grade DEGRADED based
 * on a sub-100% reachability ratio. If both totals are zero and there is
 * no reachability sample, the transport is rendered grey.
 */
enum class TransportStatus { ACTIVE, DEGRADED, IDLE, UNKNOWN }

/**
 * VM for the Network → Interfaces sub-screen.
 *
 * Polls ``GET /v1/federation/metrics`` every 10 s and projects the flat
 * envelope into a list of [TransportRow]s. Aggregation rules:
 *
 * - Transport identifiers come from the union of ``transport_bytes_in``,
 *   ``transport_bytes_out`` and ``peer_reachability_ratio`` sub-keys.
 *   The node keys reachability ``"{peer_key_id}:{medium}"``; see
 *   [collateTransports]. A device on 0.6 or later names no transport in any
 *   of them, and then there is no row; see [transportsIn].
 * - Reachability ratio is averaged across all per-peer samples for that
 *   transport; peer count is the sample count.
 * - RSSI / SNR families are sub-keyed by transport identifier directly
 *   and surfaced only when present in the snapshot.
 */
class NetworkInterfacesViewModel(
    apiClient: CIRISApiClient,
) : BaseFederationViewModel(apiClient) {

    override val tag: String = "NetworkInterfacesVM"

    private val _transports = MutableStateFlow<Reading<List<TransportRow>?>>(Reading.Idle)

    /** What the device said of its transports, as [transportsIn] reads it: null where it counts nothing for each of them. */
    val transports: StateFlow<Reading<List<TransportRow>?>> = _transports.asStateFlow()

    private var autoRefreshJob: Job? = null

    /** The person's own refresh is a read like the first: the one that is out is given up, and nothing earlier stays drawn. */
    fun refreshNow() = startAutoRefresh()

    /** Ask, and ask again every 10 s. A previous job is cancelled, so one read is out at a time. */
    fun startAutoRefresh(intervalMs: Long = 10_000L) {
        autoRefreshJob?.cancel()
        _transports.value = Reading.Pending
        autoRefreshJob = viewModelScope.launch {
            val pace = PollPace()
            while (isActive) {
                // A timed read keeps what is drawn until it has ended.
                _transports.value = readingOf { transportsIn(apiClient.getFederationMetrics()) }.servedEverywhere()
                pace.pause(intervalMs)
            }
        }
    }

    /** Stop polling. Called from the Composable's DisposableEffect cleanup. */
    fun stopAutoRefresh() {
        autoRefreshJob?.cancel()
        autoRefreshJob = null
    }

    override fun onCleared() {
        stopAutoRefresh()
        super.onCleared()
    }

    // ─── Aggregation helpers ─────────────────────────────────────────────────

    /** The rows of an answer; null where it counts nothing for each transport, so that no key in it is one's name. */
    internal fun transportsIn(snapshot: FederationMetricsResponse): List<TransportRow>? =
        if (snapshot.namesTransports()) collateTransports(snapshot) else null

    /**
     * Collate per-transport rows. Visible for testing.
     *
     * Reachability sub-keys arrive as ``"{peer_key_id}:{medium}"`` from the
     * node (``"{peer}|{transport}"`` from the retired agent route); both
     * collate to the medium ([transportOfReachKey]).
     */
    internal fun collateTransports(snapshot: FederationMetricsResponse): List<TransportRow> {
        val bytesIn = snapshot.transportBytesInTotal
        val bytesOut = snapshot.transportBytesOutTotal
        val reach = snapshot.peerReachabilityRatio

        // Build a transport → list-of-ratios index from the reachability map.
        // The NODE keys it `"<peer_key>:<medium>"`; the retired agent route
        // used `|`.
        // Reading only `|` made every peer:medium pair its own "transport"
        // row (CSD-048). A key ending in a transport id we already know from
        // the byte counters resolves to it, so a transport id that itself
        // carries ':' survives; otherwise the medium is everything after the
        // peer key's first ':'.
        val knownTransports = bytesIn.keys + bytesOut.keys
        val reachByTransport: Map<String, List<Double>> = reach.entries
            .groupBy { entry -> transportOfReachKey(entry.key, knownTransports) }
            .mapValues { (_, entries) -> entries.map { it.value } }

        // toSortedSet() is JVM-only; commonMain uses sorted() + distinct().
        val transportIds = (bytesIn.keys + bytesOut.keys + reachByTransport.keys).distinct().sorted()
        return transportIds.map { id ->
            val ratios = reachByTransport[id].orEmpty()
            TransportRow(
                id = id,
                bytesIn = bytesIn[id],
                bytesOut = bytesOut[id],
                reachRatio = if (ratios.isEmpty()) null else ratios.average(),
                peerCount = if (ratios.isEmpty()) null else ratios.size,
                // RSSI / SNR are not exposed as typed families on
                // FederationMetricsResponse yet; surface only when a future
                // backend release adds them.  We keep the slots so the UI
                // shell is forward-compatible.
                rssiDbm = null,
                snrDb = null,
            )
        }
    }

    private fun transportOfReachKey(key: String, known: Set<String>): String {
        val pipeIdx = key.lastIndexOf('|')
        if (pipeIdx >= 0) return key.substring(pipeIdx + 1)
        known.firstOrNull { key.endsWith(":$it") }?.let { return it }
        val colonIdx = key.indexOf(':')
        return if (colonIdx >= 0) key.substring(colonIdx + 1) else key
    }

    /** Coarse activity bucket — used by the card-header status dot. */
    fun statusOf(row: TransportRow): TransportStatus {
        // A byte figure that was not sent adds nothing to the word (CSD-048 §6.3, question 2, is about the word itself).
        val moved = listOfNotNull(row.bytesIn, row.bytesOut).any { it > 0L }
        return when {
            !moved && row.reachRatio == null -> TransportStatus.UNKNOWN
            row.reachRatio != null && row.reachRatio < 0.5 -> TransportStatus.DEGRADED
            moved -> TransportStatus.ACTIVE
            else -> TransportStatus.IDLE
        }
    }
}
