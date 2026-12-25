package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.api.TicketData
import ai.ciris.mobile.shared.api.TicketStatsData
import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.STATUS_TINT
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.StatusChip
import ai.ciris.mobile.shared.ui.primitives.WholeWordTiles
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.primitives.wholeWords
import ai.ciris.mobile.shared.viewmodels.NotDone
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.TicketProcess
import ai.ciris.mobile.shared.viewmodels.TicketsFilter
import ai.ciris.mobile.shared.viewmodels.TicketsScreenState
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.failure
import ai.ciris.mobile.shared.viewmodels.stateWord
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
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.ui.text.style.TextAlign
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
    onShowCreateDialog: (String) -> Unit = {},
    onHideCreateDialog: () -> Unit = {},
    onCreateTicket: (sop: String, email: String, userIdentifier: String?, notes: String?) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    var showFilters by remember { mutableStateOf(false) }

    // The create form, and the sheet that asks before the request is sent
    state.createFor?.let { process ->
        CreateTicketForm(
            process = process,
            isCreating = state.isCreatingTicket,
            declined = state.createResult as? NotDone.Declined,
            onDismiss = onHideCreateDialog,
            onConfirm = { email, userIdentifier, notes ->
                onCreateTicket(process.sop, email, userIdentifier, notes)
            }
        )
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_tickets")) },
                actions = {
                    TextButton(
                        onClick = { showFilters = !showFilters },
                        modifier = Modifier.testableClickable("btn_tickets_toggle_filters") { showFilters = !showFilters }
                    ) {
                        Text(
                            if (showFilters) localizedString("mobile.tickets_hide_filters") else localizedString("mobile.tickets_filters")
                        )
                    }
                    RefreshAction(
                        "btn_tickets_refresh",
                        reading = state.list == Reading.Pending,
                        onRefresh = onRefresh,
                        reason = localizedString("mobile.common_loading")
                    )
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
                .testable("state_tickets_list", state.list.stateWord { if (it.isEmpty()) "empty" else "populated" })
        ) {
            // Stats cards
            state.counts.answer()?.let { stats ->
                TicketStatsRow(stats = stats)
            }

            // What the last request came to, where no form is open to say it in
            if (state.createFor == null) {
                state.createResult?.let { NotDoneLine(it, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            }

            // Tickets list
            LazyColumn(
                // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                state = rememberTestableLazyListState(name = "tickets_list"),
                modifier = Modifier.fillMaxSize()
                    .testable("tickets_list")
                    .testable("state_tickets_request_types", state.processes.stateWord { if (it.isEmpty()) "empty" else "populated" }),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // The processes (one card per process a request can be made under) and the filters
                // are the list's first items, not blocks above it: above a list that
                // takes what is left they left a phone's list no height, with nothing
                // to scroll (the #427 pattern; check_scroll_reach.py).
                item(key = "sop_profiles") {
                    SOPProfilesSection(
                        processes = state.processes,
                        onCreateTicket = onShowCreateDialog
                    )
                }
                if (showFilters) {
                    item(key = "filters") {
                        TicketFiltersSection(
                            filter = state.filter,
                            types = state.ticketTypes,
                            onFilterChange = onFilterChange
                        )
                    }
                }
                state.list.failure()?.let { failure ->
                    item {
                        ReadFailureBlock(failure, tagPrefix = "tickets", refusedTag = "state_tickets_list__refused")
                    }
                }
                if (state.list == Reading.Pending) {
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
                }
                if (state.showsEmpty()) {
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
                }
                items(state.tickets, key = { it.ticketId }) { ticket ->
                    val isOpen = state.selectedTicket?.ticketId == ticket.ticketId
                    TicketCard(
                        ticket = ticket,
                        isExpanded = isOpen,
                        onToggleExpand = { onSelectTicket(if (isOpen) null else ticket) }
                    )
                }
            }
        }
    }
}

/**
 * What a request came to that the AI assistant did not confirm: that it said no, with its reason where the bundle has one,
 * or that it is not known whether the request was made. Never its own English, and never a status.
 */
@Composable
private fun NotDoneLine(result: NotDone, modifier: Modifier = Modifier) {
    val (tag, text) = when (result) {
        is NotDone.Declined -> "txt_tickets_create_declined" to
            listOfNotNull(localizedString("mobile.tickets_create_declined"), result.because?.let { localizedString(it) }).joinToString(" ")
        NotDone.NotKnown -> "txt_tickets_create_unknown" to localizedString("mobile.tickets_create_unknown")
    }
    Card(
        modifier = modifier.fillMaxWidth().testable(tag, text),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onErrorContainer
        )
    }
}

@Composable
private fun TicketStatsRow(stats: TicketStatsData) {
    val semantic = SemanticColors.Default
    WholeWordTiles(
        gap = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        StatCard(
            label = localizedString("mobile.tickets_stat_pending"),
            value = stats.pending.toString(),
            color = semantic.pending,
            modifier = Modifier.testable("stat_tickets_pending", stats.pending.toString())
        )
        StatCard(
            label = localizedString("mobile.tickets_stat_progress"),
            value = stats.inProgress.toString(),
            color = semantic.info,
            modifier = Modifier.testable("stat_tickets_in_progress", stats.inProgress.toString())
        )
        StatCard(
            label = localizedString("mobile.tickets_stat_completed"),
            value = stats.completed.toString(),
            color = semantic.success,
            modifier = Modifier.testable("stat_tickets_completed", stats.completed.toString())
        )
        if (stats.urgent > 0) {
            StatCard(
                label = localizedString("mobile.tickets_stat_urgent"),
                value = stats.urgent.toString(),
                color = semantic.error,
                modifier = Modifier.testable("stat_tickets_urgent", stats.urgent.toString())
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
            containerColor = color.copy(alpha = STATUS_TINT)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // The tile has the colour, the number doesn't: amber and pale green on white can't be read.
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TicketFiltersSection(
    filter: TicketsFilter,
    types: List<String>,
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
                    value = filter.status?.let { statusWord(it) } ?: localizedString("mobile.tickets_all_status"),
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
                    TICKET_STATUSES.forEach { status ->
                        DropdownMenuItem(
                            text = { Text(statusWord(status)) },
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
                    value = filter.ticketType ?: localizedString("mobile.tickets_all_types"),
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
                    types.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type) },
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
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Ticket ID
                    Text(
                        text = ticket.ticketId,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    // Urgent badge
                    if (ticket.isUrgent) {
                        val urgent = localizedString("mobile.tickets_urgent")
                        StatusChip(urgent, SemanticColors.Default.error, Modifier.testableResting("chip_tickets_ticket_urgent.$id", urgent))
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

            // Status and type row. It wraps: with large text the three don't fit side by side.
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
            ) {
                // Status badge
                StatusBadge(status = ticket.status, tag = "chip_tickets_ticket_status.$id")
                // Type badge
                Badge(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.testableResting("chip_tickets_ticket_type.$id", ticket.ticketType)
                ) {
                    Text(
                        text = ticket.ticketType,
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
            val submitted = localizedString("mobile.tickets_submitted").replace("{date}", messageTime(ticket.submittedAt))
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
                        value = messageTime(it),
                        modifier = Modifier.testable("txt_tickets_ticket_deadline.$id", messageTime(it))
                    )
                }

                // User identifier
                ticket.userIdentifier?.let {
                    DetailRow(label = localizedString("mobile.tickets_user_id"), value = it)
                }

                // Last updated
                DetailRow(
                    label = localizedString("mobile.tickets_last_updated"),
                    value = messageTime(ticket.lastUpdated),
                    modifier = Modifier.testable("txt_tickets_ticket_updated.$id", messageTime(ticket.lastUpdated))
                )

                // Completed at
                ticket.completedAt?.let {
                    DetailRow(
                        label = localizedString("mobile.tickets_completed"),
                        value = messageTime(it),
                        modifier = Modifier.testable("txt_tickets_ticket_completed.$id", messageTime(it))
                    )
                }

                // Notes
                ticket.notes?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = localizedString("mobile.tickets_notes"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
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

/** The statuses the AI assistant writes: the list of its own `update_ticket` tool. */
private val TICKET_STATUSES = listOf("pending", "assigned", "in_progress", "blocked", "deferred", "completed", "cancelled", "failed")

/** A status in the person's language. One the app does not know is drawn as it was sent. */
@Composable
private fun statusWord(status: String): String = when (status) {
    "pending" -> localizedString("mobile.tickets_status_pending")
    "assigned" -> localizedString("mobile.tickets_status_assigned")
    "in_progress" -> localizedString("mobile.tickets_status_progress")
    "blocked" -> localizedString("mobile.tickets_status_blocked")
    "deferred" -> localizedString("mobile.tickets_status_deferred")
    "completed" -> localizedString("mobile.tickets_status_completed")
    "cancelled" -> localizedString("mobile.tickets_status_cancelled")
    "failed" -> localizedString("mobile.tickets_status_failed")
    else -> status
}

@Composable
private fun StatusBadge(status: String, tag: String) {
    val semantic = SemanticColors.Default
    val color = when (status) {
        "pending" -> semantic.pending
        "in_progress" -> semantic.info
        "completed" -> semantic.success
        "failed" -> semantic.error
        else -> semantic.inactive
    }
    val text = statusWord(status)
    StatusChip(text, color, Modifier.testableResting(tag, text))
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

// ===== SOP Profiles Section =====

/** A process's name in the person's language; one the app has no words for is drawn by the AI assistant's id. */
@Composable
private fun processName(sop: String): String = when (sop) {
    "DSAR_ACCESS" -> localizedString("mobile.tickets_process_access")
    "DSAR_DELETE" -> localizedString("mobile.tickets_process_delete")
    "DSAR_EXPORT" -> localizedString("mobile.tickets_process_export")
    "DSAR_RECTIFY" -> localizedString("mobile.tickets_process_correct")
    else -> sop
}

/** The article of the GDPR a process answers; null for one the app does not know. */
@Composable
private fun processArticle(sop: String): String? {
    val number = when (sop) {
        "DSAR_ACCESS" -> "15"
        "DSAR_RECTIFY" -> "16"
        "DSAR_DELETE" -> "17"
        "DSAR_EXPORT" -> "20"
        else -> return null
    }
    return localizedString("mobile.tickets_gdpr_article").replace("{number}", number)
}

/** The processes a request can be made under, or why there are none to choose from: no card and no word would say neither. */
@Composable
private fun SOPProfilesSection(
    processes: Reading<List<TicketProcess>>,
    onCreateTicket: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = localizedString("mobile.tickets_types_title"),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 8.dp).wholeWords()
        )

        when (processes) {
            Reading.Idle -> Unit
            Reading.Pending -> StateBlock(ListState.Loading, tag = "state_tickets_request_types__loading", inline = true)
            is Reading.NotAnswered -> ReadFailureBlock(
                processes.failure,
                tagPrefix = "state_tickets_request_types_",
                refusedTag = "state_tickets_request_types__refused",
                inline = true
            )
            is Reading.Answered -> if (processes.value.isEmpty()) {
                StateBlock(ListState.Empty(localizedString("mobile.common_none")), tag = "state_tickets_request_types__empty", inline = true)
            } else {
                LazyRow(
                    modifier = Modifier.testable("state_tickets_request_types__populated"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(end = 8.dp)
                ) {
                    items(processes.value, key = { it.sop }) { process ->
                        SOPCard(
                            process = process,
                            onCreateTicket = { onCreateTicket(process.sop) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SOPCard(
    process: TicketProcess,
    onCreateTicket: () -> Unit
) {
    val name = processName(process.sop)
    Card(
        modifier = Modifier
            .width(200.dp)
            .testable("row_tickets_request_type.${process.sop}", name),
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
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // GDPR Article badge
            processArticle(process.sop)?.let { article ->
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

            // What the process says of itself: nothing where its own read failed
            process.about?.let { metadata ->
                // Description
                Text(
                    text = metadata.description.ifEmpty { localizedString("mobile.tickets_process_type").replace("{type}", metadata.ticketType) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Info row. It wraps: the card is narrow, and both lines are longer than in English in most languages.
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Deadline
                    metadata.deadlineDays?.let { days ->
                        Text(
                            text = localizedString("mobile.tickets_days_deadline").replace("{days}", days.toString()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
            }

            // Create button
            Button(
                onClick = onCreateTicket,
                modifier = Modifier.fillMaxWidth().testableWithHandler("btn_tickets_create.${process.sop}") { onCreateTicket() },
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

/**
 * The create form, and the sheet that asks before the request is sent. The AI assistant starts on a request by itself and
 * this screen offers no way back, so it is sent only from the sheet, which shows what is sent. The sheet stands in place of
 * the form while it asks (a sheet inside a dialog can take the presses of both); going back finds the form as it was typed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateTicketForm(
    process: TicketProcess,
    isCreating: Boolean,
    declined: NotDone.Declined?,
    onDismiss: () -> Unit,
    onConfirm: (email: String, userIdentifier: String?, notes: String?) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var userIdentifier by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var emailError by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }
    // What the last try came to goes when the next one starts, and may be said again once that one is sent. Not when
    // `declined` changes: a second no that comes within a frame equals the first, and no change of it is ever seen here.
    var saysDeclined by remember { mutableStateOf(true) }
    val title = localizedString("mobile.tickets_create").replace("{type}", processName(process.sop))

    if (asking) {
        // Drawn as they are sent.
        val sentEmail = email.trim()
        val sentUserIdentifier = userIdentifier.trim().ifEmpty { null }
        val sentNotes = notes.trim().ifEmpty { null }
        val none = localizedString("mobile.common_none")
        ConfirmSheet(
            title = title,
            facts = listOf(
                // The field's own label, without the mark that says it must be filled in.
                ConfirmFact(localizedString("mobile.tickets_email").removeSuffix("*").trim(), sentEmail),
                ConfirmFact(localizedString("mobile.tickets_user_id"), sentUserIdentifier ?: none),
                ConfirmFact(localizedString("mobile.tickets_notes"), sentNotes ?: none),
            ),
            confirmLabel = localizedString("mobile.tickets_create_request"),
            onConfirm = {
                asking = false
                saysDeclined = true
                onConfirm(sentEmail, sentUserIdentifier, sentNotes)
            },
            onDismiss = { asking = false },
            tagPrefix = "tickets_create_sheet",
            note = localizedString("mobile.tickets_create_note"),
        )
        return
    }

    Dialog(onDismissRequest = { if (!isCreating) onDismiss() }) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testable("card_tickets_create_form"),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.testableVerticalScroll(name = "card_tickets_create_form").padding(20.dp)
            ) {
                // Header
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                processArticle(process.sop)?.let { article ->
                    Text(
                        text = article,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // The AI assistant said no to the last try. Up here: a form that comes back from the sheet shows its top.
                if (declined != null && saysDeclined) {
                    NotDoneLine(declined, modifier = Modifier.padding(top = 12.dp))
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
                process.about?.deadlineDays?.let { days ->
                    Text(
                        text = localizedString("mobile.tickets_deadline").replace("{days}", days.toString()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Pre-capture localized strings for onClick lambda
                val errorEmailInvalid = localizedString("mobile.tickets_email_invalid")
                val hasEmail = email.isNotBlank()
                val submit: () -> Unit = submit@{
                    if (!email.contains("@") || !email.contains(".")) {
                        emailError = errorEmailInvalid
                        return@submit
                    }
                    saysDeclined = false
                    asking = true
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
                        enabled = hasEmail && !isCreating,
                        modifier = Modifier.testableWithHandler("btn_tickets_submit", enabled = hasEmail && !isCreating) { submit() }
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
                if (!hasEmail) {
                    val reason = localizedString("mobile.tickets_email_required")
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.End).padding(top = 4.dp).testable("btn_tickets_submit__reason", reason)
                    )
                }
            }
        }
    }
}
