package ai.ciris.mobile.shared.viewmodels.federation

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.federation.FederationContentResponse
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.viewmodels.BaseFederationViewModel
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.readingOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

/**
 * 2-step UX state for the content-fetch flow.
 *
 *  - [PICK_PEER]: list/search peers and pick one. The flat directory model
 *    (one peer at a time) maps to the backend requirement that
 *    ``peer_key_id`` is required on every fetch.
 *  - [FETCH]: enter content_id + timeout and POST. Stays in this step
 *    after a successful fetch so the result can be inspected.
 */
enum class ContentStep { PICK_PEER, FETCH }

/**
 * VM for the Network → Content sub-screen.
 *
 * Two-phase flow because Edge has no global content directory; the
 * caller must always pick a candidate holder before issuing the fetch.
 * [loadPeers] is idempotent and re-runnable from the picker; [selectPeer]
 * + [backToPicker] move between steps.
 *
 * Each of its two reads has a state of its own (CSD-047): the peers' on the
 * first step, the fetch's on the second. Validation is client-side first
 * ([validateContentId]) so the user gets fast feedback on the SHA-256 hash form.
 */
class NetworkContentViewModel(
    apiClient: CIRISApiClient,
) : BaseFederationViewModel(apiClient) {

    override val tag: String = "NetworkContentVM"

    // ─── Step / peer state ───────────────────────────────────────────────────

    private val _step = MutableStateFlow(ContentStep.PICK_PEER)
    val step: StateFlow<ContentStep> = _step.asStateFlow()

    private val _peers = MutableStateFlow<Reading<List<LocalPeerState>>>(Reading.Idle)
    val peers: StateFlow<Reading<List<LocalPeerState>>> = _peers.asStateFlow()

    private var peerRead: Job? = null

    private val _peerSearch = MutableStateFlow("")
    val peerSearch: StateFlow<String> = _peerSearch.asStateFlow()

    private val _selectedPeer = MutableStateFlow<LocalPeerState?>(null)
    val selectedPeer: StateFlow<LocalPeerState?> = _selectedPeer.asStateFlow()

    // ─── Step 2 fetch state ──────────────────────────────────────────────────

    private val _contentIdInput = MutableStateFlow("")
    val contentIdInput: StateFlow<String> = _contentIdInput.asStateFlow()

    private val _timeoutMs = MutableStateFlow(5_000)
    val timeoutMs: StateFlow<Int> = _timeoutMs.asStateFlow()

    /** What came of the last fetch, which is about the content id and the peer it was asked for (CSD/5 L11). */
    private val _content = MutableStateFlow<Reading<FederationContentResponse>>(Reading.Idle)
    val content: StateFlow<Reading<FederationContentResponse>> = _content.asStateFlow()

    private var fetchJob: Job? = null

    // ─── Public actions ──────────────────────────────────────────────────────

    /** Asks for the peers anew: nothing of an earlier list stays drawn while it is out, or after it failed. */
    fun loadPeers() {
        peerRead?.cancel()
        _peers.value = Reading.Pending
        peerRead = viewModelScope.launch {
            _peers.value = readingOf { apiClient.listFederationPeers().peers }.servedEverywhere()
        }
    }

    fun setPeerSearch(q: String) {
        _peerSearch.value = q
    }

    fun selectPeer(peer: LocalPeerState) {
        letGoOfContent()
        _selectedPeer.value = peer
        _step.value = ContentStep.FETCH
    }

    fun backToPicker() {
        _step.value = ContentStep.PICK_PEER
    }

    fun setContentId(s: String) {
        val typed = s.trim()
        if (typed == _contentIdInput.value) return
        letGoOfContent()
        _contentIdInput.value = typed
    }

    /** The question changed: what the last fetch came to says nothing about the new one, and one still out is not drawn. */
    private fun letGoOfContent() {
        fetchJob?.cancel()
        _content.value = Reading.Idle
    }

    fun setTimeout(ms: Int) {
        // Clamp to the backend's accepted range [1, 300_000] — the slider
        // also clamps but we mirror server-side so direct callers don't
        // get a 422.
        _timeoutMs.value = ms.coerceIn(1_000, 30_000)
    }

    fun fetch() {
        val peer = _selectedPeer.value ?: return
        val cid = _contentIdInput.value
        if (!validateContentId(cid)) return
        // A tap while a fetch is in flight is the same tap twice: the button
        // disables itself, but its automation handler and any other caller do
        // not, so the guard lives here — one POST per fetch, atomically.
        val before = _content.value
        if (before == Reading.Pending || !_content.compareAndSet(expect = before, update = Reading.Pending)) return
        fetchJob = viewModelScope.launch {
            _content.value = fetchReading {
                apiClient.fetchFederationContent(contentId = cid, peerKeyId = peer.keyId, timeoutMs = _timeoutMs.value)
            }
        }
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    companion object {
        private val HEX64_REGEX = Regex("^[0-9a-fA-F]{64}$")
    }

    /** Validate a SHA-256 content id (64-hex). */
    fun validateContentId(s: String): Boolean = HEX64_REGEX.matches(s)
}

/** The peers a search leaves: the ones whose key id or alias holds [search]. */
internal fun peersMatching(peers: List<LocalPeerState>, search: String): List<LocalPeerState> {
    val q = search.trim().lowercase()
    if (q.isEmpty()) return peers
    return peers.filter { peer ->
        peer.keyId.lowercase().contains(q) ||
            (peer.aliasOverride?.lowercase()?.contains(q) == true)
    }
}

/**
 * One fetch, with what the device says of the peer it asked told apart from the device's own answers: a peer without the
 * bytes, and one that did not answer, are a no to this fetch, whatever status carries them (CSD-047 `content`).
 */
internal suspend fun fetchReading(ask: suspend () -> FederationContentResponse): Reading<FederationContentResponse> {
    var said: String? = null
    val reading = readingOf {
        try {
            ask()
        } catch (e: AnsweredError) {
            said = SAID_OF_THE_PEER[e.refusal.detail]
            throw e
        }
    }
    return said?.let { Reading.NotAnswered(ReadFailure.Refused(it)) } ?: reading
}

/** The sentence for each `error` that says something of the peer. */
internal val SAID_OF_THE_PEER = mapOf(
    "CONTENT_MISS" to "network.content.error.not_found",
    "FETCH_FAILED" to "network.content.error.not_answered",
)
