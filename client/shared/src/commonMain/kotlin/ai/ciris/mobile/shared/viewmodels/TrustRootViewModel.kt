package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.federation.TrustPosture
import ai.ciris.mobile.shared.models.federation.TrustRootAcceptResult
import ai.ciris.mobile.shared.models.federation.TrustRootFailure
import ai.ciris.mobile.shared.models.federation.TrustRootImportResult
import ai.ciris.mobile.shared.models.federation.TrustRootListingDto
import ai.ciris.mobile.shared.models.federation.TrustRootUntrustResult
import ai.ciris.mobile.shared.models.federation.TrustRootView
import ai.ciris.mobile.shared.models.federation.SeedStatements
import ai.ciris.mobile.shared.models.federation.ServedBundleRead
import ai.ciris.mobile.shared.models.federation.servedBundleRead
import ai.ciris.mobile.shared.models.federation.UntrustConsequence
import ai.ciris.mobile.shared.models.federation.seedCharterRoot
import ai.ciris.mobile.shared.models.federation.seedStatements
import ai.ciris.mobile.shared.models.federation.trustPosture
import ai.ciris.mobile.shared.models.federation.trustRootFailure
import ai.ciris.mobile.shared.models.federation.trustRootView
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.untrustConsequence
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The read of `GET /v1/trust-root`. A failure is never an empty listing. */
sealed interface TrustRootRead {
    data object Loading : TrustRootRead
    data class Loaded(val posture: TrustPosture, val roots: List<TrustRootView>) : TrustRootRead
    data class Failed(val failure: TrustRootFailure) : TrustRootRead
}

/** The accord family's version chain, on the Accord card. */
sealed interface FamilyHistoryState {
    data object Loading : FamilyHistoryState
    data class Loaded(val versions: List<ai.ciris.mobile.shared.models.federation.FamilyVersionView>) : FamilyHistoryState
    data class Failed(val failure: TrustRootFailure) : FamilyHistoryState
}

/** Adopting a seed: parse locally, confirm three facts, send, report the two acts apart. */
sealed interface ImportStage {
    data object Idle : ImportStage
    /** The text is not a JSON object, so nothing was sent. */
    data object NotJson : ImportStage
    /** A JSON object, but it lists no signed statements, which are all this device takes (since 0.6): nothing was sent. */
    data object NotASeed : ImportStage
    /**
     * Parsed; waiting on the ConfirmSheet. [charterRoot] is null when the file names none this app can read.
     * [statements] is null for a seed of the 0.5 form, which a 0.5 node installs AND accepts.
     */
    data class Confirming(
        val bundle: JsonElement,
        val charterRoot: String?,
        val familyKeyId: String?,
        val statements: SeedStatements? = null,
    ) : ImportStage
    data object Sending : ImportStage
    data class Done(val result: TrustRootImportResult, val charterRoot: String?) : ImportStage
    data class Failed(val failure: TrustRootFailure) : ImportStage
}

/** Un-trusting one root. */
sealed interface UntrustStage {
    data object Idle : UntrustStage
    data class Confirming(val root: TrustRootView, val consequence: UntrustConsequence) : UntrustStage
    data class Sending(val rootKeyId: String) : UntrustStage
    data class Done(val result: TrustRootUntrustResult) : UntrustStage
    data class Failed(val rootKeyId: String, val failure: TrustRootFailure) : UntrustStage
}

/** Trusting a root again that this device holds and doesn't trust. One step: un-trusting it takes it back. */
sealed interface AcceptStage {
    data object Idle : AcceptStage
    data class Sending(val rootKeyId: String) : AcceptStage
    data class Done(val result: TrustRootAcceptResult) : AcceptStage
    data class Failed(val rootKeyId: String, val failure: TrustRootFailure) : AcceptStage
}

/**
 * Drives **this node's trust root** — the detail reached from the Accord card.
 *
 * The accord family is the default trust root (`GET /v1/trust-root` lists
 * `humanity-accord` first); this is the node's side of it — does its own
 * acceptance reach the root, is the root sound — and the two CC 3.2 levers:
 * adopt a portable seed (`POST /v1/trust-root/import`) and withdraw an
 * acceptance (`DELETE /v1/trust-root/{id}`), with the way back from the second
 * (`POST /v1/trust-root/{id}/accept`, 0.7.7). All of them are loopback-only
 * (CIRISServer#652); off the node's machine every one of them reads as
 * [TrustRootFailure.LoopbackOnly], never as "no roots".
 *
 * Adopt and un-trust go behind a ConfirmSheet the screen draws from [ImportStage.Confirming]
 * and [UntrustStage.Confirming]; nothing is sent until the person confirms.
 */
class TrustRootViewModel(
    private val apiClient: CIRISApiClient,
) : ViewModel() {

    companion object {
        private const val TAG = "TrustRootVM"
        private val lenient = Json { ignoreUnknownKeys = true }

        /**
         * Pure: the pasted/loaded text as a seed ready to confirm, or why it is none. Only a 0.5 node reads a seed that
         * lists no signed statements.
         */
        fun prepareImport(text: String, edition: NodeEdition): ImportStage {
            val element = try {
                lenient.parseToJsonElement(text.trim())
            } catch (_: Exception) {
                return ImportStage.NotJson
            }
            val obj = element as? JsonObject ?: return ImportStage.NotJson
            seedStatements(obj)?.let { return ImportStage.Confirming(element, it.root, it.root, it) }
            if (edition != NodeEdition.EDITION_1) return ImportStage.NotASeed
            val family = (obj["family_key_id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?.takeIf { it.isNotBlank() }
            return ImportStage.Confirming(element, seedCharterRoot(element), family)
        }
    }

    private val _read = MutableStateFlow<TrustRootRead>(TrustRootRead.Loading)
    val read: StateFlow<TrustRootRead> = _read.asStateFlow()

    private val _importStage = MutableStateFlow<ImportStage>(ImportStage.Idle)
    val importStage: StateFlow<ImportStage> = _importStage.asStateFlow()

    private val _untrustStage = MutableStateFlow<UntrustStage>(UntrustStage.Idle)
    val untrustStage: StateFlow<UntrustStage> = _untrustStage.asStateFlow()

    private val _acceptStage = MutableStateFlow<AcceptStage>(AcceptStage.Idle)
    val acceptStage: StateFlow<AcceptStage> = _acceptStage.asStateFlow()

    /** A change is on its way, and no other one starts until it is answered. */
    private val busy get() =
        _importStage.value is ImportStage.Sending || _untrustStage.value is UntrustStage.Sending || _acceptStage.value is AcceptStage.Sending

    /**
     * The genesis this node runs on (`GET /v1/trust-root/lineage-head`, public): its object id, its root and
     * the head of its lineage, for the out-of-band compare. A server from before 0.7 serves its seed at the older route.
     * Absent on a node without either (bare 404) or when it could not be
     * read — no card, never an error over the listing; `409
     * trust_root.bundle_not_in_force` is its own named state.
     */
    private val _servedBundle = MutableStateFlow<ServedBundleRead>(ServedBundleRead.Absent)
    val servedBundle: StateFlow<ServedBundleRead> = _servedBundle.asStateFlow()

    private var reads: List<Job> = emptyList()

    /** The page was opened: what an earlier visit said or left open is over. A change still on its way keeps its line. */
    fun enter() {
        if (_importStage.value !is ImportStage.Sending) _importStage.value = ImportStage.Idle
        if (_untrustStage.value !is UntrustStage.Sending) _untrustStage.value = UntrustStage.Idle
        if (_acceptStage.value !is AcceptStage.Sending) _acceptStage.value = AcceptStage.Idle
        refresh()
    }

    fun refresh() {
        reads.forEach { it.cancel() }
        _read.value = TrustRootRead.Loading
        _servedBundle.value = ServedBundleRead.Absent
        reads = listOf(
            viewModelScope.launch { _servedBundle.value = servedBundleNow() },
            viewModelScope.launch {
                _read.value = try {
                    loaded(apiClient.getTrustRoots())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PlatformLogger.w(TAG, "[refresh] ${errorForLog(e)}")
                    TrustRootRead.Failed(trustRootFailure(e))
                }
            },
        )
    }

    private suspend fun servedBundleNow(): ServedBundleRead = try {
        servedBundleRead(apiClient.getTrustRootLineage())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PlatformLogger.i(TAG, "[refresh] lineage: ${errorForLog(e)}")
        if (trustRootFailure(e) == TrustRootFailure.NotOnThisNode) olderServedBundle() else servedBundleRead(e)
    }

    private suspend fun olderServedBundle(): ServedBundleRead = try {
        servedBundleRead(apiClient.getTrustRootBundle())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PlatformLogger.i(TAG, "[refresh] served bundle: ${errorForLog(e)}")
        servedBundleRead(e)
    }

    /**
     * Which mesh the node is on (conformance `edition`); decides how a verdict is read and what an adopt or an un-trust
     * does there: a 0.5 node accepts the root of a seed it imports, a newer one does not.
     */
    private val _edition = MutableStateFlow(NodeEdition.UNKNOWN)
    val edition: StateFlow<NodeEdition> = _edition.asStateFlow()
    private var lastListing: TrustRootListingDto? = null

    /** Set from the conformance probe; re-reads a loaded listing under the new edition. */
    fun setNodeEdition(edition: NodeEdition) {
        if (edition == _edition.value) return
        _edition.value = edition
        lastListing?.let { if (_read.value is TrustRootRead.Loaded) _read.value = loaded(it) }
    }

    private fun loaded(listing: TrustRootListingDto): TrustRootRead.Loaded {
        lastListing = listing
        return TrustRootRead.Loaded(listing.trustPosture(), listing.roots.map { trustRootView(it, _edition.value) })
    }

    // ── Adopt a seed ────────────────────────────────────────────────────────

    /** Parse the seed and open the confirm. Nothing is sent. */
    fun beginImport(text: String) {
        if (busy) return
        _importStage.value = prepareImport(text, _edition.value)
    }

    fun cancelImport() {
        _importStage.value = ImportStage.Idle
    }

    /** The person confirmed: send the seed verbatim. */
    fun confirmImport(allegianceFrom: String?) {
        val c = _importStage.value as? ImportStage.Confirming ?: return
        _importStage.value = ImportStage.Sending
        viewModelScope.launch {
            _importStage.value = try {
                val res = apiClient.importTrustRoot(c.bundle, allegianceFrom)
                ImportStage.Done(res, c.charterRoot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[confirmImport] ${errorForLog(e)}")
                ImportStage.Failed(trustRootFailure(e))
            }
            refresh()
        }
    }

    // ── Un-trust a root ─────────────────────────────────────────────────────

    fun beginUntrust(root: TrustRootView) {
        if (busy) return
        val roots = (_read.value as? TrustRootRead.Loaded)?.roots.orEmpty()
        _untrustStage.value = UntrustStage.Confirming(root, untrustConsequence(roots, root.rootKeyId))
    }

    fun cancelUntrust() {
        _untrustStage.value = UntrustStage.Idle
    }

    fun confirmUntrust() {
        val c = _untrustStage.value as? UntrustStage.Confirming ?: return
        val id = c.root.rootKeyId
        _untrustStage.value = UntrustStage.Sending(id)
        _acceptStage.value = AcceptStage.Idle
        viewModelScope.launch {
            _untrustStage.value = try {
                UntrustStage.Done(apiClient.untrustRoot(id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[confirmUntrust] ${errorForLog(e)}")
                UntrustStage.Failed(id, trustRootFailure(e))
            }
            refresh()
        }
    }

    // ── Trust a root again ──────────────────────────────────────────────────

    /** One step: the acceptance is the owner's own, stays on this device, and [beginUntrust] takes it back. */
    fun trustAgain(root: TrustRootView) {
        if (busy || !root.canTrustAgain) return
        val id = root.rootKeyId
        _acceptStage.value = AcceptStage.Sending(id)
        _untrustStage.value = UntrustStage.Idle
        viewModelScope.launch {
            _acceptStage.value = try {
                AcceptStage.Done(apiClient.acceptTrustRoot(id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[trustAgain] ${errorForLog(e)}")
                AcceptStage.Failed(id, trustRootFailure(e))
            }
            refresh()
        }
    }

    fun dismissResults() {
        if (_importStage.value !is ImportStage.Sending && _importStage.value !is ImportStage.Confirming) {
            _importStage.value = ImportStage.Idle
        }
        if (_untrustStage.value !is UntrustStage.Sending && _untrustStage.value !is UntrustStage.Confirming) {
            _untrustStage.value = UntrustStage.Idle
        }
    }
}
