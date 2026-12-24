package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClientProtocol
import ai.ciris.mobile.shared.localization.LocalizationHelper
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

/**
 * Manages CIRIS startup sequence
 * Initializes Python runtime, starts FastAPI server, waits for all 22 services
 *
 * Based on android/app/.../MainActivity.kt startup logic
 */
class StartupViewModel(
    private val pythonRuntime: PythonRuntimeProtocol,
    private val apiClient: CIRISApiClientProtocol,
    private val pythonHomePath: String = "/default/python/path"
) : ViewModel() {

    private val _phase = MutableStateFlow(StartupPhase.INITIALIZING)
    val phase: StateFlow<StartupPhase> = _phase.asStateFlow()

    private val _servicesOnline = MutableStateFlow(0)
    val servicesOnline: StateFlow<Int> = _servicesOnline.asStateFlow()

    private val _totalServices = MutableStateFlow(22)
    val totalServices: StateFlow<Int> = _totalServices.asStateFlow()

    // The ONE node-vs-agent gate (set once from the /v1/system/health probe). NODE has
    // no cognitive brain → no 22 service lights; AGENT keeps the 22-light grid.
    // null until probed (treated as agent so existing behavior is unchanged).
    private val _clientMode =
        MutableStateFlow<ai.ciris.mobile.shared.models.ClientMode?>(null)
    val clientMode: StateFlow<ai.ciris.mobile.shared.models.ClientMode?> = _clientMode.asStateFlow()

    private val _statusMessage = MutableStateFlow("Initializing...")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    /**
     * The startup screen's heading and its status line, as ONE value.
     *
     * They were two flows written at different moments, and the screen drew one
     * above the other: a first run on Windows, macOS and Android ended on
     * "LOADING SERVICES" above "CIRIS is ready", because [showReadyAndComplete]
     * wrote the ready line 1.2 s before it moved the phase. Every line is now
     * written with the phase it belongs to ([say]), and every phase change
     * re-stamps the line ([enter]), so the heading and the line read one state.
     * [phase] still drives routing; this drives only what the screen says.
     */
    private val _line = MutableStateFlow(StartupLine(StartupPhase.INITIALIZING, "Initializing..."))
    val line: StateFlow<StartupLine> = _line.asStateFlow()

    /** Write the status line, under the phase it belongs to (by default the current one). */
    private fun say(text: String, phase: StartupPhase = _phase.value) {
        _line.value = StartupLine(phase, text)
        _statusMessage.value = text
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

        viewModelScope.launch {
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
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "[STARTUP] === Startup sequence FAILED: ${e.message} ===")
                // A known cause the agent already reported wins over the
                // exception it produced.
                if (!_hasError.value) {
                    _startupError.value = StartupError.Raw(e.message ?: "Unknown error during startup")
                    _errorMessage.value = _startupError.value?.detail
                }
                enter(StartupPhase.ERROR)
            }
        }
    }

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
     * @param ended why the node's host has ended, or null: the wait stops there, with the error.
     * @param nowMs a monotonic clock in ms, injected so a test runs on virtual time.
     * @return true once the node answered, false when the deadline passed.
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
            val why = ended()
            if (elapsed >= deadlineMs || why != null) {
                val seconds = (elapsed / 1000).toInt()
                PlatformLogger.e(TAG, "[NODE] $nodeUrl did not answer in ${seconds}s ($refused reads refused)${why?.let { ": $it" } ?: ""} — error with Retry")
                unansweredRead = answers
                _nodeWait.value = NodeWait.TimedOut(nodeUrl, seconds, detail = why)
                setKeepTimerAlive(false)
                return false
            }
            if (refused == 1) {
                PlatformLogger.i(TAG, "[NODE] $nodeUrl refused — the node is still binding; asking again for up to ${deadlineSeconds}s")
                setKeepTimerAlive(true)
            }
            val seconds = (elapsed / 1000).toInt()
            _nodeWait.value = NodeWait.Waiting(elapsedSeconds = seconds, attempt = refused)
            setStatus(LocalizationHelper.getString("mobile.startup_waiting_node", mapOf("seconds" to seconds.toString())))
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
     * [NodeWait.TimedOut] carrying the last failure, which the splash shows
     * as an error with Retry.
     *
     * This does NOT touch the startup timer or the status line. It runs in
     * the background, beside the first-run check, which owns both.
     *
     * @param target the address probed, for the log and the error's body.
     * @param probe one attempt. Returns once the gate is resolved and
     *   committed. Throws on failure, and the message names what failed.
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
            val failure: String? = try {
                probe()
                null
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.message?.take(200) ?: e::class.simpleName ?: "unknown failure"
            }
            val elapsed = nowMs() - start
            if (failure == null) {
                if (failed > 0) {
                    PlatformLogger.i(TAG, "[GATE] $target resolved after $failed failed probe(s), ${elapsed}ms")
                }
                _brainWait.value = NodeWait.Idle
                return true
            }
            failed++
            if (elapsed >= deadlineMs) {
                PlatformLogger.e(TAG, "[GATE] $target unresolved after ${deadlineSeconds}s ($failed probes): $failure — error with Retry")
                _brainWait.value = NodeWait.TimedOut(target, deadlineSeconds, detail = failure)
                return false
            }
            if (failed == 1) {
                PlatformLogger.i(TAG, "[GATE] $target: $failure — retrying for up to ${deadlineSeconds}s")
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
        say(LocalizationHelper.getString("mobile.status_starting_python"))

        val result = pythonRuntime.initialize(pythonHomePath)
        val ts2 = Clock.System.now().toEpochMilliseconds() - startTime
        if (result.isFailure) {
            PlatformLogger.e(TAG, "[STARTUP][PYTHON][${ts2}ms] Python init FAILED: ${result.exceptionOrNull()?.message}")
            throw result.exceptionOrNull() ?: Exception("Failed to initialize Python")
        }

        PlatformLogger.w(TAG, "[STARTUP][PYTHON][${ts2}ms] Step 1 complete: Python initialized (took ${ts2-ts}ms)")
        say("Python ready")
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
        say(LocalizationHelper.getString("mobile.status_connecting_ciris"))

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
                PlatformLogger.d(TAG, "[STARTUP][CALLBACK][${lineTs}ms] Line #$callbackLineCount: ${line.take(100)}")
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
                PlatformLogger.i(TAG, "[STARTUP][CONSOLIDATOR] $status")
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
                PlatformLogger.i(TAG, "[STARTUP][SERVER] $status")
                _serverStartupStatus.value = status
                // Map to localized status messages (handle both API snake_case and stdout text)
                val localizedStatus = when {
                    // API snake_case status values
                    status == "creating_api" -> LocalizationHelper.getString("mobile.startup_creating_api")
                    status == "configuring_middleware" -> LocalizationHelper.getString("mobile.startup_configuring")
                    status == "initializing_runtime" -> LocalizationHelper.getString("mobile.startup_initializing_runtime")
                    status == "registering_routes" -> LocalizationHelper.getString("mobile.startup_registering_routes")
                    status == "routes_registered" -> LocalizationHelper.getString("mobile.startup_routes_ready")
                    status == "api_ready" -> LocalizationHelper.getString("mobile.startup_api_ready")
                    status == "checking_port" -> LocalizationHelper.getString("mobile.startup_checking_port")
                    status == "binding_port" -> LocalizationHelper.getString("mobile.startup_binding_port")
                    status == "starting_server" -> LocalizationHelper.getString("mobile.startup_starting_server")
                    status == "server_listening" -> LocalizationHelper.getString("mobile.startup_server_listening")
                    status == "server_ready" -> LocalizationHelper.getString("mobile.startup_server_ready")
                    // Stdout text patterns (fallback)
                    status.contains("Creating API") -> LocalizationHelper.getString("mobile.startup_creating_api")
                    status.contains("Configuring middleware") -> LocalizationHelper.getString("mobile.startup_configuring")
                    status.contains("Initializing runtime") -> LocalizationHelper.getString("mobile.startup_initializing_runtime")
                    status.contains("Registering API routes") -> LocalizationHelper.getString("mobile.startup_registering_routes")
                    status.contains("Routes registered") -> LocalizationHelper.getString("mobile.startup_routes_ready")
                    status.contains("API application ready") -> LocalizationHelper.getString("mobile.startup_api_ready")
                    status.contains("Checking port") -> LocalizationHelper.getString("mobile.startup_checking_port")
                    status.contains("Binding to port") -> LocalizationHelper.getString("mobile.startup_binding_port")
                    status.contains("Starting server") -> LocalizationHelper.getString("mobile.startup_starting_server")
                    status.contains("listening on port") -> LocalizationHelper.getString("mobile.startup_server_listening")
                    status.contains("ready for connections") -> LocalizationHelper.getString("mobile.startup_server_ready")
                    else -> status
                }
                say(localizedStatus)
            }
        }

        // Start polling for prep status in background (Android)
        viewModelScope.launch {
            while (_prepStepsCompleted.value < TOTAL_PREP_STEPS && _phase.value == StartupPhase.STARTING_SERVER) {
                val prepResult = pythonRuntime.getPrepStatus()
                if (prepResult.isSuccess) {
                    val (completed, total) = prepResult.getOrNull() ?: (0 to 8)
                    if (completed > _prepStepsCompleted.value) {
                        _prepStepsCompleted.value = completed
                        say("Preparing... $completed/$total")
                        PlatformLogger.d(TAG, "[STARTUP][PREP] Polled: $completed/$total")
                    }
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
            PlatformLogger.e(TAG, "[STARTUP] Step 2 FAILED: startServer() -> $errMsg")
            throw result.exceptionOrNull() ?: Exception("Failed to connect to server")
        }
        PlatformLogger.i(TAG, "[STARTUP] Step 2 complete: server healthy at ${result.getOrNull()}")

        // Decided BEFORE the fallbacks below fill the prep and verify lights in:
        // "no lights counted" is the condition they fire under.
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

        // Server is healthy — verify/prep completed before server was available
        // Mark them done only if they weren't already driven by console output
        val ts2 = Clock.System.now().toEpochMilliseconds() - startTime
        PlatformLogger.w(TAG, "[STARTUP][SERVER][${ts2}ms] Server healthy, checking fallback states...")
        PlatformLogger.w(TAG, "[STARTUP][SERVER][${ts2}ms] verify=${_verifyStepsCompleted.value}, prep=${_prepStepsCompleted.value}, services=${_servicesOnline.value}, slots=${_startedServiceSlots.value.size}")
        if (_verifyStepsCompleted.value == 0) {
            PlatformLogger.w(TAG, "[STARTUP][SERVER][${ts2}ms] !!! FALLBACK: verify was 0, setting to $TOTAL_VERIFY_STEPS !!!")
            _verifyStepsCompleted.value = TOTAL_VERIFY_STEPS
        }
        if (_prepStepsCompleted.value == 0) {
            PlatformLogger.w(TAG, "[STARTUP][SERVER][${ts2}ms] !!! FALLBACK: prep was 0, setting to $TOTAL_PREP_STEPS !!!")
            _prepStepsCompleted.value = TOTAL_PREP_STEPS
        }
        PlatformLogger.i(TAG, "[STARTUP][SERVER][${ts2}ms] Final state - verify=${_verifyStepsCompleted.value}, prep=${_prepStepsCompleted.value}, services=${_servicesOnline.value}")
        say("Connected to CIRIS")
        return skipLights
    }

    /** The error on screen is a start that never answered, so an answer now ends it. */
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
        return when {
            _phase.value == StartupPhase.ERROR && startUnanswered -> {
                val answers = pythonRuntime.checkHealth().getOrNull() == true
                (answers && _phase.value == StartupPhase.ERROR && startUnanswered).also { if (it) retry() }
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
        var last = _line.value.text
        while (true) {
            delay(1_000)
            seconds++
            val shown = _line.value.text
            unchanged = if (shown == last) unchanged + 1 else 0
            last = shown
            if (seconds < WAITING_LINE_AFTER_S || unchanged < WAITING_LINE_UNCHANGED_S) continue
            if (seconds % 10 == 0) PlatformLogger.i(TAG, "[NODE] no answer since the start began, ${seconds}s — waiting")
            last = LocalizationHelper.getString("mobile.startup_waiting_node", mapOf("seconds" to seconds.toString()))
            say(last)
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
        say(LocalizationHelper.getString("mobile.status_loading_services"))

        var attempts = 0
        val maxAttempts = 300 // 60 seconds max (300 * 200ms)
        var healthyCount = 0
        var lastOnline = 0

        // Don't time out while consolidator is running
        while ((attempts < maxAttempts || _consolidatorStatus.value != null) && currentCoroutineContext().isActive) {
            // Fast polling (200ms) to catch rapid service startup
            delay(200)

            // Get service count - on Android this reads from logcat-updated PythonRuntime.servicesOnline
            val statusResult = pythonRuntime.getServicesStatus()
            if (statusResult.isSuccess) {
                val (online, total) = statusResult.getOrNull() ?: (0 to 22)

                // Only log when count changes
                if (online != lastOnline) {
                    PlatformLogger.i(TAG, "[STARTUP][SERVICE] Service $online/$total started")
                    lastOnline = online
                }

                _servicesOnline.value = online
                _totalServices.value = total
                say("$online / $total services")

                // All services online - we're done!
                if (online == total && online > 0) {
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

            // Check health every 10 polls (2 seconds)
            if (attempts % 10 == 0) {
                val healthResult = pythonRuntime.checkHealth()
                if (healthResult.isSuccess && healthResult.getOrNull() == true) {
                    healthyCount++

                    val (online, total) = statusResult.getOrNull() ?: (0 to 22)

                    // First-run mode - 10 minimal services ready
                    if (online >= 10 && healthyCount >= 3) {
                        _consolidatorStatus.value = null  // Clear before completing
                        enter(StartupPhase.READY)
                        say("Setup required")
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
        onErrorDetected(StartupError.ServicesTimeout(_servicesOnline.value, _totalServices.value))
    }

    /**
     * Show "Agent Runtime Ready!" briefly before completing startup
     * Populates all lights to show successful connection
     */
    private suspend fun showReadyAndComplete() {
        val ts = Clock.System.now().toEpochMilliseconds() - startTime
        PlatformLogger.w(TAG, "[STARTUP][READY][${ts}ms] === showReadyAndComplete() CALLED ===")
        PlatformLogger.w(TAG, "[STARTUP][READY][${ts}ms] BEFORE: prep=${_prepStepsCompleted.value}/$TOTAL_PREP_STEPS, verify=${_verifyStepsCompleted.value}/$TOTAL_VERIFY_STEPS, services=${_servicesOnline.value}/${_totalServices.value}")
        PlatformLogger.w(TAG, "[STARTUP][READY][${ts}ms] BEFORE: startedSlots=${_startedServiceSlots.value}")

        // Ensure all lights are populated for visual feedback
        _prepStepsCompleted.value = TOTAL_PREP_STEPS
        _verifyStepsCompleted.value = TOTAL_VERIFY_STEPS
        if (_servicesOnline.value == 0) {
            // If telemetry not available (requires auth), show all services as ready
            PlatformLogger.w(TAG, "[STARTUP][READY][${ts}ms] !!! FALLBACK: servicesOnline was 0, setting to $_totalServices.value (ALL LIGHTS AT ONCE) !!!")
            _servicesOnline.value = _totalServices.value
            // Also populate the slots set for consistency
            _startedServiceSlots.value = (1.._totalServices.value).toSet()
        }

        PlatformLogger.w(TAG, "[STARTUP][READY][${ts}ms] AFTER: services=${_servicesOnline.value}, slots=${_startedServiceSlots.value.size}")

        // Clear consolidator status - startup is complete regardless of consolidation result
        if (_consolidatorStatus.value != null) {
            PlatformLogger.i(TAG, "[STARTUP][READY][${ts}ms] Clearing consolidator status: ${_consolidatorStatus.value}")
            _consolidatorStatus.value = null
        }

        // Said under READY: the heading reads READY for the pause too, not the phase the wait was in.
        say(LocalizationHelper.getString("mobile.startup_runtime_ready"), StartupPhase.READY)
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
        say(phase.displayName)
        PlatformLogger.i(TAG, "[STARTUP][PHASE] $oldPhase -> $phase (${phase.displayName})")
    }

    /**
     * Update status message for debugging (visible on startup screen).
     * Use this to show token validation/exchange progress.
     */
    fun setStatus(message: String) {
        PlatformLogger.i(TAG, "[STARTUP][STATUS] $message")
        say(message)
    }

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
        say("Preparing environment... $step/$TOTAL_PREP_STEPS")
        PlatformLogger.i(TAG, "[STARTUP][PREP] Step $step/$TOTAL_PREP_STEPS complete")

        // When all prep steps complete
        if (step >= TOTAL_PREP_STEPS) {
            PlatformLogger.i(TAG, "[STARTUP][PREP] All prep steps complete, transitioning to STARTING_SERVER")
            setPhase(StartupPhase.STARTING_SERVER)
            say("Environment ready")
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
        say("Verifying integrity... $step/$TOTAL_VERIFY_STEPS")
        PlatformLogger.i(TAG, "[STARTUP][VERIFY] Step $step/$TOTAL_VERIFY_STEPS complete")

        // When all verify steps complete
        if (step >= TOTAL_VERIFY_STEPS) {
            PlatformLogger.i(TAG, "[STARTUP][VERIFY] All verify steps complete - integrity verified")
            say("Platform Attestation Complete")
        }
    }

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
            PlatformLogger.d(TAG, "[STARTUP][VERIFY_LOG] $message")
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

                say("Verifying... ${_verifyStepsCompleted.value}/$TOTAL_VERIFY_STEPS")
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
            say("Attestation: Level $level ($passed/$total checks)")
            PlatformLogger.i(TAG, "Attestation complete: level=$level, valid=$valid, checks=$passed/$total")
            return
        }

        // Check for unified attestation complete (v1.5.x format)
        UNIFIED_ATTESTATION_PATTERN.find(message)?.let { match ->
            val (valid, level, levelPending, passed, total) = match.destructured
            _verifyStepsCompleted.value = TOTAL_VERIFY_STEPS
            say("Attestation: Level $level ($passed/$total checks)")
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

        say("Starting services... ${_servicesOnline.value}/${_totalServices.value}")
        PlatformLogger.i(TAG, "[STARTUP][SERVICE][${ts}ms] Slot $serviceNum started, total=${_servicesOnline.value}/${_totalServices.value}, slots=${_startedServiceSlots.value}")

        // When all services are ready, update status but don't set READY phase directly.
        // waitForServices() handles the READY transition with proper delay.
        if (_servicesOnline.value >= _totalServices.value) {
            PlatformLogger.i(TAG, "[STARTUP][SERVICE][${ts}ms] === ALL ${_totalServices.value} SERVICES STARTED ===")
            say("All ${_totalServices.value} services ready")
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
        PlatformLogger.e(TAG, "[STARTUP][FATAL] $errorMsg")
        // Through onErrorDetected, so the services wait's later timeout cannot
        // replace the cause with "0/22 online".
        onErrorDetected(pendingFatalCode?.let { StartupError.Fatal(it, errorMsg) } ?: StartupError.Raw(errorMsg))
        return true
    }

    fun onErrorDetected(error: String) = onErrorDetected(StartupError.Raw(error))

    fun onErrorDetected(error: StartupError) {
        if (_hasError.value) return // Already in error state

        PlatformLogger.e(TAG, "[STARTUP][ERROR] Error detected: ${error.detail}")
        _hasError.value = true
        _startupError.value = error
        _errorMessage.value = error.detail
        setPhase(StartupPhase.ERROR)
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

    /**
     * Retry startup after error
     */
    fun retry() {
        PlatformLogger.w(TAG, "[STARTUP] === RETRY CALLED - Resetting all state ===")
        _errorMessage.value = null
        _startupError.value = null
        pendingFatalCode = null
        startUnanswered = false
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
        say(LocalizationHelper.getString("mobile.status_resuming_services"))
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
 * Startup phases for UI display
 * Matches android/app/.../MainActivity.kt StartupPhase enum
 */
/** What the startup screen says: the phase word above, and the line under it, from one value ([StartupViewModel.line]). */
data class StartupLine(val phase: StartupPhase, val text: String)

enum class StartupPhase(val displayName: String) {
    INITIALIZING("INITIALIZING"),
    LOADING_RUNTIME("LOADING RUNTIME"),
    PREPARING("PREPARING ENVIRONMENT"),
    VERIFYING("VERIFYING INTEGRITY"),
    STARTING_SERVER("STARTING BACKEND"),
    WAITING_SERVER("WAITING FOR BACKEND"),
    LOADING_SERVICES("LOADING SERVICES"),
    CHECKING_CONFIG("CHECKING CONFIG"),
    FIRST_RUN_SETUP("FIRST-TIME SETUP"),
    AUTHENTICATING("AUTHENTICATING"),
    WAITING_FOR_AGENT("WAITING FOR AGENT"),
    READY("READY"),
    ERROR("ERROR");

    /**
     * Startup has stopped here, so the screen shows the user's own language and
     * no longer rotates through the others. ERROR is one of them: the
     * explanation, Retry and the logs block must never rotate out of the user's
     * language.
     */
    val settled: Boolean get() = this == READY || this == FIRST_RUN_SETUP || this == ERROR
}
