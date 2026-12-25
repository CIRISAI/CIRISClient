package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ScheduledTaskData
import ai.ciris.mobile.shared.api.SchedulerStatsData
import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.ScheduledTaskNotifications
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours

/** A cancel the AI assistant did not confirm: the name of the task it was for, and what is known of it. */
data class CancelNotDone(val task: String, val result: NotDone)

/**
 * State for the Scheduler screen. Its three reads stand apart: each has its own answer, or its own reason for having none
 * (CSD-012). A number is drawn only from the answer that carried it, never counted here in its place.
 */
data class SchedulerScreenState(
    /** The word the AI assistant's telemetry has for what it is doing now. */
    val agent: Reading<String> = Reading.Idle,
    val counts: Reading<SchedulerStatsData> = Reading.Idle,
    val list: Reading<List<ScheduledTaskData>> = Reading.Idle,
    /** How many there are where the AI assistant counts more than it listed (from 3.1.3 on it counts them all). */
    val listTotal: Int = 0,
    // Create task dialog state
    val showCreateDialog: Boolean = false,
    val isCreatingTask: Boolean = false,
    /** What the last create came to when the AI assistant did not confirm it: said in the open form, which it was sent from. */
    val createResult: NotDone? = null,
    /** The same of a create whose form is gone: said on the page above the list, and never in a form opened since. */
    val createResultOnPage: NotDone? = null,
    /** The tasks whose cancel is still out. */
    val cancelling: Set<String> = emptySet(),
    /** What the last cancel came to when the AI assistant did not confirm it; null when there is nothing to say. */
    val cancelResult: CancelNotDone? = null,
)

/**
 * When a task runs, as far as the app can say it in words. The AI assistant reads a cron expression in UTC. An expression
 * that is not plainly one of these stays the expression: a guess would name a time the task does not have.
 */
sealed interface TaskTime {
    data class Daily(val at: String) : TaskTime

    /** [day] counts from Sunday, which is 0. */
    data class Weekly(val day: Int, val at: String) : TaskTime
    data class EveryHours(val count: Int) : TaskTime
    data class EveryMinutes(val count: Int) : TaskTime
    data class Cron(val expression: String) : TaskTime
    data class Once(val at: String) : TaskTime

    /** The answer carried neither an expression nor a time. */
    data object NotSaid : TaskTime

    companion object {
        fun of(cron: String?, deferUntil: String?): TaskTime = when {
            cron != null -> inWords(cron) ?: Cron(cron)
            deferUntil != null -> Once(deferUntil)
            else -> NotSaid
        }

        private fun inWords(cron: String): TaskTime? {
            val parts = cron.trim().split(Regex("\\s+"))
            if (parts.size != 5 || parts[2] != "*" || parts[3] != "*") return null
            val (minute, hour) = parts
            val day = parts[4]
            val at = number(hour, 0..23)?.let { h -> number(minute, 0..59)?.let { m -> "${h.twoDigits()}:${m.twoDigits()}" } }
            return when {
                at != null && day == "*" -> Daily(at)
                at != null -> number(day, 0..7)?.let { Weekly(it % 7, at) }
                day != "*" -> null
                minute == "0" -> step(hour, 24)?.let { EveryHours(it) }
                hour == "*" -> step(minute, 60)?.let { EveryMinutes(it) }
                else -> null
            }
        }

        private fun Int.twoDigits() = toString().padStart(2, '0')

        /** Plain digits only: a list, a range or a step is not one number. */
        private fun number(text: String, range: IntRange): Int? =
            text.takeIf { it.length <= 2 && it.all { c -> c in '0'..'9' } }?.toIntOrNull()?.takeIf { it in range }

        /** The n of a step, where n goes into the [whole] without a rest: any other has one wait shorter than n. */
        private fun step(text: String, whole: Int): Int? =
            text.takeIf { it.startsWith("*/") }?.let { number(it.removePrefix("*/"), 1 until whole) }?.takeIf { whole % it == 0 }
    }
}

/** The most digits the hours field takes: more than a thousand years, and a time every part of the way can carry. */
const val MAX_HOUR_DIGITS = 7

/** The time [hours] from [now], as it is sent; null when no number was typed. */
fun timeInHours(hours: String, now: Instant): String? = hours.toLongOrNull()?.let { (now + it.hours).toString() }

/** What nine o'clock UTC is today on a clock in [zone]. */
fun nineInUtc(now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val nine = now.toLocalDateTime(TimeZone.UTC).date.atTime(9, 0).toInstant(TimeZone.UTC)
    return messageTime(nine.toString(), now = nine, zone = zone)
}

/**
 * ViewModel for the Scheduler screen.
 *
 * Features:
 * - Shows scheduled tasks list with status
 * - Displays scheduler statistics
 * - Allows creating one-time and recurring tasks
 * - Allows cancelling scheduled tasks
 * - Shows current cognitive state
 */
class SchedulerViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "SchedulerViewModel"
    }

    private fun log(level: String, method: String, message: String) {
        val fullMessage = "[$method] $message"
        when (level) {
            "DEBUG" -> PlatformLogger.d(TAG, fullMessage)
            "INFO" -> PlatformLogger.i(TAG, fullMessage)
            "WARN" -> PlatformLogger.w(TAG, fullMessage)
            "ERROR" -> PlatformLogger.e(TAG, fullMessage)
            else -> PlatformLogger.i(TAG, fullMessage)
        }
    }

    private fun logDebug(method: String, message: String) = log("DEBUG", method, message)
    private fun logInfo(method: String, message: String) = log("INFO", method, message)
    private fun logWarn(method: String, message: String) = log("WARN", method, message)

    // State
    private val _state = MutableStateFlow(SchedulerScreenState())
    val state: StateFlow<SchedulerScreenState> = _state.asStateFlow()
    private var dataLoadStarted = false

    /** The reads that are out. A new ask replaces its own; leaving the page ends all of them. */
    private var agentJob: Job? = null
    private var countsJob: Job? = null
    private var listJob: Job? = null

    /** Counts the forms, so that what a create came to is said in the form it was sent from, and closes no other. */
    private var form = 0

    init {
        logInfo("init", "SchedulerViewModel initialized")
    }

    /**
     * Start scheduler data loading. A visit starts with nothing read. What a create or a cancel came to while nobody was
     * here stays: it has not been said yet.
     */
    fun startPolling() {
        val method = "startPolling"
        if (dataLoadStarted) {
            logDebug(method, "Data load already started, skipping")
            return
        }
        dataLoadStarted = true
        logInfo(method, "Starting scheduler data loading")
        putBack(keepOutcomes = true)
        readAll()
    }

    /**
     * Stop polling.
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping scheduler polling")
        dataLoadStarted = false
        putBack(keepOutcomes = false)
    }

    /** Nothing of a visit is kept but a write that is still out: that one is not cancelled, and no second one is sent beside it. */
    private fun putBack(keepOutcomes: Boolean) {
        listOf(agentJob, countsJob, listJob).forEach { it?.cancel() }
        _state.update {
            SchedulerScreenState(
                isCreatingTask = it.isCreatingTask,
                cancelling = it.cancelling,
                createResultOnPage = it.createResultOnPage.takeIf { keepOutcomes },
                cancelResult = it.cancelResult.takeIf { keepOutcomes },
            )
        }
    }

    /**
     * Refresh scheduler data. What the last create or cancel came to goes with it: the list that is read now says.
     */
    fun refresh() {
        logInfo("refresh", "Refreshing scheduler data")
        _state.update { it.copy(createResult = null, createResultOnPage = null, cancelResult = null) }
        readAll()
    }

    /** What the AI assistant is doing, the counts and the list, asked together: none waits for another, and each has its own answer. */
    private fun readAll() {
        val method = "readAll"
        agentJob?.cancel()
        countsJob?.cancel()
        listJob?.cancel()
        _state.update { it.copy(agent = Reading.Pending, counts = Reading.Pending, list = Reading.Pending) }
        agentJob = viewModelScope.launch {
            val read = readingOf { apiClient.getUnifiedTelemetry().cognitiveState }
            logInfo(method, "Cognitive state: ${read.stateWord { it }}")
            _state.update { it.copy(agent = read) }
        }
        countsJob = viewModelScope.launch {
            val read = readingOf { apiClient.getSchedulerStats() }
            logInfo(method, "Stats: ${read.stateWord { "pending=${it.tasksPending}" }}")
            _state.update { it.copy(counts = read) }
        }
        listJob = viewModelScope.launch {
            var total = 0
            val read = readingOf { apiClient.getScheduledTasks().also { total = it.total }.tasks }
            logInfo(method, "Tasks: ${read.stateWord { "${it.size} of $total" }}")
            _state.update { it.copy(list = read, listTotal = total) }
        }
    }

    /**
     * Show the create task dialog. What a create from another form came to stays on the page.
     */
    fun showCreateTaskDialog() {
        form++
        _state.update { it.copy(showCreateDialog = true, createResult = null) }
    }

    /**
     * Hide the create task dialog.
     */
    fun hideCreateTaskDialog() {
        _state.update { it.copy(showCreateDialog = false, createResult = null) }
    }

    /**
     * Create a new scheduled task. Sent once: while a create is out no second one is.
     *
     * Created: the form closes and everything is read again. A no: the form stays and says so. No answer: it is not known
     * whether the task was created; the form says that, and everything is read again. Nothing is planned on this device: a
     * reminder here said that the task was running, at a time of its own, whatever the AI assistant did (CSD-012).
     *
     * @param name Task name
     * @param goalDescription What the task aims to achieve
     * @param triggerPrompt Prompt to execute when triggered
     * @param deferUntil ISO timestamp for one-time task (mutually exclusive with scheduleCron)
     * @param scheduleCron Cron expression for recurring task (e.g., "0 9 * * *" for daily at 9am)
     */
    fun createTask(
        name: String,
        goalDescription: String,
        triggerPrompt: String,
        deferUntil: String? = null,
        scheduleCron: String? = null
    ) {
        val method = "createTask"
        if (_state.value.isCreatingTask) {
            logWarn(method, "A create is still out, not sending another")
            return
        }
        logInfo(method, "Creating task (recurring=${scheduleCron != null})")
        _state.update { it.copy(isCreatingTask = true, createResult = null, createResultOnPage = null) }
        val sentFrom = form

        viewModelScope.launch {
            val notDone = outcomeOf {
                val task = apiClient.createScheduledTask(
                    name = name,
                    goalDescription = goalDescription,
                    triggerPrompt = triggerPrompt,
                    deferUntil = deferUntil,
                    scheduleCron = scheduleCron
                )
                logInfo(method, "Task created: ${task.taskId}")
            }
            if (notDone != null) logWarn(method, "Not confirmed: $notDone")
            _state.update {
                val itsForm = it.showCreateDialog && form == sentFrom
                it.copy(
                    isCreatingTask = false,
                    createResult = notDone.takeIf { itsForm },
                    createResultOnPage = notDone.takeUnless { itsForm },
                    showCreateDialog = it.showCreateDialog && (notDone != null || !itsForm)
                )
            }
            // With nobody here the next visit asks for itself.
            if (dataLoadStarted && notDone !is NotDone.Declined) readAll()
        }
    }

    /**
     * Cancel a scheduled task. Sent once: while its cancel is out no second one is. Whatever it comes to, everything is read
     * again: a task the AI assistant no longer holds is declined, and the list that offered it is old.
     */
    fun cancelTask(task: ScheduledTaskData) {
        val method = "cancelTask"
        val taskId = task.taskId
        if (taskId in _state.value.cancelling) {
            logWarn(method, "The cancel of $taskId is still out, not sending another")
            return
        }
        logInfo(method, "Cancelling task: $taskId")
        _state.update { it.copy(cancelling = it.cancelling + taskId, cancelResult = null) }

        viewModelScope.launch {
            val notDone = outcomeOf { apiClient.cancelScheduledTask(taskId) }
            if (notDone == null) {
                logInfo(method, "Task cancelled: $taskId")
                // A reminder that an earlier version of the app planned on this device goes with its task.
                try {
                    ScheduledTaskNotifications.cancelNotification(taskId)
                    ScheduledTaskNotifications.cancelBackgroundWork(taskId)
                } catch (e: Exception) {
                    logWarn(method, "This device's reminder was not taken back: ${errorForLog(e)}")
                }
            } else {
                logWarn(method, "Not confirmed: $notDone")
            }
            _state.update {
                it.copy(
                    cancelling = it.cancelling - taskId,
                    cancelResult = notDone?.let { result -> CancelNotDone(task.name, result) } ?: it.cancelResult
                )
            }
            if (dataLoadStarted) readAll()
        }
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared")
        super.onCleared()
    }
}
