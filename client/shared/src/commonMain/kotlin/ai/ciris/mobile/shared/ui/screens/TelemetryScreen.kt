package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.AuthType
import ai.ciris.mobile.shared.models.ExportDestination
import ai.ciris.mobile.shared.models.ExportDestinationCreate
import ai.ciris.mobile.shared.models.ExportFormat
import ai.ciris.mobile.shared.models.SignalType
import ai.ciris.mobile.shared.platform.rememberInputSinks
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.LazyColumnScrollbar
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.viewmodels.DestinationTest
import ai.ciris.mobile.shared.viewmodels.DestinationWrite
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
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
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
    /** The destinations' read is out: nothing of an earlier answer is drawn, and nothing says "none" (CSD/5 L3). */
    destinationsLoading: Boolean = false,
    /** A write to a destination is out: what the list holds is about to be read again. */
    writing: Boolean = false,
    /** What the last write came to when it did not land. */
    writeOutcome: DestinationWrite? = null,
    showDestinationDialog: Boolean = false,
    editingDestination: ExportDestination? = null,
    /** The destination whose test is out. */
    testing: String? = null,
    testResult: DestinationTest? = null,
    onAddDestination: () -> Unit = {},
    onEditDestination: (ExportDestination) -> Unit = {},
    onDeleteDestination: (String) -> Unit = {},
    onSetDestinationEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onTestDestination: (String) -> Unit = {},
    onSaveDestination: (ExportDestinationCreate) -> Unit = {},
    /** The person starts the next act: the last one's line goes. */
    onClearWriteOutcome: () -> Unit = {},
    onDismissDialog: () -> Unit = {},
    onClearTestResult: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val reading = telemetryReadingState(telemetryData, isLoading)
    val destinationsState = telemetryDestinationsState(telemetryData, exportDestinations, out = destinationsLoading || writing)

    // The sheet before a destination is turned on or deleted. It is about a row: it goes with the row.
    var asking by remember { mutableStateOf<DestinationAsk?>(null) }
    val asked = asking?.let { ask -> exportDestinations.firstOrNull { it.id == ask.destinationId } }
        ?.takeIf { destinationsState == "populated" && !showDestinationDialog }
    LaunchedEffect(asked == null) { if (asked == null) asking = null }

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
                actions = { RefreshAction("btn_telemetry_refresh", isLoading, onRefresh) },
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
                    .testable("state_telemetry_reading", reading)
                    .testable("state_telemetry_destinations", destinationsState),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            // No reading, no metrics. A failed or absent read used to render
            // TelemetryData() — 0/0 services, 0% CPU, 0 MB, cognitive state
            // WORK — which is a positive claim of health about an agent nobody
            // reached (CSD-030, CSD/3 §2.2). The export section below still
            // renders: it is its own read with its own failure. While a read the
            // person or the opening asked for is out, neither the last answer
            // nor the last failure stands as this one's (CSD/5 L3).
            val failure = telemetryData.readFailure
            if (reading == "loading") {
                item {
                    StateBlock(state = ListState.Loading, tag = "telemetry_loading")
                }
            } else if (failure != null) {
                item {
                    ReadFailureBlock(
                        failure = failure,
                        tagPrefix = "telemetry",
                        refusedTag = "state_telemetry_reading__refused",
                        notOnThisNode = localizedString("mobile.telemetry_not_on_this_node"),
                    )
                }
            }

            if (reading == "populated") {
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
                    errors = telemetryData.errors24h,
                    tokens = telemetryData.tokens24h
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
            } // populated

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
                    // Only once the list was answered: a form nobody can save is not offered to a role below
                    // ADMIN, on a stopped AI assistant, or before the list is known (CSD/5 L5).
                    if (destinationsState == "populated" || destinationsState == "empty") {
                        IconButton(
                            onClick = onAddDestination,
                            modifier = Modifier.testableWithHandler("btn_telemetry_add") { onAddDestination() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.add,
                                contentDescription = localizedString("mobile.common_create"),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // What the last write came to, when it did not land and no form is open to say it.
            if (writeOutcome != null && !showDestinationDialog) {
                item {
                    WriteOutcomeLine(
                        text = writeOutcomeWords(writeOutcome),
                        tag = if (writeOutcome is DestinationWrite.Declined) "txt_telemetry_write_declined" else "txt_telemetry_write_unknown"
                    )
                }
            }

            val destinationsFailure = telemetryData.destinationsFailure
            if (destinationsState == "loading") {
                item {
                    StateBlock(state = ListState.Loading, tag = "state_telemetry_destinations__loading", inline = true)
                }
            } else if (destinationsFailure != null) {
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
                        testing = testing != null, // one test at a time: while it is out no row's is sent
                        testResult = testResult?.takeIf { it.destinationId == destination.id },
                        onEdit = { onEditDestination(destination) },
                        onDelete = {
                            onClearWriteOutcome()
                            asking = DestinationAsk.Delete(destination.id)
                        },
                        onEnable = {
                            onClearWriteOutcome()
                            asking = DestinationAsk.Enable(destination.id)
                        },
                        onDisable = { onSetDestinationEnabled(destination.id, false) },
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
            writing = writing,
            declined = writeOutcome as? DestinationWrite.Declined,
            onClearWriteOutcome = onClearWriteOutcome,
            onDismiss = onDismissDialog,
            onSave = onSaveDestination
        )
    }

    if (asked != null) when (asking) {
        is DestinationAsk.Enable -> ConfirmSheet(
            title = localizedString("mobile.telemetry_confirm_enable", mapOf("name" to asked.name)),
            facts = listOf(
                ConfirmFact(localizedString("mobile.telemetry_endpoint"), destinationWords(asked.endpoint, asked.format, asked.intervalSeconds)),
                ConfirmFact(localizedString("mobile.telemetry_signals"), signalWords(asked.signals).joinToString()),
                ConfirmFact(
                    localizedString("mobile.telemetry_auth_type"),
                    credentialWords(asked.authType, asked.authHeader, if (asked.authValue != null) CREDENTIAL_SET else localizedString("mobile.common_none"))
                ),
            ),
            note = egressNote(asked.signals, on = true),
            confirmLabel = localizedString("mobile.telemetry_turn_on"),
            onConfirm = {
                asking = null
                onSetDestinationEnabled(asked.id, true)
            },
            onDismiss = { asking = null },
            tagPrefix = "telemetry_confirm_enable",
        )
        is DestinationAsk.Delete -> ConfirmSheet(
            title = localizedString("adapters.connector_remove_title", mapOf("name" to asked.name)),
            facts = listOf(
                ConfirmFact(
                    localizedString("mobile.consent_withdraw_fact_stops"),
                    localizedString("mobile.telemetry_delete_stops") // of this destination: another one may send to the same address
                ),
                ConfirmFact(
                    localizedString("mobile.telemetry_auth_type"),
                    if (asked.authValue != null) credentialWords(asked.authType, asked.authHeader, localizedString("mobile.telemetry_delete_credential"))
                    else localizedString("mobile.common_none")
                ),
                ConfirmFact(localizedString("nav.stop.fact_keeps_label"), localizedString("mobile.telemetry_sent_stays")),
            ),
            confirmLabel = localizedString("mobile.common_remove"),
            onConfirm = {
                asking = null
                onDeleteDestination(asked.id)
            },
            onDismiss = { asking = null },
            destructive = true,
            tagPrefix = "telemetry_confirm_delete",
        )
        null -> {}
    }
}

/** What a row was asked to do that is sent only from its sheet (CSD/5 L6). */
private sealed interface DestinationAsk {
    val destinationId: String

    data class Enable(override val destinationId: String) : DestinationAsk
    data class Delete(override val destinationId: String) : DestinationAsk
}

/** A credential that is set, never its value. */
private const val CREDENTIAL_SET = "\u2022\u2022\u2022\u2022\u2022\u2022"

/** Where a destination sends, in which format and how often. */
@Composable
private fun destinationWords(endpoint: String, format: ExportFormat, intervalSeconds: Int): String =
    "$endpoint\n${localizedString("mobile.telemetry_format")}: ${format.name}\n${localizedString("mobile.telemetry_interval")}: $intervalSeconds"

/** A signal in the person's words: traces by what they are, not by their technical name (#686). */
@Composable
private fun signalWord(signal: SignalType): String = when (signal) {
    SignalType.METRICS -> localizedString("mobile.adapter_metrics")
    SignalType.LOGS -> localizedString("mobile.nav_logs")
    SignalType.TRACES -> localizedString("mobile.telemetry_signal_traces")
}

@Composable
private fun signalWords(signals: List<SignalType>): List<String> = signals.map { signalWord(it) }

@Composable
private fun authTypeWord(type: AuthType): String = when (type) {
    AuthType.NONE -> localizedString("mobile.common_none")
    AuthType.BEARER -> localizedString("mobile.telemetry_bearer")
    AuthType.BASIC -> localizedString("mobile.telemetry_credentials")
    AuthType.HEADER -> localizedString("mobile.telemetry_auth_header")
}

/** The credential's kind, with its header's name where it has one, and under it [what] happens to it. Never its value. */
@Composable
private fun credentialWords(type: AuthType, header: String?, what: String?): String {
    val kind = authTypeWord(type) + if (type == AuthType.HEADER && !header.isNullOrBlank()) ": ${header.trim()}" else ""
    return if (what == null || (type == AuthType.NONE && what == localizedString("mobile.common_none"))) kind else "$kind\n$what"
}

/**
 * What the person must have read before a destination is saved or turned on: what traces hold, when they are among what
 * is sent (#686), and that nothing that was sent comes back, or that nothing is sent while it is off.
 */
@Composable
private fun egressNote(signals: List<SignalType>, on: Boolean): String = listOfNotNull(
    if (SignalType.TRACES in signals) localizedString("mobile.telemetry_traces_warning") else null,
    if (on) localizedString("mobile.telemetry_sent_stays") else localizedString("mobile.telemetry_saved_off"),
).joinToString("\n\n")

@Composable
private fun writeOutcomeWords(outcome: DestinationWrite): String = when (outcome) {
    is DestinationWrite.Declined ->
        if (outcome.form) localizedString("mobile.telemetry_form_not_accepted")
        else outcome.because ?: localizedString("mobile.telemetry_declined")
    DestinationWrite.Unknown -> localizedString("mobile.invites_no_answer")
}

@Composable
private fun WriteOutcomeLine(text: String, tag: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.fillMaxWidth().testable(tag, text)
    )
}

@Composable
private fun ServicesOverviewCard(
    healthyServices: Int?,
    totalServices: Int?,
    cognitiveState: String?,
    modifier: Modifier = Modifier
) {
    val online = if (healthyServices != null && totalServices != null) "$healthyServices/$totalServices" else NOT_READ
    val state = cognitiveStateWord(cognitiveState)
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
                    text = online,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    // All of none is no health: only counted services are judged.
                    color = when {
                        healthyServices == null || totalServices == null || totalServices == 0 -> MaterialTheme.colorScheme.onPrimaryContainer
                        healthyServices == totalServices -> SemanticColors.Default.success
                        else -> SemanticColors.Default.warning
                    },
                    modifier = Modifier.testable("stat_telemetry_services_online", online)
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
                    text = state,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = getCognitiveStateColor(cognitiveState ?: ""),
                    modifier = Modifier.testable("txt_telemetry_cognitive_state", state)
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
    cpuPercent: Int?,
    memoryMb: Double?,
    diskUsedMb: Double?,
    modifier: Modifier = Modifier
) {
    val cpu = percentWord(cpuPercent)
    val memory = megabytesWord(memoryMb)
    val disk = diskWord(diskUsedMb)
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ResourceUsageRow(
                label = localizedString("mobile.telemetry_cpu_usage"),
                value = cpu,
                percent = cpuPercent,
                modifier = Modifier.testable("stat_telemetry_cpu", cpu)
            )

            // Memory and disk come without their total, so there is no share of it to draw a bar or a colour from.
            ResourceUsageRow(
                label = localizedString("mobile.telemetry_memory_usage"),
                value = memory,
                percent = null,
                modifier = Modifier.testable("stat_telemetry_memory", memory)
            )

            ResourceUsageRow(
                label = localizedString("mobile.system_disk"),
                value = disk,
                percent = null,
                modifier = Modifier.testable("stat_telemetry_disk", disk)
            )
        }
    }
}

@Composable
private fun ResourceUsageRow(
    label: String,
    value: String,
    /** The share in use, when it was sent: the bar and its colour. */
    percent: Int?,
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
                color = if (percent != null) getUsageColor(percent) else Color.Unspecified
            )
        }
        if (percent != null) LinearProgressIndicator(
            progress = (percent / 100f).coerceIn(0f, 1f),
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
            color = getUsageColor(percent),
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@Composable
private fun ActivityMetricsCard(
    messagesProcessed: Int?,
    tasksCompleted: Int?,
    errors: Int?,
    tokens: Long?,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricRow(localizedString("mobile.telemetry_messages_24h"), countWord(messagesProcessed), modifier = Modifier.testable("stat_telemetry_messages", countWord(messagesProcessed)))
            MetricRow(localizedString("mobile.telemetry_tasks_24h"), countWord(tasksCompleted), modifier = Modifier.testable("stat_telemetry_tasks", countWord(tasksCompleted)))
            MetricRow(
                localizedString("mobile.telemetry_errors_24h"),
                countWord(errors),
                valueColor = if (errors != null && errors > 0) SemanticColors.Default.error else Color.Unspecified,
                modifier = Modifier.testable("stat_telemetry_errors", countWord(errors))
            )
            MetricRow(localizedString("mobile.telemetry_tokens_24h"), countWord(tokens), modifier = Modifier.testable("stat_telemetry_tokens_24h", countWord(tokens)))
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
    // Healthy and degraded are the AI assistant's own verdicts; a count of messages or tasks is nobody's.
    val color = when (item.healthy) {
        true -> SemanticColors.Default.success
        false -> SemanticColors.Default.error
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Card(modifier = modifier.fillMaxWidth().testable("row_telemetry_health.${item.id}", item.count.toString())) {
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
                    .background(color)
            )

            // What is counted
            Text(
                text = when (item.id) {
                    "healthy" -> localizedString("mobile.services_healthy")
                    "degraded" -> localizedString("mobile.services_degraded")
                    "messages" -> localizedString("mobile.telemetry_messages_24h")
                    "tasks" -> localizedString("mobile.telemetry_tasks_24h")
                    else -> localizedString("mobile.telemetry_errors_24h")
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )

            Text(
                text = item.count.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = color
            )
        }
    }
}

// Export Destination Composables

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportDestinationCard(
    destination: ExportDestination,
    testing: Boolean,
    testResult: DestinationTest?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onTest: () -> Unit,
    onClearTestResult: () -> Unit,
    modifier: Modifier = Modifier
) {
    // On opens the sheet, off is one step: the way out of the flow.
    val onSwitch = if (destination.enabled) onDisable else onEnable
    val signals = signalWords(destination.signals)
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
                        onCheckedChange = { onSwitch() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SemanticColors.Default.success,
                            checkedTrackColor = SemanticColors.Default.success.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.testableWithHandler(
                            if (destination.enabled) "btn_telemetry_disable.${destination.id}" else "btn_telemetry_enable.${destination.id}"
                        ) { onSwitch() }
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

            // Signal chips and format badge. They wrap: all three signals in words are wider than a phone.
            FlowRow(
                modifier = Modifier.fillMaxWidth()
                    .testableResting("chip_telemetry_destination_signals.${destination.id}", signals.joinToString()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // A chip is as tall as its words, which take two lines where the text is large. It is a label: a control's least height is not for it.
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                    signals.forEach { signal ->
                        SuggestionChip(
                            onClick = {},
                            label = {
                                Text(
                                    text = signal,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.heightIn(min = 28.dp)
                        )
                    }
                }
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

            // The last test's outcome: what the endpoint did, or that the AI assistant said no, or nothing, to the test
            testResult?.let { outcome ->
                val answered = (outcome as? DestinationTest.Answered)?.result
                val passed = answered?.success == true
                val color = if (passed) SemanticColors.Default.success else SemanticColors.Default.error
                val words = when (outcome) {
                    is DestinationTest.Answered -> outcome.result.message
                    is DestinationTest.Declined -> outcome.because ?: localizedString("mobile.telemetry_declined")
                    is DestinationTest.Unknown -> localizedString("mobile.invites_no_answer")
                }
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = color.copy(alpha = 0.1f),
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
                                .background(color)
                        )
                        Text(
                            text = words,
                            style = MaterialTheme.typography.bodySmall,
                            color = color,
                            modifier = Modifier.weight(1f, fill = false).testable("txt_telemetry_test_result.${destination.id}", words)
                        )
                        answered?.latencyMs?.let { latency ->
                            Text(
                                text = localizedString("mobile.runtime_time", mapOf("ms" to latency.toInt().toString())),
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
                if (testing) {
                    val reason = localizedString("mobile.state_loading")
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("btn_telemetry_test__reason.${destination.id}", reason)
                    )
                }
                IconButton(onClick = onTest, modifier = Modifier.testableWithHandler("btn_telemetry_test.${destination.id}", enabled = !testing) { onTest() }, enabled = !testing) {
                    Icon(
                        imageVector = CIRISIcons.play,
                        contentDescription = localizedString("adapters.connector_test"),
                        tint = if (testing) LocalContentColor.current else MaterialTheme.colorScheme.primary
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
    /** The save is out: a second press sends nothing. */
    writing: Boolean,
    /** The AI assistant's no to the last save: the form stays open to be put right. */
    declined: DestinationWrite.Declined?,
    onClearWriteOutcome: () -> Unit,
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

    // What Save waits for, by the names of the fields: nothing that is not on the form is filled in for the person. The
    // AI assistant takes a custom header without a name, keeps the last one on an edit, and can't test one that never had any.
    val interval = intervalSeconds.toIntOrNull()
    val missing = listOfNotNull(
        localizedString("mobile.telemetry_name").takeIf { name.isBlank() },
        localizedString("mobile.telemetry_endpoint").takeIf { endpoint.isBlank() },
        localizedString("mobile.telemetry_signals").takeIf { signals.isEmpty() },
        localizedString("mobile.telemetry_header_name").takeIf { authType == AuthType.HEADER && authHeader.isBlank() },
        localizedString("mobile.telemetry_interval").takeIf { interval == null },
    )
    val saveTag = if (destination == null) "btn_telemetry_save" else "btn_telemetry_save_changes"
    val saveReasonTag = if (destination == null) "btn_telemetry_save__reason" else "btn_telemetry_save_changes__reason"
    val saveOff = when {
        writing -> localizedString("mobile.state_loading")
        missing.isNotEmpty() -> "${localizedString("mobile.common_required")}: ${missing.joinToString()}"
        else -> null
    }

    // What the sheet shows, and what its confirm sends: the same.
    var saving by remember { mutableStateOf<ExportDestinationCreate?>(null) }

    /** The form as it stands, to the sheet. */
    fun ask() {
        if (interval == null) return
        // Only what the chosen type's own fields show is sent (exportAuthFor): a credential left
        // in a hidden field after the type changed to None never leaves the app.
        val (sentValue, sentHeader) = ai.ciris.mobile.shared.models.exportAuthFor(authType, authValue, authHeader)
        onClearWriteOutcome()
        saving = ExportDestinationCreate(
            name = name,
            endpoint = endpoint,
            format = format,
            signals = signals,
            authType = authType,
            authValue = sentValue,
            authHeader = sentHeader,
            intervalSeconds = interval,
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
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
                        Text(signalWord(signal))
                    }
                }
                // Said as soon as it is ticked, and again by the sheet before the save (#686).
                if (SignalType.TRACES in signals) {
                    val warning = localizedString("mobile.telemetry_traces_warning")
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testable("txt_telemetry_traces_warning", warning)
                    )
                }

                // Auth type dropdown
                ExposedDropdownMenuBox(
                    expanded = authTypeExpanded,
                    onExpandedChange = { authTypeExpanded = it }
                ) {
                    OutlinedTextField(
                        value = authTypeWord(authType),
                        onValueChange = {},
                        label = { Text(localizedString("mobile.telemetry_auth_type")) },
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = authTypeExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                            .testableWithHandler("opt_telemetry_auth_type") { authTypeExpanded = !authTypeExpanded }
                            .testable("opt_telemetry_auth_type", authTypeWord(authType))
                    )
                    ExposedDropdownMenu(
                        expanded = authTypeExpanded,
                        onDismissRequest = { authTypeExpanded = false }
                    ) {
                        AuthType.entries.forEach { a ->
                            DropdownMenuItem(
                                text = { Text(authTypeWord(a)) },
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
                // Outside the scroll, over the buttons: why Save is off, and what became of the last one.
                if (declined != null) WriteOutcomeLine(text = writeOutcomeWords(declined), tag = "txt_telemetry_form_declined")
                if (saveOff != null) Text(
                    text = saveOff,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable(saveReasonTag, saveOff)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { ask() },
                enabled = saveOff == null,
                modifier = Modifier.testableWithHandler(saveTag, enabled = saveOff == null) { ask() }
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

    saving?.let { save ->
        val stored = destination?.authValue != null
        ConfirmSheet(
            title = localizedString("mobile.telemetry_confirm_save", mapOf("name" to save.name)),
            facts = listOf(
                ConfirmFact(localizedString("mobile.telemetry_endpoint"), destinationWords(save.endpoint, save.format, save.intervalSeconds)),
                ConfirmFact(localizedString("mobile.telemetry_signals"), signalWords(save.signals).joinToString()),
                ConfirmFact(
                    localizedString("mobile.telemetry_auth_type"),
                    credentialWords(
                        save.authType, save.authHeader,
                        when {
                            save.authType == AuthType.NONE -> if (stored) localizedString("mobile.telemetry_credential_removed") else null
                            save.authValue != null -> CREDENTIAL_SET
                            stored -> localizedString("mobile.telemetry_credential_kept")
                            else -> localizedString("mobile.common_none")
                        }
                    )
                ),
            ),
            note = egressNote(save.signals, on = save.enabled),
            confirmLabel = localizedString("mobile.common_save"),
            onConfirm = {
                saving = null
                onSave(save)
            },
            onDismiss = { saving = null },
            tagPrefix = if (destination == null) "telemetry_confirm_create" else "telemetry_confirm_update",
        )
    }
}

// Helper functions

/**
 * What `state_telemetry_reading` says (CSD-030): the overview's read, by what is held of it.
 */
internal fun telemetryReadingState(data: TelemetryData, isLoading: Boolean): String = when {
    isLoading -> "loading"
    data.readFailure != null -> data.readFailure.stateWord()
    data.hasReading -> "populated"
    else -> "loading"
}

/**
 * What `state_telemetry_destinations` says (CSD-030): the destinations' own read. [out]: it, or a write that it is read
 * again after, is out. "None" only when a list with none in it was answered.
 */
internal fun telemetryDestinationsState(data: TelemetryData, destinations: List<ExportDestination>, out: Boolean): String = when {
    out -> "loading"
    data.destinationsFailure != null -> data.destinationsFailure.stateWord()
    !data.destinationsRead -> "loading"
    destinations.isNotEmpty() -> "populated"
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
    /** A null was not sent: drawn as "\u2014", never as a 0 (CSD/5 L4). */
    val healthyServices: Int? = null,
    val totalServices: Int? = null,
    /** Null when the read did not carry it — never a default "WORK" (CSD-030). */
    val cognitiveState: String? = null,
    val cpuPercent: Int? = null,
    val memoryMb: Double? = null,
    val diskUsedMb: Double? = null,
    val messagesProcessed24h: Int? = null,
    val tasksCompleted24h: Int? = null,
    val errors24h: Int? = null,
    val tokens24h: Long? = null,
    val serviceHealthItems: List<ServiceHealthItem> = emptyList(),
    /** True only when the fields above came from a successful read. */
    val hasReading: Boolean = false,
    /** Why the last overview read produced no reading; null after a success. */
    val readFailure: ReadFailure? = null,
    /** True only when the export-destinations read answered with a list, of none too. */
    val destinationsRead: Boolean = false,
    /** Why the export-destinations read failed; null when it succeeded. */
    val destinationsFailure: ReadFailure? = null,
)

/** One count under Service Health. [healthy]: the AI assistant's verdict in it, null where the count holds none. */
data class ServiceHealthItem(
    val id: String,
    val count: Int,
    val healthy: Boolean?
)
