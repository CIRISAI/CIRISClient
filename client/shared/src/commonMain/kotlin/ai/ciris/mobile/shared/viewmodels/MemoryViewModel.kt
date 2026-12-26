package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.MemoryFilter
import ai.ciris.mobile.shared.ui.screens.MemoryList
import ai.ciris.mobile.shared.ui.screens.MemoryRead
import ai.ciris.mobile.shared.ui.screens.MemoryScreenState
import ai.ciris.mobile.shared.ui.screens.MemoryStatsData
import ai.ciris.mobile.shared.ui.screens.memoryFailure
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for the Memory screen.
 *
 * Features:
 * - Fetches memory stats from /v1/memory/stats
 * - Fetches timeline from /v1/memory/timeline
 * - Search via /v1/memory/query
 * - Node details via /v1/memory/{node_id}
 * - Filtering by scope and node type
 */
class MemoryViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "MemoryViewModel"
        /** How many of a search's memories are drawn. */
        private const val FOUND_DRAWN = 50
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

    private fun logInfo(method: String, message: String) = log("INFO", method, message)
    @Suppress("unused")
    private fun logWarn(method: String, message: String) = log("WARN", method, message)
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    // State
    private val _state = MutableStateFlow(MemoryScreenState())
    val state: StateFlow<MemoryScreenState> = _state.asStateFlow()

    /** The page's four questions. Each is asked and answered by itself. */
    private enum class Question { TOTALS, RECENT, FOUND, OPENED }
    private val reads = mutableMapOf<Question, Job>()

    init {
        logInfo("init", "MemoryViewModel initialized (data load deferred until startPolling() called)")
        // NOTE: Don't auto-load here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * The page opens. This view model lives as long as the app, so a visit starts with nothing searched, opened or
     * picked (CIRISClient#701), and asks the totals and the recent list.
     */
    fun startPolling() {
        logInfo("startPolling", "Starting memory data loading")
        reads.values.forEach { it.cancel() }
        _state.value = MemoryScreenState()
        refresh()
    }

    /**
     * The page closes: nobody is there for what is still out.
     */
    fun stopPolling() {
        logInfo("stopPolling", "Stopping memory polling")
        reads.values.forEach { it.cancel() }
    }

    /**
     * Asks the totals and the recent list again.
     */
    fun refresh() {
        ask(Question.TOTALS, {
            val stats = apiClient.getMemoryStats()
            MemoryStatsData(
                totalNodes = stats.totalNodes,
                nodesByType = stats.nodesByType,
                nodesByScope = stats.nodesByScope,
                recentNodes24h = stats.recentNodes24h
            )
        }) { copy(stats = it) }
        readRecent()
    }

    /**
     * Search for memory nodes, over the scope and the type picked. Without words the last search's answer goes: the
     * search was cleared, or its words are being changed.
     */
    fun search(query: String) {
        if (query.isBlank()) {
            drop(Question.FOUND) { copy(found = MemoryRead.Idle) }
            return
        }
        val filter = _state.value.filter
        ask(Question.FOUND, {
            // One more than is drawn: no answer says that it was cut, but where that one comes there are more.
            val came = apiClient.queryMemory(query = query, scope = filter.scope, nodeType = filter.nodeType, limit = FOUND_DRAWN + 1)
            MemoryList(came.take(FOUND_DRAWN), cut = came.size > FOUND_DRAWN)
        }) { copy(found = it) }
    }

    /**
     * A filter takes effect at once: the recent list is asked again over it, and a search asked over another scope or
     * type is let go. The range is the recent list's alone.
     */
    fun updateFilter(newFilter: MemoryFilter) {
        val before = _state.value.filter
        if (newFilter == before) return
        logInfo("updateFilter", "Filter changed: scope=${newFilter.scope}, type=${newFilter.nodeType}, hours=${newFilter.hours}")
        _state.update { it.copy(filter = newFilter) }
        if (newFilter.scope != before.scope || newFilter.nodeType != before.nodeType) drop(Question.FOUND) { copy(found = MemoryRead.Idle) }
        readRecent()
    }

    /**
     * Open a memory, in place of the lists.
     */
    fun selectNode(nodeId: String) = ask(Question.OPENED, { apiClient.getMemoryNode(nodeId) }) { copy(opened = it) }

    /**
     * Close the memory that is open, or that was to be.
     */
    fun clearSelection() = drop(Question.OPENED) { copy(opened = MemoryRead.Idle) }

    private fun readRecent() {
        val filter = _state.value.filter
        ask(Question.RECENT, { apiClient.getMemoryTimeline(hours = filter.hours, scope = filter.scope, nodeType = filter.nodeType) }) { copy(recent = it) }
    }

    /** Asks one of the page's questions. What an earlier ask of it would still answer no longer counts. */
    private fun <T> ask(question: Question, read: suspend () -> T, put: MemoryScreenState.(MemoryRead<T>) -> MemoryScreenState) {
        drop(question) { put(MemoryRead.Asking) }
        reads[question] = viewModelScope.launch {
            val came = try {
                MemoryRead.Got(read())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError("ask", "$question was not read: ${errorForLog(e)}")
                MemoryRead.No(memoryFailure(e))
            }
            _state.update { it.put(came) }
        }
    }

    private fun drop(question: Question, put: MemoryScreenState.() -> MemoryScreenState) {
        reads.remove(question)?.cancel()
        _state.update { it.put() }
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared")
        super.onCleared()
    }
}
