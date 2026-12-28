package ai.ciris.mobile.shared.ui.screens.graph

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ai.ciris.api.models.GraphScope
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.saysChosen
import ai.ciris.mobile.shared.ui.screens.NOT_READ
import ai.ciris.mobile.shared.ui.screens.ReadFailureBlock
import ai.ciris.mobile.shared.ui.screens.memoryFailureWord
import ai.ciris.mobile.shared.ui.screens.memoryScopeWords
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** What the graph area is showing. Error and empty are never both true (CSD/3 §2.2). */
enum class GraphBody { IDLE, LOADING, FAILED, EMPTY, POPULATED }

/** Pure: which body [state] draws. The empty card needs a SUCCESSFUL read that found nothing. */
fun graphBody(state: GraphDisplayState): GraphBody = when {
    state.isLoading -> GraphBody.LOADING
    state.failure != null -> GraphBody.FAILED
    !state.asked -> GraphBody.IDLE
    state.nodes.isEmpty() -> GraphBody.EMPTY
    else -> GraphBody.POPULATED
}

/**
 * Graph visualization screen for memory exploration.
 *
 * Features:
 * - Force-directed graph layout
 * - Pan/zoom with gestures
 * - A range and the telemetry in or out
 * - Node selection with details panel
 * - Multiple layout options
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GraphMemoryScreen(
    state: GraphDisplayState,
    filter: GraphFilter,
    /** Null until the device answered with a list. */
    stats: GraphStats?,
    cylinderLayout: CylinderLayout,
    onRefresh: () -> Unit,
    onFilterChange: (GraphFilter) -> Unit,
    onLayoutChange: (GraphLayout) -> Unit,
    onNodeSelected: (String?) -> Unit,
    onViewportChange: (GraphViewport) -> Unit,
    onNodeDragStart: (String) -> Unit,
    onNodeDrag: (String, Float, Float) -> Unit,
    onNodeDragEnd: (String) -> Unit,
    onStartSimulation: () -> Unit,
    onStopSimulation: () -> Unit,
    onSwitchToList: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFilters by remember { mutableStateOf(false) }
    var showLayoutPicker by remember { mutableStateOf(false) }
    // The bar over the picture is as high as its words: what opens under it starts where it ends.
    var barEnd by remember { mutableStateOf(0) }

    // The state of the picture, as CSD-028 names it.
    val body = graphBody(state)
    val memoriesState = when (body) {
        GraphBody.IDLE -> "idle"
        GraphBody.LOADING -> "loading"
        GraphBody.FAILED -> state.failure?.let { memoryFailureWord(it) } ?: "error"
        GraphBody.EMPTY -> "empty"
        GraphBody.POPULATED -> "populated"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(GraphColors.Background)
            .testable("state_graph_memory_memories", memoriesState)
    ) {
        // The picture, once there is one: switch based on layout type
        if (body != GraphBody.POPULATED) {
            // Nothing of an earlier answer stays under what the read came to.
        } else if (state.layout == GraphLayout.CYLINDER) {
            CylinderCanvas(
                state = state,
                cylinderLayout = cylinderLayout,
                onNodeSelected = onNodeSelected,
                onLayoutApplied = { /* Layout applied by CylinderCanvas */ },
                modifier = Modifier.fillMaxSize().testable("graph_canvas"),
                autoRotate = !state.isSimulationRunning,
                groupByType = false
            )
        } else {
            GraphCanvas(
                state = state,
                onViewportChange = onViewportChange,
                onNodeSelected = onNodeSelected,
                onNodeDragStart = onNodeDragStart,
                onNodeDrag = onNodeDrag,
                onNodeDragEnd = onNodeDragEnd,
                modifier = Modifier.fillMaxSize().testable("graph_canvas")
            )
            MemoryPoints(
                nodes = state.nodes,
                at = { Offset(state.viewport.transformX(it.x), state.viewport.transformY(it.y)) },
                onSelect = onNodeSelected
            )
        }

        // Top app bar overlay
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { barEnd = it.height }
                .padding(8.dp),
            color = GraphColors.BackgroundLight.copy(alpha = 0.9f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The shell's header names the screen and holds the way back (CSD-149): here is the switch to the list.
                IconButton(
                    onClick = onSwitchToList,
                    modifier = Modifier.testableWithHandler("btn_graph_memory_switch_list") { onSwitchToList() }
                ) {
                    Icon(
                        imageVector = CIRISIcons.log,
                        contentDescription = localizedString("mobile.memory_recent"),
                        tint = GraphColors.LabelColor
                    )
                }

                // On a narrow phone the controls are wider than the bar: they scroll, from Refresh back.
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState(), reverseScrolling = true),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Filter button
                    TextButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testableWithHandler("btn_graph_memory_toggle_filters") { showFilters = !showFilters }
                    ) {
                        Text(
                            text = if (showFilters) localizedString("settings_hide") else localizedString("graph_filters"),
                            color = GraphColors.LabelColor
                        )
                    }

                    // Layout picker
                    TextButton(
                        onClick = { showLayoutPicker = true },
                        modifier = Modifier.testableWithHandler("btn_graph_memory_open_layouts") { showLayoutPicker = true }
                    ) {
                        Text(
                            text = state.layout.displayName,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Play/pause simulation: only the force-directed layout settles
                    if (state.layout == GraphLayout.FORCE) {
                        val settle = {
                            if (state.isSimulationRunning) onStopSimulation()
                            else onStartSimulation()
                        }
                        IconButton(
                            onClick = settle,
                            modifier = Modifier.testableWithHandler("btn_graph_memory_settle") { settle() }
                        ) {
                            Icon(
                                imageVector = if (state.isSimulationRunning) CIRISIcons.close
                                else CIRISIcons.play,
                                contentDescription = if (state.isSimulationRunning) localizedString("interact_stop") else localizedString("runtime_resume"),
                                tint = GraphColors.LabelColor
                            )
                        }
                    }

                    // Refresh
                    CompositionLocalProvider(LocalContentColor provides GraphColors.LabelColor) {
                        RefreshAction(
                            "btn_graph_memory_refresh",
                            reading = state.isLoading,
                            onRefresh = onRefresh,
                            reason = localizedString("mobile.common_loading"),
                        )
                    }
                }
            }
        }

        // Filters panel
        if (showFilters) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = with(LocalDensity.current) { barEnd.toDp() })
                    .padding(horizontal = 8.dp),
                color = GraphColors.BackgroundLight.copy(alpha = 0.95f),
                shape = RoundedCornerShape(8.dp)
            ) {
                GraphFiltersPanel(
                    filter = filter,
                    onFilterChange = onFilterChange,
                    onClose = { showFilters = false }
                )
            }
        }

        // Stats overlay (bottom-left)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp),
            color = GraphColors.BackgroundLight.copy(alpha = 0.9f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp)
            ) {
                // A number only once the device answered with a list.
                val memoryCount = localizedString("mobile.graph_nodes", "count", stats?.totalNodes?.toString() ?: NOT_READ)
                Text(
                    text = memoryCount,
                    style = MaterialTheme.typography.labelMedium,
                    color = GraphColors.LabelColor,
                    modifier = Modifier.testable("stat_graph_memory_memory_count", memoryCount)
                )
                val linkCount = localizedString("mobile.graph_edges", "count", stats?.totalEdges?.toString() ?: NOT_READ)
                Text(
                    text = linkCount,
                    style = MaterialTheme.typography.labelMedium,
                    color = GraphColors.LabelColorMuted,
                    modifier = Modifier.testable("stat_graph_memory_link_count", linkCount)
                )
                // How many of them are filed under each scope, in the colour its points have.
                if (stats != null && body == GraphBody.POPULATED) {
                    FlowRow(
                        modifier = Modifier.widthIn(max = 220.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (scope in GraphScope.entries) {
                            val filed = "${memoryScopeWords(scope.value)}: ${stats.nodesByScope[scope] ?: 0}"
                            Text(
                                text = filed,
                                style = MaterialTheme.typography.labelSmall,
                                color = GraphColors.getScopeColor(scope),
                                modifier = Modifier.testable("stat_graph_memory_by_scope.${scope.value}", filed)
                            )
                        }
                    }
                }
                // A picture that is not the whole of the range says so (CIRISClient#627).
                if (state.cut) {
                    val said = localizedString("mobile.memory_cut", "count", state.nodes.size.toString())
                    Text(
                        text = said,
                        style = MaterialTheme.typography.labelSmall,
                        color = GraphColors.LabelColor,
                        modifier = Modifier.widthIn(max = 220.dp).testable("txt_graph_memory_cut", said)
                    )
                }
                if (state.isSimulationRunning) {
                    Text(
                        text = localizedString("graph_simulating"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Zoom indicator (bottom-right)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp),
            color = GraphColors.BackgroundLight.copy(alpha = 0.9f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = "${(state.viewport.scale * 100).toInt()}%",
                modifier = Modifier.padding(8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = GraphColors.LabelColorMuted
            )
        }

        // Selected node details (bottom sheet style)
        state.selectedNode?.let { node ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(8.dp),
                color = GraphColors.BackgroundLight.copy(alpha = 0.95f),
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            ) {
                NodeDetailsPanel(
                    node = node,
                    onClose = { onNodeSelected(null) }
                )
            }
        }

        // Loading indicator
        if (state.isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center).testable("graph_loading"),
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Empty state message when no nodes — ONLY when the read succeeded.
        // A failed read used to draw this card under the error banner, and
        // its advice ("try widening your filter") cannot fix a 500 (CSD-028).
        if (body == GraphBody.EMPTY) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp)
                    .testable("graph_memory_empty"),
                color = GraphColors.BackgroundLight.copy(alpha = 0.95f),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = localizedString("graph_no_data"),
                        style = MaterialTheme.typography.titleMedium,
                        color = GraphColors.LabelColor,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = localizedString("graph_no_data_desc"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = GraphColors.LabelColorMuted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                    Text(
                        text = localizedString("graph_try_filter"),
                        style = MaterialTheme.typography.bodySmall,
                        color = GraphColors.LabelColorMuted,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }

        // Why there is no picture
        state.failure?.let { failure ->
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                color = CirisTheme.tokens.raised,
                shape = RoundedCornerShape(16.dp)
            ) {
                ReadFailureBlock(
                    failure = failure,
                    tagPrefix = "state_graph_memory_memories_",
                    refusedTag = "state_graph_memory_memories__refused",
                    namedTag = "state_graph_memory_memories__unknown".takeIf { memoryFailureWord(failure) == "unknown" },
                )
            }
        }

        // Layout picker dialog
        if (showLayoutPicker) {
            AlertDialog(
                onDismissRequest = { showLayoutPicker = false },
                title = { Text(localizedString("graph_select_layout")) },
                text = {
                    Column {
                        GraphLayout.entries.forEach { layout ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .saysChosen(state.layout == layout)
                                    .testableClickable("opt_graph_memory_layout.${layout.name.lowercase()}") {
                                        onLayoutChange(layout)
                                        showLayoutPicker = false
                                    }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = state.layout == layout,
                                    onClick = null, // The row is the button.
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(layout.displayName)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { showLayoutPicker = false },
                        modifier = Modifier.testableWithHandler("btn_graph_memory_cancel_layouts") { showLayoutPicker = false }
                    ) {
                        Text(localizedString("common_cancel"))
                    }
                }
            )
        }
    }
}

@Composable
private fun GraphFiltersPanel(
    filter: GraphFilter,
    onFilterChange: (GraphFilter) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = localizedString("graph_filters"),
                style = MaterialTheme.typography.titleSmall,
                color = GraphColors.LabelColor,
                fontWeight = FontWeight.Bold
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.testableWithHandler("btn_graph_memory_close_filters") { onClose() }
            ) {
                Icon(
                    imageVector = CIRISIcons.close,
                    contentDescription = localizedString("common_close"),
                    tint = GraphColors.LabelColorMuted
                )
            }
        }

        // Time range
        Text(
            text = localizedString("graph_time_range"),
            style = MaterialTheme.typography.labelMedium,
            color = GraphColors.LabelColorMuted
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(6 to "6h", 24 to "24h", 48 to "2 days", 168 to "1 week").forEach { (hours, label) ->
                FilterChip(
                    selected = filter.hours == hours,
                    onClick = { onFilterChange(filter.copy(hours = hours)) },
                    label = { Text(label) },
                    modifier = Modifier.testableWithHandler(
                        if (hours == 6) "opt_graph_memory_range.6h"
                        else if (hours == 24) "opt_graph_memory_range.24h"
                        else if (hours == 48) "opt_graph_memory_range.48h"
                        else "opt_graph_memory_range.week"
                    ) { onFilterChange(filter.copy(hours = hours)) }
                )
            }
        }

        // Telemetry toggle (disabled by default for performance)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = localizedString("graph_show_telemetry"),
                    style = MaterialTheme.typography.labelMedium,
                    color = GraphColors.LabelColorMuted
                )
                Text(
                    text = localizedString("graph_include_metrics"),
                    style = MaterialTheme.typography.labelSmall,
                    color = GraphColors.LabelColorMuted.copy(alpha = 0.7f)
                )
            }
            Switch(
                checked = filter.includeTelemetry,
                onCheckedChange = { onFilterChange(filter.copy(includeTelemetry = it)) },
                modifier = Modifier.testableWithHandler(
                    if (filter.includeTelemetry) "opt_graph_memory_telemetry.false" else "opt_graph_memory_telemetry.true"
                ) { onFilterChange(filter.copy(includeTelemetry = !filter.includeTelemetry)) }
            )
        }
    }
}

@Composable
private fun NodeDetailsPanel(
    node: GraphNodeDisplay,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Type badge
                Box(
                    modifier = Modifier
                        .testableResting("chip_graph_memory_opened_type", node.type.value.uppercase())
                        .clip(RoundedCornerShape(4.dp))
                        .background(node.color)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = node.type.value.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
                Text(
                    text = memoryScopeWords(node.scope.value),
                    style = MaterialTheme.typography.labelSmall,
                    color = GraphColors.LabelColorMuted,
                    modifier = Modifier.testableResting("chip_graph_memory_opened_scope", memoryScopeWords(node.scope.value))
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testableWithHandler("btn_graph_memory_close_details") { onClose() }
            ) {
                Icon(
                    imageVector = CIRISIcons.close,
                    contentDescription = localizedString("common_close"),
                    tint = GraphColors.LabelColorMuted
                )
            }
        }

        // Node ID
        val idLine = localizedString("mobile.graph_node_id", "id", node.id)
        Text(
            text = idLine,
            style = MaterialTheme.typography.labelSmall,
            color = GraphColors.LabelColorMuted,
            modifier = Modifier.testable("txt_graph_memory_opened_id", idLine)
        )

        // Label/content
        Text(
            text = node.label,
            style = MaterialTheme.typography.bodyMedium,
            color = GraphColors.LabelColor,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testable("txt_graph_memory_opened_words", node.label)
        )

        // Original node details if available
        node.originalNode?.let { original ->
            original.attributes.description?.let { desc ->
                if (desc.isNotEmpty() && desc != node.label) {
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = GraphColors.LabelColorMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            original.updatedAt?.let { time ->
                val changedLine = localizedString("mobile.graph_updated", "time", formatTimestamp(time.toString()))
                Text(
                    text = changedLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = GraphColors.LabelColorMuted,
                    modifier = Modifier.testable("txt_graph_memory_opened_changed", changedLine)
                )
            }
        }
    }
}

/**
 * A control for each memory of the picture, at its point, in test mode only. The points are drawn on a canvas, which a
 * test cannot see into; pressing one here does what a tap on the point does. Nothing is drawn, nothing takes the focus,
 * and a finger's press goes through to the canvas.
 *
 * [at] is read while the points are placed, so they follow a picture that moves without being composed again.
 */
@Composable
internal fun MemoryPoints(
    nodes: List<GraphNodeDisplay>,
    at: (GraphNodeDisplay) -> Offset,
    onSelect: (String) -> Unit
) {
    if (!TestAutomation.isEnabled()) return
    Layout(
        content = {
            nodes.forEach { node ->
                key(node.id) {
                    Box(Modifier.testableWithHandler("btn_graph_memory_select.${node.id}") { onSelect(node.id) })
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    ) { points, constraints ->
        val sized = points.mapIndexed { i, point ->
            val across = (nodes[i].radius * 2).toInt()
            point.measure(Constraints.fixed(across, across))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            sized.forEachIndexed { i, point ->
                val centre = at(nodes[i])
                point.place((centre.x - point.width / 2).toInt(), (centre.y - point.height / 2).toInt())
            }
        }
    }
}

/**
 * Format ISO timestamp for display.
 */
private fun formatTimestamp(timestamp: String): String {
    return try {
        val date = timestamp.substringBefore("T")
        val time = timestamp.substringAfter("T").substringBefore(".").substringBefore("Z")
        "$date $time"
    } catch (e: Exception) {
        timestamp
    }
}
