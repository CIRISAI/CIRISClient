package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.models.*
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.stateWord
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Screen state for Skill Studio.
 */
sealed class SkillStudioScreenState {
    /** Editing a skill draft. [problems]: what it still needs, from the last try to preview it */
    data class Editing(
        val draft: SkillDraft,
        val expandedCards: Set<String> = setOf("metadata"),
        val problems: List<DraftProblem> = emptyList()
    ) : SkillStudioScreenState()

    /** Showing preview of generated SKILL.md */
    data class Preview(
        val draft: SkillDraft,
        val markdown: String,
        val activeTab: PreviewTab = PreviewTab.SKILL_MD
    ) : SkillStudioScreenState()

    /** The agent is asked to check the SKILL.md (`POST …/import-skill/validate`) */
    data class Checking(val draft: SkillDraft) : SkillStudioScreenState()

    /** What its check answered: the report, and the [errors] it names. Import sends [markdown], which is what was checked */
    data class SecurityReview(
        val draft: SkillDraft,
        val markdown: String,
        val report: SecurityReport,
        val errors: List<String> = emptyList()
    ) : SkillStudioScreenState()

    /** The check gave no report */
    data class CheckFailed(val draft: SkillDraft, val failure: ReadFailure) : SkillStudioScreenState()

    /** Import in progress */
    data class Importing(val draft: SkillDraft) : SkillStudioScreenState()

    /** The agent made the skill, and loaded it or did not */
    data class ImportSuccess(
        val moduleName: String,
        val toolsCreated: List<String>,
        val autoLoaded: Boolean
    ) : SkillStudioScreenState()

    /** The import was declined, or it isn't known whether it was done */
    data class ImportNotDone(val draft: SkillDraft, val said: AssistantSaid) : SkillStudioScreenState()
}

enum class PreviewTab { SKILL_MD, SECURITY }

/**
 * Dialog state for editing tools/parameters.
 */
sealed class SkillStudioDialogState {
    object None : SkillStudioDialogState()

    /** [index]: the tool's place in the draft, for a new one the place it will have */
    data class EditTool(
        val tool: ToolDefinition,
        val isNew: Boolean,
        val index: Int
    ) : SkillStudioDialogState()

    /** A new parameter for the tool [of], which is held as it was typed: its dialog comes back with the parameter on it */
    data class EditParameter(
        val parameter: ToolParameter,
        val of: EditTool
    ) : SkillStudioDialogState()

    data class EditEnvVar(
        val envVar: EnvVarRequirement,
        val isNew: Boolean,
        val index: Int = -1
    ) : SkillStudioDialogState()

    data class AddTag(val currentTags: List<String>) : SkillStudioDialogState()
}

/**
 * ViewModel for Skill Studio - visual SKILL.md editor.
 *
 * Manages:
 * - Draft creation and editing
 * - SKILL.md generation
 * - Security scanning via API
 * - Import as adapter
 */
class SkillStudioViewModel(
    private val apiClient: CIRISApiClient,
    /** Reads the list of skills the agent carries again: it tells what became of an import nobody answered for */
    private val readHeldAgain: () -> Unit
) : ViewModel() {

    companion object {
        private const val TAG = "SkillStudioViewModel"
    }

    private fun log(level: String, method: String, message: String) {
        val fullMessage = "[$method] $message"
        when (level) {
            "DEBUG" -> PlatformLogger.d(TAG, fullMessage)
            "INFO" -> PlatformLogger.i(TAG, fullMessage)
            "WARN" -> PlatformLogger.w(TAG, fullMessage)
            "ERROR" -> PlatformLogger.e(TAG, fullMessage)
        }
    }

    // Main screen state
    private val _state = MutableStateFlow<SkillStudioScreenState>(SkillStudioScreenState.Editing(SkillDraft()))
    val state: StateFlow<SkillStudioScreenState> = _state.asStateFlow()

    // Dialog state
    private val _dialogState = MutableStateFlow<SkillStudioDialogState>(SkillStudioDialogState.None)
    val dialogState: StateFlow<SkillStudioDialogState> = _dialogState.asStateFlow()

    private var checkJob: Job? = null

    // ========================================================================
    // Draft Management
    // ========================================================================

    /**
     * Create a new empty draft: the screen was opened. A check left over from the last visit is let go.
     */
    fun createNewDraft() {
        log("INFO", "createNewDraft", "Creating new skill draft")
        checkJob?.cancel()
        _dialogState.value = SkillStudioDialogState.None
        _state.value = SkillStudioScreenState.Editing(
            draft = SkillDraft(),
            expandedCards = setOf("metadata")
        )
    }

    // ========================================================================
    // Metadata Editing
    // ========================================================================

    fun updateName(name: String) {
        updateDraft { it.copy(name = name.lowercase().replace(" ", "-"), isDirty = true) }
    }

    fun updateDescription(description: String) {
        updateDraft { it.copy(description = description, isDirty = true) }
    }

    fun updateVersion(version: String) {
        updateDraft { it.copy(version = version, isDirty = true) }
    }

    fun updateAuthor(author: String) {
        updateDraft { it.copy(author = author, isDirty = true) }
    }

    fun updateHomepage(homepage: String) {
        updateDraft { it.copy(homepage = homepage, isDirty = true) }
    }

    fun updateCategory(category: SkillCategory) {
        updateDraft { it.copy(category = category, isDirty = true) }
    }

    fun addTag(tag: String) {
        updateDraft {
            val normalized = tag.lowercase().trim()
            if (normalized.isNotBlank() && normalized !in it.tags) {
                it.copy(tags = it.tags + normalized, isDirty = true)
            } else it
        }
        _dialogState.value = SkillStudioDialogState.None
    }

    fun removeTag(tag: String) {
        updateDraft { it.copy(tags = it.tags - tag, isDirty = true) }
    }

    fun updateInstructions(instructions: String) {
        updateDraft { it.copy(instructions = instructions, isDirty = true) }
    }

    // ========================================================================
    // Tool Editing
    // ========================================================================

    fun showAddToolDialog() {
        val current = getCurrentDraft() ?: return
        _dialogState.value = SkillStudioDialogState.EditTool(
            tool = ToolDefinition(name = ""),
            isNew = true,
            index = current.tools.size
        )
    }

    fun showEditToolDialog(index: Int) {
        val current = getCurrentDraft() ?: return
        if (index in current.tools.indices) {
            _dialogState.value = SkillStudioDialogState.EditTool(
                tool = current.tools[index],
                isNew = false,
                index = index
            )
        }
    }

    fun saveTool(tool: ToolDefinition) {
        val dialogState = _dialogState.value
        if (dialogState is SkillStudioDialogState.EditTool) {
            updateDraft {
                val newTools = if (dialogState.isNew) {
                    it.tools + tool
                } else {
                    it.tools.toMutableList().apply { set(dialogState.index, tool) }
                }
                it.copy(tools = newTools, isDirty = true)
            }
        }
        _dialogState.value = SkillStudioDialogState.None
    }

    fun deleteTool(index: Int) {
        updateDraft {
            it.copy(
                tools = it.tools.toMutableList().apply { removeAt(index) },
                isDirty = true
            )
        }
    }

    // ========================================================================
    // Parameter Editing (within Tool dialog)
    // ========================================================================

    /** Add Parameter, in the dialog of a tool that holds [typed] by now: kept, whether that tool was ever saved or not. */
    fun showAddParameterDialog(typed: ToolDefinition) {
        val dialog = _dialogState.value as? SkillStudioDialogState.EditTool ?: return
        _dialogState.value = SkillStudioDialogState.EditParameter(
            parameter = ToolParameter(name = ""),
            of = dialog.copy(tool = typed)
        )
    }

    /** Puts the parameter on the tool it was typed for, and goes back to that tool's dialog. The draft gets both with Save there. */
    fun saveParameter(parameter: ToolParameter) {
        val dialog = _dialogState.value as? SkillStudioDialogState.EditParameter ?: return
        val tool = dialog.of.tool
        _dialogState.value = dialog.of.copy(tool = tool.copy(parameters = tool.parameters + parameter))
    }

    fun deleteParameter(toolIndex: Int, paramIndex: Int) {
        updateDraft { draft ->
            if (toolIndex in draft.tools.indices) {
                val tool = draft.tools[toolIndex]
                val newParams = tool.parameters.toMutableList().apply { removeAt(paramIndex) }
                val newTools = draft.tools.toMutableList().apply {
                    set(toolIndex, tool.copy(parameters = newParams))
                }
                draft.copy(tools = newTools, isDirty = true)
            } else draft
        }
    }

    // ========================================================================
    // Environment Variable Editing
    // ========================================================================

    fun showAddEnvVarDialog() {
        _dialogState.value = SkillStudioDialogState.EditEnvVar(
            envVar = EnvVarRequirement(name = ""),
            isNew = true
        )
    }

    fun showEditEnvVarDialog(index: Int) {
        val current = getCurrentDraft() ?: return
        if (index in current.environmentVariables.indices) {
            _dialogState.value = SkillStudioDialogState.EditEnvVar(
                envVar = current.environmentVariables[index],
                isNew = false,
                index = index
            )
        }
    }

    fun saveEnvVar(envVar: EnvVarRequirement) {
        val dialogState = _dialogState.value
        if (dialogState is SkillStudioDialogState.EditEnvVar) {
            updateDraft {
                val newEnvVars = if (dialogState.isNew) {
                    it.environmentVariables + envVar
                } else {
                    it.environmentVariables.toMutableList().apply { set(dialogState.index, envVar) }
                }
                it.copy(environmentVariables = newEnvVars, isDirty = true)
            }
        }
        _dialogState.value = SkillStudioDialogState.None
    }

    fun deleteEnvVar(index: Int) {
        updateDraft {
            it.copy(
                environmentVariables = it.environmentVariables.toMutableList().apply { removeAt(index) },
                isDirty = true
            )
        }
    }

    // ========================================================================
    // Binary Editing
    // ========================================================================

    fun addBinary(binary: String) {
        updateDraft {
            val normalized = binary.trim()
            if (normalized.isNotBlank() && normalized !in it.requiredBinaries) {
                it.copy(requiredBinaries = it.requiredBinaries + normalized, isDirty = true)
            } else it
        }
    }

    fun removeBinary(binary: String) {
        updateDraft { it.copy(requiredBinaries = it.requiredBinaries - binary, isDirty = true) }
    }

    // ========================================================================
    // Card Expansion
    // ========================================================================

    fun toggleCardExpansion(cardId: String) {
        val current = _state.value
        if (current is SkillStudioScreenState.Editing) {
            val newExpanded = if (cardId in current.expandedCards) {
                current.expandedCards - cardId
            } else {
                current.expandedCards + cardId
            }
            _state.value = current.copy(expandedCards = newExpanded)
        }
    }

    // ========================================================================
    // Preview & Validation
    // ========================================================================

    fun showPreview() {
        val current = getCurrentDraft() ?: return
        val problems = current.validate()

        if (problems.isNotEmpty()) {
            _state.value = SkillStudioScreenState.Editing(
                draft = current,
                expandedCards = ((_state.value as? SkillStudioScreenState.Editing)?.expandedCards ?: emptySet()),
                problems = problems
            )
            return
        }

        val markdown = current.toSkillMd()
        _state.value = SkillStudioScreenState.Preview(
            draft = current,
            markdown = markdown
        )
    }

    fun setPreviewTab(tab: PreviewTab) {
        val current = _state.value
        if (current is SkillStudioScreenState.Preview) {
            _state.value = current.copy(activeTab = tab)
        }
    }

    fun backToEditing() {
        val draft = when (val current = _state.value) {
            is SkillStudioScreenState.Preview -> current.draft
            is SkillStudioScreenState.SecurityReview -> current.draft
            is SkillStudioScreenState.CheckFailed -> current.draft
            is SkillStudioScreenState.ImportNotDone -> current.draft
            else -> return
        }

        _state.value = SkillStudioScreenState.Editing(
            draft = draft,
            expandedCards = setOf("metadata")
        )
    }

    // ========================================================================
    // Import
    // ========================================================================

    /** Asks the agent to check the SKILL.md on the preview. Nothing is imported by it. */
    fun validateAndShowSecurityReport() {
        val preview = _state.value as? SkillStudioScreenState.Preview ?: return

        _state.value = SkillStudioScreenState.Checking(preview.draft)
        checkJob = viewModelScope.launch {
            _state.value = try {
                val response = apiClient.validateSkill(preview.markdown)
                SkillStudioScreenState.SecurityReview(
                    draft = preview.draft,
                    markdown = preview.markdown,
                    report = response.security,
                    errors = response.errors
                )
            } catch (e: Exception) {
                val failure = scanFailure(e)
                log("WARN", "validateAndShowSecurityReport", "No report: ${failure.stateWord()}")
                SkillStudioScreenState.CheckFailed(preview.draft, failure)
            }
        }
    }

    /** Sends the SKILL.md that was checked, and only when the check cleared it. */
    fun importAsAdapter() {
        val checked = _state.value as? SkillStudioScreenState.SecurityReview ?: return
        if (!checked.report.safeToImport) return

        val sending = SkillStudioScreenState.Importing(checked.draft)
        _state.value = sending
        viewModelScope.launch {
            val came = try {
                val response = apiClient.importSkill(checked.markdown, autoLoad = true)
                if (!response.success) throw RuntimeActionDeclined(response.message)
                log("INFO", "importAsAdapter", "Import succeeded, loaded=${response.autoLoaded}")
                SkillStudioScreenState.ImportSuccess(
                    moduleName = response.moduleName,
                    toolsCreated = response.toolsCreated,
                    autoLoaded = response.autoLoaded
                )
            } catch (e: Exception) {
                if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                val said = AssistantSaid.of(e)
                log("WARN", "importAsAdapter", "Not done: ${said::class.simpleName}")
                SkillStudioScreenState.ImportNotDone(checked.draft, said)
            }
            // The screen may have been left while it was out, and hold another draft by now: then the list alone tells.
            val stillHere = _state.value === sending
            if (stillHere) _state.value = came
            if (!stillHere || (came as? SkillStudioScreenState.ImportNotDone)?.said == AssistantSaid.Unknown) readHeldAgain()
        }
    }

    // ========================================================================
    // Dialog Management
    // ========================================================================

    /** Closes the form that is open. A parameter's form goes back to the tool it is for, with all that was typed for it. */
    fun dismissDialog() {
        _dialogState.value = (_dialogState.value as? SkillStudioDialogState.EditParameter)?.of ?: SkillStudioDialogState.None
    }

    fun showAddTagDialog() {
        val current = getCurrentDraft() ?: return
        _dialogState.value = SkillStudioDialogState.AddTag(current.tags)
    }

    // ========================================================================
    // Helpers
    // ========================================================================

    private fun getCurrentDraft(): SkillDraft? {
        return when (val current = _state.value) {
            is SkillStudioScreenState.Editing -> current.draft
            is SkillStudioScreenState.Preview -> current.draft
            is SkillStudioScreenState.SecurityReview -> current.draft
            else -> null
        }
    }

    private fun updateDraft(transform: (SkillDraft) -> SkillDraft) {
        val current = _state.value
        if (current is SkillStudioScreenState.Editing) {
            val draft = transform(current.draft)
            // What was said to be missing is said of the draft as it is now
            val problems = if (current.problems.isEmpty()) current.problems else draft.validate()
            _state.value = current.copy(draft = draft, problems = problems)
        }
    }
}
