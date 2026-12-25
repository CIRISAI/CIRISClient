package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientTelemetryApi
import ai.ciris.mobile.shared.api.TelemetryApi
import ai.ciris.mobile.shared.api.declinedBecause
import ai.ciris.mobile.shared.models.AuthType
import ai.ciris.mobile.shared.models.ExportDestination
import ai.ciris.mobile.shared.models.ExportDestinationCreate
import ai.ciris.mobile.shared.models.ExportDestinationUpdate
import ai.ciris.mobile.shared.models.TestResult
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.platform.framesForLog
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.ServiceHealthItem
import ai.ciris.mobile.shared.ui.screens.TelemetryData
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
import kotlin.math.roundToInt

/** What the last write to a destination came to when it did not land (CSD-030 `result`). */
sealed interface DestinationWrite {
    /**
     * The AI assistant said no, and nothing changed. [because]: why, in words to show, when it gave any. [form]: it was
     * asked for a value it doesn't take (a 422, whose own words are a list of members and not a sentence).
     */
    data class Declined(val because: String?, val form: Boolean = false) : DestinationWrite

    /** No answer, or one that doesn't say (a 5xx, a body nobody can read): it isn't known whether it happened. */
    data object Unknown : DestinationWrite
}

/** What the last test came to, on the row that was tested (CSD-030 `tested`). */
sealed interface DestinationTest {
    val destinationId: String

    /** The AI assistant's answer about the endpoint, good or bad. */
    data class Answered(override val destinationId: String, val result: TestResult) : DestinationTest

    /** The AI assistant said no to the test itself: the endpoint was not asked, and is not at fault. */
    data class Declined(override val destinationId: String, val because: String?) : DestinationTest

    data class Unknown(override val destinationId: String) : DestinationTest
}

/** A 4xx is a no. Anything else that was thrown leaves open whether the write landed. */
internal fun destinationWriteOutcome(e: Throwable): DestinationWrite {
    val status = (e as? AnsweredError)?.status?.takeIf { it in 400..499 } ?: return DestinationWrite.Unknown
    return DestinationWrite.Declined(because = declinedInWords(e, status), form = status == 422)
}

/** The words of a no. A 404's own words are the destination's id ("Destination '…' not found"), which nobody can read. */
private fun declinedInWords(e: Throwable, status: Int): String? = if (status == 404) null else declinedBecause(e)

/**
 * Shared ViewModel for telemetry screen
 * Ported from Android TelemetryFragment.kt
 *
 * Features:
 * - System telemetry polling (services, resources, activity)
 * - Cognitive state monitoring
 * - Resource usage tracking (CPU, memory, disk)
 * - Activity metrics (messages, tasks, errors in 24h)
 * - Auto-refresh with configurable interval
 */
class TelemetryViewModel(
    apiClient: CIRISApiClient,
    /** The overview and destinations reads. The real client's by default; a fake in tests. */
    private val reads: TelemetryApi = ClientTelemetryApi(apiClient),
) : ViewModel() {

    companion object {
        private const val TAG = "TelemetryViewModel"
        private const val POLL_INTERVAL_MS = 5000L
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

    // Telemetry data state
    private val _telemetryData = MutableStateFlow(TelemetryData())
    val telemetryData: StateFlow<TelemetryData> = _telemetryData.asStateFlow()

    // Loading state: a read the screen or the person asked for is out. The 5 s read keeps its answer and is not one.
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // Connection state
    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    // ===== Export Destinations State =====

    // List of export destinations: what the last read answered (`telemetryData.destinationsRead` says whether one did)
    private val _exportDestinations = MutableStateFlow<List<ExportDestination>>(emptyList())
    val exportDestinations: StateFlow<List<ExportDestination>> = _exportDestinations.asStateFlow()

    // Loading state for destinations
    private val _destinationsLoading = MutableStateFlow(false)
    val destinationsLoading: StateFlow<Boolean> = _destinationsLoading.asStateFlow()

    // A write to a destination is out. One at a time: a second press sends nothing.
    private val _writing = MutableStateFlow(false)
    val writing: StateFlow<Boolean> = _writing.asStateFlow()

    // What the last write came to when it did not land; null when it did, or when none was sent
    private val _writeOutcome = MutableStateFlow<DestinationWrite?>(null)
    val writeOutcome: StateFlow<DestinationWrite?> = _writeOutcome.asStateFlow()

    // Dialog visibility
    private val _showDestinationDialog = MutableStateFlow(false)
    val showDestinationDialog: StateFlow<Boolean> = _showDestinationDialog.asStateFlow()

    // Destination being edited (null = creating new)
    private val _editingDestination = MutableStateFlow<ExportDestination?>(null)
    val editingDestination: StateFlow<ExportDestination?> = _editingDestination.asStateFlow()

    // The destination whose test is out
    private val _testing = MutableStateFlow<String?>(null)
    val testing: StateFlow<String?> = _testing.asStateFlow()

    // The last test's outcome, until it is tapped away or another test starts
    private val _testResult = MutableStateFlow<DestinationTest?>(null)
    val testResult: StateFlow<DestinationTest?> = _testResult.asStateFlow()

    // Polling job
    private var pollingJob: Job? = null
    private var pollingStarted = false

    // The reads a press started: what is left of them when a visit ends must not answer into the next one
    private var refreshJob: Job? = null
    private var destinationsJob: Job? = null

    init {
        logInfo("init", "TelemetryViewModel initialized (polling deferred until startPolling() called)")
        // NOTE: Don't auto-start polling here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * A visit starts with nothing read: no overview, no destination, no form and no line of the last one (#701). The
     * reads that are still out are the last visit's and are cancelled. A write or a test that is still out is not: it may
     * have reached the AI assistant already, and until it answers no second one is sent.
     */
    private fun newVisit() {
        pollingJob?.cancel()
        refreshJob?.cancel()
        destinationsJob?.cancel()
        _telemetryData.value = TelemetryData()
        _exportDestinations.value = emptyList()
        _isLoading.value = false
        _destinationsLoading.value = false
        _showDestinationDialog.value = false
        _editingDestination.value = null
        _writeOutcome.value = null
        _testResult.value = null
    }

    /**
     * Start automatic telemetry polling.
     * Must be called explicitly when the screen becomes visible.
     */
    fun startPolling() {
        if (pollingStarted) {
            logDebug("startPolling", "Polling already started, skipping")
            return
        }
        pollingStarted = true
        val method = "startPolling"
        logInfo(method, "Starting telemetry polling (interval=${POLL_INTERVAL_MS}ms)")
        newVisit()
        _isLoading.value = true

        pollingJob = viewModelScope.launch {
            var pollCount = 0
            val pace = PollPace()
            while (isActive) {
                pollCount++
                logDebug(method, "Poll cycle #$pollCount starting")

                try {
                    fetchTelemetryInternal()
                    _isConnected.value = true

                    if (pollCount % 10 == 0) {
                        logInfo(method, "Poll cycle #$pollCount completed successfully")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logError(method, "Poll cycle #$pollCount failed: ${errorForLog(e)}")
                    _isConnected.value = false
                }
                if (pollCount == 1) {
                    logInfo(method, "First load complete")
                    _isLoading.value = false
                }

                pace.pause(POLL_INTERVAL_MS)
            }
        }
    }

    /**
     * Stop automatic polling
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping telemetry polling")
        pollingJob?.cancel()
        pollingJob = null
        pollingStarted = false // Allow restart
    }

    /**
     * Manual refresh triggered by user
     */
    fun refresh() {
        val method = "refresh"
        logInfo(method, "Manual refresh triggered")

        refreshJob?.cancel()
        _writeOutcome.value = null
        _isLoading.value = true
        refreshJob = viewModelScope.launch {
            try {
                fetchTelemetryInternal()
                _isConnected.value = true
                logInfo(method, "Manual refresh completed successfully")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Manual refresh failed: ${errorForLog(e)}")
                logError(method, "Stack trace: ${framesForLog(e).take(500)}")
                _isConnected.value = false
            }
            _isLoading.value = false
        }
    }

    /**
     * Fetch telemetry data from API
     */
    private suspend fun fetchTelemetryInternal() {
        val method = "fetchTelemetryInternal"
        logDebug(method, "Fetching telemetry data from API")

        try {
            val response = reads.overview()
            logDebug(method, "API response received")

            val data = response.data
            logDebug(method, "Raw data: uptime=${data.uptime_seconds}s, state=${data.cognitive_state}, " +
                    "servicesOnline=${data.services_online}, servicesTotal=${data.services_total}, " +
                    "cpu=${data.cpu_percent}%, memory=${data.memory_mb}MB")

            // Build service health items with activity metrics
            val serviceHealthItems = buildServiceHealthItems(
                healthyServices = data.services_online,
                totalServices = data.services_total,
                messagesProcessed24h = data.messages_processed_24h,
                tasksCompleted24h = data.tasks_completed_24h,
                errors24h = data.errors_24h
            )

            // Map API response to TelemetryData model (UI model). Through
            // `update`, atomically: the destinations read runs CONCURRENTLY
            // with this one and carries its own failure in the same value, so
            // a read-copy-write here could publish over its answer and lose it
            // — which is a card that never settles (CI, #98 / #122).
            logInfo(method, "Telemetry updated: services=${data.services_online}/${data.services_total}, " +
                    "state=${data.cognitive_state}, cpu=${data.cpu_percent}%, memory=${data.memory_mb}MB")
            _telemetryData.update { current ->
                TelemetryData(
                    healthyServices = data.services_online,
                    totalServices = data.services_total,
                    cognitiveState = data.cognitive_state?.uppercase()?.ifEmpty { null },
                    cpuPercent = data.cpu_percent?.roundToInt(),
                    memoryMb = data.memory_mb,
                    diskUsedMb = data.disk_used_mb,
                    messagesProcessed24h = data.messages_processed_24h,
                    tasksCompleted24h = data.tasks_completed_24h,
                    errors24h = data.errors_24h,
                    tokens24h = data.tokens_24h?.toLong(),
                    serviceHealthItems = serviceHealthItems,
                    hasReading = true,
                    readFailure = null,
                    destinationsRead = current.destinationsRead,
                    destinationsFailure = current.destinationsFailure,
                )
            }

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(method, "Failed to fetch telemetry: ${errorForLog(e)}")
            // No reading: drop the metrics rather than leave defaults (or the
            // last success) standing as if they were current (CSD-030).
            val failure = ReadFailure.of(e)
            _telemetryData.update { current ->
                TelemetryData(readFailure = failure, destinationsRead = current.destinationsRead, destinationsFailure = current.destinationsFailure)
            }
            throw e
        }
    }

    /**
     * Build service health items from service counts and activity metrics: a count that was not sent has no row, and
     * messages and tasks are counts, not verdicts.
     */
    private fun buildServiceHealthItems(
        healthyServices: Int?,
        totalServices: Int?,
        messagesProcessed24h: Int?,
        tasksCompleted24h: Int?,
        errors24h: Int?
    ): List<ServiceHealthItem> = buildList {
        val degradedServices = if (healthyServices != null && totalServices != null) totalServices - healthyServices else 0
        if (healthyServices != null && healthyServices > 0) add(ServiceHealthItem("healthy", healthyServices, healthy = true))
        if (degradedServices > 0) add(ServiceHealthItem("degraded", degradedServices, healthy = false))
        if (messagesProcessed24h != null) add(ServiceHealthItem("messages", messagesProcessed24h, healthy = null))
        if (tasksCompleted24h != null) add(ServiceHealthItem("tasks", tasksCompleted24h, healthy = null))
        if (errors24h != null && errors24h > 0) add(ServiceHealthItem("errors", errors24h, healthy = false))
    }

    // ===== Export Destinations Actions =====

    /**
     * Load export destinations from API.
     */
    fun loadExportDestinations() {
        val method = "loadExportDestinations"
        logInfo(method, "Loading export destinations")

        destinationsJob?.cancel()
        _destinationsLoading.value = true
        destinationsJob = viewModelScope.launch {
            try {
                val destinations = reads.exportDestinations()
                _exportDestinations.value = destinations
                // Atomic, like the overview's writes: the two reads race for
                // the same value and neither may publish over the other's answer.
                _telemetryData.update { it.copy(destinationsRead = true, destinationsFailure = null) }
                logInfo(method, "Loaded ${destinations.size} export destinations")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to load destinations: ${errorForLog(e)}")
                val failure = ReadFailure.of(e)
                _exportDestinations.value = emptyList()
                _telemetryData.update { it.copy(destinationsRead = false, destinationsFailure = failure) }
            }
            _destinationsLoading.value = false
        }
    }

    /**
     * Show dialog to add new destination.
     */
    fun showAddDestinationDialog() {
        val method = "showAddDestinationDialog"
        logInfo(method, "Showing add destination dialog")
        _writeOutcome.value = null
        _editingDestination.value = null
        _showDestinationDialog.value = true
    }

    /**
     * Show dialog to edit existing destination.
     */
    fun showEditDestinationDialog(destination: ExportDestination) {
        val method = "showEditDestinationDialog"
        logInfo(method, "Showing edit dialog for destination: ${destination.id}")
        _writeOutcome.value = null
        _editingDestination.value = destination
        _showDestinationDialog.value = true
    }

    /**
     * Dismiss the destination dialog.
     */
    fun dismissDestinationDialog() {
        val method = "dismissDestinationDialog"
        logDebug(method, "Dismissing destination dialog")
        _writeOutcome.value = null
        _showDestinationDialog.value = false
        _editingDestination.value = null
    }

    /** The line about the last write goes: the person starts the next act. */
    fun clearWriteOutcome() {
        _writeOutcome.value = null
    }

    /**
     * Send one write, never two. A no changed nothing: it is said, and a form that was saved stays open to be put right.
     * Where no answer came it isn't known whether it landed: that is said, the form closes, and the list is read again.
     * Nothing is sent again by itself.
     */
    private fun write(method: String, act: suspend () -> Unit) {
        if (_writing.value) {
            logWarn(method, "A write is still out; not sent")
            return
        }
        _writing.value = true
        _writeOutcome.value = null
        viewModelScope.launch {
            val outcome = try {
                act()
                logInfo(method, "Done")
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Did not land: ${errorForLog(e)}")
                destinationWriteOutcome(e)
            }
            _writing.value = false
            if (outcome !is DestinationWrite.Declined) {
                dismissDestinationDialog()
                loadExportDestinations()
            }
            _writeOutcome.value = outcome
        }
    }

    /**
     * Save destination (create or update). Sent from the sheet that shows it, never from the form's own button.
     */
    fun saveDestination(destination: ExportDestinationCreate) {
        val editing = _editingDestination.value
        if (editing == null) {
            write("createDestination") { reads.createDestination(destination) }
            return
        }
        val update = ExportDestinationUpdate(
            name = destination.name,
            endpoint = destination.endpoint,
            format = destination.format,
            signals = destination.signals,
            authType = destination.authType,
            authValue = destination.authValue,
            authHeader = destination.authHeader,
            intervalSeconds = destination.intervalSeconds,
            enabled = destination.enabled
        )
        write("updateDestination") {
            reads.updateDestination(editing.id, update, clearCredential = destination.authType == AuthType.NONE)
        }
    }

    /**
     * Delete a destination. Sent from its sheet.
     */
    fun deleteDestination(destinationId: String) = write("deleteDestination") { reads.deleteDestination(destinationId) }

    /**
     * Turn a destination on (sent from its sheet) or off (one step: the way out of the flow). The state asked for is
     * named, not "the other one": what the person read is what is sent.
     */
    fun setDestinationEnabled(destinationId: String, enabled: Boolean) = write("setDestinationEnabled") {
        reads.updateDestination(destinationId, ExportDestinationUpdate(enabled = enabled), clearCredential = false)
    }

    /**
     * Test connectivity to a destination. One at a time: a second press while a test is out sends nothing.
     */
    fun testDestination(destinationId: String) {
        val method = "testDestination"
        if (_testing.value != null) {
            logWarn(method, "A test is still out; not sent")
            return
        }
        logInfo(method, "Testing destination: $destinationId")
        _testing.value = destinationId
        _testResult.value = null

        viewModelScope.launch {
            val outcome = try {
                DestinationTest.Answered(destinationId, reads.testDestination(destinationId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Test did not land: ${errorForLog(e)}")
                when (val no = destinationWriteOutcome(e)) {
                    is DestinationWrite.Declined -> DestinationTest.Declined(destinationId, no.because)
                    DestinationWrite.Unknown -> DestinationTest.Unknown(destinationId)
                }
            }
            _testing.value = null
            _testResult.value = outcome
            if (outcome is DestinationTest.Unknown) loadExportDestinations()
        }
    }

    /**
     * Clear test result.
     */
    fun clearTestResult() {
        _testResult.value = null
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared, cancelling polling job")
        super.onCleared()
        pollingJob?.cancel()
    }
}
