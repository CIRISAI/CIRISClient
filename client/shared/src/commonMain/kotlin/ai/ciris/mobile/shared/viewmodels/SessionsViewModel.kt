package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ui.screens.CognitiveStateReading
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.SESSION_STATES
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the last request to change the state came to, when the AI assistant did not take it (CSD-011 `transition_result`). */
sealed interface TransitionOutcome {
    /** It answered and did not move. [textKey]: the sentence that says why, never its own English. */
    data class Declined(val textKey: String) : TransitionOutcome

    /** No answer, or one that doesn't say whether it moved: the state read again says what holds. */
    data object Unknown : TransitionOutcome
}

/**
 * A 4xx is a no, except a bare 404: that is a device with no AI assistant to pass the request to. Anything else that was
 * thrown leaves open whether the state moved.
 */
internal fun transitionOutcome(e: Throwable): TransitionOutcome {
    val no = e as? AnsweredError ?: return TransitionOutcome.Unknown
    if (no.status !in 400..499 || (no.status == 404 && no.refusal.reasonId == null)) return TransitionOutcome.Unknown
    // Only an administrator of the AI assistant may do this, and that has a sentence of its own.
    val key = if (no.status == 403) "mobile.sessions_error_forbidden" else refusedBecause(no.refusal, no.heldKind, no.carriedSession)
    return TransitionOutcome.Declined(key ?: NOTHING_CHANGED)
}

private const val NOTHING_CHANGED = "mobile.telemetry_declined"

/**
 * SessionsViewModel - Cognitive Session Management
 * Ported from Android SessionsFragment.kt
 *
 * Features:
 * - Current cognitive state monitoring via polling
 * - Initiate DREAM, PLAY, SOLITUDE sessions
 * - Return to WORK state
 * - State transition handling with confirmation
 */
class SessionsViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "SessionsViewModel"
        private const val POLL_INTERVAL_MS = 3000L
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
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    // Current cognitive state
    // Unread until a read succeeds. Never seeded "WORK" (CSD-011).
    private val _currentState = MutableStateFlow(CognitiveStateReading())
    val currentState: StateFlow<CognitiveStateReading> = _currentState.asStateFlow()

    /** The last state actually read, or null. */
    private val readState: String? get() = _currentState.value.state

    private fun recordRead(state: String?) {
        if (readState != state && readState != null) _previousState.value = readState
        _currentState.value = CognitiveStateReading(state = state, answered = true)
    }

    // Every device serves the route itself, with an AI assistant and without: a 404 is a read that failed.
    private fun recordFailure(e: Exception) {
        _currentState.value = CognitiveStateReading(state = null, failure = ReadFailure.of(e).servedEverywhere())
    }

    // Previous cognitive state (after transitions)
    private val _previousState = MutableStateFlow<String?>(null)
    val previousState: StateFlow<String?> = _previousState.asStateFlow()

    // The read the screen's opening, a press of Refresh or a request asked for is out. A timed read keeps the last
    // answer and is not one.
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // Transition in progress
    private val _isTransitioning = MutableStateFlow(false)
    val isTransitioning: StateFlow<Boolean> = _isTransitioning.asStateFlow()

    // What the last request came to, until the next one, a press of Refresh or the next visit
    private val _transition = MutableStateFlow<TransitionOutcome?>(null)
    val transition: StateFlow<TransitionOutcome?> = _transition.asStateFlow()

    // The reads: the one that was asked for, and the timed ones after it
    private var pollingJob: Job? = null
    private var pollingStarted = false

    init {
        logInfo("init", "SessionsViewModel initialized (polling deferred until startPolling() called)")
        // NOTE: Don't auto-start polling here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * The person asks for the state again; what the last request came to is no longer said.
     */
    fun refresh() {
        logInfo("refresh", "Fetching current cognitive state")
        _transition.value = null
        ask()
    }

    /**
     * The opening's read, a press of Refresh and the read after a request: it is loading until the answer lands, and no
     * state of the last visit or the last round stands as this one's (CIRISClient#701, #704). While the screen is open
     * the state is read again every [POLL_INTERVAL_MS], with the last answer kept.
     */
    private fun ask() {
        pollingJob?.cancel()
        _currentState.value = CognitiveStateReading()
        _isLoading.value = true
        pollingJob = viewModelScope.launch {
            readCurrentState()
            _isLoading.value = false
            val pace = PollPace()
            while (isActive && pollingStarted) {
                pace.pause(POLL_INTERVAL_MS)
                readCurrentState()
            }
        }
    }

    private suspend fun readCurrentState() {
        val method = "readCurrentState"
        try {
            val cognitiveState = apiClient.getSystemStatus().cognitive_state?.uppercase()
            if (readState != cognitiveState) logInfo(method, "State: $readState -> $cognitiveState")
            recordRead(cognitiveState)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logWarn(method, "Failed to fetch cognitive state: ${e::class.simpleName}: ${e.message}")
            // A failed read is not the last state still holding.
            recordFailure(e)
        }
    }

    /**
     * Start polling for state updates.
     * Must be called explicitly when the screen becomes visible.
     */
    fun startPolling() {
        val method = "startPolling"
        if (pollingStarted) {
            logDebug(method, "Polling already started, skipping")
            return
        }
        pollingStarted = true
        logInfo(method, "Starting state polling (interval=${POLL_INTERVAL_MS}ms)")
        _transition.value = null
        ask()
    }

    /**
     * Stop polling
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping state polling")
        pollingJob?.cancel()
        pollingJob = null
        pollingStarted = false // Allow restart
    }

    /**
     * Initiate a cognitive session transition
     * @param targetState The target state (DREAM, PLAY, SOLITUDE, WORK)
     */
    fun initiateSession(targetState: String) {
        val method = "initiateSession"
        logInfo(method, "Initiating session transition: $readState -> $targetState")

        if (_isTransitioning.value) {
            logWarn(method, "Transition already in progress, ignoring")
            return
        }

        _isTransitioning.value = true
        _transition.value = null

        viewModelScope.launch {
            val outcome = try {
                val reason = "Requested via KMP Sessions UI"
                logDebug(method, "Calling apiClient.transitionCognitiveState: targetState=$targetState, reason=$reason")
                val response = apiClient.transitionCognitiveState(targetState, reason)

                logInfo(method, "Transition response: success=${response.success}, currentState=${response.currentState}, message=${response.message}")

                if (response.success) {
                    // The agent ACCEPTED a request; it did not report an arrival.
                    // Its `current_state` is read straight after the request and
                    // falls back to the target when unread (runtime.py:365 on
                    // CIRISAgent main), so it is not written as the reading —
                    // the next health read is (CSD-011).
                    _previousState.value = response.previousState?.uppercase()
                    null
                } else {
                    TransitionOutcome.Declined(NOTHING_CHANGED)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Transition failed: ${e::class.simpleName}: ${e.message}")
                transitionOutcome(e)
            }
            _transition.value = outcome
            // Whatever came of it, what holds is what is read now.
            ask()
            _isTransitioning.value = false
        }
    }

    /**
     * Check if a specific state is currently active
     */
    fun isStateActive(state: String): Boolean {
        return readState.equals(state, ignoreCase = true)
    }

    /**
     * Check if session initiation is enabled
     * Can only initiate sessions from WORK state
     */
    fun canInitiateSession(targetState: String): Boolean {
        val canInitiate = readState == "WORK" && targetState != "WORK"
        logDebug("canInitiateSession", "Target: $targetState, Current: $readState, CanInitiate: $canInitiate")
        return canInitiate
    }

    /**
     * Check if return to work is available
     * Available in the three sessions it brings the AI assistant back from
     */
    fun canReturnToWork(): Boolean {
        val current = readState
        val canReturn = current in SESSION_STATES
        logDebug("canReturnToWork", "Current: $current, CanReturn: $canReturn")
        return canReturn
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared, stopping polling")
        super.onCleared()
        stopPolling()
    }
}

/**
 * Data class for state transition response
 * Used internally to parse API response
 */
data class StateTransitionResult(
    val success: Boolean,
    val message: String,
    val currentState: String,
    val previousState: String? = null
)
