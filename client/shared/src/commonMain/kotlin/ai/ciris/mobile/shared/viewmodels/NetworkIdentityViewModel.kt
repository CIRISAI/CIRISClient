package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.federation.FederationIdentity
import ai.ciris.mobile.shared.models.federation.FederationIdentityResponse
import ai.ciris.mobile.shared.models.federation.NodeCodeShareResponse
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Drives the Network → Identity sub-screen (CSD-032).
 *
 * Four reads, one after another, and each has its own state, so one that fails says so in its own place and takes
 * nothing from the others:
 *  - [identity]: this device's federation identity (signer_key_id, crate, counts, capabilities);
 *  - [nodeCode]: this device's own code;
 *  - [federationId]: the AI assistant's identity aggregate (the Federation ID card);
 *  - [owner]: the owner this device names.
 *
 * No write actions on this screen: the only user actions are copy-to-clipboard,
 * which the screen handles without touching the ViewModel.
 */
class NetworkIdentityViewModel(
    apiClient: CIRISApiClient,
) : BaseFederationViewModel(apiClient) {

    override val tag: String = "NetworkIdentityVM"

    private val _identity = MutableStateFlow<PageRead<FederationIdentity>>(PageRead.Idle)
    val identity: StateFlow<PageRead<FederationIdentity>> = _identity.asStateFlow()

    private val _nodeCode = MutableStateFlow<PageRead<NodeCodeShareResponse>>(PageRead.Idle)
    val nodeCode: StateFlow<PageRead<NodeCodeShareResponse>> = _nodeCode.asStateFlow()

    /** An answer of null is the AI assistant's 503: its identity isn't ready yet. */
    private val _federationId = MutableStateFlow<PageRead<FederationIdentityResponse?>>(PageRead.Idle)
    val federationId: StateFlow<PageRead<FederationIdentityResponse?>> = _federationId.asStateFlow()

    /**
     * The bound OWNER's fed-ID key_id (the human's identity, e.g.
     * `eric-moore-v1-<fp>`) — projected from the local node's
     * `delegates_to(user → node)` owner-binding via `GET /v1/setup/owned-nodes`
     * (`owner` field). This is DISTINCT from [identity]'s `signer_key_id`, which
     * is the NODE's own federation signer key. The Identity header shows this as
     * the primary "your fed-ID" and falls back to the node key when there is none:
     * the node is unclaimed (an answer of null), or the read came to nothing.
     */
    private val _owner = MutableStateFlow<PageRead<String?>>(PageRead.Idle)
    val owner: StateFlow<PageRead<String?>> = _owner.asStateFlow()

    private var asking: Job? = null

    /** The page opens: each visit asks for itself, and nothing of the last one is drawn as its answer (CIRISClient#701). */
    fun load() = askAll()

    /** All four again. The answers drawn so far go at once (CSD/5 L3). */
    fun refresh() = askAll()

    /** What is still out is stopped, so only the last ask answers. Each read is asked when the one before it has ended, either way. */
    private fun askAll() {
        asking?.cancel()
        _identity.value = PageRead.Loading
        _nodeCode.value = PageRead.Idle
        _federationId.value = PageRead.Idle
        _owner.value = PageRead.Idle
        asking = viewModelScope.launch {
            // The two routes of the node itself are served by every node, so a 404 there is a read that failed.
            val identity = pageReadOf(tag, "getFederationIdentity") { apiClient.getFederationIdentity() }.servedEverywhere()
            _nodeCode.value = PageRead.Loading
            _identity.value = identity
            // THIS NODE's own code — `GET {node}/v1/federation/node-code`
            // (CIRISServer src/federation_nodecode.rs), the same key as
            // the signer key above. It was the agent's
            // `/v1/system/peers/my-node-code`, which carries the AGENT's
            // key on a with-AI install and 404s on a bare node (CSD-032).
            val code = pageReadOf(tag, "getNodeCode") { apiClient.getNodeCode(CIRISApiClient.LOCAL_NODE_URL) }.servedEverywhere()
            _federationId.value = PageRead.Loading
            _nodeCode.value = code
            val aggregate = pageReadOf(tag, "getFederationIdentityAggregate") { apiClient.getFederationIdentityAggregate() }
            _owner.value = PageRead.Loading
            _federationId.value = aggregate
            _owner.value = pageReadOf(tag, "getOwnedNodes (owner)") { apiClient.getOwnedNodes().owner?.takeIf { it.isNotBlank() } }
        }
    }
}
