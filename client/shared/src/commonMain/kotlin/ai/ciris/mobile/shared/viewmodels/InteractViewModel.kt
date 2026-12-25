package ai.ciris.mobile.shared.viewmodels

import ai.ciris.api.models.DocumentPayload
import ai.ciris.api.models.ImagePayload
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.AgentShed
import ai.ciris.mobile.shared.api.AgentShedGaveUp
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.asAgentBackground
import ai.ciris.mobile.shared.api.asAgentUser
import ai.ciris.mobile.shared.api.SystemWarning
import ai.ciris.mobile.shared.api.ReasoningEvent
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.api.ReasoningStreamClient
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.ui.screens.CapacityReading
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.capacityReading
import ai.ciris.mobile.shared.ui.screens.countWord
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import ai.ciris.mobile.shared.ui.screens.graph.AdapterOrbit
import ai.ciris.mobile.shared.ui.screens.graph.PipelineState
import ai.ciris.mobile.shared.ui.screens.graph.orbitFor
import ai.ciris.mobile.shared.auth.TokenManager
import ai.ciris.mobile.shared.models.AccordHaltSeen
import ai.ciris.mobile.shared.models.ActionDetails
import ai.ciris.mobile.shared.models.ActionType
import ai.ciris.mobile.shared.models.ChatMessage
import ai.ciris.mobile.shared.models.MessageType
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.platform.PickedFile
import ai.ciris.mobile.shared.models.AttachmentPolicy
import ai.ciris.mobile.shared.models.AttachmentPolicySource
import ai.ciris.mobile.shared.models.SentAttachment
import ai.ciris.mobile.shared.platform.AttachmentRefusal
import ai.ciris.mobile.shared.platform.AttachmentTypes
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.createEnvFileUpdater
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

/**
 * A bubble emoji that floats up from the agent icon
 */
data class BubbleEmoji(
    val id: Long,
    val emoji: String,
    // Short human-readable summary of the event that spawned this bubble.
    // Lives only as long as the bubble is in flight (or caught).
    val payload: String? = null,
    // Absolute millis when the bubble should pop. Used so a tap handler can
    // distinguish "in flight" (still interactive) from "already expired".
    val expiresAtMs: Long = 0L
)

/**
 * A timeline event - minimal storage (emoji + timestamp + event type)
 */
data class TimelineEvent(
    val emoji: String,
    val eventType: String, // the stream's word for the step; the page has its name
    val timestamp: Long // epoch millis
)

/**
 * Agent processing state for the icon
 */
enum class AgentProcessingState {
    IDLE,       // 💭 - not processing
    PROCESSING  // 🔄 - actively processing
}

/**
 * Shared ViewModel for chat interface
 * Ported from Android InteractFragment.kt
 *
 * Features:
 * - Message history polling
 * - Agent status monitoring
 * - Processing status tracking via SSE bubbles
 * - Message submission
 * - Shutdown controls
 */
/**
 * LLM health status for status bar display
 */
data class LlmHealthStatus(
    val provider: String = "unknown",
    val isHealthy: Boolean = false,
    val model: String = "unknown",
    val isCirisProxy: Boolean = false
)

/**
 * Credit status for status bar display
 */
data class CreditStatus(
    /**
     * The billing credential is no longer valid and only a person can renew it.
     *
     * Distinct from having no credits: the balance may be fine. TokenManager
     * already concluded "interactive login required" and published it as a
     * StateFlow that nothing collected, so for 25 hours the status bar showed 0
     * and every send was blocked with a "buy credits" message against a
     * 398-credit account (CIRISClient#59). This is that conclusion, on the
     * screen where the person is stuck.
     *
     * And distinct from the SESSION. This was `authExpired` and rendered the
     * "your session is no longer valid" banner, whose button signed the
     * person out — for a Google token that had passed its hour while their
     * own agent was answering them (CIRISClient#171). It is a credits state:
     * sends through the hosted proxy pause, and the fix is a fresh provider
     * sign-in that leaves the session alone.
     */
    val billingCredentialStale: Boolean = false,
    /** That refresh is in flight — on desktop the browser is open and the node is being polled. */
    val billingCredentialRefreshing: Boolean = false,
    val hasCredit: Boolean = false,
    val creditsRemaining: Int = 0,
    val freeUsesRemaining: Int = 0,
    val dailyFreeUsesRemaining: Int = 0,
    val dailyFreeUsesLimit: Int = 2,
    val planName: String? = null,
    val isLoaded: Boolean = false
) {
    /**
     * Total available uses (paid + free + daily free)
     */
    val totalAvailable: Int get() = creditsRemaining + freeUsesRemaining + dailyFreeUsesRemaining

    /**
     * Whether user can send a message (has any credits/uses available)
     */
    val canSendMessage: Boolean get() = hasCredit || totalAvailable > 0

    /**
     * Calculate hours until next midnight UTC (when daily credits renew).
     * Returns a value between 0 and 24.
     */
    fun hoursUntilRenewal(): Int {
        val now = Clock.System.now()
        val currentHourUtc = (now.toEpochMilliseconds() / 3600000) % 24
        return (24 - currentHourUtc.toInt()) % 24
    }

    /**
     * Whether daily credits will renew (user has used some daily credits)
     */
    val willRenew: Boolean get() = dailyFreeUsesRemaining < dailyFreeUsesLimit
}

/**
 * Trust status for trust shield display
 */
data class TrustStatus(
    val maxLevel: Int = 0,
    val isLoaded: Boolean = false,
    val keyStatus: String = "none",
    val attestationStatus: String = "not_attempted",
    val levelPending: Boolean = false  // True when waiting for Play Integrity
)

/**
 * Chat's view of a SHED 503 (CIRISClient#173). Runtime self-protection, never
 * DEFER/REJECT wording: those are the agent's decisions, this is not one.
 */
sealed class ChatShedState {
    data object None : ChatShedState()

    /** Counting down to send [nextAttempt] of [maxAttempts]. */
    data class Waiting(val secondsRemaining: Int, val nextAttempt: Int, val maxAttempts: Int) : ChatShedState()

    /** The bounded resend stopped after [attempts] sheds; the text is back in the composer. */
    data class GaveUp(val attempts: Int) : ChatShedState()
}

class InteractViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "InteractViewModel"

        /*
         * THE CHAT SCREEN'S AGENT BUDGET (gate run 39755201812). The agent
         * allows 60 requests a minute per caller (rate_limiter.py:27 @
         * v2.16.2-stable), and every request this process sends it draws on
         * that one bucket. Background traffic is held to HALF of it
         * ([AgentRateGovernor.BACKGROUND_BUDGET_PER_MINUTE] = 30, enforced in
         * the HTTP layer) so a person's send always finds tokens. The
         * intervals below are what fit inside that with room to spare, idle:
         *
         *   history            6 s  → 10/min  (3 s → 20/min only while a reply is awaited)
         *   audit backstop    60 s  →  1/min  (SSE pushes each action as it happens)
         *   health           60 s  →  3/min  (config + services status + WA)
         *   trust            60 s  →  1/min  (verify-status; 5 s only while an attestation is pending)
         *   SSE reconnects            ≤ 2/min  (30 s cap; paced like any poll)
         *   status / adapters          0       (/v1/system/health and /v1/system/adapters
         *                                        are exempt from the agent's limiter)
         *
         * ≈ 17/min idle, ≈ 27/min while a reply is awaited.
         */

        /** History while nothing is awaited: SSE says when the agent acts, this is the backstop. */
        private const val POLL_INTERVAL_MS = 6000L

        /**
         * History while a reply is awaited (from a send until the agent's
         * message lands, at most [REPLY_WAIT_MS]): the reply arrives through
         * this read, so it keeps the old 3 s cadence where it matters.
         */
        private const val REPLY_POLL_INTERVAL_MS = 3000L
        private const val REPLY_WAIT_MS = 90_000L

        /**
         * How often the timeline re-reads the audit trail (CIRISAgent#1073).
         *
         * This used to ride the 3s message poll, so every tick issued TWO
         * requests. With the server's default limit of 60 requests/minute, the
         * message loop alone was 40/min — before status polling (12), trust
         * polling (12) and selection polling (30). The client was tripping its
         * own server's rate limiter, and the 429s were visible in a user's log
         * alongside 171 lines of audit-list chatter.
         *
         * Polling it fast bought nothing: `fetchAndAddLatestAction()` already
         * refreshes the timeline from an SSE push the moment an action occurs,
         * so this is only a backstop for anything SSE missed. 30s is plenty for
         * that, and it takes the message loop from 40 req/min to 20.
         *
         * 30 s → 60 s (gate run 39755201812): the SSE-triggered refresh is
         * the live path, so the backstop's cadence only bounds how stale a
         * MISSED action can be.
         */
        private const val AUDIT_POLL_INTERVAL_MS = 60000L

        /** A history read again after one that failed says so once it has lasted this long: one refused at once must not make the page blink every poll. */
        internal const val READ_AGAIN_SAID_AFTER_MS = 400L
        private const val STATUS_POLL_INTERVAL_MS = 5000L

        /**
         * 30 s → 60 s (gate run 39755201812): each tick is three counted
         * requests (LLM config, CIRIS services status, WA status) for values
         * that change on a settings edit, not by the second; 8/min was a
         * quarter of the background budget. verify-status is read by the
         * trust chip's own loop ([TrustChipPoll]), at the same 60 s once settled.
         */
        private const val HEALTH_POLL_INTERVAL_MS = 60000L

        /**
         * Until the LLM provider is known, ONLY the LLM config is re-read, every
         * 5 s, at most [HEALTH_FAST_MAX_TICKS] times. It used to re-run the whole
         * four-request health fetch every 2 s (~120/min) — and a config read that
         * failed (a 429 among them) kept it in that mode, so a rate-limited agent
         * was asked harder the more it refused.
         */
        private const val HEALTH_FAST_POLL_MS = 5000L
        private const val HEALTH_FAST_MAX_TICKS = 12
        private const val MAX_BUBBLES = 8
        private const val BUBBLE_LIFETIME_MS = 2000L
        private const val MAX_TIMELINE_EVENTS = 100
        // Bounded to keep caught-bubble memory within the 32-bit ARM budget.
        // Worst case: MAX_CAUGHT_BUBBLES × ReasoningEvent.PAYLOAD_MAX_CHARS ≈ 3.8KB.
        private const val MAX_CAUGHT_BUBBLES = 12
        private const val SSE_RECONNECT_BASE_MS = 1000L
        private const val SSE_RECONNECT_MAX_MS = 30000L
        /** Max recent SSE events retained per pipeline stage (ring buffer). */
        private const val STAGE_EVENT_BUFFER = 5
        /** 1 Hz poll cadence for selected-element detail fetches. */
        // FG selection detail poll cadence. Slowed from 1s to 2s after
        // 429s from the agent backend — 0.5 Hz is still fast enough for
        // "live" feel on stage-event streams while halving request
        // pressure on endpoints that feed multiple selection kinds.
        private const val SELECTION_POLL_INTERVAL_MS = 2000L

        /**
         * Tick for selection kinds that cost an HTTP request (CIRISAgent#1073).
         *
         * The 2s tick above exists so nucleus shells re-read the SSE ring
         * buffer and newly-arrived events appear without a manual refresh. That
         * read is LOCAL and free. The other kinds issue real requests on the
         * same tick — and BusArc issues THREE, which is 90 req/min against a
         * server limit of 60, from one selected node.
         *
         * Slowing the whole loop would degrade a live view to fix an HTTP
         * problem, so only the HTTP-backed kinds are slowed. A detail panel
         * refreshing every 8s is still live; 90 req/min is not sustainable.
         */
        private const val SELECTION_HTTP_POLL_INTERVAL_MS = 8000L
    }

    // Device attestation callback for triggering Play Integrity at startup
    private var deviceAttestationCallback: ai.ciris.mobile.shared.DeviceAttestationCallback? = null

    /**
     * Set the device attestation callback for Play Integrity.
     * Should be called after ViewModel creation from CIRISApp.
     */
    fun setDeviceAttestationCallback(callback: ai.ciris.mobile.shared.DeviceAttestationCallback?) {
        logInfo("setDeviceAttestationCallback", "Device attestation callback ${if (callback != null) "SET" else "CLEARED"}")
        deviceAttestationCallback = callback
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

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    /**
     * Clear all cached state. Called during factory reset / wipe
     * to prevent stale messages from appearing after restart.
     */
    fun resetState() {
        val method = "resetState"
        logInfo(method, "Clearing all ViewModel state for clean restart")
        _messages.value = emptyList()
        _inputText.value = ""
        _isConnected.value = false
        _agentStatus.value = "Initializing..."
        _isSending.value = false
        _isLoading.value = true
        _authError.value = null
        authErrorCount = 0
        _historyFailure.value = null
        historyAnswered = false
        runtimeReadJob?.cancel()
        haltReadJob?.cancel()
        _runtimeHold.value = null
        _runtimeRead.value = RuntimeRead.Idle
        _runtimeRefusal.value = null
        _pausedAtStep.value = null
        _accordHalt.value = null
        pollingStarted = false
        isFirstLoad = true
        pollingJob?.cancel()
        pollingJob = null
        // These went on asking with nobody signed in, and the next sign-in started a second status and health poll
        // beside them.
        statusJob?.cancel()
        statusJob = null
        healthJob?.cancel()
        healthJob = null
        trustPollJob?.cancel()
        trustPollJob = null
        // The detail that was open was asked for again and again as well. Dropped here and not by setSelection, which also
        // starts such reads: a page that only signs a person out calls none of their routes.
        selectionPollJob?.cancel()
        selectionPollJob = null
        _selectionKind.value = null
        _selectionDetail.value = null
        sseJob?.cancel()
        sseJob = null
        capacityRefreshJob?.cancel()
        capacityRefreshJob = null
        // The next session's score is not this one's (CSD-004).
        _capacity.value = CapacityReading.Idle
        _cellVizState.value = ai.ciris.mobile.shared.ui.screens.graph.CellVizState.DEFAULT
    }

    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _agentStatus = MutableStateFlow("Initializing...")
    val agentStatus: StateFlow<String> = _agentStatus.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /** Why there is no history to draw: its first read failed and none has answered since (CSD-010). Not "nothing was said yet". */
    private val _historyFailure = MutableStateFlow<ReadFailure?>(null)
    val historyFailure: StateFlow<ReadFailure?> = _historyFailure.asStateFlow()
    private var historyAnswered = false

    private val _processingStatus = MutableStateFlow("")
    val processingStatus: StateFlow<String> = _processingStatus.asStateFlow()

    /**
     * Whether the agent's runtime is paused (CSD-010). The screen's stop is a
     * PAUSE, not a shutdown (Eric, 2026-12-02): the agent holds its work at the
     * next step boundary and resume is on this same surface. Null until the
     * first read answers; the brake is offered meanwhile.
     */
    private val _runtimeHold = MutableStateFlow<RuntimeHold?>(null)
    val runtimeHold: StateFlow<RuntimeHold?> = _runtimeHold.asStateFlow()

    /** Where the last read of it stands. The hold outlives a read that is out or that failed; this is that read. */
    private val _runtimeRead = MutableStateFlow<RuntimeRead>(RuntimeRead.Idle)
    val runtimeRead: StateFlow<RuntimeRead> = _runtimeRead.asStateFlow()

    /** The step the pause holds the agent at, in the agent's word (`current_step`); null when its answer named none. */
    private val _pausedAtStep = MutableStateFlow<String?>(null)
    val pausedAtStep: StateFlow<String?> = _pausedAtStep.asStateFlow()

    /**
     * The accord's halt (`accord_halt`, CSD-010 §2.3.2) as last answered: null until then, and where the agent reports
     * none. While it says halted the page offers neither pause nor resume; the owner's own pause stands behind it.
     */
    private val _accordHalt = MutableStateFlow<AccordHaltSeen?>(null)
    val accordHalt: StateFlow<AccordHaltSeen?> = _accordHalt.asStateFlow()

    private var runtimeReadJob: Job? = null
    private var haltReadJob: Job? = null
    private var runtimeActJob: Job? = null
    private var runtimeActPauses = false

    /** The agent's own words for a pause or resume it declined; null when there is none to show. */
    /** Local bubbles whose send never brought the agent's id: the agent's own copy, once the history holds it, takes their place. */
    private val ownCopyDue = mutableSetOf<String>()

    private val _runtimeRefusal = MutableStateFlow<RuntimeRefusal?>(null)
    val runtimeRefusal: StateFlow<RuntimeRefusal?> = _runtimeRefusal.asStateFlow()

    /** The page opened, or the agent answers again: what holds it is asked anew, and a step named before is not vouched for. */
    fun refreshRuntimeHold() {
        _pausedAtStep.value = null
        readWhatHolds()
    }

    /** The two reads of what holds the agent: on opening, after each press, and after a send that met a hold. */
    private fun readWhatHolds() {
        readRuntimeState()
        askAccordHalt(background = false)
    }

    /** `POST /v1/system/runtime/state`. A 403 means this sign-in can neither read nor change it. */
    private fun readRuntimeState() {
        runtimeReadJob?.cancel()
        runtimeReadJob = viewModelScope.launch {
            _runtimeRead.value = RuntimeRead.Reading
            _runtimeRead.value = try {
                val hold = RuntimeHold.of(apiClient.getRuntimeState().processorState)
                _runtimeHold.value = hold
                if (hold != RuntimeHold.PAUSED) _pausedAtStep.value = null
                RuntimeRead.Answered
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logWarn("readRuntimeState", "runtime state not read: ${errorForLog(e)}")
                // Only a refusal of the READ moves the state. A read that merely
                // failed leaves the last answer standing: a brake must not
                // vanish because one request timed out.
                if (RuntimeHold.forbidden(e)) {
                    _runtimeHold.value = RuntimeHold.UNREADABLE
                    RuntimeRead.Answered
                } else RuntimeRead.Failed(ReadFailure.of(e).servedEverywhere())
            }
            // The read the sentence promised has landed: the hold speaks now.
            if (_runtimeRead.value == RuntimeRead.Answered && _runtimeRefusal.value?.unconfirmed == true) _runtimeRefusal.value = null
        }
    }

    /** One read of the halt at a time, and the last one asked is the one that counts. */
    private fun askAccordHalt(background: Boolean): Job {
        haltReadJob?.cancel()
        return viewModelScope.launch {
            if (background) asAgentBackground { readAccordHalt() } else asAgentUser { readAccordHalt() }
        }.also { haltReadJob = it }
    }

    private suspend fun readAccordHalt() {
        try {
            val stood = _accordHalt.value?.halted == true
            _accordHalt.value = apiClient.getAccordHalt()
            // The halt has ended: whether the owner's pause still stands is the runtime's own answer.
            if (stood && _accordHalt.value?.halted != true) readRuntimeState()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not read is not "no halt": what was last answered stands, as it does for the pause.
            logWarn("readAccordHalt", "accord halt not read: ${errorForLog(e)}")
        }
    }

    /** How often the open page asks for the halt, and how often while one stands: whoever waits for its end watches this page. */
    internal var haltPollMs: Long = 60_000
    internal var standingHaltPollMs: Long = 15_000

    /**
     * Asks for the halt again for as long as the page is open: one that begins has no press of this page behind it, and
     * under one no press is left that would read it again.
     */
    suspend fun watchAccordHalt() {
        val pace = PollPace()
        while (true) {
            pace.pause(if (_accordHalt.value?.halted == true) standingHaltPollMs else haltPollMs)
            askAccordHalt(background = true).join()
        }
    }

    /** One step, no confirm: a pause narrows and has a way back (CC 4.5.13). */
    fun pauseAgent() = runtimeAct(pause = true)

    /** One step. The agent refuses it while an accord halt stands, and says so. */
    fun resumeAgent() = runtimeAct(pause = false)

    private fun runtimeAct(pause: Boolean) {
        // Pressed again while the same press is out: one act. A second request would only come back "Already paused".
        if (runtimeActJob?.isActive == true && runtimeActPauses == pause) return
        runtimeActPauses = pause
        // What was read before the press says nothing about what the press did.
        runtimeReadJob?.cancel()
        runtimeActJob = viewModelScope.launch {
            _runtimeRefusal.value = null
            try {
                val answer = if (pause) apiClient.pauseRuntime() else apiClient.resumeRuntime()
                val hold = RuntimeHold.of(answer.processorState)
                _pausedAtStep.value = answer.currentStep?.takeIf { hold == RuntimeHold.PAUSED && it.isNotBlank() }
                _runtimeHold.value = hold
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logWarn("runtimeAct", "pause=$pause declined: ${errorForLog(e)}")
                if (RuntimeHold.forbidden(e)) _runtimeHold.value = RuntimeHold.UNREADABLE
                else if (classifySendFailure(e) == SendFailure.UNKNOWN) {
                    // No answer: not "the agent refused". The sentence says we cannot tell.
                    _runtimeRefusal.value = RuntimeRefusal(pause, LocalizationHelper.getString("mobile.interact_runtime_unconfirmed"), unconfirmed = true)
                } else _runtimeRefusal.value = RuntimeRefusal(
                    pause,
                    ai.ciris.mobile.shared.api.declinedBecause(e) ?: LocalizationHelper.getString("partnership_queue.reason_none"),
                )
            }
            // The answer's own state is trusted for the button; the read confirms it.
            readWhatHolds()
        }
    }

    /**
     * The agent is shedding new work (503 RESOURCE_SHED, CIRISClient#173):
     * a countdown to the automatic resend, or the resend gave up and the
     * user's text is back in the composer with Retry offered.
     */
    private val _shedState = MutableStateFlow<ChatShedState>(ChatShedState.None)
    val shedState: StateFlow<ChatShedState> = _shedState.asStateFlow()

    /** The wait between shed resends; tests replace it to run the countdown without a clock. */
    internal var shedSleep: suspend (Long) -> Unit = { delay(it) }

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    // Bubble emoji state - emojis float up from agent icon
    private val _bubbleEmojis = MutableStateFlow<List<BubbleEmoji>>(emptyList())
    val bubbleEmojis: StateFlow<List<BubbleEmoji>> = _bubbleEmojis.asStateFlow()

    // Caught bubbles - user tapped a floating bubble to pin it.
    // Payload survives past the 2s float window because the user explicitly asked.
    // Capped at MAX_CAUGHT_BUBBLES to preserve the 32-bit ARM memory budget.
    private val _caughtBubbles = MutableStateFlow<List<BubbleEmoji>>(emptyList())
    val caughtBubbles: StateFlow<List<BubbleEmoji>> = _caughtBubbles.asStateFlow()

    // Adapter orbits - the agent's "body" rendered as satellites around the
    // memory/pipeline cylinder. Fetched once at screen mount; bounded by
    // the number of loaded adapters (< 20 in practice).
    private val _adapterOrbits = MutableStateFlow<List<AdapterOrbit>>(emptyList())
    val adapterOrbits: StateFlow<List<AdapterOrbit>> = _adapterOrbits.asStateFlow()

    // Agent processing state for icon
    private val _agentProcessingState = MutableStateFlow(AgentProcessingState.IDLE)
    val agentProcessingState: StateFlow<AgentProcessingState> = _agentProcessingState.asStateFlow()

    // SSE stream connected
    private val _sseConnected = MutableStateFlow(false)
    val sseConnected: StateFlow<Boolean> = _sseConnected.asStateFlow()

    // Timeline events - minimal storage for bubble net
    private val _timelineEvents = MutableStateFlow<List<TimelineEvent>>(emptyList())
    val timelineEvents: StateFlow<List<TimelineEvent>> = _timelineEvents.asStateFlow()

    // H3ERE pipeline scaffolding state - tracks which pipeline stages are active
    // Labels are localized via LocalizationHelper for multilingual support
    // Note: Initialize with default (English) labels - they will be updated when localization is ready
    private val _pipelineState = MutableStateFlow(PipelineState())
    val pipelineState: StateFlow<PipelineState> = _pipelineState.asStateFlow()

    // Track language observation job
    private var languageObserverJob: Job? = null

    // Show timeline popup
    private val _showTimeline = MutableStateFlow(false)
    val showTimeline: StateFlow<Boolean> = _showTimeline.asStateFlow()

    // Show emoji legend popup
    private val _showLegend = MutableStateFlow(false)
    val showLegend: StateFlow<Boolean> = _showLegend.asStateFlow()

    // LLM health status for status bar
    private val _llmHealth = MutableStateFlow(LlmHealthStatus())
    val llmHealth: StateFlow<LlmHealthStatus> = _llmHealth.asStateFlow()

    // Credit status for status bar (only shown when isCirisProxy)
    private val _creditStatus = MutableStateFlow(CreditStatus())
    val creditStatus: StateFlow<CreditStatus> = _creditStatus.asStateFlow()

    /**
     * The SESSION is no longer valid — TokenManager's conclusion about the
     * CIRIS access token, which only Login renews. Rendered as the session
     * banner; the 3-strikes 401 path in [fetchMessages] is the other way a
     * dead session is noticed, and it navigates to Login outright.
     */
    private val _sessionExpired = MutableStateFlow(false)
    val sessionExpired: StateFlow<Boolean> = _sessionExpired.asStateFlow()

    fun onSessionExpired() {
        _sessionExpired.value = true
    }

    fun onSessionRestored() {
        _sessionExpired.value = false
    }

    /** The BILLING credential needs a person. Carry it to the send path — credits, not session. */
    fun onBillingCredentialStale() {
        _creditStatus.value = _creditStatus.value.copy(billingCredentialStale = true)
    }

    /** A fresh billing credential arrived. A later successful credit load clears it too. */
    fun onBillingCredentialRefreshed() {
        _creditStatus.value = _creditStatus.value.copy(billingCredentialStale = false)
    }

    fun onBillingRefreshStarted() {
        _creditStatus.value = _creditStatus.value.copy(billingCredentialRefreshing = true)
    }

    fun onBillingRefreshFinished() {
        _creditStatus.value = _creditStatus.value.copy(billingCredentialRefreshing = false)
    }

    // Trust status for shield display
    private val _trustStatus = MutableStateFlow(TrustStatus())
    val trustStatus: StateFlow<TrustStatus> = _trustStatus.asStateFlow()

    // Pending deferrals count for WA banner display
    private val _pendingDeferrals = MutableStateFlow(0)
    val pendingDeferrals: StateFlow<Int> = _pendingDeferrals.asStateFlow()

    // System warnings (e.g., no LLM provider configured)
    private val _systemWarnings = MutableStateFlow<List<SystemWarning>>(emptyList())
    val systemWarnings: StateFlow<List<SystemWarning>> = _systemWarnings.asStateFlow()

    // File attachments for current message
    private val _attachedFiles = MutableStateFlow<List<PickedFile>>(emptyList())
    val attachedFiles: StateFlow<List<PickedFile>> = _attachedFiles.asStateFlow()

    /**
     * The last attachment refused — too large, a type the paperclip cannot
     * send, or one past the count — shown until dismissed; never dropped
     * without a word (CIRISClient#217).
     */
    private val _attachmentRefused = MutableStateFlow<AttachmentRefusal?>(null)
    val attachmentRefused: StateFlow<AttachmentRefusal?> = _attachmentRefused.asStateFlow()

    /** The picker refused [refusal] before reading it; say so in the chat. */
    fun refuseAttachment(refusal: ai.ciris.mobile.shared.platform.PickTooLarge) {
        logWarn("refuseAttachment", "a file is ${refusal.sizeBytes} bytes (limit ${refusal.limitBytes})")
        _attachmentRefused.value = AttachmentRefusal.TooLarge(refusal)
    }

    /**
     * The agent's attachment limits (`GET /v1/agent/attachments/policy`),
     * read when chat opens; the client's constants until then, and for good
     * when the agent predates the route (CIRISClient#217).
     */
    private val _attachmentPolicy = MutableStateFlow(AttachmentPolicy.CLIENT_FALLBACK)
    val attachmentPolicy: StateFlow<AttachmentPolicy> = _attachmentPolicy.asStateFlow()
    private val _attachmentPolicySource = MutableStateFlow(AttachmentPolicySource.PENDING)
    val attachmentPolicySource: StateFlow<AttachmentPolicySource> = _attachmentPolicySource.asStateFlow()

    /** The agent's full log zip for the diagnostics panel (CIRISClient#249); this screen has the owner session. */
    suspend fun downloadLogsZip(): ai.ciris.mobile.shared.api.LogsDownload = apiClient.downloadLogsZip()

    /** Read the policy now (chat opening calls [refreshAttachmentPolicy]). */
    suspend fun loadAttachmentPolicy() {
        val method = "loadAttachmentPolicy"
        when (val read = apiClient.getAttachmentPolicy()) {
            is ai.ciris.mobile.shared.api.AttachmentPolicyRead.Live -> {
                logInfo(method, "agent policy: images ${read.policy.imageTypes} ≤${read.policy.imageMaxBytes}B ×${read.policy.maxImages}, " +
                    "documents ${read.policy.documentTypes} ≤${read.policy.documentMaxBytes}B ×${read.policy.maxDocuments}")
                _attachmentPolicy.value = read.policy
                _attachmentPolicySource.value = AttachmentPolicySource.AGENT
            }
            ai.ciris.mobile.shared.api.AttachmentPolicyRead.AgentTooOld -> {
                logWarn(method, "agent predates /v1/agent/attachments/policy (404); using the client's limits")
                _attachmentPolicy.value = AttachmentPolicy.CLIENT_FALLBACK
                _attachmentPolicySource.value = AttachmentPolicySource.FALLBACK_AGENT_TOO_OLD
            }
            is ai.ciris.mobile.shared.api.AttachmentPolicyRead.Failed -> {
                logWarn(method, "attachment policy unavailable (${read.why}); using the client's limits")
                _attachmentPolicy.value = AttachmentPolicy.CLIENT_FALLBACK
                _attachmentPolicySource.value = AttachmentPolicySource.FALLBACK_UNAVAILABLE
            }
        }
    }

    private var attachmentPolicyJob: Job? = null

    /**
     * Waits before each re-read of a policy that could not be read. Gate run
     * 39789325955 (linux-ai, windows-ai): the agent's `auth_127.0.0.1` bucket
     * stayed empty for ~14 s after chat opened, spent by callers this process
     * cannot see, so the read's own 1 s retries all landed inside it and the
     * policy stayed `unavailable` until someone tapped the paperclip.
     */
    internal var policyRetryDelaysMs: List<Long> = listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L)

    /**
     * ONCE per chat open, not once per composition (gate run 39755201812: the
     * screen composed twice and two reads ran side by side, each retrying into
     * the same empty bucket). A read in flight is joined, not doubled; a live
     * policy or an agent known to predate the route is not read again. A read
     * that fails is tried again in the background on [policyRetryDelaysMs].
     */
    fun refreshAttachmentPolicy() {
        if (attachmentPolicyJob?.isActive == true) return
        when (_attachmentPolicySource.value) {
            AttachmentPolicySource.AGENT, AttachmentPolicySource.FALLBACK_AGENT_TOO_OLD -> return
            else -> Unit
        }
        attachmentPolicyJob = viewModelScope.launch {
            loadAttachmentPolicy()
            for (wait in policyRetryDelaysMs) {
                if (_attachmentPolicySource.value != AttachmentPolicySource.FALLBACK_UNAVAILABLE) break
                delay(wait)
                loadAttachmentPolicy()
            }
        }
    }

    /**
     * The paperclip was tapped. A policy that could not be read (a 429 that
     * outlasted its retries, a dropped socket) is read again now — not at the
     * next background retry — so one chat-open burst does not leave the
     * client's constants in force. A live policy, or an agent known to be older
     * than the route, is not re-read. The picker opens either way: attaching
     * never waits on this.
     */
    fun onAttachTapped() {
        if (_attachmentPolicySource.value == AttachmentPolicySource.FALLBACK_UNAVAILABLE) {
            logInfo("onAttachTapped", "attachment policy was unavailable; reading it again")
            attachmentPolicyJob?.cancel()
            refreshAttachmentPolicy()
        }
    }

    fun dismissAttachmentRefusal() {
        _attachmentRefused.value = null
    }

    // CIRIS capacity (ratchet) — drives cell-viz ambient dials. Defaults to
    // CellVizState.DEFAULT so the cell renders as-designed until the first
    // fetch arrives. User-facing only; never piped into agent context.
    private val _cellVizState = MutableStateFlow(
        ai.ciris.mobile.shared.ui.screens.graph.CellVizState.DEFAULT
    )
    val cellVizState: StateFlow<ai.ciris.mobile.shared.ui.screens.graph.CellVizState> =
        _cellVizState.asStateFlow()

    // The same read as Health & Reputation draws it (CSD-004, CSD-044): the numbers as sent, or why there are none.
    private val _capacity = MutableStateFlow<CapacityReading>(CapacityReading.Idle)
    val capacity: StateFlow<CapacityReading> = _capacity.asStateFlow()

    // The device that read was asked of: another one's AI assistant has a score of its own.
    private var capacityAskedOf: String? = null

    // Tier-1 events — bus-arc shimmers on SSE activity. Bounded to a small
    // ring of recent pulses; each self-expires after BUS_PULSE_DURATION_MS
    // via the launched coroutine in [addBusPulse]. Passing the full list
    // to Compose lets multiple concurrent pulses coexist (memory + llm
    // firing on the same thought step is common).
    private val _busPulses = MutableStateFlow<List<ai.ciris.mobile.shared.ui.screens.graph.BusPulse>>(emptyList())
    val busPulses: StateFlow<List<ai.ciris.mobile.shared.ui.screens.graph.BusPulse>> =
        _busPulses.asStateFlow()

    // Tier-1 gratitude motes — warm ejections from the nucleus on
    // task_complete events. Gated by a 3 s cooldown (see canEmitGratitude)
    // so the signal stays meaningful; anything more frequent would blur
    // into ambient noise.
    private val _gratitudePulses =
        MutableStateFlow<List<ai.ciris.mobile.shared.ui.screens.graph.GratitudePulse>>(emptyList())
    val gratitudePulses: StateFlow<List<ai.ciris.mobile.shared.ui.screens.graph.GratitudePulse>> =
        _gratitudePulses.asStateFlow()

    private var lastGratitudeMs: Long = 0L

    // Tier-3 deferral ripple — single concentric wave from nucleus outward
    // on every DEFER action (routing to Wise Authority). Start-timestamp
    // null when idle; set to the event-time on DEFER, cleared ~2.5s later.
    // FSD §2.5.3 + §18 Step 9. The pre-ripple "pause" (rotation slowdown
    // 800ms) is a follow-up — it needs the external rotation driver to
    // read this state too, which this StateFlow makes possible.
    private val _deferralRippleStartMs = MutableStateFlow<Long?>(null)
    val deferralRippleStartMs: StateFlow<Long?> = _deferralRippleStartMs.asStateFlow()

    // Per-stage SSE ring buffer — the data source for the "tap a nucleus
    // shell and see the most recent rationales" demo scenario. Keyed by
    // SSE event_type, capped at STAGE_EVENT_BUFFER capacity per type so
    // memory stays bounded (<= 7 × 5 × ~200 chars ≈ 7 KB worst case).
    //
    // Updated on every ReasoningEvent.Emoji so the buffer always holds
    // the last K events for each stage, independent of FG/BG mode.
    private val _stageEvents = MutableStateFlow<Map<String, List<StageEvent>>>(emptyMap())
    val stageEvents: StateFlow<Map<String, List<StageEvent>>> = _stageEvents.asStateFlow()

    // Current FG selection. Null = nothing selected. Only settable from
    // CellVisualization's tap handler; cleared on every FG → BG
    // transition so re-entering FG starts fresh.
    private val _selectionKind =
        MutableStateFlow<ai.ciris.mobile.shared.ui.screens.graph.SelectionKind?>(null)
    val selectionKind: StateFlow<ai.ciris.mobile.shared.ui.screens.graph.SelectionKind?> =
        _selectionKind.asStateFlow()

    // Polled detail for whatever is currently selected. The poll job
    // swaps endpoints based on `_selectionKind` and writes the raw
    // JSON-parsed body here for the panel composable to render.
    private val _selectionDetail = MutableStateFlow<SelectionDetail?>(null)
    val selectionDetail: StateFlow<SelectionDetail?> = _selectionDetail.asStateFlow()

    /**
     * Horizontal position of the selected element as a 0..1 fraction of
     * the cell viz canvas width. The FG detail panel reads this to
     * anchor itself on the OPPOSITE side — tap on the right, panel
     * appears on the left (and vice-versa) so the user always sees what
     * they tapped.
     */
    private val _selectionAnchorX = MutableStateFlow(0.5f)
    val selectionAnchorX: StateFlow<Float> = _selectionAnchorX.asStateFlow()

    private var selectionPollJob: Job? = null

    private var capacityRefreshJob: Job? = null

    private var pollingJob: Job? = null
    private var statusJob: Job? = null
    private var healthJob: Job? = null
    private var trustPollJob: Job? = null  // The trust chip's one reader (TrustChipPoll); never stops for the session
    private var sseJob: Job? = null
    private var isFirstLoad = true
    private var authErrorCount = 0
    private var bubbleIdCounter = 0L
    private var sseReconnectDelay = SSE_RECONNECT_BASE_MS

    // SSE client for reasoning stream
    private val sseClient = ReasoningStreamClient(
        baseUrl = apiClient.baseUrl,
        getToken = { apiClient.sessionToSend() },
        engine = apiClient.engine,
    )

    // Track if polling has been started (to avoid duplicate starts)
    private var pollingStarted = false

    init {
        logInfo("init", "InteractViewModel initialized (polling deferred until token available)")
        // NOTE: Don't auto-start polling here - wait for startPolling() to be called
        // after auth token is set. This avoids 401 errors during startup.
    }

    /**
     * Observe language changes from LocalizationManager and update pipeline labels.
     * Call this from CIRISApp after localization manager is initialized.
     *
     * This is necessary because the ViewModel is created during composition,
     * but LocalizationManager.initialize() runs in a LaunchedEffect AFTER composition.
     * So we need to update pipeline labels when:
     * 1. Localization finishes loading (strings become available)
     * 2. User changes language
     */
    fun observeLanguageChanges(localizationManager: LocalizationManager) {
        val method = "observeLanguageChanges"
        if (languageObserverJob != null) {
            logDebug(method, "Already observing language changes, skipping")
            return
        }
        logInfo(method, "Starting language observation for pipeline localization")

        languageObserverJob = viewModelScope.launch {
            // Combine isLoading, currentLanguage, and hasExplicitLanguageSelection
            // Only update on: initial load completing OR explicit user language change
            // Skip temporary rotation changes (login screen language cycling)
            kotlinx.coroutines.flow.combine(
                localizationManager.isLoading,
                localizationManager.currentLanguage,
                localizationManager.hasExplicitLanguageSelection
            ) { isLoading, language, isExplicit ->
                Triple(isLoading, language, isExplicit)
            }.collect { (isLoading, language, isExplicit) ->
                if (!isLoading && (isExplicit || language == "en")) {
                    // Update pipeline labels when: localization ready + (explicit selection OR English default)
                    logInfo(method, "Updating pipeline labels for language: $language (explicit=$isExplicit)")
                    _pipelineState.value = _pipelineState.value.withLocalizedLabels { key ->
                        LocalizationHelper.getString("mobile.$key")
                    }
                }
            }
        }
    }

    /**
     * Start all polling and SSE streams.
     * Call this after the auth token has been set on the API client.
     */
    fun startPolling() {
        if (pollingStarted) {
            logDebug("startPolling", "Polling already started, skipping")
            return
        }
        logInfo("startPolling", "Starting polling and SSE streams")
        pollingStarted = true
        startStatusPolling()
        startMessagePolling()
        startHealthPolling()
        startSseStream()
        startFileInjectionObserver()
        fetchAdapterOrbits()
        startCapacityRefresh()
    }

    /**
     * Periodic CIRIS capacity refresh. One immediate fetch then every 15 min
     * while the view is active. Backend caches against the enrichment cache
     * for the same TTL, so worst-case we hit lens once per 15-min window
     * per running occurrence. A failure is non-fatal — the cell viz falls
     * back to [CellVizState.DEFAULT] (neutral), never crashes.
     */
    private fun startCapacityRefresh() {
        if (capacityRefreshJob?.isActive == true) {
            logInfo("startCapacityRefresh", "Job already active, skipping")
            return
        }
        logInfo("startCapacityRefresh", "Starting capacity refresh loop")
        capacityRefreshJob = viewModelScope.launch {
            while (isActive) {
                refreshCapacity()
                delay(15 * 60_000L)  // 15 min
            }
        }
    }

    /**
     * An AI assistant is known to be here and no answer of its is held: ask now rather than in 15 minutes (CSD-004's
     * `entry`, and the person's `retry`). The round that ran before the mode was known may have asked a device with none,
     * or one still starting; and after a switch what is held is the last device's.
     */
    fun askCapacityUnlessHeld() {
        if (capacityAskedOf != apiClient.baseUrl) _capacity.value = CapacityReading.Idle
        if (!pollingStarted || _capacity.value is CapacityReading.Answered) return
        capacityRefreshJob?.cancel()
        capacityRefreshJob = null
        // Why the last read gave none is not this one's answer: while it is out the page says that it is out.
        _capacity.value = CapacityReading.Idle
        startCapacityRefresh()
    }

    /** One read of the round. Not private for the test of a later read that failed: that one is 15 minutes away. */
    internal suspend fun refreshCapacity() {
        val method = "refreshCapacity"
        // AGENT-only: a bare node serves no such route and has nothing to score (CSD-004), so nothing is asked.
        if (apiClient.isNodeMode()) {
            logDebug(method, "[GATE] NODE mode — skipping capacity fetch")
            _capacity.value = CapacityReading.Idle
            return
        }
        logInfo(method, "Starting capacity fetch...")
        capacityAskedOf = apiClient.baseUrl
        // A timed read keeps the last answer while it is out; before the first one there is none to keep.
        if (_capacity.value is CapacityReading.Idle) _capacity.value = CapacityReading.Loading
        try {
            val data = asAgentBackground { apiClient.getCapacity() }
            _capacity.value = capacityReading(data)
            _cellVizState.value = ai.ciris.mobile.shared.ui.screens.graph.CellVizState(
                c = data.c.toFloat(),
                iInt = data.iInt.toFloat(),
                r = data.r.toFloat(),
                iInc = data.iInc.toFloat(),
                s = data.s.toFloat(),
            ).sanitized()
            logInfo(method, "Capacity OK: ${data.category} scope=${data.scope} " +
                    "composite=${data.compositeScore} local=${data.localScore} cached=${data.cached}")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Log at INFO so we can see failures in logcat
            logInfo(method, "Capacity fetch failed: ${errorForLog(e)}")
            // No answer is no score: nothing is worked out here in its place (CSD-004). The AI assistant serves the route,
            // so a 404 with one loaded is a failed read and not a fact about the device.
            _capacity.value = CapacityReading.NotRead(ReadFailure.of(e).servedEverywhere())
        }
    }

    /**
     * Fetch the current adapter list and project each into an [AdapterOrbit]
     * so the LiveGraphBackground can render them as satellites around the
     * cylinder. One-shot — adapters don't change often and the cost is one
     * API round-trip at screen mount.
     */
    private fun fetchAdapterOrbits() {
        val method = "fetchAdapterOrbits"
        viewModelScope.launch {
            try {
                val data = apiClient.listAdapters()
                _adapterOrbits.value = data.adapters.mapIndexed { index, a ->
                    orbitFor(
                        id = a.adapterId,
                        type = a.adapterType,
                        index = index,
                        isActive = a.isRunning
                    )
                }
                logInfo(method, "Loaded ${_adapterOrbits.value.size} adapter orbits")
            } catch (e: Exception) {
                logError(method, "Failed to fetch adapters for orbits: ${errorForLog(e)}")
                // Leave list empty — LiveGraphBackground will just not draw satellites.
            }
        }
    }

    fun onInputTextChanged(text: String) {
        _inputText.value = text
    }

    /**
     * Add a file attachment to the current message.
     * Re-checks count, type and size before adding — a picker can be talked
     * past — and every refusal is shown ([attachmentRefused]), not only logged.
     */
    fun addAttachment(file: PickedFile) {
        val method = "addAttachment"
        val current = _attachedFiles.value
        val policy = _attachmentPolicy.value
        // Type first: a type the agent cannot read has no kind to count against.
        if (!policy.accepts(file.mediaType)) {
            logWarn(method, "a file is ${file.mediaType}, outside the policy's types; refusing")
            _attachmentRefused.value = AttachmentRefusal.UnsupportedType(file.name, file.mediaType)
            return
        }
        val total = policy.maxTotal
        if (total != null && current.size >= total) {
            logWarn(method, "Max attachments ($total) reached, refusing one more")
            _attachmentRefused.value = AttachmentRefusal.TooMany(file.name, total)
            return
        }
        val isImage = policy.isImageType(file.mediaType)
        val sameKind = current.count { policy.isImageType(it.mediaType) == isImage }
        val maxCount = policy.maxCountFor(file.mediaType)
        if (sameKind >= maxCount) {
            logWarn(method, "Max ${if (isImage) "images" else "documents"} ($maxCount) reached, refusing one more")
            _attachmentRefused.value = AttachmentRefusal.TooMany(file.name, maxCount)
            return
        }
        val maxBytes = policy.maxBytesFor(file.mediaType)
        if (file.sizeBytes > maxBytes) {
            logWarn(method, "a file exceeds max size (${file.sizeBytes} > $maxBytes)")
            _attachmentRefused.value =
                AttachmentRefusal.TooLarge(ai.ciris.mobile.shared.platform.PickTooLarge(file.name, file.sizeBytes, maxBytes))
            return
        }
        logInfo(method, "Adding attachment: ${file.mediaType}, ${file.sizeBytes} bytes")
        _attachedFiles.value = current + file
    }

    /**
     * Pair each sent file with the agent's outcome for it. The agent indexes
     * within images[] or documents[] — the same split [sendMessage] made with
     * [PickedFile.isImage] — so (kind, index) names exactly one file.
     */
    private fun withOutcomes(
        files: List<PickedFile>,
        outcomes: List<ai.ciris.mobile.shared.models.AttachmentOutcome>,
    ): List<SentAttachment> {
        var images = 0
        var documents = 0
        return files.map { f ->
            val (kind, index) = if (f.isImage) "image" to images++ else "document" to documents++
            val outcome = outcomes.firstOrNull { it.kind == kind && it.index == index }
            if (outcome?.refused == true) {
                logWarn("sendMessage", "agent refused a file: ${outcome.reason}")
            }
            SentAttachment(f.name, f.mediaType, outcome)
        }
    }

    fun removeAttachment(index: Int) {
        val current = _attachedFiles.value
        if (index in current.indices) {
            logInfo("removeAttachment", "Removing attachment at index $index")
            _attachedFiles.value = current.filterIndexed { i, _ -> i != index }
        }
    }

    fun clearAttachments() {
        _attachedFiles.value = emptyList()
    }

    /**
     * Observe test automation file injection requests.
     * When the test server injects a file, add it as an attachment.
     */
    private fun startFileInjectionObserver() {
        if (!TestAutomation.isEnabled()) return
        val method = "startFileInjectionObserver"
        logInfo(method, "Starting file injection observer for test automation")

        viewModelScope.launch {
            TestAutomation.fileInjectionRequests.collect { file ->
                if (file != null) {
                    logInfo(method, "Test automation injected a file (${file.mediaType})")
                    addAttachment(file)
                    TestAutomation.clearFileInjectionRequest()
                }
            }
        }
    }

    /**
     * Send message to agent
     */
    fun sendMessage() {
        val method = "sendMessage"
        val text = _inputText.value.trim()
        val files = _attachedFiles.value

        if (text.isEmpty() && files.isEmpty()) {
            logDebug(method, "Ignoring empty message with no attachments")
            return
        }
        if (_isSending.value) {
            logDebug(method, "Already sending, ignoring")
            return
        }
        _shedState.value = ChatShedState.None

        // Pre-flight credit check - only when using CIRIS proxy
        val currentCredits = _creditStatus.value
        if (_llmHealth.value.isCirisProxy && _sessionExpired.value) {
            logWarn(method, "Session expired - blocking send until sign-in")
            _messages.value = (_messages.value + ChatMessage(
                id = generateMessageId(),
                text = LocalizationHelper.getString("auth.session_expired"),
                type = MessageType.SYSTEM,
                timestamp = Clock.System.now(),
            )).takeLast(50)
            return
        }
        if (_llmHealth.value.isCirisProxy && currentCredits.billingCredentialStale) {
            // NOT "no credits". The account may be full; the token is stale and
            // only a sign-in fixes it. The purchase message sent people to the
            // Buy button for a problem money cannot solve (CIRISClient#59).
            // And NOT "session expired": the sentence names the credential
            // that lapsed and the sign-in that renews it (CIRISClient#171).
            // Only when the hosted proxy is the LLM — with a BYOK key nothing
            // about chat depends on billing.
            logWarn(method, "Billing credential stale - blocking proxy send until a fresh provider sign-in")
            _messages.value = (_messages.value + ChatMessage(
                id = generateMessageId(),
                text = LocalizationHelper.getString(
                    "mobile.billing_credential_stale",
                    mapOf("provider" to if (ai.ciris.mobile.shared.platform.isIOS()) "Apple" else "Google"),
                ),
                type = MessageType.SYSTEM,
                timestamp = Clock.System.now(),
            )).takeLast(50)
            return
        }
        if (_llmHealth.value.isCirisProxy && currentCredits.isLoaded && !currentCredits.canSendMessage) {
            logWarn(method, "No credits available - blocking send")
            val errorMessage = ChatMessage(
                id = generateMessageId(),
                text = LocalizationHelper.getString("mobile.credits_no_credits"),
                type = MessageType.SYSTEM,
                timestamp = Clock.System.now()
            )
            _messages.value = (_messages.value + errorMessage).takeLast(50)
            return
        }

        logInfo(method, "Sending a message of ${text.length} characters with ${files.size} attachments")

        val localMessageId = generateMessageId()
        val stopsBefore = stopsTaken
        viewModelScope.launch {
            try {
                _isSending.value = true
                _processingStatus.value = LocalizationHelper.getString("mobile.processing_sending")
                _inputText.value = ""
                _attachedFiles.value = emptyList()

                // Build attachment payloads
                val imagePayloads = files.filter { it.isImage }.map { file ->
                    ImagePayload(
                        data = file.dataBase64,
                        mediaType = file.mediaType,
                        filename = file.name
                    )
                }.ifEmpty { null }

                val documentPayloads = files.filter { it.isDocument }.map { file ->
                    DocumentPayload(
                        data = file.dataBase64,
                        mediaType = file.mediaType,
                        filename = file.name
                    )
                }.ifEmpty { null }

                // Add user message to chat immediately with a local placeholder
                // ID. We'll reconcile this to the server's canonical message_id
                // as soon as the send response returns (see below) so that
                // fetchHistory's ID-based dedup does the right thing — the
                // content+timestamp-window fallback at line ~1254 can't rescue
                // us when the agent's retry cascade takes longer than the dedup
                // window (we've seen 300-600s retries in live Tiananmen runs).
                // Files without words go out with some. The bubble says the same ones, in the person's language, as the
                // agent's own copy of the message will.
                val words = text.ifEmpty { LocalizationHelper.getString("mobile.interact_files_only") }
                val userMessage = ChatMessage(
                    id = localMessageId,
                    text = words,
                    type = MessageType.USER,
                    timestamp = Clock.System.now(),
                    attachmentCount = files.size,
                    attachmentNames = files.map { it.name },
                    hasImageAttachments = files.any { it.isImage },
                    hasDocumentAttachments = files.any { it.isDocument },
                    sentAttachments = files.map { SentAttachment(it.name, it.mediaType) },
                )
                _messages.value = (_messages.value + userMessage).takeLast(50)

                logDebug(method, "Calling apiClient.sendMessage with ${imagePayloads?.size ?: 0} images, ${documentPayloads?.size ?: 0} documents")
                // A SHED 503 is refused before any task exists (CIRISAgent
                // base_observer), so resending the SAME request cannot
                // duplicate it. Bounded: AgentShed.MAX_ATTEMPTS sends and
                // MAX_TOTAL_WAIT_SECONDS of waiting.
                val response = try {
                    AgentShed.sendWithShedRetry(
                        onWait = { wait ->
                            if (wait != null) {
                                _shedState.value = ChatShedState.Waiting(wait.secondsRemaining, wait.nextAttempt, wait.maxAttempts)
                                _processingStatus.value = LocalizationHelper.getString(
                                    "mobile.interact_shed_retrying",
                                    mapOf("seconds" to wait.secondsRemaining.toString()),
                                )
                            } else {
                                _shedState.value = ChatShedState.None
                                _processingStatus.value = LocalizationHelper.getString("mobile.processing_sending")
                            }
                        },
                        sleep = shedSleep,
                    ) {
                        apiClient.sendMessage(
                            message = words,
                            images = imagePayloads,
                            documents = documentPayloads
                        )
                    }
                } catch (gaveUp: AgentShedGaveUp) {
                    // Never admitted, so nothing to reconcile: take the
                    // optimistic bubble back and return the text and files to
                    // the composer, where Retry sends them again.
                    logWarn(method, "Agent still shedding after ${gaveUp.attempts} attempts; keeping the user's message")
                    _messages.value = _messages.value.filterNot { it.id == localMessageId }
                    if (_inputText.value.isEmpty()) _inputText.value = text
                    if (_attachedFiles.value.isEmpty()) _attachedFiles.value = files
                    _processingStatus.value = ""
                    _shedState.value = ChatShedState.GaveUp(gaveUp.attempts)
                    return@launch
                }
                logInfo(method, "Message sent successfully: messageId=${response.message_id}")
                replyWaitLeftMs = REPLY_WAIT_MS

                // Reconcile the optimistic user message's ID to the server's
                // canonical message_id. Without this, fetchHistory (which dedups
                // by id at line ~1240) sees server-ID != local-ID and keeps
                // both copies — the user sees their own message twice, once
                // with the local placeholder ID and once with the server ID.
                // ...and put the agent's verdict on each file's chip
                // (CIRISClient#217): a refused file is never silent.
                val verdicts = withOutcomes(files, response.attachments)
                _messages.value = _messages.value.map { msg ->
                    if (msg.id == localMessageId) msg.copy(id = response.message_id, sentAttachments = verdicts) else msg
                }

                // Add agent response to chat
                val agentResponse = response.response
                if (!agentResponse.isNullOrBlank()) {
                    logInfo(method, "The assistant answered with ${agentResponse.length} characters")
                    val agentMessage = ChatMessage(
                        // "<message_id>_response", NOT the bare message_id.
                        //
                        // The bare id is the INTERACTION's id, and the line just
                        // above reconciles the user's own message to it. Giving
                        // the reply the same id put two messages in the list under
                        // one id, and InteractScreen renders
                        // `messages.distinctBy { it.id }` — so the reply won here
                        // and the user's own question silently vanished from the
                        // transcript. The counter underneath reads the UNFILTERED
                        // list, which is why the screen said "Showing last 2
                        // messages" above a single bubble.
                        //
                        // This is the server's own convention, not a new one:
                        // routes/agent.py builds history as message_id for the user
                        // turn and f"{message_id}_response" for the agent turn.
                        // Matching it also keeps fetchHistory's dedupe-by-id
                        // working, which is what the reconcile above exists for.
                        id = "${response.message_id}_response",
                        text = agentResponse,
                        type = MessageType.AGENT,
                        timestamp = Clock.System.now(),
                        reasoning = response.reasoning
                    )
                    _messages.value = (_messages.value + agentMessage).takeLast(50)
                    _processingStatus.value = ""
                } else {
                    logWarn(method, "Empty response from agent")
                    _processingStatus.value = LocalizationHelper.getString("mobile.processing_waiting_response")
                }

            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to send message: ${errorForLog(e)}")
                // Something holds the agent: which of its holds it is, the page asks at once.
                if (e is ai.ciris.mobile.shared.api.AgentHeldException) readWhatHolds()

                when (classifySendFailure(e)) {
                    SendFailure.REFUSED -> {
                        // The agent answered no: the bubble must not look sent,
                        // and the person's words go back where they can edit them.
                        _messages.value = _messages.value.filterNot { it.id == localMessageId }
                        if (_inputText.value.isEmpty()) _inputText.value = text
                        if (_attachedFiles.value.isEmpty()) _attachedFiles.value = files
                        _messages.value = (_messages.value + ChatMessage(
                            id = generateMessageId(),
                            text = when {
                                e is ai.ciris.mobile.shared.api.AgentHeldException ->
                                    LocalizationHelper.getString(
                                        if (e.kind == "stopped_by_owner") "mobile.interact_send_held_owner" else "mobile.interact_send_held"
                                    )
                                isNotSent(e) -> LocalizationHelper.getString("mobile.interact_send_unreachable")
                                else -> LocalizationHelper.getString(sendRefusedKey(e))
                            },
                            type = MessageType.SYSTEM,
                            timestamp = Clock.System.now()
                        )).takeLast(50)
                        _processingStatus.value = ""

                        // If it's a credit error, refresh credit status
                        if ((e as? AnsweredError)?.status == 402) {
                            viewModelScope.launch {
                                fetchHealthData()
                            }
                        }
                    }
                    SendFailure.TAKEN -> {
                        // The agent took the message just before an accord halt and keeps it: the bubble stays, the
                        // composer stays empty, and nothing is offered back to be sent a second time.
                        logInfo(method, "Send held under an accord halt after it was taken: keeping the bubble")
                        ownCopyDue += localMessageId
                        _messages.value = (_messages.value + ChatMessage(
                            id = generateMessageId(),
                            text = LocalizationHelper.getString("mobile.interact_send_taken_held"),
                            type = MessageType.SYSTEM,
                            timestamp = Clock.System.now()
                        )).takeLast(50)
                        _processingStatus.value = ""
                    }
                    SendFailure.UNKNOWN -> {
                        // No answer (timeout, dropped connection, a 5xx that is not
                        // the agent's busy answer). It may have been received: the
                        // bubble stays, marked; the composer is NOT refilled and
                        // nothing is sent again. A later history read that holds
                        // the message replaces the mark.
                        logInfo(method, "Send not confirmed: keeping the bubble, marked")
                        ownCopyDue += localMessageId
                        _messages.value = (_messages.value.map { msg ->
                            if (msg.id == localMessageId) msg.copy(unconfirmed = true) else msg
                        } + ChatMessage(
                            id = generateMessageId(),
                            text = LocalizationHelper.getString(
                                // It was still answering when the person stopped it: that is why, and no error.
                                if (stopsTaken > stopsBefore) "mobile.interact_send_stopped" else "mobile.interact_send_unconfirmed"
                            ),
                            type = MessageType.SYSTEM,
                            timestamp = Clock.System.now()
                        )).takeLast(50)
                        _processingStatus.value = ""
                        replyWaitLeftMs = REPLY_WAIT_MS // the confirming history read comes at the quick cadence
                    }
                }
            } finally {
                _isSending.value = false
            }
        }
    }

    /** Retry after the shed resend gave up: the kept text and files go again. */
    fun retryAfterShed() {
        _shedState.value = ChatShedState.None
        sendMessage()
    }

    /** Close the gave-up notice; the kept text stays in the composer. */
    fun dismissShedNotice() {
        _shedState.value = ChatShedState.None
    }

    /**
     * What the Stop-everything sheet draws after the press: null = nothing
     * pressed, SENDING = the call is out, SENT = the node took the request,
     * NOT_CONFIRMED = refused, timed out or unreachable (the request may or may
     * not have arrived). SENT does not mean the assistant has stopped.
     */
    private val _stopOutcome = MutableStateFlow<StopOutcome?>(null)
    val stopOutcome: StateFlow<StopOutcome?> = _stopOutcome.asStateFlow()
    private var stopPress = 0

    /** The sheet was opened or closed: the next press starts clean, and an answer still in flight is dropped. */
    fun clearStopOutcome() { stopPress++; _stopOutcome.value = null }

    /** How long the health read is asked after an accepted stop before the sheet says it is still running. */
    internal var stopRereadMs: Long = STOP_ASKED_FOR_MS
    internal var stopRereadEveryMs: Long = 1_000
    internal var stopApartMs: Long = STOP_REFUSALS_APART_MS

    /** The stops that were accepted while this app runs. */
    private var stopsTaken = 0

    /** The presses whose answer may still be out. */
    private var stopPresses: List<kotlinx.coroutines.Job> = emptyList()

    /**
     * Ask the assistant's health again after an accepted stop (CSD-145 gap owner-stop-reread), through
     * the node (CIRISServer#1041), and say only what the reads found ([StopEvidence]). Stopped: nobody is found by any
     * read over [STOP_REFUSALS_APART_MS], either because the node stops with it (an embedded install, desktop or phone), or because a node that
     * outlives it says that it can't reach it. Still running: the last read was answered by it. A single read can take the
     * whole time, so after one that found nobody it is asked on until that is settled. Where the last read told
     * nothing, it is unclear, and is said to be.
     */
    private suspend fun rereadAfterStop(): StopOutcome = whatBecameOfTheStop(stopRereadMs, stopRereadEveryMs, stopApartMs) {
        try {
            evidenceOf(apiClient.getNodeHealth()) ?: askTheAssistantItself()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            evidenceOf(e)
        }
    }

    /** A route the node doesn't serve itself but passes on: only there does it say that it can't reach the assistant. */
    private suspend fun askTheAssistantItself(): StopEvidence =
        kotlinx.coroutines.withTimeoutOrNull(5_000) { apiClient.getAgentConditions(); StopEvidence.ANSWERS } ?: StopEvidence.NOTHING

    /** "Look again" where it wasn't over or couldn't be told: only the health is asked, nothing is sent a second time. */
    fun checkStopAgain() {
        if (_stopOutcome.value?.mayLookAgain != true) return
        val press = stopPress
        _stopOutcome.value = StopOutcome.SENT
        viewModelScope.launch {
            val after = rereadAfterStop()
            if (press == stopPress) _stopOutcome.value = after
        }
    }

    /**
     * Initiate shutdown
     */
    fun shutdown(emergency: Boolean = false) {
        val method = "shutdown"
        logInfo(method, "Initiating shutdown: emergency=$emergency")
        val press = if (emergency) ++stopPress else stopPress
        if (emergency) _stopOutcome.value = StopOutcome.SENDING
        val earlier = stopPresses.filter { it.isActive }

        val job = viewModelScope.launch {
            try {
                if (emergency) {
                    logWarn(method, "Emergency shutdown triggered")
                    apiClient.emergencyShutdown()
                } else {
                    logInfo(method, "Graceful shutdown triggered")
                    apiClient.initiateShutdown()
                }

                logInfo(method, if (emergency) "Emergency shutdown requested" else "Shutdown requested")
                if (emergency) stopsTaken++
                if (emergency && press == stopPress) {
                    _stopOutcome.value = StopOutcome.SENT
                    val after = rereadAfterStop()
                    if (press == stopPress) _stopOutcome.value = after
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Shutdown failed: ${errorForLog(e)}")
                if (!emergency || press != stopPress) return@launch
                // Pressed again with no answer to it, after a stop that was accepted: that one may have ended the assistant
                // meanwhile, so it is asked. Where it hasn't, this press is what isn't confirmed. The answer to a press just
                // before can still be out when this one is dropped: it is waited for, because it may say that the stop was taken.
                if (stopsTaken == 0) earlier.forEach { it.join() }
                if (press != stopPress) return@launch
                if (stopsTaken > 0 && e !is ai.ciris.mobile.shared.api.NodeRefusal && e !is AnsweredError) {
                    _stopOutcome.value = StopOutcome.SENT
                    val after = rereadAfterStop()
                    if (press == stopPress) _stopOutcome.value = after.takeIf { it == StopOutcome.STOPPED || it == StopOutcome.STILL_ENDING } ?: StopOutcome.NOT_CONFIRMED
                } else {
                    _stopOutcome.value = StopOutcome.NOT_CONFIRMED
                }
            }
        }
        if (emergency) stopPresses = earlier + job
    }

    /**
     * Poll for agent status
     * Fast polls (200ms) until cognitive_state is available, then switches to normal interval
     */
    private fun startStatusPolling() {
        val method = "startStatusPolling"
        logInfo(method, "Starting status polling (fast until agent ready)")

        statusJob = viewModelScope.launch {
            var pollCount = 0
            var agentReady = false  // True once the agent has answered the poll at all
            val FAST_POLL_MS = 200L

            val pace = PollPace()
            while (isActive) {
                pollCount++
                try {
                    val status = apiClient.getSystemStatus()
                    val wasConnected = _isConnected.value
                    // "Can the user type?", not "is every subsystem nominal?".
                    //
                    // This was `status == "healthy"`, a single exact-string match
                    // that gates the entire composer — text field, attach and send.
                    // The agent reported "initializing" forever (a public method
                    // the health check probed for did not exist), so the field,
                    // attach and send buttons were all dead on an agent that was
                    // in WORK, answering messages and sealing traces. Nothing on
                    // screen said why; the user simply could not type.
                    //
                    // A reachable agent that reports a cognitive state is talking
                    // to us and can accept input. Degraded is not offline, and
                    // "some subsystem is unhappy" is not a reason to take away
                    // someone's keyboard — if a send then fails, the send path
                    // surfaces that error, which is where it belongs.
                    _isConnected.value = status.status == "healthy" || status.cognitive_state != null

                    // Check if we got a real cognitive state
                    val cognitiveState = status.cognitive_state
                    // Null is no state: not "Starting...", not a working state, and no
                    // reason to poll fast (the agent answered; it just names nothing,
                    // e.g. while its owner's stop holds it).
                    _agentStatus.value = cognitiveState?.uppercase().orEmpty()
                    if (!agentReady) {
                        agentReady = true
                        logInfo(method, "Agent answered with state: ${_agentStatus.value.ifEmpty { "(none)" }}")
                    }

                    if (_isConnected.value != wasConnected) {
                        logInfo(method, "Connection state changed: ${wasConnected} -> ${_isConnected.value}")
                    }
                    if (pollCount % 10 == 0) {
                        logDebug(method, "Status poll #$pollCount: connected=${_isConnected.value}, state=${_agentStatus.value}")
                    }
                } catch (e: Exception) {
                    if (!isActive) break  // A sign-out cut this read off: it says nothing about the AI assistant.
                    if (_isConnected.value) {
                        logError(method, "Status poll failed: ${errorForLog(e)}")
                    }
                    _isConnected.value = false
                    _agentStatus.value = "Disconnected"
                }

                // Fast poll until agent ready, then normal interval
                pace.pause(if (agentReady) STATUS_POLL_INTERVAL_MS else FAST_POLL_MS)
            }
        }
    }

    /**
     * Poll for LLM health, credits, and trust status (less frequent)
     * Fast polls (2s) until LLM health is loaded, then switches to normal interval.
     * Note: Using 2s to avoid rate limiting (429) from the /setup/config endpoint.
     */
    private fun startHealthPolling() {
        val method = "startHealthPolling"
        logInfo(method, "Starting health polling (fast until LLM ready)")

        healthJob = viewModelScope.launch {
            var llmReady = false  // True once LLM health is loaded successfully
            var fastTicks = 0

            val pace = PollPace()
            asAgentBackground { fetchHealthData() }
            while (isActive) {
                // Check if LLM health was loaded (provider is not "unknown" anymore)
                if (!llmReady && _llmHealth.value.provider != "unknown") {
                    llmReady = true
                    logInfo(method, "LLM health ready: provider=${_llmHealth.value.provider}")
                }
                if (!llmReady && fastTicks < HEALTH_FAST_MAX_TICKS) {
                    // Only the read that decides readiness, and bounded.
                    fastTicks++
                    pace.pause(HEALTH_FAST_POLL_MS)
                    asAgentBackground { fetchHealthData(llmOnly = true) }
                } else {
                    pace.pause(HEALTH_POLL_INTERVAL_MS)
                    asAgentBackground { fetchHealthData() }
                }
            }
        }

        // The trust chip has its own reader, which never stops for the session (CIRISClient#456).
        startTrustPolling()
    }

    /**
     * The trust chip's reader ([TrustChipPoll], CIRISClient#456): every 5 s while an attestation is pending, every
     * 60 s once the level is settled, backing off after a read that failed, and never stopping. A failed read is
     * published as not read, never as a level. It also asks for the device attestation when the level is pending.
     */
    private val trustPoll = TrustChipPoll(
        // Until the chip has a level, the person is looking at "…": that read is theirs, not a poll's, and is
        // never queued behind ambient reads (CIRISClient#494: on a phone the first level came 28 s after the
        // chat opened, with no read failing). Once loaded, it is a poll again.
        read = {
            if (_trustStatus.value.isLoaded) asAgentBackground { apiClient.getVerifyStatus() }
            else asAgentUser { apiClient.getVerifyStatus() }
        },
        publish = { status ->
            val before = _trustStatus.value
            _trustStatus.value = status
            if (status.isLoaded && !status.levelPending) attestationAsk.settled()
            if (status.isLoaded && (status.maxLevel != before.maxLevel || status.levelPending != before.levelPending)) {
                logInfo("trustPoll", "Trust: level=${status.maxLevel}/5, pending=${status.levelPending} (was ${before.maxLevel}, pending=${before.levelPending})")
            }
        },
        onPending = { requestDeviceAttestation() },
        log = { logWarn("trustPoll", it) },
    )

    /** When the device attestation is asked for, and asked for again ([DeviceAttestationAsk], CIRISClient#476). */
    private val attestationAsk = DeviceAttestationAsk { kotlinx.datetime.Clock.System.now().toEpochMilliseconds() }
    private var noAttestationHostSaid = false

    private fun startTrustPolling(initialDelayMs: Long = 2000L) {
        if (trustPollJob?.isActive == true) return
        logInfo("startTrustPolling", "Starting the trust chip's reader")
        // Wait a bit for the first health read to go out.
        trustPollJob = viewModelScope.launch { trustPoll.run(initialDelayMs) }
    }

    /**
     * Level pending: ask the host for the device attestation (Play Integrity), now and again while the level
     * stays pending ([DeviceAttestationAsk]). It was asked once per process, so an ask that failed was the last
     * (CIRISClient#476). A host that offers none is said once in the log, not passed over in silence.
     */
    private fun requestDeviceAttestation() {
        val method = "requestDeviceAttestation"
        val callback = deviceAttestationCallback
        if (callback == null) {
            if (!noAttestationHostSaid) {
                noAttestationHostSaid = true
                logWarn(method, "the level is pending and this host offers no device attestation: nothing to ask, the level stays pending")
            }
            return
        }
        if (!attestationAsk.dueOnPending()) return
        logInfo(method, "Level pending=true, asking the host for the device attestation...")
        callback.onDeviceAttestationRequested { result ->
            logInfo(method, "Device attestation completed: ${result::class.simpleName}")
            // The backend re-attests with the device attestation included; read it once it has had time to.
            viewModelScope.launch {
                delay(2000)
                trustPoll.readNow()
            }
        }
    }

    /**
     * Fetch LLM health and credits (trust is [trustPoll]'s)
     */
    private suspend fun fetchHealthData(llmOnly: Boolean = false) {
        val method = "fetchHealthData"
        try {
            // Fetch LLM config for health status
            // First try API, fall back to local .env file if API fails (e.g., 401)
            var configLoaded = false
            try {
                val config = apiClient.getLlmConfig()
                _llmHealth.value = LlmHealthStatus(
                    provider = config.provider,
                    isHealthy = config.apiKeySet || config.isCirisProxy,
                    model = config.model,
                    isCirisProxy = config.isCirisProxy
                )
                logDebug(method, "LLM health from API: provider=${config.provider}, isCirisProxy=${config.isCirisProxy}")
                configLoaded = true

                // Only fetch credits if using CIRIS proxy
                if (config.isCirisProxy) {
                    try {
                        val credits = apiClient.getCredits()
                        _creditStatus.value = CreditStatus(
                            hasCredit = credits.hasCredit,
                            creditsRemaining = credits.creditsRemaining,
                            freeUsesRemaining = credits.freeUsesRemaining,
                            dailyFreeUsesRemaining = credits.dailyFreeUsesRemaining ?: 0,
                            planName = credits.planName,
                            isLoaded = true
                        )
                        logDebug(method, "Credits: paid=${credits.creditsRemaining}, free=${credits.freeUsesRemaining}, daily=${credits.dailyFreeUsesRemaining}")
                    } catch (e: Exception) {
                        logWarn(method, "Failed to fetch credits: ${errorForLog(e)}")
                    }
                }
            } catch (e: Exception) {
                logWarn(method, "Failed to fetch LLM config from API: ${errorForLog(e)}")
            }

            // Fallback: Read from local .env file if API failed
            if (!configLoaded && _llmHealth.value.provider == "unknown") {
                try {
                    val envConfig = createEnvFileUpdater().readLlmConfig()
                    if (envConfig != null) {
                        _llmHealth.value = LlmHealthStatus(
                            provider = envConfig.provider,
                            isHealthy = envConfig.apiKeySet || envConfig.isCirisProxy,
                            model = envConfig.model ?: "unknown",
                            isCirisProxy = envConfig.isCirisProxy
                        )
                        logInfo(method, "LLM health from .env fallback: provider=${envConfig.provider}, isCirisProxy=${envConfig.isCirisProxy}")
                    }
                } catch (e: Exception) {
                    logWarn(method, "Failed to read LLM config from .env: ${errorForLog(e)}")
                }
            }
            if (llmOnly) return

            // Fetch pending deferrals count for WA banner: the ones its page lists. The agent's own count
            // (GET /v1/wa/status) holds a shipped template's base link too, which nobody is asked about (#410).
            try {
                val pending = if (apiClient.isNodeMode()) 0
                else ai.ciris.mobile.shared.approvals.ClaimAnchor.shown(apiClient.getDeferralList().deferrals)
                    .count { it.status.equals("pending", ignoreCase = true) }
                val prevCount = _pendingDeferrals.value
                _pendingDeferrals.value = pending
                if (pending != prevCount && pending > 0) {
                    logInfo(method, "Pending deferrals: $pending")
                }
            } catch (e: Exception) {
                logDebug(method, "Failed to fetch the deferrals: ${errorForLog(e)}")
            }

            // Fetch system warnings (e.g., no LLM provider)
            try {
                val systemHealth = apiClient.getSystemHealth()
                _systemWarnings.value = systemHealth.warnings
                if (systemHealth.warnings.isNotEmpty()) {
                    logInfo(method, "System warnings: ${systemHealth.warnings.map { it.code }}")
                }
            } catch (e: Exception) {
                logDebug(method, "Failed to fetch system health: ${errorForLog(e)}")
            }
        } catch (e: Exception) {
            logWarn(method, "Health polling error: ${errorForLog(e)}")
        }
    }

    /**
     * Read the trust status now (the screen opening): the reader is started if it is not running, its wait is cut
     * short, and its back-off starts over.
     */
    fun refreshTrustStatus() {
        startTrustPolling(initialDelayMs = 0L)
        trustPoll.readNow()
    }

    /** The app came back to the foreground: a chip that could not be read while it was away is read now. */
    fun onAppForeground() {
        if (pollingStarted) trustPoll.readNow()
    }

    /**
     * Poll for message history and audit actions
     */
    private fun startMessagePolling() {
        val method = "startMessagePolling"
        logInfo(method, "Starting message polling (interval=${POLL_INTERVAL_MS}ms)")

        pollingJob = viewModelScope.launch {
            // Time since the audit backstop last ran, counted in this loop's
            // own waits (a wall clock here would not follow virtual time in
            // AgentRateBudgetTest, and nothing else needs it).
            var sinceAuditMs = AUDIT_POLL_INTERVAL_MS
            val pace = PollPace()
            while (isActive) {
                try {
                    readHistory()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logError(method, "Message polling failed: ${errorForLog(e)}")
                } finally {
                    // The chat's spinner is the history's, and ends with it: it used to wait for the
                    // audit read below too, 8 s more on a phone (CIRISClient#494).
                    if (isFirstLoad) logInfo(method, "First load complete")
                    _isLoading.value = false
                    isFirstLoad = false
                }
                try {
                    // Audit actions are pushed by SSE as they happen; this is a
                    // slow backstop, NOT the live path. Riding the 3s poll here
                    // doubled the request rate and tripped the server's own
                    // rate limiter (#1073).
                    if (sinceAuditMs >= AUDIT_POLL_INTERVAL_MS) {
                        sinceAuditMs = 0L
                        fetchAuditActions()
                    }
                } catch (e: Exception) {
                    logError(method, "Audit backstop failed: ${errorForLog(e)}")
                }
                val interval = pace.pause(if (replyWaitLeftMs > 0) REPLY_POLL_INTERVAL_MS else POLL_INTERVAL_MS)
                sinceAuditMs += interval
                replyWaitLeftMs = (replyWaitLeftMs - interval).coerceAtLeast(0L)
            }
        }
    }

    /**
     * How much longer history is read at [REPLY_POLL_INTERVAL_MS]: set when a
     * send is admitted, cleared when the agent's message lands.
     */
    private var replyWaitLeftMs = 0L

    /**
     * Fetch message history from API
     */
    fun clearAuthError() {
        _authError.value = null
        authErrorCount = 0
    }

    /** One read of the history. After one that failed, reading again is said once it lasts: `loading`, no longer `error`. */
    private suspend fun readHistory() = coroutineScope {
        val lasting = if (_historyFailure.value == null) null else launch {
            delay(READ_AGAIN_SAID_AFTER_MS)
            _isLoading.value = true
        }
        try {
            fetchHistory()
        } finally {
            lasting?.cancel()
        }
    }

    private suspend fun fetchHistory() {
        val method = "fetchHistory"
        try {
            // The first read fills an empty chat the person is watching spin (CIRISClient#494: 24 s on a phone);
            // every later read is a poll.
            val messages = if (isFirstLoad) asAgentUser { apiClient.getMessages(limit = 50) }
            else asAgentBackground { apiClient.getMessages(limit = 50) }
            historyAnswered = true
            _historyFailure.value = null
            // Success - clear any auth error
            if (_authError.value != null) {
                logInfo(method, "Auth restored, clearing error")
                _authError.value = null
                authErrorCount = 0
            }
            if (messages.isNotEmpty()) {
                logDebug(method, "Fetched ${messages.size} messages from API")
                // Deduplicate by ID (API might return same message from multiple channels)
                val deduplicatedMessages = messages
                    .distinctBy { it.id }
                    .sortedBy { it.timestamp }
                    .takeLast(50)

                // Check if there are new messages
                val existingIds = _messages.value.map { it.id }.toSet()
                val newMessages = deduplicatedMessages.filter { it.id !in existingIds }
                if (newMessages.isNotEmpty()) {
                    // Merge with existing messages to preserve action entries
                    // Use content + timestamp window deduplication for USER messages
                    // (local ID vs server ID differ, but we don't want to collapse
                    // legitimately repeated messages like "ok" sent at different times)
                    val previousSize = _messages.value.size
                    // A send the agent never confirmed is replaced by the agent's own
                    // copy once history holds it (same words, not older than the send).
                    // Only rows NEW in this read can confirm, and one row confirms one bubble.
                    val arrived = newMessages.filter { it.type == MessageType.USER }.toMutableList()
                    val kept = _messages.value.filterNot { local ->
                        if (local.id !in ownCopyDue) return@filterNot false
                        val i = arrived.indexOfFirst {
                            it.text == local.text &&
                                it.timestamp.toEpochMilliseconds() >= local.timestamp.toEpochMilliseconds() - 30_000
                        }
                        if (i >= 0) { arrived.removeAt(i); ownCopyDue -= local.id; true } else false
                    }
                    val allMessages = (kept + deduplicatedMessages)
                        .distinctBy { msg ->
                            when (msg.type) {
                                MessageType.USER -> if (msg.id in ownCopyDue) "UNCONFIRMED:${msg.id}" else {
                                    // Dedupe USER messages by content + timestamp window (30 sec)
                                    // Wide window because optimistic local add and server fetch
                                    // can have different timestamps
                                    val timestampWindow = msg.timestamp.toEpochMilliseconds() / 30000
                                    "USER:${msg.text}:$timestampWindow"
                                }
                                MessageType.AGENT -> {
                                    // Dedupe AGENT messages by content + timestamp window (30 sec)
                                    val timestampWindow = msg.timestamp.toEpochMilliseconds() / 30000
                                    "AGENT:${msg.text}:$timestampWindow"
                                }
                                else -> msg.id // ACTION messages use ID
                            }
                        }
                        .sortedBy { it.timestamp }
                        .takeLast(50)
                    if (allMessages.size > previousSize) {
                        logInfo(method, "Added ${allMessages.size - previousSize} new messages to chat")
                    }
                    if (newMessages.any { it.type == MessageType.AGENT }) replyWaitLeftMs = 0L
                    _messages.value = allMessages
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Until one has answered there is nothing to draw, and that is said; afterwards the rows stay as they are.
            if (!historyAnswered) _historyFailure.value = ReadFailure.of(e).servedEverywhere()

            if ((e as? AnsweredError)?.status == 401) {
                authErrorCount++
                logWarn(method, "Auth error #$authErrorCount: ${errorForLog(e)}")
                // On first auth error, trigger automatic token refresh via TokenManager
                if (authErrorCount == 1) {
                    logInfo(method, "Triggering automatic token refresh via TokenManager")
                    TokenManager.shared?.on401Error()
                }
                // Only show error after 3 consecutive failures to avoid flashing during token refresh
                if (authErrorCount >= 3 && _authError.value == null) {
                    logError(method, "Persistent auth error (3+ failures) - showing UI notification")
                    _authError.value = "Session expired. Please sign in again."
                }
            } else {
                logWarn(method, "Non-auth error: ${errorForLog(e)}")
            }

            // Log on first load
            if (isFirstLoad) {
                logWarn(method, "Failed to fetch history on first load: ${errorForLog(e)}")
            }
        }
    }

    // Track action IDs we've already added to avoid duplicates
    private val addedActionIds = mutableSetOf<String>()


    /**
     * Fetch recent audit actions and add them to the chat timeline.
     * Called on load and during polling to keep timeline up to date.
     */
    private suspend fun fetchAuditActions() {
        val method = "fetchAuditActions"

        try {
            // Fetch recent audit entries (all types, we'll filter by action types)
            val entries = asAgentBackground { apiClient.getAuditEntries(
                limit = 50,
                offset = 0
            ) }

            if (entries.entries.isEmpty()) {
                return
            }

            val newActionMessages = mutableListOf<ChatMessage>()

            // Get current message IDs to check if actions need re-adding after history refresh
            val currentMessageIds = _messages.value.map { it.id }.toSet()

            logDebug(method, "Processing ${entries.entries.size} entries, currentMessageIds=${currentMessageIds.size}")
            for (entry in entries.entries) {
                val actionMessageId = "action_${entry.id}"

                // Skip if already in current messages (already displayed)
                if (actionMessageId in currentMessageIds) {
                    continue
                }

                // Check if this is one of the 10 action types
                val actionType = ActionType.fromAuditEventType(entry.action)
                if (actionType == null) {
                    continue
                }

                // Skip SPEAK and TASK_COMPLETE - not interesting for timeline display
                // SPEAK is already shown as a chat message, TASK_COMPLETE is just a marker
                if (actionType == ActionType.SPEAK || actionType == ActionType.TASK_COMPLETE) {
                    continue
                }

                logDebug(method, "ADD ${entry.id}: ${actionType.name} from '${entry.action}'")


                // Track that we've processed this entry (for SSE deduplication)
                addedActionIds.add(entry.id)

                // Extract details from metadata
                val metadata = entry.context?.metadata
                val outcome = entry.context?.outcome
                    ?: metadata?.get("outcome")?.jsonPrimitiveContent()
                    ?: "success"
                val description = entry.context?.description
                    ?: metadata?.get("description")?.jsonPrimitiveContent()

                // Build action-specific details
                val actionDetails = buildActionDetails(actionType, outcome, entry.id, description, metadata)

                // Parse timestamp
                val timestamp = try {
                    kotlinx.datetime.Instant.parse(entry.timestamp)
                } catch (e: Exception) {
                    Clock.System.now()
                }

                val actionMessage = ChatMessage(
                    id = "action_${entry.id}",
                    text = actionType.displayName,
                    type = MessageType.ACTION,
                    timestamp = timestamp,
                    actionDetails = actionDetails
                )

                newActionMessages.add(actionMessage)
            }

            if (newActionMessages.isNotEmpty()) {
                logInfo(method, "Adding ${newActionMessages.size} action entries to timeline")

                // Merge with existing messages, sort by timestamp, keep last 50
                val allMessages = (_messages.value + newActionMessages)
                    .distinctBy { it.id }
                    .sortedBy { it.timestamp }
                    .takeLast(50)

                _messages.value = allMessages
            }

        } catch (e: Exception) {
            // Don't log errors on every poll, only on first failure
            if (isFirstLoad) {
                logWarn(method, "Failed to fetch audit actions: ${errorForLog(e)}")
            }
        }
    }

    /**
     * Build ActionDetails from audit entry metadata
     */
    private fun buildActionDetails(
        actionType: ActionType,
        outcome: String,
        auditEntryId: String,
        description: String?,
        metadata: kotlinx.serialization.json.JsonObject?
    ): ActionDetails {
        return when (actionType) {
            ActionType.TOOL -> {
                val toolName = metadata?.get("tool_name")?.jsonPrimitiveContent() ?: "Unknown Tool"
                val toolAdapter = metadata?.get("tool_adapter")?.jsonPrimitiveContent() ?: "unknown"
                val toolParameters = parseToolParameters(metadata?.get("tool_parameters"))
                val toolResult = metadata?.get("tool_result")?.jsonPrimitiveContent()

                ActionDetails(
                    actionType = actionType,
                    outcome = outcome,
                    auditEntryId = auditEntryId,
                    description = description,
                    toolName = toolName,
                    toolAdapter = toolAdapter,
                    toolParameters = toolParameters,
                    toolResult = toolResult
                )
            }
            ActionType.MEMORIZE, ActionType.RECALL, ActionType.FORGET -> {
                val memoryKey = metadata?.get("memory_key")?.jsonPrimitiveContent()
                    ?: metadata?.get("key")?.jsonPrimitiveContent()
                val memoryContent = metadata?.get("content")?.jsonPrimitiveContent()
                    ?: metadata?.get("value")?.jsonPrimitiveContent()

                ActionDetails(
                    actionType = actionType,
                    outcome = outcome,
                    auditEntryId = auditEntryId,
                    description = description,
                    memoryKey = memoryKey,
                    memoryContent = memoryContent
                )
            }
            ActionType.DEFER -> {
                val deferReason = metadata?.get("reason")?.jsonPrimitiveContent()
                    ?: metadata?.get("defer_reason")?.jsonPrimitiveContent()
                val deferTarget = metadata?.get("target")?.jsonPrimitiveContent()
                    ?: metadata?.get("wise_authority")?.jsonPrimitiveContent()

                ActionDetails(
                    actionType = actionType,
                    outcome = outcome,
                    auditEntryId = auditEntryId,
                    description = description,
                    deferReason = deferReason,
                    deferTarget = deferTarget
                )
            }
            ActionType.REJECT -> {
                val rejectReason = metadata?.get("reason")?.jsonPrimitiveContent()
                    ?: metadata?.get("reject_reason")?.jsonPrimitiveContent()

                ActionDetails(
                    actionType = actionType,
                    outcome = outcome,
                    auditEntryId = auditEntryId,
                    description = description,
                    rejectReason = rejectReason
                )
            }
            ActionType.PONDER -> {
                val ponderTopic = metadata?.get("topic")?.jsonPrimitiveContent()
                    ?: metadata?.get("ponder_topic")?.jsonPrimitiveContent()

                // Parse ponder_questions - check direct metadata first, then nested in parameters
                val ponderQuestions = parsePonderQuestionsDirect(metadata?.get("ponder_questions"))
                    .ifEmpty { parsePonderQuestions(metadata?.get("parameters")) }

                ActionDetails(
                    actionType = actionType,
                    outcome = outcome,
                    auditEntryId = auditEntryId,
                    description = description,
                    ponderTopic = ponderTopic,
                    ponderQuestions = ponderQuestions
                )
            }
            else -> {
                // SPEAK, OBSERVE, TASK_COMPLETE - just basic details
                ActionDetails(
                    actionType = actionType,
                    outcome = outcome,
                    auditEntryId = auditEntryId,
                    description = description
                )
            }
        }
    }

    /**
     * Trigger an immediate refresh of audit actions when an SSE emoji event is received.
     * This provides live updates to the timeline when actions occur.
     */
    private fun fetchAndAddLatestAction(actionType: ActionType) {
        val method = "fetchAndAddLatestAction"
        logDebug(method, "SSE triggered refresh for ${actionType.name}")

        // ONE read per burst, not one per action: a reply's speak, memorize and
        // task_complete arrive within a second, and each used to spend its own
        // request (gate run 39755201812). Every action that lands while the
        // read is pending is covered by it — the read returns the latest 50.
        if (sseAuditRefreshJob?.isActive == true) return
        sseAuditRefreshJob = viewModelScope.launch {
            // Small delay to allow audit entry to be written
            delay(500)
            fetchAuditActions()
        }
    }

    private var sseAuditRefreshJob: Job? = null

    /**
     * Helper to extract string content from JsonElement
     */
    private fun kotlinx.serialization.json.JsonElement?.jsonPrimitiveContent(): String? {
        return when (this) {
            is kotlinx.serialization.json.JsonPrimitive -> this.content
            else -> this?.toString()
        }
    }

    /**
     * Parse tool parameters from a JSON element (may be string or object)
     */
    private fun parseToolParameters(element: kotlinx.serialization.json.JsonElement?): Map<String, String> {
        if (element == null) return emptyMap()

        val parameters = mutableMapOf<String, String>()
        try {
            val paramsContent = when (element) {
                is kotlinx.serialization.json.JsonPrimitive -> element.content
                is kotlinx.serialization.json.JsonObject -> {
                    // Already an object, extract directly
                    element.forEach { (key, value) ->
                        parameters[key] = value.jsonPrimitiveContent() ?: value.toString()
                    }
                    return parameters
                }
                else -> element.toString()
            }

            // Parse JSON string - handle double-quoted strings like "{...}"
            var jsonToParse = paramsContent.trim()
            // Strip outer quotes if present (double-encoded JSON)
            if (jsonToParse.startsWith("\"") && jsonToParse.endsWith("\"")) {
                jsonToParse = jsonToParse.drop(1).dropLast(1)
            }
            // Unescape escaped quotes and backslashes
            jsonToParse = jsonToParse
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")

            if (jsonToParse.startsWith("{")) {
                val parsed = kotlinx.serialization.json.Json.parseToJsonElement(jsonToParse)
                if (parsed is kotlinx.serialization.json.JsonObject) {
                    parsed.forEach { (key, value) ->
                        parameters[key] = when (value) {
                            is kotlinx.serialization.json.JsonPrimitive -> value.content
                            else -> value.toString()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // Ignore parse errors - return empty parameters
        }
        return parameters
    }

    /**
     * Parse ponder questions directly from metadata (when merged from graph entries).
     * Can be a JSON array, a JSON-encoded string array, or a double-encoded string.
     */
    private fun parsePonderQuestionsDirect(questionsElement: kotlinx.serialization.json.JsonElement?): List<String> {
        if (questionsElement == null) return emptyList()

        try {
            // Case 1: Already a JSON array
            if (questionsElement is kotlinx.serialization.json.JsonArray) {
                return questionsElement.mapNotNull { element ->
                    when (element) {
                        is kotlinx.serialization.json.JsonPrimitive -> element.content
                        else -> null
                    }
                }
            }

            // Case 2: JSON-encoded string - may be single or double encoded
            var questionsStr = questionsElement.jsonPrimitiveContent() ?: return emptyList()

            // Handle double-encoding: if it's a JSON string containing a JSON array string
            // e.g., "\"[\\\"Q1\\\", \\\"Q2\\\"]\"" - parse first to get the inner string
            if (questionsStr.startsWith("\"") || questionsStr.startsWith("\\\"")) {
                try {
                    val unescaped = kotlinx.serialization.json.Json.parseToJsonElement(questionsStr)
                    if (unescaped is kotlinx.serialization.json.JsonPrimitive) {
                        questionsStr = unescaped.content
                    }
                } catch (_: Exception) {
                    // First unescape failed, continue with original string
                }
            }

            // Now parse the array
            val questionsJson = kotlinx.serialization.json.Json.parseToJsonElement(questionsStr)
            if (questionsJson is kotlinx.serialization.json.JsonArray) {
                return questionsJson.mapNotNull { element ->
                    when (element) {
                        is kotlinx.serialization.json.JsonPrimitive -> element.content
                        else -> null
                    }
                }
            }
        } catch (e: Exception) {
            logInfo("parsePonderQuestionsDirect", "Failed to parse: ${errorForLog(e)}")
        }
        return emptyList()
    }

    /**
     * Parse ponder questions from double-encoded parameters JSON.
     * The parameters field contains a JSON string like:
     * "{\"ponder_questions\": \"[\\\"Question 1\\\", \\\"Question 2\\\"]\", ...}"
     */
    private fun parsePonderQuestions(parametersElement: kotlinx.serialization.json.JsonElement?): List<String> {
        if (parametersElement == null) return emptyList()

        try {
            // First, get the parameters string
            val parametersStr = parametersElement.jsonPrimitiveContent() ?: return emptyList()

            // Parse the outer JSON
            val paramsJson = kotlinx.serialization.json.Json.parseToJsonElement(parametersStr)
            if (paramsJson !is kotlinx.serialization.json.JsonObject) return emptyList()

            // Get the ponder_questions field (which is also a JSON-encoded string)
            val questionsElement = paramsJson["ponder_questions"] ?: return emptyList()
            val questionsStr = when (questionsElement) {
                is kotlinx.serialization.json.JsonPrimitive -> questionsElement.content
                else -> questionsElement.toString()
            }

            // Parse the questions array
            val questionsJson = kotlinx.serialization.json.Json.parseToJsonElement(questionsStr)
            if (questionsJson !is kotlinx.serialization.json.JsonArray) return emptyList()

            return questionsJson.mapNotNull { element ->
                when (element) {
                    is kotlinx.serialization.json.JsonPrimitive -> element.content
                    else -> null
                }
            }
        } catch (e: Exception) {
            logDebug("parsePonderQuestions", "Failed to parse: ${errorForLog(e)}")
            return emptyList()
        }
    }

    /**
     * Update processing status
     */
    fun updateProcessingStatus(eventType: String, action: String? = null) {
        val method = "updateProcessingStatus"
        logDebug(method, "Event: $eventType, action: $action")

        val statusText = when (eventType) {
            "thought_start" -> LocalizationHelper.getString("mobile.processing_thinking")
            "snapshot_and_context" -> LocalizationHelper.getString("mobile.processing_context")
            "dma_results" -> LocalizationHelper.getString("mobile.processing_evaluating")
            "idma_result" -> LocalizationHelper.getString("mobile.processing_idma")
            "aspdma_result" -> LocalizationHelper.getString("mobile.processing_selecting", mapOf("action" to (action ?: "...")))
            "tsaspdma_result" -> LocalizationHelper.getString("mobile.processing_tsaspdma")
            "conscience_result" -> LocalizationHelper.getString("mobile.processing_ethics")
            "action_result" -> {
                when {
                    action?.contains("speak") == true -> LocalizationHelper.getString("mobile.processing_speaking")
                    action?.contains("task_complete") == true -> LocalizationHelper.getString("status.completed")
                    action?.contains("memorize") == true -> LocalizationHelper.getString("mobile.processing_memorizing")
                    action?.contains("recall") == true -> LocalizationHelper.getString("mobile.processing_recalling")
                    action?.contains("tool") == true -> LocalizationHelper.getString("mobile.processing_tool")
                    action?.contains("ponder") == true -> LocalizationHelper.getString("mobile.processing_pondering")
                    action?.contains("defer") == true -> LocalizationHelper.getString("mobile.interact_action_defer")
                    else -> "Executing: ${action ?: "action"}"
                }
            }
            "idle" -> LocalizationHelper.getString("mobile.interact_legend_idle")
            else -> eventType.replace("_", " ").replaceFirstChar { it.uppercase() }
        }

        _processingStatus.value = statusText

        if (eventType == "action_result" &&
            (action?.contains("task_complete") == true || action?.contains("task_reject") == true)) {
            viewModelScope.launch {
                delay(3000)
                if (_processingStatus.value == statusText) {
                    _processingStatus.value = ""
                }
            }
        }
    }

    private var messageSeq = 0

    private fun generateMessageId(): String {
        // The sequence keeps two ids made in the same millisecond apart: a mark
        // or a withdrawal addresses one row by id and must find only that row.
        return "msg_${Clock.System.now().toEpochMilliseconds()}_${messageSeq++}"
    }

    /**
     * Toggle timeline visibility
     */
    fun toggleTimeline() {
        _showTimeline.value = !_showTimeline.value
    }

    /**
     * Toggle emoji legend visibility
     */
    fun toggleLegend() {
        _showLegend.value = !_showLegend.value
    }

    /**
     * Start SSE stream for live reasoning events with robust reconnection
     */
    private fun startSseStream() {
        val method = "startSseStream"
        // NODE mode (a fabric node with no agent brain) has no reasoning stream:
        // the SSE endpoint immediately disconnects, so starting it just spams
        // "SSE disconnected / Reconnecting" forever. Skip it entirely; AGENT
        // mode (real reasoning stream) still runs below.
        if (apiClient.isNodeMode()) {
            logInfo(method, "NODE mode — no agent reasoning stream, SSE skipped")
            return
        }
        logInfo(method, "Starting SSE reasoning stream")

        sseJob = viewModelScope.launch {
            while (isActive) {
                try {
                    sseClient.connect().collect { event ->
                        when (event) {
                            is ReasoningEvent.Connected -> {
                                logInfo(method, "SSE connected")
                                _sseConnected.value = true
                                sseReconnectDelay = SSE_RECONNECT_BASE_MS // Reset on success
                            }
                            is ReasoningEvent.Disconnected -> {
                                logInfo(method, "SSE disconnected")
                                _sseConnected.value = false
                                _agentProcessingState.value = AgentProcessingState.IDLE
                            }
                            is ReasoningEvent.PipelineStep -> {
                                // Update pipeline scaffolding visualization
                                val now = Clock.System.now().toEpochMilliseconds()
                                if (event.isNewThought) {
                                    // New thought round - reset then activate
                                    _pipelineState.value = _pipelineState.value
                                        .reset()
                                        .activate(event.eventType, now)
                                } else if (event.eventType == "tsaspdma_result") {
                                    // TSASPDMA re-lights ASPDMA ring with extra brightness
                                    // (Tool-Specific ASPDMA refines the tool selection)
                                    _pipelineState.value = _pipelineState.value
                                        .activateWithTsaspdmaBoost(now)
                                } else {
                                    _pipelineState.value = _pipelineState.value
                                        .activate(event.eventType, now)
                                }
                                // Tier-1 event: route non-action pipeline steps
                                // to their owning bus so the matching arc shimmers.
                                val pulseBus = ai.ciris.mobile.shared.ui.screens.graph
                                    .busFromEventType(event.eventType, action = null)
                                if (pulseBus != null) {
                                    addBusPulse(pulseBus)
                                }
                            }
                            is ReasoningEvent.Emoji -> {
                                // Add bubble emoji (floats up and disappears).
                                // Pass the payload so the bubble becomes a tappable
                                // carrier for the event's semantic summary.
                                addBubbleEmoji(event.emoji, event.payload)

                                // Record into the per-stage ring buffer so the
                                // nucleus-shell selection panel can show recent
                                // rationales / conscience values without a poll.
                                recordStageEvent(event)

                                // Add to timeline (persists for bubble net)
                                addTimelineEvent(event.emoji, event.eventType)

                                // Check if this is one of the 10 CIRIS action symbols. Only an action's: a thought that starts
                                // carries the sign of a recall, and a snapshot the sign of a reply.
                                val actionType = if (event.eventType == "action_result") ActionType.fromSymbol(event.emoji) else null
                                if (actionType != null) {
                                    fetchAndAddLatestAction(actionType)
                                    // Tier-1 event: route the action to its bus.
                                    // task_complete returns null here — it fires a
                                    // gratitude mote instead.
                                    val actionBus = ai.ciris.mobile.shared.ui.screens.graph
                                        .busFromEventType(
                                            eventType = "action_result",
                                            action = actionType.name,
                                        )
                                    if (actionBus != null) {
                                        addBusPulse(actionBus)
                                    } else if (actionType.name.contains("task_complete", ignoreCase = true)) {
                                        // Signal-not-anthropomorphize: the mote says
                                        // "the system closed a loop cleanly", not
                                        // "the agent is happy".
                                        addGratitudePulse()
                                    }
                                    // Tier-3: DEFER → visible routing to wise
                                    // authority. Fire the nucleus ripple in
                                    // addition to the bus pulse; the ripple is
                                    // what distinguishes "consulting authority"
                                    // from "routine bus traffic".
                                    if (actionType == ActionType.DEFER) {
                                        triggerDeferralRipple()
                                    }
                                }

                                // Update processing state and status text
                                if (event.isComplete) {
                                    _agentProcessingState.value = AgentProcessingState.IDLE
                                    // Clear processing status text when task completes
                                    _processingStatus.value = ""
                                } else {
                                    _agentProcessingState.value = AgentProcessingState.PROCESSING
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    logError(method, "SSE error: ${errorForLog(e)}")
                    _sseConnected.value = false
                }

                // Exponential backoff reconnection
                logInfo(method, "Reconnecting in ${sseReconnectDelay}ms...")
                delay(sseReconnectDelay)
                sseReconnectDelay = (sseReconnectDelay * 2).coerceAtMost(SSE_RECONNECT_MAX_MS)
            }
        }
    }

    /**
     * Add a bubble emoji that floats up, optionally carrying a short payload.
     *
     * Payload is the event's semantic summary (e.g. "Speak · Hello!" or
     * "→ tool:weather:current"). It lives only for the bubble's flight time,
     * so memory use stays bounded at MAX_BUBBLES × PAYLOAD_MAX_CHARS.
     * Users can "catch" a bubble mid-flight to promote its payload into the
     * caughtBubbles list for longer inspection.
     */
    /**
     * Spawn a bus-arc shimmer pulse. Auto-expires after the pulse
     * duration so the list never grows unbounded. Up to ~8 concurrent
     * pulses feels crowded; beyond that we drop the oldest.
     */
    private fun addBusPulse(bus: ai.ciris.mobile.shared.ui.screens.graph.CellBus) {
        val now = Clock.System.now().toEpochMilliseconds()
        val pulse = ai.ciris.mobile.shared.ui.screens.graph.BusPulse(bus, now)
        _busPulses.value = (_busPulses.value + pulse).takeLast(8)
        viewModelScope.launch {
            delay(ai.ciris.mobile.shared.ui.screens.graph.BUS_PULSE_DURATION_MS)
            _busPulses.value = _busPulses.value.filter { it.startMs != now || it.bus != bus }
        }
    }

    /**
     * Emit a gratitude mote from the nucleus, if the cooldown allows.
     * Fired on `task_complete` — never on every SPEAK/TOOL action, so
     * the signal reads as "task landed" rather than ambient motion.
     *
     * The mote's angle is randomised so consecutive emissions don't
     * stack along the same ray. Self-expires after
     * [GRATITUDE_MOTE_DURATION_MS].
     */
    private fun addGratitudePulse() {
        val now = Clock.System.now().toEpochMilliseconds()
        if (!ai.ciris.mobile.shared.ui.screens.graph.canEmitGratitude(lastGratitudeMs, now)) {
            return
        }
        lastGratitudeMs = now
        val angle = kotlin.random.Random.Default.nextFloat() * 360f
        val pulse = ai.ciris.mobile.shared.ui.screens.graph.GratitudePulse(
            startMs = now,
            angleDeg = angle,
        )
        _gratitudePulses.value = (_gratitudePulses.value + pulse).takeLast(4)
        viewModelScope.launch {
            delay(pulse.durationMs)
            _gratitudePulses.value = _gratitudePulses.value.filter { it.startMs != now }
        }
    }

    /**
     * Tier-3 deferral ripple — fires on DEFER actions. The nucleus emits
     * a single concentric wave outward (renderer owns the expand + ease-
     * out). We only need to stamp a start timestamp; the renderer reads
     * it every frame and stops drawing when the 1.5 s animation is done.
     * The state is cleared after 2.5 s (spec total) so follow-on DEFERs
     * restart cleanly instead of stacking.
     */
    private fun triggerDeferralRipple() {
        val now = Clock.System.now().toEpochMilliseconds()
        _deferralRippleStartMs.value = now
        viewModelScope.launch {
            delay(2500)
            if (_deferralRippleStartMs.value == now) {
                _deferralRippleStartMs.value = null
            }
        }
    }

    private fun addBubbleEmoji(emoji: String, payload: String? = null) {
        val bubbleId = bubbleIdCounter++
        val expiresAt = Clock.System.now().toEpochMilliseconds() + BUBBLE_LIFETIME_MS
        val bubble = BubbleEmoji(id = bubbleId, emoji = emoji, payload = payload, expiresAtMs = expiresAt)

        // Add to list (keep max bubbles)
        _bubbleEmojis.value = (_bubbleEmojis.value + bubble).takeLast(MAX_BUBBLES)

        // Remove after animation completes
        viewModelScope.launch {
            delay(BUBBLE_LIFETIME_MS)
            _bubbleEmojis.value = _bubbleEmojis.value.filter { it.id != bubbleId }
        }
    }

    /**
     * Pin an in-flight bubble so its payload survives past the 2s float window.
     *
     * No-op if the bubble already expired, is unknown, or has no payload —
     * catching an empty bubble would just create visual clutter.
     */
    fun catchBubble(id: Long) {
        val b = _bubbleEmojis.value.firstOrNull { it.id == id } ?: return
        if (b.payload.isNullOrBlank()) return
        // Remove from in-flight and promote to caught
        _bubbleEmojis.value = _bubbleEmojis.value.filter { it.id != id }
        _caughtBubbles.value = (_caughtBubbles.value + b).takeLast(MAX_CAUGHT_BUBBLES)
    }

    /**
     * Dismiss a previously-caught bubble.
     */
    fun dismissCaughtBubble(id: Long) {
        _caughtBubbles.value = _caughtBubbles.value.filter { it.id != id }
    }

    /**
     * Clear all caught bubbles.
     */
    fun clearCaughtBubbles() {
        _caughtBubbles.value = emptyList()
    }

    /**
     * Add event to timeline (minimal storage for bubble net)
     */
    private fun addTimelineEvent(emoji: String, eventType: String) {
        val event = TimelineEvent(
            emoji = emoji,
            eventType = eventType,
            timestamp = Clock.System.now().toEpochMilliseconds()
        )
        _timelineEvents.value = (_timelineEvents.value + event).takeLast(MAX_TIMELINE_EVENTS)
    }

    /**
     * Clear timeline events
     */
    fun clearTimeline() {
        _timelineEvents.value = emptyList()
    }

    // =========================================================================
    // FG selection + per-stage ring buffer + 1 Hz poll
    //
    // See FSD §12 — the detail panel in FG reads live agent data for the
    // element the user tapped. Nucleus shells use a client-side SSE
    // ring buffer (no poll), everything else polls @ 1 Hz while selected.
    // =========================================================================

    /** One entry in the per-stage SSE ring buffer. */
    data class StageEvent(
        val eventType: String,
        val emoji: String,
        val timestampMs: Long,
        /** Truncated semantic summary (<= 160 chars per ReasoningEvent). */
        val payload: String?,
    )

    /**
     * Parsed live data for whatever is currently selected in FG.
     * Kind-tagged so the panel composable can render the right shape.
     */
    sealed interface SelectionDetail {
        /** One-line status line common to every variant. */
        val summaryLine: String

        data class AdapterPort(
            override val summaryLine: String,
            val adapterId: String,
            val adapterType: String,
            val isRunning: Boolean,
            /** Null when the device sent no count: a number it did not send is not drawn as 0. */
            val messagesProcessed: Int?,
            val errorsCount: Int,
            val lastError: String?,
            val lastActivity: String?,
            /** Queue depth if available (null = not yet surfaced). */
            val queueSize: Int?,
        ) : SelectionDetail

        data class BusArc(
            override val summaryLine: String,
            val bus: ai.ciris.mobile.shared.ui.screens.graph.CellBus,
            /** Each null when the device did not send it. */
            val messagesSent: Long?,
            val averageLatencyMs: Double?,
            val errorsLastHour: Int?,
            val queueDepth: Int?,
            /** LLM bus only: per-provider detail. Empty for other buses. */
            val llmProviders: List<LLMProviderRow> = emptyList(),
        ) : SelectionDetail

        data class LLMProviderRow(
            val name: String,
            val healthy: Boolean,
            val priority: String,
            val circuitBreakerState: String,  // "closed" / "open" / "half_open"
            val failureCount: Int,
            val rateLimited: Boolean,
        )

        data class NucleusShell(
            override val summaryLine: String,
            val stageIndex: Int,
            val stageLabel: String,
            val eventType: String,
            val recentEvents: List<StageEvent>,
        ) : SelectionDetail

        data class NucleusCore(
            override val summaryLine: String,
            val cognitiveState: String,
            val systemStatus: String,
            val servicesOnline: Int,
            val servicesTotal: Int,
        ) : SelectionDetail

        data class Mote(
            override val summaryLine: String,
            val nodeId: String,
            val scope: String,
            val nodeType: String?,
            val attributesJson: String?,
        ) : SelectionDetail

        data class Gratitude(
            override val summaryLine: String,
            val recentCompletions: List<String>,
        ) : SelectionDetail

        data class Loading(override val summaryLine: String = "Loading…") : SelectionDetail

        data class Error(override val summaryLine: String) : SelectionDetail
    }

    private fun recordStageEvent(event: ReasoningEvent.Emoji) {
        val entry = StageEvent(
            eventType = event.eventType,
            emoji = event.emoji,
            timestampMs = Clock.System.now().toEpochMilliseconds(),
            payload = event.payload,
        )
        _stageEvents.value = _stageEvents.value.toMutableMap().apply {
            val list = (get(event.eventType).orEmpty() + entry).takeLast(STAGE_EVENT_BUFFER)
            put(event.eventType, list)
        }
    }

    /**
     * Set the current FG selection. Starts / cancels / swaps the 1 Hz
     * poll job so we never poll endpoints for elements the user isn't
     * looking at.
     */
    fun setSelection(
        kind: ai.ciris.mobile.shared.ui.screens.graph.SelectionKind?,
        anchorXFraction: Float = 0.5f,
    ) {
        val prev = _selectionKind.value
        _selectionKind.value = kind
        _selectionAnchorX.value = anchorXFraction.coerceIn(0f, 1f)
        // No change → keep the existing poll running.
        if (prev == kind) return

        selectionPollJob?.cancel()
        selectionPollJob = null
        _selectionDetail.value = null
        if (kind == null) return

        _selectionDetail.value = SelectionDetail.Loading()
        selectionPollJob = viewModelScope.launch {
            val pace = PollPace()
            while (isActive) {
                try {
                    // A refresh of what is on screen, repeating: background.
                    val fresh = asAgentBackground { fetchSelectionDetail(kind) }
                    // Cooperative cancel check: a rapid tap sequence can
                    // cancel this job while an HTTP call is in flight.
                    // Don't write the stale value after cancel — that's
                    // what used to wedge the UI on "Loading…" and
                    // occasionally trigger a fatal coroutine wrap.
                    if (!isActive) break
                    _selectionDetail.value = fresh
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // Rethrow — coroutine hygiene rule: never swallow
                    // CancellationException, it must propagate so the
                    // coroutine unwinds cleanly.
                    throw e
                } catch (e: Exception) {
                    logDebug("fetchSelectionDetail", "poll error: ${errorForLog(e)}")
                    if (!isActive) break
                    // Friendlier message for the common case — a node
                    // that was in the timeline at viz load but has
                    // since rotated out of the window returns 404 when
                    // the user taps. Never the status, nor the error's own text.
                    val answer = e as? AnsweredError
                    val one = kind !is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.BusArc &&
                        kind !is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.GratitudeMote
                    val key = when {
                        // Only of a thing that has an id of its own: for the others a 404 is a route this host doesn't have.
                        answer?.status == 404 && one -> "mobile.interact_selection_gone"
                        else -> answer?.let { refusedBecause(it.refusal, it.heldKind, it.carriedSession) } ?: "mobile.state_read_failed"
                    }
                    _selectionDetail.value = SelectionDetail.Error(summaryLine = LocalizationHelper.getString(key))
                }
                // Nucleus shells read the SSE ring buffer on every tick
                // too so newly-arrived events show up without a manual
                // refresh. For HTTP-backed kinds this is the rate cap.
                // Local (SSE ring buffer) kinds stay fast because they cost
                // nothing; HTTP-backed kinds back off. See the constants above.
                pace.pause(
                    if (isLocallyBackedSelection(kind)) SELECTION_POLL_INTERVAL_MS
                    else SELECTION_HTTP_POLL_INTERVAL_MS
                )
            }
        }
    }

    /**
     * Does this selection kind resolve from local state rather than the network?
     *
     * NucleusShell and SignalChannel read the in-process SSE ring buffer, so
     * their tick costs nothing and should stay fast. Everything else issues at
     * least one request per tick.
     */
    private fun isLocallyBackedSelection(
        kind: ai.ciris.mobile.shared.ui.screens.graph.SelectionKind?
    ): Boolean = when (kind) {
        is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.NucleusShell -> true
        is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.SignalChannel -> true
        else -> false
    }

    private suspend fun fetchSelectionDetail(
        kind: ai.ciris.mobile.shared.ui.screens.graph.SelectionKind,
    ): SelectionDetail = when (kind) {
        is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.AdapterPort -> {
            val details = apiClient.getAdapterDetails(kind.adapterId)
            SelectionDetail.AdapterPort(
                summaryLine = "${kind.adapterType}:${kind.adapterId.take(12)} -" +
                    (if (details.isRunning) "running" else "stopped"),
                adapterId = kind.adapterId,
                adapterType = kind.adapterType,
                isRunning = details.isRunning,
                messagesProcessed = details.metrics?.messagesProcessed,
                errorsCount = details.metrics?.errorsCount ?: 0,
                lastError = details.metrics?.lastError,
                lastActivity = details.lastActivity,
                // Adapter-level queue depth isn't surfaced yet.
                queueSize = null,
            )
        }
        is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.BusArc -> {
            // LLM bus gets rich per-provider detail from the existing
            // /v1/system/llm/status + /v1/system/llm/providers endpoints.
            // Other buses fall back to the bus-name summary until a
            // per-bus telemetry endpoint is wired.
            if (kind.bus == ai.ciris.mobile.shared.ui.screens.graph.CellBus.LLM) {
                // A read that fails is said by the caller (CSD-010 section 3): it was drawn as no providers and as zeros.
                val providers = apiClient.getLlmProviders()
                // The bus's own numbers are drawn only where there is no provider to draw.
                val status = if (providers.isEmpty()) apiClient.getLlmBusStatus() else null
                val providerRows = providers.map { p ->
                    SelectionDetail.LLMProviderRow(
                        name = p.name,
                        healthy = p.healthy,
                        priority = p.priorityLabel,
                        circuitBreakerState = p.circuitBreaker.state.name.lowercase(),
                        failureCount = p.circuitBreaker.failureCount,
                        rateLimited = p.metrics.isRateLimited,
                    )
                }
                SelectionDetail.BusArc(
                    summaryLine = if (status != null) {
                        "LLM -${countWord(status.providersAvailable)}/${countWord(status.providersTotal)} providers -" +
                            "${countWord(status.totalRequests)} req -${status.circuitBreakersSummary}"
                    } else "LLM bus",
                    bus = kind.bus,
                    messagesSent = status?.totalRequests?.toLong(),
                    averageLatencyMs = status?.averageLatencyMs?.toDouble(),
                    errorsLastHour = status?.failedRequests,
                    // The status names no queue.
                    queueDepth = null,
                    llmProviders = providerRows,
                )
            } else {
                // Non-LLM buses — pull per-bus operational telemetry from
                // /v1/telemetry/unified?category=buses. Keyed by backend
                // bus name (``memory_bus``, ``communication_bus``, ...).
                val telem = apiClient.getBusTelemetry()
                val key = when (kind.bus) {
                    ai.ciris.mobile.shared.ui.screens.graph.CellBus.COMM -> "communication_bus"
                    ai.ciris.mobile.shared.ui.screens.graph.CellBus.MEMORY -> "memory_bus"
                    ai.ciris.mobile.shared.ui.screens.graph.CellBus.TOOL -> "tool_bus"
                    ai.ciris.mobile.shared.ui.screens.graph.CellBus.WISE -> "wise_bus"
                    ai.ciris.mobile.shared.ui.screens.graph.CellBus.RUNTIME -> "runtime_control_bus"
                    else -> ""
                }
                val t = telem[key]
                SelectionDetail.BusArc(
                    summaryLine = if (t != null) {
                        val health = if (t.healthy) "healthy" else "degraded"
                        "${kind.bus.name} -$health -${t.messagesSent ?: "?"} msg"
                    } else "${kind.bus.name} bus",
                    bus = kind.bus,
                    messagesSent = t?.messagesSent,
                    averageLatencyMs = t?.averageLatencyMs,
                    errorsLastHour = t?.errorsLastHour,
                    queueDepth = t?.queueDepth,
                )
            }
        }
        is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.NucleusShell -> {
            val recent = _stageEvents.value[kind.eventType].orEmpty()
            SelectionDetail.NucleusShell(
                summaryLine = kind.eventType.replace('_', ' ')
                    .replaceFirstChar { it.uppercase() } + " -${recent.size} recent",
                stageIndex = kind.stageIndex,
                stageLabel = kind.eventType.replace('_', ' ').uppercase(),
                eventType = kind.eventType,
                recentEvents = recent,
            )
        }
        is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.NucleusCore -> {
            val status = apiClient.getSystemStatus()
            val cog = status.cognitive_state ?: "unknown"
            SelectionDetail.NucleusCore(
                summaryLine = "$cog -${status.services_online}/${status.services_total} services",
                cognitiveState = cog,
                systemStatus = status.status,
                servicesOnline = status.services_online,
                servicesTotal = status.services_total,
            )
        }
        is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.CytoplasmMote -> {
            val node = apiClient.getMemoryNode(kind.nodeId)
            SelectionDetail.Mote(
                summaryLine = "${node.type} -${node.scope}",
                nodeId = kind.nodeId,
                scope = kind.scope,
                nodeType = node.type,
                attributesJson = node.attributesJson,
            )
        }
        is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.SignalChannel -> {
            // A channel is the correspondent-facing surface of a port —
            // same data source.
            fetchSelectionDetail(
                ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.AdapterPort(
                    adapterId = kind.adapterId,
                    adapterType = "",
                    bus = kind.bus,
                )
            )
        }
        is ai.ciris.mobile.shared.ui.screens.graph.SelectionKind.GratitudeMote -> {
            // Latest completed tasks from the audit trail. We filter by
            // event_type=handler_action_task_complete (see
            // HANDLER_ACTION_TASK_COMPLETE in audit/core.py) and pull
            // only the most recent 5 — this is the "signalled gratitude"
            // surface, not a full history view. A read that fails is said by the caller, not drawn as "no recent
            // task completions" (CSD-010 section 3).
            val audits = apiClient.getAuditEntries(
                eventType = "handler_action_task_complete",
                limit = 5,
            )
            val rows = audits.entries.map { e ->
                val desc = e.context?.description ?: e.context?.entityId ?: e.id
                // In the person's own time: the answer's is UTC, and it was drawn as it came.
                "${ai.ciris.mobile.shared.ceg.messageTime(e.timestamp)} -$desc"
            }
            SelectionDetail.Gratitude(
                summaryLine = if (rows.isEmpty()) {
                    "No recent task completions"
                } else "${rows.size} recent task${if (rows.size == 1) "" else "s"} completed",
                recentCompletions = rows,
            )
        }
    }

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared, cancelling jobs")
        super.onCleared()
        pollingJob?.cancel()
        statusJob?.cancel()
        healthJob?.cancel()
        trustPollJob?.cancel()
        sseJob?.cancel()
        languageObserverJob?.cancel()
        capacityRefreshJob?.cancel()
        selectionPollJob?.cancel()
    }
}

/** What the Interact screen knows of the agent's runtime (CSD-010). */
enum class RuntimeHold {
    RUNNING,
    PAUSED,
    /** This sign-in may not read or change it (403): neither press is offered. */
    UNREADABLE;

    companion object {
        /** `paused` is paused; `active`, `running` and anything else the agent says is not. */
        fun of(processorState: String?): RuntimeHold =
            if (processorState?.lowercase() == "paused") PAUSED else RUNNING

        /** The agent answered 403. No other failure says anything about this sign-in. */
        fun forbidden(e: Throwable): Boolean = (e as? AnsweredError)?.status == 403
    }
}

/** Where the last read of the agent's runtime stands (CSD-010): the word of `state_interact_runtime`. */
sealed interface RuntimeRead {
    data object Idle : RuntimeRead
    data object Reading : RuntimeRead

    /** It answered; a 403 is an answer too ([RuntimeHold.UNREADABLE]). */
    data object Answered : RuntimeRead
    data class Failed(val why: ReadFailure) : RuntimeRead
}

/** A pause or resume the agent declined, with its reason as the agent gave it. */
data class RuntimeRefusal(val ofPause: Boolean, val reason: String, val unconfirmed: Boolean = false)

/** How a failed request reads: the agent answered no, there was no answer to read, or the agent has the message and holds it. */
internal enum class SendFailure { REFUSED, UNKNOWN, TAKEN }

/**
 * Why the agent refused a send, as the bundle's sentence: read from the answer's status and reason, never from its text
 * (CSD-010 §3). A 402 is the credits, unless the agent says that the billing service itself failed.
 */
internal fun sendRefusedKey(e: Throwable): String {
    val answer = e as? AnsweredError ?: return "mobile.credits_error_generic"
    if (answer.status == 402 && answer.refusal.detail != "billing_error") return "mobile.credits_no_credits"
    return when (val because = refusedBecause(answer.refusal, answer.heldKind, answer.carriedSession)) {
        null -> "mobile.credits_error_generic"
        // The agent's 403 is about writing to it, which its owner can grant: not "this needs the owner account".
        RefusedText.NOT_THE_OWNER -> "mobile.interact_send_not_allowed"
        else -> because
    }
}

/** A failure to connect: nothing left the device, so the message was knowably not sent. */
internal fun isNotSent(e: Throwable): Boolean =
    generateSequence(e) { it.cause }.take(5).any {
        it::class.simpleName in setOf(
            "ConnectException", "ConnectTimeoutException", "UnresolvedAddressException",
            "UnknownHostException", "NoRouteToHostException",
        )
    }

/**
 * A typed 4xx (and a shed or rate-limit refusal) is the agent's answer: REFUSED.
 * A timeout, a dropped connection, a 5xx or anything unreadable is no answer: UNKNOWN.
 */
internal fun classifySendFailure(e: Throwable): SendFailure {
    if (e is ai.ciris.mobile.shared.api.AgentShedException) return SendFailure.REFUSED
    if (e is ai.ciris.mobile.shared.api.RuntimeActionDeclined) return SendFailure.REFUSED
    if (e is ai.ciris.mobile.shared.api.AgentHeldException) return if (e.heldTaskId != null) SendFailure.TAKEN else SendFailure.REFUSED
    if (e::class.simpleName == "ClientRequestException") return SendFailure.REFUSED
    if (isNotSent(e)) return SendFailure.REFUSED
    val code = (e as? AnsweredError)?.status
    return if (code != null && code in 400..499 && code != 408) SendFailure.REFUSED else SendFailure.UNKNOWN
}

/** The Stop-everything sheet's answer to one press. */
/**
 * Stop everything's sheet (CSD-145 §2.1). SENT is the transient "asked, checking" line while the health
 * read is asked again; STOPPED and STILL_RUNNING are what that read said. Never STOPPED from the press alone.
 */
enum class StopOutcome {
    SENDING, SENT, STOPPED, STILL_RUNNING, STILL_ENDING, UNCLEAR, NOT_CONFIRMED;

    /** Asking again may say more, and sends nothing. */
    val mayLookAgain: Boolean get() = this == STILL_ENDING || this == UNCLEAR
}
