package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Audit trail viewer screen for system audit entries.
 * Based on CIRISGUI-Standalone/apps/agui/app/audit/page.tsx
 *
 * Features:
 * - System audit trail viewing
 * - Filtering by service, action, and outcome
 * - Expandable entry details with JSON context
 * - Security information (hash chain, signature)
 * - Color-coded severity and outcome badges
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditScreen(
    auditState: AuditScreenState,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onFilterChange: (AuditFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    var showFilters by remember { mutableStateOf(false) }
    // The open row goes with the answer it stood in.
    var expandedEntryId by remember(auditState.listed) { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_system_audit")) },
                actions = {
                    // Filter toggle
                    TextButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testableClickable("btn_audit_toggle_filters") { showFilters = !showFilters }
                    ) {
                        Text(localizedString(if (showFilters) "audit_hide_filters" else "graph_filters"))
                    }
                    RefreshAction("btn_audit_refresh", reading = auditState.isLoading || auditState.nextLoading, onRefresh = onRefresh)
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("state_audit_list", auditListState(auditState))
        ) {
            // A first page that failed, or that this node has no route for, is said
            // here, and nothing it would have listed is drawn (CSD-071).
            auditState.readFailure?.let { failure ->
                ReadFailureBlock(
                    failure = failure,
                    tagPrefix = "audit",
                    refusedTag = "state_audit_list__refused",
                    notOnThisNode = localizedString("mobile.audit_not_on_this_node"),
                    modifier = Modifier.padding(16.dp),
                )
            }

            // Stats bar — a count is a reading, so not without one.
            if (auditState.listed) {
                AuditStatsBar(
                    totalEntries = auditState.totalEntries.takeIf { auditState.hasMore },
                    displayedEntries = auditState.entries.size
                )
            }

            // Entries list
            LazyColumn(
                // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                state = rememberTestableLazyListState(name = "audit_list"),
                modifier = Modifier.fillMaxSize().testable("list_audit_entries")
                    .then(
                        if (auditListState(auditState) == "populated") {
                            Modifier.testable("state_audit_next_page", auditNextPageState(auditState))
                        } else {
                            Modifier
                        }
                    ),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // The filters are the list's first item, not a block above it: open
                // above a list that takes what is left, they left a phone's list no
                // height to scroll (the #427 pattern; check_scroll_reach.py).
                if (showFilters) {
                    item(key = "filters") {
                        AuditFiltersSection(
                            filter = auditState.filter,
                            onFilterChange = onFilterChange
                        )
                    }
                }
                if (auditState.isLoading) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp)
                                .testable("spinner_audit"),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (auditState.listed && auditState.entries.isEmpty()) {
                    // Only after an answer that listed nothing, and never "adjust the filters":
                    // that nothing happened is no doing of the reader's (CSD-071).
                    item {
                        val filtered = auditState.filter.severity != null || auditState.filter.outcome != null
                        val said = localizedString(if (filtered) "audit_no_entries" else "audit_nothing_yet")
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp)
                                .testable("audit_empty", said),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = said,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(auditState.entries, key = { it.id }) { entry ->
                        AuditEntryCard(
                            entry = entry,
                            isExpanded = expandedEntryId == entry.id,
                            onToggleExpand = {
                                expandedEntryId = if (expandedEntryId == entry.id) null else entry.id
                            }
                        )
                    }

                    // The next page has a block of its own under the rows, and takes none of them away.
                    if (auditState.nextLoading) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testable("state_audit_next_page__loading")
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                    auditState.nextFailure?.let { failure -> item { NextPageFailure(failure) } }

                    // Load more indicator
                    if (auditState.hasMore && !auditState.nextLoading) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testableClickable("btn_audit_load_more") { onLoadMore() }
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = localizedString("audit_load_more"),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The state the list is in, as CSD-071 names it. */
private fun auditListState(state: AuditScreenState): String = when {
    state.isLoading -> "loading"
    state.readFailure != null -> state.readFailure.stateWord()
    !state.listed -> "idle"
    state.entries.isNotEmpty() -> "populated"
    else -> "empty"
}

/** The state the next page is in, as CSD-071 names it. */
private fun auditNextPageState(state: AuditScreenState): String = when {
    state.nextLoading -> "loading"
    state.nextFailure != null -> state.nextFailure.stateWord()
    state.nextListed -> "populated"
    else -> "idle"
}

/** Why the next entries are not there. Not the shared block: "nothing here is a reading" is not so of the rows above. */
@Composable
private fun NextPageFailure(failure: ReadFailure) {
    val why = (failure as? ReadFailure.Refused)?.textKey ?: (failure as? ReadFailure.Failed)?.because
    // What the read threw stays in the log: the block has a sentence of its own.
    val block = failure.listState(
        notOnThisNode = localizedString("mobile.audit_not_on_this_node"),
        failedTitle = localizedString("audit_next_page_failed"),
        failedBody = null,
        said = why?.let { localizedString(it) }.orEmpty(),
    )
    when (failure) {
        is ReadFailure.NotOnThisNode -> StateBlock(block, tag = "state_audit_next_page__not_on_this_node")
        is ReadFailure.Refused -> StateBlock(block, tag = "state_audit_next_page__refused")
        is ReadFailure.Failed -> StateBlock(block, tag = "state_audit_next_page__error")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuditFiltersSection(
    filter: AuditFilter,
    onFilterChange: (AuditFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Severity filter
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = localizedString("filter_severity"),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.width(70.dp).align(Alignment.CenterVertically)
                )
                FilterChip(
                    selected = filter.severity == null,
                    onClick = { onFilterChange(filter.copy(severity = null)) },
                    label = { Text(localizedString("filter_all")) },
                    modifier = Modifier.testableClickable("btn_filter_severity_all") { onFilterChange(filter.copy(severity = null)) }
                )
                FilterChip(
                    selected = filter.severity == "info",
                    onClick = { onFilterChange(filter.copy(severity = "info")) },
                    label = { Text(localizedString("filter_info")) },
                    modifier = Modifier.testableClickable("btn_filter_severity_info") { onFilterChange(filter.copy(severity = "info")) }
                )
                FilterChip(
                    selected = filter.severity == "warning",
                    onClick = { onFilterChange(filter.copy(severity = "warning")) },
                    label = { Text(localizedString("filter_warn")) },
                    modifier = Modifier.testableClickable("btn_filter_severity_warning") { onFilterChange(filter.copy(severity = "warning")) }
                )
                FilterChip(
                    selected = filter.severity == "error",
                    onClick = { onFilterChange(filter.copy(severity = "error")) },
                    label = { Text(localizedString("filter_error")) },
                    modifier = Modifier.testableClickable("btn_filter_severity_error") { onFilterChange(filter.copy(severity = "error")) }
                )
            }

            // Outcome filter
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = localizedString("filter_outcome"),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.width(70.dp).align(Alignment.CenterVertically)
                )
                FilterChip(
                    selected = filter.outcome == null,
                    onClick = { onFilterChange(filter.copy(outcome = null)) },
                    label = { Text(localizedString("filter_all")) },
                    modifier = Modifier.testableClickable("btn_filter_outcome_all") { onFilterChange(filter.copy(outcome = null)) }
                )
                FilterChip(
                    selected = filter.outcome == "success",
                    onClick = { onFilterChange(filter.copy(outcome = "success")) },
                    label = { Text(localizedString("filter_success")) },
                    modifier = Modifier.testableClickable("btn_filter_outcome_success") { onFilterChange(filter.copy(outcome = "success")) }
                )
                FilterChip(
                    selected = filter.outcome == "failure",
                    onClick = { onFilterChange(filter.copy(outcome = "failure")) },
                    label = { Text(localizedString("filter_failure")) },
                    modifier = Modifier.testableClickable("btn_filter_outcome_failure") { onFilterChange(filter.copy(outcome = "failure")) }
                )
            }

            // Limit selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = localizedString("filter_limit"),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.width(70.dp)
                )
                listOf(50, 100, 200).forEach { limit ->
                    FilterChip(
                        selected = filter.limit == limit,
                        onClick = { onFilterChange(filter.copy(limit = limit)) },
                        label = { Text("$limit") },
                        modifier = Modifier.testableClickable("btn_filter_limit_$limit") { onFilterChange(filter.copy(limit = limit)) }
                    )
                }
            }

            // Clear filters button
            TextButton(
                onClick = { onFilterChange(AuditFilter()) },
                modifier = Modifier.align(Alignment.End).testableClickable("btn_filter_clear") { onFilterChange(AuditFilter()) }
            ) {
                Text(localizedString("filter_clear"))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuditStatsBar(
    /** Null when every entry is drawn. */
    totalEntries: Int?,
    displayedEntries: Int,
    modifier: Modifier = Modifier
) {
    // It wraps: side by side, the total was left what the first count did not take, a letter or two to a line.
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val showing = if (displayedEntries == 1) localizedString("mobile.audit_showing_one")
            else localizedString("audit_showing").replace("{count}", displayedEntries.toString())
        Text(
            text = showing,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp).testable("stat_audit_showing", showing)
        )
        if (totalEntries != null) {
            val total = localizedString("audit_total").replace("{count}", totalEntries.toString())
            Text(
                text = total,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("stat_audit_total", total)
            )
        }
    }
}

@Composable
internal fun AuditEntryCard(
    entry: AuditEntryData,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth().testable("row_audit_entry.${entry.id}"),
        colors = CardDefaults.cardColors(
            containerColor = getEntryBackgroundColor(entry.outcome, entry.action)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testableClickable("btn_audit_toggle.${entry.id}") { onToggleExpand() }
                .padding(12.dp)
        ) {
            // Header row: timestamp, action badge, outcome
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Timestamp, by this device's clock
                val at = messageTime(entry.timestamp)
                Text(
                    text = at,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testable("txt_audit_when.${entry.id}", at)
                )

                // Expand/collapse icon
                Icon(
                    imageVector = if (isExpanded) CIRISIcons.arrowUp else CIRISIcons.arrowDown,
                    contentDescription = if (isExpanded) localizedString("interact_close") else localizedString("setup_details_expand"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Action and actor row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Action badge
                Surface(
                    modifier = Modifier.testableResting("chip_audit_action.${entry.id}", entry.actionDisplay),
                    color = getActionBadgeColor(entry.action),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = entry.actionDisplay,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }

                // Actor
                Text(
                    text = entry.actor,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).testable("txt_audit_actor.${entry.id}", entry.actor),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Outcome badge
                val outcome = outcomeWord(entry.outcome)
                Surface(
                    modifier = Modifier.testableResting("chip_audit_entry_outcome.${entry.id}", outcome),
                    color = getOutcomeColor(entry.outcome),
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = outcome,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }

            // Summary line (ponder questions, tool results, etc.)
            entry.summary?.let { (labelKey, said) ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (labelKey == null) said else "${localizedString(labelKey)}: $said",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Expanded content
            if (isExpanded) {
                Spacer(modifier = Modifier.height(12.dp))
                Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                Spacer(modifier = Modifier.height(12.dp))

                // Ponder questions (full list)
                if (!entry.ponderQuestions.isNullOrEmpty()) {
                    Text(
                        text = localizedString("audit_questions"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    entry.ponderQuestions.forEachIndexed { index, question ->
                        Text(
                            text = "${index + 1}. $question",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Tool details
                if (!entry.toolName.isNullOrEmpty()) {
                    Text(
                        text = localizedString("audit_tool_execution"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    SecurityInfoRow(label = localizedString("interact_action_tool"), value = entry.toolName)
                    entry.toolParameters?.let { params ->
                        Text(
                            text = localizedString("audit_parameters"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = params,
                                modifier = Modifier.padding(8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp
                            )
                        }
                    }
                    entry.toolResult?.let { result ->
                        Text(
                            text = localizedString("audit_result"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        Text(
                            text = result,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 8.dp, top = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Security info, and the integrity this read found (CSD-071): the chain is shown with it or not at all.
                val integrityKey = auditIntegrityKey(entry.integrity)
                val hashChain = entry.hashChain?.takeIf { integrityKey != null }
                if (hashChain != null || entry.signature != null || !entry.storageSources.isNullOrEmpty() || integrityKey != null) {
                    Text(
                        text = localizedString("audit_security"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    hashChain?.let { hash ->
                        SecurityInfoRow(
                            label = localizedString("audit_hash_chain"),
                            value = hash.take(24) + "...",
                            modifier = Modifier.testable("txt_audit_hash_chain.${entry.id}", hash.take(24) + "..."),
                        )
                    }
                    entry.signature?.let { sig ->
                        SecurityInfoRow(label = localizedString("audit_signature"), value = sig.take(24) + "...")
                    }
                    entry.storageSources?.let { sources ->
                        SecurityInfoRow(label = localizedString("audit_storage"), value = sources.joinToString(", "))
                    }
                    integrityKey?.let { key ->
                        val said = localizedString(key)
                        SecurityInfoRow(
                            label = localizedString("audit_integrity"),
                            value = said,
                            modifier = Modifier.testable("txt_audit_integrity_${entry.id}", said),
                        )
                        if (entry.integrity == AuditIntegrity.NOT_INTACT) {
                            entry.integrityWarnings.forEachIndexed { i, w ->
                                Text(
                                    text = w,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(start = 8.dp, top = 2.dp)
                                        .testable("txt_audit_integrity_warning_${entry.id}_$i", w),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }

                // What the entry's context says
                if (entry.context.isNotEmpty()) {
                    val said = entry.context.map { (labelKey, value) ->
                        "${localizedString(labelKey)}:${if (value.startsWith("\n")) value else " $value"}"
                    }.joinToString("\n")
                    Text(
                        text = localizedString("audit_context"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth().testable("txt_audit_details.${entry.id}", said),
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = said,
                            modifier = Modifier.padding(8.dp),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(80.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** An entry's outcome in the reader's language; one the app has no word for is drawn as it was sent. */
@Composable
private fun outcomeWord(outcome: String): String = when (outcome.lowercase()) {
    "success" -> localizedString("filter_success")
    "failure", "failed" -> localizedString("filter_failure")
    "error" -> localizedString("filter_error")
    "unknown" -> localizedString("mobile.settings_unknown")
    else -> outcome
}

// Helper functions for colors

@Composable
private fun getEntryBackgroundColor(outcome: String, action: String): Color {
    return when {
        outcome.lowercase() in listOf("error", "failure", "failed") ->
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
        action.uppercase().contains("EMERGENCY") || action.uppercase().contains("SHUTDOWN") ->
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f)
        action.uppercase().contains("CONFIG") || action.uppercase().contains("RESTORE") ->
            SemanticColors.Default.surfaceWarning.copy(alpha = 0.3f)
        outcome.lowercase() == "start" ->
            SemanticColors.Default.surfaceInfo.copy(alpha = 0.3f)
        else -> MaterialTheme.colorScheme.surface
    }
}

private fun getActionBadgeColor(action: String): Color {
    return when {
        action.uppercase().contains("LOGIN") || action.uppercase().contains("LOGOUT") -> SemanticColors.Default.accentTertiary // Indigo/Purple
        action.uppercase().contains("CONFIG") -> SemanticColors.Default.warning // Amber
        action.uppercase().contains("EMERGENCY") || action.uppercase().contains("SHUTDOWN") -> SemanticColors.Default.error // Red
        action.uppercase().contains("PAUSE") || action.uppercase().contains("RESUME") -> SemanticColors.Default.info // Blue
        action.uppercase().contains("MEMORIZE") || action.uppercase().contains("RECALL") -> SemanticColors.Default.accentSecondary // Purple
        action.uppercase().contains("SPEAK") -> SemanticColors.Default.success // Green
        action.uppercase().contains("FORGET") -> Color(0xFFF97316) // Orange
        action.uppercase().contains("PONDER") -> Color(0xFF8B5CF6) // Violet - thoughtful/reflective
        action.uppercase().contains("TOOL") -> Color(0xFF0EA5E9) // Sky blue - action/execution
        action.uppercase().contains("DEFER") -> Color(0xFFF59E0B) // Amber - waiting/deferred
        action.uppercase().contains("REJECT") -> Color(0xFFEF4444) // Red - rejection
        action.uppercase().contains("TASK_COMPLETE") -> SemanticColors.Default.success // Green - completion
        else -> SemanticColors.Default.inactive // Gray
    }
}

private fun getOutcomeColor(outcome: String): Color {
    return when (outcome.lowercase()) {
        "success" -> SemanticColors.Default.success // Green
        "start" -> SemanticColors.Default.info // Blue
        "error", "failure", "failed" -> SemanticColors.Default.error // Red
        else -> SemanticColors.Default.inactive // Gray
    }
}

// Data classes

/**
 * State for the Audit screen
 */
data class AuditScreenState(
    val entries: List<AuditEntryData> = emptyList(),
    /** The first page is out; nothing of an earlier answer stands meanwhile. */
    val isLoading: Boolean = false,
    /** The first page was listed: a count, or that there is nothing, is said only then. */
    val listed: Boolean = false,
    /** What is asked for; its offset is the last listed page's. */
    val filter: AuditFilter = AuditFilter(),
    val totalEntries: Int = 0,
    val hasMore: Boolean = false,
    /** Why the first page was not listed. */
    val readFailure: ReadFailure? = null,
    /** The page after the rows: out, not listed and why, or added to them. */
    val nextLoading: Boolean = false,
    val nextFailure: ReadFailure? = null,
    val nextListed: Boolean = false,
)

/**
 * Filter options for audit entries
 */
data class AuditFilter(
    val severity: String? = null,
    val outcome: String? = null,
    val actor: String? = null,
    val eventType: String? = null,
    val limit: Int = 100,
    val offset: Int = 0
)

/**
 * What one audit entry's integrity reads as (CSD-071). The client reads the entry's `integrity_valid` (true, false with
 * `integrity_warnings` saying why, or null) and the page's `integrity_checked`. True is "intact" only when the page
 * says `integrity_checked: true`; without that marker true draws nothing. False is "not intact". Null and a missing
 * member are "not verified", never intact and never a fault. No version string is read.
 */
enum class AuditIntegrity {
    /** Checked and intact: drawn "Intact". */
    INTACT,

    /** Checked and not intact: drawn "Not intact", with the agent's reasons. */
    NOT_INTACT,

    /** Not checked: drawn "Not verified". */
    NOT_VERIFIED,

    /** `true` from an agent that does not say it checks: nothing is drawn. */
    UNSAID,
}

fun auditIntegrity(valid: Boolean?, agentChecks: Boolean): AuditIntegrity = when (valid) {
    false -> AuditIntegrity.NOT_INTACT
    null -> AuditIntegrity.NOT_VERIFIED
    true -> if (agentChecks) AuditIntegrity.INTACT else AuditIntegrity.UNSAID
}

/** The words an [AuditIntegrity] draws, or null for nothing. */
internal fun auditIntegrityKey(i: AuditIntegrity): String? = when (i) {
    AuditIntegrity.INTACT -> "audit_integrity_intact"
    AuditIntegrity.NOT_INTACT -> "audit_integrity_not_intact"
    AuditIntegrity.NOT_VERIFIED -> "audit_integrity_not_verified"
    AuditIntegrity.UNSAID -> null
}

/** One thing an entry's context says: the bundle's key for what it is, and the value as the AI assistant sent it. */
data class AuditContextLine(val labelKey: String, val value: String)

/**
 * Audit entry data model for display
 */
data class AuditEntryData(
    val id: String,
    val action: String,
    val actor: String,
    val timestamp: String,
    val outcome: String,
    val hashChain: String? = null,
    val signature: String? = null,
    val storageSources: List<String>? = null,
    val context: List<AuditContextLine> = emptyList(),
    // Extracted fields for timeline card display
    val ponderQuestions: List<String>? = null,
    val toolName: String? = null,
    val toolParameters: String? = null,
    val toolResult: String? = null,
    val speakContent: String? = null,
    val deferReason: String? = null,
    val completionReason: String? = null,
    val description: String? = null,
    /** What this entry's integrity reads as ([auditIntegrity]); [AuditIntegrity.UNSAID] draws nothing. */
    val integrity: AuditIntegrity = AuditIntegrity.UNSAID,
    /** The agent's reasons when [integrity] is [AuditIntegrity.NOT_INTACT], in its English, for detail lines. */
    val integrityWarnings: List<String> = emptyList(),
) {
    val actionDisplay: String
        get() = action
            .replace("AuditEventType.HANDLER_ACTION_", "")
            .replace("AuditEventType.", "")

    /**
     * The summary line for the timeline card (non-expanded view): the bundle's key for what it is, null where it
     * speaks for itself, and the text as the AI assistant wrote it
     */
    val summary: Pair<String?, String>?
        get() = when {
            !ponderQuestions.isNullOrEmpty() -> "audit_questions" to "${ponderQuestions.joinToString("; ").take(100)}${if (ponderQuestions.joinToString("; ").length > 100) "..." else ""}"
            !toolName.isNullOrEmpty() -> {
                val result = toolResult?.take(80)?.let { " → $it" } ?: ""
                "mobile.interact_action_tool" to "$toolName$result"
            }
            !speakContent.isNullOrEmpty() -> null to speakContent.take(100) + if (speakContent.length > 100) "..." else ""
            !deferReason.isNullOrEmpty() -> "mobile.interact_action_defer" to deferReason.take(80)
            !completionReason.isNullOrEmpty() -> null to completionReason.take(80)
            !description.isNullOrEmpty() -> null to description.take(100)
            else -> null
        }
}
