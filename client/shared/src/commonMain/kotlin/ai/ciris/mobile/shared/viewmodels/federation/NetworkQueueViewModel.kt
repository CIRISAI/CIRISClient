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
 * VM for the Network → Queue sub-screen.
 *
 * Polls ``GET /v1/federation/metrics`` every 5 s (faster than Interfaces
 * because durable queue depth can change between thoughts). The queue
 * screen draws the answer's aggregate counters:
 *
 *  - ``getQueueDepth()`` — rows resident in the durable queue
 *    (``durable_queue_depth``: one number since CIRISServer 0.5.223, a
 *    per-class map before; null when the node could not count it)
 *  - ``getEnvelopesSent()`` / ``getEnvelopesReceived()`` — session totals
 *    across all envelope kinds
 *  - ``getSendFailures()`` / ``getVerifyFailures()`` — total failure
 *    counters; non-zero is the UI's signal to flip the failure-section
 *    cards red
 *  - ``getBytesIn()`` / ``getBytesOut()`` — session throughput totals for
 *    the sparkline-ish summary at the bottom
 *
 * The polling interval is intentionally cheap-side rather than chatty;
 * the snapshot endpoint is O(1) on the backend so 5 s is a safe default.
 */
class NetworkQueueViewModel(
    apiClient: CIRISApiClient,
) : BaseFederationViewModel(apiClient) {

    override val tag: String = "NetworkQueueVM"

    // A figure is drawn from an answer only (CSD-049): a counter nobody read is
    // not 0, and drawing it as 0 beside a failed read is a reading nobody took.
    private val _metrics = MutableStateFlow<Reading<FederationMetricsResponse>>(Reading.Idle)
    val metrics: StateFlow<Reading<FederationMetricsResponse>> = _metrics.asStateFlow()

    private var autoRefreshJob: Job? = null

    /** The person's own refresh is a read like the first: the one that is out is given up, and nothing earlier stays drawn. */
    fun refreshNow() = startAutoRefresh()

    /** Ask, and ask again every 5 s. A previous job is cancelled, so one read is out at a time. */
    fun startAutoRefresh(intervalMs: Long = 5_000L) {
        autoRefreshJob?.cancel()
        _metrics.value = Reading.Pending
        autoRefreshJob = viewModelScope.launch {
            val pace = PollPace()
            while (isActive) {
                // A timed read keeps what is drawn until it has ended.
                _metrics.value = readingOf { apiClient.getFederationMetrics() }.servedEverywhere()
                pace.pause(intervalMs)
            }
        }
    }

    fun stopAutoRefresh() {
        autoRefreshJob?.cancel()
        autoRefreshJob = null
    }

    override fun onCleared() {
        stopAutoRefresh()
        super.onCleared()
    }
}
