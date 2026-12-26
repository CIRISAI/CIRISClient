package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.models.ImportedSkillData
import ai.ciris.mobile.shared.models.SkillImportResult
import ai.ciris.mobile.shared.models.SkillPreviewData
import ai.ciris.mobile.shared.models.importAllowed
import ai.ciris.mobile.shared.platform.errorForLog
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
 * What the agent already carries (`GET /v1/system/adapters/imported-skills`).
 * Three arms so a failed read never renders as "no skills" (CSD/3 §2.2).
 */
sealed interface ImportedSkillsState {
    /** Nothing was asked yet. */
    data object Idle : ImportedSkillsState
    data object Loading : ImportedSkillsState
    data class Loaded(val skills: List<ImportedSkillData>) : ImportedSkillsState
    data class Failed(val failure: ReadFailure) : ImportedSkillsState
}

/**
 * The scan of what was pasted (`POST …/import-skill/preview`). It is about the text and the address it was asked over: it
 * goes when either changes, and Import sends those and no others (CSD-015; CSD/5 L11, L12).
 */
sealed interface SkillScan {
    /** Nothing was asked yet, or what was asked about has changed. */
    data object Idle : SkillScan
    data object Pending : SkillScan
    data class Answered(val preview: SkillPreviewData, val text: String, val address: String) : SkillScan
    data class Failed(val failure: ReadFailure) : SkillScan
}

/** The word the scan's state tag carries. */
fun SkillScan.stateWord(): String = when (this) {
    SkillScan.Idle -> "idle"
    SkillScan.Pending -> "loading"
    is SkillScan.Answered -> "populated"
    is SkillScan.Failed -> failure.stateWord()
}

/**
 * Why a scan of a skill gave no report. What the AI assistant says is wrong with the text stays, in its own words, because
 * nothing else says what to mend; a status or an exception's text never does.
 */
internal suspend fun scanFailure(e: Exception): ReadFailure {
    // A time limit inside a call looks like a cancellation too, and is a scan that got no answer.
    if (e is CancellationException && !currentCoroutineContext().isActive) throw e
    val failure = ReadFailure.of(e)
    if (failure !is ReadFailure.Failed) return failure
    return failure.copy(detail = (e as? AnsweredError)?.refusal?.takeIf { it.statusCode in 400..499 }?.detail)
}

/**
 * ViewModel for OpenClaw skill import feature — the paste door and the held
 * list of CSD-015 (Skills). Hosted by Screen.SkillStudio since the former
 * Screen.SkillImport was folded into CSD-015.
 *
 * Manages three workflows:
 * 1. Browse/manage previously imported skills
 * 2. Preview a SKILL.md before importing
 * 3. Import and auto-load a skill as an adapter
 *
 * Each says for itself what came of it: the scan is a read with its own state, and an import or a removal that was not
 * done, or of which that isn't known, is a line where it was asked for.
 */
class SkillImportViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    // ===== Imported Skills List =====
    private val _importedSkills = MutableStateFlow<ImportedSkillsState>(ImportedSkillsState.Idle)
    val importedSkills: StateFlow<ImportedSkillsState> = _importedSkills.asStateFlow()

    /** The skill whose removal is awaiting the person's ConfirmSheet; null when none. */
    private val _pendingRemoval = MutableStateFlow<ImportedSkillData?>(null)
    val pendingRemoval: StateFlow<ImportedSkillData?> = _pendingRemoval.asStateFlow()

    /** What the last removal came to when it was not done; null once the next one starts. */
    private val _removeResult = MutableStateFlow<AssistantSaid?>(null)
    val removeResult: StateFlow<AssistantSaid?> = _removeResult.asStateFlow()

    // ===== The paste door =====
    private val _showImportDialog = MutableStateFlow(false)
    val showImportDialog: StateFlow<Boolean> = _showImportDialog.asStateFlow()

    private val _skillMdContent = MutableStateFlow("")
    val skillMdContent: StateFlow<String> = _skillMdContent.asStateFlow()

    private val _sourceUrl = MutableStateFlow("")
    val sourceUrl: StateFlow<String> = _sourceUrl.asStateFlow()

    private val _scan = MutableStateFlow<SkillScan>(SkillScan.Idle)
    val scan: StateFlow<SkillScan> = _scan.asStateFlow()

    /** An import from the door is out. */
    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    /** What the door's last import came to when it was not done, until the next Analyze or Import. */
    private val _importResult = MutableStateFlow<AssistantSaid?>(null)
    val importResult: StateFlow<AssistantSaid?> = _importResult.asStateFlow()

    /** The skill the door's import made: the door says so, and whether it was loaded. */
    private val _imported = MutableStateFlow<SkillImportResult?>(null)
    val imported: StateFlow<SkillImportResult?> = _imported.asStateFlow()

    private var listJob: Job? = null
    private var scanJob: Job? = null

    // ===== Actions =====

    /** The screen is opened (CIRISClient#701): nothing is read yet, and nothing is left of the last visit's removal. */
    fun enter() {
        _pendingRemoval.value = null
        _removeResult.value = null
        fetchImportedSkills()
    }

    fun fetchImportedSkills() {
        listJob?.cancel()
        _importedSkills.value = ImportedSkillsState.Loading
        listJob = viewModelScope.launch {
            _importedSkills.value = try {
                val skills = apiClient.listImportedSkills()
                PlatformLogger.i("SkillImportVM", "Fetched ${skills.size} imported skills")
                ImportedSkillsState.Loaded(skills)
            } catch (e: Exception) {
                if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                PlatformLogger.e("SkillImportVM", "Failed to fetch imported skills: ${errorForLog(e)}")
                ImportedSkillsState.Failed(ReadFailure.of(e).let { if (it is ReadFailure.Failed) it.copy(detail = null) else it }) // its English is for the log
            }
        }
    }

    fun openImportDialog() {
        closeImportDialog()
        _skillMdContent.value = ""
        _sourceUrl.value = ""
        _showImportDialog.value = true
    }

    fun closeImportDialog() {
        _showImportDialog.value = false
        dropScan()
        _importResult.value = null
        _imported.value = null
    }

    fun updateSkillMdContent(content: String) {
        if (content == _skillMdContent.value) return
        _skillMdContent.value = content
        dropScan()
    }

    fun updateSourceUrl(url: String) {
        if (url == _sourceUrl.value) return
        _sourceUrl.value = url
        dropScan()
    }

    /** What was scanned is not what the fields hold any more: its answer goes, and so does one still on its way. */
    private fun dropScan() {
        scanJob?.cancel()
        _scan.value = SkillScan.Idle
    }

    fun previewSkill() {
        val text = _skillMdContent.value
        val address = _sourceUrl.value
        if (text.isBlank() || _scan.value == SkillScan.Pending) return

        _importResult.value = null
        _scan.value = SkillScan.Pending
        scanJob = viewModelScope.launch {
            _scan.value = try {
                val preview = apiClient.previewSkillImport(text, address.ifBlank { null })
                PlatformLogger.i("SkillImportVM", "Preview: v${preview.version}")
                SkillScan.Answered(preview, text, address)
            } catch (e: Exception) {
                val failure = scanFailure(e)
                PlatformLogger.w("SkillImportVM", "Preview: ${failure.stateWord()}")
                SkillScan.Failed(failure)
            }
        }
    }

    /**
     * Sends the text and the address that were scanned, and only when the scan cleared them. The agent refuses the
     * rest at POST /import-skill too; this keeps the button from promising what the agent will refuse (CSD-015).
     */
    fun importSkill() {
        val scanned = _scan.value as? SkillScan.Answered ?: return
        if (!scanned.preview.importAllowed() || _importing.value) return

        _importing.value = true
        _importResult.value = null
        viewModelScope.launch {
            var made: SkillImportResult? = null
            var said: AssistantSaid? = null
            try {
                made = apiClient.importSkill(scanned.text, scanned.address.ifBlank { null }, autoLoad = true)
                if (!made.success) throw RuntimeActionDeclined(made.message)
            } catch (e: Exception) {
                if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                said = AssistantSaid.of(e)
            } finally {
                _importing.value = false
            }
            PlatformLogger.i("SkillImportVM", "Import: ${said?.let { it::class.simpleName } ?: "done, loaded=${made?.autoLoaded}"}")
            // The door it was sent from may be closed by now, or open for another skill: then the list alone tells.
            val sameDoor = _scan.value === scanned
            if (sameDoor && said != null) _importResult.value = said
            if (sameDoor && said == null) {
                _imported.value = made
                dropScan()
            }
            if (!sameDoor || said !is AssistantSaid.Declined) fetchImportedSkills()
        }
    }

    /** Ask to remove [skill]: opens the ConfirmSheet; nothing is sent yet. */
    fun requestRemoval(skill: ImportedSkillData) {
        _removeResult.value = null
        _pendingRemoval.value = skill
    }

    fun cancelRemoval() {
        _pendingRemoval.value = null
    }

    /** The removals that are out, by module: none is sent twice. */
    private val removing = mutableSetOf<String>()

    /** The person confirmed: `DELETE /v1/system/adapters/imported-skills/{module}`. Whatever it came to, the list is read again. */
    fun confirmRemoval() {
        val skill = _pendingRemoval.value ?: return
        _pendingRemoval.value = null
        _removeResult.value = null
        if (!removing.add(skill.moduleName)) return // the one that is out tells what came of it
        viewModelScope.launch {
            try {
                apiClient.deleteImportedSkill(skill.moduleName)
                // Asked about again meanwhile: it is gone, so there is nothing left to ask.
                if (_pendingRemoval.value?.moduleName == skill.moduleName) _pendingRemoval.value = null
            } catch (e: Exception) {
                if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                _removeResult.value = AssistantSaid.of(e)
            } finally {
                removing -= skill.moduleName
            }
            fetchImportedSkills()
        }
    }
}
