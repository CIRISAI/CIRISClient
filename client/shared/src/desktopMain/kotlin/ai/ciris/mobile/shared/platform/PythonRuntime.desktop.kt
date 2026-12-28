package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.CLIENT_VERSION
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import ai.ciris.mobile.shared.models.capability.BackendOwnership
import java.io.BufferedReader

/** `ciris-server` ends with this when another process holds its home (CIRISServer 0.7.7). */
private const val HOME_HELD_EXIT = 75

/** How many of the backend's last console lines are kept for [PythonRuntime.recentOutput]. */
private const val RECENT_OUTPUT_LINES = 12

/**
 * Desktop PythonRuntime implementation — drives a local **ciris-server** node.
 *
 * NODE VENDOR DRIFT #15 (restored after the 2.9.28 re-vendor dropped it): this
 * whole file is the NODE launcher. The re-vendor replaced it wholesale with
 * CIRISAgent's agent launcher, which starts the Python `ciris-agent` on :8080 —
 * so the desktop node build never started a node at all. Everything below that
 * names `ciris-server`, :4242/:4243, `/v1/identity` or the node home is ours.
 *
 * NOTE: despite the `PythonRuntime` name (shared expect/actual contract), the
 * desktop node client launches the Rust/pip-packaged **ciris-server** binary, NOT
 * the Python `ciris-agent`. ciris-server is the federation node: it owns the
 * substrate, mints hardware-rooted identities and serves the read API the app
 * talks to.
 *
 * PREREQUISITE: the `ciris-server` console command must be on PATH. Install with:
 *     pip install --upgrade ciris-server
 * (No version: the client's and the server's release numbers are separate lines.
 * Pinning [CLIENT_VERSION] named ciris-server releases that do not exist.)
 *
 * PORTS: the node listens on its base port (default :4242). ciris-server serves its
 * read/control API (the v1 identity, self-identity, setup, federation, auth and the
 * lens api v1 route families) at base port + 1 — so with the default node port :4242
 * the API is at :4243, which is the URL this runtime reports and probes.
 *
 * The server URL can be overridden via the CIRIS_API_URL environment variable.
 */
actual class PythonRuntime internal constructor(
    /** This process's environment; a test gives its own. */
    private val env: (String) -> String?,
    /** The ports that must be free before a start; null is [backendPorts]'s own rule. */
    private val portsToFree: List<Int>?,
    /** How long a start may be silent, and another process in this home waited for ([FirstStart]); a test gives less. */
    private val firstStartMs: Long = ai.ciris.mobile.shared.backend.FirstStart.LIMIT_MS,
) : PythonRuntimeProtocol {
    actual constructor() : this({ System.getenv(it) }, null)

    private var _serverUrl: String = run {
        // CIRIS_API_URL names an agent; with none, a CIRIS_NODE_URL the launcher or a test named IS the
        // backend this runtime attaches to. Probing only :4243 here launched a second ciris-server in the
        // person's real home beside the node the app was told to use (found driving two desktop apps
        // against two loopback nodes, 2026-12-10).
        // ONE BASE, THE NODE (CIRISServer#1041; server 0.7.4): CIRIS_NODE_URL first, and an address on
        // the AI assistant's :8080 becomes its node on the same host. Nothing is asked of :8080.
        val envUrl = ai.ciris.mobile.shared.platform.NodeRoutes.baseFromEnv(env)
        println("[PythonRuntime.desktop] backend URL (CIRIS_NODE_URL as the node; CIRIS_API_URL not read): $envUrl")
        // NODE VENDOR DRIFT #15 (restored after the 2.9.28 re-vendor dropped it):
        // default to the ciris-server read API — node base :4242 → API :4243.
        // The re-vendor put back the agent's :8080, which points the whole
        // startup gate at a Python agent this build never launches.
        envUrl
    }
    /**
     * An AI assistant was named (the launcher sets its :8080): its node is the assistant's to start
     * and stop. This runtime attaches to it and waits for it; it never launches a node beside it,
     * which would be a second node in the same home. The launcher gives two addresses, the assistant's and
     * its node's; two different ones say the same whatever ports they have. From CIRISAgent 3.1.1 it says so
     * outright: `CIRIS_BACKEND_BY_LAUNCHER=1`.
     */
    val backendByLauncher: Boolean = env("CIRIS_BACKEND_BY_LAUNCHER")?.trim() == "1" || twoAddressesGiven() ||
        listOf("CIRIS_NODE_URL", "CIRIS_API_URL").any { name ->
            env(name)?.let { ai.ciris.mobile.shared.platform.NodeRoutes.namesAssistant(it) } == true
        }

    private fun twoAddressesGiven(): Boolean {
        fun port(name: String) = env(name)?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }?.substringAfterLast(':')
        val assistant = port("CIRIS_API_URL") ?: return false
        val node = port("CIRIS_NODE_URL") ?: return false
        return assistant != node
    }

    private var _initialized = false
    private var _serverStarted = false
    @Volatile
    private var _healthyOnFirstCheck = false
    override val answeredFirstHealthCheck: Boolean get() = _healthyOnFirstCheck
    private var _outputLineCallback: ((String) -> Unit)? = null

    /** The process's last console lines, for [recentOutput]. */
    private val _recentOutput = ArrayDeque<String>()

    override val recentOutput: List<String>
        get() = synchronized(_recentOutput) { _recentOutput.toList() }

    // Server process we launched (null if server was already running)
    @Volatile
    private var _serverProcess: Process? = null

    /** The process id of the node this app started and will stop, or null when it started none. */
    internal val startedPid: Long? get() = _serverProcess?.pid()

    // ── ONE OWNER OF THE START (CIRISClient#643) ──
    // The supervisor's revive and the startup screen's retry each looked, found nothing on the port, and each started
    // a node in the same home in the same second. One start runs at a time; whoever asks meanwhile waits for it and
    // gets its result. A stop makes the start before it void ([stops]): it may still be waiting for a port, and it
    // must not start a node after somebody stopped CIRIS.
    private val startLock = Any()
    private val startScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var underWay: Deferred<Result<String>>? = null
    private var underWayStop = 0
    private var stops = 0
    private var closing = false

    /** The start whose node is still to give its first answer; while it stands, that node is waited for, not started again. */
    @Volatile
    private var firstAnswerDue = false

    /** Did the last start end with no node running? The supervisor may act on that at once. */
    @Volatile
    private var startFailed = false

    /**
     * What this app knows of the node it started: running, ended, or nothing (it started none, or attached to one).
     * The process is the evidence; "started" was a flag of ours.
     */
    fun hostLiveness(): ai.ciris.mobile.shared.backend.HostLiveness = synchronized(startLock) {
        val p = _serverProcess
        when {
            p?.isAlive == true -> ai.ciris.mobile.shared.backend.HostLiveness.ALIVE
            underWay?.isActive == true -> ai.ciris.mobile.shared.backend.HostLiveness.ALIVE
            p != null || startFailed -> ai.ciris.mobile.shared.backend.HostLiveness.DEAD
            else -> ai.ciris.mobile.shared.backend.HostLiveness.UNKNOWN
        }
    }

    override fun hostEnded(): String? = endedWhy()

    private fun endedWhy(): String? = synchronized(startLock) {
        val p = _serverProcess ?: return@synchronized null
        // Refused because another holds the home is no death ([refusedForHeldHome]), whenever in a round it is seen.
        if (p.isAlive || p.exitValue() == HOME_HELD_EXIT) return@synchronized null
        "CIRIS ended with ${p.exitValue()} while it was starting." +
            recentOutput.takeLast(4).joinToString("\n", prefix = "\n").trimEnd()
    }

    private suspend fun oneStart(what: String, start: suspend (stop: Int) -> String): Result<String> {
        val run = synchronized(startLock) {
            underWay?.takeIf { it.isActive && underWayStop == stops }?.also {
                println("[PythonRuntime.desktop] $what: a start is already under way — waiting for it")
            } ?: run {
                val stop = stops
                underWayStop = stop
                startScope.async {
                    runCatching { start(stop) }.also { startFailed = it.isFailure && _serverProcess?.isAlive != true }
                }.also { underWay = it }
            }
        }
        return run.await()
    }

    /**
     * The node this app started ended at once because another holds the home (CIRISServer 0.7.7: a lock on the home,
     * exit [HOME_HELD_EXIT], no port touched). Nodes up to 0.7.6 have no lock and never end this way.
     */
    private fun refusedForHeldHome(): Boolean = synchronized(startLock) {
        val p = _serverProcess ?: return@synchronized false
        if (p.isAlive || p.exitValue() != HOME_HELD_EXIT) return@synchronized false
        _serverProcess = null
        _ownership = BackendOwnership.ATTACHED
        true
    }

    /**
     * Is what answers at [serverUrl] the node of THIS home? A serving node writes `<home>/data/serving.json` with the
     * `instance_id` it makes at each start, and answers the same id in `/health`. The same id in both is that node; a
     * file that is not there yet, a node that does not say, or another id is not known to be it, and is not used.
     */
    private suspend fun answersForThisHome(): Boolean {
        val here = runCatching { instanceIdIn(java.io.File(nodeHomeDir(), "data/serving.json").readText()) }.getOrNull()
        val there = runCatching { instanceIdIn(httpClient.get("$serverUrl/health").bodyAsText()) }.getOrNull()
        val same = here != null && here == there
        println("[PythonRuntime.desktop] the home's node is ${here ?: "not named yet"}, the one answering is ${there ?: "not named"}: ${if (same) "it is this home's" else "not used"}")
        return same
    }

    /** Who has this home open, or holds a port a node here needs, and that in words for a log; null when a start may go on. */
    private fun homeHeldBy(): Pair<ai.ciris.mobile.shared.backend.HomeHeldBy, String>? =
        HomeHolder.who(nodeHomeDir())?.let { it.by to it.toString() }
            ?: backendPorts().filter { !PortRelease.isFree(it) }.takeIf { it.isNotEmpty() }
                ?.let { ai.ciris.mobile.shared.backend.HomeHeldBy.PORT to "another process, on port ${it.joinToString()}," }

    private fun instanceIdIn(json: String): String? =
        Regex("\"instance_id\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)

    /** Is the start that began at [stop] still wanted? */
    private fun stillWanted(stop: Int) {
        synchronized(startLock) {
            check(!closing && stop == stops) { "CIRIS was stopped while it was starting" }
        }
    }

    // THE FACT THE COMMENT ABOVE ENCODES AS A NULL. "null if server was already
    // running" is also null when nothing is running and null after we stopped
    // our own — three states in one absence. Decided once in startServer() and
    // kept, so a caller can ask before acting on it (CIRISClient#55).
    private var _ownership = BackendOwnership.UNDETERMINED
    override val backendOwnership: BackendOwnership get() = _ownership

    // Stdout reader coroutine scope
    private val _readerScope = CoroutineScope(Dispatchers.IO)

    private val httpClient = HttpClient(CIO) {
        engine {
            requestTimeout = 5000
        }
    }

    // THE RECORDED ANSWER OUTRANKS THE ENV VAR (CIRISClient#43).
    //
    // `_serverUrl` comes from CIRIS_API_URL, which the launcher sets to the
    // AGENT's :8080 — correct while the agent runs, and wrong the instant a
    // run-without-AI setup replaces it with the node on :4243. This process is
    // not restarted by that hand-off, so a value read once at construction is
    // a value read before the answer existed. Only the run-without-AI
    // direction is forced; otherwise CIRIS_API_URL still wins, because
    // pointing an operator away from the node they attached to is
    // CIRISClient#26.
    actual override val serverUrl: String
        get() = if (ActiveBackend.endpoint == NODE_ONLY_ENDPOINT) {
            ActiveBackend.endpoint.baseUrl(LOOPBACK_HOST)
        } else {
            _serverUrl
        }

    actual override suspend fun initialize(pythonHome: String): Result<Unit> = runCatching {
        _initialized = true
    }

    actual override suspend fun startServer(): Result<String> = oneStart("startServer()") { startOnce(it) }

    /** The supervisor's restart: stop the node this app started, then start it. Joins a start already under way. */
    suspend fun reviveServer(): Result<String> = oneStart("reviveServer()") { stop ->
        if (ai.ciris.mobile.shared.backend.BackendHold.active()) error("a restart someone asked for is under way")
        _serverStarted = false
        // A node that has not given its first answer is not stopped here: it may be changing its store (FirstStart).
        if (!(firstAnswerDue && _serverProcess?.isAlive == true)) _serverProcess?.let { stopProcess(it) }
        startOnce(stop)
    }

    private suspend fun startOnce(stop: Int): String {
        println("[PythonRuntime.desktop] startServer() called, checking for server at $serverUrl")

        // Check if server is already running and in a usable state
        val existingServerState = checkExistingServer()

        when (existingServerState) {
            ExistingServerState.PRESENT -> {
                println("[PythonRuntime.desktop] A backend is already serving $serverUrl — attaching to it")
                // Its first answer after a long start is still our own node's.
                if (!(firstAnswerDue && _serverProcess?.isAlive == true)) _ownership = BackendOwnership.ATTACHED
            }
            ExistingServerState.NOT_RUNNING -> if (_serverProcess?.isAlive == true) {
                // RETRY WAITS AGAIN. The node this app started is running and has not answered yet; another beside it
                // would be two in one home, and ending it could be in the middle of its store.
                println("[PythonRuntime.desktop] The node this app started (PID: ${_serverProcess?.pid()}) is still starting — waiting for it")
            } else if (backendByLauncher) {
                println("[PythonRuntime.desktop] The AI assistant's node at $serverUrl is not answering yet — waiting for it, not launching a node beside it")
                _ownership = BackendOwnership.ATTACHED
            } else {
                println("[PythonRuntime.desktop] No server detected, launching backend...")
                _ownership = if (launchServerProcess(stop)) BackendOwnership.LAUNCHED else BackendOwnership.ATTACHED
            }
        }

        // Wait for server to become healthy
        _healthyOnFirstCheck = false
        var homeHeld = false
        fun noticeHeldHome() {
            if (homeHeld || !refusedForHeldHome()) return
            homeHeld = true
            println("[PythonRuntime.desktop] ciris-server ended with $HOME_HELD_EXIT: a node already runs in this home — looking for it, starting no other")
        }
        // As long as its process lives it is waited for, up to ten minutes: a node may be changing its store after an
        // update and answer nothing meanwhile (FirstStart). One that has ended is said to have ended at once.
        suspend fun firstAnswer() = ai.ciris.mobile.shared.backend.awaitFirstAnswer(
            before = { attempt ->
                stillWanted(stop)
                noticeHeldHome()
                if (attempt < 5 || attempt % 10 == 0) println("[PythonRuntime.desktop] Health check attempt $attempt")
            },
            // With the home held by another, what answers is used only when it is that one.
            // The refusal may come while the question is out, so it is looked for again before the answer counts.
            answers = { checkHealth().getOrNull() == true && run { noticeHeldHome(); !homeHeld || answersForThisHome() } },
            ended = { endedWhy() },
            limitMs = firstStartMs,
        )
        var answer = firstAnswer()
        // ONE THAT DIED IS STARTED ONCE MORE, inside the same start and under the same waiting line; a second death is
        // the error. A home held by another (exit 75) is no death: that one is looked for, above.
        if (answer is ai.ciris.mobile.shared.backend.FirstAnswer.Ended && !backendByLauncher) {
            println("[PythonRuntime.desktop] ${wordsForLog(answer.why)} — starting it once more")
            _ownership = if (launchServerProcess(stop)) BackendOwnership.LAUNCHED else BackendOwnership.ATTACHED
            answer = firstAnswer()
        }
        if (answer is ai.ciris.mobile.shared.backend.FirstAnswer.Answered) {
            println("[PythonRuntime.desktop] Server is healthy!")
            _serverStarted = true
            firstAnswerDue = false
            // What answers is not the process this app started when that one has ended: it is someone else's.
            synchronized(startLock) {
                if (_serverProcess?.isAlive == false) {
                    println("[PythonRuntime.desktop] the node this app started has ended and another answers — attached to it")
                    _serverProcess = null
                    _ownership = BackendOwnership.ATTACHED
                }
            }
            // A backend this call launched is a start however fast it answered.
            _healthyOnFirstCheck = answer.attempt == 0 && existingServerState == ExistingServerState.PRESENT
            // No PIN capture here: the claim PIN is read from the node's file
            // at claim time (readLocalClaimPin + ClaimPinFile.await), never
            // latched from stdout (CIRISClient#184).
            return serverUrl
        }
        if (answer is ai.ciris.mobile.shared.backend.FirstAnswer.Ended) {
            throw ai.ciris.mobile.shared.backend.StartFailure.Ended("Cannot connect to CIRIS server at $serverUrl. ${answer.why}")
        }
        if (homeHeld) {
            throw ai.ciris.mobile.shared.backend.HomeInUseException(
                "CIRIS already runs in ${nodeHomeDir().path} and does not answer at $serverUrl. Close the other CIRIS, then start this app again.",
                by = HomeHolder.who(nodeHomeDir())?.by ?: ai.ciris.mobile.shared.backend.HomeHeldBy.ANOTHER_CIRIS,
            )
        }
        throw ai.ciris.mobile.shared.backend.StartFailure.NothingAnswered(
            serverUrl, (firstStartMs / 1000).toInt(),
            "Cannot connect to CIRIS server at $serverUrl. Please ensure the server is running.",
        )
    }

    /**
     * **ONE read of the claim PIN from the node's file** — the only source
     * (CIRISClient#184: "the claim PIN is a file on disk, never the log").
     *
     * The node's own answer first (`claim_pin_file` from `GET /v1/setup/status`,
     * CIRISServer#395), the environment guess second — kept only for a server too
     * old to declare the path, because it is the source that was wrong whenever
     * app and node resolved home differently. Single-shot: the bounded wait for a
     * file the node writes a few seconds after health answers is
     * [ClaimPinFile.await]. Read fresh every call — no latch, so a reset that
     * re-armed the node is read as it is now, never as a previous boot left it.
     * Still never over HTTP: only the PATH crosses the wire.
     */
    override suspend fun readLocalClaimPin(): String? {
        val declared = declaredClaimPinFile()
        val candidates = listOfNotNull(
            declared?.let { java.io.File(it) to "declared by the node" },
            java.io.File(nodeHomeDir(), "claim_pin") to "guessed from this app's environment",
        )
        for ((pinFile, provenance) in candidates) {
            runCatching {
                if (pinFile.canRead()) {
                    val pin = pinFile.readText().trim()
                    if (pin.isNotEmpty()) {
                        println("[PythonRuntime.desktop] Read CLAIM PIN from ${folderForLog(pinFile.path)} ($provenance).")
                        return pin
                    }
                }
            }.onFailure {
                println("[PythonRuntime.desktop] claim_pin read failed at ${folderForLog(pinFile.path)} ($provenance): ${errorForLog(it)}")
            }
        }
        println(
            "[PythonRuntime.desktop] claim PIN file not readable yet (declared: ${declared?.let(::folderForLog) ?: "<no path declared>"}; " +
                "guessed: ${folderForLog(java.io.File(nodeHomeDir(), "claim_pin").path)})"
        )
        return null
    }

    /**
     * **Ask the node where it wrote the PIN file** (`GET /v1/setup/status` →
     * `claim_pin_file`) — CIRISServer#395. The node is the only party that KNOWS
     * its home; every client-side derivation ([nodeHomeDir]) reads the APP's
     * environment instead. `null` on an old server, a claimed node (PIN
     * consumed), or any error — the caller falls back to the environment guess.
     */
    private suspend fun declaredClaimPinFile(): String? {
        // ASK BOTH, THE NODE LAST. On a 3.0 agent the API URL is the agent, whose
        // own /v1/setup/status does not carry the node's `claim_pin_file`; the
        // folded node on LOCAL_NODE_URL always declares it (5e85048f, 2026-12-05).
        // The first-run wizard always runs on the node's own machine, so a
        // declared path is always readable: asking the one party that knows it
        // is what makes the read not depend on two processes resolving home alike.
        val urls = listOf(serverUrl, ai.ciris.mobile.shared.api.CIRISApiClient.LOCAL_NODE_URL)
            .map { it.trimEnd('/') }.distinct()
        for (url in urls) {
            val declared = runCatching {
                val body = httpClient.get("$url/v1/setup/status").bodyAsText()
                // A narrow scrape rather than a full model bind: this runs on the
                // first-run path against a server that may be mid-boot.
                Regex("\"claim_pin_file\"\\s*:\\s*\"([^\"]+)\"")
                    .find(body)
                    ?.groupValues
                    ?.get(1)
            }.getOrNull()
            if (declared != null) return declared
        }
        return null
    }

    /**
     * State of an existing server process.
     */
    private enum class ExistingServerState {
        NOT_RUNNING,      // Nothing accepted a connection on the port
        // PRESENT, not HEALTHY. The old name is how CIRISClient#53 happened: a
        // FIRST-RUN backend is SUPPOSED to be unhealthy — no admin user, no LLM
        // configured, that is what the wizard is for — and calling the state
        // "healthy" invited a probe that answered the wrong question. What this
        // decides is only "is something already on this port", and an
        // unhealthy answer is still an answer.
        PRESENT,
    }

    /**
     * Check if there's an existing server and what state it's in.
     */
    /**
     * Is something ALREADY serving this port?
     *
     * ANY ANSWER MEANS OCCUPIED, INCLUDING AN UNHAPPY ONE (CIRISClient#53).
     *
     * This asked `/v1/identity` alone and required 2xx. That endpoint is the
     * NODE's read API — NODE VENDOR DRIFT #15 moved the probe here because the
     * old one demanded an agent `cognitive_state`, which a node never reports,
     * so every node boot read as NOT_RUNNING. The move fixed the node and
     * broke the agent: a FIRST-RUN agent in SETUP does not serve
     * `/v1/identity`, so a backend that was up and answering read as absent,
     * the app launched a second `ciris-server` on the same port, and the
     * collision it created became a hard startup failure telling the user to
     * kill their own agent.
     *
     * Two backends, two readiness endpoints, and a probe that knew one of
     * them. So ask both — and treat a 4xx or 5xx as PRESENT too, because a
     * process that refuses a request is still a process holding the port.
     * Only a refused CONNECTION means nothing is there.
     */
    private suspend fun checkExistingServer(): ExistingServerState {
        // The node's read API first (this build usually drives a node), then
        // the agent's health endpoint.
        for (path in listOf("/v1/identity", "/v1/system/health")) {
            try {
                val response = httpClient.get("$serverUrl$path")
                println(
                    "[PythonRuntime.desktop] $serverUrl$path answered ${response.status.value} — " +
                        "a backend is present"
                )
                return ExistingServerState.PRESENT
            } catch (_: Exception) {
                // Connection refused / no route: try the next shape.
            }
        }
        return ExistingServerState.NOT_RUNNING
    }

    /**
     * Get port from server URL.
     */
    private fun getPort(): String {
        return Regex(":(\\d+)").find(serverUrl)?.groupValues?.get(1) ?: "4243"
    }

    /**
     * Resolve the node's BASE listen port from the API URL.
     *
     * NODE VENDOR DRIFT #15 (restored after the 2.9.28 re-vendor dropped it):
     * upstream has one port (:8080) because the agent serves its API on the port
     * it listens on. The node does not — the +1 offset is the whole reason this
     * helper exists.
     *
     * ciris-server serves its read API at (node listen port + 1), and the URL
     * this runtime carries is the API URL. So the node should listen on
     * (API port - 1). With the default API :4243 the node listens on :4242.
     */
    private fun getNodeListenPort(): String {
        val apiPort = getPort().toIntOrNull() ?: 4243
        return (apiPort - 1).toString()
    }

    /**
     * Launch the local **ciris-server** node as a subprocess.
     *
     * NODE VENDOR DRIFT #15 (restored after the 2.9.28 re-vendor dropped it):
     * THE defect this restore exists for. The vendored version launched
     * `ciris-agent --adapter api --port 8080` (falling back to `python main.py`),
     * so the desktop node build started an agent and NEVER STARTED THE NODE — and
     * when neither was installed it only WARNED and waited for a server that was
     * never coming. Missing `ciris-server` now fails fast with an actionable message.
     *
     * This is the federation node client — it launches `ciris-server`, NOT the
     * Python `ciris-agent`. The `ciris-server` console command is installed via:
     *
     *     pip install --upgrade ciris-server
     *
     * NO VERSION, ON PURPOSE. This used to name `ciris-server==$CLIENT_VERSION`,
     * back when the two version lines moved together. They separated at 0.5.216,
     * and from client 0.5.217 on it told every desktop user without a node to
     * install a ciris-server release that does not exist.
     *
     * The node is started as:
     *
     *     ciris-server --home <appDataDir>/ciris --key-id <recorded>      (the home's `.env` has CIRIS_NODE_KEY_ID)
     *     ciris-server --home <appDataDir>/ciris                          (ciris-server 0.5.246 or later)
     *     ciris-server --home <appDataDir>/ciris --key-id ciris-client    (older, or version unknown)
     *
     * which of the three is decided by [NodeLaunchArgs]: the home's recorded key first, then
     * `ciris-server --version`.
     *
     * The node listens on its base port (default :4242) and serves its read API
     * at base+1 (:4243), which is the URL this runtime reports/probes. If the
     * `ciris-server` binary is not found on PATH a clear error is raised so the
     * startup sequence fails fast with an actionable message (rather than hanging
     * on the readiness probe waiting for a server that will never come up).
     *
     * Captures stdout and forwards to the output callback for UI updates.
     *
     * False when a live backend turned out to hold the ports: nothing was started, and that one is used.
     */
    private suspend fun launchServerProcess(stop: Int): Boolean {
        println("[PythonRuntime.desktop] Launching local ciris-server node...")

        val cirisServer = findExecutable("ciris-server")
        if (cirisServer == null) {
            val install = "pip install --upgrade ciris-server"
            throw ai.ciris.mobile.shared.backend.StartFailure.NotInstalled(
                install,
                "Could not find the 'ciris-server' executable on PATH.\n\n" +
                "This is the local CIRIS federation node — install it with:\n" +
                "    $install\n\n" +
                "Then make sure the 'ciris-server' console command is on your PATH " +
                "(the same environment this app launches from) and restart the app."
            )
        }

        val home = nodeHomeDir().absolutePath
        println("[PythonRuntime.desktop] Found ciris-server at: ${folderForLog(cirisServer)}")
        println("[PythonRuntime.desktop] Node home: ${folderForLog(home)} (node listens on :${getNodeListenPort()}, API on :${getPort()})")

        // NOBODY ELSE IN THIS HOME, OR NO START. Nothing answered on the API, but another process may have the home
        // open: the AI assistant with its node inside, changing the store and silent; a backend that was just stopped
        // and still holds its ports for a moment (CIRISClient#40). It is waited for, never ended and never joined by a
        // second node. If it answers, it is the one to use (CIRISClient#53); if it leaves, the start goes on.
        var saidHolder: Pair<ai.ciris.mobile.shared.backend.HomeHeldBy, String>? = null
        val waited = ai.ciris.mobile.shared.backend.awaitFirstAnswer(
            before = { stillWanted(stop) },
            answers = { checkExistingServer() != ExistingServerState.NOT_RUNNING },
            ended = {
                val holder = homeHeldBy()
                if (holder != null && holder != saidHolder) println("[PythonRuntime.desktop] ${holder.second} has ${folderForLog(home)} open and does not answer yet — waiting, starting no other")
                if (holder != null) saidHolder = holder
                if (holder == null) "nobody else is here" else null
            },
            limitMs = firstStartMs,
        )
        when (waited) {
            is ai.ciris.mobile.shared.backend.FirstAnswer.Answered -> {
                println("[PythonRuntime.desktop] $serverUrl answers — attaching instead of starting a second one")
                return false
            }
            is ai.ciris.mobile.shared.backend.FirstAnswer.Ended -> Unit
            ai.ciris.mobile.shared.backend.FirstAnswer.Silent -> throw ai.ciris.mobile.shared.backend.HomeInUseException(
                "CIRIS was not started a second time: ${saidHolder?.second} has $home open, and nothing answered at $serverUrl " +
                    "for ${firstStartMs / 1000} seconds. Close the other CIRIS, then start this app again.",
                by = saidHolder?.first ?: ai.ciris.mobile.shared.backend.HomeHeldBy.ANOTHER_CIRIS,
            )
        }

        val probe = NodeLaunchArgs.probe(cirisServer)
        val written = NodeLaunchArgs.recordedValue(home)
        val recorded = written?.takeIf(NodeLaunchArgs::isKeyAlias)
        if (written != null && recorded == null) println("[PythonRuntime.desktop] ${NodeLaunchArgs.notPassedNote(written)}")
        val args = NodeLaunchArgs.forNode(home, probe, recorded)
        println(
            "[PythonRuntime.desktop] ciris-server --version: ${probe ?: "no answer"}, " +
                "${NodeLaunchArgs.KEY_ID_VAR} in the home's .env: ${recorded ?: "not recorded"} -> " +
                "${args.drop(2).ifEmpty { listOf("(the home's own key)") }}",
        )
        val builder = ProcessBuilder(listOf(cirisServer) + args)
            .redirectErrorStream(true)  // Merge stderr into stdout
            .also { pb ->
                // A node this app starts on a desktop is a LAPTOP, not a server:
                // from ciris-server 0.5.220 (persist v53) a person's self and
                // family content replicates by `device_class`, and a node that
                // falls through to `server` stops receiving their notes and
                // files. The server's own desktop launcher sets the same value.
                pb.environment()["CIRIS_DEVICE_CLASS"] =
                    NodeDeviceClass.forDesktopSpawn(pb.environment()["CIRIS_DEVICE_CLASS"])
            }
        // Asked and started in one step: a stop comes wholly before (nothing starts) or wholly after (it stops this one).
        synchronized(startLock) {
            check(!closing && stop == stops) { "CIRIS was stopped while it was starting" }
            _serverProcess = builder.start()
            firstAnswerDue = true
        }
        println("[PythonRuntime.desktop] Started ciris-server (PID: ${_serverProcess?.pid()})")
        startStdoutReader()
        return true
    }

    /**
     * Per-user data directory for the local node's substrate/keyring. Mirrors
     * CIRISAgent's `ciris_engine.logic.utils.path_resolution.get_ciris_home()`
     * (and the `ciris-server` wheel's desktop launcher) so the node, the agent
     * brain, and the bare `ciris-server` command all resolve the SAME home:
     *   1. `/app` when CIRIS-Manager-managed,
     *   2. `$CIRIS_HOME` when set (explicit override),
     *   3. `~/ciris` otherwise (installed mode) — cross-platform, NOT the OS
     *      app-data dir, so it matches the agent.
     * Created if missing.
     *
     * NODE VENDOR DRIFT #15 (restored after the 2.9.28 re-vendor dropped it): the
     * $HOME step and the mkdirs. Upstream reads only CIRIS_HOME then `user.home`,
     * and never creates the directory — but WE pass this path to the node as
     * `--home`, so it has to exist and it has to be the path the node itself
     * resolves.
     */
    private fun nodeHomeDir(): java.io.File {
        val managed = java.io.File("/app/agent").isDirectory ||
            java.io.File("/app/.ciris_manager").isDirectory
        val dir = when {
            managed -> java.io.File("/app")
            else -> {
                // Resolve the node's home the way the NODE resolves it, in order:
                //   CIRIS_HOME  — set explicitly by the launcher that started it
                //   HOME        — what the node process itself used
                //   user.home   — last resort
                //
                // `user.home` alone was wrong: the JVM reads it from the passwd
                // entry, NOT from $HOME, so any process started with an
                // overridden HOME (a container, a systemd unit, sudo, a sandboxed
                // run) had the app looking in /home/<user>/ciris while the node
                // wrote to $HOME/ciris. The claim PIN was then "not captured"
                // with the file sitting readable a directory away.
                val explicit = env("CIRIS_HOME")
                val home = env("HOME")
                when {
                    !explicit.isNullOrBlank() -> java.io.File(explicit)
                    !home.isNullOrBlank() -> java.io.File(home, "ciris")
                    else -> java.io.File(System.getProperty("user.home", "."), "ciris")
                }
            }
        }
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /**
     * Start a coroutine to read stdout from the server process and forward to callback.
     * This enables the UI to see real service startup messages.
     */
    private fun startStdoutReader() {
        val process = _serverProcess ?: return

        _readerScope.launch {
            try {
                val reader = process.inputStream.bufferedReader()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line ?: continue
                    // Always print to console for debugging. Nothing is parsed out
                    // of it for ownership: the claim PIN is a file (CIRISClient#184).
                    println("[CIRIS] $l")
                    synchronized(_recentOutput) {
                        _recentOutput.addLast(l)
                        while (_recentOutput.size > RECENT_OUTPUT_LINES) _recentOutput.removeFirst()
                    }
                    // Forward to callback for UI processing
                    _outputLineCallback?.invoke(l)
                }
            } catch (e: Exception) {
                println("[PythonRuntime.desktop] Stdout reader stopped: ${errorForLog(e)}")
            }
        }
    }

    private fun findExecutable(name: String): String? {
        val isWindows = System.getProperty("os.name", "").lowercase().contains("win")
        val candidates = if (isWindows && !name.contains('.')) {
            listOf("$name.exe", "$name.cmd", "$name.bat", name)
        } else {
            listOf(name)
        }
        val pathDirs = env("PATH")?.split(java.io.File.pathSeparator) ?: emptyList()
        for (dir in pathDirs) {
            for (candidate in candidates) {
                val f = java.io.File(dir, candidate)
                if (f.exists() && f.canExecute()) return f.absolutePath
            }
        }
        return null
    }

    private fun findRepoRoot(): java.io.File? {
        // Walk up from JAR location to find main.py
        var dir = java.io.File(System.getProperty("user.dir", "."))
        repeat(5) {
            if (java.io.File(dir, "main.py").exists() && java.io.File(dir, "ciris_engine").isDirectory) {
                return dir
            }
            dir = dir.parentFile ?: return null
        }
        return null
    }

    actual override suspend fun startPythonServer(onStatus: ((String) -> Unit)?): Result<String> {
        onStatus?.invoke("Connecting to CIRIS server...")

        // Check if server is already running
        if (checkHealth().getOrNull() == true) {
            onStatus?.invoke("Connected to server")
            _serverStarted = true
            return Result.success(serverUrl)
        }

        onStatus?.invoke("Starting server...")
        return startServer()
    }

    actual override fun injectPythonConfig(config: Map<String, String>) {
        // On desktop, config is managed by the Python server
        // The setup wizard sends config via API, not via file injection
        println("[PythonRuntime.desktop] Config injection skipped - server handles config")
    }

    actual override suspend fun checkHealth(): Result<Boolean> = runCatching {
        // NODE VENDOR DRIFT #15 (restored after the 2.9.28 re-vendor dropped it):
        // ciris-server readiness: GET /v1/identity returning 200 means the node's
        // read API is up and serving. There is no agent-style cognitive_state to
        // inspect; a 2xx is the node-up signal the startup gate waits on.
        val response = httpClient.get("$serverUrl/v1/identity")
        val isReady = response.status.value in 200..299
        if (!isReady) {
            println("[PythonRuntime.desktop] Not ready yet - GET /v1/identity -> ${response.status.value}")
        }
        isReady
    }

    /**
     * None: `ciris-server` has no services to count, and an AI assistant the launcher started prints its lines
     * elsewhere. 0 of 0 says so, and the start is over when health answers. A "1 of 1" made here was drawn as a count.
     */
    actual override suspend fun getServicesStatus(): Result<Pair<Int, Int>> = Result.success(0 to 0)

    /** None: no step is reported on a desktop. */
    actual override suspend fun getPrepStatus(): Result<Pair<Int, Int>> = Result.success(0 to 0)

    actual override fun shutdown() {
        // From here on no start that began before this one may start a node.
        val (mine, attached) = synchronized(startLock) {
            stops++
            val p = _serverProcess
            val a = p == null && _ownership == BackendOwnership.ATTACHED
            if (p != null) _ownership = BackendOwnership.NONE
            p to a
        }
        _serverStarted = false
        if (attached) {
            // SAY SO. This used to fall through silently, and the caller — a
            // Reset about to delete the node's files — read the silence as
            // "stopped" (CIRISClient#55). The process is not ours to stop.
            println("[PythonRuntime.desktop] shutdown(): attached to a backend we did not launch — not stopping it")
            return
        }
        mine?.let { stopProcess(it) }
    }

    /**
     * The app is closing: stop the node it started, and start no other. The supervisor runs until the process ends, and
     * a node it started now would outlive the app.
     */
    fun closeForExit() {
        synchronized(startLock) { closing = true }
        shutdown()
    }

    /**
     * How long the ordinary stop has before a harder one. A node that has not answered yet may be in the middle of
     * changing its store and gets longer to put it down.
     */
    private val stopGraceSeconds: Long get() = if (firstAnswerDue) 15 else 5

    /** How long closing the app may take: the stop above, and a little. The window is gone at once either way. */
    val exitDeadlineMs: Long get() = (stopGraceSeconds + 3) * 1_000

    /**
     * End [proc], which this app started, and wait for its ports. It stays the app's own until it has ended: an app
     * closed in the middle of a restart still finds it here and ends it.
     */
    private fun stopProcess(proc: Process) {
        println("[PythonRuntime.desktop] Shutting down server process (PID: ${proc.pid()})...")
        // ONE SIGTERM, a bounded grace, then SIGKILL, then WAIT FOR THE PORTS
        // (CIRISClient#40).
        //
        // `waitFor(timeout)` RETURNS FALSE on timeout; it does not throw. The
        // previous code only escalated inside a catch, so a backend that
        // ignored SIGTERM was left running with `_serverProcess = null` —
        // and the agent does ignore it (CIRISAgent#1152: the signal is
        // logged and never acted on). The grace stays, so a build where
        // #1152 is fixed gets its graceful release; it is not relied on.
        //
        // Never a second SIGTERM: the agent's handler turns it into
        // KeyboardInterrupt, which bypasses the graceful release entirely.
        proc.destroy()
        val exited = try {
            proc.waitFor(stopGraceSeconds, java.util.concurrent.TimeUnit.SECONDS)
        } catch (_: Exception) {
            false
        }
        if (!exited) {
            println("[PythonRuntime.desktop] Backend did not exit on SIGTERM within ${stopGraceSeconds}s — SIGKILL")
            proc.destroyForcibly()
            try { proc.waitFor(10, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Exception) {}
        }
        synchronized(startLock) { if (_serverProcess === proc) _serverProcess = null }
        // The pid being gone is not the ports being free: SIGKILL releases
        // them about 2s later, and a backend started in that gap dies on
        // "Edge transport ports are held by another process".
        val held = PortRelease.awaitFree(backendPorts(), timeoutMs = 15_000)
        if (held.isEmpty()) {
            println("[PythonRuntime.desktop] Backend ports released: ${backendPorts()}")
        } else {
            println("[PythonRuntime.desktop] WARNING: ports still held 15s after SIGKILL: $held")
        }
    }

    /**
     * Every port a local backend can hold: the API this runtime talks to, the
     * node's base/Edge port beneath it, and the agent's pair — a run-without-AI
     * install hands off from one to the other, so a restart must see both clear.
     */
    private fun backendPorts(): List<Int> =
        portsToFree ?: listOf(
            getPort().toIntOrNull() ?: 4243,
            getNodeListenPort().toIntOrNull() ?: PortRelease.EDGE_PORT,
            8080, 4243, PortRelease.EDGE_PORT,
        ).distinct()

    actual override fun isInitialized(): Boolean = _initialized

    actual override fun isServerStarted(): Boolean = _serverStarted

    override fun setOutputLineCallback(callback: ((String) -> Unit)?) {
        _outputLineCallback = callback
    }
}

actual fun createPythonRuntime(): PythonRuntime = PythonRuntime()

/**
 * The arguments a desktop passes the node it starts, decided by the node's own
 * version.
 *
 * From ciris-server 0.5.246 a home picks its own key: the one it recorded, else
 * an existing `ciris-client` key, else `ciris-server`, and only a home with none
 * mints a new, descriptively named one. So such a node is started with `--home`
 * alone. Before 0.5.246 there is no such rule: with no `--key-id` the node boots
 * as `ciris-server` WHATEVER keys the home holds, and a desktop home, whose key
 * is `ciris-client`, would come up as a second node identity. `ciris-client` does
 * not depend on `ciris-server`, so a person who upgrades only this app really
 * can have an old server on PATH. An older node is therefore started exactly as
 * before, and so is one whose version cannot be read: the wrong guess one way
 * costs a descriptive name on a fresh home, the other way costs an identity.
 *
 * `ciris-server --version` prints one line, `ciris-server 0.5.246`, on stdout
 * and exits 0, from 0.5.246 (CIRISServer `93d52612`). It counts only as
 * the ONLY argument, so the probe passes nothing else. Older servers (checked by
 * the server session at every tag from 0.5.230 to 0.5.245) answer "unknown serve
 * arg: --version" and exit nonzero before they bind a port or open a home. They
 * set up file logging first, under `--home` or `/var/lib/ciris`; with no `--home`
 * that is at most a logs directory a desktop user usually cannot write, and
 * never the person's home. That is the other reason the probe passes no home.
 *
 * A KEY THE HOME RECORDED COMES BEFORE ALL OF THAT. When the owner chose to run
 * without AI, the agent's setup writes the node's keystore alias into the home's
 * `.env` as `CIRIS_NODE_KEY_ID` (CIRISAgent `ciris_engine/node_only.py`), and the
 * agent's own launcher starts the node with `--key-id <that>`. This launcher did
 * not read it. ciris-server 0.6.0 to 0.7.1 started with `--home` alone on such a
 * home pairs the node's key with the AI assistant's second key half, comes up
 * under a new node id that has no owner, and refuses every send with 403
 * `auth.owner_gate.node_unowned` while the person is still signed in (reported
 * by CIRISServer after a Linux and Windows call on app 0.6.14; measured there on
 * 0.7.1, where `--key-id ciris-agent-bootstrap` on the same home works). So a
 * recorded key is passed whatever the version says, including to a server that
 * no longer needs it: 0.7.2 is to fix this without the flag, and the flag is
 * then meant to change nothing (CIRISServer's statement; no 0.7.2 has been run
 * against this). A home that records none is started exactly as before.
 */
internal object NodeLaunchArgs {
    const val LEGACY_KEY_ID = "ciris-client"

    /** The `.env` name the agent's setup records the node's keystore alias under. */
    const val KEY_ID_VAR = "CIRIS_NODE_KEY_ID"
    private val HOME_PICKS_ITS_KEY = listOf(0, 5, 246)
    private val VERSION_LINE = Regex("""^ciris-server (\d+)\.(\d+)\.(\d+)\s*$""")

    /**
     * The version in what `--version` printed on STDOUT: the line that reads
     * `ciris-server x.y.z` and nothing else, or null. Any other line is ignored,
     * and so is stderr, which the caller does not pass here.
     */
    fun parseVersion(stdout: String): List<Int>? =
        stdout.lineSequence().firstNotNullOfOrNull { VERSION_LINE.find(it.trim()) }
            ?.groupValues?.drop(1)?.map { it.toInt() }

    /**
     * What [home]'s `.env` says after [KEY_ID_VAR], or null when it says nothing:
     * no file, a file that cannot be read, no such line, or a last such line with
     * nothing in it. Read as the agent's launcher reads it ([envValueAsAgentReads]),
     * because the two must start the same home on the same key.
     *
     * TWO THINGS THE AGENT'S LAUNCHER ALSO LOOKS AT ARE NOT READ HERE, because this
     * process cannot know them. It takes `CIRIS_NODE_KEY_ID` from ITS environment
     * before the file, and reads `$CIRIS_CONFIG_DIR/.env` in place of the home's
     * when ITS environment sets that. Those are another process's variables, and it
     * is not running when this app starts the node by itself; this app's own
     * environment has them only when a person exported them where both start.
     * The agent's file says as much of the client (`_warn_client_will_disagree`:
     * "it cannot see this process's environment"). A home that depends on either
     * can still come up on another key here.
     */
    fun recordedValue(home: String): String? =
        runCatching { java.io.File(home, ".env").takeIf { it.isFile }?.readText() }.getOrNull()
            .let { envValueAsAgentReads(it, KEY_ID_VAR) }

    /**
     * Whether [value] can be a keystore alias: letters, digits, `-`, `_` and `.`,
     * starting with a letter or a digit, at most [MAX_ALIAS] characters.
     *
     * NOBODY ELSE CHECKS IT. The agent writes its alias as it has it, which is
     * `CIRIS_AGENT_ID` or `ciris-agent-bootstrap` (CIRISAgent
     * `logic/utils/path_resolution.py` `get_federation_alias`, at 0e977bc4), and
     * the server takes whatever follows `--key-id` as the name, including a token
     * that starts with `-` (CIRISServer `src/lib.rs` `parse_serve_flags`, v0.7.1).
     * The one alias rule the server writes down is for the name it records itself:
     * lower-case letters, digits and `-`, at most 64 (`src/node_key.rs`
     * `recorded_node_alias`, v0.7.1). This is that rule and its length, widened by
     * upper case, `_` and `.` because an agent id is a person's choice and refusing
     * a working alias brings back the fault this exists to stop. The alias is a
     * file name's stem in the home's `identity` folder, so no separator, no space
     * and no leading `.`; and it is an argument, so never a leading `-`.
     */
    fun isKeyAlias(value: String): Boolean =
        value.length in 1..MAX_ALIAS &&
            (value.first() in 'a'..'z' || value.first() in 'A'..'Z' || value.first() in '0'..'9') &&
            value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' || it == '.' }

    const val MAX_ALIAS = 64

    /** The one line the log gets when `.env` holds something that is not an alias. It does not repeat the value. */
    fun notPassedNote(written: String): String =
        "$KEY_ID_VAR in the home's .env is not a key alias (${written.length} characters; letters, digits, '-', '_' and '.', " +
            "starting with a letter or digit, at most $MAX_ALIAS). It is not passed: the node is started as if none were recorded."

    /** The key alias [home] recorded, or null when it recorded none or what it recorded is not one. */
    fun recordedKeyId(home: String): String? = recordedValue(home)?.takeIf(::isKeyAlias)

    /**
     * [version] is what [probe] returned: null when the node did not say.
     * [recordedKeyId] is the key the home recorded, read from its `.env` unless given.
     * It is passed only when it [isKeyAlias], whoever gave it.
     */
    fun forNode(home: String, version: List<Int>?, recordedKeyId: String? = recordedKeyId(home)): List<String> {
        val key = recordedKeyId?.takeIf(::isKeyAlias)
        if (key != null) return listOf("--home", home, "--key-id", key)
        val picksItsKey = version != null && compare(version, HOME_PICKS_ITS_KEY) >= 0
        return if (picksItsKey) listOf("--home", home) else listOf("--home", home, "--key-id", LEGACY_KEY_ID)
    }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until 3) {
            val d = a[i].compareTo(b[i])
            if (d != 0) return d
        }
        return 0
    }

    /**
     * Ask the binary its version. Null on a nonzero exit, a timeout, an error or
     * output with no version in it: every one of those is "not known to be
     * 0.5.246 or later".
     *
     * STDOUT ONLY. A pip-installed server lists the default home's `identity/`
     * and `keys/` folders at import to choose its keyring tier, and may print a
     * line about it on stderr that carries a path and an issue number. It writes
     * nothing and opens no key (CIRISServer, found by running the 0.5.246
     * candidate). Stderr is discarded so that line can never be read as a version.
     */
    fun probe(executable: String, timeoutSeconds: Long = 5): List<Int>? = try {
        val p = ProcessBuilder(executable, "--version")
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        p.outputStream.close()
        // Read on another thread: a process that prints nothing and never exits must not hold the launch.
        val out = StringBuilder()
        val reader = Thread { runCatching { p.inputStream.bufferedReader().use { out.append(it.readText().take(4096)) } } }
            .apply { isDaemon = true; start() }
        if (!p.waitFor(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS)) {
            p.destroyForcibly()
            null
        } else {
            reader.join(1000)
            if (p.exitValue() == 0) parseVersion(out.toString()) else null
        }
    } catch (e: Exception) {
        null
    }
}

/**
 * The `device_class` this app gives a node it starts on a desktop. ciris-server
 * 0.5.220 resolves a node's class as: `CIRIS_DEVICE_CLASS` if valid, else
 * `phone` on an Android/iOS build, else `server` — and replication of a
 * person's self and family content skips server-class nodes. So an UNSET
 * class becomes `laptop`; a value the user set is passed through untouched.
 * The server alone decides what is valid: a second, committed copy of its
 * class list here would drift the day the server's changes (Codex, #153).
 */
internal object NodeDeviceClass {
    const val DESKTOP = "laptop"

    // Normalized (trimmed, lowercased) but not validated: the server reads the
    // canonical spelling only and falls back to `server` on anything else.
    fun forDesktopSpawn(current: String?): String =
        current?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: DESKTOP
}
