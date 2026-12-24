package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.api.RuntimeStateResponse
import ai.ciris.mobile.shared.api.SingleStepResponse
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.platform.answerForLog
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.ui.screens.NextStep
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.RuntimeAct
import ai.ciris.mobile.shared.ui.screens.RuntimeActNote
import ai.ciris.mobile.shared.ui.screens.RuntimeData
import ai.ciris.mobile.shared.ui.screens.RuntimeRead
import ai.ciris.mobile.shared.ui.screens.StepsTaken
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Shared ViewModel for runtime control screen (CSD-024)
 *
 * It lives as long as the app, and what it holds belongs to one visit of the page: a visit starts with nothing read.
 *
 * Features:
 * - Runtime state polling
 * - Pause/Resume/Single-step control
 * - Where the steps of this visit left the AI assistant
 */
class RuntimeViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "RuntimeViewModel"
        private const val POLL_INTERVAL_MS = 2000L // 2 seconds
        private const val PAUSED = "paused"
        private val RUNNING = setOf("active", "running")

        /** What the AI assistant sends in place of a cognitive state it does not know. */
        private val NO_STATE = setOf("", "NONE", "UNKNOWN")

        private const val FINALIZE_ACTION = "FINALIZE_ACTION"

        /** The step points after which the next step only thinks: all of the AI assistant's but the one before its action. */
        private val THINKS_ON = setOf(
            "START_ROUND", "GATHER_CONTEXT", "PERFORM_DMAS", "PERFORM_ASPDMA", "CONSCIENCE_EXECUTION", "RECURSIVE_ASPDMA",
            "RECURSIVE_CONSCIENCE", "PERFORM_ACTION", "ACTION_COMPLETE", "ROUND_COMPLETE",
        )

        /** What the next step does, as this one's answer says it. An answer that does not say leaves it unseen. */
        internal fun nextAfter(step: SingleStepResponse): NextStep = when (step.stepPoint) {
            FINALIZE_ACTION -> step.selectedAction?.let { NextStep.Action(it) } ?: NextStep.Unseen
            in THINKS_ON -> NextStep.Thinking
            else -> NextStep.Unseen
        }

        internal fun readOf(answer: Result<RuntimeStateResponse>): RuntimeRead {
            val said = answer.getOrElse { return notRead(it) }
            val word = said.processorState.lowercase()
            if (word != PAUSED && word !in RUNNING) return RuntimeRead.NotRead(ReadFailure.Failed(null))
            return RuntimeRead.Answered(
                paused = word == PAUSED,
                cognitiveState = said.cognitiveState?.takeUnless { it.trim().uppercase() in NO_STATE },
                queueDepth = said.queueDepth,
            )
        }

        /** A 403, a 423 and a 401 are three different answers, and none of them is a read that failed. */
        private fun notRead(e: Throwable): RuntimeRead {
            val said = e as? AnsweredError
            return when (said?.status) {
                403 -> RuntimeRead.Forbidden
                423 -> RuntimeRead.Held
                401 -> RuntimeRead.Lapsed(refusedBecause(said.refusal, said.heldKind, said.carriedSession) ?: RefusedText.SESSION_ENDED)
                else -> RuntimeRead.NotRead(ReadFailure.of(e).withoutDetail())
            }
        }
    }

    private val _runtimeData = MutableStateFlow(RuntimeData())
    val runtimeData: StateFlow<RuntimeData> = _runtimeData.asStateFlow()

    /** The one loop that reads; null while nobody is on the page. */
    private var pollingJob: Job? = null

    /** Counts the visits: what a press of an earlier one came to is not said on this one. */
    private var visit = 0

    /** The page was opened. It must have a session by then. */
    fun startPolling() {
        PlatformLogger.i(TAG, "Starting runtime polling (interval=${POLL_INTERVAL_MS}ms)")
        putBack()
        ask()
    }

    /** The page was left. */
    fun stopPolling() {
        PlatformLogger.i(TAG, "Stopping runtime polling")
        putBack()
    }

    /** Nothing of a visit is kept but a press that is still out: that one is not cancelled, and none is sent beside it. */
    private fun putBack() {
        visit++
        pollingJob?.cancel()
        pollingJob = null
        _runtimeData.value = RuntimeData(pressing = _runtimeData.value.pressing)
    }

    /** The person asks how it runs now. */
    fun refresh() {
        val now = _runtimeData.value
        if (now.pressing || now.read == RuntimeRead.Pending) return
        _runtimeData.update { it.copy(actNote = null) }
        ask()
    }

    /** Asks now, and then again and again. A read that is out goes: it was asked before what this one is asked for. */
    private fun ask() {
        pollingJob?.cancel()
        _runtimeData.update { it.copy(read = RuntimeRead.Pending) }
        pollingJob = viewModelScope.launch {
            val pace = PollPace()
            while (isActive) {
                val read = readOf(answerTo { apiClient.getRuntimeState() })
                if (read is RuntimeRead.NotRead) PlatformLogger.w(TAG, "Runtime state not read: ${read.failure::class.simpleName} ${read.failure.detail?.let(::answerForLog).orEmpty()}")
                _runtimeData.update { it.copy(read = read, steps = it.steps.takeUnless { read.endsSteps }) }
                pace.pause(POLL_INTERVAL_MS)
            }
        }
    }

    /** Pause runtime processing. */
    fun pauseRuntime() = press(RuntimeAct.PAUSE) { apiClient.pauseRuntime() }

    /** Resume runtime processing. */
    fun resumeRuntime() = press(RuntimeAct.RESUME) { apiClient.resumeRuntime() }

    /** Execute a single step. The page asks first where the step carries out an action, or may. */
    fun singleStep() = press(RuntimeAct.STEP) { apiClient.singleStepProcessor() }

    /** The person is asked before a step: what the last press came to is no longer said. */
    fun clearActNote() = _runtimeData.update { it.copy(actNote = null) }

    /** Sends one act, once: never beside another, and only where the last answer says that it applies. */
    private fun press(act: RuntimeAct, send: suspend () -> Any) {
        val now = _runtimeData.value
        val paused = (now.read as? RuntimeRead.Answered)?.paused ?: return
        if (now.pressing || paused == (act == RuntimeAct.PAUSE)) return
        PlatformLogger.i(TAG, "Sending $act")
        _runtimeData.update { it.copy(pressing = true, actNote = null) }
        val sentOn = visit
        viewModelScope.launch {
            val answer = answerTo(send)
            // A step that was taken leaves the AI assistant paused, as it was read. After anything else it is asked again.
            val asksAgain = pollingJob != null && !(act == RuntimeAct.STEP && answer.isSuccess)
            _runtimeData.update {
                val said = if (visit == sentOn) it.after(act, answer) else it
                said.copy(pressing = false, read = if (asksAgain) RuntimeRead.Pending else said.read)
            }
            if (asksAgain) ask()
        }
    }

    private fun RuntimeData.after(act: RuntimeAct, answer: Result<Any>): RuntimeData {
        val e = answer.exceptionOrNull()
        if (e != null) {
            PlatformLogger.w(TAG, "$act not confirmed: ${errorForLog(e)}")
            // After a no it stands where it stood. With no answer nobody knows where it stands.
            return if (saidNo(e)) copy(actNote = RuntimeActNote.Declined(act, e)) else copy(actNote = RuntimeActNote.Unconfirmed, steps = null)
        }
        val step = answer.getOrNull() as? SingleStepResponse ?: return copy(steps = null)
        if (read.endsSteps) return this
        return copy(
            steps = StepsTaken(
                point = step.stepPoint,
                timeMs = step.processingTimeMs,
                passed = steps?.passed.orEmpty() + listOfNotNull(step.stepPoint),
                next = nextAfter(step),
            )
        )
    }
}
