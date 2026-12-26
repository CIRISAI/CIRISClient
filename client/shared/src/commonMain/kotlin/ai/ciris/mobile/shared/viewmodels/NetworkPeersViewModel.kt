package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.api.refusedBecause
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Filter chip selection for the Network → Peers list.
 *
 * - [ALL]: every peer (canonical + organic, every trust state).
 * - [CANONICAL]: only canonical peers (shipped with the agent).
 * - [TRUSTED] / [UNKNOWN] / [UNTRUSTED] / [BLOCKED]: filter by trust state.
 *
 * The "Show CIRIS infrastructure" toggle is independent from this filter:
 * it toggles whether canonical peers are included alongside organic peers
 * when the filter is not specifically [CANONICAL].
 */
enum class PeerTrustFilter {
    ALL,
    CANONICAL,
    TRUSTED,
    UNKNOWN,
    UNTRUSTED,
    BLOCKED,
    ;

    /** Map the filter to a [PeerTrustState] for the API, or null for ALL/CANONICAL. */
    fun toTrustState(): PeerTrustState? = when (this) {
        TRUSTED -> PeerTrustState.TRUSTED
        UNKNOWN -> PeerTrustState.UNKNOWN
        UNTRUSTED -> PeerTrustState.UNTRUSTED
        BLOCKED -> PeerTrustState.BLOCKED
        ALL, CANONICAL -> null
    }

    fun keeps(peer: LocalPeerState): Boolean = when (this) {
        ALL -> true
        CANONICAL -> peer.canonical
        else -> peer.shownTrust == toTrustState()
    }
}

/**
 * The list as this device answered it, under the filter it was asked under: [kept] is what the filter keeps, and [any]
 * whether the device named a peer at all. The switch is not part of the question: it only narrows what is drawn.
 */
data class PeersAnswer(val kept: List<LocalPeerState>, val any: Boolean) {
    fun drawn(showInfra: Boolean): List<LocalPeerState> = if (showInfra) kept else kept.filterNot { it.canonical }
}

/** Why the add line under the code speaks. The page has the sentences; no exception makes one (CSD-033 `add_error`). */
sealed interface AddPeerProblem {
    /** Nothing was added, and [textKey] says why. */
    data class Refused(val textKey: String) : AddPeerProblem

    /** No answer, or one that settles nothing: it isn't known whether the peer was added. */
    data object NotKnown : AddPeerProblem
}

/**
 * What an add that did not succeed says. The AI assistant names its reason under `error`, and the kind of unreadable
 * code under `subtype` (`routes/system/peers.py`); a bare 404 is a device that has no AI assistant to ask.
 */
internal fun addPeerProblemOf(e: Throwable): AddPeerProblem {
    if (e is RouteNotOnThisHost) return AddPeerProblem.Refused("network.peers.add_error_no_assistant")
    val answer = e as? AnsweredError ?: return AddPeerProblem.NotKnown
    val said = runCatching { Json.parseToJsonElement(answer.refusal.body.orEmpty()) as? JsonObject }.getOrNull()
    fun word(key: String) = (said?.get(key) as? JsonPrimitive)?.content
    val textKey = when (word("error")) {
        "INVALID_NODE_CODE" -> when (word("subtype")) {
            "CHECKSUM_MISMATCH" -> "network.peers.add_error_checksum"
            "INVALID_VERSION" -> "network.peers.add_error_version"
            else -> "auth.claim.node_code_invalid"
        }
        "PUBKEY_CONFLICT" -> "network.peers.add_error_conflict"
        "BOOTSTRAP_SEEDER_UNAVAILABLE" -> "network.peers.add_error_not_ready"
        else -> refusedBecause(answer.refusal, answer.heldKind, answer.carriedSession) ?: when {
            answer.status == 404 -> "network.peers.add_error_no_assistant"
            answer.status in 400..499 -> "network.peers.add_error_declined"
            else -> null
        }
    }
    return textKey?.let { AddPeerProblem.Refused(it) } ?: AddPeerProblem.NotKnown
}

/**
 * Drives the Network → Peers sub-screen.
 *
 * Owns the peer list + Add-Peer bottom sheet state. Peer rows are sorted
 * client-side: canonical first, then by trust priority
 * (TRUSTED > UNKNOWN > UNTRUSTED > BLOCKED), then by lastSeen desc.
 */
class NetworkPeersViewModel(
    apiClient: CIRISApiClient,
) : BaseFederationViewModel(apiClient) {

    override val tag: String = "NetworkPeersVM"

    // ─── Peer list ──────────────────────────────────────────────────────────

    private val _list = MutableStateFlow<PageRead<PeersAnswer>>(PageRead.Idle)
    /** The one read of the page: what this device answered for [filter], and nothing while the answer is out. */
    val list: StateFlow<PageRead<PeersAnswer>> = _list.asStateFlow()

    private val _filter = MutableStateFlow(PeerTrustFilter.ALL)
    val filter: StateFlow<PeerTrustFilter> = _filter.asStateFlow()

    /** When false, hide canonical (CIRIS-infrastructure) peers from the list. */
    private val _showCirisInfrastructure = MutableStateFlow(true)
    val showCirisInfrastructure: StateFlow<Boolean> = _showCirisInfrastructure.asStateFlow()

    private var listJob: Job? = null

    // ─── Add-Peer sheet ─────────────────────────────────────────────────────

    /** The open sheet by its number, or null: the answer to an add is said in the sheet it was sent from, in no later one. */
    private val _addPeerSheet = MutableStateFlow<Int?>(null)
    val addPeerSheet: StateFlow<Int?> = _addPeerSheet.asStateFlow()
    private var sheets = 0

    private val _addPeerInput = MutableStateFlow("")
    val addPeerInput: StateFlow<String> = _addPeerInput.asStateFlow()

    private val _addPeerProblem = MutableStateFlow<AddPeerProblem?>(null)
    val addPeerProblem: StateFlow<AddPeerProblem?> = _addPeerProblem.asStateFlow()

    /** The sheet whose add is still out, or null. One add at a time, whichever sheet it was sent from. */
    private val _addPeerOut = MutableStateFlow<Int?>(null)
    val addPeerOut: StateFlow<Int?> = _addPeerOut.asStateFlow()

    // ─── Load / filter actions ──────────────────────────────────────────────

    /** The page opens: every visit begins at its first values. An add that is still out keeps its sheet. */
    fun load() {
        _filter.value = PeerTrustFilter.ALL
        _showCirisInfrastructure.value = true
        if (_addPeerOut.value == null || _addPeerOut.value != _addPeerSheet.value) closeAddPeerSheet()
        refresh()
    }

    /** Asks for the list under the filter of now. What was asked before is let go, its answer with it (CSD/5 L3, L11). */
    fun refresh() {
        listJob?.cancel()
        _list.value = PageRead.Loading
        val asked = _filter.value
        listJob = viewModelScope.launch {
            // Every device this app talks to serves the route itself: a 404 is a failed read, not a missing AI assistant.
            _list.value = pageReadOf(tag, "listFederationPeers") {
                val all = apiClient.listFederationPeers().peers
                PeersAnswer(kept = sortPeers(all.filter(asked::keeps)), any = all.isNotEmpty())
            }.servedEverywhere()
        }
    }

    fun setFilter(f: PeerTrustFilter) {
        if (f == _filter.value) return
        _filter.value = f
        refresh()
    }

    fun setShowCirisInfrastructure(show: Boolean) {
        _showCirisInfrastructure.value = show
    }

    // ─── Add-Peer sheet actions ─────────────────────────────────────────────

    fun openAddPeerSheet() {
        _addPeerSheet.value = ++sheets
        _addPeerProblem.value = null
    }

    fun closeAddPeerSheet() {
        _addPeerSheet.value = null
        _addPeerInput.value = ""
        _addPeerProblem.value = null
    }

    fun setAddPeerInput(input: String) {
        val out = _addPeerOut.value
        if (out != null && out == _addPeerSheet.value) return // the code on its way is the one that is drawn
        _addPeerInput.value = input
        _addPeerProblem.value = null
    }

    /** Add was pressed: the person is asked first, and what the last add came to is no word on this one. */
    fun askAddPeer() {
        _addPeerProblem.value = null
    }

    /** Sends the code that is drawn, once. Only the confirm sheet's press calls it: an added peer can't be removed. */
    fun submitAddPeer() {
        val from = _addPeerSheet.value ?: return
        val code = _addPeerInput.value.trim()
        if (code.isEmpty() || _addPeerOut.value != null) return
        _addPeerOut.value = from
        _addPeerProblem.value = null
        viewModelScope.launch {
            try {
                val response = apiClient.addPeerFromNodeCode(code)
                PlatformLogger.i(
                    tag,
                    "Add peer ok: keyId=${response.peer.keyId.take(12)}…, alreadyPresent=${response.wasAlreadyPresent}",
                )
                if (_addPeerSheet.value == from) closeAddPeerSheet()
                refresh()
            } catch (e: Exception) {
                ensureActive() // the app let the page go: nobody is left to tell
                PlatformLogger.e(tag, "addPeerFromNodeCode failed: ${errorForLog(e)}")
                val problem = addPeerProblemOf(e)
                if (_addPeerSheet.value == from) _addPeerProblem.value = problem
                if (problem == AddPeerProblem.NotKnown) refresh()
            } finally {
                _addPeerOut.value = null
            }
        }
    }

    companion object {
        /** Trust-state sort priority — lower comes first. */
        private fun trustPriority(t: PeerTrustState): Int = when (t) {
            PeerTrustState.TRUSTED -> 0
            PeerTrustState.UNKNOWN -> 1
            PeerTrustState.UNTRUSTED -> 2
            PeerTrustState.BLOCKED -> 3
        }

        fun sortPeers(peers: List<LocalPeerState>): List<LocalPeerState> =
            peers.sortedWith(
                compareByDescending<LocalPeerState> { it.canonical }
                    .thenBy { trustPriority(it.shownTrust) }
                    .thenByDescending { it.lastSeen?.toEpochMilliseconds() ?: 0L },
            )
    }
}
