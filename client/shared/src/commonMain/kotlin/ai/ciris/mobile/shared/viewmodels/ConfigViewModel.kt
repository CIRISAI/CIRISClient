package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ConfigEdit
import ai.ciris.mobile.shared.api.configEdit
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.ConfigItem
import ai.ciris.mobile.shared.ui.screens.ConfigScreenData
import ai.ciris.mobile.shared.ui.screens.ConfigSection
import ai.ciris.mobile.shared.ui.screens.ConfigWriteNote
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for ConfigScreen
 * Handles configuration management operations
 *
 * Features:
 * - Load and organize configurations by section
 * - Search and filter configurations
 * - Update and delete configuration values
 */
class ConfigViewModel(
    private val apiClient: CIRISApiClient,
    /**
     * This node › Config edits THE NODE's config, of the device the app is connected to (CSD-084 section 2.0). The agent's
     * `GraphConfigService` is a separate store in the agent's own graph (CIRISAgent#840 is the fold); the client asks the
     * node alone, so its address is never the assistant's (CSD-023).
     */
    private val nodeUrl: () -> String = { apiClient.baseUrl },
) : ViewModel() {

    companion object {
        private const val TAG = "ConfigViewModel"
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

    // What the list's read came to, and the last change or delete
    private val _configData = MutableStateFlow(ConfigScreenData())
    val configData: StateFlow<ConfigScreenData> = _configData.asStateFlow()

    // Search query
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    // Selected category filter
    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    // Expanded sections
    private val _expandedSections = MutableStateFlow<Set<String>>(emptySet())
    val expandedSections: StateFlow<Set<String>> = _expandedSections.asStateFlow()

    /** Counted up when the page is opened and when it is left: what a change came to belongs to the visit it was sent on. */
    private var visit = 0
    private var onPage = false
    private var reading: Job? = null

    init {
        logInfo("init", "ConfigViewModel initialized (data load deferred until startPolling() called)")
        // NOTE: Don't auto-load here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * The page opens: a visit starts with nothing of the last one, and asks.
     */
    fun startPolling() {
        logInfo("startPolling", "Starting config data loading")
        putBack()
        onPage = true
        loadConfigs()
    }

    /**
     * The page is left. The read ends here; a change that is still out does not.
     */
    fun stopPolling() {
        logInfo("stopPolling", "Stopping config polling")
        putBack()
        onPage = false
    }

    private fun putBack() {
        visit++
        reading?.cancel()
        _configData.update { ConfigScreenData(writing = it.writing) }
        _searchQuery.value = ""
        _selectedCategory.value = null
        _expandedSections.value = emptySet()
    }

    /**
     * Ask for the settings. The old answer goes at the press: it is not what this device says now, and a secret that
     * Show had drawn goes with it (CSD-023).
     */
    private fun loadConfigs() {
        val method = "loadConfigs"
        reading?.cancel()
        _configData.update { ConfigScreenData(reading = true, writing = it.writing, writeNote = it.writeNote) }
        reading = viewModelScope.launch {
            answerTo { apiClient.listConfigs(host = nodeUrl()) }
                .onSuccess { answer ->
                    val sections = organizeConfigs(answer.configs)
                    logInfo(method, "Organized ${answer.configs.size} configs into ${sections.size} sections")
                    _configData.update { it.copy(reading = false, sections = sections) }
                }
                .onFailure { e ->
                    logError(method, "Failed to load configs: ${errorForLog(e)}")
                    _configData.update { it.copy(reading = false, readFailure = ReadFailure.of(e).withoutDetail().ofARead()) }
                }
        }
    }

    /**
     * Update search query
     */
    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /**
     * Select category filter
     */
    fun selectCategory(category: String?) {
        _selectedCategory.value = category
    }

    /**
     * Toggle section expansion
     */
    fun toggleSection(sectionName: String) {
        val current = _expandedSections.value.toMutableSet()
        if (current.contains(sectionName)) {
            current.remove(sectionName)
        } else {
            current.add(sectionName)
        }
        _expandedSections.value = current
    }

    /**
     * Change a setting to what [text] says, in the JSON type it was read with: a boolean stays a boolean (the node does
     * not coerce "true"), a number a number. Text that is not of that type is not sent, and the dialog says so (CSD-023).
     */
    fun updateConfig(key: String, text: String) {
        val item = _configData.value.sections.orEmpty().flatMap { it.items }.firstOrNull { it.key == key } ?: return
        val edit = configEdit(text, item.value) as? ConfigEdit.Fits ?: return
        write("updateConfig", key) { apiClient.updateConfig(key, edit.value, "Updated via mobile app", host = nodeUrl()) }
    }

    /**
     * Delete a configuration
     */
    fun deleteConfig(key: String) = write("deleteConfig", key) { apiClient.deleteConfig(key, host = nodeUrl()) }

    /** One change or delete, sent once, and what it came to. One at a time, and none while the list is out. */
    private fun write(method: String, key: String, send: suspend () -> Unit) {
        if (_configData.value.loading) return
        logInfo(method, "Sending: $key")
        val asked = visit
        _configData.update { it.copy(writing = true, writeNote = null) }
        viewModelScope.launch {
            val failed = answerTo(send).exceptionOrNull()
            if (failed != null) logError(method, "$key: ${errorForLog(failed)}")
            val note = failed?.let { if (saidNo(it)) ConfigWriteNote.Refused(it) else ConfigWriteNote.NotKnown }
            _configData.update { it.copy(writing = false, writeNote = if (asked == visit) note else it.writeNote) }
            // A no changed nothing. After anything else this device says what is set now.
            if (onPage && note !is ConfigWriteNote.Refused) loadConfigs()
        }
    }

    /** Edit, Delete or Refresh was pressed: what the last change came to is no longer said. */
    fun clearWriteNote() = _configData.update { it.copy(writeNote = null) }

    /**
     * Refresh configurations
     */
    fun refresh() {
        if (_configData.value.loading) return
        clearWriteNote()
        loadConfigs()
    }

    /**
     * Organize flat config list into sections
     */
    private fun organizeConfigs(configs: List<ConfigItemData>): List<ConfigSection> {
        val method = "organizeConfigs"
        val sectionMap = mutableMapOf<String, MutableList<ConfigItem>>()
        val sectionCategories = mutableMapOf<String, String?>()

        configs.forEach { config ->
            val parts = config.key.split(".")
            val sectionName = if (config.key.startsWith("adapter.") && parts.size >= 3) {
                "adapter.${parts[1]}"
            } else {
                parts.firstOrNull() ?: "default"
            }

            // Determine category
            val category = when {
                config.key.startsWith("adapter") -> "adapters"
                config.key.startsWith("service") -> "services"
                config.key.startsWith("security") || config.key.startsWith("auth") -> "security"
                config.key.startsWith("database") || config.key.startsWith("db") -> "database"
                config.key.startsWith("limit") || config.key.startsWith("rate") -> "limits"
                config.key.startsWith("workflow") || config.key.startsWith("task") -> "workflow"
                config.key.startsWith("telemetry") || config.key.startsWith("metric") -> "telemetry"
                else -> null
            }

            if (!sectionMap.containsKey(sectionName)) {
                sectionMap[sectionName] = mutableListOf()
                sectionCategories[sectionName] = category
            }

            sectionMap[sectionName]?.add(
                ConfigItem(
                    key = config.key,
                    displayValue = config.displayValue,
                    editValue = config.editValue,
                    updatedAt = config.updatedAt,
                    updatedBy = config.updatedBy,
                    isSensitive = ai.ciris.mobile.shared.api.configMasked(config.key, config.isSensitive),
                    value = config.rawValue,
                )
            )
        }

        return sectionMap.entries
            .sortedBy { it.key }
            .map { (name, items) ->
                ConfigSection(
                    name = name,
                    items = items.sortedBy { it.key },
                    category = sectionCategories[name]
                )
            }
    }
}

/** The device names a store it can't open by one id, for a read and for a change, and that id's sentence is about saving. */
private fun ReadFailure.ofARead(): ReadFailure =
    if (this is ReadFailure.Failed && because == "config.store_unavailable") copy(because = "config.read_failed") else this

/**
 * Internal data class for config items from API
 */
data class ConfigItemData(
    val key: String,
    val displayValue: String,
    val updatedAt: String?,
    val updatedBy: String,
    /** The server's `is_sensitive`; null when it sent none (the node's answer), and the key's name decides. */
    val isSensitive: Boolean?,
    /** The value as read, with its JSON type — so an edit writes the same type back (CSD-023). */
    val rawValue: kotlinx.serialization.json.JsonElement? = null,
    /** What the editor opens with: a list or a dict as JSON, so it can be written back as one. */
    val editValue: String = displayValue,
)
