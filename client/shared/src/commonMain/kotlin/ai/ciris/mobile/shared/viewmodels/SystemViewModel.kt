package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.NodeStateReadout
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.ui.screens.SystemChannelInfo
import ai.ciris.mobile.shared.ui.screens.SystemScreenData
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.knownCognitiveState
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * ViewModel for SystemScreen
 * Handles system status and control operations
 *
 * Features:
 * - Load system health and resource usage
 * - Load environmental impact metrics
 * - The agent's processor state, read-only (control is Runtime's, CSD-024)
 * - Auto-refresh polling
 */
class SystemViewModel(
    private val apiClient: CIRISApiClient,
    /** The node's edition, as last read: what its state answer is depends on it (CSD-025 §2.1). */
    private val edition: () -> NodeEdition = { NodeEdition.UNKNOWN },
) : ViewModel() {

    companion object {
        private const val TAG = "SystemViewModel"
        private const val REFRESH_INTERVAL_MS = 5000L

        /** Take the node-state read every Nth telemetry tick (~15 s). */
        private const val NODE_STATE_EVERY_N_POLLS = 3
    }

    private fun log(level: String, method: String, message: String) {
        val fullMessage = "[$method] $message"
        when (level) {
            "DEBUG" -> PlatformLogger.d(TAG, fullMessage)
            "INFO" -> PlatformLogger.i(TAG, fullMessage)
            "WARN" -> PlatformLogger.w(TAG, fullMessage)
            "ERROR" -> PlatformLogger.e(TAG, fullMessage)
            else -> PlatformLogger.i(TAG, fullMessage)
        }
    }

    private fun logDebug(method: String, message: String) = log("DEBUG", method, message)
    private fun logInfo(method: String, message: String) = log("INFO", method, message)
    private fun logWarn(method: String, message: String) = log("WARN", method, message)
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    // System data state
    private val _systemData = MutableStateFlow(SystemScreenData())
    val systemData: StateFlow<SystemScreenData> = _systemData.asStateFlow()

    // Loading state: a round of reads the screen's opening or the person asked for is out. The timed round keeps the
    // last answers and is not one.
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // ── The operator surface — GET /v1/node/state (CIRISServer#356/#369/#370) ──
    //
    // Held as its own StateFlow rather than folded into SystemScreenData: this
    // reading has SEVEN outcomes (loading / unreachable / refused / failed /
    // malformed / planes / present) and only the last carries a band. Flattening it into the
    // telemetry blob would give an unreachable node a fabricated healthy zero —
    // the exact collapse FSD/RCA_INGEST_REJECTION_2026-08-05.md is about.
    private val _nodeState = MutableStateFlow<NodeStateReadout>(NodeStateReadout.Loading)
    val nodeState: StateFlow<NodeStateReadout> = _nodeState.asStateFlow()

    /**
     * The node-state read is a corpus aggregate, so it is NOT taken on every
     * 5 s telemetry tick — every [NODE_STATE_EVERY_N_POLLS]th one, and always
     * on an explicit refresh. The trace-plane band moves on elapsed HOURS; a
     * ~15 s cadence is orders of magnitude finer than the signal.
     */
    private var pollTick = 0

    // Auto-refresh job
    private var refreshJob: Job? = null
    private var pollingStarted = false

    // The reads the opening or a press started: what is left of them must not answer into the next visit
    private var dataJob: Job? = null
    private var nodeJob: Job? = null

    init {
        logInfo("init", "SystemViewModel initialized (data load deferred until startPolling() called)")
        // NOTE: Don't auto-load here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * Is an agent attached? Set from the probed `ClientMode` by the caller.
     *
     * The agent half of this screen — resources, environmental cost, the
     * processor's cognitive state and the channels — is read from routes only
     * an agent serves (`/v1/telemetry/overview`, `/v1/agent/channels`). On a
     * bare node those reads 404, and they used to land as zeros and a "WORK"
     * that looked like a healthy idle agent (CSD-025 §6.1). Without an agent
     * they are not asked at all, and the screen says why.
     */
    @kotlin.concurrent.Volatile
    var agentAttached: Boolean = false
        private set

    fun setAgentAttached(attached: Boolean) {
        if (attached == agentAttached) return
        agentAttached = attached
        _systemData.value = SystemScreenData(agentAttached = attached)
    }

    /**
     * Load all system data from API: the node's health, and with an AI assistant its overview and its channels, each
     * drawn as it lands. One read of the overview, and every figure of the agent half from it.
     *
     * Pause and resume are NOT here any more: they were a second door onto
     * `POST /v1/system/runtime/{action}`, with Runtime (CSD-024) the first.
     * One runtime control, in This agent › Runtime; this screen links to it.
     */
    fun loadSystemData(): Job = viewModelScope.launch { readSystemData() }

    private suspend fun readSystemData() {
        val method = "loadSystemData"
        val attached = agentAttached
        logInfo(method, "Loading system data (agentAttached=$attached)")

        // Health is the node's as well as the agent's (a folded read). When it fails there is no verdict: none is
        // made from the AI assistant's service counts. Every node serves the route, so a 404 is a failed read.
        var healthState: String? = null
        try {
            val health = apiClient.getSystemHealth()
            healthState = knownCognitiveState(health.cognitiveState)
            _systemData.update {
                it.copy(health = health.status.takeIf { word -> word.isNotBlank() && word != "unknown" }, healthFailure = null, healthLoading = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn(method, "Failed to load health: ${errorForLog(e)}")
            _systemData.update { it.copy(health = null, healthFailure = ReadFailure.of(e).servedEverywhere(), healthLoading = false) }
        }
        if (!attached) return

        // The agent half. A failed telemetry read is SAID, never drawn as zeros (CSD/3 §2.2).
        try {
            val overview = apiClient.getUnifiedTelemetry().overview
            _systemData.update {
                it.copy(
                    overview = overview, agentReadFailure = null, agentLoading = false,
                    cognitiveState = healthState ?: overview.stateRead,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn(method, "Failed to load telemetry: ${errorForLog(e)}")
            _systemData.update {
                it.copy(overview = null, agentReadFailure = ReadFailure.of(e), agentLoading = false, cognitiveState = healthState)
            }
        }

        // Channels: a failed read is a failure, not "no channels".
        try {
            val channels = apiClient.getChannelsOrThrow().channels.map { channel ->
                SystemChannelInfo(
                    channelId = channel.channelId,
                    displayName = channel.displayName ?: channel.channelId,
                    channelType = channel.channelType,
                    isActive = channel.isActive,
                    messageCount = channel.messageCount,
                )
            }
            _systemData.update { it.copy(channels = channels, channelsFailure = null, channelsLoading = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn(method, "Failed to load channels: ${errorForLog(e)}")
            _systemData.update { it.copy(channels = emptyList(), channelsFailure = ReadFailure.of(e), channelsLoading = false) }
        }
    }

    /**
     * The opening's reads and a press of Refresh: every block is loading until its own answer lands (CSD/5 L3). What was
     * asked before is cancelled, a timed read too: its answer is not this round's, or this visit's (CIRISClient#701).
     */
    private fun askEverything() {
        refreshJob?.cancel()
        dataJob?.cancel()
        nodeJob?.cancel()
        _systemData.value = SystemScreenData(agentAttached = agentAttached)
        _nodeState.value = NodeStateReadout.Loading
        _isLoading.value = true
        dataJob = viewModelScope.launch {
            readSystemData()
            _isLoading.value = false
        }
        nodeJob = loadNodeState()
        if (pollingStarted) askAgainInTime(dataJob, nodeJob)
    }

    /** The timed reads, after this round's: 5 s after the last answers, and later when they were slow. */
    private fun askAgainInTime(firstData: Job?, firstState: Job?) {
        pollTick = 0
        refreshJob = viewModelScope.launch {
            firstData?.join()
            firstState?.join()
            val pace = PollPace()
            while (isActive) {
                pace.pause(REFRESH_INTERVAL_MS)
                try {
                    readSystemData()
                    pollTick += 1
                    if (pollTick % NODE_STATE_EVERY_N_POLLS == 0) {
                        readNodeState()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logError("askAgainInTime", "Error during auto-refresh: ${errorForLog(e)}")
                }
            }
        }
    }

    /**
     * Read the composed operator surface — `GET /v1/node/state`.
     *
     * A node that refuses or cannot be reached is a STATE this screen renders,
     * not a toast that replaces it.
     */
    fun loadNodeState(): Job = viewModelScope.launch { readNodeState() }

    private suspend fun readNodeState() {
        val method = "loadNodeState"
        val readout = apiClient.getNodeOperatorState(edition = edition())
        _nodeState.value = readout
        when (readout) {
            is NodeStateReadout.Planes -> logInfo(method, "read in blocks, without facts: ${readout.planes.unread}")
            is NodeStateReadout.Present -> logInfo(
                method,
                "band=${readout.state.band} " +
                    "trace_plane=${readout.state.tracePlane?.standing} " +
                    "ingest=${readout.state.ingest?.standing} " +
                    "unknown=${readout.state.unknown.size}"
            )
            is NodeStateReadout.Unreachable -> logWarn(method, "unreachable: ${readout.detail.substringBefore(':')}")
            is NodeStateReadout.Refused -> logWarn(method, "refused: ${readout.textKey}")
            is NodeStateReadout.Failed -> logWarn(method, "failed: ${readout.detail.substringBefore(':')}")
            is NodeStateReadout.Malformed -> logWarn(method, "malformed: ${readout.detail.substringBefore(':')}")
            is NodeStateReadout.Loading -> Unit
        }
    }

    /**
     * Start auto-refresh polling.
     * Must be called explicitly when the screen becomes visible.
     */
    fun startPolling() {
        val method = "startPolling"
        if (pollingStarted) {
            logDebug(method, "Polling already started, skipping")
            return
        }
        pollingStarted = true
        logInfo(method, "Starting auto-refresh polling (interval=${REFRESH_INTERVAL_MS}ms)")

        // A visit starts with nothing read. The operator surface on the FIRST tick, not on the third: an operator
        // opening this screen must not wait 15 s to learn the plane is dark.
        askEverything()
    }

    /**
     * Stop auto-refresh polling
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping auto-refresh polling")
        refreshJob?.cancel()
        refreshJob = null
        pollingStarted = false // Allow restart
    }

    /**
     * Refresh system data — including the operator surface. An explicit refresh
     * is a human asking "how is this node RIGHT NOW", so it always re-reads it.
     */
    fun refresh() = askEverything()

    override fun onCleared() {
        super.onCleared()
        stopPolling()
    }
}
