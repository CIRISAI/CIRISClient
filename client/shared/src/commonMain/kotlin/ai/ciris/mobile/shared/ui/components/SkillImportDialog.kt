package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.ImportedSkillData
import ai.ciris.mobile.shared.models.SkillImportResult
import ai.ciris.mobile.shared.models.importAllowed
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.ReadFailureBlock
import ai.ciris.mobile.shared.ui.screens.SecurityFindingCard
import ai.ciris.mobile.shared.ui.screens.SecuritySummaryCard
import ai.ciris.mobile.shared.ui.screens.SkillSaidLine
import ai.ciris.mobile.shared.ui.screens.SkillScanFailed
import ai.ciris.mobile.shared.ui.screens.skillDeclinedText
import ai.ciris.mobile.shared.ui.shell.GrowingTopBar
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.rememberInputSinks
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.viewmodels.AssistantSaid
import ai.ciris.mobile.shared.viewmodels.SkillScan
import ai.ciris.mobile.shared.viewmodels.stateWord
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.components.emojiToIconOrDefault
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.ciris.mobile.shared.platform.testableVerticalScroll

// ============================================================================
// Skill Workshop Dialog - HyperCard-style card editor
// Simple first, complex underneath. Every field has plain English.
// ============================================================================

/**
 * The Skill Workshop: create or import skills through a card-based editor.
 *
 * Design philosophy (HyperCard meets the polyglot accord):
 * - Simple mode: plain English labels, one thing at a time
 * - Advanced mode: shows all fields, parameters, guidance
 * - JSON mode: raw schema editing for power users
 *
 * "Keep the song singable for every voice not yet heard."
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillImportDialog(
    skillMdContent: String,
    sourceUrl: String,
    scan: SkillScan,
    importing: Boolean,
    importResult: AssistantSaid?,
    imported: SkillImportResult?,
    onContentChanged: (String) -> Unit,
    onSourceUrlChanged: (String) -> Unit,
    onPreview: () -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Observe text input requests for test automation
    val textInputRequest by TestAutomation.textInputRequests.collectAsState()

    // The tags the dispatch below handles. Registration lives HERE, on the
    // line after the collector, so it cannot be forgotten separately —
    // check_ui_drivable.py fails the build if a dispatched tag is missing.
    rememberInputSinks("input_skill_md", "input_skill_source_url")
    // Handle incoming text input requests
    LaunchedEffect(textInputRequest) {
        textInputRequest?.let { request ->
            when (request.testTag) {
                "input_skill_md" -> {
                    if (request.clearFirst) {
                        onContentChanged(request.text)
                    } else {
                        onContentChanged(skillMdContent + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                "input_skill_source_url" -> {
                    if (request.clearFirst) {
                        onSourceUrlChanged(request.text)
                    } else {
                        onSourceUrlChanged(sourceUrl + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Scaffold(
                topBar = {
                    GrowingTopBar(
                        title = {
                            Text(
                                when {
                                    imported?.autoLoaded == true -> localizedString("mobile.skill_build_success")
                                    imported == null && scan is SkillScan.Answered -> localizedString("mobile.skill_import_review")
                                    else -> localizedString("mobile.skill_import")
                                }
                            )
                        },
                        navigationIcon = {
                            if (imported != null || scan is SkillScan.Answered) {
                                IconButton(onClick = onDismiss) {
                                    Icon(CIRISIcons.arrowBack, localizedString("mobile.common_back"))
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testableClickable("btn_skill_import_close") { onDismiss() }
                            ) {
                                Icon(CIRISIcons.close, localizedString("mobile.common_close"))
                            }
                        }
                    )
                }
            ) { paddingValues ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                        .padding(16.dp)
                        .testableVerticalScroll()
                        // The scan's state, while the door is open for one; the result is not a state of it (CSD-015).
                        .then(
                            if (imported != null) Modifier
                            else Modifier.testable("state_skills_scan_state", scan.stateWord())
                        ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (imported != null) {
                        ResultContent(
                            result = imported,
                            onDismiss = onDismiss
                        )
                    } else if (scan is SkillScan.Answered) {
                        PreviewAsCards(
                            scanned = scan,
                            importing = importing,
                            importResult = importResult,
                            onImport = onImport,
                            onDismiss = onDismiss
                        )
                    } else {
                        PasteContent(
                            content = skillMdContent,
                            sourceUrl = sourceUrl,
                            scan = scan,
                            importResult = importResult,
                            onContentChanged = onContentChanged,
                            onSourceUrlChanged = onSourceUrlChanged,
                            onPreview = onPreview
                        )
                    }
                }
            }
        }
    }
}

/** What the door's last import came to when it was not done, above the button it can be asked for again with. */
@Composable
private fun ImportResultLine(importResult: AssistantSaid?) {
    when (importResult) {
        is AssistantSaid.Declined ->
            SkillSaidLine(skillDeclinedText("mobile.skill_import_declined", importResult), tag = "txt_skills_import_declined")
        AssistantSaid.Unknown -> SkillSaidLine(localizedString("mobile.skill_import_unknown"), tag = "txt_skills_import_unknown")
        null -> Unit
    }
}

// ============================================================================
// Phase 1: Paste - Simple import flow
// ============================================================================

@Composable
private fun PasteContent(
    content: String,
    sourceUrl: String,
    scan: SkillScan,
    importResult: AssistantSaid?,
    onContentChanged: (String) -> Unit,
    onSourceUrlChanged: (String) -> Unit,
    onPreview: () -> Unit
) {
    // Friendly intro
    Text(
        text = localizedString("mobile.skill_import_paste_hint"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    // Warning card
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        )
    ) {
        Text(
            text = localizedString("mobile.skill_import_warning_untrusted"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(12.dp)
        )
    }

    // SKILL.md content input
    OutlinedTextField(
        value = content,
        onValueChange = onContentChanged,
        label = { Text(localizedString("mobile.skill_import_paste")) },
        placeholder = {
            Text(
                "---\nname: my-skill\ndescription: …\n---\n\n…",
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall
            )
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 200.dp, max = 400.dp)
            .testable("input_skill_md"),
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        minLines = 8
    )

    // Optional source URL - collapsible for simplicity
    var showSource by remember { mutableStateOf(sourceUrl.isNotBlank()) }

    if (!showSource) {
        TextButton(
            onClick = { showSource = true },
            modifier = Modifier.testableClickable("btn_show_source_url") { showSource = true }
        ) {
            Text(localizedString("mobile.skill_import_source"))
        }
    }

    AnimatedVisibility(visible = showSource) {
        OutlinedTextField(
            value = sourceUrl,
            onValueChange = onSourceUrlChanged,
            label = { Text(localizedString("mobile.skill_import_source")) },
            placeholder = { Text(localizedString("mobile.skill_import_source_hint")) },
            modifier = Modifier
                .fillMaxWidth()
                .testable("input_skill_source_url"),
            singleLine = true
        )
    }

    // Why there is no review: the scan was refused, broke, got no answer, or this device has no AI assistant to scan
    when (val failure = (scan as? SkillScan.Failed)?.failure) {
        null -> Unit
        is ReadFailure.Failed -> SkillScanFailed(failure, tag = "state_skills_scan_state__error")
        else -> ReadFailureBlock(
            failure,
            tagPrefix = "state_skills_scan_state_",
            refusedTag = "state_skills_scan_state__refused",
            inline = true
        )
    }
    ImportResultLine(importResult)

    // Analyze button
    val scanning = scan == SkillScan.Pending
    Button(
        onClick = onPreview,
        enabled = content.isNotBlank() && !scanning,
        modifier = Modifier
            .fillMaxWidth()
            .testableClickable("btn_skill_analyze", enabled = content.isNotBlank() && !scanning) { onPreview() }
    ) {
        if (scanning) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Spacer(Modifier.width(8.dp))
            Text(localizedString("mobile.skill_import_analyzing"))
        } else {
            Text(localizedString("mobile.skill_import_analyze"))
        }
    }
}

// ============================================================================
// Phase 2: Preview as Cards - Show what we found, simple first
// ============================================================================

@Composable
private fun PreviewAsCards(
    scanned: SkillScan.Answered,
    importing: Boolean,
    importResult: AssistantSaid?,
    onImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val preview = scanned.preview

    // Review hint
    Text(
        text = localizedString("mobile.skill_import_review_hint"),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    // Card 1: Identity (always visible)
    WorkshopCard(
        title = localizedString("mobile.skill_card_identity"),
        hint = localizedString("mobile.skill_card_identity_hint"),
        emoji = "\u2756",  // ❖ identity
        initiallyExpanded = true
    ) {
        SimpleField(localizedString("mobile.skill_field_name"), preview.name)
        SimpleField(localizedString("mobile.skill_field_desc"), preview.description)
        SimpleField(localizedString("mobile.skill_field_version"), "v${preview.version}")
        SimpleField(localizedString("mobile.adapter_remove_fact_adapter"), preview.moduleName)
    }

    // Card 2: Tools (always visible)
    WorkshopCard(
        title = localizedString("mobile.skill_card_tools"),
        hint = localizedString("mobile.skill_card_tools_hint"),
        emoji = "\u2692",  // ⚒ tools
        initiallyExpanded = true
    ) {
        if (preview.tools.isNotEmpty()) {
            preview.tools.forEach { tool ->
                SuggestionChip(
                    onClick = {},
                    label = { Text(tool, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        } else {
            Text(
                localizedString("mobile.tool_disclosure_no_tools"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    // Card 3: Requirements (collapsed by default - only if present)
    if (preview.requiredEnvVars.isNotEmpty() || preview.requiredBinaries.isNotEmpty()) {
        WorkshopCard(
            title = localizedString("mobile.skill_card_requires"),
            hint = localizedString("mobile.skill_card_requires_hint"),
            emoji = "\u25A0",  // ■ requirements
            initiallyExpanded = false
        ) {
            if (preview.requiredEnvVars.isNotEmpty()) {
                Text(
                    localizedString("mobile.skill_req_env"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                preview.requiredEnvVars.forEach { env ->
                    Text(
                        text = env,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
            if (preview.requiredBinaries.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    localizedString("mobile.skill_req_bins"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                preview.requiredBinaries.forEach { bin ->
                    Text(
                        text = bin,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }

    // The scan (CSD-015). It runs on the agent (`SkillSecurityScanner`), not
    // on a verifier, and no attester is shown because none exists yet
    // (CIRISAgent#1203). A preview with no report is NOT a clear report:
    // it renders as an error and Import stays blocked.
    val security = preview.security
    if (security == null) {
        StateBlock(
            ListState.Error(
                title = localizedString("mobile.skill_scan_missing"),
                body = localizedString("mobile.skill_scan_missing_body"),
            ),
            tag = "skill_scan_missing",
            inline = true,
        )
    } else {
        Box(Modifier.testable("skill_security_verdict", if (security.safeToImport) "safe" else "blocked")) {
            SecuritySummaryCard(report = security)
        }
        security.findings.forEachIndexed { i, finding ->
            Box(Modifier.testable("skill_security_finding_$i", finding.title)) {
                SecurityFindingCard(finding = finding)
            }
        }
    }

    // Card 4: what Import sends (CSD/5 L12): the whole text that was scanned, and the address the person gave
    SkillFileCard(scanned.text, tag = "txt_skills_sent_text", address = scanned.address)

    ImportResultLine(importResult)

    Spacer(Modifier.height(8.dp))

    // Action buttons
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onDismiss,
            modifier = Modifier.weight(1f).testableWithHandler("btn_skills_edit_first") { onDismiss() }
        ) {
            Text(localizedString("mobile.skill_import_edit_first"))
        }
        val allowed = preview.importAllowed()
        Button(
            onClick = onImport,
            enabled = !importing && allowed,
            modifier = Modifier
                .weight(1f)
                .testableClickable("btn_skill_import_confirm", enabled = !importing && allowed) { onImport() }
        ) {
            if (importing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.width(8.dp))
                Text(localizedString("mobile.skill_building"))
            } else if (!allowed) {
                Text(localizedString("mobile.skill_import_blocked"))
            } else {
                Text(localizedString("mobile.skill_import_approve"))
            }
        }
    }
}

/** The whole text of a skill as it is sent, and the [address] the person gave with it (CSD-015, both doors; CSD/5 L12). */
@Composable
internal fun SkillFileCard(text: String, tag: String, address: String = "") {
    WorkshopCard(
        title = localizedString("mobile.skill_whole_file"),
        hint = localizedString("mobile.skill_whole_file_hint"),
        emoji = "\u2261",  // ≡ the text
        initiallyExpanded = true
    ) {
        if (address.isNotBlank()) {
            Box(Modifier.testable("txt_skills_sent_address", address)) { SimpleField(localizedString("mobile.skill_found_at"), address) }
        }
        Card(
            modifier = Modifier.testable(tag, text),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}

// ============================================================================
// Phase 3: Result
// ============================================================================

@Composable
private fun ResultContent(
    result: SkillImportResult,
    onDismiss: () -> Unit
) {
    Spacer(Modifier.height(16.dp))

    if (result.autoLoaded) SkillMadeLine(loaded = true, tag = "txt_skills_door_loaded")
    else SkillMadeLine(loaded = false, tag = "txt_skills_door_not_loaded")

    if (result.toolsCreated.isNotEmpty()) {
        WorkshopCard(
            title = localizedString("mobile.skill_card_tools"),
            hint = localizedString("mobile.skill_card_tools_hint"),
            emoji = "\u2692",  // ⚒ tools
            initiallyExpanded = true
        ) {
            result.toolsCreated.forEach { tool ->
                SuggestionChip(
                    onClick = {},
                    label = { Text(tool) }
                )
            }
        }
    }

    Spacer(Modifier.height(24.dp))

    Button(
        onClick = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .testableClickable("btn_skill_import_done") { onDismiss() }
    ) {
        Text(localizedString("mobile.common_close"))
    }
}

/**
 * The AI assistant made the skill: whether it loaded it too, so that it can use it now, or not (CSD-015). Why it did not is
 * only in its English message, which is not drawn.
 */
@Composable
internal fun SkillMadeLine(loaded: Boolean, tag: String) {
    val title = localizedString("mobile.skill_import_success")
    val line = localizedString(if (loaded) "mobile.skill_build_success_hint" else "mobile.skill_not_loaded")
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (loaded) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.tertiaryContainer
        ),
        modifier = Modifier.fillMaxWidth().testable(tag, if (loaded) "$title\n$line" else line)
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            if (loaded) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

// ============================================================================
// Workshop Card - The core UI component (HyperCard inspired)
// Collapsible card with title, hint, emoji. Shows content on expand.
// ============================================================================

@Composable
fun WorkshopCard(
    title: String,
    hint: String,
    emoji: String,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header - always visible, clickable to expand/collapse
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("card_${title.lowercase().replace(" ", "_")}") {
                        expanded = !expanded
                    }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = emojiToIconOrDefault(emoji),
                    contentDescription = null,
                    modifier = Modifier.padding(end = 12.dp).size(24.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    CIRISIcons.arrowDown,
                    contentDescription = localizedString(if (expanded) "mobile.common_collapse" else "mobile.common_expand"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Content - animated expand/collapse
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    content = content
                )
            }
        }
    }
}

// ============================================================================
// Simple field - Label: Value display
// ============================================================================

@Composable
internal fun SimpleField(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(0.6f)
        )
    }
}

// ============================================================================
// Imported Skill Card - for the "My Skills" list
// ============================================================================

@Composable
fun ImportedSkillCard(
    skill: ImportedSkillData,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = skill.originalSkillName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = skill.description,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SuggestionChip(
                        onClick = {},
                        label = { Text("v${skill.version}", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.testableClickable("btn_delete_skill_${skill.moduleName}") { onDelete() }
            ) {
                Icon(
                    CIRISIcons.delete,
                    contentDescription = localizedString("mobile.skill_delete_title"),
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
