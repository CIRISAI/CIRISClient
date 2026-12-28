package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.platform.rememberTestableScrollState
import ai.ciris.mobile.shared.api.ScheduledTaskData
import ai.ciris.mobile.shared.api.SchedulerStatsData
import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableResting
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.STATUS_TINT
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.StatusChip
import ai.ciris.mobile.shared.ui.primitives.WholeWordTiles
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.primitives.wholeWords
import ai.ciris.mobile.shared.viewmodels.CancelNotDone
import ai.ciris.mobile.shared.viewmodels.MAX_HOUR_DIGITS
import ai.ciris.mobile.shared.viewmodels.NotDone
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.SchedulerScreenState
import ai.ciris.mobile.shared.viewmodels.TaskTime
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.failure
import ai.ciris.mobile.shared.viewmodels.nineInUtc
import ai.ciris.mobile.shared.viewmodels.stateWord
import ai.ciris.mobile.shared.viewmodels.timeInHours
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Scheduler screen showing scheduled tasks and statistics.
 *
 * Features:
 * - Current cognitive state
 * - Task statistics (pending, recurring, completed, failed)
 * - Scheduled tasks list with status
 * - Create task dialog (one-time or recurring)
 * - Cancel task functionality
 *
 * The three reads behind it each say what came of them where their answer is drawn (CSD-012).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchedulerScreen(
    state: SchedulerScreenState,
    onRefresh: () -> Unit,
    onShowCreateDialog: () -> Unit,
    onHideCreateDialog: () -> Unit,
    onCreateTask: (name: String, goalDescription: String, triggerPrompt: String, deferUntil: String?, scheduleCron: String?) -> Unit,
    onCancelTask: (task: ScheduledTaskData) -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.screen_task_scheduler")) },
                actions = {
                    IconButton(
                        onClick = onShowCreateDialog,
                        modifier = Modifier.testableClickable("btn_scheduler_create") { onShowCreateDialog() }
                    ) {
                        Icon(
                            imageVector = CIRISIcons.add,
                            contentDescription = localizedString("mobile.scheduler_create_title")
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testableClickable("btn_scheduler_refresh") { onRefresh() }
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
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onShowCreateDialog,
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(
                    imageVector = CIRISIcons.add,
                    contentDescription = localizedString("mobile.scheduler_create_title")
                )
            }
        }
    ) { paddingValues ->
        LazyColumn(
            // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
            state = rememberTestableLazyListState(name = "scheduler_list"),
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("scheduler_list")
                .testable("state_scheduler_agent_state", state.agent.stateWord { if (isUnknownState(it)) "unknown" else "populated" })
                .testable("state_scheduler_counts", state.counts.stateWord { "populated" })
                .testable("state_scheduler_list", state.list.stateWord { if (it.isEmpty()) "empty" else "populated" }),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Cognitive State Card
            item {
                CognitiveStateCard(reading = state.agent)
            }

            // Stats cards
            item {
                SchedulerStatsRow(reading = state.counts)
            }

            // Tasks section header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = localizedString("mobile.scheduler_tasks"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val listed = state.list.answer()?.let { maxOf(it.size, state.listTotal) }
                    Text(
                        text = when (listed) {
                            null -> NOT_READ
                            1 -> localizedString("mobile.scheduler_task_count_one")
                            else -> localizedString("mobile.scheduler_task_count", "count", listed.toString())
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("stat_scheduler_listed", listed?.toString() ?: NOT_READ)
                    )
                }
            }

            // What the last cancel came to; and a create whose form is gone, because the page was left while it was out
            state.cancelResult?.let { cancel ->
                item { CancelNotDoneLine(cancel) }
            }
            state.createResultOnPage?.let { result ->
                item { CreateNotDoneLine(result) }
            }

            // Task list. A read that is out or failed says so and draws no row; the
            // empty card needs a read that SUCCEEDED and found nothing (CSD-012).
            if (state.list == Reading.Pending) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp)
                            .testable("scheduler_loading"),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
            state.list.failure()?.let { failure ->
                item {
                    ReadFailureBlock(
                        failure = failure,
                        tagPrefix = "scheduler",
                        refusedTag = "state_scheduler_list__refused",
                        notOnThisNode = localizedString("mobile.scheduler_not_on_this_node"),
                    )
                }
            }
            val tasks = state.list.answer().orEmpty()
            if (state.list.answer()?.isEmpty() == true) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().testable("scheduler_empty"),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = CIRISIcons.dateRange,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = localizedString("mobile.scheduler_no_tasks"),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = localizedString("mobile.scheduler_create_hint"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            items(tasks, key = { it.taskId }) { task ->
                ScheduledTaskCard(
                    task = task,
                    isCancelling = task.taskId in state.cancelling,
                    onCancel = { onCancelTask(task) }
                )
            }
        }
    }

    // Create task dialog
    if (state.showCreateDialog) {
        CreateTaskDialog(
            isCreating = state.isCreatingTask,
            result = state.createResult,
            onDismiss = onHideCreateDialog,
            onCreate = onCreateTask
        )
    }
}

private fun isUnknownState(word: String): Boolean = word.uppercase() == "UNKNOWN"

/**
 * What a cancel came to that the AI assistant did not confirm: that it said no, with its reason where the bundle has one, or
 * that it is not known whether the task was cancelled. It names the task: the row may be gone from the list that is read now.
 */
@Composable
private fun CancelNotDoneLine(cancel: CancelNotDone) = when (val result = cancel.result) {
    is NotDone.Declined -> OutcomeLine(
        "txt_scheduler_cancel_declined",
        listOfNotNull(localizedString("mobile.scheduler_cancel_declined", "name", cancel.task), result.because?.let { localizedString(it) })
    )
    NotDone.NotKnown -> OutcomeLine(
        "txt_scheduler_cancel_unknown",
        listOf(localizedString("mobile.scheduler_cancel_unknown", "name", cancel.task))
    )
}

/** The same of a create. Never the AI assistant's own English, and never a status. */
@Composable
private fun CreateNotDoneLine(result: NotDone) = when (result) {
    is NotDone.Declined -> OutcomeLine(
        "txt_scheduler_create_declined",
        listOfNotNull(localizedString("mobile.scheduler_create_declined"), result.because?.let { localizedString(it) })
    )
    NotDone.NotKnown -> OutcomeLine("txt_scheduler_create_unknown", listOf(localizedString("mobile.scheduler_create_unknown")))
}

@Composable
private fun OutcomeLine(tag: String, sentences: List<String>) {
    val text = sentences.joinToString(" ")
    Card(
        modifier = Modifier.fillMaxWidth().testable(tag, text),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onErrorContainer
        )
    }
}

/** The word for what the AI assistant is doing, in the person's language. One the app does not know is drawn as it was sent. */
@Composable
private fun agentStateWord(state: String): String = when (state.uppercase()) {
    "WAKEUP" -> localizedString("mobile.interact_state_wakeup")
    "WORK" -> localizedString("mobile.interact_state_work")
    "PLAY" -> localizedString("mobile.interact_state_play")
    "SOLITUDE" -> localizedString("mobile.interact_state_solitude")
    "DREAM" -> localizedString("mobile.interact_state_dream")
    "SHUTDOWN" -> localizedString("mobile.interact_state_shutdown")
    "UNKNOWN" -> localizedString("mobile.settings_unknown")
    else -> state
}

/** What the AI assistant is doing, or why that is not known: a read that failed is not its answer "unknown". */
@Composable
private fun CognitiveStateCard(reading: Reading<String>) = when (reading) {
    Reading.Idle -> Unit
    is Reading.Answered -> CognitiveStateCard(state = reading.value)
    Reading.Pending, is Reading.NotAnswered -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = localizedString("mobile.scheduler_cognitive"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val failure = reading.failure()
        if (failure == null) {
            StateBlock(ListState.Loading, tag = "state_scheduler_agent_state__loading", inline = true)
        } else {
            ReadFailureBlock(
                failure,
                tagPrefix = "state_scheduler_agent_state_",
                refusedTag = "state_scheduler_agent_state__refused",
                inline = true
            )
        }
    }
}

@Composable
private fun CognitiveStateCard(state: String) {
    val semantic = SemanticColors.Default
    val word = agentStateWord(state)
    val (color, descriptionKey) = when (state.uppercase()) {
        "WORK" -> Pair(semantic.success, "mobile.scheduler_state_work_desc")
        "PLAY" -> Pair(semantic.accentTertiary, "mobile.scheduler_state_play_desc")
        "SOLITUDE" -> Pair(semantic.inactive, "mobile.scheduler_state_solitude_desc")
        "DREAM" -> Pair(semantic.info, "mobile.scheduler_state_dream_desc")
        "WAKEUP" -> Pair(semantic.warning, "mobile.scheduler_state_wakeup_desc")
        "SHUTDOWN" -> Pair(semantic.error, "mobile.scheduler_state_shutdown_desc")
        else -> Pair(semantic.inactive, "mobile.scheduler_state_unknown_desc")
    }

    Card(
        modifier = Modifier.fillMaxWidth()
            .testable(if (isUnknownState(state)) "state_scheduler_agent_state__unknown" else "state_scheduler_agent_state__populated", word),
        colors = CardDefaults.cardColors(
            containerColor = color.copy(alpha = STATUS_TINT)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = localizedString("mobile.scheduler_cognitive"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = word,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    // The card has the state's colour; the words on it are the page's, so that they can be read.
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.wholeWords()
                )
                Text(
                    text = localizedString(descriptionKey),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = CIRISIcons.play,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(48.dp)
            )
        }
    }
}

/** The four tiles, each with the number the scheduler sent or an em dash, and under them why there are no numbers. */
@Composable
private fun SchedulerStatsRow(reading: Reading<SchedulerStatsData>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SchedulerStatTiles(
            counts = reading.answer(),
            modifier = if (reading is Reading.Answered) Modifier.testable("state_scheduler_counts__populated") else Modifier
        )
        when (reading) {
            Reading.Pending -> StateBlock(ListState.Loading, tag = "state_scheduler_counts__loading", inline = true)
            is Reading.NotAnswered -> ReadFailureBlock(
                reading.failure,
                tagPrefix = "state_scheduler_counts_",
                refusedTag = "state_scheduler_counts__refused",
                inline = true
            )
            Reading.Idle, is Reading.Answered -> Unit
        }
    }
}

@Composable
private fun SchedulerStatTiles(counts: SchedulerStatsData?, modifier: Modifier = Modifier) {
    val semantic = SemanticColors.Default
    val pending = counts?.tasksPending
    val recurring = counts?.recurringTasks?.toString() ?: NOT_READ
    val completed = counts?.tasksCompletedTotal?.toString() ?: NOT_READ
    val quarantined = counts?.tasksDeadLettered
    WholeWordTiles(gap = 12.dp, modifier = modifier.fillMaxWidth()) {
        SchedulerStatCard(
            icon = CIRISIcons.dateRange,
            label = localizedString("mobile.scheduler_stat_pending"),
            value = pending?.toString() ?: NOT_READ,
            color = when {
                pending == null -> MaterialTheme.colorScheme.onSurfaceVariant
                pending > 0 -> semantic.warning
                else -> semantic.success
            },
            modifier = Modifier.testable("stat_scheduler_pending", pending?.toString() ?: NOT_READ)
        )
        SchedulerStatCard(
            icon = CIRISIcons.refresh,
            label = localizedString("mobile.scheduler_stat_recurring"),
            value = recurring,
            color = semantic.info,
            modifier = Modifier.testable("stat_scheduler_recurring", recurring)
        )
        SchedulerStatCard(
            icon = CIRISIcons.checkCircle,
            label = localizedString("mobile.scheduler_stat_completed"),
            value = completed,
            color = semantic.success,
            modifier = Modifier.testable("stat_scheduler_completed", completed)
        )
        // Quarantined tasks: the one number that says the scheduler is
        // failing quietly (`tasks_dead_lettered`, CSD-012).
        SchedulerStatCard(
            icon = CIRISIcons.warning,
            label = localizedString("mobile.scheduler_stat_dead_lettered"),
            value = quarantined?.toString() ?: NOT_READ,
            color = when {
                quarantined == null -> MaterialTheme.colorScheme.onSurfaceVariant
                quarantined > 0 -> semantic.error
                else -> semantic.success
            },
            modifier = Modifier.testable("scheduler_stat_dead_lettered", quarantined?.toString() ?: NOT_READ)
        )
    }
}

@Composable
private fun SchedulerStatCard(
    icon: ImageVector,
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
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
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

/** A task's status in the person's language. One the app does not know is drawn as it was sent. */
@Composable
private fun taskStatusWord(status: String): String = when (status.uppercase()) {
    "PENDING" -> localizedString("mobile.scheduler_status_pending")
    "ACTIVE" -> localizedString("mobile.scheduler_status_active")
    "COMPLETE" -> localizedString("mobile.scheduler_status_complete")
    "FAILED" -> localizedString("mobile.scheduler_status_failed")
    "CANCELLED" -> localizedString("mobile.scheduler_status_cancelled")
    else -> status
}

private val WEEKDAYS = listOf(
    "mobile.scheduler_day_sunday", "mobile.scheduler_day_monday", "mobile.scheduler_day_tuesday", "mobile.scheduler_day_wednesday",
    "mobile.scheduler_day_thursday", "mobile.scheduler_day_friday", "mobile.scheduler_day_saturday"
)

/** When a task runs, in the person's language: what repeats in the UTC the AI assistant counts in, what runs once in local time. */
@Composable
private fun taskTimeWords(task: ScheduledTaskData): String = when (val time = TaskTime.of(task.scheduleCron, task.deferUntil)) {
    is TaskTime.Daily -> localizedString("mobile.scheduler_when_daily", "time", time.at)
    is TaskTime.Weekly -> localizedString(
        "mobile.scheduler_when_weekly", mapOf("day" to localizedString(WEEKDAYS[time.day]), "time" to time.at)
    )
    is TaskTime.EveryHours -> localizedString("mobile.scheduler_when_hours", "count", time.count.toString())
    is TaskTime.EveryMinutes -> localizedString("mobile.scheduler_when_minutes", "count", time.count.toString())
    is TaskTime.Cron -> localizedString("mobile.scheduler_when_cron", "cron", time.expression)
    is TaskTime.Once -> "${localizedString("mobile.scheduler_onetime")}: ${messageTime(time.at)}"
    TaskTime.NotSaid -> NOT_READ
}

@Composable
private fun ScheduledTaskCard(
    task: ScheduledTaskData,
    isCancelling: Boolean,
    onCancel: () -> Unit
) {
    val semantic = SemanticColors.Default
    val id = task.taskId
    val status = taskStatusWord(task.status)
    val statusColor = when (task.status.uppercase()) {
        "PENDING" -> semantic.warning
        "ACTIVE" -> semantic.info
        "COMPLETE" -> semantic.success
        "FAILED" -> semantic.error
        "CANCELLED" -> semantic.inactive
        else -> semantic.inactive
    }

    Card(
        modifier = Modifier.fillMaxWidth().testable("row_scheduler_task.$id", task.name)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header row. The name takes what the status leaves it: a long one goes on in the next line.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (task.isRecurring) CIRISIcons.refresh else CIRISIcons.dateRange,
                        contentDescription = if (task.isRecurring) {
                            localizedString("mobile.scheduler_stat_recurring")
                        } else {
                            localizedString("mobile.scheduler_onetime")
                        },
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = task.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                }
                StatusChip(status, statusColor, Modifier.testableResting("chip_scheduler_task_status.$id", status))
            }

            // Description
            Text(
                text = task.goalDescription,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testable("txt_scheduler_task_goal.$id", task.goalDescription)
            )

            // Schedule info
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val runs = taskTimeWords(task)
                Text(
                    text = runs,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).testable("txt_scheduler_task_when.$id", runs)
                )
                if (task.deferralCount > 0) {
                    val deferred = localizedString("mobile.scheduler_deferred", "count", task.deferralCount.toString())
                    Text(
                        text = deferred,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("txt_scheduler_task_deferred.$id", deferred)
                    )
                }
            }

            // Actions (only show cancel for pending/active tasks)
            if (task.status.uppercase() in listOf("PENDING", "ACTIVE")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onCancel,
                        enabled = !isCancelling,
                        modifier = Modifier.testableWithHandler("btn_scheduler_cancel.$id", enabled = !isCancelling) { onCancel() },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        if (isCancelling) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = CIRISIcons.close,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(localizedString("mobile.common_cancel"))
                    }
                }
            }
        }
    }
}

/**
 * What the last create came to and the form's fields, which scroll together, and [below] them the line that stays in sight above
 * the buttons. The notice is the first line and is shown when it comes. It must not be pinned: with large text it is as high as
 * the form. [presses] of Create, because a second no that comes within a frame equals the first and is no change of [result] here.
 */
@Composable
private fun FormFields(result: NotDone?, presses: Int, below: @Composable () -> Unit, fields: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberTestableScrollState(name = "card_scheduler_create_form")
    LaunchedEffect(presses, result) { if (result != null) scroll.animateScrollTo(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            result?.let { CreateNotDoneLine(it) }
            fields()
        }
        below()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateTaskDialog(
    isCreating: Boolean,
    result: NotDone?,
    onDismiss: () -> Unit,
    onCreate: (name: String, goalDescription: String, triggerPrompt: String, deferUntil: String?, scheduleCron: String?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var goalDescription by remember { mutableStateOf("") }
    var triggerPrompt by remember { mutableStateOf("") }
    var isRecurring by remember { mutableStateOf(false) }
    var scheduleCron by remember { mutableStateOf("") }
    var deferHours by remember { mutableStateOf("") }
    var presses by remember { mutableIntStateOf(0) }
    val isFilledIn = name.isNotBlank() && goalDescription.isNotBlank() && triggerPrompt.isNotBlank() &&
        (if (isRecurring) scheduleCron.isNotBlank() else deferHours.isNotBlank())
    val submitTag = if (isRecurring) "btn_scheduler_submit_repeating" else "btn_scheduler_submit_once"

    AlertDialog(
        onDismissRequest = { if (!isCreating) onDismiss() },
        modifier = Modifier.testable("card_scheduler_create_form"),
        title = { Text(localizedString("mobile.scheduler_create_title")) },
        text = {
            FormFields(
                result = result,
                presses = presses,
                below = {
                    if (!isFilledIn && !isCreating) {
                        val reason = localizedString("mobile.scheduler_create_reason")
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testable(
                                if (isRecurring) "btn_scheduler_submit_repeating__reason" else "btn_scheduler_submit_once__reason",
                                reason,
                            )
                        )
                    }
                }
            ) {
                // Task name
                rememberTextInputDriver("input_scheduler_name", name, enabled = !isCreating) { name = it }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(localizedString("mobile.scheduler_name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testable("input_scheduler_name", name),
                    enabled = !isCreating
                )

                // Goal description
                rememberTextInputDriver("input_scheduler_goal", goalDescription, enabled = !isCreating) { goalDescription = it }
                OutlinedTextField(
                    value = goalDescription,
                    onValueChange = { goalDescription = it },
                    label = { Text(localizedString("mobile.scheduler_goal")) },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testable("input_scheduler_goal", goalDescription),
                    enabled = !isCreating
                )

                // Trigger prompt
                rememberTextInputDriver("input_scheduler_prompt", triggerPrompt, enabled = !isCreating) { triggerPrompt = it }
                OutlinedTextField(
                    value = triggerPrompt,
                    onValueChange = { triggerPrompt = it },
                    label = { Text(localizedString("mobile.scheduler_trigger")) },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testable("input_scheduler_prompt", triggerPrompt),
                    enabled = !isCreating,
                    supportingText = { Text(localizedString("mobile.scheduler_trigger_hint")) }
                )

                // Schedule type toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(localizedString("mobile.scheduler_recurring"))
                    Spacer(modifier = Modifier.weight(1f))
                    Switch(
                        checked = isRecurring,
                        onCheckedChange = { isRecurring = it },
                        modifier = Modifier
                            .testableWithHandler("opt_scheduler_repeating", enabled = !isCreating) { isRecurring = !isRecurring }
                            .testable("opt_scheduler_repeating", isRecurring.toString()),
                        enabled = !isCreating
                    )
                }

                // Schedule input based on type
                if (isRecurring) {
                    rememberTextInputDriver("input_scheduler_cron", scheduleCron, enabled = !isCreating) { scheduleCron = it }
                    OutlinedTextField(
                        value = scheduleCron,
                        onValueChange = { scheduleCron = it },
                        label = { Text(localizedString("mobile.scheduler_cron")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testable("input_scheduler_cron", scheduleCron),
                        enabled = !isCreating,
                        supportingText = { Text(localizedString("mobile.scheduler_cron_hint")) }
                    )
                    // The ready-made times say 9 o'clock, and the AI assistant counts in UTC.
                    val inUtc = localizedString("mobile.scheduler_cron_utc", "time", nineInUtc())
                    Text(
                        text = inUtc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testable("txt_scheduler_cron_utc", inUtc)
                    )

                    // Common cron presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SuggestionChip(
                            onClick = { scheduleCron = "0 9 * * *" },
                            label = { Text(localizedString("mobile.scheduler_daily_9am")) },
                            modifier = Modifier.testableWithHandler("btn_scheduler_cron_preset.daily_9am", enabled = !isCreating) { scheduleCron = "0 9 * * *" },
                            enabled = !isCreating
                        )
                        SuggestionChip(
                            onClick = { scheduleCron = "0 9 * * 1" },
                            label = { Text(localizedString("mobile.scheduler_weekly_mon")) },
                            modifier = Modifier.testableWithHandler("btn_scheduler_cron_preset.weekly_mon", enabled = !isCreating) { scheduleCron = "0 9 * * 1" },
                            enabled = !isCreating
                        )
                        SuggestionChip(
                            onClick = { scheduleCron = "0 */2 * * *" },
                            label = { Text(localizedString("mobile.scheduler_every_2h")) },
                            modifier = Modifier.testableWithHandler("btn_scheduler_cron_preset.every_2h", enabled = !isCreating) { scheduleCron = "0 */2 * * *" },
                            enabled = !isCreating
                        )
                    }
                } else {
                    rememberTextInputDriver("input_scheduler_hours", deferHours, enabled = !isCreating) { deferHours = it.filter { c -> c.isDigit() }.take(MAX_HOUR_DIGITS) }
                    OutlinedTextField(
                        value = deferHours,
                        onValueChange = { deferHours = it.filter { c -> c.isDigit() }.take(MAX_HOUR_DIGITS) },
                        label = { Text(localizedString("mobile.scheduler_defer_hours")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testable("input_scheduler_hours", deferHours),
                        enabled = !isCreating,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        supportingText = { Text(localizedString("mobile.scheduler_defer_hint")) }
                    )
                }

            }
        },
        confirmButton = {
            val submit: () -> Unit = {
                val deferUntilValue = if (isRecurring) null else timeInHours(deferHours, kotlinx.datetime.Clock.System.now())
                val cronValue = if (isRecurring) scheduleCron else null

                presses++
                onCreate(name, goalDescription, triggerPrompt, deferUntilValue, cronValue)
            }
            val canSubmit = !isCreating && isFilledIn
            Button(
                onClick = submit,
                modifier = Modifier.testableWithHandler(submitTag, enabled = canSubmit) { submit() },
                enabled = canSubmit
            ) {
                if (isCreating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(localizedString("mobile.common_create"))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableWithHandler("btn_scheduler_create_close", enabled = !isCreating) { onDismiss() },
                enabled = !isCreating
            ) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}
