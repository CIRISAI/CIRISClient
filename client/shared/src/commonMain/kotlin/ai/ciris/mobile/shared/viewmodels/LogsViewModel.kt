package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LogOrigin
import ai.ciris.mobile.shared.api.LogsAsk
import ai.ciris.mobile.shared.api.LogsPageReader
import ai.ciris.mobile.shared.api.NODE_SERVICE_AT_AGENT
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.OriginLine
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.api.SystemLogApiData
import ai.ciris.mobile.shared.api.linesByWriter
import ai.ciris.mobile.shared.api.logsAsks
import ai.ciris.mobile.shared.api.mergeLogLines
import ai.ciris.mobile.shared.platform.AppVisibility
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.ui.screens.LogEntryData
import ai.ciris.mobile.shared.ui.screens.LogsFilter
import ai.ciris.mobile.shared.ui.screens.LogsScreenState
import ai.ciris.mobile.shared.ui.screens.ReadFailure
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What the last log download did, said once on System Logs (CIRISClient#249). */
sealed interface LogsDownloadState {
    data object Idle : LogsDownloadState
    data object Working : LogsDownloadState
    /** Written: where, in words the person can act on, and how many logs it holds. */
    data class Saved(val where: String, val fileCount: Int?) : LogsDownloadState
    /**
     * The agent's zip did not come, or there is no agent, and this device's own logs were written
     * (CIRISClient#374, #477). [why] is the agent's refusal, drawn only for [LocalCause.AGENT_REFUSED].
     */
    data class SavedLocal(
        val where: String,
        val why: String?,
        val cause: LocalCause = if (why == null) LocalCause.AGENT_SILENT else LocalCause.AGENT_REFUSED,
    ) : LogsDownloadState
    /** Something to save and nowhere to write it on this device. */
    data class NotWritten(val fileName: String) : LogsDownloadState
    /** An agent before 2.17.0, and this device's own logs could not be written either. */
    data object AgentTooOld : LogsDownloadState
    /** Not the owner, and this device's own logs could not be written either. */
    data object NotOwner : LogsDownloadState
    data class Failed(val why: String) : LogsDownloadState
}

/** Why the file that was saved holds this device's own logs and not the agent's zip. */
enum class LocalCause {
    /** There is no agent on this install: this device's logs are all the logs there are. */
    NO_AGENT,
    /** The node answered that the agent behind it is not answering. */
    AGENT_SILENT,
    /** The agent refused or failed, in its own words. */
    AGENT_REFUSED,
    /** An agent before 2.17.0 has no log download. */
    AGENT_TOO_OLD,
    /** The agent gives its files to the owner only. */
    NOT_OWNER,
}

/** True when a file was written: Share and Show in folder are offered for it. */
val LogsDownloadState.savedWhere: String?
    get() = when (this) {
        is LogsDownloadState.Saved -> where
        is LogsDownloadState.SavedLocal -> where
        else -> null
    }

/**
 * Whether asking again by itself can bring another answer. A stopped AI assistant is resumed, and too many requests pass;
 * a session that ended, or an account that may not see this, stays what it is until the person signs in.
 */
internal fun ReadFailure.Refused.mayPass(): Boolean =
    textKey == RefusedText.STOPPED || textKey == RefusedText.TOO_MANY_REQUESTS

/**
 * System Logs (CSD-029, CIRISClient#477): **one stream**, and a Download that always writes a file.
 *
 * - The list is every origin's lines in one, ordered by time, each carrying where it came from
 *   ([logsAsks], [mergeLogLines]). When the agent does not answer, this device's lines still show
 *   and the screen says whose are missing. An origin that says no keeps its reason (CIRISClient#699):
 *   the owner's stop, too many requests, an account that may not. The filter narrows: level (a
 *   minimum, INFO by default), where a line came from, service, search.
 * - Download asks the agent for its zip (agent and node log files) where there is an agent, and
 *   writes this device's own bundle whenever that zip does not come and where there is no agent.
 *
 * **What the list costs, and its bound.** One refresh is one request per origin in the usual case
 * and one per level per origin when lines below the level crowd the page ([LogsPageReader]): at
 * the default, at most 3 to the node and 4 to the agent. Each asks for [LogsFilter.limit] lines
 * (50, 100 or 200) and the list never holds more than that. It refreshes itself every
 * [POLL_INTERVAL_MS] only while the screen is drawn, the app is in front and no call or ring is
 * live ([AppVisibility.isQuietForeground]); one refresh at a time, never overlapping. An origin
 * whose no asking again can't change ([mayPass]) is left alone until the person asks.
 */
class LogsViewModel(
    private val apiClient: CIRISApiClient,
    private val downloadApi: ai.ciris.mobile.shared.api.LogsDownloadApi =
        ai.ciris.mobile.shared.api.ClientLogsDownload(apiClient),
    /** Where the file goes: [ai.ciris.mobile.shared.platform.saveFileCopy] (Downloads on Android). */
    private val save: (fileName: String, mediaType: String, bytes: ByteArray) -> String? =
        { n, t, b -> ai.ciris.mobile.shared.platform.saveFileCopy(n, t, b) },
    /** The share sheet: [ai.ciris.mobile.shared.platform.shareFile]; false where this app cannot share. */
    private val share: (fileName: String, mediaType: String, bytes: ByteArray) -> Boolean =
        { n, t, b -> ai.ciris.mobile.shared.platform.shareFile(n, t, b) },
    /** Whether Share is offered at all: Android with the logs FileProvider, and iOS. */
    val canShare: Boolean = ai.ciris.mobile.shared.platform.canShareFiles(),
    /**
     * What this device can hand over by itself (CIRISClient#374): file name and text, with [why]
     * written into it. The debug bundle carries the app's own log buffer and, on Android, the
     * agent's log tails read straight from the app's files.
     */
    private val localBundle: (why: String) -> Pair<String, String> = { why ->
        ai.ciris.mobile.shared.ui.components.DebugBundle.fileName() to
            ai.ciris.mobile.shared.ui.components.DebugBundle.render(mapOf("logs download" to why))
    },
    /** The log reads ([ai.ciris.mobile.shared.api.LogsReadApi]); a fake in tests. */
    private val reads: ai.ciris.mobile.shared.api.LogsReadApi = ai.ciris.mobile.shared.api.ClientLogsRead(apiClient),
    /** The node's edition, read when asked (never the version string); unread is UNKNOWN. */
    private val edition: () -> ai.ciris.mobile.shared.models.capability.NodeEdition =
        { ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN },
    /** Secrets out of the node's lines before they are written to a file, as the debug bundle does. */
    private val redact: (String) -> String = { ai.ciris.mobile.shared.ui.components.DebugBundle.redactSecrets(it) },
    /** Is there an agent on this install (the probed ClientMode)? Read when asked; unprobed is yes. */
    private val hasAgent: () -> Boolean = { true },
    /** Whether the saved file's folder can be opened: desktop. */
    val canReveal: Boolean = ai.ciris.mobile.shared.platform.canRevealFiles(),
    /** Open the folder holding the saved file: [ai.ciris.mobile.shared.platform.revealFile]. */
    private val reveal: (path: String) -> Boolean = { ai.ciris.mobile.shared.platform.revealFile(it) },
) : ViewModel() {

    companion object {
        private const val TAG = "LogsViewModel"
        /** How often the list re-reads itself while it may ([AppVisibility.isQuietForeground]). */
        const val POLL_INTERVAL_MS = 10_000L
        /** How many of the node's own lines go into the device's file. The node's cap is 5000. */
        const val NODE_LINES_IN_BUNDLE = 2000
        /** What the file says when the node answered for an agent that did not. */
        const val WHY_AGENT_NOT_ANSWERING =
            "HTTP 502 from the node: the agent behind it did not answer GET /v1/telemetry/logs/download"
        /** What the file says on an install with no agent: nothing failed. */
        const val WHY_NO_AGENT = "no agent on this install: this device's own logs"
        const val WHY_AGENT_TOO_OLD = "HTTP 404: the agent has no GET /v1/telemetry/logs/download (before 2.17.0)"
        const val WHY_NOT_OWNER = "HTTP 403: the agent gives its log files to the owner only"
    }

    private val reader = LogsPageReader(reads)

    /** The device's own lines for the file: the route [logsAsks] names for them, when there is one. */
    private suspend fun deviceSection(): String? {
        val ask = logsAsks(hasAgent(), edition()).firstOrNull { it.origin == LogOrigin.DEVICE } ?: return null
        val nodeOwn = ask.route == ai.ciris.mobile.shared.api.LogsRoute.NODE_OWN
        val head = "== node logs (GET ${if (nodeOwn) "/v1/node/telemetry/logs" else "/v1/telemetry/logs"}) =="
        return try {
            val got = if (nodeOwn) reads.nodeLogs(level = null, service = null, limit = NODE_LINES_IN_BUNDLE)
            else reads.brainLogs(level = null, service = null, limit = NODE_LINES_IN_BUNDLE)
            head + "\n" + redact(got.logs.joinToString("\n") { "${it.timestamp} ${it.level} ${it.service}: ${it.message}" })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            head + "\nnot read: " + (((e as? AnsweredError)?.refusal ?: e as? NodeRefusal)?.let { "HTTP ${it.statusCode} ${it.reasonId.orEmpty()}".trim() }
                ?: e::class.simpleName)
        }
    }

    /**
     * Write this device's own logs, with [why] at the top and the node's lines after. Null when
     * nothing could be written.
     */
    private suspend fun saveLocal(why: String, cause: LocalCause, shown: String? = null): LogsDownloadState.SavedLocal? {
        val (name, text) = localBundle(why)
        val whole = deviceSection()?.let { text.trimEnd('\n') + "\n\n" + it + "\n" } ?: text
        val bytes = whole.encodeToByteArray()
        val where = save(name, "text/plain", bytes) ?: return null
        lastSaved = SavedFile(name, "text/plain", bytes, where)
        return LogsDownloadState.SavedLocal(where, shown, cause)
    }

    private fun log(level: String, method: String, message: String) {
        val fullMessage = "[$method] $message"
        when (level) {
            "DEBUG" -> PlatformLogger.d(TAG, fullMessage)
            "ERROR" -> PlatformLogger.e(TAG, fullMessage)
            else -> PlatformLogger.i(TAG, fullMessage)
        }
    }

    private fun logDebug(method: String, message: String) = log("DEBUG", method, message)
    private fun logInfo(method: String, message: String) = log("INFO", method, message)
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    private val atOpening = LogsScreenState(refreshIntervalSeconds = (POLL_INTERVAL_MS / 1000).toInt())
    private val _state = MutableStateFlow(atOpening)
    val state: StateFlow<LogsScreenState> = _state.asStateFlow()

    private val _download = MutableStateFlow<LogsDownloadState>(LogsDownloadState.Idle)
    val download: StateFlow<LogsDownloadState> = _download.asStateFlow()

    /**
     * **Download always writes a file where one can be written** (the owner's ruling, 2026-12-14,
     * CIRISClient#477). With an agent: its zip of the agent's and the node's log files (CIRISAgent
     * 2.17.0). With no agent, and whenever the zip does not come (an agent that is silent, too old,
     * refusing, or asked by someone who is not the owner): this device's own bundle, with the reason
     * at its top and the node's own lines after it. The screen says which of the two was written.
     */
    fun downloadLogs() {
        if (_download.value == LogsDownloadState.Working) return
        _download.value = LogsDownloadState.Working
        viewModelScope.launch {
            _download.value = if (!hasAgent()) {
                saveLocal(WHY_NO_AGENT, LocalCause.NO_AGENT) ?: LogsDownloadState.NotWritten(localBundle(WHY_NO_AGENT).first)
            } else when (val got = downloadApi.download()) {
                is ai.ciris.mobile.shared.api.LogsDownload.Got -> {
                    val where = save(got.fileName, "application/zip", got.bytes)
                    if (where != null) {
                        lastSaved = SavedFile(got.fileName, "application/zip", got.bytes, where)
                        LogsDownloadState.Saved(where, got.fileCount)
                    } else LogsDownloadState.NotWritten(got.fileName)
                }
                ai.ciris.mobile.shared.api.LogsDownload.AgentTooOld ->
                    saveLocal(WHY_AGENT_TOO_OLD, LocalCause.AGENT_TOO_OLD) ?: LogsDownloadState.AgentTooOld
                is ai.ciris.mobile.shared.api.LogsDownload.NotOwner ->
                    saveLocal(WHY_NOT_OWNER, LocalCause.NOT_OWNER) ?: LogsDownloadState.NotOwner
                // The node is up and the agent behind it is not answering (#374).
                ai.ciris.mobile.shared.api.LogsDownload.AgentNotAnswering ->
                    saveLocal(WHY_AGENT_NOT_ANSWERING, LocalCause.AGENT_SILENT) ?: LogsDownloadState.Failed(sentence("proxy.agent_not_answering"))
                is ai.ciris.mobile.shared.api.LogsDownload.Failed -> if (got.status == 0) {
                    // No answer at all: the same as a silent agent, not a refusal with an exception for its reason.
                    saveLocal(WHY_AGENT_NOT_ANSWERING, LocalCause.AGENT_SILENT) ?: LogsDownloadState.Failed(sentence("proxy.agent_not_answering"))
                } else {
                    // The reason's own sentence, in the reader's language; else the answer's words.
                    val why = got.reasonId?.let { id -> sentence(id).takeIf { it != id } } ?: got.detail ?: "HTTP ${got.status}"
                    saveLocal(why, LocalCause.AGENT_REFUSED, shown = why) ?: LogsDownloadState.Failed(why)
                }
            }
            logInfo("downloadLogs", "${_download.value::class.simpleName}")
        }
    }

    /** The bundle's sentence for [key] without its full stop, for a line that says more than this reason; [key] itself where there is none. */
    private fun sentence(key: String): String =
        ai.ciris.mobile.shared.localization.LocalizationHelper.getString(key).trimEnd('.', '。', '।', '۔', '።', '။')

    /** The last file a download wrote, kept so Share hands over the same bytes. */
    private class SavedFile(val fileName: String, val mediaType: String, val bytes: ByteArray, val where: String)
    private var lastSaved: SavedFile? = null

    /**
     * Offer the last downloaded file (the agent's zip, or this device's own bundle) to the share
     * sheet; false if there is none or this app cannot share.
     */
    fun shareLogs(): Boolean {
        val file = lastSaved ?: return false
        if (!canShare) return false
        val ok = share(file.fileName, file.mediaType, file.bytes)
        logInfo("shareLogs", "share sheet ${if (ok) "opened" else "not available"}")
        return ok
    }

    /** Open the folder the last download was written to (desktop); false if there is none or it cannot. */
    fun showInFolder(): Boolean {
        val file = lastSaved ?: return false
        if (!canReveal) return false
        return reveal(file.where)
    }

    private var pollingJob: Job? = null
    private var manualJob: Job? = null
    /** One read of the stream at a time: a refresh never overlaps the one before it. */
    private val loading = Mutex()
    /** Every line of the last read, before the search narrows it. */
    private var lastLines: List<LogEntryData> = emptyList()
    /** The routes that said a no that stands ([mayPass]), and why: the timer leaves them alone, and their reason stays drawn. */
    private val standing = LinkedHashMap<LogsAsk, ReadFailure.Refused>()

    /** Refresh pressed: read now, whatever the app is doing, and ask for everything first again. */
    fun refresh() {
        logInfo("refresh", "Manual refresh triggered")
        readNow()
    }

    /** A filter chip: level, where from, service, page size. The read that follows uses it. */
    fun updateFilter(newFilter: LogsFilter) {
        logInfo("updateFilter", "level=${newFilter.level} origin=${newFilter.origin} service=${newFilter.service} limit=${newFilter.limit}")
        // The lines on screen answered another question: they go at the press, not when the new ones come.
        lastLines = emptyList()
        _state.update { it.copy(filter = newFilter, logs = emptyList(), answered = emptyMap(), silent = emptySet(), unread = emptySet(), refused = emptyMap()) }
        readNow()
    }

    private fun readNow() {
        reader.forget()
        manualJob?.cancel()
        manualJob = viewModelScope.launch { load(isAutoRefresh = false) }
    }

    /** Search narrows the lines already read: nothing is asked of the node. */
    fun updateSearch(query: String) {
        _state.update { it.copy(searchQuery = query, logs = filterBySearch(lastLines, query)) }
    }

    fun toggleAutoScroll() {
        _state.update { it.copy(autoScroll = !it.autoScroll) }
    }

    /**
     * The screen is drawn: read once (opening it is the person asking), then re-read every
     * [POLL_INTERVAL_MS] while the app is in front and no call or ring is live. In the background
     * and during a call the loop is parked on [AppVisibility.awaitQuietForeground]: no timer, no
     * request, no new list to draw.
     */
    fun startPolling() {
        if (pollingJob != null) return
        logInfo("startPolling", "one stream, every ${POLL_INTERVAL_MS}ms while in front and not in a call")
        reader.forget()
        pollingJob = viewModelScope.launch {
            load(isAutoRefresh = false)
            val pace = PollPace()
            while (isActive) {
                pace.pause(POLL_INTERVAL_MS)
                if (!AppVisibility.isQuietForeground()) {
                    _state.update { it.copy(pausedForCall = AppVisibility.isHeld()) }
                    AppVisibility.awaitQuietForeground()
                    _state.update { it.copy(pausedForCall = false) }
                }
                load(isAutoRefresh = true)
            }
        }
    }

    /**
     * The screen left: nothing is read until it is drawn again, and then it starts afresh. A search or
     * a filter from the visit before would hide lines with nothing on screen to say so. The last
     * download stays: its file is still there.
     */
    fun stopPolling() {
        pollingJob?.cancel()
        pollingJob = null
        manualJob?.cancel()
        manualJob = null
        lastLines = emptyList()
        _state.value = atOpening
    }

    /** One read of the one stream: each origin's page, merged by time, each line keeping its origin. */
    private suspend fun load(isAutoRefresh: Boolean) = loading.withLock {
        val filter = _state.value.filter
        val ed = edition()
        val all = logsAsks(hasAgent(), ed)
        val asks = all.filter { filter.origin == null || it.origin == filter.origin }.ifEmpty { all }
        if (!isAutoRefresh) {
            standing.clear()
            _state.update {
                it.copy(isLoading = true, error = null, answered = emptyMap(), silent = emptySet(), unread = emptySet(), origins = all.map { a -> a.origin },
                    refused = emptyMap(), refreshIntervalSeconds = atOpening.refreshIntervalSeconds)
            }
        }

        val pages = LinkedHashMap<LogOrigin, List<SystemLogApiData>>()
        val failed = LinkedHashMap<LogOrigin, ReadFailure>()
        val refused = LinkedHashMap<LogOrigin, ReadFailure.Refused>()
        for (ask in asks) {
            val no = standing[ask]
            if (no != null) { refused[ask.origin] = no; continue }
            try {
                pages[ask.origin] = reader.page(ask, ed, filter.level, filter.service, filter.limit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError("load", "${ask.origin} lines not read: ${errorForLog(e)}")
                when (val why = ReadFailure.of(e).servedEverywhere()) {
                    is ReadFailure.Refused -> { refused[ask.origin] = why; if (!why.mayPass()) standing[ask] = why }
                    else -> failed[ask.origin] = why
                }
            }
            // Nothing on screen yet: what came is shown while the next answer is awaited.
            if (!isAutoRefresh && ask != asks.last() && lastLines.isEmpty() && pages.isNotEmpty()) {
                show(filter, asks.map { it.origin }, pages, pages.mapValues { it.value.size }, failed.keys.toSet(), refused.toMap(), done = false)
            }
        }

        // Narrowed to this device, and its own route has nothing: a node inside the assistant's
        // process has its lines in the assistant's answer only ([linesByWriter]).
        val atAgent = all.firstOrNull { it.origin == LogOrigin.AGENT }.takeIf {
            filter.origin == LogOrigin.DEVICE && pages[LogOrigin.DEVICE].isNullOrEmpty() &&
                filter.service in listOf(null, NODE_SERVICE_AT_AGENT)
        }
        val ownCounts = pages.mapValues { it.value.size }
        if (atAgent != null) try {
            reader.page(atAgent, ed, filter.level, NODE_SERVICE_AT_AGENT, filter.limit)
                .takeIf { it.isNotEmpty() }?.let { pages[LogOrigin.AGENT] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The device's own answer stands: this was a second place to look.
            logDebug("load", "no device lines from the assistant: ${e::class.simpleName}")
        }

        // "Auto-refreshing" is said only of a list that still has something to ask by itself.
        val again = atAgent != null || asks.any { it !in standing }
        _state.update { it.copy(refreshIntervalSeconds = if (again) atOpening.refreshIntervalSeconds else 0) }

        if (pages.isEmpty()) {
            // No route was listed, and the screen says so, whoever asked. The lines already read stay under a failure:
            // what was logged before it is what a person came for. An origin that said no has answered: its lines go.
            lastLines = lastLines.filter { it.origin !in refused }
            _state.update { current ->
                current.copy(
                    logs = filterBySearch(lastLines, current.searchQuery),
                    isLoading = false,
                    error = failed.values.firstOrNull(),
                    answered = emptyMap(),
                    silent = failed.keys.toSet(),
                    refused = refused,
                    unread = (refused.keys + failed.keys).filter { o -> lastLines.none { it.origin == o } }.toSet(),
                    origins = all.map { a -> a.origin },
                )
            }
            return@withLock
        }
        show(filter, asks.map { it.origin }, pages, ownCounts, failed.keys.toSet(), refused, done = true)
    }

    /**
     * What was read so far, as the one list: [pages] by the route that answered, [counts] how many
     * lines each asked route itself gave, [silent] the ones that did not answer, [refused] the ones
     * that said no. [done] is false while another origin is still awaited: the device's lines do not
     * wait for a slow assistant.
     */
    private fun show(
        filter: LogsFilter, asked: List<LogOrigin>, pages: Map<LogOrigin, List<SystemLogApiData>>,
        counts: Map<LogOrigin, Int>, silent: Set<LogOrigin>, refused: Map<LogOrigin, ReadFailure.Refused>, done: Boolean,
    ) {
        val byWriter = linesByWriter(pages)
        // Only the lines asked for: the assistant's answer brings the device's along.
        val wanted = byWriter.filterKeys { o -> filter.origin == null || o == filter.origin || filter.origin !in asked }
        // A line keeps its id from one read to the next, so an open row stays open; two alike in one moment differ by their order.
        val alike = HashMap<String, Int>()
        val lines = mergeLogLines(wanted, filter.limit).map { l ->
            val own = "${l.origin.name}_${l.line.timestamp}_${l.line.message.hashCode()}"
            val before = alike[own] ?: 0
            alike[own] = before + 1
            display(l, if (before == 0) own else "${own}_$before")
        }
        lastLines = lines
        logDebug("load", "${lines.size} lines from ${wanted.keys}; not read: ${silent + refused.keys}")
        _state.update { current ->
            current.copy(
                logs = filterBySearch(lines, current.searchQuery),
                // Narrowed to one service, the lines name only that one: the others stay on offer, and so does the picked one.
                availableServices = (lines.map { it.service } + if (filter.service == null) emptyList() else current.availableServices + filter.service)
                    .distinct().sorted(),
                isLoading = !done,
                error = null,
                answered = counts,
                silent = silent,
                refused = refused,
                unread = if (done) (silent + refused.keys).filter { byWriter[it].isNullOrEmpty() }.toSet() else emptySet(),
            )
        }
    }

    private fun display(l: OriginLine, id: String) = LogEntryData(
        id = id,
        timestamp = l.line.timestamp,
        level = l.line.level,
        service = l.line.service,
        message = l.line.message,
        metadata = formatLogMetadata(l.line),
        traceId = l.line.traceId,
        origin = l.origin,
    )

    private fun filterBySearch(logs: List<LogEntryData>, query: String): List<LogEntryData> {
        if (query.isBlank()) return logs
        val lowerQuery = query.lowercase()
        return logs.filter { log ->
            log.message.lowercase().contains(lowerQuery) ||
                log.service.lowercase().contains(lowerQuery) ||
                log.level.lowercase().contains(lowerQuery)
        }
    }

    private fun formatLogMetadata(log: SystemLogApiData): String = buildString {
        log.traceId?.let { appendLine("Trace ID: $it") }
        log.context?.forEach { (key, value) -> appendLine("$key: $value") }
    }

    override fun onCleared() {
        stopPolling()
        super.onCleared()
    }
}
