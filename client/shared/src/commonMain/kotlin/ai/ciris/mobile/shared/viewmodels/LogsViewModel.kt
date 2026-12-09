package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.api.SystemLogApiData
import ai.ciris.mobile.shared.ui.screens.LogEntryData
import ai.ciris.mobile.shared.ui.screens.LogsFilter
import ai.ciris.mobile.shared.ui.screens.LogsScreenState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * ViewModel for the Logs screen.
 *
 * Features:
 * - Fetches system logs from /v1/telemetry/logs
 * - Auto-refresh with configurable interval
 * - Filtering by log level and service
 * - Search within logs
 * - Auto-scroll to latest logs
 */
/** What the last log download did, said once on System Logs (CIRISClient#249). */
sealed interface LogsDownloadState {
    data object Idle : LogsDownloadState
    data object Working : LogsDownloadState
    /** Written: where, in words the person can act on, and how many logs it holds. */
    data class Saved(val where: String, val fileCount: Int?) : LogsDownloadState
    /** The agent sent the zip but nothing could be written on this device. */
    data class NotWritten(val fileName: String) : LogsDownloadState
    data object AgentTooOld : LogsDownloadState
    data object NotOwner : LogsDownloadState
    data class Failed(val why: String) : LogsDownloadState
}

class LogsViewModel(
    private val apiClient: CIRISApiClient,
    private val downloadApi: ai.ciris.mobile.shared.api.LogsDownloadApi =
        ai.ciris.mobile.shared.api.ClientLogsDownload(apiClient),
    /** Where the zip goes: [ai.ciris.mobile.shared.platform.saveFileCopy] (Downloads on Android). */
    private val save: (fileName: String, mediaType: String, bytes: ByteArray) -> String? =
        { n, t, b -> ai.ciris.mobile.shared.platform.saveFileCopy(n, t, b) },
    /** The share sheet: [ai.ciris.mobile.shared.platform.shareFile]; false where this app cannot share. */
    private val share: (fileName: String, mediaType: String, bytes: ByteArray) -> Boolean =
        { n, t, b -> ai.ciris.mobile.shared.platform.shareFile(n, t, b) },
    /** Whether Share is offered at all (Android with the logs FileProvider). */
    val canShare: Boolean = ai.ciris.mobile.shared.platform.canShareFiles(),
    /**
     * What this device can hand over by itself when the agent's zip fails
     * (CIRISClient#374): file name and text, with [why] written into it. The
     * debug bundle carries the app's own log buffer and, on Android, the
     * agent's log tails read straight from the app's files.
     */
    private val localBundle: (why: String) -> Pair<String, String> = { why ->
        ai.ciris.mobile.shared.ui.components.DebugBundle.fileName() to
            ai.ciris.mobile.shared.ui.components.DebugBundle.render(mapOf("logs download failed" to why))
    },
) : ViewModel() {

    companion object {
        private const val TAG = "LogsViewModel"
        private const val DEFAULT_REFRESH_INTERVAL_MS = 5000L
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
    @Suppress("unused")
    private fun logWarn(method: String, message: String) = log("WARN", method, message)
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    // State
    private val _state = MutableStateFlow(LogsScreenState())
    val state: StateFlow<LogsScreenState> = _state.asStateFlow()

    private val _download = MutableStateFlow<LogsDownloadState>(LogsDownloadState.Idle)
    val download: StateFlow<LogsDownloadState> = _download.asStateFlow()

    /**
     * Download the agent's agent-and-node log zip and save it (CIRISClient#249).
     * The saved path, or plainly that nothing was written; an agent before
     * 2.17.0 is told apart from a failure, and the in-app log list is untouched.
     */
    fun downloadLogs() {
        if (_download.value == LogsDownloadState.Working) return
        _download.value = LogsDownloadState.Working
        viewModelScope.launch {
            _download.value = when (val got = downloadApi.download()) {
                is ai.ciris.mobile.shared.api.LogsDownload.Got -> {
                    lastZip = got
                    val where = save(got.fileName, "application/zip", got.bytes)
                    if (where != null) LogsDownloadState.Saved(where, got.fileCount)
                    else LogsDownloadState.NotWritten(got.fileName)
                }
                ai.ciris.mobile.shared.api.LogsDownload.AgentTooOld -> LogsDownloadState.AgentTooOld
                is ai.ciris.mobile.shared.api.LogsDownload.NotOwner -> LogsDownloadState.NotOwner
                is ai.ciris.mobile.shared.api.LogsDownload.Failed -> {
                    // The zip is the only way logs leave a release build, so a
                    // failed download still hands over what this device holds,
                    // with the failure named at the top of the file (#374).
                    val why = got.detail ?: "HTTP ${got.status}"
                    val (name, text) = localBundle(why)
                    val where = save(name, "text/plain", text.encodeToByteArray())
                    if (where != null) LogsDownloadState.Saved(where, null) else LogsDownloadState.Failed(why)
                }
            }
            logInfo("downloadLogs", "${_download.value}")
        }
    }

    /** The last zip the agent sent, kept so Share hands over the same bytes. */
    private var lastZip: ai.ciris.mobile.shared.api.LogsDownload.Got? = null

    /** Offer the last downloaded zip to the share sheet; false if there is none or this app cannot share. */
    fun shareLogs(): Boolean {
        val zip = lastZip ?: return false
        if (!canShare) return false
        val ok = share(zip.fileName, "application/zip", zip.bytes)
        logInfo("shareLogs", "share sheet ${if (ok) "opened" else "not available"} for ${zip.fileName}")
        return ok
    }

    // Polling job
    private var pollingJob: Job? = null
    private var pollingStarted = false

    init {
        logInfo("init", "LogsViewModel initialized (polling deferred until startPolling() called)")
        // NOTE: Don't auto-start polling here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * Manual refresh triggered by user
     */
    fun refresh() {
        val method = "refresh"
        logInfo(method, "Manual refresh triggered")
        fetchLogs()
    }

    /**
     * Update filter and refetch
     */
    fun updateFilter(newFilter: LogsFilter) {
        val method = "updateFilter"
        logInfo(method, "Filter changed: level=${newFilter.level}, service=${newFilter.service}, limit=${newFilter.limit}")
        _state.update { it.copy(filter = newFilter) }
        fetchLogs()
    }

    /**
     * Update search query
     */
    fun updateSearch(query: String) {
        val method = "updateSearch"
        logDebug(method, "Search query: $query")
        _state.update { it.copy(searchQuery = query) }
        // Filter logs locally based on search
        filterLogsLocally()
    }

    /**
     * Toggle auto-scroll
     */
    fun toggleAutoScroll() {
        val method = "toggleAutoScroll"
        _state.update { current ->
            val newAutoScroll = !current.autoScroll
            logInfo(method, "Auto-scroll toggled: $newAutoScroll")
            current.copy(autoScroll = newAutoScroll)
        }
    }

    /**
     * Start automatic log polling.
     * Must be called explicitly when the screen becomes visible.
     */
    fun startPolling() {
        val method = "startPolling"
        if (pollingStarted) {
            logDebug(method, "Polling already started, skipping")
            return
        }
        pollingStarted = true
        logInfo(method, "Starting log polling (interval=${DEFAULT_REFRESH_INTERVAL_MS}ms)")
        // Fetch initial logs
        fetchLogs()

        pollingJob = viewModelScope.launch {
            while (isActive) {
                delay(DEFAULT_REFRESH_INTERVAL_MS)
                fetchLogs(isAutoRefresh = true)
            }
        }
    }

    /**
     * Stop automatic polling
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping log polling")
        pollingJob?.cancel()
        pollingJob = null
        pollingStarted = false // Allow restart
    }

    /**
     * Fetch logs from API
     */
    private fun fetchLogs(isAutoRefresh: Boolean = false) {
        val method = "fetchLogs"
        val filter = _state.value.filter

        if (!isAutoRefresh) {
            logDebug(method, "Fetching logs: level=${filter.level}, service=${filter.service}, limit=${filter.limit}")
        }

        viewModelScope.launch {
            if (!isAutoRefresh) {
                _state.update { it.copy(isLoading = true, error = null) }
            }

            try {
                // The agent spells it WARNING, the node WARN, and both match
                // levels exactly: asking for one spelling returned nothing from
                // the other host (CSD-029). Ask for each spelling and merge.
                val result = wireLevels(filter.level)
                    .map { lvl -> apiClient.getSystemLogs(level = lvl, service = filter.service, limit = filter.limit) }
                    .let { parts ->
                        if (parts.size == 1) parts.single()
                        else parts.first().copy(
                            logs = parts.flatMap { it.logs }.sortedByDescending { it.timestamp }.take(filter.limit)
                        )
                    }

                logInfo(method, "Fetched ${result.logs.size} logs")

                // Extract unique services for filter options
                val services = result.logs
                    .map { it.service }
                    .distinct()
                    .sorted()

                val displayLogs = result.logs.mapIndexed { index, log ->
                    LogEntryData(
                        id = "${log.timestamp}_$index",
                        timestamp = log.timestamp,
                        level = log.level,
                        service = log.service,
                        message = log.message,
                        metadata = formatLogMetadata(log),
                        traceId = log.traceId
                    )
                }

                _state.update { current ->
                    current.copy(
                        logs = filterBySearch(displayLogs, current.searchQuery),
                        availableServices = services,
                        isLoading = false,
                        error = null,
                        refreshIntervalSeconds = (DEFAULT_REFRESH_INTERVAL_MS / 1000).toInt()
                    )
                }
            } catch (e: Exception) {
                logError(method, "Failed to fetch logs: ${e::class.simpleName}: ${e.message}")
                if (!isAutoRefresh) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            error = "Failed to load logs: ${e.message}"
                        )
                    }
                }
            }
        }
    }

    private fun filterLogsLocally() {
        // Re-filter existing logs based on search query
        // This provides instant feedback while typing
        _state.update { current ->
            val allLogs = current.logs // In real impl, keep unfiltered list
            current.copy(logs = filterBySearch(allLogs, current.searchQuery))
        }
    }

    private fun filterBySearch(logs: List<LogEntryData>, query: String): List<LogEntryData> {
        if (query.isBlank()) return logs
        val lowerQuery = query.lowercase()
        return logs.filter { log ->
            log.message.lowercase().contains(lowerQuery) ||
            log.service.lowercase().contains(lowerQuery) ||
            log.level.lowercase().contains(lowerQuery)
        }
    }

    private fun formatLogMetadata(log: SystemLogApiData): String {
        return buildString {
            log.traceId?.let { appendLine("Trace ID: $it") }
            log.context?.forEach { (key, value) ->
                appendLine("$key: $value")
            }
        }
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared, stopping polling")
        stopPolling()
        super.onCleared()
    }
}

/**
 * The level spellings to ask for. WARN is two: CIRISAgent emits `WARNING`
 * (`telemetry_logs_reader.py:168`), CIRISServer `WARN` (`telemetry_logs.rs:136`).
 */
internal fun wireLevels(level: String?): List<String?> = when (level?.uppercase()) {
    "WARN", "WARNING" -> listOf("WARNING", "WARN")
    else -> listOf(level)
}
