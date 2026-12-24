package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.FederationPeerDetailResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerSASResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerSASUpdateResponse
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerAppearance
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Drives the Network → Peer Detail sub-screen.
 *
 * Lives as long as the screen does — recreated for each visited keyId.
 *
 * Owns the per-peer detail card, the SAS verification ceremony (CSD-104), and
 * the local-only appearance editor draft. Trust changes and appearance saves
 * round-trip through the API and reload the detail on success.
 */
class NetworkPeerDetailViewModel(
    apiClient: CIRISApiClient,
    val keyId: String,
    /** The five node calls this screen makes — a seam so the ceremony is testable without a node. */
    private val peers: PeerSidebandApi = PeerSidebandApi.over(apiClient),
) : BaseFederationViewModel(apiClient) {

    override val tag: String = "NetworkPeerDetailVM"

    // ─── Detail ─────────────────────────────────────────────────────────────

    private val _detail = MutableStateFlow<FederationPeerDetailResponse?>(null)
    val detail: StateFlow<FederationPeerDetailResponse?> = _detail.asStateFlow()

    /** Why there is no detail — null while loading or once loaded (CSD-104 §3a.5). */
    private val _detailFailure = MutableStateFlow<PeerDetailFailure?>(null)
    val detailFailure: StateFlow<PeerDetailFailure?> = _detailFailure.asStateFlow()

    // ─── SAS ceremony (CSD-104) ─────────────────────────────────────────────

    private val _sasRead = MutableStateFlow<SasRead>(SasRead.Loading)
    val sasRead: StateFlow<SasRead> = _sasRead.asStateFlow()

    /** The outcome whose ConfirmSheet is open, or null. */
    private val _pendingOutcome = MutableStateFlow<SasOutcome?>(null)
    val pendingOutcome: StateFlow<SasOutcome?> = _pendingOutcome.asStateFlow()

    /**
     * ONE flag for every sideband write — a SAS outcome or a manual trust
     * change. They write the same row (`federation.peer_sideband.<key_id>`,
     * a read-modify-write on the node), so a manual TRUSTED racing a
     * mismatch's UNTRUSTED would let the later one win by accident. The screen
     * disables both groups on it, and [requestOutcome] / [requestTrust] refuse
     * while it is set.
     */
    private val _writeInFlight = MutableStateFlow(false)
    val writeInFlight: StateFlow<Boolean> = _writeInFlight.asStateFlow()

    /**
     * The last recorded (or refused) outcome. A MISMATCH stays here until the
     * screen is left: it is a safety event, and a result that vanished on the
     * next refresh would read as "nothing happened".
     */
    private val _lastOutcome = MutableStateFlow<SasOutcomeResult?>(null)
    val lastOutcome: StateFlow<SasOutcomeResult?> = _lastOutcome.asStateFlow()

    /** The persistent danger warning: a mismatch was recorded on this visit. */
    private val _recordedMismatch = MutableStateFlow(false)
    val recordedMismatch: StateFlow<Boolean> = _recordedMismatch.asStateFlow()

    /**
     * A write got no answer (timeout, 5xx, dropped connection): the node may or
     * may not have applied it. Drawn as "not known", never as a refusal, and the
     * peer is re-read so the screen shows what the node says.
     */
    private val _writeNoAnswer = MutableStateFlow(false)
    val writeNoAnswer: StateFlow<Boolean> = _writeNoAnswer.asStateFlow()

    /** Put the banner away, whichever sentence it says (CSD-104 `banner_dismiss`). */
    fun dismissBanner() {
        _error.value = null
        _writeNoAnswer.value = false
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

    fun load() {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            // A retry starts clean: the error it shows is the one this read produces.
            dismissBanner()
            try {
                val resp = peers.getFederationPeer(keyId)
                _detail.value = resp
                _detailFailure.value = null
                _appearanceDraft.value = resp.peer.appearance ?: PeerAppearance()
            } catch (e: Exception) {
                PlatformLogger.e(tag, "getFederationPeer failed: ${e.message}", e)
                if (_detail.value == null) {
                    _detailFailure.value = peerDetailFailureOf(e)
                } else {
                    // A refresh over a loaded peer keeps what was read and says it failed.
                    _error.value = e.message ?: e::class.simpleName
                }
            } finally {
                _loading.value = false
            }
            loadSas()
        }
    }

    /**
     * Read the code and the recorded outcome. The read is unauthenticated and a
     * pure function of two public keys (`src/federation_peers.rs:837-839`), so
     * it is safe to issue on open; a failure is classified, never a spinner.
     */
    private suspend fun loadSas() {
        // Unconditional: the answer on screen is the one read before the write, and
        // must not stand as current while the re-read is in flight.
        _sasRead.value = SasRead.Loading
        _sasRead.value = try {
            SasRead.Ready(peers.getFederationPeerSAS(keyId))
        } catch (e: Exception) {
            PlatformLogger.e(tag, "getFederationPeerSAS failed: ${e.message}", e)
            sasReadFailureOf(e)
        }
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
        viewModelScope.launch {
            _writeInFlight.value = true
            _error.value = null
            _writeNoAnswer.value = false
            try {
                val updated = peers.setFederationPeerTrust(keyId, target)
                PlatformLogger.i(tag, "trust set → ${target.wire} for $keyId")
                // Patch the local detail with the updated peer state.
                _detail.value = _detail.value?.copy(peer = updated)
            } catch (e: Exception) {
                val msg = e.message ?: e::class.simpleName ?: "unknown error"
                PlatformLogger.e(tag, "setFederationPeerTrust failed: $msg", e)
                if (isNoAnswer(e)) {
                    _writeNoAnswer.value = true
                    rereadPeerAfterNoAnswer(refreshDraft = false)
                } else {
                    _error.value = msg
                }
            } finally {
                _writeInFlight.value = false
            }
        }
    }

    // ─── SAS outcome: request → ConfirmSheet → record ───────────────────────

    /** Open the ConfirmSheet for [outcome]. Nothing is written until [confirmOutcome]. */
    fun requestOutcome(outcome: SasOutcome) {
        if (_writeInFlight.value) return
        _pendingOutcome.value = outcome
    }

    /** Close the sheet. Writes nothing — backing out is not a mismatch. */
    fun cancelOutcome() {
        _pendingOutcome.value = null
    }

    fun confirmOutcome() {
        val outcome = _pendingOutcome.value ?: return
        _pendingOutcome.value = null
        if (_writeInFlight.value) return
        viewModelScope.launch {
            _writeInFlight.value = true
            try {
                val result = recordSasOutcome(outcome, currentTrust = _detail.value?.peer?.trust) { write ->
                    when (write) {
                        is PeerWrite.Sas -> peers.setFederationPeerSASVerified(keyId, write.verified)
                        is PeerWrite.Trust -> {
                            val updated = peers.setFederationPeerTrust(keyId, write.trust)
                            _detail.value = _detail.value?.copy(peer = updated)
                        }
                    }
                }
                PlatformLogger.i(tag, "SAS outcome ${outcome.name} for $keyId → $result")
                _lastOutcome.value = result
                _recordedMismatch.value = mismatchWarningAfter(_recordedMismatch.value, result)
            } finally {
                _writeInFlight.value = false
            }
            loadSas()
        }
    }

    /** Read the peer again after a write that got no answer, and show what the node says. */
    private suspend fun rereadPeerAfterNoAnswer(refreshDraft: Boolean) {
        try {
            val resp = peers.getFederationPeer(keyId)
            _detail.value = resp
            _detailFailure.value = null
            if (refreshDraft) _appearanceDraft.value = resp.peer.appearance ?: PeerAppearance()
        } catch (e: Exception) {
            // The re-read failed too: the screen keeps what it had and still says it is not known.
            PlatformLogger.e(tag, "re-read after no answer failed: ${e.message}", e)
        }
    }

    private suspend fun rereadAppearanceAfterNoAnswer() = rereadPeerAfterNoAnswer(refreshDraft = true)

    fun toggleAppearanceExpanded() {
        _appearanceExpanded.value = !_appearanceExpanded.value
    }

    fun setAppearance(appearance: PeerAppearance) {
        _appearanceDraft.value = appearance
    }

    fun saveAppearance() {
        // Same single write flag as trust and outcomes: the node's PUTs read-modify-write
        // the whole sideband row, so an overlapping save could write back the old trust.
        if (_writeInFlight.value) return
        viewModelScope.launch {
            _writeInFlight.value = true
            _appearanceSaving.value = true
            _error.value = null
            _writeNoAnswer.value = false
            try {
                val updated = peers.setFederationPeerAppearance(keyId, _appearanceDraft.value)
                PlatformLogger.i(tag, "appearance saved for $keyId")
                _detail.value = _detail.value?.copy(peer = updated)
                _appearanceExpanded.value = false
            } catch (e: Exception) {
                val msg = e.message ?: e::class.simpleName ?: "unknown error"
                PlatformLogger.e(tag, "setFederationPeerAppearance failed: $msg", e)
                if (isNoAnswer(e)) {
                    _writeNoAnswer.value = true
                    rereadAppearanceAfterNoAnswer()
                } else {
                    _error.value = ai.ciris.mobile.shared.api.declinedBecause(e) ?: msg
                }
            } finally {
                _appearanceSaving.value = false
                _writeInFlight.value = false
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════════
// CSD-104 — the SAS ceremony, as pure rules (tested in NetworkPeerDetailSasTest)
// ═══════════════════════════════════════════════════════════════════════════

/** Why the peer detail has no peer to show. */
sealed interface PeerDetailFailure {
    /** `404 {"error":"peer not found"}` — the key is not in this node's directory. */
    data object NotFound : PeerDetailFailure

    /** A 401 or 403: only this device's owner sees its peers. An answer, never a failed read. [textKey] says why. */
    data class Refused(val textKey: String) : PeerDetailFailure
    data class Failed(val detail: String?) : PeerDetailFailure
}

fun peerDetailFailureOf(e: Throwable): PeerDetailFailure {
    // The answer's own status, never its text: the message carries the key id, and a key may hold "404".
    val status = (e as? ai.ciris.mobile.shared.api.AnsweredError)?.status ?: (e as? NodeRefusal)?.statusCode
    // The route has existed since the peer card was built, so a 404 is the key, not the route.
    if (status == 404) return PeerDetailFailure.NotFound
    return when (val f = ai.ciris.mobile.shared.ui.screens.ReadFailure.of(e)) {
        is ai.ciris.mobile.shared.ui.screens.ReadFailure.Refused -> PeerDetailFailure.Refused(f.textKey)
        else -> PeerDetailFailure.Failed(e.message ?: e::class.simpleName)
    }
}

/** What reading the code produced. Error and "nothing to compare" never look alike. */
sealed interface SasRead {
    data object Loading : SasRead
    data class Ready(val sas: FederationPeerSASResponse) : SasRead {
        /** True only for a recorded `verified: true` — null (never recorded) is not verified. */
        val verified: Boolean get() = sas.verified == true
    }
    /**
     * 404 `PEER_SAS_UNAVAILABLE` / `PEER_NOT_FOUND`: the node answered, and the
     * key is not in its directory (an announced-but-unadmitted key is listed,
     * `src/federation_peers.rs:461-500`, and has nothing to compare against).
     */
    data object NotInDirectory : SasRead
    /** A 404 with no error id: this node predates the route (ciris-server < 0.5.115). */
    data class RouteAbsent(val detail: String?) : SasRead
    data class Failed(val detail: String?) : SasRead
}

/** The node's error ids that mean "no such key", on the read and on the write. */
private val KEY_NOT_IN_DIRECTORY = setOf("PEER_SAS_UNAVAILABLE", "PEER_NOT_FOUND")

fun sasReadFailureOf(e: Throwable): SasRead {
    val refusal = e as? NodeRefusal
    return when {
        refusal == null -> SasRead.Failed(e.message ?: e::class.simpleName)
        refusal.statusCode == 404 && refusal.detail in KEY_NOT_IN_DIRECTORY -> SasRead.NotInDirectory
        refusal.statusCode == 404 && refusal.detail == null && refusal.reasonId == null -> SasRead.RouteAbsent(refusal.message)
        else -> SasRead.Failed(refusal.detail ?: refusal.message)
    }
}

/**
 * The three answers a person can give after comparing codes. Backing out of
 * the sheet is not one of them: it writes nothing.
 */
enum class SasOutcome { MATCH, MISMATCH, WITHDRAW }

/** One sideband write the node is asked to make. */
sealed interface PeerWrite {
    data class Sas(val verified: Boolean) : PeerWrite
    data class Trust(val trust: PeerTrustState) : PeerWrite
}

/**
 * What each outcome writes, in order, given the peer's current standing.
 *
 * MISMATCH is not WITHDRAW. Both clear the verification, because the node
 * has no separate mismatch record (CIRISServer#684). A mismatch also stops
 * trusting the key, and it does that FIRST: if only one write lands, the
 * protective one should be the one that does. On a peer the owner has
 * already BLOCKED there is no protective write to make — UNTRUSTED is the
 * weaker state, and writing it would loosen a decision the owner made
 * deliberately — so the mismatch clears the check and leaves the block alone.
 */
fun SasOutcome.writes(currentTrust: PeerTrustState? = null): List<PeerWrite> = when (this) {
    SasOutcome.MATCH -> listOf(PeerWrite.Sas(verified = true))
    SasOutcome.MISMATCH ->
        if (currentTrust == PeerTrustState.BLOCKED) listOf(PeerWrite.Sas(verified = false))
        else listOf(PeerWrite.Trust(PeerTrustState.UNTRUSTED), PeerWrite.Sas(verified = false))
    SasOutcome.WITHDRAW -> listOf(PeerWrite.Sas(verified = false))
}

/** Why a write was refused — each has a different remedy. */
enum class SasWriteRefusal { NOT_OWNER, NOT_IN_DIRECTORY, ROUTE_ABSENT, FAILED }

fun sasWriteRefusalOf(e: Throwable): SasWriteRefusal {
    val refusal = e as? NodeRefusal ?: return SasWriteRefusal.FAILED
    return when {
        refusal.statusCode == 401 || refusal.statusCode == 403 -> SasWriteRefusal.NOT_OWNER
        refusal.statusCode == 404 && refusal.detail in KEY_NOT_IN_DIRECTORY -> SasWriteRefusal.NOT_IN_DIRECTORY
        refusal.statusCode == 404 -> SasWriteRefusal.ROUTE_ABSENT
        else -> SasWriteRefusal.FAILED
    }
}

sealed interface SasOutcomeResult {
    val outcome: SasOutcome
    data class Recorded(override val outcome: SasOutcome) : SasOutcomeResult
    /** [applied] landed before [failedAt] was refused; nothing after it was tried. */
    data class Refused(
        override val outcome: SasOutcome,
        val applied: List<PeerWrite>,
        val failedAt: PeerWrite,
        val reason: SasWriteRefusal,
        val detail: String?,
    ) : SasOutcomeResult
}

/** Apply an outcome's writes in order; the first refusal stops the run and is reported, never swallowed. */
suspend fun recordSasOutcome(
    outcome: SasOutcome,
    currentTrust: PeerTrustState? = null,
    apply: suspend (PeerWrite) -> Unit,
): SasOutcomeResult {
    val applied = mutableListOf<PeerWrite>()
    for (w in outcome.writes(currentTrust)) {
        try {
            apply(w)
        } catch (e: Exception) {
            val detail = (e as? NodeRefusal)?.detail ?: e.message
            return SasOutcomeResult.Refused(outcome, applied.toList(), w, sasWriteRefusalOf(e), detail)
        }
        applied += w
    }
    return SasOutcomeResult.Recorded(outcome)
}

/** "482915" → "482 915": a six-digit code read aloud in two halves. Anything else is shown as sent. */
fun sasDigitsGrouped(digits: String): String =
    if (digits.length == 6 && digits.all { it.isDigit() }) digits.substring(0, 3) + " " + digits.substring(3) else digits

/**
 * The node calls the peer detail makes, as an interface. [CIRISApiClient] is
 * concrete and builds its own HTTP client per call, so this is the seam the
 * view-model tests fake — the same shape `ApprovalsApi` gives the WA screen.
 */
interface PeerSidebandApi {
    suspend fun getFederationPeer(keyId: String): FederationPeerDetailResponse
    suspend fun getFederationPeerSAS(keyId: String): FederationPeerSASResponse
    suspend fun setFederationPeerSASVerified(keyId: String, verified: Boolean): FederationPeerSASUpdateResponse
    suspend fun setFederationPeerTrust(keyId: String, trust: PeerTrustState): LocalPeerState
    suspend fun setFederationPeerAppearance(keyId: String, appearance: PeerAppearance): LocalPeerState

    companion object {
        fun over(api: CIRISApiClient): PeerSidebandApi = object : PeerSidebandApi {
            override suspend fun getFederationPeer(keyId: String) = api.getFederationPeer(keyId)
            override suspend fun getFederationPeerSAS(keyId: String) = api.getFederationPeerSAS(keyId)
            override suspend fun setFederationPeerSASVerified(keyId: String, verified: Boolean) =
                api.setFederationPeerSASVerified(keyId, verified)
            override suspend fun setFederationPeerTrust(keyId: String, trust: PeerTrustState) =
                api.setFederationPeerTrust(keyId, trust)
            override suspend fun setFederationPeerAppearance(keyId: String, appearance: PeerAppearance) =
                api.setFederationPeerAppearance(keyId, appearance)
        }
    }
}

/**
 * Whether the persistent mismatch warning stands after [result].
 *
 * A recorded mismatch is a safety event and is kept SEPARATELY from the last
 * outcome: a later refused Match landed nothing corrective, so replacing the
 * warning with that refusal would make the danger vanish on a failed write.
 * Only a recorded MATCH supersedes it — the person compared again and the
 * codes agreed. A withdrawal says nothing about the key, so it keeps it.
 */
fun mismatchWarningAfter(current: Boolean, result: SasOutcomeResult): Boolean = when {
    result !is SasOutcomeResult.Recorded -> current
    result.outcome == SasOutcome.MISMATCH -> true
    result.outcome == SasOutcome.MATCH -> false
    else -> current
}

/** The line "your node has stopped trusting it" is true only while the key is untrusted or blocked. */
fun mismatchUntrustedLineShown(recordedMismatch: Boolean, trust: PeerTrustState?): Boolean =
    recordedMismatch && (trust == PeerTrustState.UNTRUSTED || trust == PeerTrustState.BLOCKED)

/** The half-failed-write sentence: the untrust landed, and the key is still untrusted or blocked. */
fun partialWriteLineShown(result: SasOutcomeResult?, trust: PeerTrustState?): Boolean =
    result is SasOutcomeResult.Refused &&
        result.applied.any { it is PeerWrite.Trust } &&
        (trust == PeerTrustState.UNTRUSTED || trust == PeerTrustState.BLOCKED)

/** A mismatch on a blocked key only withdraws the check; the block stays, so the sheet must not say "Untrusted". */
fun mismatchSheetKeepsBlock(trust: PeerTrustState?): Boolean = trust == PeerTrustState.BLOCKED

/**
 * True when a write got no answer: not a node reply at all (timeout, dropped
 * connection), or a 5xx with no refusal id. A [NodeRefusal] with an id, or a
 * 4xx, is the node saying no — a refusal, not "not known".
 */
fun isNoAnswer(e: Throwable): Boolean {
    val r = e as? NodeRefusal ?: return true
    return r.reasonId == null && r.statusCode >= 500
}
