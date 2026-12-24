package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.AgentMode
import ai.ciris.mobile.shared.models.AgentModeStatus
import ai.ciris.mobile.shared.models.federation.FederationIdentityResponse
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * NetworkViewModel — drives the Network hub screen and the Network card.
 *
 * Owns the agent-mode READ (`GET /v1/system/agent-mode`, the Network card,
 * CSD-036) plus the
 * Edge-federation address surface. The hub's live-stats strip stays in
 * placeholder mode until Edge 1.0 exposes the corresponding FFI surface;
 * we model that as the absence of values rather than fake numbers.
 */
class NetworkViewModel(
    private val apiClient: CIRISApiClient,
) : ViewModel() {

    companion object {
        private const val TAG = "NetworkViewModel"
    }

    // ─── State ───────────────────────────────────────────────────────────────

    /** The reads that are out. Each is stopped by the next one of its kind, so an answer is always the last ask's. */
    private var modeJob: Job? = null
    private var identityJob: Job? = null

    private val _status = MutableStateFlow<AgentModeStatus?>(null)
    val status: StateFlow<AgentModeStatus?> = _status.asStateFlow()

    /** The SELECTOR's mode on the hub and Settings, which need a value to
     *  highlight. Never render it as a reading: see [modeRead]. */
    private val _mode = MutableStateFlow(AgentMode.PROXY)
    val mode: StateFlow<AgentMode> = _mode.asStateFlow()

    /** The mode as READ from the host: null until a read answers, and null
     *  again when one fails. The Network card (CSD-036) renders this, never
     *  [mode], whose PROXY default is a fact about this class, not the node. */
    private val _modeRead = MutableStateFlow<AgentMode?>(null)
    val modeRead: StateFlow<AgentMode?> = _modeRead.asStateFlow()

    /** Why the last agent-mode read produced no reading: the route is not on
     *  this host (a node without an agent) or the read failed. */
    private val _modeFailure = MutableStateFlow<ReadFailure?>(null)
    val modeFailure: StateFlow<ReadFailure?> = _modeFailure.asStateFlow()

    /**
     * The identity read as the Network page draws it (CSD-036): the key this device named, or an answer of null, which
     * is the device saying that it can't read its own key yet.
     */
    private val _identityRead = MutableStateFlow<PageRead<String?>>(PageRead.Idle)
    val identityRead: StateFlow<PageRead<String?>> = _identityRead.asStateFlow()

    /**
     * The Federation ID read as the Network page draws it (CSD-036): the aggregate, or an answer of null, which is the
     * AI assistant saying that its identity isn't ready.
     */
    private val _aggregateRead = MutableStateFlow<PageRead<FederationIdentityResponse?>>(PageRead.Idle)
    val aggregateRead: StateFlow<PageRead<FederationIdentityResponse?>> = _aggregateRead.asStateFlow()

    /**
     * Why the signer-key read produced no key, for the hub (CSD-051). It has no block of its own yet for a device that
     * can't read its key, so there that answer stays a read that came to nothing.
     */
    private val _identityFailure = MutableStateFlow<ReadFailure?>(null)
    val identityFailure: StateFlow<ReadFailure?> = _identityFailure.asStateFlow()

    /** Edge federation address (the local agent's signer_key_id). Populated by
     *  [loadFederationIdentity] from GET /v1/federation/identity; null while Edge
     *  is unavailable (degraded mode → 503), which the card renders as "—". */
    private val _federationAddress = MutableStateFlow<String?>(null)
    val federationAddress: StateFlow<String?> = _federationAddress.asStateFlow()

    /** persist's full identity aggregate (Federation ID card) — null while
     *  loading and on graceful 503 (identity still initializing). */
    private val _federationId = MutableStateFlow<FederationIdentityResponse?>(null)
    val federationId: StateFlow<FederationIdentityResponse?> = _federationId.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    // ─── Actions ─────────────────────────────────────────────────────────────

    /** Asks for the current agent-mode and the disk facts. The last answer goes at once (CSD/5 L3). */
    fun loadAgentMode() {
        modeJob?.cancel()
        beginModeRead()
        modeJob = viewModelScope.launch {
            val read = pageReadOf(TAG, "loadAgentMode") { apiClient.getAgentMode() }
            read.answer?.let { PlatformLogger.i(TAG, "loaded agent-mode: ${it.mode.wire}, server_eligible=${it.serverEligible}") }
            recordMode(read.answer, read.failure)
            _loading.value = false
        }
    }

    /** No mode, no disk number and no failure stands under a read that is out. */
    private fun beginModeRead() {
        _status.value = null
        _modeRead.value = null
        _modeFailure.value = null
        _loading.value = true
    }

    /**
     * Record the outcome of one agent-mode read. A failure CLEARS the reading
     * rather than leaving the last one (or the selector default) standing, and
     * says why: a node without an agent has no such route, which is a fact
     * about the node, not a failed read.
     */
    internal fun recordModeRead(status: AgentModeStatus?, failure: Throwable?) = recordMode(status, failure?.let { pageFailureOf(it) })

    private fun recordMode(status: AgentModeStatus?, failure: ReadFailure?) {
        if (status != null) {
            _status.value = status
            _mode.value = status.mode
            _modeRead.value = status.mode
            _modeFailure.value = null
        } else {
            _status.value = null
            _modeRead.value = null
            _modeFailure.value = failure ?: ReadFailure.Failed(null)
        }
    }

    // The mode is SET in Settings (CSD-022 §2.0.1), its one door: the hub's
    // selector that used to call `PUT /v1/system/agent-mode` from here was the
    // second door, on a surface every build shows (CSD-051 §3).

    /**
     * Asks this device for its own identity (`GET /v1/federation/identity`), then the AI assistant for its Federation ID.
     * The last answers go at once (CSD/5 L3). A device that doesn't answer leaves the address null: the card draws the
     * not-read glyph, and the failure says why. Safe to repeat; never throws.
     */
    fun loadFederationIdentity() {
        identityJob?.cancel()
        beginIdentityRead()
        identityJob = viewModelScope.launch {
            val identity = pageReadOf(TAG, "loadFederationIdentity") {
                apiClient.getFederationIdentity().signerKeyId?.takeIf { it.isNotBlank() }
            }
            identity.answer?.let { PlatformLogger.i(TAG, "federation identity: signer_key_id=${it.take(12)}…") }
            _identityRead.value = identity
            _federationAddress.value = identity.answer
            _identityFailure.value = identity.failure ?: if (identity.answer == null) ReadFailure.Failed(null) else null
            _aggregateRead.value = PageRead.Loading
            // persist's full identity aggregate (null on 503 — initializing)
            runCatching { apiClient.getFederationIdentityAggregate() }
                .onSuccess {
                    _aggregateRead.value = PageRead.Ok(it)
                    _federationId.value = it
                }
                .onFailure { e ->
                    currentCoroutineContext().ensureActive()
                    _aggregateRead.value = PageRead.Failed(pageFailureOf(e))
                    PlatformLogger.d(TAG, "federation aggregate unavailable: ${e.message}")
                }
        }
    }

    /** No key, no aggregate and no failure stands under a read that is out. The aggregate is asked after the identity. */
    private fun beginIdentityRead() {
        _identityRead.value = PageRead.Loading
        _aggregateRead.value = PageRead.Idle
        _federationAddress.value = null
        _identityFailure.value = null
        _federationId.value = null
    }
}
