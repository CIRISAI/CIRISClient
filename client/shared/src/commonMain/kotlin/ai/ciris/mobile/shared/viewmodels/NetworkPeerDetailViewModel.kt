package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.bundleHas
import ai.ciris.mobile.shared.api.sentenceKeyFor
import ai.ciris.mobile.shared.models.federation.FederationPeerDetailResponse
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerAppearance
import ai.ciris.mobile.shared.models.federation.PeerTrustAnswer
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Drives the Network → Peer Detail sub-screen.
 *
 * One per keyId, kept while the app runs: it outlives the screen, so [load] begins every opening as a new visit.
 *
 * Owns the per-peer detail card (CSD-104) and the local-only appearance editor draft. A trust
 * change or an appearance save is answered with the peer as the device has it, and that is drawn.
 */
class NetworkPeerDetailViewModel(
    apiClient: CIRISApiClient,
    val keyId: String,
    /** The three node calls this screen makes — a seam so the page is testable without a node. */
    private val peers: PeerSidebandApi = PeerSidebandApi.over(apiClient),
) : BaseFederationViewModel(apiClient) {

    override val tag: String = "NetworkPeerDetailVM"

    // ─── Detail ─────────────────────────────────────────────────────────────

    private val _detail = MutableStateFlow<FederationPeerDetailResponse?>(null)
    val detail: StateFlow<FederationPeerDetailResponse?> = _detail.asStateFlow()

    /** Why there is no detail — null while loading or once loaded (CSD-104 §3a.5). */
    private val _detailFailure = MutableStateFlow<PeerDetailFailure?>(null)
    val detailFailure: StateFlow<PeerDetailFailure?> = _detailFailure.asStateFlow()

    // ─── Writes ─────────────────────────────────────────────────────────────

    /**
     * ONE flag for every sideband write — a trust change or an appearance save.
     * They write the same row (`federation.peer_sideband.<key_id>`, a
     * read-modify-write on the node), so a save racing a trust change could
     * write the old trust back. The screen disables both groups on it, and
     * [requestTrust] / [saveAppearance] refuse while it is set.
     */
    private val _writeInFlight = MutableStateFlow(false)
    val writeInFlight: StateFlow<Boolean> = _writeInFlight.asStateFlow()

    private val _writeNote = MutableStateFlow<PeerWriteNote?>(null)

    /** What came of a trust change or an appearance save that did not simply go through: the banner's sentence (CSD-104 `banner`). */
    val writeNote: StateFlow<PeerWriteNote?> = _writeNote.asStateFlow()

    /** Put the banner away, whichever sentence it says (CSD-104 `banner_dismiss`). */
    fun dismissBanner() {
        _writeNote.value = null
    }

    // ─── Trust state ────────────────────────────────────────────────────────

    private val _pendingTrust = MutableStateFlow<PeerTrustState?>(null)
    val pendingTrust: StateFlow<PeerTrustState?> = _pendingTrust.asStateFlow()

    // ─── Appearance editor ──────────────────────────────────────────────────

    private val _appearanceExpanded = MutableStateFlow(false)
    val appearanceExpanded: StateFlow<Boolean> = _appearanceExpanded.asStateFlow()

    private val _appearanceDraft = MutableStateFlow(PeerAppearance())
    val appearanceDraft: StateFlow<PeerAppearance> = _appearanceDraft.asStateFlow()

    private val _appearanceSaving = MutableStateFlow(false)
    val appearanceSaving: StateFlow<Boolean> = _appearanceSaving.asStateFlow()

    // ─── Actions ────────────────────────────────────────────────────────────

    /** Counts the visits: what a change of an earlier one came to is not said in this one. */
    private var visit = 0

    /** The read that is out. A newer one takes its place. */
    private var reading: Job? = null

    /**
     * The screen opened: a new visit (CIRISClient#701). Nothing of the last one is drawn, an open question included,
     * and the peer is asked. A change still on its way is not stopped.
     */
    fun load() {
        visit += 1
        _appearanceExpanded.value = false
        refresh()
    }

    fun refresh() {
        // A retry starts clean: what it shows is what this read produces.
        dismissBanner()
        ask()
    }

    /**
     * Read the peer. The last answer goes first: while this is out nothing of it stands as current, and
     * a read that fails is the page's own state, never a line over the old peer (CSD-104, CSD/5 L3). A question about the
     * peer that is open goes with it; the look the person is writing stays.
     */
    private fun ask() {
        reading?.cancel()
        _loading.value = true
        _detail.value = null
        _detailFailure.value = null
        _pendingTrust.value = null
        reading = viewModelScope.launch {
            try {
                val resp = peers.getFederationPeer(keyId)
                _detail.value = resp
                if (!_appearanceExpanded.value) _appearanceDraft.value = resp.peer.appearance ?: PeerAppearance()
            } catch (e: CancellationException) {
                // Another read has begun: what is drawn is that one's.
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(tag, "getFederationPeer failed: ${e.message}", e)
                _detailFailure.value = peerDetailFailureOf(e)
            }
            _loading.value = false
        }
    }

    /** The device's answer to a change is its newest word on the peer. A read that is out may be older, and is asked again. */
    private fun took(peer: LocalPeerState) {
        if (_loading.value) ask() else _detail.value = _detail.value?.copy(peer = peer)
    }

    /** A change of the visit [asked] that did not simply go through: said while that visit lasts, and read again where the sentence says how the peer stands now. */
    private fun notTaken(note: PeerWriteNote, asked: Int) {
        if (note.readsAgain) ask()
        if (asked == visit) _writeNote.value = note
    }

    /**
     * Apply a trust change. BLOCKED requires confirm-first: the screen
     * stages the change via [requestTrust] which routes through [pendingTrust]
     * for a confirmation dialog; non-BLOCKED states apply directly via
     * [setTrust].
     */
    fun requestTrust(target: PeerTrustState) {
        if (_writeInFlight.value) return
        if (target == PeerTrustState.BLOCKED) {
            _pendingTrust.value = target
        } else {
            setTrust(target)
        }
    }

    fun confirmPendingTrust() {
        val target = _pendingTrust.value ?: return
        _pendingTrust.value = null
        setTrust(target)
    }

    fun cancelPendingTrust() {
        _pendingTrust.value = null
    }

    private fun setTrust(target: PeerTrustState) {
        if (_writeInFlight.value) return
        val asked = visit
        _writeInFlight.value = true
        dismissBanner()
        viewModelScope.launch {
            try {
                val answer = peers.setFederationPeerTrust(keyId, target)
                PlatformLogger.i(tag, "trust set → ${target.wire}, kept=${answer.labelKept}")
                took(answer.peer)
                if (!answer.labelKept && asked == visit) _writeNote.value = PeerWriteNote.LABEL_NOT_KEPT
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(tag, "setFederationPeerTrust failed: ${e.message}", e)
                notTaken(peerWriteNoteOf(e, oneRow = false), asked)
            } finally {
                _writeInFlight.value = false
            }
        }
    }

    fun toggleAppearanceExpanded() {
        _appearanceExpanded.value = !_appearanceExpanded.value
    }

    fun setAppearance(appearance: PeerAppearance) {
        _appearanceDraft.value = appearance
    }

    fun saveAppearance() {
        // Same single write flag as trust: the node's PUTs read-modify-write the whole
        // sideband row, so an overlapping save could write back the old trust.
        if (_writeInFlight.value) return
        val asked = visit
        _writeInFlight.value = true
        _appearanceSaving.value = true
        dismissBanner()
        viewModelScope.launch {
            try {
                val updated = peers.setFederationPeerAppearance(keyId, _appearanceDraft.value)
                PlatformLogger.i(tag, "appearance saved")
                took(updated)
                if (asked == visit) _appearanceExpanded.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(tag, "setFederationPeerAppearance failed: ${e.message}", e)
                notTaken(peerWriteNoteOf(e, oneRow = true), asked)
            } finally {
                _appearanceSaving.value = false
                _writeInFlight.value = false
            }
        }
    }
}

/**
 * What the banner says of a trust change or an appearance save that did not simply go through (CSD-104 section 2): the
 * bundle's sentence. [readsAgain]: the sentence says how the peer stands now, so it is asked.
 */
data class PeerWriteNote(val textKey: String, val readsAgain: Boolean = false) {
    companion object {
        val NO_ANSWER = PeerWriteNote("network.peer_detail.write_no_answer", readsAgain = true)
        val NOT_OWNER = PeerWriteNote("network.peer_detail.write_not_owner")
        val NOT_IN_DIRECTORY = PeerWriteNote("network.peer_detail.write_not_in_directory")
        val FAILED = PeerWriteNote("network.peer_detail.write_failed", readsAgain = true)

        /** Answered, and the word that was chosen is not kept. The answer itself says how the peer stands. */
        val LABEL_NOT_KEPT = PeerWriteNote("network.peer_detail.label_not_kept")
    }
}

/**
 * The sentence for a change that failed, by remedy: the device's own reason where the bundle has a sentence for it, then
 * whose session it is, then the key. No answer, or a 5xx, leaves it unknown whether the change was made (CSD/5 L3): a
 * trust change is several steps on the device. [oneRow]: the change is a single row, so the device's own error, in its
 * own words, is a plain "not saved".
 */
fun peerWriteNoteOf(e: Throwable, oneRow: Boolean, known: (String) -> Boolean = ::bundleHas): PeerWriteNote {
    val no = (e as? AnsweredError)?.refusal ?: e as? NodeRefusal ?: return PeerWriteNote.NO_ANSWER
    val reason = no.reasonId?.let(::sentenceKeyFor)
    return when {
        reason != null && known(reason) -> PeerWriteNote(reason)
        no.statusCode == 401 || no.statusCode == 403 -> PeerWriteNote.NOT_OWNER
        no.statusCode == 404 && (no.detail == KEY_NOT_IN_DIRECTORY || no.reasonId == KEY_NOT_IN_DIRECTORY) -> PeerWriteNote.NOT_IN_DIRECTORY
        isNoAnswer(no) && !(oneRow && no.detail != null) -> PeerWriteNote.NO_ANSWER
        else -> PeerWriteNote.FAILED
    }
}

/** The node's error id that means "no such key", on a write. */
private const val KEY_NOT_IN_DIRECTORY = "PEER_NOT_FOUND"

/** Why the peer detail has no peer to show. */
sealed interface PeerDetailFailure {
    /** `404 {"error":"peer not found"}` — the key is not in this node's directory. */
    data object NotFound : PeerDetailFailure

    /** A 401 or 403: only this device's owner sees its peers. An answer, never a failed read. [textKey] says why. */
    data class Refused(val textKey: String) : PeerDetailFailure

    /** No answer, or one that says it failed. What was thrown names the key and the status, so it goes to the log alone. */
    data object Failed : PeerDetailFailure
}

fun peerDetailFailureOf(e: Throwable): PeerDetailFailure {
    // The answer's own status, never its text: the message carries the key id, and a key may hold "404".
    val status = (e as? ai.ciris.mobile.shared.api.AnsweredError)?.status ?: (e as? NodeRefusal)?.statusCode
    // The route has existed since the peer card was built, so a 404 is the key, not the route.
    if (status == 404) return PeerDetailFailure.NotFound
    return when (val f = ai.ciris.mobile.shared.ui.screens.ReadFailure.of(e)) {
        is ai.ciris.mobile.shared.ui.screens.ReadFailure.Refused -> PeerDetailFailure.Refused(f.textKey)
        else -> PeerDetailFailure.Failed
    }
}

/**
 * The node calls the peer detail makes, as an interface. [CIRISApiClient] is
 * concrete and builds its own HTTP client per call, so this is the seam the
 * view-model tests fake — the same shape `ApprovalsApi` gives the WA screen.
 */
interface PeerSidebandApi {
    suspend fun getFederationPeer(keyId: String): FederationPeerDetailResponse
    suspend fun setFederationPeerTrust(keyId: String, trust: PeerTrustState): PeerTrustAnswer
    suspend fun setFederationPeerAppearance(keyId: String, appearance: PeerAppearance): LocalPeerState

    companion object {
        fun over(api: CIRISApiClient): PeerSidebandApi = object : PeerSidebandApi {
            override suspend fun getFederationPeer(keyId: String) = api.getFederationPeer(keyId)
            override suspend fun setFederationPeerTrust(keyId: String, trust: PeerTrustState) =
                api.setFederationPeerTrust(keyId, trust)
            override suspend fun setFederationPeerAppearance(keyId: String, appearance: PeerAppearance) =
                api.setFederationPeerAppearance(keyId, appearance)
        }
    }
}

/**
 * True when a write got no answer: not a node reply at all (timeout, dropped
 * connection), or a 5xx with no refusal id. A [NodeRefusal] with an id, or a
 * 4xx, is the node saying no — a refusal, not "not known".
 */
fun isNoAnswer(e: Throwable): Boolean {
    val r = e as? NodeRefusal ?: return true
    return r.reasonId == null && r.statusCode >= 500
}
