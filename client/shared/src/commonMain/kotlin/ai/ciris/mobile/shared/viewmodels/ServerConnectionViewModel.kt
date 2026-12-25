package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.asAgentUser
import ai.ciris.mobile.shared.auth.deviceAt
import ai.ciris.mobile.shared.backend.BackendHold
import ai.ciris.mobile.shared.backend.Ownership
import ai.ciris.mobile.shared.backend.ownershipOf
import ai.ciris.mobile.shared.models.capability.BackendOwnership
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.NodeRoutes
import ai.ciris.mobile.shared.platform.mayConnect
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.loopbackLiteral
import ai.ciris.mobile.shared.platform.wordsForLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The connection in one word, for Login's chip and this screen's own.
 */
enum class ConnectionStatus {
    CONNECTED_LOCAL,   // The node on this device answered
    CONNECTED_REMOTE,  // Another device's node answered
    DISCONNECTED,      // The person stopped the node on this device
    CONNECTING,        // Asked, and no answer yet
    ERROR              // No answer
}

/**
 * The localization key for [status]'s word. ERROR and DISCONNECTED are two
 * facts, a refused connection and a deliberate disconnect, and must not read
 * as one sentence (CSD-084 §2 `error`, CSD/3 §2.2).
 */
fun serverStatusKey(status: ConnectionStatus): String = when (status) {
    ConnectionStatus.CONNECTED_LOCAL,
    ConnectionStatus.CONNECTED_REMOTE -> "mobile.server_status_connected"
    ConnectionStatus.CONNECTING -> "mobile.server_status_connecting"
    ConnectionStatus.DISCONNECTED -> "mobile.server_status_disconnected"
    ConnectionStatus.ERROR -> "mobile.server_status_error"
}

/**
 * A per-row tag suffix for a recent connection, so N rows are N addressable
 * elements rather than N copies of one tag (CSD-084 §2).
 */
fun recentConnectionTagSuffix(url: String): String =
    url.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

/** What the node at the address set says of itself (CSD-084 §2.1, `health`). */
sealed interface NodeSaid {
    /** Not asked: before the first read of a visit, and after a Stop. */
    data object Unasked : NodeSaid

    /** Asked, and no answer yet. */
    data object Asked : NodeSaid

    /** It answered: its own word (`ok`, `degraded`) as it came, and its AI assistant's state where it names one. */
    data class Answered(val word: String, val assistant: String?) : NodeSaid

    /** No answer, or none this app can read: an answer that says no `status` is not a node's. */
    data object Silent : NodeSaid
}

/** The addresses this device remembers (`setting`). */
sealed interface Remembered {
    data object Reading : Remembered
    data class Read(val addresses: List<String>) : Remembered

    /** This device's own record couldn't be read: not an empty one. */
    data object Unread : Remembered
}

/** A press that is still under way, and the word for it. */
enum class ServerPress(val word: String) {
    CONNECTING("mobile.server_status_connecting"),
    STOPPING("mobile.server_status_stopping"),
}

/** What the last press came to. */
sealed interface ServerOutcome {
    data class Connected(val address: String) : ServerOutcome
    data object Restarted : ServerOutcome
    data object Stopped : ServerOutcome
}

/** Why the last thing did not go through. */
sealed interface ServerTrouble {
    /** Nothing at [address] answered as CIRIS. */
    data class NoAnswer(val address: String) : ServerTrouble

    /** Nothing answered at [address], so the app stays where it is. */
    data class NotThere(val address: String) : ServerTrouble

    /** What was typed is no address. */
    data object NotAnAddress : ServerTrouble

    /** The CIRIS at [address] is too old for this app: the address set and what this device keeps are the old ones. */
    data class TooOld(val address: String) : ServerTrouble

    /** [address] is `http://` and not at home ([mayConnect]): nothing was sent there. */
    data class Unencrypted(val address: String) : ServerTrouble

    /** This device's record was not saved; the address set is the old one. */
    data object NotSaved : ServerTrouble

    /** Another program started the node on this device: this app doesn't stop it. */
    data object LeftRunning : ServerTrouble

    /** The node on this device still answers after the stop. */
    data object StillRunning : ServerTrouble

    /** It stopped for a restart and did not start again. */
    data object NotStarted : ServerTrouble

    /** What the node [said] now makes this line untrue: it is silent and was said to run, or it answers and was said not to. */
    fun isOver(said: NodeSaid): Boolean = when (this) {
        LeftRunning, StillRunning -> said == NodeSaid.Silent
        is NoAnswer, NotStarted -> said is NodeSaid.Answered
        // [NotThere] is another device than the one that is asked: an answer of that one says nothing of it.
        NotAnAddress, NotSaved, is TooOld, is Unencrypted, is NotThere -> false
    }
}

data class ServerConnectionState(
    /** The address this device asks: the node's (NodeRoutes), never the typed form. */
    val address: String,
    val said: NodeSaid = NodeSaid.Unasked,
    val remembered: Remembered = Remembered.Reading,
    val typed: String = "",
    val press: ServerPress? = null,
    val stopped: Boolean = false,
    val outcome: ServerOutcome? = null,
    val trouble: ServerTrouble? = null,
    val runsNode: Boolean = false,
    /** How CIRIS is closed on this device, as a bundle key, where the app can't stop it; null where Stop and Restart do it. */
    val closesBy: String? = null,
) {
    val local: Boolean get() = isThisDevice(address)

    /** Restart and Stop act on the node this app runs here, so only while it is the one set. */
    val localNode: Boolean get() = remembered is Remembered.Read && runsNode && local

    /** On a phone the app can't end that node, so it offers neither: a button that says afterwards that it couldn't is worse than none. */
    val controls: Boolean get() = localNode && closesBy == null

    /** Stop is offered while that node is being read or has answered, and while a stop is under way. */
    val canBeStopped: Boolean
        get() = controls && (press == ServerPress.STOPPING || said == NodeSaid.Asked || said is NodeSaid.Answered)

    val status: ConnectionStatus
        get() = when (said) {
            is NodeSaid.Answered -> if (local) ConnectionStatus.CONNECTED_LOCAL else ConnectionStatus.CONNECTED_REMOTE
            NodeSaid.Silent -> ConnectionStatus.ERROR
            NodeSaid.Asked -> ConnectionStatus.CONNECTING
            NodeSaid.Unasked -> if (stopped) ConnectionStatus.DISCONNECTED else ConnectionStatus.CONNECTING
        }

    /** The key of the status word. */
    val statusWord: String get() = if (press == ServerPress.STOPPING) press.word else serverStatusKey(status)

    /** The status block's state: `idle`, `loading`, `error` or `populated`. */
    val statusState: String
        get() = when (said) {
            NodeSaid.Unasked -> "idle"
            NodeSaid.Asked -> "loading"
            NodeSaid.Silent -> "error"
            is NodeSaid.Answered -> "populated"
        }
}

private fun isThisDevice(url: String): Boolean = ownershipOf(url) == Ownership.OURS

/** Whether two addresses are one: `localhost` and 127.0.0.1 name the same machine. */
internal fun sameAddress(a: String, b: String): Boolean =
    loopbackLiteral(a.trimEnd('/')).equals(loopbackLiteral(b.trimEnd('/')), ignoreCase = true)

/**
 * The address the app asks for what a person [typed]: with a scheme and a port, and the node's where it names the AI
 * assistant's (NodeRoutes). Null when it is no address.
 */
internal fun addressOf(typed: String): String? {
    val given = typed.trim().trimEnd('/')
    val scheme = given.substringBefore("://", "http").lowercase()
    if (scheme != "http" && scheme != "https") return null
    val rest = given.substringAfter("://", given)
    val authority = rest.takeWhile { it != '/' && it != '?' && it != '#' }
    // An email address, or a name and a password before the host: the app asks with neither, and an address is logged and remembered.
    if ('@' in authority) return null
    val bracketed = authority.startsWith("[")
    val host = if (bracketed) authority.substringBefore(']') + "]" else authority.substringBefore(':')
    if (host.isEmpty() || host == "[]" || host.any { it.isWhitespace() } || (bracketed && ']' !in authority)) return null
    val port = authority.removePrefix(host)
    if (port.isNotEmpty() && (port[0] != ':' || (port.drop(1).toIntOrNull() ?: 0) !in 1..65535)) return null
    val withPort = if (port.isEmpty()) authority + (if (scheme == "https") ":443" else ":8080") else authority
    // A node's address has no query: what stands behind the ? of a pasted link is a code more often than not.
    return NodeRoutes.baseFor("$scheme://$withPort${rest.removePrefix(authority).takeWhile { it != '?' && it != '#' }}")
}

/**
 * The connection screen (CSD-084): which node this device talks to, and whether it answers.
 *
 * One read is out at a time: the page's own round every five seconds, or a press's. A press ends the round, and the
 * round goes on when the press has its answer.
 */
class ServerConnectionViewModel(
    private val apiClient: CIRISApiClient,
    private val runtime: PythonRuntimeProtocol?,
    private val secureStorage: SecureStorage,
    /** Asks the person before the app leaves its device for the one at an address, where something would end (a call). */
    private val mayLeave: suspend (String) -> Boolean = { true },
    /** The address is kept, and another device's: the app begins again there, with nothing of this one (CSD-084 section 2.0). */
    private val beginAt: ((String) -> Unit)? = null,
) : ViewModel() {

    companion object {
        private const val TAG = "ServerConnectionVM"
        private const val POLL_INTERVAL_MS = 5000L
        private const val KEY_RECENT_CONNECTIONS = "recent_server_connections"
        private const val KEY_CURRENT_SERVER_URL = "current_server_url"
        private const val KEY_REFUSED_TOLD = "refused_server_url_told"
        private const val MAX_RECENT_CONNECTIONS = 5

        /** This device's own node, where the runtime names none. */
        private const val THIS_DEVICE = "http://localhost:8080"
    }

    /** The round, and what a restart waits between its stop and its start. Tests shorten both. */
    internal var roundMs = POLL_INTERVAL_MS
    internal var settleMs = 2_000L

    private fun logInfo(method: String, message: String) = PlatformLogger.i(TAG, "[$method] $message")
    private fun logError(method: String, message: String) = PlatformLogger.e(TAG, "[$method] $message")

    private val _state = MutableStateFlow(
        ServerConnectionState(address = apiClient.baseUrl, runsNode = runtime?.runsNode == true, closesBy = runtime?.closesBy),
    )
    val state: StateFlow<ServerConnectionState> = _state.asStateFlow()

    private val _connectionStatus = MutableStateFlow(_state.value.status)

    /** The connection in one word, for Login's chip. */
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    private fun set(change: ServerConnectionState.() -> ServerConnectionState) {
        _state.update { it.change() }
        _connectionStatus.value = _state.value.status
    }

    /** The address the app started with. */
    private val startedAt: String = apiClient.baseUrl

    /** Where Disconnect goes: this device's own node; for an app that runs none (the web), the address it started with. */
    private val home: String
        get() = NodeRoutes.baseFor(
            if (runtime?.runsNode == false) startedAt else runtime?.serverUrl?.takeIf(::isThisDevice) ?: THIS_DEVICE,
        )

    /** Where the app's own node is, port included; null for an app that runs none. */
    val ownAddress: String? get() = if (runtime?.runsNode == false) null else home

    /** Whether [address] is the app's own node's, by whichever of this device's names: where Disconnect goes, or where the app was told its node is. */
    private fun atHome(address: String): Boolean =
        listOf(home, CIRISApiClient.LOCAL_NODE_URL).any { ai.ciris.mobile.shared.auth.addressOf(it) == ai.ciris.mobile.shared.auth.addressOf(address) }

    /** The app is at another CIRIS than its own, one at another port of this computer included. False where it has none. */
    fun awayFromOwn(address: String): Boolean = ownAddress != null && !atHome(address)

    /** The address kept on this device that the app doesn't connect to ([mayConnect]), until it moves to another. It stays kept. */
    private var keptRefused: String? = null

    private val _tellRefused = MutableStateFlow<String?>(null)

    /** [keptRefused], while nobody has been told of it: said once, in place of the app, with the way to this screen. */
    val tellRefused: StateFlow<String?> = _tellRefused.asStateFlow()

    fun toldRefused() {
        val address = _tellRefused.value ?: return
        _tellRefused.value = null
        viewModelScope.launch { secureStorage.save(KEY_REFUSED_TOLD, address) }
    }

    /** The address saved on this device becomes the app's, once, when the app starts. */
    private val restored: Job = viewModelScope.launch { restoreSavedAddress() }

    /** From here on the client is where it stays for this session. */
    suspend fun awaitRestored() = restored.join()

    /** This visit's reads: the record, then a round every [roundMs]. */
    private var visit: Job? = null
    private var pressJob: Job? = null

    /** One change of the remembered addresses at a time. */
    private val listLock = Mutex()

    /** Somebody looks at the answer: this screen, or Login's chip from the app's start until this screen is first left. */
    private var watched = true

    init {
        logInfo("init", "ServerConnectionViewModel initialized")
        ask()
    }

    /**
     * The screen opens (#701): nothing of the last visit is drawn, and this device's record and the node are asked
     * again. A press still under way is not ended: it says what it came to when it has. What a person stopped is not
     * asked until they start it or connect elsewhere.
     */
    fun enter() {
        watched = true
        if (pressJob?.isActive == true) return
        set {
            ServerConnectionState(
                address = apiClient.baseUrl,
                runsNode = runsNode,
                closesBy = closesBy,
                stopped = BackendHold.stoppedByPerson && isThisDevice(apiClient.baseUrl),
                trouble = keptRefused?.let { ServerTrouble.Unencrypted(it) },
            )
        }
        ask()
    }

    /**
     * The screen is left: the read that is out ends, and no other is asked. The status stays, which Login's chip draws;
     * the rest was this visit's, unless a press is still under way.
     */
    fun leave() {
        watched = false
        if (pressJob?.isActive != true) set { copy(remembered = Remembered.Reading, typed = "", outcome = null, trouble = null) }
    }

    fun type(address: String) = set { copy(typed = address) }

    fun closeOutcome() = set { copy(outcome = null) }

    fun closeTrouble() = set { copy(trouble = null) }

    private fun ask() {
        visit?.cancel()
        visit = viewModelScope.launch {
            restored.join()
            if (_state.value.remembered !is Remembered.Read) readRemembered()
            if (_state.value.stopped) return@launch
            val pace = PollPace()
            // After a press that read the node the round begins with its wait.
            if (_state.value.said.let { it is NodeSaid.Answered || it == NodeSaid.Silent }) pace.pause(roundMs)
            while (watched) {
                readNode()
                pace.pause(roundMs)
            }
        }
    }

    /** One read of the node at the address this device asks now, whoever set it (the node switcher, the endpoint probe). */
    private suspend fun readNode() {
        while (true) {
            val asked = apiClient.baseUrl
            // What another node said, and what was said of it, is not this one's. The same node's word stays while it is asked again.
            if (_state.value.address != asked) {
                set { copy(address = asked, said = NodeSaid.Asked, outcome = null, trouble = trouble.takeIf { it !is ServerTrouble.NoAnswer }) }
            } else if (_state.value.said == NodeSaid.Unasked) {
                set { copy(said = NodeSaid.Asked) }
            }
            val said = try {
                val health = apiClient.getNodeHealth(asked, withSession = false)
                // `unknown` is the client's word for an answer without one.
                if (health.status == "unknown") NodeSaid.Silent else NodeSaid.Answered(health.status, health.cognitiveState?.takeIf { it.isNotBlank() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError("readNode", "no answer from $asked: ${errorForLog(e)}")
                NodeSaid.Silent
            }
            // Moved while it was out: ask the one that is set now.
            if (apiClient.baseUrl != asked) continue
            set {
                val trouble = trouble?.takeUnless { it.isOver(said) }
                when (said) {
                    // Drawn once for one silence: closed, it stays closed until the node has answered or another is asked.
                    NodeSaid.Silent -> copy(
                        said = said, outcome = null,
                        trouble = if (trouble == null && this.said != NodeSaid.Silent) ServerTrouble.NoAnswer(asked) else trouble,
                    )
                    else -> copy(said = said, trouble = trouble)
                }
            }
            return
        }
    }

    /** Runs [act] as the one press under way. Its read is the only one out: the round waits for it. */
    private fun press(kind: ServerPress, act: suspend () -> Unit) {
        if (pressJob?.isActive == true) return
        visit?.cancel()
        set { copy(press = kind, outcome = null, trouble = null) }
        pressJob = viewModelScope.launch {
            try {
                restored.join()
                act()
            } finally {
                set { copy(press = null) }
                ask()
            }
        }
    }

    /** Connect to the typed address. It stays in its field when it could not be used or kept, or is refused. */
    fun connect() {
        val typed = _state.value.typed
        press(ServerPress.CONNECTING) {
            val address = addressOf(typed)
            if (address == null) {
                set { copy(trouble = ServerTrouble.NotAnAddress) }
            } else if (!unencrypted(address) && !tooOld(address)) {
                // What a person typed meanwhile stays.
                moveTo(address) { set { if (this.typed == typed) copy(typed = "") else this } }
            }
        }
    }

    /** Connect to a remembered address. */
    fun connectTo(address: String) = press(ServerPress.CONNECTING) { if (!unencrypted(address) && !tooOld(address)) moveTo(address) }

    /**
     * Leave the other device's node: back to this device's own. The way back is never refused. From another port of this
     * computer the app begins anew too: what it asked and showed there was another CIRIS's.
     */
    fun disconnect() = press(ServerPress.CONNECTING) { moveTo(home, anew = !atHome(apiClient.baseUrl)) }

    /** Before the first request to [address]: `http://` goes to this device and to addresses at home only. */
    private fun unencrypted(address: String): Boolean {
        if (mayConnect(address)) return false
        logInfo("unencrypted", "${wordsForLog(address)} is not at home and not https: not connected")
        set { copy(trouble = ServerTrouble.Unencrypted(address)) }
        return true
    }

    /**
     * Asks the node at [address] before anything is kept or moved. The app does not open on one that is too old for it
     * ([NodeRoutes.servesOldEdition]), and an address kept here is the next start's too. One where nothing answers isn't
     * moved to either: the app would stand there with nothing to show and nobody to sign in to.
     */
    private suspend fun tooOld(address: String): Boolean {
        val caps = asAgentUser { apiClient.getNodeCapabilities(address) }
        if (caps.unreachable && !apiClient.isEndpointAnswering("$address/v1/federation/conformance")) {
            logInfo("tooOld", "nothing answers at the address asked for: not connected")
            set { copy(trouble = ServerTrouble.NotThere(address)) }
            return true
        }
        if (!NodeRoutes.servesOldEdition(caps)) return false
        logInfo("tooOld", "the address asked for: ${NodeRoutes.refusal(caps)}: not connected")
        set { copy(trouble = ServerTrouble.TooOld(address)) }
        return true
    }

    /** Keeps [address] on this device, asks it from now on, and reads it. Nothing changes when it couldn't be kept. */
    private suspend fun moveTo(address: String, anew: Boolean = false, moved: () -> Unit = {}) {
        val leaves = anew || deviceAt(address) != deviceAt(apiClient.baseUrl)
        if (leaves && !mayLeave(address)) return
        val saved = listLock.withLock {
            // A list that couldn't be read is left as it is, not replaced by this one address.
            val known = remembered().toChange()
            val listed = known == null ||
                keep((listOf(address) + known.filterNot { sameAddress(it, address) }).take(MAX_RECENT_CONNECTIONS))
            val kept = listed && secureStorage.save(KEY_CURRENT_SERVER_URL, address).isSuccess
            if (listed && !kept && known != null) keep(known)
            kept
        }
        if (!saved) {
            set { copy(trouble = ServerTrouble.NotSaved) }
            return
        }
        logInfo("moveTo", "the app asks ${wordsForLog(address)} from now on")
        keptRefused = null
        if (leaves && beginAt != null) return beginAt.invoke(address)
        apiClient.updateBaseUrl(address)
        moved()
        set { copy(address = apiClient.baseUrl, said = NodeSaid.Asked, stopped = false) }
        readRemembered()
        readNode()
        if (_state.value.said is NodeSaid.Answered) set { copy(outcome = ServerOutcome.Connected(this.address)) }
    }

    /** Stop the node this app runs on this device, and start it again. */
    fun restart() {
        val runtime = runtime ?: return
        press(ServerPress.CONNECTING) {
            val base = apiClient.baseUrl
            set { copy(said = NodeSaid.Asked, stopped = false) }
            // The supervisor holds back until the start below has ended.
            BackendHold.hold()
            try {
                if (stopNode(runtime, base)) {
                    delay(settleMs)
                    runtime.startServer().fold(
                        onSuccess = { url ->
                            // Not when the person went on to another node meanwhile.
                            if (url.isNotBlank() && apiClient.baseUrl == base) apiClient.updateBaseUrl(url)
                            readRemembered()
                            readNode()
                            if (_state.value.said is NodeSaid.Answered) set { copy(outcome = ServerOutcome.Restarted) }
                        },
                        onFailure = { e ->
                            logError("restart", "it did not start: ${errorForLog(e)}")
                            set { copy(trouble = ServerTrouble.NotStarted) }
                            readNode()
                        },
                    )
                } else {
                    readNode()
                }
            } finally {
                BackendHold.release()
            }
        }
    }

    /** Stop the node this app runs on this device. It stays stopped: neither the round nor the app's watcher starts it. */
    fun stop() {
        val runtime = runtime ?: return
        press(ServerPress.STOPPING) {
            BackendHold.hold()
            var stopped = false
            try {
                stopped = stopNode(runtime, apiClient.baseUrl)
            } finally {
                if (stopped) BackendHold.stop() else BackendHold.release()
            }
            if (stopped) {
                set { copy(said = NodeSaid.Unasked, stopped = true, outcome = ServerOutcome.Stopped) }
            } else {
                readNode()
            }
        }
    }

    /**
     * Ends the node this app started. True when nothing answers at [base], its address, any more: what "stopped" says.
     * One that another program started is left running; whether one is there at all is asked either way.
     */
    private suspend fun stopNode(runtime: PythonRuntimeProtocol, base: String): Boolean {
        val theirs = runtime.backendOwnership == BackendOwnership.ATTACHED
        try {
            // It waits for the process and its ports: not on the screen's thread.
            withContext(Dispatchers.Default) { runtime.shutdown() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError("stopNode", errorForLog(e))
        }
        if (!apiClient.answersAt(base)) return true
        set { copy(trouble = if (theirs) ServerTrouble.LeftRunning else ServerTrouble.StillRunning) }
        return false
    }

    /** Forget a remembered address. */
    fun forget(address: String) {
        viewModelScope.launch {
            val saved = listLock.withLock {
                remembered().toChange()?.let { known -> keep(known.filterNot { sameAddress(it, address) }) } == true
            }
            if (!saved) set { copy(trouble = ServerTrouble.NotSaved) }
            readRemembered()
        }
    }

    private suspend fun readRemembered() {
        val known = remembered()
        set { copy(remembered = known.fold({ Remembered.Read(it) }, { Remembered.Unread })) }
    }

    /** The addresses this device remembers, each the one the app would ask, or why they couldn't be read. */
    private suspend fun remembered(): Result<List<String>> = secureStorage.get(KEY_RECENT_CONNECTIONS).mapCatching { kept ->
        if (kept.isNullOrBlank()) emptyList()
        else Json.decodeFromString<List<String>>(kept).map(NodeRoutes::baseFor).distinctBy { loopbackLiteral(it).lowercase() }
    }.onFailure { logError("remembered", "this device's record couldn't be read: ${it::class.simpleName}") }

    /** The list a change starts from: a record that is there and no list is started anew; null when storage didn't say. */
    private fun Result<List<String>>.toChange(): List<String>? = getOrElse { if (it is SerializationException) emptyList() else null }

    private suspend fun keep(addresses: List<String>): Boolean =
        secureStorage.save(KEY_RECENT_CONNECTIONS, Json.encodeToString(addresses)).isSuccess

    private suspend fun restoreSavedAddress() {
        val saved = secureStorage.get(KEY_CURRENT_SERVER_URL).getOrElse { e ->
            logError("restoreSavedAddress", errorForLog(e))
            null
        }
        if (!saved.isNullOrBlank() && !sameAddress(NodeRoutes.baseFor(saved), apiClient.baseUrl)) {
            val address = NodeRoutes.baseFor(saved)
            if (!mayConnect(address)) {
                logInfo("restoreSavedAddress", "${wordsForLog(address)} is not at home and not https: kept, and not connected")
                keptRefused = address
                set { copy(trouble = ServerTrouble.Unencrypted(address)) }
                if (secureStorage.get(KEY_REFUSED_TOLD).getOrNull() != address) _tellRefused.value = address
                return
            }
            logInfo("restoreSavedAddress", "Restoring saved server URL: ${wordsForLog(saved)}")
            apiClient.updateBaseUrl(saved)
        }
    }
}
