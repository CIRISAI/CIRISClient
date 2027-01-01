package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ContextEnrichmentResponse
import ai.ciris.mobile.shared.api.EnvironmentGraphNodeData
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.api.brokeBecause
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.api.saysNotDone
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
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** What an add or a remove came to when it was not done. */
sealed interface EnvironmentWrite {
    /** The AI assistant said no: nothing changed. [because] is the bundle's key for its reason, where it gave one. */
    data class Declined(val because: String?) : EnvironmentWrite

    /** No answer, or one that does not say: it isn't known whether it was done. */
    data object Unknown : EnvironmentWrite
}

/** A no is a no: a 4xx, a 501 (nothing on this device does it) or the word `denied`. Anything else is not known. */
internal fun environmentWriteOf(e: Throwable): EnvironmentWrite {
    if (e is RuntimeActionDeclined) return EnvironmentWrite.Declined(null)
    val answer = e as? AnsweredError ?: return EnvironmentWrite.Unknown
    if (answer.status !in 400..499 && answer.status != 501 && !saysNotDone(answer.refusal)) return EnvironmentWrite.Unknown
    return EnvironmentWrite.Declined(refusedBecause(answer.refusal, answer.heldKind, answer.carriedSession) ?: brokeBecause(answer.refusal))
}

/**
 * The entries that have something to show a person. Not one of them: nothing at all, a tool that only describes itself to
 * the AI assistant (`_tool_highlight`), and the place itself, which stands under "Where you are" (CSD-002).
 */
internal fun sourcesToShow(entries: Map<String, Any>): Map<String, Any> = entries.filter { (key, value) ->
    val report = runCatching { Json.parseToJsonElement(value.toString()) }.getOrNull()
    val nothing = value.toString().isBlank() || report is JsonNull || (report as? JsonObject)?.isEmpty() == true
    !nothing && (report as? JsonObject)?.containsKey("_tool_highlight") != true && !key.endsWith("navigation:my_location")
}

/**
 * State for the list and for Now on "Around you".
 */
data class EnvironmentInfoScreenState(
    /** The items listed. Null until the list was read, and again while it is read anew: then nothing is known of it. */
    val items: List<EnvironmentGraphNodeData>? = null,
    /** The device may hold items that are not among [items]. */
    val itemsCut: Boolean = false,
    /** The list is being read. */
    val isLoading: Boolean = false,
    /** The items read failed — said, never drawn as "no items" (CSD-002, CSD/3 §2.2). */
    val itemsFailure: ReadFailure? = null,
    /** What the AI assistant holds about the present, by source, where it has something to show. Null until read, as [items]. */
    val enrichment: ContextEnrichmentResponse? = null,
    val enrichmentReading: Boolean = false,
    val enrichmentFailure: ReadFailure? = null,
    /** Whether the AI assistant's weather is off; null while that is not known. */
    val weatherOff: Boolean? = null,
    /** The AI assistant's directions are on, so the two volunteer services it asks are named with their links. */
    val directionsOn: Boolean = false,
    /** Which of the AI assistant's tools are on could not be read. */
    val toolsUnread: Boolean = false,
    val selectedCategory: String? = null, // null = all categories
    val showAddDialog: Boolean = false,
    val isCreating: Boolean = false,
    /** What the last add came to, said in the form. */
    val addOutcome: EnvironmentWrite? = null,
    /** The items a remove is out for. */
    val removing: Set<String> = emptySet(),
    /** What the last remove came to. */
    val removeOutcome: EnvironmentWrite? = null,
    /**
     * Is an agent attached? Adding and deleting items (`POST /v1/memory/store`,
     * `DELETE /v1/memory/{id}`) and the enrichment read are the AGENT's; the
     * node's memory API is read-only (`memory_api.rs:1265-1271`). Without an
     * agent those controls are not offered and that read is not made (CSD-002).
     */
    val agentAttached: Boolean = false,
) {
    val filteredItems: List<EnvironmentGraphNodeData>
        get() = items.orEmpty().filter { selectedCategory == null || it.category == selectedCategory }

    /** How many items each category has, or null while the list was not read. */
    val categoryCounts: Map<String?, Int>?
        get() = items?.groupingBy { it.category }?.eachCount()
}

/**
 * Two sections of "Around you" (CSD-002): Now, which is what the AI assistant holds about the present, and Here, the list
 * of things. Where the person is is [AroundYouViewModel]'s.
 */
class EnvironmentInfoViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "EnvironmentInfoViewModel"

        /** The type of the AI assistant's adapter for the weather. */
        private const val WEATHER = "weather"
        private const val DIRECTIONS = "navigation"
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
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    // State
    private val _state = MutableStateFlow(EnvironmentInfoScreenState())
    val state: StateFlow<EnvironmentInfoScreenState> = _state.asStateFlow()

    private var visited = false
    private var itemsJob: Job? = null
    private var enrichmentJob: Job? = null
    private var toolsJob: Job? = null

    init {
        logInfo("init", "EnvironmentInfoViewModel initialized")
    }

    /**
     * The page opens. This view model lives as long as the app, so a visit starts with nothing read, picked or open
     * (CIRISClient#701): the last visit's reads are stopped and the list is asked again. A write still out goes on.
     */
    fun startPolling() {
        visited = true
        _state.update {
            EnvironmentInfoScreenState(
                agentAttached = it.agentAttached,
                showAddDialog = it.showAddDialog && it.isCreating,
                isCreating = it.isCreating,
                removing = it.removing,
            )
        }
        readAll()
    }

    /** The person's Refresh: the list again, and the AI assistant looks around again. */
    fun refresh() {
        val method = "refresh"
        logInfo(method, "Refreshing environment info")
        _state.update { it.copy(removeOutcome = null) }
        readAll(lookAgain = true)
    }

    /**
     * Set selected category filter.
     */
    fun setCategory(category: String?) {
        _state.update { it.copy(selectedCategory = category) }
    }

    /** Set from the probed `ClientMode`; a change re-reads. */
    fun setAgentAttached(attached: Boolean) {
        if (_state.value.agentAttached == attached) return
        _state.update { it.copy(agentAttached = attached, showAddDialog = it.showAddDialog && attached) }
        if (visited) readAll()
    }

    /**
     * Show/hide add item dialog. What the last add came to goes with it.
     */
    fun showAddDialog(show: Boolean) {
        _state.update { it.copy(showAddDialog = show, addOutcome = null) }
    }

    /**
     * Create a new environment item. The list is read again after it: a row is drawn because the device lists it.
     */
    fun createItem(
        name: String,
        category: String,
        quantity: Int?,
        condition: String?,
        notes: String?
    ) {
        if (_state.value.isCreating) return // one press, one item
        _state.update { it.copy(isCreating = true, addOutcome = null) }
        viewModelScope.launch {
            val outcome = outcomeOf("createItem") {
                apiClient.createEnvironmentItem(
                    name = name,
                    category = category,
                    quantity = quantity,
                    condition = condition,
                    notes = notes
                )
            }
            _state.update { it.copy(isCreating = false, addOutcome = outcome, showAddDialog = it.showAddDialog && outcome != null) }
            if (outcome !is EnvironmentWrite.Declined) readItems()
        }
    }

    /** The person asks to remove an item: what the last remove came to is said no longer. */
    fun removeAsked() {
        _state.update { it.copy(removeOutcome = null) }
    }

    /**
     * Delete an environment item. The list is read again whatever the answer (CSD-002).
     */
    fun deleteItem(nodeId: String) {
        if (nodeId in _state.value.removing) return
        _state.update { it.copy(removing = it.removing + nodeId, removeOutcome = null) }
        viewModelScope.launch {
            val outcome = outcomeOf("deleteItem") { apiClient.deleteEnvironmentItem(nodeId) }
            _state.update { it.copy(removing = it.removing - nodeId, removeOutcome = outcome ?: it.removeOutcome) }
            readItems()
        }
    }

    /** Null when [write] was done. */
    private suspend fun outcomeOf(method: String, write: suspend () -> Unit): EnvironmentWrite? = try {
        write()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logError(method, "The write was not done: ${errorForLog(e)}")
        environmentWriteOf(e)
    }

    /** Opening the page asks no outside service: only [lookAgain], the person's Refresh, does (CSD-002). */
    private fun readAll(lookAgain: Boolean = false) {
        readItems()
        readNow(lookAgain)
    }

    private fun readNow(lookAgain: Boolean) {
        readEnrichment(lookAgain)
        readTools()
    }

    /** A new place was kept, so what is around it is looked up. */
    fun askNowAgain() = readNow(lookAgain = true)

    /** Asks which of the AI assistant's tools run: what is off says nothing in the answer for Now. */
    private fun readTools() {
        toolsJob?.cancel()
        _state.update { it.copy(weatherOff = null, directionsOn = false, toolsUnread = false) }
        if (!_state.value.agentAttached) return
        toolsJob = viewModelScope.launch {
            try {
                // By type: the id of an adapter changes with a restart.
                val on = apiClient.listAdapters().adapters.filter { it.isRunning }.map { it.adapterType }
                _state.update { it.copy(weatherOff = WEATHER !in on, directionsOn = DIRECTIONS in on) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError("readTools", "Failed to read which tools are on: ${errorForLog(e)}")
                _state.update { it.copy(toolsUnread = true) }
            }
        }
    }

    /** Asks for the list. The answer of an earlier ask goes at once, and one still out no longer counts. */
    private fun readItems() {
        val method = "readItems"
        itemsJob?.cancel()
        _state.update { it.copy(items = null, itemsCut = false, isLoading = true, itemsFailure = null) }
        itemsJob = viewModelScope.launch {
            try {
                val answer = apiClient.queryEnvironmentItems()
                _state.update { it.copy(items = answer.items, itemsCut = answer.cut, isLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failure is KEPT: it used to become an empty list, drawn as "no items" (CSD-002).
                logError(method, "Failed to load items: ${errorForLog(e)}")
                val why = ReadFailure.of(e).servedEverywhere()
                _state.update { it.copy(isLoading = false, itemsFailure = why) }
            }
        }
    }

    /** Asks what the AI assistant's adapters report. A bare node has none and is not asked (CSD-002). */
    private fun readEnrichment(lookAgain: Boolean) {
        val method = "readEnrichment"
        enrichmentJob?.cancel()
        val asks = _state.value.agentAttached
        _state.update { it.copy(enrichment = null, enrichmentReading = asks, enrichmentFailure = null) }
        if (!asks) return
        enrichmentJob = viewModelScope.launch {
            try {
                val answer = apiClient.getContextEnrichment(refresh = lookAgain)
                _state.update { it.copy(enrichment = ContextEnrichmentResponse(sourcesToShow(answer.entries)), enrichmentReading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to read the context enrichment: ${errorForLog(e)}")
                val why = ReadFailure.of(e).servedEverywhere()
                _state.update { it.copy(enrichmentReading = false, enrichmentFailure = why) }
            }
        }
    }
}
