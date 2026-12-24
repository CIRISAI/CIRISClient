package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.ui.screens.CognitiveStateReading
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
        _currentState.value = CognitiveStateReading(state = state)
    }

    private fun recordFailure(e: Exception) {
        _currentState.value = CognitiveStateReading(state = null, failure = ReadFailure.of(e))
    }

    // Previous cognitive state (after transitions)
    private val _previousState = MutableStateFlow<String?>(null)
    val previousState: StateFlow<String?> = _previousState.asStateFlow()

    // Loading/processing state
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // Transition in progress
    private val _isTransitioning = MutableStateFlow(false)
    val isTransitioning: StateFlow<Boolean> = _isTransitioning.asStateFlow()

    // Status message for UI feedback
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Error message
    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // Polling job
    private var pollingJob: Job? = null
    private var pollingStarted = false

    init {
        logInfo("init", "SessionsViewModel initialized (polling deferred until startPolling() called)")
        // NOTE: Don't auto-start polling here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * Refresh current cognitive state from API
     */
    fun refresh() {
        val method = "refresh"
        logInfo(method, "Fetching current cognitive state")
        _isLoading.value = true
        _errorMessage.value = null

        viewModelScope.launch {
            try {
                logDebug(method, "Calling apiClient.getSystemStatus()")
                val status = apiClient.getSystemStatus()
                val cognitiveState = status.cognitive_state?.uppercase()

                logInfo(method, "Got cognitive state: $cognitiveState (status: ${status.status})")

                if (readState != cognitiveState) {
                    logInfo(method, "State changed: $readState -> $cognitiveState")
                }
                recordRead(cognitiveState)

            } catch (e: Exception) {
                logError(method, "Failed to fetch cognitive state: ${e::class.simpleName}: ${e.message}")
                logError(method, "Stack trace: ${e.stackTraceToString().take(500)}")
                _errorMessage.value = LocalizationHelper.getString("mobile.sessions_error_fetch_failed", mapOf("error" to (e.message ?: "Unknown error")))
                recordFailure(e)
            } finally {
                _isLoading.value = false
            }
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

        pollingJob = viewModelScope.launch {
            var pollCount = 0
            val pace = PollPace()
            while (isActive) {
                pace.pause(POLL_INTERVAL_MS)
                pollCount++
                try {
                    val status = apiClient.getSystemStatus()
                    val cognitiveState = status.cognitive_state?.uppercase()

                    if (readState != cognitiveState || _currentState.value.failure != null) {
                        logInfo(method, "Poll #$pollCount: State changed $readState -> $cognitiveState")
                        recordRead(cognitiveState)
                    } else if (pollCount % 10 == 0) {
                        logDebug(method, "Poll #$pollCount: State unchanged ($cognitiveState)")
                    }
                } catch (e: Exception) {
                    if (pollCount % 10 == 0) {
                        logWarn(method, "Poll #$pollCount failed: ${e.message}")
                    }
                    // A failed poll is not the last state still holding.
                    recordFailure(e)
                }
            }
        }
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
        _errorMessage.value = null
        _statusMessage.value = LocalizationHelper.getString("mobile.sessions_transitioning", mapOf("state" to targetState))

        viewModelScope.launch {
            try {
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
                    val successMessage = LocalizationHelper.getString("mobile.sessions_transitioning", mapOf("state" to targetState.uppercase()))
                    _statusMessage.value = successMessage
                    logInfo(method, "Transition to $targetState accepted; re-reading the state")
                    refresh()

                    // Clear status message after delay
                    delay(3000)
                    if (_statusMessage.value == successMessage) {
                        _statusMessage.value = null
                    }
                } else {
                    logWarn(method, "Transition not initiated: ${response.message}")
                    _statusMessage.value = response.message
                    _errorMessage.value = response.message
                }

            } catch (e: Exception) {
                logError(method, "Transition failed: ${e::class.simpleName}: ${e.message}")
                logError(method, "Stack trace: ${e.stackTraceToString().take(500)}")

                val errorMsg = when (transitionStatus(e)) {
                    400 -> LocalizationHelper.getString("mobile.sessions_error_invalid_state")
                    401 -> LocalizationHelper.getString("mobile.sessions_error_auth_required")
                    403 -> LocalizationHelper.getString("mobile.sessions_error_forbidden")
                    503 -> LocalizationHelper.getString("mobile.sessions_error_not_supported")
                    else -> LocalizationHelper.getString("mobile.sessions_error_failed", mapOf("error" to (e.message ?: "Unknown error")))
                }
                _errorMessage.value = errorMsg
                _statusMessage.value = errorMsg
            } finally {
                _isTransitioning.value = false
            }
        }
    }

    /**
     * Clear error message
     */
    fun clearError() {
        logDebug("clearError", "Clearing error message")
        _errorMessage.value = null
    }

    /**
     * Clear status message
     */
    fun clearStatus() {
        logDebug("clearStatus", "Clearing status message")
        _statusMessage.value = null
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
     * Available when not in WORK, WAKEUP, or SHUTDOWN states
     */
    fun canReturnToWork(): Boolean {
        val current = readState
        // SETUP and WAKEUP_ERROR are states the agent reports (helpers.py:66,
        // health.py:853) and neither accepts WORK as a target.
        val canReturn = current != null &&
            current !in listOf("WORK", "WAKEUP", "SHUTDOWN", "UNKNOWN", "SETUP", "WAKEUP_ERROR")
        logDebug("canReturnToWork", "Current: $current, CanReturn: $canReturn")
        return canReturn
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared, stopping polling")
        super.onCleared()
        stopPolling()
    }
}

/** The HTTP status a failed transition carried, if its message names one. */
internal fun transitionStatus(e: Throwable): Int? =
    Regex("""\bHTTP (\d{3})\b""").find(e.message ?: "")?.groupValues?.get(1)?.toIntOrNull()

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
