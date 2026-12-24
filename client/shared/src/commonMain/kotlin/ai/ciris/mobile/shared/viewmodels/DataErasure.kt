package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.DeletionProof
import ai.ciris.mobile.shared.models.DeletionSigningKey
import ai.ciris.mobile.shared.models.DeletionVerification
import ai.ciris.mobile.shared.models.ErasureFailure
import ai.ciris.mobile.shared.models.ErasureOutcome
import ai.ciris.mobile.shared.models.ProofParse
import ai.ciris.mobile.shared.models.TraceErasureResult
import ai.ciris.mobile.shared.models.outcome
import ai.ciris.mobile.shared.models.parseDeletionProof
import ai.ciris.mobile.shared.models.proofKeyIsNotCurrent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The erasure and receipt halves of the Data card (FSD/CSD/CSD-039 §3, §6).
 *
 * Not a second screen: the Data card already owns erasure (the lens-trace
 * delete, the account reset, the key wipe). This is the state for the two acts
 * it did not have — erasing an agent's traces ON THIS NODE, and checking a
 * deletion receipt the agent signed — held apart from [DataManagementViewModel]
 * only so it can be tested without a live [CIRISApiClient].
 */
interface DataErasureBackend {
    suspend fun eraseAgentTraces(agentIdHash: String, reason: String): TraceErasureResult
    suspend fun deletionSigningKey(): DeletionSigningKey
    suspend fun deletionPublicKey(keyId: String): String
    suspend fun verifyDeletionProof(proof: DeletionProof): DeletionVerification
}

/** The production backend: node calls to the node, receipt calls to the agent. */
class ApiDataErasureBackend(private val api: CIRISApiClient) : DataErasureBackend {
    override suspend fun eraseAgentTraces(agentIdHash: String, reason: String) = api.eraseAgentTraces(agentIdHash, reason)
    override suspend fun deletionSigningKey() = api.getDeletionSigningKey()
    override suspend fun deletionPublicKey(keyId: String) = api.getDeletionPublicKey(keyId)
    override suspend fun verifyDeletionProof(proof: DeletionProof) = api.verifyDeletionProof(proof)
}

/** The trace-erasure act, from idle to what the node reported. */
sealed interface TraceErasureState {
    data object Idle : TraceErasureState
    data object Working : TraceErasureState

    /** The node answered. [outcome] decides the words; "done" is only [ErasureOutcome.Erased]. */
    data class Answered(val result: TraceErasureResult, val outcome: ErasureOutcome) : TraceErasureState
    data class Failed(val failure: ErasureFailure) : TraceErasureState
}

/** The agent's signing key for receipts. */
sealed interface ReceiptKeyState {
    data object Loading : ReceiptKeyState

    /** [publicKeyB64] is null when the key id read but the `.pub` download did not. */
    data class Loaded(val key: DeletionSigningKey, val publicKeyB64: String?) : ReceiptKeyState
    data class Failed(val failure: ErasureFailure) : ReceiptKeyState
}

/** Checking one receipt. */
sealed interface ReceiptCheckState {
    data object Idle : ReceiptCheckState
    data class Unreadable(val why: String) : ReceiptCheckState
    data class Working(val proof: DeletionProof) : ReceiptCheckState

    /**
     * The agent answered. [keyNotCurrent]: the proof names a key other than the
     * agent's current one, and the agent checks only against the current one — so
     * an invalid verdict here may mean "signed before a rotation", not "forged".
     */
    data class Checked(
        val proof: DeletionProof,
        val verdict: DeletionVerification,
        val keyNotCurrent: Boolean,
    ) : ReceiptCheckState
    data class Failed(val proof: DeletionProof, val failure: ErasureFailure) : ReceiptCheckState
}

/**
 * What the erase field may hold before the person types (CSD-039, `lens-identifier-from-this-device`).
 *
 * With an AI assistant the field means the AI assistant's trace id. A node before 0.7.6 answers
 * `GET /v1/my-data/lens-identifier` itself with THIS DEVICE's record, which is not that id. The AI assistant's record
 * is recognisable: it carries `federation_consents`, and the device's never does. So the field is pre-filled only from
 * a record that carries it; with an AI assistant and a record without it, nothing is pre-filled, the screen says the
 * AI assistant's id could not be read from this device, and the device's id is [refusedId]: never sent.
 */
data class ErasePrefill(
    /** The id to pre-fill, or null. */
    val id: String? = null,
    /** An AI assistant is present and its id could not be read from this device: the person types it. */
    val assistantIdUnread: Boolean = false,
    /** The device's own id while an AI assistant is present: an erase is never sent for it. */
    val refusedId: String? = null,
)

fun erasePrefill(hasAgent: Boolean, lens: ai.ciris.mobile.shared.api.LensIdentifierData?): ErasePrefill = when {
    // Node-only: the node's own id files no traces, and nothing is pre-filled (as before).
    !hasAgent || lens == null -> ErasePrefill()
    lens.federationConsentsPresent && lens.agentIdHash.isNotBlank() -> ErasePrefill(id = lens.agentIdHash)
    else -> ErasePrefill(assistantIdUnread = true, refusedId = lens.agentIdHash.takeIf { it.isNotBlank() })
}

class DataErasureController(
    private val backend: DataErasureBackend,
    private val scope: CoroutineScope,
    /**
     * Read the page again (the counters) when an erase got NO answer: the node may
     * have erased, and "nothing is known to have been erased" must be followed by
     * what the page now says, not left standing (CSD-039 gap erase-no-answer-not-reread).
     */
    private val rereadAfterErase: suspend () -> Unit = {},
) {
    private val _traceErasure = MutableStateFlow<TraceErasureState>(TraceErasureState.Idle)
    val traceErasure: StateFlow<TraceErasureState> = _traceErasure.asStateFlow()

    private val _receiptKey = MutableStateFlow<ReceiptKeyState>(ReceiptKeyState.Loading)
    val receiptKey: StateFlow<ReceiptKeyState> = _receiptKey.asStateFlow()

    private val _receiptCheck = MutableStateFlow<ReceiptCheckState>(ReceiptCheckState.Idle)
    val receiptCheck: StateFlow<ReceiptCheckState> = _receiptCheck.asStateFlow()

    /** The key read and the check that are out. A new one, or the end of what it was asked for, ends the one before it. */
    private var keyJob: Job? = null
    private var checkJob: Job? = null

    /**
     * Both fields are mandatory on the node (`federation_admin.rs` ~:505-517), and
     * the node's refusal is the backstop; the button is disabled before that.
     */
    fun canErase(agentIdHash: String, reason: String, refusedId: String? = null): Boolean =
        agentIdHash.isNotBlank() && reason.isNotBlank() && _traceErasure.value !is TraceErasureState.Working &&
            (refusedId == null || agentIdHash.trim() != refusedId.trim())

    /** [refusedId]: the device's own id while an AI assistant is present ([ErasePrefill.refusedId]); never sent. */
    fun eraseAgentTraces(agentIdHash: String, reason: String, refusedId: String? = null) {
        if (!canErase(agentIdHash, reason, refusedId)) return
        _traceErasure.value = TraceErasureState.Working
        scope.launch {
            _traceErasure.value = try {
                val r = backend.eraseAgentTraces(agentIdHash.trim(), reason.trim())
                TraceErasureState.Answered(r, r.outcome())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val failure = ErasureFailure.of(e)
                // No answer (a dropped call, or a 5xx naming no reason): the erase may have run.
                if (isNoAnswer(failure)) {
                    try {
                        rereadAfterErase()
                    } catch (c: CancellationException) {
                        throw c
                    } catch (_: Exception) {
                        // the page says why it could not be read; the erase line stays as it is
                    }
                }
                TraceErasureState.Failed(failure)
            }
        }
    }

    private fun isNoAnswer(f: ErasureFailure): Boolean = when (f) {
        is ErasureFailure.Failed -> true
        is ErasureFailure.Refused -> ai.ciris.mobile.shared.api.noAnswerFor(f.status, f.reasonId)
        is ErasureFailure.NotOnThisHost -> false
    }

    fun clearTraceErasure() {
        if (_traceErasure.value !is TraceErasureState.Working) _traceErasure.value = TraceErasureState.Idle
    }

    /** Read the agent's receipt-signing key. Called only when an agent is attached. */
    fun loadReceiptKey() {
        keyJob?.cancel()
        _receiptKey.value = ReceiptKeyState.Loading
        keyJob = scope.launch {
            _receiptKey.value = try {
                val key = backend.deletionSigningKey()
                val pub = try {
                    backend.deletionPublicKey(key.publicKeyId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                ReceiptKeyState.Loaded(key, pub)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ReceiptKeyState.Failed(ErasureFailure.of(e))
            }
        }
    }

    fun checkReceipt(raw: String) {
        checkJob?.cancel()
        val proof = when (val p = parseDeletionProof(raw)) {
            is ProofParse.Unreadable -> {
                _receiptCheck.value = ReceiptCheckState.Unreadable(p.why)
                return
            }
            is ProofParse.Read -> p.proof
        }
        _receiptCheck.value = ReceiptCheckState.Working(proof)
        val current = (_receiptKey.value as? ReceiptKeyState.Loaded)?.key
        checkJob = scope.launch {
            _receiptCheck.value = try {
                ReceiptCheckState.Checked(proof, backend.verifyDeletionProof(proof), proofKeyIsNotCurrent(proof, current))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ReceiptCheckState.Failed(proof, ErasureFailure.of(e))
            }
        }
    }

    /** The text the verdict was taken over is gone or another one: so is the verdict, and one still out may not land. */
    fun clearReceiptCheck() {
        checkJob?.cancel()
        _receiptCheck.value = ReceiptCheckState.Idle
    }
}
