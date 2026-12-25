package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClientProtocol
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import ai.ciris.mobile.shared.platform.ActiveBackend
import ai.ciris.mobile.shared.platform.NODE_ONLY_ENDPOINT
import ai.ciris.mobile.shared.platform.wordsForLog

/**
 * Manages CIRIS startup sequence
 * Initializes Python runtime, starts FastAPI server, waits for all 22 services
 *
 * Based on android/app/.../MainActivity.kt startup logic
 */
class StartupViewModel(
    private val pythonRuntime: PythonRuntimeProtocol,
    private val apiClient: CIRISApiClientProtocol,
    private val pythonHomePath: String = "/default/python/path",
    /** The clock the services' wait is measured by; a test gives its own. */
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {

    private val _phase = MutableStateFlow(StartupPhase.INITIALIZING)
    val phase: StateFlow<StartupPhase> = _phase.asStateFlow()

    private val _servicesOnline = MutableStateFlow(0)
    val servicesOnline: StateFlow<Int> = _servicesOnline.asStateFlow()

    private val _totalServices = MutableStateFlow(SERVICES_OF_AN_ASSISTANT)
    val totalServices: StateFlow<Int> = _totalServices.asStateFlow()

    // The ONE node-vs-agent gate (set once from the /v1/system/health probe). NODE has
    // no cognitive brain → no 22 service lights; AGENT keeps the 22-light grid.
    // null until probed (treated as agent so existing behavior is unchanged).
    private val _clientMode =
        MutableStateFlow<ai.ciris.mobile.shared.models.ClientMode?>(null)
    val clientMode: StateFlow<ai.ciris.mobile.shared.models.ClientMode?> = _clientMode.asStateFlow()

    /** [line]'s words as they read when they were said, for a log. The screen draws [line], in the language of the moment. */
    private val _statusMessage = MutableStateFlow("")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    /**
     * The startup screen's heading and its status line, as ONE value.
     *
     * They were two flows written at different moments, and the screen drew one
     * above the other: a first run on Windows, macOS and Android ended on
     * "LOADING SERVICES" above "CIRIS is ready", because [showReadyAndComplete]
     * wrote the ready line 1.2 s before it moved the phase. Every line is now
     * written with the phase it belongs to ([sayKey]), and every phase change
     * re-stamps the line ([enter]), so the heading and the line read one state.
     * [phase] still drives routing; this drives only what the screen says.
     *
     * The line is the bundle's key and its values, never a finished sentence: the
     * screen turns through the languages while the start runs, and a sentence
     * resolved here stayed in the language of the moment it was said.
     */
    private val _line = MutableStateFlow(StartupLine(StartupPhase.INITIALIZING, Words("mobile.status_initializing")))
    val line: StateFlow<StartupLine> = _line.asStateFlow()

    /** Write the status line as words of the bundle, under the phase it belongs to (by default the current one). */
    private fun sayKey(key: String, params: Map<String, String> = emptyMap(), phase: StartupPhase = _phase.value) =
        say(Words(key, params), phase)

    private fun say(words: Words, phase: StartupPhase = _phase.value) {
        _line.value = StartupLine(phase, words)
        _statusMessage.value = _line.value.text
    }

    /** Move the phase; the line keeps its words and takes the new phase, so the two never disagree. */
    private fun enter(phase: StartupPhase) {
        _phase.value = phase
        _line.value = _line.value.copy(phase = phase)
    }

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    /** Why startup failed, for the screen to render in the user's language. */
    private val _startupError = MutableStateFlow<StartupError?>(null)
    val startupError: StateFlow<StartupError?> = _startupError.asStateFlow()

    /** The agent's last `[FATAL_CODE]`, waiting for the `[FATAL_EXIT]` it explains. */
    private var pendingFatalCode: FatalCode? = null

    private val _elapsedSeconds = MutableStateFlow(0)
    val elapsedSeconds: StateFlow<Int> = _elapsedSeconds.asStateFlow()

    private val _prepStepsCompleted = MutableStateFlow(0)
    val prepStepsCompleted: StateFlow<Int> = _prepStepsCompleted.asStateFlow()

    private val _verifyStepsCompleted = MutableStateFlow(0)
    val verifyStepsCompleted: StateFlow<Int> = _verifyStepsCompleted.asStateFlow()

    private val _hasError = MutableStateFlow(false)
    val hasError: StateFlow<Boolean> = _hasError.asStateFlow()

    // Consolidator status for startup indicator
    private val _consolidatorStatus = MutableStateFlow<String?>(null)
    val consolidatorStatus: StateFlow<String?> = _consolidatorStatus.asStateFlow()

    // Server startup status (API initialization phases)
    private val _serverStartupStatus = MutableStateFlow<String?>(null)
    val serverStartupStatus: StateFlow<String?> = _serverStartupStatus.asStateFlow()

    // Flag to keep timer running even after phase == READY (for CIRISApp backend polling)
    private val _keepTimerAlive = MutableStateFlow(false)
    val keepTimerAlive: StateFlow<Boolean> = _keepTimerAlive.asStateFlow()

    /**
     * The backend was serving before this screen asked: the last start found it
     * healthy on its first check (CIRISClient#459). The screen is new and the
     * backend is not, so the app returns the person to where they were
     * (`resumeTarget`) and does not land them on the first screen.
     */
    var backendAlreadyServing: Boolean = false
        private set

    private val _lightsSkipped = MutableStateFlow(false)

    /**
     * The last start played no lights, because there was no start to show
     * ([skipsStartupLights]). The startup screen draws no lights rows while this
     * is true: lit ones would be a count nobody made.
     */
    val lightsSkipped: StateFlow<Boolean> = _lightsSkipped.asStateFlow()

    private var startTime: Long = 0

    companion object {
        /** `[FATAL]` / `[FATAL_EXIT]` — not `[FATAL_CODE]`, which [FatalCode.parse] reads. */
        private val FATAL_LINE = Regex("""\[FATAL(?:_EXIT)?\]\s*(.+)""")
        private const val TAG = "StartupViewModel"
        /** A start is said to be waited for from here on, and once the line has stood still this long. */
        private const val WAITING_LINE_AFTER_S = 5
        private const val WAITING_LINE_UNCHANGED_S = 3
        /** The services' wait: sixty seconds, in reads 200 ms apart. */
        private const val SERVICES_WAIT_MS = 60_000L
        private const val SERVICES_WAIT_READS = 300
        /** What an AI assistant has, until its own lines say how many it starts. */
        private const val SERVICES_OF_AN_ASSISTANT = 22
        const val TOTAL_PREP_STEPS = 8  // pydantic/native lib setup (1-6) + code integrity (7-8)
        const val TOTAL_VERIFY_STEPS = 11  // CIRISVerify attestation: Phase 1 (5) + Phase 2 (6)

        // VERIFY log patterns from ciris-verify v1.5.x
        // Format: VERIFY STEP {n}/{total} COMPLETE: {OK|FAILED|SKIP} ({details})
        private val VERIFY_STEP_PATTERN = Regex(
            """VERIFY STEP (\d+)/(\d+) (STARTING|COMPLETE): (.+)"""
        )
        private val VERIFY_PHASE_PATTERN = Regex(
            """VERIFY PHASE (\d+)/(\d+) (STARTING|COMPLETE): (.+)"""
        )
        // Legacy format: VERIFY ATTESTATION COMPLETE: level=1, valid=false, checks=5/6
        private val VERIFY_COMPLETE_PATTERN = Regex(
            """VERIFY ATTESTATION COMPLETE: level=(\d+), valid=(true|false), checks=(\d+)/(\d+)"""
        )
        // New format (v1.5.x): Unified attestation complete, valid=false, level=1, level_pending=false, checks_passed=5, checks_total=6
        // Read from CIRISVerify logcat tag (added to MainActivity logcat filter)
        private val UNIFIED_ATTESTATION_PATTERN = Regex(
            """Unified attestation complete, valid=(true|false), level=(\d+), level_pending=(true|false), checks_passed=(\d+), checks_total=(\d+)"""
        )
    }

    /**
     * Start CIRIS runtime
     * Call this once when app launches
     */
    fun startCIRIS() {
        startTime = Clock.System.now().toEpochMilliseconds()
        PlatformLogger.w(TAG, "[STARTUP][0ms] === startCIRIS() CALLED ===")
        PlatformLogger.w(TAG, "[STARTUP][0ms] TOTAL_PREP_STEPS=$TOTAL_PREP_STEPS, TOTAL_VERIFY_STEPS=$TOTAL_VERIFY_STEPS, TOTAL_SERVICES=${_totalServices.value}")
        PlatformLogger.w(TAG, "[STARTUP][0ms] Initial state: prep=${_prepStepsCompleted.value}, verify=${_verifyStepsCompleted.value}, services=${_servicesOnline.value}, slots=${_startedServiceSlots.value}")

        startJob = viewModelScope.launch {
            // Start elapsed time timer
            startElapsedTimer()

            // Start elapsed time counter
            // Timer runs until: (phase is READY or ERROR) AND keepTimerAlive is false
            launchElapsedTimer()

            // Execute startup sequence
            try {
                PlatformLogger.i(TAG, "[STARTUP] === Beginning 3-step startup sequence ===")
                initializePython()
                // A backend that is already serving is not a startup (CIRISClient#459).
                if (startFastAPIServer()) {
                    readyWithoutLights()
                } else {
                    waitForServices()
                }
                PlatformLogger.i(TAG, "[STARTUP] === Startup sequence complete ===")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "[STARTUP] === Startup sequence FAILED: ${errorForLog(e)} ===")
                // A known cause the agent already reported wins over the
                // exception it produced.
                if (!_hasError.value) {
                    val error = afterReset(StartupError.ofStart(e, _servicesOnline.value, _totalServices.value))
                    _startupError.value = error
                    _errorMessage.value = error.detail
                }
                enter(StartupPhase.ERROR)
            }
        }
    }

    /** The start that is running. */
    private var startJob: kotlinx.coroutines.Job? = null

    private var timerJob: kotlinx.coroutines.Job? = null

    /**
     * The elapsed-time counter. Runs until (phase is READY or ERROR) AND
     * keepTimerAlive is false. Restartable, because a node-wait Retry
     * (CIRISClient#149) resumes waiting after the counter has stopped.
     */
    private fun launchElapsedTimer() {
        if (timerJob?.isActive == true) return
        timerJob = viewModelScope.launch {
            while (isActive) {
                val shouldStop = (_phase.value == StartupPhase.READY || _phase.value == StartupPhase.ERROR) && !_keepTimerAlive.value
                if (shouldStop) {
                    PlatformLogger.d(TAG, "[TIMER] Stopping timer: phase=${_phase.value}, keepTimerAlive=${_keepTimerAlive.value}")
                    break
                }
                _elapsedSeconds.value = ((Clock.System.now().toEpochMilliseconds() - startTime) / 1000).toInt()
                // A 10 Hz tick for the splash's counter: not while the app is away.
                ai.ciris.mobile.shared.platform.AppVisibility.awaitAwake()
                delay(100)  // Update more frequently for smoother display
            }
        }
    }

    // ─── Waiting for THIS device's node to bind (CIRISClient#149) ───────────
    private val _nodeWait = MutableStateFlow<NodeWait>(NodeWait.Idle)

    /** Where startup stands on the local node. See [awaitNodeBound]. */
    val nodeWait: StateFlow<NodeWait> = _nodeWait.asStateFlow()

    private val _nodeWaitRetries = MutableStateFlow(0)

    /** Bumped by [retryNodeWait]; the first-run check is keyed on it so Retry re-runs it. */
    val nodeWaitRetries: StateFlow<Int> = _nodeWaitRetries.asStateFlow()

    /**
     * Wait for the local node to ANSWER before anything reads it.
     *
     * A refused read in the node's first seconds of boot means the node is not
     * up yet. Until CIRISClient#149 the first-run check treated that refusal as
     * an answer. The ownership probe degraded to FRESH. The gate probe threw, so
     * the wizard held on an unprobed brain. The timer stopped with no retry and
     * no message.
     *
     * Now a refusal is asked again on the [NodeBindWait] backoff until the node
     * answers or the deadline passes. While it waits, the splash says it is
     * waiting for the node and the timer keeps counting. Past the deadline,
     * [nodeWait] becomes [NodeWait.TimedOut], which the screen renders as an
     * error with Retry.
     *
     * @param nodeUrl the address being asked, for the log and the error's body.
     * @param answers one read of the node: true when it answered, false when it
     *   refused or was unreachable. A throw counts as a refusal.
     * @param deadlineSeconds how long it may take ([nodeDeadlineSeconds]).
     * @param ended why the node's host has ended, or null: the wait stops there, with the start's own error
     *   ([StartupError.Ended]).
     * @param nowMs a monotonic clock in ms, injected so a test runs on virtual time.
     * @return true once the node answered, false when the deadline passed or its host has ended.
     */
    suspend fun awaitNodeBound(
        nodeUrl: String,
        answers: suspend () -> Boolean,
        deadlineSeconds: Int = nodeDeadlineSeconds(nodeUrl),
        ended: () -> String? = { pythonRuntime.hostEnded() },
        nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    ): Boolean {
        // Time awake, not the clock's: a phone suspends the app and its node together (FirstStart).
        var elapsed = 0L
        var last = nowMs()
        val deadlineMs = deadlineSeconds * 1000L
        var refused = 0
        while (true) {
            val answered = try {
                answers()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            val t = nowMs()
            elapsed += ai.ciris.mobile.shared.backend.FirstStart.counted(t - last)
            last = t
            if (answered) {
                if (refused > 0) {
                    PlatformLogger.i(TAG, "[NODE] $nodeUrl answered after $refused refused read(s), ${elapsed}ms")
                }
                _nodeWait.value = NodeWait.Idle
                return true
            }
            refused++
            // ITS HOST HAS ENDED: a start that failed, and is said as one (CSD-080 section 2.2, `runtime`), with its last
            // words in the logs and a Retry that starts it again. The node's own error drew those words as they came, in
            // English, and its Retry waited for what nobody had started.
            ended()?.let { why ->
                PlatformLogger.e(TAG, "[NODE] the host of $nodeUrl has ended ($refused reads refused): ${wordsForLog(why)} — error with Retry")
                _nodeWait.value = NodeWait.Idle
                setKeepTimerAlive(false)
                // The supervisor may start it again before the person does: what answers then ends this error too.
                startUnanswered = true
                onErrorDetected(afterReset(StartupError.Ended(why)))
                return false
            }
            if (elapsed >= deadlineMs) {
                val seconds = (elapsed / 1000).toInt()
                PlatformLogger.e(TAG, "[NODE] $nodeUrl did not answer in ${seconds}s ($refused reads refused) — error with Retry")
                unansweredRead = answers
                _nodeWait.value = NodeWait.TimedOut(nodeUrl, seconds)
                setKeepTimerAlive(false)
                return false
            }
            if (refused == 1) {
                PlatformLogger.i(TAG, "[NODE] $nodeUrl refused — the node is still binding; asking again for up to ${deadlineSeconds}s")
                setKeepTimerAlive(true)
            }
            val seconds = (elapsed / 1000).toInt()
            _nodeWait.value = NodeWait.Waiting(elapsedSeconds = seconds, attempt = refused)
            setStatusKey("mobile.startup_waiting_node", mapOf("seconds" to seconds.toString()))
            delay(NodeBindWait.delayFor(refused - 1).coerceAtMost(deadlineMs - elapsed).coerceAtLeast(1L))
        }
    }

    /** A node this start has already heard has the short wait; one nobody has heard yet has a first start's. */
    private fun nodeDeadlineSeconds(nodeUrl: String): Int {
        fun port(url: String) = url.trimEnd('/').substringAfterLast(':')
        val heard = pythonRuntime.isServerStarted() && port(pythonRuntime.serverUrl) == port(nodeUrl)
        return if (heard) NodeBindWait.deadlineSeconds() else NodeBindWait.firstStartSeconds()
    }

    /**
     * Retry after [NodeWait.TimedOut]. This does not restart the runtime: the
     * agent, if there is one, is up, and only the node failed to answer. The
     * first-run check is keyed on [nodeWaitRetries], so bumping it runs the check
     * again, and the check begins with this wait.
     */
    fun retryNodeWait() {
        PlatformLogger.i(TAG, "[NODE] Retry — waiting for the node again")
        _nodeWait.value = NodeWait.Idle
        setKeepTimerAlive(true)
        launchElapsedTimer()
        _nodeWaitRetries.value = _nodeWaitRetries.value + 1
    }

    // ─── Waiting for the gate probe Setup holds on (CIRISClient#149) ────────
    private val _brainWait = MutableStateFlow<NodeWait>(NodeWait.Idle)

    /** Where startup stands on the gate probe. See [awaitBrainProbe]. */
    val brainWait: StateFlow<NodeWait> = _brainWait.asStateFlow()

    private val _brainProbeRetries = MutableStateFlow(0)

    /** Bumped by [retryBrainProbe]; the gate probe is relaunched on it. */
    val brainProbeRetries: StateFlow<Int> = _brainProbeRetries.asStateFlow()

    /**
     * Retry the gate probe until it RESOLVES, on the same backoff and deadline
     * as the node bind.
     *
     * Setup will not compose the wizard until the gate probe has said whether
     * this node has an agent (`brainPresent`). The probe used to run once
     * inline: a throw left the gate unset with only a log line, and an
     * undetermined answer was retried for 60 s in the background and then
     * dropped. Either way Setup held on StartupScreen indefinitely, which is
     * the same failure as #149 coming from a node that does answer.
     *
     * While it waits, [brainWait] is [NodeWait.Waiting], which the splash
     * shows as a line on `/tree`. Past the deadline, [brainWait] is
     * [NodeWait.TimedOut], which the splash shows as an error with Retry. The
     * last failure is the app's own English: it is in the log, and only that
     * the AI assistant stayed silent ([AssistantSilent]) is said.
     *
     * This does NOT touch the startup timer or the status line. It runs in
     * the background, beside the first-run check, which owns both.
     *
     * @param target the address probed, for the log and the error's body.
     * @param probe one attempt. Returns once the gate is resolved and
     *   committed. Throws on failure, and the message names what failed for
     *   the log.
     * @return true once resolved, false when the deadline passed.
     */
    suspend fun awaitBrainProbe(
        target: String,
        probe: suspend () -> Unit,
        deadlineSeconds: Int = NodeBindWait.deadlineSeconds(),
        nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    ): Boolean = try {
        brainProbeLoop(target, probe, deadlineSeconds, nowMs)
    } catch (e: kotlinx.coroutines.CancellationException) {
        // Superseded (a newer probe, or the composition left): do not leave a
        // stale "waiting" line behind.
        if (_brainWait.value is NodeWait.Waiting) _brainWait.value = NodeWait.Idle
        throw e
    }

    private suspend fun brainProbeLoop(
        target: String,
        probe: suspend () -> Unit,
        deadlineSeconds: Int,
        nowMs: () -> Long,
    ): Boolean {
        val start = nowMs()
        val deadlineMs = deadlineSeconds * 1000L
        var failed = 0
        while (true) {
            var assistantSilent = false
            val said: String? = try {
                probe()
                null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                assistantSilent = e is AssistantSilent
                errorForLog(e)
            }
            val elapsed = nowMs() - start
            if (said == null) {
                if (failed > 0) {
                    PlatformLogger.i(TAG, "[GATE] $target resolved after $failed failed probe(s), ${elapsed}ms")
                }
                _brainWait.value = NodeWait.Idle
                return true
            }
            failed++
            if (elapsed >= deadlineMs) {
                PlatformLogger.e(TAG, "[GATE] $target unresolved after ${deadlineSeconds}s ($failed probes): $said — error with Retry")
                _brainWait.value = NodeWait.TimedOut(target, deadlineSeconds, assistantSilent = assistantSilent)
                return false
            }
            if (failed == 1) {
                PlatformLogger.i(TAG, "[GATE] $target: $said — retrying for up to ${deadlineSeconds}s")
            }
            _brainWait.value = NodeWait.Waiting(elapsedSeconds = (elapsed / 1000).toInt(), attempt = failed)
            delay(NodeBindWait.delayFor(failed - 1).coerceAtMost(deadlineMs - elapsed).coerceAtLeast(1L))
        }
    }

    /** Retry after the gate probe's [NodeWait.TimedOut]: clears it and relaunches the probe. */
    fun retryBrainProbe() {
        PlatformLogger.i(TAG, "[GATE] Retry — probing the gate again")
        _brainWait.value = NodeWait.Idle
        _brainProbeRetries.value = _brainProbeRetries.value + 1
    }

    /**
     * Step 1: Initialize Python interpreter
     */
    private suspend fun initializePython() {
        val ts = Clock.System.now().toEpochMilliseconds() - startTime
        PlatformLogger.w(TAG, "[STARTUP][PYTHON][${ts}ms] === Step 1: initializePython() ===")
        enter(StartupPhase.LOADING_RUNTIME)
        sayKey("mobile.status_starting_python")

        val result = pythonRuntime.initialize(pythonHomePath)
        val ts2 = Clock.System.now().toEpochMilliseconds() - startTime
        if (result.isFailure) {
            PlatformLogger.e(TAG, "[STARTUP][PYTHON][${ts2}ms] Python init FAILED: ${result.exceptionOrNull()?.message?.let(::wordsForLog)}")
            throw result.exceptionOrNull() ?: Exception("Failed to initialize Python")
        }

        PlatformLogger.w(TAG, "[STARTUP][PYTHON][${ts2}ms] Step 1 complete: Python initialized (took ${ts2-ts}ms)")
    }

    /**
     * Step 2: Start FastAPI server
     * On desktop, this waits for the server to become healthy.
     * While waiting, parses the backend's `[SERVICE n/m]` console lines to drive
     * the service lights. It does NOT poll `/v1/system/startup-status` (CSD-080 §3):
     * that route is the agent's own boot report and nothing here reads it.
     *
     * @return true when the backend was already serving and this launch counted
     *   no lights ([skipsStartupLights]): the caller goes to READY and does not
     *   wait on the service lights.
     */
    private suspend fun startFastAPIServer(): Boolean {
        val ts = Clock.System.now().toEpochMilliseconds() - startTime
        PlatformLogger.w(TAG, "[STARTUP][SERVER][${ts}ms] === Step 2: startFastAPIServer() ===")
        enter(StartupPhase.STARTING_SERVER)
        sayKey("mobile.status_connecting_ciris")

        // Wire output callback to parse service startup lines
        PlatformLogger.w(TAG, "[STARTUP][CALLBACK][${ts}ms] === WIRING OUTPUT CALLBACK ===")
        val servicePattern = Regex("""\[SERVICE (\d+)/(\d+)\] (\S+) STARTED""")
        val prepPattern = Regex("""\[(\d+)/(\d+)\]""")
        val consolidatorPattern = Regex("""\[CONSOLIDATOR\]\s*(.+)""")
        val startupPattern = Regex("""\[STARTUP\]\s*(.+)""")
        var callbackLineCount = 0
        pythonRuntime.setOutputLineCallback { line ->
            callbackLineCount++
            val lineTs = Clock.System.now().toEpochMilliseconds() - startTime
            // Log every line received through callback (first 50, then every 10th)
            if (callbackLineCount <= 50 || callbackLineCount % 10 == 0) {
                PlatformLogger.d(TAG, "[STARTUP][CALLBACK][${lineTs}ms] Line #$callbackLineCount: ${line.length} characters")
            }
            if (onFatalLine(line)) return@setOutputLineCallback
            // Check for service startup
            servicePattern.find(line)?.let { match ->
                val num = match.groupValues[1].toIntOrNull() ?: return@let
                val total = match.groupValues[2].toIntOrNull() ?: return@let
                val svcName = match.groupValues[3]
                PlatformLogger.i(TAG, "[STARTUP][CALLBACK][${lineTs}ms] !!! SERVICE MATCH: slot=$num/$total name=$svcName !!!")
                _totalServices.value = total
                onServiceStarted(num)
                return@setOutputLineCallback
            }
            // Check for PREP steps (pydantic + code integrity)
            if (!line.contains("SERVICE")) {
                prepPattern.find(line)?.let { match ->
                    val step = match.groupValues[1].toIntOrNull() ?: return@let
                    val total = match.groupValues[2].toIntOrNull() ?: return@let
                    if (total <= 8) {  // PREP steps are 1-8
                        onPrepStepCompleted(step)
                        return@setOutputLineCallback
                    }
                }
            }
            // Forward verify messages (VERIFY for legacy, Unified for v1.5.x)
            if (line.contains("VERIFY") || line.contains("Unified attestation")) {
                onVerifyLogMessage(line)
            }
            // Check for consolidator status
            consolidatorPattern.find(line)?.let { match ->
                val status = match.groupValues[1].trim()
                _consolidatorStatus.value = status
                PlatformLogger.i(TAG, "[STARTUP][CONSOLIDATOR] ${wordsForLog(status)}")
                // Clear status when complete
                if (status.startsWith("Complete")) {
                    viewModelScope.launch {
                        delay(2000)  // Show completion message briefly
                        _consolidatorStatus.value = null
                    }
                }
                return@setOutputLineCallback
            }
            // Check for server startup progress (from API polling or stdout)
            startupPattern.find(line)?.let { match ->
                val status = match.groupValues[1].trim()
                PlatformLogger.i(TAG, "[STARTUP][SERVER] ${wordsForLog(status)}")
                _serverStartupStatus.value = status
                // A step the bundle has no words for is in the log above, and is not drawn: it is the backend's English.
                startupStepKey(status)?.let { sayKey(it) }
            }
        }

        // Start polling for prep status in background (Android)
        viewModelScope.launch {
            while (_prepStepsCompleted.value < TOTAL_PREP_STEPS && _phase.value == StartupPhase.STARTING_SERVER) {
                val (completed, total) = pythonRuntime.getPrepStatus().getOrNull() ?: (0 to TOTAL_PREP_STEPS)
                if (total <= 0) break // This platform's runtime counts no steps.
                if (completed > _prepStepsCompleted.value) {
                    _prepStepsCompleted.value = completed
                    sayKey("mobile.startup_preparing_progress", mapOf("current" to completed.toString(), "total" to total.toString()))
                    PlatformLogger.d(TAG, "[STARTUP][PREP] Polled: $completed/$total")
                }
                delay(100)  // Fast polling for snappy UI updates
            }
        }

        // Poll for server to become healthy (Python may still be starting)
        PlatformLogger.i(TAG, "[STARTUP] Step 2: calling pythonRuntime.startServer()...")
        // Not up yet is said with its seconds, on every platform, from the start that is waited for (CSD-080).
        val saying = viewModelScope.launch { sayWaitingForNode() }
        val result = try {
            pythonRuntime.startServer()
        } finally {
            saying.cancel()
            // The start a restart was waiting for has ended, well or badly: the supervisor may judge again.
            ai.ciris.mobile.shared.backend.BackendHold.release()
        }

        // Clean up callback
        pythonRuntime.setOutputLineCallback(null)

        startUnanswered = result.isFailure
        if (result.isFailure) {
            val errMsg = result.exceptionOrNull()?.message ?: "Unknown"
            PlatformLogger.e(TAG, "[STARTUP] Step 2 FAILED: startServer() -> ${wordsForLog(errMsg)}")
            throw result.exceptionOrNull() ?: Exception("Failed to connect to server")
        }
        PlatformLogger.i(TAG, "[STARTUP] Step 2 complete: server healthy at ${result.getOrNull()}")

        val healthyOnFirstCheck = pythonRuntime.answeredFirstHealthCheck
        backendAlreadyServing = healthyOnFirstCheck
        val skipLights = skipsStartupLights(
            healthyOnFirstCheck = healthyOnFirstCheck,
            prepCounted = _prepStepsCompleted.value,
            verifyCounted = _verifyStepsCompleted.value,
            servicesCounted = _servicesOnline.value,
        )
        _lightsSkipped.value = skipLights
        PlatformLogger.i(
            TAG,
            "[STARTUP][PATH] " +
                (if (skipLights) "already serving: READY without the lights wait" else "a start: waiting on the service lights") +
                " (healthyOnFirstCheck=$healthyOnFirstCheck, prep=${_prepStepsCompleted.value}, " +
                "verify=${_verifyStepsCompleted.value}, services=${_servicesOnline.value})",
        )

        // EACH LIGHT IS A LINE THE RUNTIME PRINTED (CSD-080 section 2.2). A count still at zero stays there and draws no
        // row: filled in here, a start that printed nothing ended on "8/8" and a green "Platform Attestation Complete".
        return skipLights
    }

    /** The error on screen is a start that never answered, or whose host has ended since: an answer now ends it. */
    private var startUnanswered = false

    /** The read behind [NodeWait.TimedOut], asked again while that error is drawn. */
    private var unansweredRead: (suspend () -> Boolean)? = null

    /**
     * AN ERROR THAT IS NO LONGER TRUE GOES AWAY BY ITSELF. Asked every two seconds while Startup draws one that says
     * nothing answered: the supervisor may have started CIRIS again, or a person did elsewhere. It does what Retry
     * does, once something answers; an error with another cause stays. True when it went.
     */
    suspend fun retryIfAnswering(): Boolean {
        val read = unansweredRead
        val owner = unansweredOwner
        return when {
            _phase.value == StartupPhase.ERROR && startUnanswered -> {
                val answers = pythonRuntime.checkHealth().getOrNull() == true
                (answers && _phase.value == StartupPhase.ERROR && startUnanswered).also { if (it) retry() }
            }
            _phase.value == StartupPhase.ERROR && owner != null -> {
                val answers = try {
                    owner()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                }
                (answers && _phase.value == StartupPhase.ERROR && unansweredOwner === owner).also { if (it) retry() }
            }
            _nodeWait.value is NodeWait.TimedOut && read != null -> {
                val answers = try {
                    read()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                }
                (answers && _nodeWait.value is NodeWait.TimedOut).also { if (it) retryNodeWait() }
            }
            else -> false
        }
    }

    /**
     * "Waiting for CIRIS to start on this device… 12s", once a second, while the start is waited for: a node changing
     * its store after an update answers nothing for as long as it takes. A step the backend names itself is the line
     * for a moment first. The seconds are the waits counted, so a phone's sleep is not in them.
     */
    private suspend fun sayWaitingForNode() {
        var seconds = 0
        var unchanged = 0
        var last = _line.value.words
        while (true) {
            delay(1_000)
            seconds++
            val shown = _line.value.words
            unchanged = if (shown == last) unchanged + 1 else 0
            last = shown
            if (seconds < WAITING_LINE_AFTER_S || unchanged < WAITING_LINE_UNCHANGED_S) continue
            if (seconds % 10 == 0) PlatformLogger.i(TAG, "[NODE] no answer since the start began, ${seconds}s — waiting")
            sayKey("mobile.startup_waiting_node", mapOf("seconds" to seconds.toString()))
            last = _line.value.words
        }
    }

    /**
     * READY at once, for a backend that was already serving (CIRISClient#459).
     *
     * No service-lights wait and no "ready" pause: both are for a start. On a
     * phone the wait ended only on its "healthy for a while" branch, about ten
     * seconds on "LOADING SERVICES 0 / 22", which the person read as a restart.
     * The service lights stay uncounted, and the screen does not draw them
     * ([lightsSkipped]).
     */
    private fun readyWithoutLights() {
        _consolidatorStatus.value = null
        enter(StartupPhase.READY)
        sayKey("mobile.startup_runtime_ready")
        val ts = Clock.System.now().toEpochMilliseconds() - startTime
        PlatformLogger.i(TAG, "[STARTUP][READY][${ts}ms] Phase set to READY over a backend that was already serving")
    }

    /**
     * Step 3: Wait for services to be online
     * In first-run mode, only 10 minimal services start (ready for setup wizard)
     * In normal mode, all 22 services start
     */
    private suspend fun waitForServices() {
        val ts = Clock.System.now().toEpochMilliseconds() - startTime
        PlatformLogger.w(TAG, "[STARTUP][WAIT][${ts}ms] === waitForServices() CALLED ===")
        PlatformLogger.w(TAG, "[STARTUP][WAIT][${ts}ms] Current state: services=${_servicesOnline.value}/${_totalServices.value}, slots=${_startedServiceSlots.value}")

        // A NODE HAS NO AGENT SERVICES TO COUNT (CIRISClient#47).
        //
        // After a run-without-AI hand-off the backend is the node on :4243. It
        // does not serve the agent's 22-service roster, so this wait counted to
        // a number that could never arrive and then timed out — the reported
        // 10/22 is the last thing the agent showed before it handed off.
        // Readiness for a node is its endpoint answering, which the startup
        // poll has already established by the time we get here.
        if (ActiveBackend.endpoint == NODE_ONLY_ENDPOINT) {
            PlatformLogger.i(
                TAG,
                "[STARTUP][WAIT][${ts}ms] backend is the node on :${ActiveBackend.endpoint.port} — " +
                    "no agent service roster to wait for",
            )
            showReadyAndComplete()
            return
        }

        // If services were already fully loaded during startFastAPIServer() polling, skip waiting
        if (_servicesOnline.value >= _totalServices.value && _servicesOnline.value > 0) {
            PlatformLogger.i(TAG, "[STARTUP][WAIT][${ts}ms] All ${_servicesOnline.value} services already loaded, skipping wait")
            showReadyAndComplete()
            return
        }

        enter(StartupPhase.LOADING_SERVICES)
        sayKey("mobile.status_loading_services")

        var attempts = 0
        var healthyCount = 0
        var lastOnline = 0
        var counted = true
        // SIXTY SECONDS, WHATEVER THE CONSOLE SAYS (CSD-080 section 2.2). An open `[CONSOLIDATOR]` line used to hold the
        // limit off: a runtime that stopped in the middle of its consolidation kept this screen counting for good. One
        // that is only slow ends this error by itself, once it answers ([retryIfAnswering]). Time awake, as elsewhere.
        var awake = 0L
        var last = nowMs()

        while (attempts < SERVICES_WAIT_READS && awake < SERVICES_WAIT_MS && currentCoroutineContext().isActive) {
            // Fast polling (200ms) to catch rapid service startup
            delay(200)

            // Get service count - on Android this reads from logcat-updated PythonRuntime.servicesOnline
            val (online, total) = pythonRuntime.getServicesStatus().getOrNull() ?: (0 to _totalServices.value.coerceAtLeast(1))
            // A runtime that counts no services says 0 of 0 (a desktop, the web): its answer to health is all there is.
            counted = total > 0
            if (counted) {
                // Only log when count changes
                if (online != lastOnline) {
                    PlatformLogger.i(TAG, "[STARTUP][SERVICE] Service $online/$total started")
                    lastOnline = online
                }
                countServices(online, total)

                // All services online - we're done!
                if (online == total) {
                    PlatformLogger.i(TAG, "[STARTUP][SERVICE] All $total services started")
                    showReadyAndComplete()
                    return
                }

                // Almost all services online (N-1) after sufficient polling - proceed
                // This handles the "no LLM provider" case where LLM service won't start
                // Wait at least 50 polls (10 seconds) to give time for the last service
                if (online >= total - 1 && online > 0 && attempts >= 50) {
                    PlatformLogger.i(TAG, "[STARTUP][SERVICE] $online/$total services started after ${attempts * 200}ms (proceeding without full count)")
                    showReadyAndComplete()
                    return
                }
            }

            // Check health every 10 polls (2 seconds), and at every one where nothing else can say it is up
            if (attempts % 10 == 0 || !counted) {
                val healthResult = pythonRuntime.checkHealth()
                if (healthResult.isSuccess && healthResult.getOrNull() == true) {
                    healthyCount++

                    if (!counted) {
                        showReadyAndComplete()
                        return
                    }

                    // First-run mode - 10 minimal services ready
                    if (online >= 10 && healthyCount >= 3) {
                        _consolidatorStatus.value = null  // Clear before completing
                        enter(StartupPhase.READY)
                        sayKey("mobile.startup_runtime_ready")
                        return
                    }

                    // Fallback - server healthy for a while
                    if (healthyCount >= 5) {
                        showReadyAndComplete()
                        return
                    }
                }
            }

            attempts++
            val now = nowMs()
            awake += ai.ciris.mobile.shared.backend.FirstStart.counted(now - last)
            last = now
        }

        // Timeout - but if server was healthy, proceed anyway
        if (healthyCount > 0) {
            showReadyAndComplete()
            return
        }

        // A TIMEOUT IS A UI STATE, NEVER A THROW (CIRISClient#47).
        //
        // This used to `throw`, and one of the two callers launches it bare:
        // `viewModelScope.launch { waitForServices() }`. On Dispatchers.Main
        // with no handler that reaches the main thread and ENDS THE PROCESS —
        // Android logged FATAL EXCEPTION and died, iOS self-sent SIGABRT after
        // ~100s, and on iOS nothing relaunches, so the app simply vanished and
        // the next leg found no test server at all.
        //
        // Handled here rather than by adding a catch at the bare call site: a
        // startup wait that can kill the app depending on WHICH caller ran it
        // is one refactor away from being fatal again. The failure is reported
        // the same way every other startup failure is.
        //
        // Nothing said it was up in all that time, so an answer ends this error as it ends the first start's.
        startUnanswered = true
        onErrorDetected(
            if (counted) {
                StartupError.ServicesTimeout(_servicesOnline.value, _totalServices.value)
            } else {
                val seconds = (SERVICES_WAIT_MS / 1000).toInt()
                val url = pythonRuntime.serverUrl
                afterReset(StartupError.NothingAnswered(url, seconds, "Nothing answered at $url for $seconds seconds after it had started"))
            },
        )
    }

    /**
     * What the runtime counted: [online] of [total]. Never less than the lines this launch has heard itself (the iPhone's
     * count is 0 of 22 wherever it has none), and one light for each: the count said "18/22 services online" over the
     * ten lights whose lines had come before the backend answered.
     */
    private fun countServices(online: Int, total: Int) {
        if (online > 0 || _servicesOnline.value == 0) _totalServices.value = total
        if (online <= _servicesOnline.value) return
        _servicesOnline.value = online
        val lit = _startedServiceSlots.value
        _startedServiceSlots.value = lit + (1..total).filter { it !in lit }.take(online - lit.size)
    }

    /**
     * Show "CIRIS is ready" briefly before completing startup. The counts stay as the runtime reported them: a start
     * that counted none draws none (CSD-080 section 2.2, L4).
     */
    private suspend fun showReadyAndComplete() {
        val ts = Clock.System.now().toEpochMilliseconds() - startTime
        PlatformLogger.w(TAG, "[STARTUP][READY][${ts}ms] === showReadyAndComplete() CALLED ===")
        PlatformLogger.w(TAG, "[STARTUP][READY][${ts}ms] prep=${_prepStepsCompleted.value}/$TOTAL_PREP_STEPS, verify=${_verifyStepsCompleted.value}/$TOTAL_VERIFY_STEPS, services=${_servicesOnline.value}/${_totalServices.value}, slots=${_startedServiceSlots.value.size}")

        // Clear consolidator status - startup is complete regardless of consolidation result
        if (_consolidatorStatus.value != null) {
            PlatformLogger.i(TAG, "[STARTUP][READY][${ts}ms] Clearing consolidator status: ${_consolidatorStatus.value}")
            _consolidatorStatus.value = null
        }

        // Said under READY: the heading reads READY for the pause too, not the phase the wait was in.
        sayKey("mobile.startup_runtime_ready", phase = StartupPhase.READY)
        PlatformLogger.i(TAG, "[STARTUP][READY][${ts}ms] Displaying 'Agent Runtime Ready!' for 1.2s")
        delay(1200) // Brief pause to show ready state BEFORE transitioning
        enter(StartupPhase.READY)
        PlatformLogger.i(TAG, "[STARTUP][READY][${ts}ms + 1200] Phase set to READY")
    }

    /**
     * Set the node-vs-agent gate (derived once from the /v1/system/health probe).
     * In NODE mode there is no cognitive brain, so the 22 agent service lights
     * do not apply — zero the service count so the startup screen omits that
     * row. AGENT mode keeps the current 22-light behavior untouched.
     */
    fun setClientMode(mode: ai.ciris.mobile.shared.models.ClientMode) {
        _clientMode.value = mode
        if (mode.isNode) {
            PlatformLogger.i(TAG, "[GATE] NODE mode — hiding cognitive service lights")
            _servicesOnline.value = 0
            _startedServiceSlots.value = emptySet()
            _totalServices.value = 0
        }
    }

    /**
     * Update the current startup phase
     */
    fun setPhase(phase: StartupPhase) {
        val oldPhase = _phase.value
        enter(phase)
        sayKey(phase.wordKey)
        PlatformLogger.i(TAG, "[STARTUP][PHASE] $oldPhase -> $phase (${phase.displayName})")
    }

    /** Write the status line from outside the start (the launch's own steps), as words of the bundle. */
    fun setStatus(words: Words) {
        PlatformLogger.i(TAG, "[STARTUP][STATUS] ${words.key} ${words.params + words.named}")
        say(words)
    }

    fun setStatusKey(key: String, params: Map<String, String> = emptyMap()) = setStatus(Words(key, params))

    /**
     * Keep the timer running even after phase becomes READY.
     * Call this before starting backend polling so the timer continues.
     */
    fun setKeepTimerAlive(keep: Boolean) {
        PlatformLogger.i(TAG, "[TIMER] setKeepTimerAlive($keep)")
        _keepTimerAlive.value = keep
    }

    /**
     * Called when a prep step completes (pydantic/native lib setup)
     */
    fun onPrepStepCompleted(step: Int) {
        if (step < 1 || step > TOTAL_PREP_STEPS) {
            PlatformLogger.w(TAG, "[STARTUP][PREP] Invalid step: $step (expected 1-$TOTAL_PREP_STEPS)")
            return
        }

        // Set phase to PREPARING on first prep step
        if (_prepStepsCompleted.value == 0) {
            setPhase(StartupPhase.PREPARING)
        }

        _prepStepsCompleted.value = step
        sayKey("mobile.startup_preparing_progress", mapOf("current" to step.toString(), "total" to TOTAL_PREP_STEPS.toString()))
        PlatformLogger.i(TAG, "[STARTUP][PREP] Step $step/$TOTAL_PREP_STEPS complete")

        // When all prep steps complete
        if (step >= TOTAL_PREP_STEPS) {
            PlatformLogger.i(TAG, "[STARTUP][PREP] All prep steps complete, transitioning to STARTING_SERVER")
            setPhase(StartupPhase.STARTING_SERVER)
            sayKey("mobile.startup_environment_ready")
        }
    }

    // Track verify phase (1 or 2) for calculating total steps
    private var _currentVerifyPhase = 1
    private var _phase1StepsCompleted = 0
    private var _phase2StepsCompleted = 0

    /**
     * Called when a CIRISVerify phase completes
     * Phase 1: 5 steps (parallel manifest fetch + validation)
     * Phase 2: 6 steps (sequential integrity checks)
     */
    fun onVerifyStepCompleted(step: Int) {
        if (step < 1 || step > TOTAL_VERIFY_STEPS) {
            PlatformLogger.w(TAG, "[STARTUP][VERIFY] Invalid step: $step (expected 1-$TOTAL_VERIFY_STEPS)")
            return
        }

        // Set phase to VERIFYING on first verify step
        if (_verifyStepsCompleted.value == 0) {
            PlatformLogger.i(TAG, "[STARTUP][VERIFY] Starting verification phase")
            setPhase(StartupPhase.VERIFYING)
        }

        _verifyStepsCompleted.value = step
        sayVerifyProgress()
        PlatformLogger.i(TAG, "[STARTUP][VERIFY] Step $step/$TOTAL_VERIFY_STEPS complete")

        // When all verify steps complete
        if (step >= TOTAL_VERIFY_STEPS) {
            PlatformLogger.i(TAG, "[STARTUP][VERIFY] All verify steps complete - integrity verified")
            sayKey("mobile.startup_attestation_complete")
        }
    }

    private fun sayVerifyProgress() = sayKey(
        "mobile.startup_attestation_progress",
        mapOf("current" to _verifyStepsCompleted.value.toString(), "total" to TOTAL_VERIFY_STEPS.toString()),
    )

    /**
     * Parse VERIFY log messages from ciris-verify v1.1.5+
     * Call this for each log line from Python stdout/logcat
     *
     * Log format:
     *   VERIFY STEP {n}/{total} COMPLETE: {OK|FAILED|SKIP} ({details})
     *   VERIFY PHASE {n}/{total} COMPLETE: {description}
     *   VERIFY ATTESTATION COMPLETE: level={0-5}, valid={bool}, checks={n}/{m}
     */
    fun onVerifyLogMessage(message: String) {
        // Log all VERIFY messages for debugging
        if (message.contains("VERIFY", ignoreCase = true)) {
            PlatformLogger.d(TAG, "[STARTUP][VERIFY_LOG] ${message.length} characters")
        }

        // Check for step completion
        VERIFY_STEP_PATTERN.find(message)?.let { match ->
            val (stepNum, total, status) = match.destructured
            if (status == "COMPLETE") {
                // Phase 1 has 5 steps, Phase 2 has 6 steps
                val stepInt = stepNum.toIntOrNull() ?: return
                val totalInt = total.toIntOrNull() ?: return

                if (totalInt == 5) {
                    // Phase 1 step completed
                    _phase1StepsCompleted = maxOf(_phase1StepsCompleted, stepInt)
                    _verifyStepsCompleted.value = _phase1StepsCompleted
                } else if (totalInt == 6) {
                    // Phase 2 step completed
                    _phase2StepsCompleted = maxOf(_phase2StepsCompleted, stepInt)
                    _verifyStepsCompleted.value = 5 + _phase2StepsCompleted
                }

                sayVerifyProgress()
                PlatformLogger.d(TAG, "Verify step: ${_verifyStepsCompleted.value}/$TOTAL_VERIFY_STEPS")
            } else if (status == "STARTING" && _verifyStepsCompleted.value == 0) {
                // First step starting - enter VERIFYING phase
                setPhase(StartupPhase.VERIFYING)
            }
            return
        }

        // Check for phase completion
        VERIFY_PHASE_PATTERN.find(message)?.let { match ->
            val (phaseNum, _, status) = match.destructured
            if (status == "COMPLETE") {
                _currentVerifyPhase = (phaseNum.toIntOrNull() ?: 1) + 1
                PlatformLogger.d(TAG, "Verify phase $phaseNum complete, moving to phase $_currentVerifyPhase")
            }
            return
        }

        // Check for attestation complete (legacy format)
        VERIFY_COMPLETE_PATTERN.find(message)?.let { match ->
            val (level, valid, passed, total) = match.destructured
            _verifyStepsCompleted.value = TOTAL_VERIFY_STEPS
            // Only that it is done: what the attestation found is the trust shield's to say (CSD-080 section 2).
            sayKey("mobile.startup_attestation_complete")
            PlatformLogger.i(TAG, "Attestation complete: level=$level, valid=$valid, checks=$passed/$total")
            return
        }

        // Check for unified attestation complete (v1.5.x format)
        UNIFIED_ATTESTATION_PATTERN.find(message)?.let { match ->
            val (valid, level, levelPending, passed, total) = match.destructured
            _verifyStepsCompleted.value = TOTAL_VERIFY_STEPS
            // Only that it is done: what the attestation found is the trust shield's to say (CSD-080 section 2).
            sayKey("mobile.startup_attestation_complete")
            PlatformLogger.i(TAG, "Unified attestation complete: level=$level, valid=$valid, level_pending=$levelPending, checks=$passed/$total")
        }
    }

    // Track which service SLOTS have started (for slot-based light display)
    private val _startedServiceSlots = MutableStateFlow<Set<Int>>(emptySet())
    val startedServiceSlots: StateFlow<Set<Int>> = _startedServiceSlots.asStateFlow()

    /**
     * Called when a service starts
     */
    fun onServiceStarted(serviceNum: Int) {
        val ts = Clock.System.now().toEpochMilliseconds() - startTime
        if (serviceNum < 1 || serviceNum > _totalServices.value) {
            PlatformLogger.w(TAG, "[STARTUP][SERVICE][${ts}ms] Invalid service num: $serviceNum (expected 1-${_totalServices.value})")
            return
        }

        // Set phase to LOADING_SERVICES on first service
        if (_servicesOnline.value == 0) {
            PlatformLogger.i(TAG, "[STARTUP][SERVICE][${ts}ms] === FIRST SERVICE - Starting services phase ===")
            setPhase(StartupPhase.LOADING_SERVICES)
        }

        // Track slot in set (for slot-based UI)
        val oldSlots = _startedServiceSlots.value
        _startedServiceSlots.value = oldSlots + serviceNum
        _servicesOnline.value = _startedServiceSlots.value.size

        sayKey("mobile.status_loading_services") // the count is a line of its own, under this one
        PlatformLogger.i(TAG, "[STARTUP][SERVICE][${ts}ms] Slot $serviceNum started, total=${_servicesOnline.value}/${_totalServices.value}, slots=${_startedServiceSlots.value}")

        // When all services are ready, update status but don't set READY phase directly.
        // waitForServices() handles the READY transition with proper delay.
        if (_servicesOnline.value >= _totalServices.value) {
            PlatformLogger.i(TAG, "[STARTUP][SERVICE][${ts}ms] === ALL ${_totalServices.value} SERVICES STARTED ===")
        }
    }

    /**
     * Called when an error is detected
     */
    /**
     * The agent's fatal lines. `[FATAL_CODE] <code> k=v …` names a known cause
     * and never ends startup by itself; the `[FATAL]`/`[FATAL_EXIT]` that follows
     * ends it, explained by that code when one came first. Returns true when the
     * line was one of them. Called for every line of agent output, first.
     */
    internal fun onFatalLine(line: String): Boolean {
        FatalCode.parse(line)?.let { code ->
            PlatformLogger.e(TAG, "[STARTUP][FATAL_CODE] ${code.code} ${code.params}")
            pendingFatalCode = code
            return true
        }
        val match = FATAL_LINE.find(line) ?: return false
        val errorMsg = match.groupValues[1].trim()
        PlatformLogger.e(TAG, "[STARTUP][FATAL] ${wordsForLog(errorMsg)}")
        // Through onErrorDetected, so the services wait's later timeout cannot
        // replace the cause with "0/22 online".
        val error = pendingFatalCode?.let { StartupError.Fatal(it, errorMsg) } ?: StartupError.Ended(errorMsg)
        onErrorDetected(error)
        if (_startupError.value === error && error.silent && notBack != null) {
            // A console line is no place to wait in: the check a reset left is read beside it.
            viewModelScope.launch {
                val said = afterReset(error)
                if (_startupError.value === error) _startupError.value = said
            }
        }
        return true
    }

    fun onErrorDetected(error: StartupError) {
        if (_hasError.value) return // Already in error state

        PlatformLogger.e(TAG, "[STARTUP][ERROR] Error detected: ${wordsForLog(error.detail)}")
        _hasError.value = true
        _startupError.value = error
        _errorMessage.value = error.detail
        setPhase(StartupPhase.ERROR)
    }

    // ─── Does this device have an owner? (CSD-080 section 2.2, `setup`) ─────
    private val _askingOwner = MutableStateFlow(false)

    /** Whether the launch is asking this device's node whether it has an owner. */
    val askingOwner: StateFlow<Boolean> = _askingOwner.asStateFlow()

    /** The question is out. [onOwnerRead] or [onOwnerUnread] ends it. */
    fun onOwnerAsked() {
        _askingOwner.value = true
    }

    /** The question was answered: this device has an owner, or it has none. */
    fun onOwnerRead() {
        _askingOwner.value = false
    }

    /**
     * The question got no usable answer, or a no ([StartupError.ofSetup]). THE START ITSELF IS UP: the lights stay as they
     * were counted and the phase word goes on reading READY, over an error with a title of its own. It used to be drawn as
     * "Engine Failed to Start" with the lights in red, or read as a new device, which opened the wizard.
     *
     * [phase] is ERROR all the same, for the router alone. Retry runs the start again, and one that is READY again within
     * a frame would be no change of the phase, so the launch's checks would not run.
     *
     * An error that says nothing answered at [url] ends when [reads] has an answer, as Retry ends it
     * ([retryIfAnswering]); a no stays.
     */
    suspend fun onOwnerUnread(url: String, said: OwnerAnswer, reads: OwnerReads) {
        val error = when (said) {
            OwnerAnswer.FirstRun, OwnerAnswer.Owned -> return onOwnerRead()
            is OwnerAnswer.Refused -> StartupError.OwnerRefused(said.textKey, said.detail)
            is OwnerAnswer.NotKnown -> StartupError.OwnerUnread(url, said.seconds, said.detail)
        }
        setKeepTimerAlive(false)
        if (_startupError.value != null) return onOwnerRead()
        val drawn = afterReset(error)
        PlatformLogger.e(TAG, "[STARTUP][SETUP] whether this device has an owner is not known: ${wordsForLog(drawn.detail)}")
        unansweredOwner = if (error is StartupError.OwnerUnread) ({ askOwnerOnce(reads) !is OwnerAnswer.NotKnown }) else null
        _askingOwner.value = false
        _startupError.value = drawn
        _errorMessage.value = drawn.detail
        _phase.value = StartupPhase.ERROR
    }

    /** The question behind an [onOwnerUnread] error, asked again while that error is drawn. */
    private var unansweredOwner: (suspend () -> Boolean)? = null

    /**
     * What to say of a CIRIS that ended or does not answer while a reset or an erase is still to be checked: that it did
     * not come back (CSD-039). Null where no check is due. The app gives this; the start knows nothing of a reset.
     */
    var notBack: (suspend () -> NotBack?)? = null

    private suspend fun afterReset(error: StartupError): StartupError {
        if (!error.silent) return error
        val said = try {
            notBack?.invoke()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[STARTUP] whether a reset is still to be checked could not be read: ${errorForLog(e)}")
            null
        }
        return said?.let { StartupError.NotBackAfterReset(it, error) } ?: error
    }

    /**
     * Start elapsed time timer
     */
    fun startElapsedTimer() {
        startTime = Clock.System.now().toEpochMilliseconds()
    }

    /**
     * Stop elapsed time timer
     */
    fun stopElapsedTimer() {
        // Timer stops automatically when phase becomes READY or ERROR
    }

    private val _launches = MutableStateFlow(0)

    /** Bumped by [retry]: the app lets go of what the last launch had been told, before this one asks again. */
    val launches: StateFlow<Int> = _launches.asStateFlow()

    /**
     * Retry startup after error: the whole launch again, so every answer after the start is let go, what kind of node
     * this is included (CSD-080 section 2.2, `retry`). Kept, a NODE answer hid the service lights of the new start.
     */
    fun retry() {
        PlatformLogger.w(TAG, "[STARTUP] === RETRY CALLED - Resetting all state ===")
        // A start that ended with a line of the console may still be waited for: its own time-out would be drawn over this one.
        startJob?.cancel()
        _clientMode.value = null
        _totalServices.value = SERVICES_OF_AN_ASSISTANT
        _launches.value = _launches.value + 1
        _errorMessage.value = null
        _startupError.value = null
        pendingFatalCode = null
        startUnanswered = false
        unansweredOwner = null
        _askingOwner.value = false
        _consolidatorStatus.value = null
        _servicesOnline.value = 0
        _startedServiceSlots.value = emptySet()
        _elapsedSeconds.value = 0
        _prepStepsCompleted.value = 0
        _verifyStepsCompleted.value = 0
        _currentVerifyPhase = 1
        _phase1StepsCompleted = 0
        _phase2StepsCompleted = 0
        _hasError.value = false
        _nodeWait.value = NodeWait.Idle
        _brainWait.value = NodeWait.Idle
        _lightsSkipped.value = false
        // Where the host ended, it is the supervisor that starts it again (Android's service): a person asked, so it may.
        ai.ciris.mobile.shared.backend.BackendStatus.retry()
        startCIRIS()
    }

    /**
     * Reset for resume after setup completion
     * Python server is still running, just need to watch for remaining services
     * Called when setup wizard completes and we need to show remaining 12 services starting
     */
    fun resetForResume() {
        enter(StartupPhase.LOADING_SERVICES)
        sayKey("mobile.status_resuming_services")
        _errorMessage.value = null
        _startupError.value = null
        _hasError.value = false
        // The remaining services are a start, and its lights are shown.
        _lightsSkipped.value = false
        // Don't reset service count - it will be updated as remaining services start
        // Don't reset elapsed time - continues from startup

        // Start watching for service updates
        viewModelScope.launch {
            waitForServices()
        }
    }

    override fun onCleared() {
        super.onCleared()
        // Don't shutdown Python - it persists for app lifetime
    }
}

/**
 * Is there no start to show? (CIRISClient#459)
 *
 * A backend that answers healthy on the FIRST check was serving before this
 * screen asked. When this launch has also counted no lights, the screen is new
 * and the backend is not: an Activity recreated while the process, the runtime
 * and the node all lived. A backend already running prints no new "service
 * started" lines, so waiting for the lights there is waiting for nothing.
 *
 * Everything else is a start and keeps its lights: a server that had to be
 * waited for, or one that answered at once while lights were already counting.
 */
internal fun skipsStartupLights(
    healthyOnFirstCheck: Boolean,
    prepCounted: Int,
    verifyCounted: Int,
    servicesCounted: Int,
): Boolean = healthyOnFirstCheck && prepCounted == 0 && verifyCounted == 0 && servicesCounted == 0

/**
 * The bundle's sentence for a `[STARTUP] …` step of the backend's console, or null for a step it has no words for. The
 * AI assistant names its steps two ways: as snake_case values, and as the text of its log.
 */
internal fun startupStepKey(status: String): String? = when {
    // API snake_case status values
    status == "creating_api" -> "mobile.startup_creating_api"
    status == "configuring_middleware" -> "mobile.startup_configuring"
    status == "initializing_runtime" -> "mobile.startup_initializing_runtime"
    status == "registering_routes" -> "mobile.startup_registering_routes"
    status == "routes_registered" -> "mobile.startup_routes_ready"
    status == "api_ready" -> "mobile.startup_api_ready"
    status == "checking_port" -> "mobile.startup_checking_port"
    status == "binding_port" -> "mobile.startup_binding_port"
    status == "starting_server" -> "mobile.startup_starting_server"
    status == "server_listening" -> "mobile.startup_server_listening"
    status == "server_ready" -> "mobile.startup_server_ready"
    // Stdout text patterns (fallback)
    status.contains("Creating API") -> "mobile.startup_creating_api"
    status.contains("Configuring middleware") -> "mobile.startup_configuring"
    status.contains("Initializing runtime") -> "mobile.startup_initializing_runtime"
    status.contains("Registering API routes") -> "mobile.startup_registering_routes"
    status.contains("Routes registered") -> "mobile.startup_routes_ready"
    status.contains("API application ready") -> "mobile.startup_api_ready"
    status.contains("Checking port") -> "mobile.startup_checking_port"
    status.contains("Binding to port") -> "mobile.startup_binding_port"
    status.contains("Starting server") -> "mobile.startup_starting_server"
    status.contains("listening on port") -> "mobile.startup_server_listening"
    status.contains("ready for connections") -> "mobile.startup_server_ready"
    else -> null
}

/** What the startup screen says: the phase word above, and the line under it, from one value ([StartupViewModel.line]). */
data class StartupLine(val phase: StartupPhase, val words: Words) {
    /** [words] in the language the app speaks now. */
    val text: String get() = words.now()
}

/**
 * Startup phases for UI display
 * Matches android/app/.../MainActivity.kt StartupPhase enum
 *
 * [wordKey] is the phase word the screen draws, in the language it is drawn in; [displayName] is for the log. The five
 * phases nothing sets (CSD-080 section 2) have the words the launch says at that step.
 */
enum class StartupPhase(val displayName: String, val wordKey: String) {
    INITIALIZING("INITIALIZING", "startup.initializing"),
    LOADING_RUNTIME("LOADING RUNTIME", "mobile.startup_initializing_runtime"),
    PREPARING("PREPARING ENVIRONMENT", "mobile.startup_preparing"),
    VERIFYING("VERIFYING INTEGRITY", "mobile.startup_attestation"),
    STARTING_SERVER("STARTING BACKEND", "mobile.startup_phase_starting"),
    WAITING_SERVER("WAITING FOR BACKEND", "mobile.startup_phase_starting"),
    LOADING_SERVICES("LOADING SERVICES", "mobile.startup_phase_loading_services"),
    CHECKING_CONFIG("CHECKING CONFIG", "mobile.status_checking_setup"),
    FIRST_RUN_SETUP("FIRST-TIME SETUP", "setup.welcome_title"),
    AUTHENTICATING("AUTHENTICATING", "mobile.status_authenticating"),
    WAITING_FOR_AGENT("WAITING FOR AGENT", "mobile.status_waiting_agent"),
    READY("READY", "startup.ready"),
    ERROR("ERROR", "mobile.filter_error");

    /**
     * Startup has stopped here, so the screen shows the user's own language and
     * no longer rotates through the others. ERROR is one of them: the
     * explanation, Retry and the logs block must never rotate out of the user's
     * language.
     */
    val settled: Boolean get() = this == READY || this == FIRST_RUN_SETUP || this == ERROR
}
