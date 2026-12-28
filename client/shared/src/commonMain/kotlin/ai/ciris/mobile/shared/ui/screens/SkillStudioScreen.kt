package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.bundleHas
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.models.*
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.*
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.viewmodels.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The file the Studio writes: a name, the same in every language. */
private const val SKILL_FILE_NAME = "SKILL.md"

/**
 * Skill Studio - Visual editor for OpenClaw SKILL.md files.
 *
 * Features:
 * - Card-based editing with progressive disclosure
 * - Tool and parameter management
 * - Environment variable configuration
 * - Real-time SKILL.md preview
 * - Security scanning before import
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillStudioScreen(
    state: SkillStudioScreenState,
    dialogState: SkillStudioDialogState,
    onNavigateBack: () -> Unit,
    onCreateNew: () -> Unit,
    onShowPreview: () -> Unit,
    onBackToEditing: () -> Unit,
    onImport: () -> Unit,
    onValidateAndImport: () -> Unit,
    // Metadata
    onUpdateName: (String) -> Unit,
    onUpdateDescription: (String) -> Unit,
    onUpdateVersion: (String) -> Unit,
    onUpdateCategory: (SkillCategory) -> Unit,
    onUpdateInstructions: (String) -> Unit,
    onShowAddTagDialog: () -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    // Tools
    onShowAddToolDialog: () -> Unit,
    onShowEditToolDialog: (Int) -> Unit,
    onSaveTool: (ToolDefinition) -> Unit,
    onDeleteTool: (Int) -> Unit,
    // Parameters
    onShowAddParameterDialog: (ToolDefinition) -> Unit,
    onSaveParameter: (ToolParameter) -> Unit,
    onDeleteParameter: (Int, Int) -> Unit,
    // Env Vars
    onShowAddEnvVarDialog: () -> Unit,
    onShowEditEnvVarDialog: (Int) -> Unit,
    onSaveEnvVar: (EnvVarRequirement) -> Unit,
    onDeleteEnvVar: (Int) -> Unit,
    // Binaries
    onAddBinary: (String) -> Unit,
    onRemoveBinary: (String) -> Unit,
    // Card expansion
    onToggleCard: (String) -> Unit,
    // Dialog
    onDismissDialog: () -> Unit,
    // Preview tabs
    onSetPreviewTab: (PreviewTab) -> Unit,
    modifier: Modifier = Modifier,
    // CSD-015: what the agent already carries + the paste door, above the editor.
    heldSkills: @Composable () -> Unit = {},
) {
    // Handle dialogs
    when (dialogState) {
        is SkillStudioDialogState.EditTool -> {
            ToolEditDialog(
                tool = dialogState.tool,
                isNew = dialogState.isNew,
                index = dialogState.index,
                onSave = onSaveTool,
                onDismiss = onDismissDialog,
                onAddParameter = onShowAddParameterDialog
            )
        }
        is SkillStudioDialogState.EditParameter -> {
            ParameterEditDialog(
                parameter = dialogState.parameter,
                onSave = onSaveParameter,
                onDismiss = onDismissDialog
            )
        }
        is SkillStudioDialogState.EditEnvVar -> {
            EnvVarEditDialog(
                envVar = dialogState.envVar,
                isNew = dialogState.isNew,
                onSave = onSaveEnvVar,
                onDismiss = onDismissDialog
            )
        }
        is SkillStudioDialogState.AddTag -> {
            AddTagDialog(
                currentTags = dialogState.currentTags,
                onAdd = onAddTag,
                onDismiss = onDismissDialog
            )
        }
        SkillStudioDialogState.None -> { /* No dialog */ }
    }

    // Main content based on state
    when (state) {
        is SkillStudioScreenState.Editing -> {
            EditingScreen(
                state = state,
                onNavigateBack = onNavigateBack,
                onShowPreview = onShowPreview,
                onUpdateName = onUpdateName,
                onUpdateDescription = onUpdateDescription,
                onUpdateVersion = onUpdateVersion,
                onUpdateCategory = onUpdateCategory,
                onUpdateInstructions = onUpdateInstructions,
                onShowAddTagDialog = onShowAddTagDialog,
                onRemoveTag = onRemoveTag,
                onShowAddToolDialog = onShowAddToolDialog,
                onShowEditToolDialog = onShowEditToolDialog,
                onDeleteTool = onDeleteTool,
                onShowAddEnvVarDialog = onShowAddEnvVarDialog,
                onShowEditEnvVarDialog = onShowEditEnvVarDialog,
                onDeleteEnvVar = onDeleteEnvVar,
                onAddBinary = onAddBinary,
                onRemoveBinary = onRemoveBinary,
                onToggleCard = onToggleCard,
                heldSkills = heldSkills
            )
        }

        is SkillStudioScreenState.Preview -> {
            PreviewScreen(
                state = state,
                onBack = onBackToEditing,
                onImport = onValidateAndImport,
                onSetTab = onSetPreviewTab
            )
        }

        is SkillStudioScreenState.Checking -> {
            LoadingScreen(
                message = localizedString("mobile.skill_security_scanning"),
                tag = "skill_loading",
                modifier = Modifier.testable("state_skills_report", "loading")
            )
        }

        is SkillStudioScreenState.CheckFailed -> {
            CheckFailedScreen(
                failure = state.failure,
                onBack = onBackToEditing
            )
        }

        is SkillStudioScreenState.SecurityReview -> {
            SecurityReviewScreen(
                state = state,
                onBack = onBackToEditing,
                onConfirmImport = onImport
            )
        }

        is SkillStudioScreenState.Importing -> {
            LoadingScreen(message = localizedString("mobile.skill_building"))
        }

        is SkillStudioScreenState.ImportSuccess -> {
            ImportSuccessScreen(
                moduleName = state.moduleName,
                toolsCreated = state.toolsCreated,
                autoLoaded = state.autoLoaded,
                onDone = onNavigateBack
            )
        }

        is SkillStudioScreenState.ImportNotDone -> {
            NotDoneScreen(onBack = onBackToEditing) {
                when (val said = state.said) {
                    is AssistantSaid.Declined ->
                        SkillSaidLine(skillDeclinedText("mobile.skill_import_declined", said), tag = "txt_skills_studio_declined")
                    AssistantSaid.Unknown ->
                        SkillSaidLine(localizedString("mobile.skill_import_unknown"), tag = "txt_skills_studio_unknown")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditingScreen(
    state: SkillStudioScreenState.Editing,
    onNavigateBack: () -> Unit,
    onShowPreview: () -> Unit,
    onUpdateName: (String) -> Unit,
    onUpdateDescription: (String) -> Unit,
    onUpdateVersion: (String) -> Unit,
    onUpdateCategory: (SkillCategory) -> Unit,
    onUpdateInstructions: (String) -> Unit,
    onShowAddTagDialog: () -> Unit,
    onRemoveTag: (String) -> Unit,
    onShowAddToolDialog: () -> Unit,
    onShowEditToolDialog: (Int) -> Unit,
    onDeleteTool: (Int) -> Unit,
    onShowAddEnvVarDialog: () -> Unit,
    onShowEditEnvVarDialog: (Int) -> Unit,
    onDeleteEnvVar: (Int) -> Unit,
    onAddBinary: (String) -> Unit,
    onRemoveBinary: (String) -> Unit,
    onToggleCard: (String) -> Unit,
    heldSkills: @Composable () -> Unit = {}
) {
    Scaffold(
        modifier = Modifier.testable("skill_editing"),
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.skill_studio")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_skill_back") { onNavigateBack() }
                        ) {
                            Icon(CIRISIcons.arrowBack, contentDescription = localizedString("mobile.common_back"))
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    IconButton(
                        onClick = onShowPreview,
                        modifier = Modifier.testableClickable("btn_skill_preview") { onShowPreview() }
                    ) {
                        Icon(CIRISMaterialIcons.Filled.Visibility, contentDescription = localizedString("mobile.skill_preview"))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onShowAddToolDialog,
                modifier = Modifier.testableWithHandler("fab_add_tool") { onShowAddToolDialog() }
            ) {
                Icon(CIRISIcons.add, contentDescription = localizedString("mobile.skill_tool_add"))
            }
        }
    ) { paddingValues ->
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "editing_list"),
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // What this agent already carries, and the paste door (CSD-015)
            item {
                heldSkills()
            }

            // What the draft still needs before its preview
            if (state.problems.isNotEmpty()) {
                item {
                    DraftProblemsCard(problems = state.problems)
                }
            }

            // Metadata Card
            item {
                MetadataCard(
                    draft = state.draft,
                    isExpanded = "metadata" in state.expandedCards,
                    onToggle = { onToggleCard("metadata") },
                    onUpdateName = onUpdateName,
                    onUpdateDescription = onUpdateDescription,
                    onUpdateVersion = onUpdateVersion,
                    onUpdateCategory = onUpdateCategory,
                    onShowAddTagDialog = onShowAddTagDialog,
                    onRemoveTag = onRemoveTag
                )
            }

            // Tools Card
            item {
                ToolsCard(
                    tools = state.draft.tools,
                    isExpanded = "tools" in state.expandedCards,
                    onToggle = { onToggleCard("tools") },
                    onAddTool = onShowAddToolDialog,
                    onEditTool = onShowEditToolDialog,
                    onDeleteTool = onDeleteTool
                )
            }

            // Environment Variables Card
            item {
                EnvVarsCard(
                    envVars = state.draft.environmentVariables,
                    isExpanded = "env_vars" in state.expandedCards,
                    onToggle = { onToggleCard("env_vars") },
                    onAddEnvVar = onShowAddEnvVarDialog,
                    onEditEnvVar = onShowEditEnvVarDialog,
                    onDeleteEnvVar = onDeleteEnvVar
                )
            }

            // Required Binaries Card
            item {
                BinariesCard(
                    binaries = state.draft.requiredBinaries,
                    isExpanded = "binaries" in state.expandedCards,
                    onToggle = { onToggleCard("binaries") },
                    onAddBinary = onAddBinary,
                    onRemoveBinary = onRemoveBinary
                )
            }

            // Instructions Card
            item {
                InstructionsCard(
                    instructions = state.draft.instructions,
                    isExpanded = "instructions" in state.expandedCards,
                    onToggle = { onToggleCard("instructions") },
                    onUpdateInstructions = onUpdateInstructions
                )
            }

            // Bottom spacing for FAB
            item {
                Spacer(modifier = Modifier.height(72.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreviewScreen(
    state: SkillStudioScreenState.Preview,
    onBack: () -> Unit,
    onImport: () -> Unit,
    onSetTab: (PreviewTab) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(state.markdown) { mutableStateOf(false) }
    val copy = {
        clipboard.setText(AnnotatedString(state.markdown))
        copied = true
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.skill_preview")) },
                flowNavigationIcon = {
                    // NOT compact-guarded: this is INTERNAL navigation (Preview →
                    // Editor via onBack), not the screen's top-level back. The
                    // global overlay only knows the screen's parent (Adapters),
                    // so it can't replace this — it must always render.
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testableClickable("btn_preview_back") { onBack() }
                    ) {
                        Icon(CIRISIcons.arrowBack, contentDescription = localizedString("mobile.common_back"))
                    }
                },
                actions = {
                    val copyLabel = localizedString(if (copied) "mobile.contact_code_copied" else "mobile.common_copy")
                    IconButton(
                        onClick = copy,
                        modifier = Modifier.testableWithHandler("btn_copy_md") { copy() }
                    ) {
                        Icon(if (copied) CIRISIcons.check else CIRISMaterialIcons.Filled.ContentCopy, contentDescription = copyLabel)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        bottomBar = {
            Surface(
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onImport,
                        modifier = Modifier.testableWithHandler("btn_import_now") { onImport() }
                    ) {
                        Icon(CIRISMaterialIcons.Filled.CIRISSearch, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(localizedString("mobile.skill_validate"))
                    }
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Tabs
            TabRow(
                selectedTabIndex = if (state.activeTab == PreviewTab.SKILL_MD) 0 else 1
            ) {
                Tab(
                    selected = state.activeTab == PreviewTab.SKILL_MD,
                    onClick = { onSetTab(PreviewTab.SKILL_MD) },
                    modifier = Modifier.testableWithHandler("tab_skill_md") { onSetTab(PreviewTab.SKILL_MD) }
                ) {
                    Text(SKILL_FILE_NAME, modifier = Modifier.padding(16.dp))
                }
                Tab(
                    selected = state.activeTab == PreviewTab.SECURITY,
                    onClick = { onSetTab(PreviewTab.SECURITY) },
                    modifier = Modifier.testableWithHandler("tab_security") { onSetTab(PreviewTab.SECURITY) }
                ) {
                    Text(localizedString("mobile.skill_security_title"), modifier = Modifier.padding(16.dp))
                }
            }

            // Content
            when (state.activeTab) {
                PreviewTab.SKILL_MD -> {
                    SkillMdPreview(markdown = state.markdown)
                }
                PreviewTab.SECURITY -> {
                    SecurityPreviewPlaceholder()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SecurityReviewScreen(
    state: SkillStudioScreenState.SecurityReview,
    onBack: () -> Unit,
    onConfirmImport: () -> Unit
) {
    val report = state.report

    Scaffold(
        modifier = Modifier.testable("state_skills_report", "populated"),
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.skill_security_title")) },
                flowNavigationIcon = {
                    // NOT compact-guarded: INTERNAL navigation (Security → Editor
                    // via onBack), not the screen's top-level back. Must always
                    // render — the global overlay only knows the parent (Adapters).
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testableClickable("btn_security_back") { onBack() }
                    ) {
                        Icon(CIRISIcons.arrowBack, contentDescription = localizedString("mobile.common_back"))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.testableWithHandler("btn_cancel_import") { onBack() }
                    ) {
                        Text(localizedString("mobile.common_cancel"))
                    }
                    Button(
                        onClick = onConfirmImport,
                        enabled = report.safeToImport,
                        modifier = Modifier.testableWithHandler("btn_confirm_import", enabled = report.safeToImport) { onConfirmImport() }
                    ) {
                        Text(localizedString(if (report.safeToImport) "mobile.skill_import" else "mobile.skill_import_blocked"))
                    }
                }
            }
        }
    ) { paddingValues ->
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "security_review_list"),
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Summary Card
            item {
                SecuritySummaryCard(report = report)
            }

            // What it names as wrong with the draft, in its own words: a draft it can't read has no finding, only this
            itemsIndexed(state.errors) { n, error ->
                SkillSaidLine(error, tag = "row_skills_check_error.$n")
            }

            // Findings
            items(report.findings) { finding ->
                SecurityFindingCard(finding = finding)
            }

            // What Import sends (CSD/5 L12): the file that was checked
            item {
                SkillFileCard(state.markdown, tag = "txt_skills_checked_text")
            }
        }
    }
}

@Composable
private fun LoadingScreen(message: String, tag: String? = null, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().then(if (tag != null) Modifier.testable(tag) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(message)
        }
    }
}

/** The check gave no report: its block says why. */
@Composable
private fun CheckFailedScreen(failure: ReadFailure, onBack: () -> Unit) {
    NotDoneScreen(onBack = onBack, modifier = Modifier.testable("state_skills_report", failure.stateWord())) {
        when (failure) {
            is ReadFailure.Failed -> SkillScanFailed(failure, tag = "skill_error")
            else -> ReadFailureBlock(failure, tagPrefix = "state_skills_report_", refusedTag = "state_skills_report__refused", inline = true)
        }
    }
}

/** The check or the import of the draft came to nothing: [what] says so, and the draft is a step back. */
@Composable
private fun NotDoneScreen(onBack: () -> Unit, modifier: Modifier = Modifier, what: @Composable () -> Unit) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            what()
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onBack,
                modifier = Modifier.testableWithHandler("btn_skills_error_back") { onBack() }
            ) {
                Text(localizedString("mobile.common_back"))
            }
        }
    }
}

@Composable
private fun ImportSuccessScreen(
    moduleName: String,
    toolsCreated: List<String>,
    autoLoaded: Boolean,
    onDone: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            if (autoLoaded) {
                Icon(
                    CIRISIcons.checkCircle,
                    contentDescription = null,
                    tint = SemanticColors.Default.success,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(Modifier.height(16.dp))
                SkillMadeLine(loaded = true, tag = "txt_skills_studio_loaded")
            } else {
                SkillMadeLine(loaded = false, tag = "txt_skills_studio_not_loaded")
            }
            Spacer(Modifier.height(16.dp))
            SimpleField(localizedString("mobile.skill_remove_fact_skill"), moduleName)
            if (toolsCreated.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                SimpleField(localizedString("mobile.skill_card_tools"), toolsCreated.joinToString(", "))
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onDone,
                modifier = Modifier.testableWithHandler("btn_import_done") { onDone() }
            ) {
                Text(localizedString("mobile.common_done"))
            }
        }
    }
}

@Composable
private fun DraftProblemsCard(problems: List<DraftProblem>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    CIRISIcons.warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    localizedString("mobile.skill_draft_finish"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Spacer(Modifier.height(8.dp))
            problems.forEach { problem ->
                Text(
                    text = "- ${localizedString(problem.textKey, problem.params)}",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun SkillMdPreview(markdown: String) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "skill_md_preview_list"),
            modifier = Modifier.padding(16.dp)
        ) {
            item {
                Text(
                    text = markdown,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun SecurityPreviewPlaceholder() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(localizedString("mobile.skill_check_before_import"))
    }
}

@Composable
internal fun SecuritySummaryCard(report: SecurityReport) {
    val verdict = verdictKey(report)
    val backgroundColor = if (report.safeToImport) {
        SemanticColors.Default.success.copy(alpha = 0.1f)
    } else {
        MaterialTheme.colorScheme.errorContainer
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = backgroundColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (report.safeToImport) CIRISIcons.checkCircle else CIRISIcons.warning,
                    contentDescription = null,
                    tint = if (report.safeToImport) SemanticColors.Default.success else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = localizedString(verdict),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            if (report.findings.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    localizedString("mobile.skill_security_findings", "count", report.findings.size.toString()),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            // Nothing was counted in a text that wasn't scanned: four zeros would be a reading nobody took.
            if (verdict != "mobile.skill_scan_failed") {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    SeverityCount(severityText("critical"), report.criticalCount, MaterialTheme.colorScheme.error)
                    SeverityCount(severityText("high"), report.highCount, SemanticColors.Default.warning)
                    SeverityCount(severityText("medium"), report.mediumCount, SemanticColors.Default.info)
                    SeverityCount(severityText("low"), report.lowCount, MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

/**
 * What the scan came to, in the bundle's words. The AI assistant's own `summary` says the same in English. A report that
 * clears nothing and names nothing is what it answers for a text it can't read: no scan was made.
 */
internal fun verdictKey(report: SecurityReport): String = when {
    report.safeToImport && report.findings.isEmpty() -> "mobile.skill_security_safe"
    report.safeToImport -> "mobile.skill_security_caution"
    report.criticalCount > 0 -> "mobile.skill_security_danger"
    report.findings.isEmpty() -> "mobile.skill_scan_failed"
    else -> "mobile.skill_security_blocked"
}

/** The scanner's word for how bad something is, in the bundle's words; one it doesn't know stays as it came. */
@Composable
private fun severityText(severity: String): String =
    "mobile.skill_severity_${severity.lowercase()}".let { if (bundleHas(it)) localizedString(it) else severity }

@Composable
internal fun SeverityCount(label: String, count: Int, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun SecurityFindingCard(finding: SecurityFinding) {
    val (icon, color) = when (finding.severity.lowercase()) {
        "critical" -> CIRISMaterialIcons.Filled.Error to MaterialTheme.colorScheme.error
        "high" -> CIRISIcons.warning to SemanticColors.Default.warning
        "medium" -> CIRISIcons.info to SemanticColors.Default.info
        else -> CIRISIcons.info to MaterialTheme.colorScheme.outline
    }

    // The kind of trick has a sentence in the bundle; the scanner's own title, in English, then says which one of it.
    val kind = "mobile.skill_finding_${finding.category.lowercase()}".takeIf { bundleHas(it) }?.let { localizedString(it) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = color)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${severityText(finding.severity)}: ${kind ?: finding.title}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))
            if (kind != null) Text(finding.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(finding.description, style = MaterialTheme.typography.bodyMedium)
            finding.evidence?.let { evidence ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${localizedString("mobile.skill_security_evidence")} $evidence",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (finding.recommendation.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${localizedString("mobile.skill_security_recommendation")} ${finding.recommendation}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
