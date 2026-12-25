package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.api.AuditContextApiData
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.AuditContextLine
import ai.ciris.mobile.shared.ui.screens.AuditEntryData
import ai.ciris.mobile.shared.ui.screens.AuditFilter
import ai.ciris.mobile.shared.ui.screens.AuditScreenState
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
 * ViewModel for the Audit screen.
 *
 * Features:
 * - Fetches audit entries from /v1/audit/entries
 * - Supports filtering by severity, outcome, actor
 * - Pagination with load more
 * - Maps API responses to display models
 */
class AuditViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "AuditViewModel"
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
    private val _state = MutableStateFlow(AuditScreenState())
    val state: StateFlow<AuditScreenState> = _state.asStateFlow()

    /** The one read that is out: a new question lets go of it, and so does leaving the page. */
    private var fetchJob: Job? = null

    init {
        logInfo("init", "AuditViewModel initialized (data load deferred until startPolling() called)")
        // NOTE: Don't auto-load here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * Start audit data loading: a visit starts with nothing read and no filter (CSD-071), and asks for the first page.
     * Must be called explicitly when the screen becomes visible.
     */
    fun startPolling() {
        val method = "startPolling"
        logInfo(method, "Starting audit data loading")
        fetchAuditEntries(AuditFilter(), next = false)
    }

    /**
     * Stop polling (for lifecycle management)
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping audit polling")
        fetchJob?.cancel()
        _state.value = AuditScreenState()
    }

    /**
     * Refresh audit entries from API
     */
    fun refresh() {
        val method = "refresh"
        logInfo(method, "Refreshing audit entries")
        fetchAuditEntries(_state.value.filter.copy(offset = 0), next = false)
    }

    /**
     * Load more entries (pagination)
     */
    fun loadMore() {
        val method = "loadMore"
        val currentState = _state.value
        if (currentState.isLoading || currentState.nextLoading || !currentState.hasMore) {
            logDebug(method, "Skipping load more: isLoading=${currentState.isLoading}, hasMore=${currentState.hasMore}")
            return
        }

        logInfo(method, "Loading more entries, current offset=${currentState.filter.offset}")
        val newOffset = currentState.filter.offset + currentState.filter.limit
        fetchAuditEntries(currentState.filter.copy(offset = newOffset), next = true)
    }

    /**
     * Update filter and refetch
     */
    fun updateFilter(newFilter: AuditFilter) {
        val method = "updateFilter"
        logInfo(method, "Filter changed: severity=${newFilter.severity}, outcome=${newFilter.outcome}, limit=${newFilter.limit}")
        fetchAuditEntries(newFilter.copy(offset = 0), next = false)
    }

    /**
     * Fetch audit entries from API, one question at a time: a new one lets go of the read that is out. A first page lets
     * go of what was listed before it too. The [next] page leaves the rows drawn whatever comes of it, and the offset
     * moves on only once it is listed: one that failed is the one that is asked for again.
     */
    private fun fetchAuditEntries(filter: AuditFilter, next: Boolean) {
        val method = "fetchAuditEntries"
        logDebug(method, "Fetching entries: severity=${filter.severity}, outcome=${filter.outcome}, " +
                "limit=${filter.limit}, offset=${filter.offset}")

        fetchJob?.cancel()
        _state.update {
            if (next) it.copy(nextLoading = true, nextListed = false, nextFailure = null)
            else AuditScreenState(filter = filter, isLoading = true)
        }
        fetchJob = viewModelScope.launch {
            try {
                val entries = apiClient.getAuditEntries(
                    severity = filter.severity,
                    outcome = filter.outcome,
                    actor = filter.actor,
                    eventType = filter.eventType,
                    limit = filter.limit,
                    offset = filter.offset
                )

                logInfo(method, "Fetched ${entries.entries.size} entries, total=${entries.total}")

                val displayEntries = entries.entries.map { entry ->
                    // Debug: Log outcome extraction for troubleshooting
                    val extractedOutcome = entry.context?.outcome ?: "unknown"
                    logDebug(method, "Entry ${entry.id}: action=${entry.action}, " +
                        "context.outcome=${entry.context?.outcome != null}, " +
                        "context.result=${entry.context?.result != null}")

                    // Extract fields from metadata for timeline card display
                    val metadata = asSent(entry.context?.metadata)
                    val ponderQuestions = extractPonderQuestions(metadata)
                    val toolName = extractStringFromMetadata(metadata, "tool_name")
                    val toolParameters = extractStringFromMetadata(metadata, "tool_parameters")
                    // Tool result can be in metadata["tool_result"] or context.result
                    val toolResult = extractStringFromMetadata(metadata, "tool_result")
                        ?: entry.context?.result
                    val speakContent = extractStringFromMetadata(metadata, "content")
                        ?: extractStringFromMetadata(metadata, "content_preview")
                    val deferReason = extractStringFromMetadata(metadata, "defer_reason")
                    val completionReason = extractStringFromMetadata(metadata, "completion_reason")

                    AuditEntryData(
                        id = entry.id,
                        action = entry.action,
                        actor = entry.actor,
                        timestamp = entry.timestamp ?: "",
                        outcome = extractedOutcome,
                        hashChain = entry.hashChain,
                        signature = entry.signature,
                        storageSources = entry.storageSources,
                        integrity = ai.ciris.mobile.shared.ui.screens.auditIntegrity(entry.integrityValid, entries.integrityChecked),
                        integrityWarnings = entry.integrityWarnings,
                        context = contextLines(entry.context, metadata),
                        ponderQuestions = ponderQuestions,
                        toolName = toolName,
                        toolParameters = toolParameters,
                        toolResult = toolResult,
                        speakContent = speakContent,
                        deferReason = deferReason,
                        completionReason = completionReason,
                        description = entry.context?.description
                    )
                }

                _state.update { current ->
                    current.copy(
                        // A later page can repeat an entry (CSD-071 section 7): each is drawn once.
                        entries = (current.entries + displayEntries).distinctBy { it.id },
                        filter = filter,
                        totalEntries = entries.total,
                        hasMore = displayEntries.isNotEmpty() && filter.offset + filter.limit < entries.total,
                        listed = true,
                        isLoading = false,
                        nextLoading = false,
                        nextListed = next,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to fetch audit entries: ${errorForLog(e)}")
                val why = ReadFailure.of(e)
                _state.update {
                    if (next) it.copy(nextLoading = false, nextFailure = why) else it.copy(isLoading = false, readFailure = why)
                }
            }
        }
    }

    /**
     * An entry's metadata as the AI assistant sent it. The client hands each value on as its JSON text, so a text came
     * with its quotes, a list of questions as one quoted line, and nothing as the word "null".
     */
    private fun asSent(metadata: kotlinx.serialization.json.JsonObject?): kotlinx.serialization.json.JsonObject? {
        if (metadata == null) return null
        val sent = metadata.mapValues { (_, value) ->
            runCatching { kotlinx.serialization.json.Json.parseToJsonElement((value as kotlinx.serialization.json.JsonPrimitive).content) }
                .getOrDefault(value)
        }
        return kotlinx.serialization.json.JsonObject(sent.filterValues { it !is kotlinx.serialization.json.JsonNull })
    }

    /** What an entry's context says, a line for each member that was sent; the page has the words for the labels. */
    private fun contextLines(context: AuditContextApiData?, metadata: kotlinx.serialization.json.JsonObject?): List<AuditContextLine> {
        val method = "contextLines"
        if (context == null) {
            logDebug(method, "Context is null, returning nothing")
            return emptyList()
        }
        logDebug(method, "Formatting context: description=${context.description != null}, " +
            "result=${context.result != null}, metadata=${metadata?.keys}")
        return try {
            buildList {
                fun line(labelKey: String, value: String?) { if (value != null) add(AuditContextLine(labelKey, value)) }

                // Primary action details
                line("audit_description", context.description)
                line("audit_operation", context.operation)

                // Result info
                line("audit_result", context.result)
                line("filter_error", context.error)

                // Entity info
                line("audit_entity", context.entityId)
                line("mobile.files_details_type", context.entityType)

                // Correlation
                line("audit_correlation", context.correlationId?.let { "${it.take(16)}..." })
                line("audit_request", context.requestId?.let { "${it.take(16)}..." })

                // User/Source
                line("mobile.users_user_id", context.userId)
                line("audit_ip", context.ipAddress)

                // Metadata (tool parameters, etc.)
                metadata?.takeIf { it.isNotEmpty() }?.let { meta ->
                    line("audit_parameters", buildString {
                        appendLine()
                        meta.forEach { (key, value) ->
                            // Extract actual value from JsonPrimitive to avoid escaped quotes
                            val displayValue = when {
                                value is kotlinx.serialization.json.JsonPrimitive && value.isString -> {
                                    val content = value.content
                                    // Check if it's a nested JSON string and parse it
                                    if (content.startsWith("{") || content.startsWith("[")) {
                                        try {
                                            formatNestedJson(content, indent = "    ")
                                        } catch (e: Exception) {
                                            content
                                        }
                                    } else {
                                        content
                                    }
                                }
                                value is kotlinx.serialization.json.JsonPrimitive ->
                                    value.content // Numbers, booleans, etc.
                                value is kotlinx.serialization.json.JsonObject ->
                                    formatNestedJson(value.toString(), indent = "    ")
                                value is kotlinx.serialization.json.JsonArray ->
                                    formatNestedJson(value.toString(), indent = "    ")
                                else -> value.toString()
                            }
                            // For multi-line values, put on next line with indent
                            if (displayValue.contains("\n")) {
                                appendLine("  $key:")
                                appendLine(displayValue)
                            } else {
                                appendLine("  $key: $displayValue")
                            }
                        }
                    }.trimEnd())
                }
            }
        } catch (e: Exception) {
            logError(method, "Error formatting context: ${errorForLog(e)}")
            emptyList()
        }
    }

    /**
     * Format a nested JSON string for display.
     * Parses the JSON and formats key-value pairs with proper indentation.
     */
    private fun formatNestedJson(jsonString: String, indent: String = ""): String {
        return try {
            val json = kotlinx.serialization.json.Json.parseToJsonElement(jsonString)
            when (json) {
                is kotlinx.serialization.json.JsonObject -> {
                    buildString {
                        json.forEach { (key, value) ->
                            val displayValue = when {
                                value is kotlinx.serialization.json.JsonPrimitive && value.isString ->
                                    value.content
                                value is kotlinx.serialization.json.JsonPrimitive ->
                                    value.content
                                else -> value.toString()
                            }
                            appendLine("$indent$key: $displayValue")
                        }
                    }.trimEnd()
                }
                is kotlinx.serialization.json.JsonArray -> {
                    buildString {
                        json.forEachIndexed { index, value ->
                            val displayValue = when {
                                value is kotlinx.serialization.json.JsonPrimitive && value.isString ->
                                    value.content
                                value is kotlinx.serialization.json.JsonPrimitive ->
                                    value.content
                                else -> value.toString()
                            }
                            appendLine("$indent[$index]: $displayValue")
                        }
                    }.trimEnd()
                }
                else -> jsonString
            }
        } catch (e: Exception) {
            jsonString
        }
    }

    /**
     * Extract ponder questions from metadata JSON object
     */
    private fun extractPonderQuestions(metadata: kotlinx.serialization.json.JsonObject?): List<String>? {
        if (metadata == null) return null
        val questionsElement = metadata["ponder_questions"] ?: return null

        return try {
            when (questionsElement) {
                is kotlinx.serialization.json.JsonArray -> {
                    questionsElement.mapNotNull { element ->
                        when (element) {
                            is kotlinx.serialization.json.JsonPrimitive -> element.content
                            else -> null
                        }
                    }
                }
                is kotlinx.serialization.json.JsonPrimitive -> {
                    // Might be a JSON string containing an array
                    val content = questionsElement.content
                    if (content.startsWith("[")) {
                        try {
                            val parsed = kotlinx.serialization.json.Json.parseToJsonElement(content)
                            if (parsed is kotlinx.serialization.json.JsonArray) {
                                parsed.mapNotNull { element ->
                                    when (element) {
                                        is kotlinx.serialization.json.JsonPrimitive -> element.content
                                        else -> null
                                    }
                                }
                            } else null
                        } catch (e: Exception) {
                            listOf(content) // Treat as single question
                        }
                    } else {
                        listOf(content)
                    }
                }
                else -> null
            }
        } catch (e: Exception) {
            logError("extractPonderQuestions", "Failed to parse ponder questions: ${errorForLog(e)}")
            null
        }
    }

    /**
     * Extract a string value from metadata JSON object
     */
    private fun extractStringFromMetadata(metadata: kotlinx.serialization.json.JsonObject?, key: String): String? {
        if (metadata == null) return null
        val element = metadata[key] ?: return null

        return when (element) {
            is kotlinx.serialization.json.JsonPrimitive -> element.content
            else -> element.toString()
        }
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared")
        super.onCleared()
    }
}
