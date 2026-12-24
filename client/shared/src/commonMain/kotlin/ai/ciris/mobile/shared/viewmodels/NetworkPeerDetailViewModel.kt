package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.bundleHas
import ai.ciris.mobile.shared.api.sentenceKeyFor
import ai.ciris.mobile.shared.models.federation.FederationPeerDetailResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerSASResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerSASUpdateResponse
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerAppearance
import ai.ciris.mobile.shared.models.federation.PeerTrustAnswer
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.errorForLog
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
 * Owns the per-peer detail card, the SAS verification ceremony (CSD-104), and
 * the local-only appearance editor draft. A trust change or an appearance save is answered
 * with the peer as the device has it, and that is drawn.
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

    /** The read that is out: the peer, then the code. A newer one takes its place. */
    private var reading: Job? = null

    /**
     * The screen opened: a new visit (CIRISClient#701). Nothing of the last one is drawn, an open question and the
     * mismatch's warning included, and the peer is asked. A change still on its way is not stopped.
     */
    fun load() {
        visit += 1
        _lastOutcome.value = null
        _recordedMismatch.value = false
        _appearanceExpanded.value = false
        refresh()
    }

    fun refresh() {
        // A retry starts clean: what it shows is what this read produces.
        dismissBanner()
        ask()
    }

    /**
     * Read the peer, then its code. The last answer goes first: while this is out nothing of it stands as current, and
     * a read that fails is the page's own state, never a line over the old peer (CSD-104, CSD/5 L3). A question about the
     * peer that is open goes with it; the look the person is writing stays.
     */
    private fun ask() {
        reading?.cancel()
        _loading.value = true
        _detail.value = null
        _detailFailure.value = null
        _sasRead.value = SasRead.Loading
        _pendingOutcome.value = null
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
                PlatformLogger.e(tag, "getFederationPeer failed: ${errorForLog(e)}")
                _detailFailure.value = peerDetailFailureOf(e)
            }
            _loading.value = false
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.e(tag, "getFederationPeerSAS failed: ${errorForLog(e)}")
            sasReadFailureOf(e)
        }
    }

    /** The code again, after an answer about it was written. A read that is out may be older than the answer: all of it is asked again. */
    private fun askSas() {
        if (reading?.isActive == true) ask()
        else reading = viewModelScope.launch { loadSas() }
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
                PlatformLogger.e(tag, "setFederationPeerTrust failed: ${errorForLog(e)}")
                notTaken(peerWriteNoteOf(e, oneRow = false), asked)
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
        // As the sheet was read: a peer that is blocked stays so.
        val trust = _detail.value?.peer?.trust
        val asked = visit
        _writeInFlight.value = true
        viewModelScope.launch {
            try {
                val result = recordSasOutcome(outcome, currentTrust = trust) { write ->
                    when (write) {
                        is PeerWrite.Sas -> peers.setFederationPeerSASVerified(keyId, write.verified)
                        is PeerWrite.Trust -> took(peers.setFederationPeerTrust(keyId, write.trust).peer)
                    }
                }
                PlatformLogger.i(tag, "SAS outcome ${outcome.name} → ${(result as? SasOutcomeResult.Refused)?.reason ?: "recorded"}")
                if (asked == visit) {
                    _lastOutcome.value = result
                    _recordedMismatch.value = mismatchWarningAfter(_recordedMismatch.value, result)
                }
            } finally {
                _writeInFlight.value = false
            }
            askSas()
        }
    }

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
                PlatformLogger.e(tag, "setFederationPeerAppearance failed: ${errorForLog(e)}")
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
        no.statusCode == 404 && (no.detail in KEY_NOT_IN_DIRECTORY || no.reasonId in KEY_NOT_IN_DIRECTORY) -> PeerWriteNote.NOT_IN_DIRECTORY
        isNoAnswer(no) && !(oneRow && no.detail != null) -> PeerWriteNote.NO_ANSWER
        else -> PeerWriteNote.FAILED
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
        refusal == null -> SasRead.Failed(null)
        refusal.statusCode == 404 && refusal.detail in KEY_NOT_IN_DIRECTORY -> SasRead.NotInDirectory
        refusal.statusCode == 404 && refusal.detail == null && refusal.reasonId == null -> SasRead.RouteAbsent(refusal.message)
        // What the device wrote under a bare status is in the log: it is no sentence for a person.
        else -> SasRead.Failed(null)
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
    suspend fun setFederationPeerTrust(keyId: String, trust: PeerTrustState): PeerTrustAnswer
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
