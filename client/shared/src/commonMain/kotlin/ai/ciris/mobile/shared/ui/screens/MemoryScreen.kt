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
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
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
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.localization.LocalizationHelper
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
    onNavigateBack: () -> Unit,
    onSwitchToGraph: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var showFilters by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_memory_explorer")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_memory_back") { onNavigateBack() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.common_back")
                            )
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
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
                    IconButton(
                        onClick = onRefresh,
                        enabled = !memoryState.isLoading,
                        modifier = Modifier.testableClickable("btn_memory_refresh", enabled = !memoryState.isLoading) { onRefresh() }
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = localizedString("mobile.common_refresh")
                        )
                    }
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
                    if (memoryState.selectedNode != null) "state_memory_opened"
                    else if (memoryState.isSearching || memoryState.searchResults.isNotEmpty()) "state_memory_found"
                    else "state_memory_recent",
                    memoryBlockState(memoryState)
                )
        ) {
            // Search bar
            rememberTextInputDriver("input_memory_search", searchQuery) { searchQuery = it }
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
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
                            onClick = {
                                searchQuery = ""
                                onSearch("")
                            },
                            modifier = Modifier.testableClickable("btn_memory_clear_search") {
                                searchQuery = ""
                                onSearch("")
                            }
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

            // The filters, the error and the stats: one block that takes at most half
            // of what is left and scrolls inside it. Above a list that took everything,
            // open filters left a phone's list no height (the #427 pattern;
            // check_scroll_reach.py). Everything below it is weighted to match.
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().testableVerticalScroll(name = "memory_header")) {
            // Filters section
            if (showFilters) {
                MemoryFiltersSection(
                    filter = memoryState.filter,
                    stats = memoryState.stats,
                    onFilterChange = onFilterChange
                )
            }

            // Error message
            memoryState.error?.let { error ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testable("memory_error", error),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.padding(12.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // Statistics summary
            if (memoryState.stats != null) {
                MemoryStatsCard(stats = memoryState.stats)
            }
            } // memory_header

            // Content area - either selected node details or search results
            if (memoryState.selectedNode != null) {
                // Node details view
                // A node's details are as long as its attributes: they scroll.
                Column(Modifier.weight(1f).fillMaxWidth().testableVerticalScroll(name = "memory_node")) {
                    NodeDetailsCard(
                        node = memoryState.selectedNode,
                        onClose = onClearSelection
                    )
                }
            } else if (memoryState.searchResults.isNotEmpty()) {
                // Search results
                Text(
                    text = localizedString("memory_search_results").replace("{count}", memoryState.searchResults.size.toString()),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                // One column, so a list: a drivable lazy list, which a grid of one is not.
                LazyColumn(
                    state = rememberTestableLazyListState(name = "memory_results"),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .testable("memory_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(8.dp)
                ) {
                    items(memoryState.searchResults) { node ->
                        MemoryNodeCard(
                            node = node,
                            found = true,
                            onClick = { onNodeSelect(node.id) }
                        )
                    }
                }
            } else if (memoryState.timelineNodes.isNotEmpty()) {
                // Timeline view
                Text(
                    text = localizedString("memory_recent"),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                LazyColumn(
                    // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                    state = rememberTestableLazyListState(name = "memory_list"),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .testable("memory_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(8.dp)
                ) {
                    items(memoryState.timelineNodes) { node ->
                        MemoryNodeCard(
                            node = node,
                            found = false,
                            onClick = { onNodeSelect(node.id) }
                        )
                    }
                }
            } else if (memoryState.isLoading) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().testable("memory_loading"),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (memoryShowsEmpty(memoryState)) {
                // Empty state — only after a read that SUCCEEDED. A refused
                // query is the error card above, alone; "No memories" under it
                // would say the refusal was an empty memory (CSD-027).
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().testable("memory_empty"),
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
            }
        }
    }
}

/**
 * The state of the block the page draws, as CSD-027 names it. A read that is out is loading though the rows held are
 * still drawn. The page is given one flag and one error for several reads: the recent list is also loading while a
 * memory is being opened, and a list is in error after any of the reads failed.
 */
private fun memoryBlockState(state: MemoryScreenState): String = when {
    state.selectedNode != null -> "populated"
    state.isSearching -> "loading"
    state.searchResults.isNotEmpty() -> if (state.error != null) "error" else "populated"
    state.isLoading -> "loading"
    state.error != null -> "error"
    !state.asked -> "idle"
    state.timelineNodes.isEmpty() -> "empty"
    else -> "populated"
}

@Composable
private fun MemoryFiltersSection(
    filter: MemoryFilter,
    stats: MemoryStatsData?,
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
    stats: MemoryStatsData,
    modifier: Modifier = Modifier
) {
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
                    text = stats.totalNodes.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testable("stat_memory_total", stats.totalNodes.toString())
                )
            }

            // Nodes by type (horizontal chips)
            if (stats.nodesByType.isNotEmpty()) {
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
                    text = node.scope,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testableResting(
                        if (found) "chip_memory_found_scope.${node.id}" else "chip_memory_recent_scope.${node.id}",
                        node.scope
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

            // Timestamp
            Text(
                text = node.formattedDate,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable(
                    if (found) "txt_memory_found_changed.${node.id}" else "txt_memory_recent_changed.${node.id}",
                    node.formattedDate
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
private fun NodeDetailsCard(
    node: MemoryNodeData,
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

            // Node info
            NodeInfoRow(tag = "txt_memory_opened_id", label = localizedString("memory_label_id"), value = node.id)
            NodeInfoRow(tag = "txt_memory_opened_type", label = localizedString("memory_label_type"), value = node.type)
            NodeInfoRow(tag = "txt_memory_opened_scope", label = localizedString("memory_label_scope"), value = node.scope)
            NodeInfoRow(tag = "txt_memory_opened_created", label = localizedString("memory_label_created"), value = node.formattedDate)
            node.updatedAt?.let { updated ->
                NodeInfoRow(tag = "txt_memory_opened_changed", label = localizedString("memory_label_updated"), value = updated)
            }

            // Attributes
            if (node.attributesJson.isNotEmpty()) {
                Divider()
                Text(
                    text = localizedString("memory_attributes"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    modifier = Modifier.fillMaxWidth().testable("txt_memory_opened_attributes", node.attributesJson),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = node.attributesJson,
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

/**
 * State for the Memory screen
 */
/**
 * Pure: does [state] draw "No memories"? Only for a read that SUCCEEDED and
 * found nothing. A refused query is the error card, alone (CSD-027).
 */
internal fun memoryShowsEmpty(state: MemoryScreenState): Boolean =
    state.asked && state.selectedNode == null && state.searchResults.isEmpty() && state.timelineNodes.isEmpty() &&
        !state.isLoading && state.error == null

data class MemoryScreenState(
    val searchResults: List<MemoryNodeData> = emptyList(),
    val timelineNodes: List<MemoryNodeData> = emptyList(),
    val selectedNode: MemoryNodeData? = null,
    val stats: MemoryStatsData? = null,
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val error: String? = null,
    val filter: MemoryFilter = MemoryFilter(),
    /** The device was asked at least once. Before that "No memories" would be a claim nobody checked. */
    val asked: Boolean = false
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
) {
    val formattedDate: String
        get() = try {
            createdAt?.let {
                val date = it.substringBefore("T")
                val time = it.substringAfter("T").substringBefore(".").substringBefore("Z")
                "$date $time"
            } ?: LocalizationHelper.getString("memory_label_unknown")
        } catch (e: Exception) {
            createdAt ?: LocalizationHelper.getString("memory_label_unknown")
        }
}
