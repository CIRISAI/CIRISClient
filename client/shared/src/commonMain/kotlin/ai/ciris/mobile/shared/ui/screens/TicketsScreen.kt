package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.api.SOPMetadataData
import ai.ciris.mobile.shared.api.TicketData
import ai.ciris.mobile.shared.api.TicketStatsData
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.viewmodels.TicketsFilter
import ai.ciris.mobile.shared.viewmodels.TicketsScreenState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * Tickets management screen for viewing and managing workflow tickets.
 *
 * Features:
 * - Ticket list with status, priority, and deadline
 * - Statistics summary (pending, in-progress, completed)
 * - Filtering by status and type
 * - Expandable ticket details
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketsScreen(
    state: TicketsScreenState,
    onRefresh: () -> Unit,
    onFilterChange: (TicketsFilter) -> Unit,
    onSelectTicket: (TicketData?) -> Unit,
    onNavigateBack: () -> Unit,
    onShowCreateDialog: (String) -> Unit = {},
    onHideCreateDialog: () -> Unit = {},
    onCreateTicket: (sop: String, email: String, userIdentifier: String?, notes: String?) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var showFilters by remember { mutableStateOf(false) }
    var expandedTicketId by remember { mutableStateOf<String?>(null) }

    // Create ticket dialog
    if (state.showCreateDialog && state.selectedSopForCreate != null) {
        val sopMetadata = state.sopMetadata[state.selectedSopForCreate]
        CreateTicketDialog(
            sop = state.selectedSopForCreate,
            sopMetadata = sopMetadata,
            isCreating = state.isCreatingTicket,
            onDismiss = onHideCreateDialog,
            onConfirm = { email, userIdentifier, notes ->
                onCreateTicket(state.selectedSopForCreate, email, userIdentifier, notes)
            }
        )
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_tickets")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_tickets_back") { onNavigateBack() }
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
                    TextButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testableClickable("btn_tickets_toggle_filters") { showFilters = !showFilters }
                    ) {
                        Text(
                            if (showFilters) localizedString("mobile.tickets_hide_filters") else localizedString("mobile.tickets_filters")
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isLoading,
                        modifier = Modifier.testableClickable("btn_tickets_refresh", enabled = !state.isLoading) { onRefresh() }
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = localizedString("mobile.common_refresh")
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("state_tickets_list", ticketsListState(state))
        ) {
            // Stats cards
            state.stats?.let { stats ->
                TicketStatsRow(stats = stats)
            }

            // Error message
            state.error?.let { error ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .testable("tickets_error", error),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Text(
                        text = error,
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            // Tickets list
            LazyColumn(
                // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                state = rememberTestableLazyListState(name = "tickets_list"),
                modifier = Modifier.fillMaxSize()
                    .testable("tickets_list")
                    .testable("state_tickets_request_types", requestTypesState(state)),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // The SOP profiles (one row per SOP the node supports) and the filters
                // are the list's first items, not blocks above it: above a list that
                // takes what is left they left a phone's list no height, with nothing
                // to scroll (the #427 pattern; check_scroll_reach.py).
                if (state.sopMetadata.isNotEmpty()) {
                    item(key = "sop_profiles") {
                        SOPProfilesSection(
                            sopMetadata = state.sopMetadata,
                            onCreateTicket = onShowCreateDialog
                        )
                    }
                }
                if (showFilters) {
                    item(key = "filters") {
                        TicketFiltersSection(
                            filter = state.filter,
                            supportedSops = state.supportedSops,
                            onFilterChange = onFilterChange
                        )
                    }
                }
                if (state.isLoading && state.tickets.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp)
                                .testable("tickets_loading"),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (state.showsEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp)
                                .testable("tickets_empty"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = localizedString("mobile.tickets_no_tickets"),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(state.tickets, key = { it.ticketId }) { ticket ->
                        TicketCard(
                            ticket = ticket,
                            isExpanded = expandedTicketId == ticket.ticketId,
                            onToggleExpand = {
                                val opening = expandedTicketId != ticket.ticketId
                                expandedTicketId = if (opening) ticket.ticketId else null
                                onSelectTicket(if (opening) ticket else null)
                            }
                        )
                    }
                }

                // Loading indicator at bottom
                if (state.isLoading && state.tickets.isNotEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                                .testable("tickets_loading"),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Which state the ticket list is in (CSD-013), by the conditions it is drawn by. A read that is out is loading, whatever rows are still drawn. */
private fun ticketsListState(state: TicketsScreenState): String = when {
    state.isLoading || state.isRefreshing -> "loading"
    state.error != null -> "error"
    state.showsEmpty() -> "empty"
    else -> "populated"
}

/**
 * Which state the processes are in (CSD-013). Their reads are out for as long as `isRefreshing` is set. The view model keeps nothing
 * of one that failed, so once the page has asked and holds no process this says `error`, whatever the answer was.
 */
private fun requestTypesState(state: TicketsScreenState): String = when {
    state.isRefreshing -> "loading"
    state.sopMetadata.isNotEmpty() -> "populated"
    state.isLoading || state.error != null || state.stats != null || state.tickets.isNotEmpty() || state.supportedSops.isNotEmpty() -> "error"
    else -> "idle"
}

@Composable
private fun TicketStatsRow(stats: TicketStatsData) {
    val semantic = SemanticColors.Default
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatCard(
            label = localizedString("mobile.tickets_stat_pending"),
            value = stats.pending.toString(),
            color = semantic.pending,
            modifier = Modifier.weight(1f).testable("stat_tickets_pending", stats.pending.toString())
        )
        StatCard(
            label = localizedString("mobile.tickets_stat_progress"),
            value = stats.inProgress.toString(),
            color = semantic.info,
            modifier = Modifier.weight(1f).testable("stat_tickets_in_progress", stats.inProgress.toString())
        )
        StatCard(
            label = localizedString("mobile.tickets_stat_completed"),
            value = stats.completed.toString(),
            color = semantic.success,
            modifier = Modifier.weight(1f).testable("stat_tickets_completed", stats.completed.toString())
        )
        if (stats.urgent > 0) {
            StatCard(
                label = localizedString("mobile.tickets_stat_urgent"),
                value = stats.urgent.toString(),
                color = semantic.error,
                modifier = Modifier.weight(1f).testable("stat_tickets_urgent", stats.urgent.toString())
            )
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = color.copy(alpha = 0.1f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TicketFiltersSection(
    filter: TicketsFilter,
    supportedSops: List<String>,
    onFilterChange: (TicketsFilter) -> Unit
) {
    var statusExpanded by remember { mutableStateOf(false) }
    var typeExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Status filter
            ExposedDropdownMenuBox(
                expanded = statusExpanded,
                onExpandedChange = { statusExpanded = it },
                modifier = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value = filter.status?.replaceFirstChar { it.uppercase() } ?: localizedString("mobile.tickets_all_status"),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(localizedString("mobile.filter_status")) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
                    modifier = Modifier.menuAnchor()
                        .testableWithHandler("opt_tickets_status_filter") { statusExpanded = !statusExpanded }
                        .testable("opt_tickets_status_filter", filter.status ?: "all")
                )
                ExposedDropdownMenu(
                    expanded = statusExpanded,
                    onDismissRequest = { statusExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.tickets_all_status")) },
                        onClick = {
                            onFilterChange(filter.copy(status = null))
                            statusExpanded = false
                        },
                        modifier = Modifier.testableWithHandler("opt_tickets_status_filter.all") {
                            onFilterChange(filter.copy(status = null))
                            statusExpanded = false
                        }
                    )
                    listOf("pending", "in_progress", "completed", "failed", "cancelled").forEach { status ->
                        DropdownMenuItem(
                            text = { Text(status.replace("_", " ").replaceFirstChar { it.uppercase() }) },
                            onClick = {
                                onFilterChange(filter.copy(status = status))
                                statusExpanded = false
                            },
                            modifier = Modifier.testableWithHandler("opt_tickets_status_filter.$status") {
                                onFilterChange(filter.copy(status = status))
                                statusExpanded = false
                            }
                        )
                    }
                }
            }

            // Type filter
            ExposedDropdownMenuBox(
                expanded = typeExpanded,
                onExpandedChange = { typeExpanded = it },
                modifier = Modifier.weight(1f)
            ) {
                OutlinedTextField(
                    value = filter.ticketType?.uppercase() ?: localizedString("mobile.tickets_all_types"),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(localizedString("mobile.filter_type")) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                    modifier = Modifier.menuAnchor()
                        .testableWithHandler("opt_tickets_type_filter") { typeExpanded = !typeExpanded }
                        .testable("opt_tickets_type_filter", filter.ticketType ?: "all")
                )
                ExposedDropdownMenu(
                    expanded = typeExpanded,
                    onDismissRequest = { typeExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(localizedString("mobile.tickets_all_types")) },
                        onClick = {
                            onFilterChange(filter.copy(ticketType = null))
                            typeExpanded = false
                        },
                        modifier = Modifier.testableWithHandler("opt_tickets_type_filter.all") {
                            onFilterChange(filter.copy(ticketType = null))
                            typeExpanded = false
                        }
                    )
                    listOf("dsar", "access", "delete", "export", "correct").forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type.uppercase()) },
                            onClick = {
                                onFilterChange(filter.copy(ticketType = type))
                                typeExpanded = false
                            },
                            modifier = Modifier.testableWithHandler("opt_tickets_type_filter.$type") {
                                onFilterChange(filter.copy(ticketType = type))
                                typeExpanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TicketCard(
    ticket: TicketData,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val id = ticket.ticketId
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable("row_tickets_ticket.$id", ticket.ticketId)
            .testableClickable(if (isExpanded) "btn_tickets_collapse.$id" else "btn_tickets_expand.$id") { onToggleExpand() },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Ticket ID
                    Text(
                        text = ticket.ticketId,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    // Urgent badge
                    if (ticket.isUrgent) {
                        Badge(
                            containerColor = SemanticColors.Default.error,
                            modifier = Modifier.testableResting("chip_tickets_ticket_urgent.$id", localizedString("mobile.tickets_urgent"))
                        ) {
                            Text(localizedString("mobile.tickets_urgent"), fontSize = 10.sp)
                        }
                    }
                }
                // Expand/collapse icon
                Icon(
                    imageVector = if (isExpanded) CIRISIcons.arrowUp else CIRISIcons.arrowDown,
                    contentDescription = if (isExpanded) localizedString("mobile.tickets_collapse") else localizedString("mobile.tickets_expand"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Status and type row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Status badge
                StatusBadge(status = ticket.status, tag = "chip_tickets_ticket_status.$id")
                // Type badge
                Badge(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.testableResting("chip_tickets_ticket_type.$id", ticket.displayType)
                ) {
                    Text(
                        text = ticket.displayType,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontSize = 12.sp
                    )
                }
                // SOP badge
                Badge(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.testableResting("chip_tickets_ticket_sop.$id", ticket.sop)
                ) {
                    Text(
                        text = ticket.sop,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Email
            Text(
                text = ticket.email,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("txt_tickets_ticket_email.$id", ticket.email)
            )

            // Submitted time
            val submitted = localizedString("mobile.tickets_submitted").replace("{date}", formatTimestamp(ticket.submittedAt))
            Text(
                text = submitted,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("txt_tickets_ticket_submitted.$id", submitted)
            )

            // Expanded details
            if (isExpanded) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))

                // Priority
                DetailRow(
                    label = localizedString("mobile.tickets_priority"),
                    value = ticket.priority.toString(),
                    modifier = Modifier.testable("txt_tickets_ticket_priority.$id", ticket.priority.toString())
                )

                // Deadline
                ticket.deadline?.let {
                    DetailRow(
                        label = localizedString("mobile.tickets_deadline_label"),
                        value = formatTimestamp(it),
                        modifier = Modifier.testable("txt_tickets_ticket_deadline.$id", formatTimestamp(it))
                    )
                }

                // User identifier
                ticket.userIdentifier?.let {
                    DetailRow(label = localizedString("mobile.tickets_user_id"), value = it)
                }

                // Last updated
                DetailRow(
                    label = localizedString("mobile.tickets_last_updated"),
                    value = formatTimestamp(ticket.lastUpdated),
                    modifier = Modifier.testable("txt_tickets_ticket_updated.$id", formatTimestamp(ticket.lastUpdated))
                )

                // Completed at
                ticket.completedAt?.let {
                    DetailRow(
                        label = localizedString("mobile.tickets_completed"),
                        value = formatTimestamp(it),
                        modifier = Modifier.testable("txt_tickets_ticket_completed.$id", formatTimestamp(it))
                    )
                }

                // Notes
                ticket.notes?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = localizedString("mobile.tickets_notes"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Automated badge
                if (ticket.automated) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Badge(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.testableResting("chip_tickets_ticket_automated.$id", localizedString("mobile.tickets_automated"))
                    ) {
                        Text(
                            text = localizedString("mobile.tickets_automated"),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: String, tag: String) {
    val semantic = SemanticColors.Default
    val (color, text) = when (status) {
        "pending" -> Pair(semantic.pending, localizedString("mobile.tickets_status_pending"))
        "in_progress" -> Pair(semantic.info, localizedString("mobile.tickets_status_progress"))
        "completed" -> Pair(semantic.success, localizedString("mobile.tickets_status_completed"))
        "failed" -> Pair(semantic.error, localizedString("mobile.tickets_status_failed"))
        "cancelled" -> Pair(semantic.inactive, localizedString("mobile.tickets_status_cancelled"))
        else -> Pair(semantic.inactive, status.replaceFirstChar { it.uppercase() })
    }

    Badge(containerColor = color, modifier = Modifier.testableResting(tag, text)) {
        Text(text = text, fontSize = 12.sp)
    }
}

@Composable
private fun DetailRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium
        )
    }
}

private fun formatTimestamp(timestamp: String): String {
    // Simple format for now - could use kotlinx-datetime for proper formatting
    return try {
        if (timestamp.contains("T")) {
            val parts = timestamp.split("T")
            val date = parts[0]
            val time = parts.getOrNull(1)?.substringBefore(".")?.take(5) ?: ""
            "$date $time"
        } else {
            timestamp
        }
    } catch (e: Exception) {
        timestamp
    }
}

// ===== SOP Profiles Section =====

@Composable
private fun SOPProfilesSection(
    sopMetadata: Map<String, SOPMetadataData>,
    onCreateTicket: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testable("state_tickets_request_types__populated")
    ) {
        Text(
            text = localizedString("mobile.tickets_types_title"),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(end = 8.dp)
        ) {
            items(sopMetadata.values.toList(), key = { it.sop }) { metadata ->
                SOPCard(
                    metadata = metadata,
                    onCreateTicket = { onCreateTicket(metadata.sop) }
                )
            }
        }
    }
}

@Composable
private fun SOPCard(
    metadata: SOPMetadataData,
    onCreateTicket: () -> Unit
) {
    Card(
        modifier = Modifier
            .width(200.dp)
            .testable("row_tickets_request_type.${metadata.sop}", metadata.displayName),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp)
        ) {
            // Header with GDPR badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = metadata.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // GDPR Article badge
            metadata.gdprArticle?.let { article ->
                Badge(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(
                        text = article,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Description
            Text(
                text = metadata.description.ifEmpty { localizedString("mobile.tickets_process_type").replace("{type}", metadata.ticketType) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Info row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Deadline
                metadata.deadlineDays?.let { days ->
                    Text(
                        text = localizedString("mobile.tickets_days_deadline").replace("{days}", days.toString()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                // Stages
                Text(
                    text = localizedString("mobile.tickets_stages_count").replace("{count}", metadata.stageCount.toString()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Create button
            Button(
                onClick = onCreateTicket,
                modifier = Modifier.fillMaxWidth().testableWithHandler("btn_tickets_create.${metadata.sop}") { onCreateTicket() },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = CIRISIcons.add,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(localizedString("mobile.common_create"), fontSize = 12.sp)
            }
        }
    }
}

// ===== Create Ticket Dialog =====

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateTicketDialog(
    sop: String,
    sopMetadata: SOPMetadataData?,
    isCreating: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (email: String, userIdentifier: String?, notes: String?) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var userIdentifier by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var emailError by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = { if (!isCreating) onDismiss() }) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testable("card_tickets_create_form"),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                // Header
                Text(
                    text = localizedString("mobile.tickets_create").replace("{type}", sopMetadata?.displayName ?: sop),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                sopMetadata?.gdprArticle?.let { article ->
                    Text(
                        text = article,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Email field (required)
                rememberTextInputDriver("input_tickets_email", email, enabled = !isCreating) {
                    email = it
                    emailError = null
                }
                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        emailError = null
                    },
                    label = { Text(localizedString("mobile.tickets_email")) },
                    placeholder = { Text(localizedString("mobile.tickets_email_placeholder")) },
                    isError = emailError != null,
                    supportingText = emailError?.let { { Text(it) } },
                    singleLine = true,
                    enabled = !isCreating,
                    modifier = Modifier.fillMaxWidth().testable("input_tickets_email", email)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // User Identifier field (optional)
                rememberTextInputDriver("input_tickets_user_id", userIdentifier, enabled = !isCreating) { userIdentifier = it }
                OutlinedTextField(
                    value = userIdentifier,
                    onValueChange = { userIdentifier = it },
                    label = { Text(localizedString("mobile.tickets_user_id")) },
                    placeholder = { Text(localizedString("mobile.tickets_user_hint")) },
                    singleLine = true,
                    enabled = !isCreating,
                    modifier = Modifier.fillMaxWidth().testable("input_tickets_user_id", userIdentifier)
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Notes field (optional)
                rememberTextInputDriver("input_tickets_notes", notes, enabled = !isCreating) { notes = it }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(localizedString("mobile.tickets_notes_label")) },
                    placeholder = { Text(localizedString("mobile.tickets_notes_hint")) },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !isCreating,
                    modifier = Modifier.fillMaxWidth().testable("input_tickets_notes", notes)
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Info about deadline
                sopMetadata?.deadlineDays?.let { days ->
                    Text(
                        text = localizedString("mobile.tickets_deadline").replace("{days}", days.toString()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Pre-capture localized strings for onClick lambda
                val errorEmailRequired = localizedString("mobile.tickets_email_required")
                val errorEmailInvalid = localizedString("mobile.tickets_email_invalid")
                val submit: () -> Unit = submit@{
                    // Validate email
                    if (email.isBlank()) {
                        emailError = errorEmailRequired
                        return@submit
                    }
                    if (!email.contains("@") || !email.contains(".")) {
                        emailError = errorEmailInvalid
                        return@submit
                    }
                    onConfirm(
                        email.trim(),
                        userIdentifier.trim().ifEmpty { null },
                        notes.trim().ifEmpty { null }
                    )
                }

                // Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isCreating,
                        modifier = Modifier.testableWithHandler("btn_tickets_create_close", enabled = !isCreating) { onDismiss() }
                    ) {
                        Text(localizedString("mobile.common_cancel"))
                    }

                    Button(
                        onClick = submit,
                        enabled = !isCreating,
                        modifier = Modifier.testableWithHandler("btn_tickets_submit", enabled = !isCreating) { submit() }
                    ) {
                        if (isCreating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(localizedString("mobile.tickets_create_request"))
                    }
                }
            }
        }
    }
}
