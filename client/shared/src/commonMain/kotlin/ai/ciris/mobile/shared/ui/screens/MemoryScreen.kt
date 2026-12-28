package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * View mode for memory exploration.
 */
enum class MemoryViewMode {
    LIST,
    GRAPH
}

/**
 * Memory/Graph database viewer screen.
 * Based on CIRISGUI-Standalone/apps/agui/app/memory/page.tsx
 *
 * Features:
 * - Memory graph exploration
 * - Search functionality for nodes
 * - Filtering by scope and node type
 * - Node details view with attributes
 * - Memory statistics overview
 * - Timeline-based browsing
 * - Graph visualization mode
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    memoryState: MemoryScreenState,
    onRefresh: () -> Unit,
    onSearch: (String) -> Unit,
    onFilterChange: (MemoryFilter) -> Unit,
    onNodeSelect: (String) -> Unit,
    onClearSelection: () -> Unit,
    onSwitchToGraph: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var showFilters by remember { mutableStateOf(false) }
    // The answer on screen was to other words: it goes when they change (CSD-027).
    val editSearch: (String) -> Unit = { words ->
        if (words != searchQuery) {
            searchQuery = words
            onSearch("")
        }
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_memory_explorer")) },
                actions = {
                    // Graph view toggle
                    TextButton(
                        onClick = onSwitchToGraph,
                        modifier = Modifier.testableClickable("btn_memory_switch_graph") { onSwitchToGraph() }
                    ) {
                        Text(
                            localizedString("graph_title")
                        )
                    }
                    TextButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testableClickable("btn_memory_toggle_filters") { showFilters = !showFilters }
                    ) {
                        Text(
                            if (showFilters) localizedString("settings_hide") else localizedString("graph_filters")
                        )
                    }
                    RefreshAction(
                        "btn_memory_refresh",
                        reading = memoryState.stats is MemoryRead.Asking || memoryState.recent is MemoryRead.Asking,
                        onRefresh = onRefresh,
                        reason = localizedString("mobile.common_loading"),
                    )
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
                .testable(
                    if (memoryState.opened !is MemoryRead.Idle) "state_memory_opened"
                    else if (memoryState.found !is MemoryRead.Idle) "state_memory_found"
                    else "state_memory_recent",
                    memoryBlockState(memoryState)
                )
        ) {
            // Search bar
            rememberTextInputDriver("input_memory_search", searchQuery) { editSearch(it) }
            OutlinedTextField(
                value = searchQuery,
                onValueChange = editSearch,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testable("input_memory_search", searchQuery),
                placeholder = { Text(localizedString("memory_search_placeholder")) },
                leadingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(
                            onClick = { onSearch(searchQuery) },
                            modifier = Modifier.testableWithHandler("btn_memory_search") { onSearch(searchQuery) }
                        ) {
                            Icon(CIRISIcons.search, contentDescription = localizedString("memory_search_placeholder"))
                        }
                    } else {
                        Icon(CIRISIcons.search, contentDescription = null)
                    }
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { editSearch("") },
                            modifier = Modifier.testableClickable("btn_memory_clear_search") { editSearch("") }
                        ) {
                            Icon(CIRISIcons.close, contentDescription = localizedString("interact_clear"))
                        }
                    }
                },
                singleLine = true,
                // The key's own meaning is named: without it a computer's Enter did nothing.
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onSearch = { onSearch(searchQuery) }
                )
            )

            // The filters and the totals: one block that takes at most half
            // of what is left and scrolls inside it. Above a list that took everything,
            // open filters left a phone's list no height (the #427 pattern;
            // check_scroll_reach.py). Everything below it is weighted to match.
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().testableVerticalScroll(name = "memory_header")) {
            // Filters section
            if (showFilters) {
                MemoryFiltersSection(
                    filter = memoryState.filter,
                    onFilterChange = onFilterChange
                )
            }

            // The totals: a number only once the device answered with it
            MemoryStatsCard(stats = (memoryState.stats as? MemoryRead.Got)?.answer)
            } // memory_header

            // One memory, or the search's answer, or the recent list: each in place of the next.
            val rest = Modifier.weight(1f).fillMaxWidth()
            val found = memoryState.found
            val recent = memoryState.recent
            if (memoryState.opened !is MemoryRead.Idle) {
                // A memory's details are as long as its attributes: they scroll.
                Column(rest.testableVerticalScroll(name = "memory_node")) {
                    OpenedMemoryCard(opened = memoryState.opened, onClose = onClearSelection)
                }
            } else if (found !is MemoryRead.Idle) {
                when {
                    found is MemoryRead.Got && found.answer.memories.isEmpty() -> {
                        val none = localizedString("mobile.memory_none_match")
                        Box(rest.testable("state_memory_found__empty", none), contentAlignment = Alignment.Center) {
                            Text(
                                text = none,
                                modifier = Modifier.padding(32.dp),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    found is MemoryRead.Got -> {
                        val count = found.answer.memories.size.toString()
                        MemoryListHeading(localizedString("mobile.memory_search_results", "count", count))
                        if (found.answer.cut) MemoryCutLine("txt_memory_found_cut", localizedString("mobile.memory_found_cut", "count", count))
                        // One column, so a list: a drivable lazy list, which a grid of one is not.
                        LazyColumn(
                            state = rememberTestableLazyListState(name = "memory_results"),
                            modifier = rest
                                .padding(horizontal = 8.dp)
                                .testable("memory_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(8.dp)
                        ) {
                            items(found.answer.memories) { node ->
                                MemoryNodeCard(
                                    node = node,
                                    found = true,
                                    onClick = { onNodeSelect(node.id) }
                                )
                            }
                        }
                    }
                    found is MemoryRead.No -> Column(rest.testableVerticalScroll(name = "memory_failure")) {
                        ReadFailureBlock(
                            failure = found.failure,
                            tagPrefix = "state_memory_found_",
                            refusedTag = "state_memory_found__refused",
                            namedTag = "state_memory_found__unknown".takeIf { memoryFailureWord(found.failure) == "unknown" },
                        )
                    }
                    else -> Box(rest.testable("state_memory_found__loading"), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else when (recent) {
                is MemoryRead.Idle -> Unit
                is MemoryRead.Asking -> Box(rest.testable("memory_loading"), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                is MemoryRead.No -> Column(rest.testableVerticalScroll(name = "memory_failure")) {
                    ReadFailureBlock(
                        failure = recent.failure,
                        tagPrefix = "state_memory_recent_",
                        refusedTag = "state_memory_recent__refused",
                        namedTag = "state_memory_recent__unknown".takeIf { memoryFailureWord(recent.failure) == "unknown" },
                    )
                }
                is MemoryRead.Got -> if (recent.answer.memories.isEmpty()) {
                    // Only after a read that SUCCEEDED: "No memories" under a refusal
                    // would say the refusal was an empty memory (CSD-027).
                    Box(
                        modifier = rest.testable("memory_empty"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(32.dp)
                        ) {
                            Text(
                                text = localizedString("memory_no_memories"),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = localizedString("memory_no_memories_desc"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = localizedString("memory_try_graph"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                } else {
                    MemoryListHeading(localizedString("memory_recent"))
                    if (recent.answer.cut) MemoryCutLine("txt_memory_recent_cut", localizedString("mobile.memory_cut", "count", recent.answer.memories.size.toString()))
                    LazyColumn(
                        // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                        state = rememberTestableLazyListState(name = "memory_list"),
                        modifier = rest
                            .padding(horizontal = 8.dp)
                            .testable("memory_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(8.dp)
                    ) {
                        items(recent.answer.memories) { node ->
                            MemoryNodeCard(
                                node = node,
                                found = false,
                                onClick = { onNodeSelect(node.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryListHeading(text: String) = Text(
    text = text,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.Bold
)

/** A list that is not the whole of what was asked says so (CIRISClient#627). */
@Composable
private fun MemoryCutLine(tag: String, said: String) = Text(
    text = said,
    modifier = Modifier.padding(horizontal = 16.dp).testable(tag, said),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

/** The state of the block the page draws, as CSD-027 names it. */
private fun memoryBlockState(state: MemoryScreenState): String = when {
    state.opened !is MemoryRead.Idle -> readWord(state.opened) { "populated" }
    state.found !is MemoryRead.Idle -> readWord(state.found) { if (it.memories.isEmpty()) "empty" else "populated" }
    else -> readWord(state.recent) { if (it.memories.isEmpty()) "empty" else "populated" }
}

private fun <T> readWord(read: MemoryRead<T>, got: (T) -> String): String = when (read) {
    is MemoryRead.Idle -> "idle"
    is MemoryRead.Asking -> "loading"
    is MemoryRead.Got -> got(read.answer)
    is MemoryRead.No -> memoryFailureWord(read.failure)
}

@Composable
private fun MemoryFiltersSection(
    filter: MemoryFilter,
    onFilterChange: (MemoryFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Scope filter
            Text(
                text = localizedString("memory_scope"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = filter.scope == null,
                    onClick = { onFilterChange(filter.copy(scope = null)) },
                    label = { Text(localizedString("mobile.common_all")) },
                    modifier = Modifier.testableClickable("chip_memory_scope_all") {
                        onFilterChange(filter.copy(scope = null))
                    }
                )
                getMemoryScopes().forEach { scope ->
                    FilterChip(
                        selected = filter.scope == scope.value,
                        onClick = { onFilterChange(filter.copy(scope = scope.value)) },
                        label = { Text(scope.label) },
                        modifier = Modifier.testableClickable("chip_memory_scope_${scope.value}") {
                            onFilterChange(filter.copy(scope = scope.value))
                        }
                    )
                }
            }

            // Node type filter
            Text(
                text = localizedString("memory_node_type"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = filter.nodeType == null,
                    onClick = { onFilterChange(filter.copy(nodeType = null)) },
                    label = { Text(localizedString("mobile.common_all")) },
                    modifier = Modifier.testableClickable("chip_memory_node_type_all") {
                        onFilterChange(filter.copy(nodeType = null))
                    }
                )
                NODE_TYPES.forEach { type ->
                    FilterChip(
                        selected = filter.nodeType == type,
                        onClick = { onFilterChange(filter.copy(nodeType = type)) },
                        label = { Text(type.replace("_", " ").uppercase()) },
                        modifier = Modifier.testableClickable("chip_memory_node_type_$type") {
                            onFilterChange(filter.copy(nodeType = type))
                        }
                    )
                }
            }

            // Time range filter
            Text(
                text = localizedString("memory_time_range"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TIME_RANGES.forEach { (label, hours) ->
                    FilterChip(
                        selected = filter.hours == hours,
                        onClick = { onFilterChange(filter.copy(hours = hours)) },
                        label = { Text(label) },
                        modifier = Modifier.testableClickable("chip_memory_time_range_${hours}h") {
                            onFilterChange(filter.copy(hours = hours))
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MemoryStatsCard(
    /** Null until the device answered with them. */
    stats: MemoryStatsData?,
    modifier: Modifier = Modifier
) {
    val total = stats?.totalNodes?.toString() ?: NOT_READ
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Total nodes
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = localizedString("memory_total_nodes"),
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = total,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testable("stat_memory_total", total)
                )
            }

            // Nodes by type (horizontal chips)
            if (stats != null && stats.nodesByType.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    stats.nodesByType.forEach { (type, count) ->
                        Surface(
                            color = getNodeTypeColor(type).copy(alpha = 0.2f),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(getNodeTypeColor(type))
                                )
                                Text(
                                    text = "$type: $count",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.testable("stat_memory_by_type.$type", "$type: $count")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryNodeCard(
    node: MemoryNodeData,
    /** In a search's answer; else in the recent list. The parts carry their list's name. */
    found: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = memoryScopeWords(node.scope)
    val changed = memoryTimeWords(node.updatedAt)
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testableClickable("item_memory_node_${node.id}") { onClick() },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(
            modifier = Modifier.testable("memory_row_${node.id}").padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header: type badge and scope
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Type badge
                Surface(
                    color = getNodeTypeColor(node.type),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.testableResting(
                        if (found) "chip_memory_found_type.${node.id}" else "chip_memory_recent_type.${node.id}",
                        node.type.replace("_", " ").uppercase()
                    )
                ) {
                    Text(
                        text = node.type.replace("_", " ").uppercase(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }

                // Scope
                Text(
                    text = scope,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testableResting(
                        if (found) "chip_memory_found_scope.${node.id}" else "chip_memory_recent_scope.${node.id}",
                        scope
                    )
                )
            }

            // Content preview
            Text(
                text = node.contentPreview,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testable(
                    if (found) "txt_memory_found_words.${node.id}" else "txt_memory_recent_words.${node.id}",
                    node.contentPreview
                )
            )

            // When it last changed
            Text(
                text = changed,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable(
                    if (found) "txt_memory_found_changed.${node.id}" else "txt_memory_recent_changed.${node.id}",
                    changed
                )
            )

            // Click hint
            Text(
                text = localizedString("memory_tap_details"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun OpenedMemoryCard(
    /** It is being asked for, it came, or it did not and why: it can be closed in each. */
    opened: MemoryRead<MemoryNodeData>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = localizedString("memory_details"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testableClickable("btn_memory_close_details") { onClose() }
                ) {
                    Icon(CIRISIcons.close, contentDescription = localizedString("mobile.common_close"))
                }
            }

            Divider()

            when (opened) {
                is MemoryRead.Got -> MemoryDetails(opened.answer)
                is MemoryRead.No -> ReadFailureBlock(
                    failure = opened.failure,
                    tagPrefix = "state_memory_opened_",
                    refusedTag = "state_memory_opened__refused",
                    namedTag = "state_memory_opened__unknown".takeIf { memoryFailureWord(opened.failure) == "unknown" },
                )
                else -> Box(
                    Modifier.fillMaxWidth().padding(24.dp).testable("state_memory_opened__loading"),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

/** A memory's own values, each as the device sent it, and as not sent where it sent none. */
@Composable
private fun MemoryDetails(node: MemoryNodeData) {
    NodeInfoRow(tag = "txt_memory_opened_id", label = localizedString("memory_label_id"), value = node.id)
    NodeInfoRow(tag = "txt_memory_opened_type", label = localizedString("memory_label_type"), value = node.type)
    NodeInfoRow(tag = "txt_memory_opened_scope", label = localizedString("memory_label_scope"), value = memoryScopeWords(node.scope))
    NodeInfoRow(tag = "txt_memory_opened_created", label = localizedString("memory_label_created"), value = memoryTimeWords(node.createdAt))
    NodeInfoRow(tag = "txt_memory_opened_changed", label = localizedString("memory_label_updated"), value = memoryTimeWords(node.updatedAt))

    // Attributes
    val attributes = node.attributesJson.ifBlank { NOT_READ }
    Divider()
    Text(
        text = localizedString("memory_attributes"),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold
    )
    Surface(
        modifier = Modifier.fillMaxWidth().testable("txt_memory_opened_attributes", attributes),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = attributes,
            modifier = Modifier.padding(8.dp),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp
        )
    }
}

/** Who a memory was filed for, in the person's words; the device's own word for a scope this app does not know. */
@Composable
internal fun memoryScopeWords(scope: String): String = getMemoryScopes().firstOrNull { it.value == scope }?.label ?: scope

/** A time the device sent, as day and time; "Unknown" where it sent none. */
@Composable
private fun memoryTimeWords(sent: String?): String =
    sent?.let { "${it.substringBefore("T")} ${it.substringAfter("T").substringBefore(".").substringBefore("Z")}" }
        ?: localizedString("memory_label_unknown")

@Composable
private fun NodeInfoRow(
    tag: String,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().testable(tag, value),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(70.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

// Helper function
private fun getNodeTypeColor(type: String): Color {
    val colors = SemanticColors.Default
    return when (type.lowercase()) {
        "concept" -> colors.warning // Orange-like
        "observation" -> colors.accentSecondary // From theme
        "identity" -> colors.accent // From theme primary
        "config" -> colors.warning // Amber
        "tsdb_data" -> colors.info // Cyan-like
        "audit_entry" -> colors.inactive // Gray
        else -> colors.inactive // Gray
    }
}

// Constants - scope values (labels are localized at render time)
private val MEMORY_SCOPE_VALUES = listOf("local", "identity", "environment", "community")

// Composable function to get localized scope options
@Composable
private fun getMemoryScopes(): List<ScopeOption> = listOf(
    ScopeOption("local", localizedString("memory_scope_local")),
    ScopeOption("identity", localizedString("memory_scope_identity")),
    ScopeOption("environment", localizedString("memory_scope_environment")),
    ScopeOption("community", localizedString("memory_scope_community"))
)

private val NODE_TYPES = listOf(
    "concept",
    "observation",
    "identity",
    "config",
    "tsdb_data"
)

private val TIME_RANGES = listOf(
    "6h" to 6,
    "24h" to 24,
    "2 days" to 48,
    "1 week" to 168
)

private data class ScopeOption(val value: String, val label: String)

// Data classes

/** What one of the page's questions came to. */
sealed interface MemoryRead<out T> {
    /** Not asked: nothing is known of it, and nothing is claimed. */
    data object Idle : MemoryRead<Nothing>
    data object Asking : MemoryRead<Nothing>
    data class Got<T>(val answer: T) : MemoryRead<T>
    data class No(val failure: ReadFailure) : MemoryRead<Nothing>
}

/** The memories of a range, newest first, or those a search found. [cut]: the device holds more of them than these. */
data class MemoryList(val memories: List<MemoryNodeData>, val cut: Boolean = false)

/**
 * State for the Memory screen: its four questions, and the filter two of them are asked over.
 */
data class MemoryScreenState(
    val stats: MemoryRead<MemoryStatsData> = MemoryRead.Idle,
    val recent: MemoryRead<MemoryList> = MemoryRead.Idle,
    /** A search's answer, in place of the recent list. */
    val found: MemoryRead<MemoryList> = MemoryRead.Idle,
    /** The memory that was opened, in place of the lists. */
    val opened: MemoryRead<MemoryNodeData> = MemoryRead.Idle,
    val filter: MemoryFilter = MemoryFilter(),
)

/**
 * Filter options for memory queries
 */
data class MemoryFilter(
    val scope: String? = null,  // null means all scopes
    val nodeType: String? = null,
    val hours: Int = 24
)

/**
 * Memory statistics data
 */
data class MemoryStatsData(
    val totalNodes: Int = 0,
    val nodesByType: Map<String, Int> = emptyMap(),
    val nodesByScope: Map<String, Int> = emptyMap(),
    val recentNodes24h: Int = 0
)

/**
 * Memory node data model for display
 */
data class MemoryNodeData(
    val id: String,
    val type: String,
    val scope: String,
    val contentPreview: String,
    val attributesJson: String = "",
    val createdAt: String? = null,
    val updatedAt: String? = null
)
