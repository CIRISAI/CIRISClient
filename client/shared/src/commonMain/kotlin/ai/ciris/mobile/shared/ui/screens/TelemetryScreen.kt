package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.AuthType
import ai.ciris.mobile.shared.models.ExportDestination
import ai.ciris.mobile.shared.models.ExportDestinationCreate
import ai.ciris.mobile.shared.models.ExportFormat
import ai.ciris.mobile.shared.models.SignalType
import ai.ciris.mobile.shared.models.TestResult
import ai.ciris.mobile.shared.platform.rememberInputSinks
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.LazyColumnScrollbar
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Telemetry screen for system metrics and service health
 * Based on TelemetryFragment.kt
 *
 * Features:
 * - Service status overview
 * - Resource usage (CPU, Memory, Disk)
 * - Cognitive state display
 * - Activity metrics (messages, tasks, errors)
 * - Export destinations CRUD
 * - Auto-refresh every 5 seconds
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelemetryScreen(
    telemetryData: TelemetryData,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onNavigateBack: () -> Unit,
    // Export destinations
    exportDestinations: List<ExportDestination> = emptyList(),
    showDestinationDialog: Boolean = false,
    editingDestination: ExportDestination? = null,
    testResult: Pair<String, TestResult>? = null,
    onAddDestination: () -> Unit = {},
    onEditDestination: (ExportDestination) -> Unit = {},
    onDeleteDestination: (String) -> Unit = {},
    onToggleDestination: (String) -> Unit = {},
    onTestDestination: (String) -> Unit = {},
    onSaveDestination: (ExportDestinationCreate) -> Unit = {},
    onDismissDialog: () -> Unit = {},
    onClearTestResult: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_system_telemetry")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_telemetry_back") { onNavigateBack() }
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
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isLoading,
                        modifier = Modifier.testableClickable("btn_telemetry_refresh", enabled = !isLoading) { onRefresh() }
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
        val listState = rememberTestableLazyListState(name = "telemetry_list")

        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
                    .testable("card_telemetry_page")
                    .testable("state_telemetry_reading", telemetryReadingState(telemetryData, isLoading))
                    .testable("state_telemetry_destinations", telemetryDestinationsState(telemetryData, isLoading, exportDestinations)),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            // No reading, no metrics. A failed or absent read used to render
            // TelemetryData() — 0/0 services, 0% CPU, 0 MB, cognitive state
            // WORK — which is a positive claim of health about an agent nobody
            // reached (CSD-030, CSD/3 §2.2). The export section below still
            // renders: it is its own read with its own failure.
            val failure = telemetryData.readFailure
            if (failure != null) {
                item {
                    ReadFailureBlock(
                        failure = failure,
                        tagPrefix = "telemetry",
                        refusedTag = "state_telemetry_reading__refused",
                        notOnThisNode = localizedString("mobile.telemetry_not_on_this_node"),
                    )
                }
            } else if (!telemetryData.hasReading) {
                item {
                    StateBlock(state = ListState.Loading, tag = "telemetry_loading")
                }
            }

            if (telemetryData.hasReading) {
            // Services overview
            item {
                ServicesOverviewCard(
                    healthyServices = telemetryData.healthyServices,
                    totalServices = telemetryData.totalServices,
                    cognitiveState = telemetryData.cognitiveState,
                    modifier = Modifier.testable("telemetry_overview")
                )
            }

            // Resource usage
            item {
                Text(
                    text = localizedString("mobile.telemetry_resource"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                ResourceUsageCard(
                    cpuPercent = telemetryData.cpuPercent,
                    memoryMb = telemetryData.memoryMb,
                    diskUsedMb = telemetryData.diskUsedMb
                )
            }

            // Activity metrics
            item {
                Text(
                    text = localizedString("mobile.telemetry_activity"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            item {
                ActivityMetricsCard(
                    messagesProcessed = telemetryData.messagesProcessed24h,
                    tasksCompleted = telemetryData.tasksCompleted24h,
                    errors = telemetryData.errors24h
                )
            }

            // Service health list
            if (telemetryData.serviceHealthItems.isNotEmpty()) {
                item {
                    Text(
                        text = localizedString("mobile.telemetry_health"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                items(telemetryData.serviceHealthItems) { item ->
                    ServiceHealthRow(item = item)
                }
            }
            } // hasReading

            // Export Destinations section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = localizedString("mobile.telemetry_export"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onAddDestination, modifier = Modifier.testableWithHandler("btn_telemetry_add") { onAddDestination() }) {
                        Icon(
                            imageVector = CIRISIcons.add,
                            contentDescription = localizedString("mobile.common_create"),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            val destinationsFailure = telemetryData.destinationsFailure
            if (destinationsFailure != null) {
                // The destinations read failed: say so, instead of "no export
                // destinations", which would tell an owner nothing is leaving
                // when this screen simply could not ask (CSD-030).
                item {
                    ReadFailureBlock(
                        failure = destinationsFailure,
                        tagPrefix = "telemetry_destinations",
                        refusedTag = "state_telemetry_destinations__refused",
                        notOnThisNode = localizedString("mobile.telemetry_not_on_this_node"),
                        inline = true,
                    )
                }
            } else if (exportDestinations.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Text(
                            text = localizedString("mobile.telemetry_no_export"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp).testable("telemetry_destinations_empty")
                        )
                    }
                }
            } else {
                items(exportDestinations, key = { it.id }) { destination ->
                    ExportDestinationCard(
                        destination = destination,
                        testResult = if (testResult?.first == destination.id) testResult.second else null,
                        onEdit = { onEditDestination(destination) },
                        onDelete = { onDeleteDestination(destination.id) },
                        onToggle = { onToggleDestination(destination.id) },
                        onTest = { onTestDestination(destination.id) },
                        onClearTestResult = onClearTestResult
                    )
                }
            }
        }

        // Scrollbar (visible on desktop)
        LazyColumnScrollbar(
            listState = listState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

    // Add/Edit Destination Dialog
    if (showDestinationDialog) {
        ExportDestinationDialog(
            destination = editingDestination,
            onDismiss = onDismissDialog,
            onSave = onSaveDestination
        )
    }
}

@Composable
private fun ServicesOverviewCard(
    healthyServices: Int,
    totalServices: Int,
    cognitiveState: String?,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            // Services online
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "$healthyServices/$totalServices",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (healthyServices == totalServices)
                        SemanticColors.Default.success
                    else
                        SemanticColors.Default.warning,
                    modifier = Modifier.testable("stat_telemetry_services_online", "$healthyServices/$totalServices")
                )
                Text(
                    text = localizedString("mobile.telemetry_online"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Divider(
                modifier = Modifier
                    .height(60.dp)
                    .width(1.dp)
            )

            // Cognitive state
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = cognitiveState ?: NOT_READ,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = getCognitiveStateColor(cognitiveState ?: ""),
                    modifier = Modifier.testable("txt_telemetry_cognitive_state", cognitiveState ?: NOT_READ)
                )
                Text(
                    text = localizedString("mobile.telemetry_state"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun ResourceUsageCard(
    cpuPercent: Int,
    memoryMb: Int,
    diskUsedMb: Double?,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // CPU
            ResourceUsageRow(
                label = "CPU", // Keep English for technical term
                value = "$cpuPercent%",
                progress = cpuPercent / 100f,
                color = getUsageColor(cpuPercent),
                modifier = Modifier.testable("stat_telemetry_cpu", "$cpuPercent%")
            )

            // Memory (assume 4GB max)
            val memoryPercent = (memoryMb * 100 / 4096).coerceIn(0, 100)
            ResourceUsageRow(
                label = "Memory", // Keep English for technical term
                value = "$memoryMb MB",
                progress = memoryPercent / 100f,
                color = getUsageColor(memoryPercent),
                modifier = Modifier.testable("stat_telemetry_memory", "$memoryMb MB")
            )

            // Disk — only when the read carried it. `/v1/telemetry/overview`
            // does not, and a "0 MB" row is a measurement nobody took.
            if (diskUsedMb != null) {
            val diskGb = diskUsedMb / 1024.0
            val diskPercent = ((diskUsedMb / 10240.0) * 100).toInt().coerceIn(0, 100)
            ResourceUsageRow(
                label = "Disk", // Keep English for technical term
                value = if (diskGb >= 1.0) "${((diskGb * 10).toInt() / 10.0)} GB" else "${diskUsedMb.toInt()} MB",
                progress = diskPercent / 100f,
                color = getUsageColor(diskPercent)
            )
            }
        }
    }
}

@Composable
private fun ResourceUsageRow(
    label: String,
    value: String,
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = color
            )
        }
        LinearProgressIndicator(
            progress = progress.coerceIn(0f, 1f),
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@Composable
private fun ActivityMetricsCard(
    messagesProcessed: Int,
    tasksCompleted: Int,
    errors: Int,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricRow("Messages Processed", messagesProcessed.toString(), modifier = Modifier.testable("stat_telemetry_messages", messagesProcessed.toString())) // Keep English for technical term
            MetricRow("Tasks Completed", tasksCompleted.toString(), modifier = Modifier.testable("stat_telemetry_tasks", tasksCompleted.toString())) // Keep English for technical term
            MetricRow(
                "Errors", // Keep English for technical term
                errors.toString(),
                valueColor = if (errors > 0) SemanticColors.Default.error else Color.Unspecified,
                modifier = Modifier.testable("stat_telemetry_errors", errors.toString())
            )
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
    valueColor: Color = Color.Unspecified,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = valueColor
        )
    }
}

@Composable
private fun ServiceHealthRow(
    item: ServiceHealthItem,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth().testable("row_telemetry_health.${item.name}", item.status)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Status dot
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(
                        if (item.healthy) SemanticColors.Default.success else SemanticColors.Default.error
                    )
            )

            // Service name
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )

            // Status
            Text(
                text = item.status,
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.healthy)
                    SemanticColors.Default.success
                else
                    SemanticColors.Default.error
            )
        }
    }
}

// Export Destination Composables

@Composable
private fun ExportDestinationCard(
    destination: ExportDestination,
    testResult: TestResult?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggle: () -> Unit,
    onTest: () -> Unit,
    onClearTestResult: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth().testable("row_telemetry_destination.${destination.id}", destination.name),
        colors = CardDefaults.cardColors(
            containerColor = if (destination.enabled)
                MaterialTheme.colorScheme.surface
            else
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header row with toggle and name
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = destination.enabled,
                        onCheckedChange = { onToggle() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SemanticColors.Default.success,
                            checkedTrackColor = SemanticColors.Default.success.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.testableWithHandler(
                            if (destination.enabled) "btn_telemetry_disable.${destination.id}" else "btn_telemetry_enable.${destination.id}"
                        ) { onToggle() }
                    )
                    Column {
                        Text(
                            text = destination.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (destination.enabled)
                                MaterialTheme.colorScheme.onSurface
                            else
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                        Text(
                            text = destination.endpoint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testable("txt_telemetry_destination_endpoint.${destination.id}", destination.endpoint)
                        )
                    }
                }
            }

            // Signal chips and format badge
            Row(
                modifier = Modifier.fillMaxWidth()
                    .testableResting("chip_telemetry_destination_signals.${destination.id}", destination.signals.joinToString { it.name }),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                destination.signals.forEach { signal ->
                    SuggestionChip(
                        onClick = {},
                        label = {
                            Text(
                                text = signal.name,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        modifier = Modifier.height(28.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.testableResting("chip_telemetry_destination_format.${destination.id}", destination.format.name)
                ) {
                    Text(
                        text = destination.format.name,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Test result (if any)
            testResult?.let { result ->
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (result.success)
                        SemanticColors.Default.success.copy(alpha = 0.1f)
                    else
                        SemanticColors.Default.error.copy(alpha = 0.1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testableClickable("btn_telemetry_clear_test.${destination.id}") { onClearTestResult() }
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (result.success) SemanticColors.Default.success
                                    else SemanticColors.Default.error
                                )
                        )
                        Text(
                            text = result.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (result.success)
                                SemanticColors.Default.success
                            else
                                SemanticColors.Default.error,
                            modifier = Modifier.testable("txt_telemetry_test_result.${destination.id}", result.message)
                        )
                        result.latencyMs?.let { latency ->
                            Text(
                                text = "(${latency.toInt()}ms)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Actions row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onTest, modifier = Modifier.testableWithHandler("btn_telemetry_test.${destination.id}") { onTest() }) {
                    Icon(
                        imageVector = CIRISIcons.play,
                        contentDescription = "Test", // Keep English for accessibility
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.testableWithHandler("btn_telemetry_edit.${destination.id}") { onEdit() }) {
                    Icon(
                        imageVector = CIRISIcons.edit,
                        contentDescription = localizedString("mobile.common_edit"),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.testableWithHandler("btn_telemetry_delete.${destination.id}") { onDelete() }) {
                    Icon(
                        imageVector = CIRISIcons.delete,
                        contentDescription = localizedString("mobile.common_delete"),
                        tint = SemanticColors.Default.error
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportDestinationDialog(
    destination: ExportDestination?,
    onDismiss: () -> Unit,
    onSave: (ExportDestinationCreate) -> Unit
) {
    var name by remember { mutableStateOf(destination?.name ?: "") }
    var endpoint by remember { mutableStateOf(destination?.endpoint ?: "") }
    var format by remember { mutableStateOf(destination?.format ?: ExportFormat.OTLP) }
    var signals by remember { mutableStateOf(destination?.signals ?: listOf(SignalType.METRICS)) }
    var authType by remember { mutableStateOf(destination?.authType ?: AuthType.NONE) }
    var authValue by remember { mutableStateOf("") } // Don't pre-fill auth values
    var authHeader by remember { mutableStateOf(destination?.authHeader ?: "") }
    var intervalSeconds by remember { mutableStateOf(destination?.intervalSeconds?.toString() ?: "60") }
    var enabled by remember { mutableStateOf(destination?.enabled ?: true) }

    var formatExpanded by remember { mutableStateOf(false) }
    var authTypeExpanded by remember { mutableStateOf(false) }

    val isValid = name.isNotBlank() && endpoint.isNotBlank() && signals.isNotEmpty()

    /** What Save sends: the form as it stands. */
    fun filled(): ExportDestinationCreate {
        // Only what the chosen type's own fields show is sent (exportAuthFor): a credential left
        // in a hidden field after the type changed to None never leaves the app.
        val (sentValue, sentHeader) = ai.ciris.mobile.shared.models.exportAuthFor(authType, authValue, authHeader)
        return ExportDestinationCreate(
            name = name,
            endpoint = endpoint,
            format = format,
            signals = signals,
            authType = authType,
            authValue = sentValue,
            authHeader = sentHeader,
            intervalSeconds = intervalSeconds.toIntOrNull() ?: 60,
            enabled = enabled
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testable("card_telemetry_form"),
        title = {
            Text(if (destination == null) localizedString("mobile.common_create") + " " + localizedString("mobile.telemetry_export") else localizedString("mobile.common_edit") + " " + localizedString("mobile.telemetry_export"))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableVerticalScroll(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Name field
                rememberTextInputDriver("input_telemetry_name", name) { name = it }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(localizedString("mobile.telemetry_name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testable("input_telemetry_name", name)
                )

                // Endpoint field
                rememberTextInputDriver("input_telemetry_endpoint", endpoint) { endpoint = it }
                OutlinedTextField(
                    value = endpoint,
                    onValueChange = { endpoint = it },
                    label = { Text(localizedString("mobile.telemetry_endpoint")) },
                    placeholder = { Text("https://otlp.example.com/v1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testable("input_telemetry_endpoint", endpoint)
                )

                // Format dropdown
                ExposedDropdownMenuBox(
                    expanded = formatExpanded,
                    onExpandedChange = { formatExpanded = it }
                ) {
                    OutlinedTextField(
                        value = format.name,
                        onValueChange = {},
                        label = { Text(localizedString("mobile.telemetry_format")) },
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = formatExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                            .testableWithHandler("opt_telemetry_format") { formatExpanded = !formatExpanded }
                            .testable("opt_telemetry_format", format.name)
                    )
                    ExposedDropdownMenu(
                        expanded = formatExpanded,
                        onDismissRequest = { formatExpanded = false }
                    ) {
                        ExportFormat.entries.forEach { f ->
                            DropdownMenuItem(
                                text = { Text(f.name) },
                                onClick = {
                                    format = f
                                    formatExpanded = false
                                },
                                modifier = Modifier.testableWithHandler("opt_telemetry_format.${f.name.lowercase()}") {
                                    format = f
                                    formatExpanded = false
                                }
                            )
                        }
                    }
                }

                // Signals checkboxes
                Text(
                    text = localizedString("mobile.telemetry_signals"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SignalType.entries.forEach { signal ->
                    val pick = signalsPick(signal, signals)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = signal in signals,
                            onCheckedChange = { checked ->
                                signals = if (checked) signals + signal else signals - signal
                            },
                            modifier = if (pick == null) Modifier else Modifier.testableWithHandler("opt_telemetry_signals.$pick") {
                                signals = if (signal in signals) signals - signal else signals + signal
                            }
                        )
                        Text(signal.name)
                    }
                }

                // Auth type dropdown
                ExposedDropdownMenuBox(
                    expanded = authTypeExpanded,
                    onExpandedChange = { authTypeExpanded = it }
                ) {
                    OutlinedTextField(
                        value = authType.name,
                        onValueChange = {},
                        label = { Text(localizedString("mobile.telemetry_auth_type")) },
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = authTypeExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                            .testableWithHandler("opt_telemetry_auth_type") { authTypeExpanded = !authTypeExpanded }
                            .testable("opt_telemetry_auth_type", authType.name)
                    )
                    ExposedDropdownMenu(
                        expanded = authTypeExpanded,
                        onDismissRequest = { authTypeExpanded = false }
                    ) {
                        AuthType.entries.forEach { a ->
                            DropdownMenuItem(
                                text = { Text(a.name) },
                                onClick = {
                                    authType = a
                                    authTypeExpanded = false
                                },
                                modifier = Modifier.testableWithHandler("opt_telemetry_auth_type.${a.name.lowercase()}") {
                                    authType = a
                                    authTypeExpanded = false
                                }
                            )
                        }
                    }
                }

                // Auth fields (conditional). The credential can be typed by a test and is never read back to one.
                if (authType != AuthType.NONE) {
                    rememberInputSinks("input_telemetry_secret", sensitive = true)
                    rememberTextInputDriver("input_telemetry_secret", authValue) { authValue = it }
                }
                when (authType) {
                    AuthType.BEARER -> {
                        OutlinedTextField(
                            value = authValue,
                            onValueChange = { authValue = it },
                            label = { Text(localizedString("mobile.telemetry_bearer")) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth().testable("input_telemetry_secret")
                        )
                    }
                    AuthType.BASIC -> {
                        OutlinedTextField(
                            value = authValue,
                            onValueChange = { authValue = it },
                            label = { Text(localizedString("mobile.telemetry_credentials")) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth().testable("input_telemetry_secret")
                        )
                    }
                    AuthType.HEADER -> {
                        rememberTextInputDriver("input_telemetry_header", authHeader) { authHeader = it }
                        OutlinedTextField(
                            value = authHeader,
                            onValueChange = { authHeader = it },
                            label = { Text(localizedString("mobile.telemetry_header_name")) },
                            placeholder = { Text("X-API-Key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testable("input_telemetry_header", authHeader)
                        )
                        OutlinedTextField(
                            value = authValue,
                            onValueChange = { authValue = it },
                            label = { Text(localizedString("mobile.telemetry_header_value")) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth().testable("input_telemetry_secret")
                        )
                    }
                    AuthType.NONE -> {}
                }

                // Interval field
                rememberTextInputDriver("input_telemetry_interval", intervalSeconds) { intervalSeconds = it.filter { c -> c.isDigit() } }
                OutlinedTextField(
                    value = intervalSeconds,
                    onValueChange = { intervalSeconds = it.filter { c -> c.isDigit() } },
                    label = { Text(localizedString("mobile.telemetry_interval")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testable("input_telemetry_interval", intervalSeconds)
                )

                // Enabled switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(localizedString("mobile.common_enabled"))
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        modifier = Modifier.testableWithHandler(
                            if (enabled) "opt_telemetry_enabled.false" else "opt_telemetry_enabled.true"
                        ) { enabled = !enabled }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(filled()) },
                enabled = isValid,
                modifier = Modifier.testableWithHandler(
                    if (destination == null) "btn_telemetry_save" else "btn_telemetry_save_changes",
                    enabled = isValid
                ) { onSave(filled()) }
            ) {
                Text(localizedString("mobile.common_save"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testableWithHandler("btn_telemetry_cancel") { onDismiss() }) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}

// Helper functions

/**
 * What `state_telemetry_reading` says (CSD-030): the overview's read, by what is held of it.
 */
private fun telemetryReadingState(data: TelemetryData, isLoading: Boolean): String = when {
    isLoading -> "loading"
    data.readFailure != null -> data.readFailure.stateWord()
    data.hasReading -> "populated"
    else -> "loading"
}

/**
 * What `state_telemetry_destinations` says (CSD-030). Both reads are asked as the screen opens and by Refresh, and this
 * screen is told only of the overview's: with nothing held of either, the destinations have not been answered.
 */
private fun telemetryDestinationsState(data: TelemetryData, isLoading: Boolean, destinations: List<ExportDestination>): String = when {
    isLoading -> "loading"
    data.destinationsFailure != null -> data.destinationsFailure.stateWord()
    destinations.isNotEmpty() -> "populated"
    !data.hasReading && data.readFailure == null -> "loading"
    else -> "empty"
}

/** The option of `signals` (CSD-030) that these ticked boxes are. */
private fun signalsOption(ticked: List<SignalType>): String = when {
    ticked.isEmpty() -> "none"
    SignalType.TRACES in ticked -> "with_traces"
    else -> "without_traces"
}

/** The option a press of this box picks; null where that changes none, or where a box above it picks the same. */
private fun signalsPick(signal: SignalType, ticked: List<SignalType>): String? {
    fun after(s: SignalType) = signalsOption(if (s in ticked) ticked - s else ticked + s)
    val pick = after(signal)
    return pick.takeIf { it != signalsOption(ticked) && SignalType.entries.first { s -> after(s) == pick } == signal }
}

private fun getCognitiveStateColor(state: String): Color {
    val semantic = SemanticColors.Default
    return when (state.uppercase()) {
        "WORK" -> semantic.success
        "PLAY" -> semantic.info
        "SOLITUDE", "DREAM" -> semantic.warning
        "WAKEUP", "SHUTDOWN" -> Color(0xFFF97316) // Orange for transitional states
        else -> Color.Gray
    }
}

private fun getUsageColor(percent: Int): Color {
    val semantic = SemanticColors.Default
    return when {
        percent < 50 -> semantic.success
        percent < 80 -> semantic.warning
        else -> semantic.error
    }
}

// Data classes

/**
 * Telemetry data model
 * Matches SystemOverviewData from TelemetryFragment.kt
 */
data class TelemetryData(
    val healthyServices: Int = 0,
    val totalServices: Int = 0,
    /** Null when the read did not carry it — never a default "WORK" (CSD-030). */
    val cognitiveState: String? = null,
    val cpuPercent: Int = 0,
    val memoryMb: Int = 0,
    /** Null = not carried by the read; the row is not drawn. */
    val diskUsedMb: Double? = null,
    val messagesProcessed24h: Int = 0,
    val tasksCompleted24h: Int = 0,
    val errors24h: Int = 0,
    val serviceHealthItems: List<ServiceHealthItem> = emptyList(),
    /** True only when the fields above came from a successful read. */
    val hasReading: Boolean = false,
    /** Why the last overview read produced no reading; null after a success. */
    val readFailure: ReadFailure? = null,
    /** Why the export-destinations read failed; null when it succeeded. */
    val destinationsFailure: ReadFailure? = null,
)

data class ServiceHealthItem(
    val name: String,
    val healthy: Boolean,
    val status: String
)
