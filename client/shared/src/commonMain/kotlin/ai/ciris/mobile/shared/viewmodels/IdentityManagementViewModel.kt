package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientSelfDevices
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.SelfDevicesApi
import ai.ciris.mobile.shared.models.federation.AddOccurrenceBody
import ai.ciris.mobile.shared.models.federation.AddOccurrenceRequest
import ai.ciris.mobile.shared.models.federation.MintedIdentity
import ai.ciris.mobile.shared.models.federation.OwnedNodeDto
import ai.ciris.mobile.shared.models.federation.SelfOccurrence
import ai.ciris.mobile.shared.models.federation.SubjectBlindKey
import ai.ciris.mobile.shared.models.federation.subjectBlindKeyFor
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Where a node RELEASE stands (`POST /v1/self/nodes/{node_key_id}/release`).
 *
 * Two confirms guard releasing the node you are talking to, and the second one
 * is only reachable through the node's own refusal: [NeedsForce] is entered
 * from `self.release_self_requires_force` and nowhere else, and `force_self` is
 * sent only from [ConfirmingForce]. The app does not decide which node is
 * "this one" — the node does, by refusing.
 */
sealed interface ReleaseState {
    data object Idle : ReleaseState
    /** The first confirm (three facts) is up for [node]. */
    data class Confirming(val node: OwnedNodeDto) : ReleaseState
    /** The node refused because [node] is the one answering; the screen explains and may offer force. */
    data class NeedsForce(val node: OwnedNodeDto, val refusal: NodeRefusal) : ReleaseState
    /** The SECOND confirm, for a forced release of the node you are talking to. */
    data class ConfirmingForce(val node: OwnedNodeDto) : ReleaseState
    data class Working(val node: OwnedNodeDto, val force: Boolean) : ReleaseState
    /** Done. [releasedSelf]: the node released was the one answering, and this session ended with it. */
    data class Released(val nodeKeyId: String, val releasedSelf: Boolean) : ReleaseState
    /** 0.5.232: the self roster's door HELD the release as a proposal — pending, not done and not failed. */
    data class Held(val nodeKeyId: String) : ReleaseState
    /** The node refused by name (`self.not_your_node`, `self.release_incomplete`, …). */
    data class Refused(val node: OwnedNodeDto, val refusal: NodeRefusal) : ReleaseState
    /**
     * The release got no answer at all (the connection dropped, a timeout). The node signs before it
     * answers, so the release may or may not have happened; this is NOT a refusal and carries no reason
     * id. The list is re-read when this is set, and there is no Try again that re-sends unconfirmed.
     */
    data class NoAnswer(val node: OwnedNodeDto, val force: Boolean) : ReleaseState
    /**
     * 0.5.218: a release IS an eviction, and part of it did not finish
     * (`self.evict_incomplete` / `self.release_incomplete` carrying the report).
     * Rendered part by part, with Try again — the same act and force.
     */
    data class Incomplete(
        val node: OwnedNodeDto,
        val force: Boolean,
        val refusal: NodeRefusal,
        val report: ai.ciris.mobile.shared.models.federation.EvictionReport,
    ) : ReleaseState
}

/**
 * Where evicting a DEVICE stands (`POST /v1/self/occurrence/revoke`, 0.5.218).
 *
 * The same two-confirm shape as [ReleaseState], for the same reason: revoking
 * the device that is ANSWERING withdraws this node's owner-binding and ends
 * the owner's authority here (`force_self`, `src/self_devices.rs`). The app
 * does not decide which device is "this one" — the node does, by refusing
 * `self.release_self_requires_force` — and `force_self` is sent only from
 * [ConfirmingForce], whose sheet says this device will lose access.
 */
sealed interface RevokeState {
    data object Idle : RevokeState
    /** The first confirm (three facts) is up for [occurrenceKeyId]. */
    data class Confirming(val occurrenceKeyId: String) : RevokeState
    /** The node refused because the device is the one answering; the screen explains and may offer the second confirm. */
    data class NeedsForce(val occurrenceKeyId: String, val refusal: NodeRefusal) : RevokeState
    /** The SECOND confirm: this device will lose access. */
    data class ConfirmingForce(val occurrenceKeyId: String) : RevokeState
    data class Working(val occurrenceKeyId: String, val force: Boolean) : RevokeState
    /** Done. [releasedSelf]: the device evicted was the one answering. [history]: the node's own sentence. */
    data class Revoked(val occurrenceKeyId: String, val releasedSelf: Boolean, val history: String?) : RevokeState
    /**
     * 0.5.232 (CC 3.3.6.3): from a roster of two the self roster's door HOLDS
     * an eviction as a proposal (`held: true`, `occurrences_held`). The device
     * stays in the self until it lands (CIRISServer#794) — held, not done.
     */
    data class Held(val occurrenceKeyId: String) : RevokeState
    /**
     * Part of the eviction did not finish (`self.evict_incomplete`, 500): the
     * node's report, part by part. What was done stays done; Try again re-runs
     * the same act (with the same force), which the node makes idempotent.
     */
    data class Incomplete(
        val occurrenceKeyId: String,
        val force: Boolean,
        val refusal: NodeRefusal,
        val report: ai.ciris.mobile.shared.models.federation.EvictionReport,
    ) : RevokeState
    /** Refused by name (`self.not_your_device`, `self.owner_session_required`, …). */
    data class Refused(val occurrenceKeyId: String, val refusal: NodeRefusal) : RevokeState
}

/**
 * Drives the **Identity Management** screen — "manage my self + log in as myself
 * on another device" (CIRISServer#76, CEG §5.6.8.8 / §11.7). The client half of
 * the second-occurrence / laptop-loss-resilience feature.
 *
 * Two roles, one page:
 *  - On the PRIMARY device: shows the self fed-ID + device roster, lets the user
 *    ADD a new device (by its fedcode) and REVOKE a lost / stolen one.
 *  - On a NEW device: [enrollThisDevice] mints a local fed-ID and surfaces ITS
 *    fedcode for the primary to scan / paste.
 *
 * ARCHITECTURE: the app holds NO keys and performs NO crypto. The ADD / REVOKE are
 * federation-signed — the LOCAL node signs with the user's resolved fed-ID signer
 * (same posture as the consent / delegation cards). The app only DRIVES the node.
 */
class IdentityManagementViewModel(
    private val apiClient: CIRISApiClient,
    /**
     * The NODE, not the brain.
     *
     * `federation.*` warnings are raised by the node walking its own
     * `federation_keys` (CIRISServer#490). In the folded-agent deployment the
     * brain answers `/v1/system/health` on 8080 and the node on 4243, so asking
     * the client's default base URL finds no federation warning and the repair
     * card stays hidden — silently, and precisely in the deployment where the
     * damaged portable ID lives (Codex, PR #4).
     */
    private val nodeUrl: () -> String,
    /**
     * Every read this screen makes on load, and the 0.5.216 device writes
     * (label, release). A seam so tests drive a fake, never a live port.
     */
    private val devices: SelfDevicesApi = ClientSelfDevices(apiClient, nodeUrl),
) : ViewModel() {
    /** A fixed node; the app hands the provider, so a node that moves is read where it is (CIRISServer#1041). */
    constructor(
        apiClient: CIRISApiClient,
        nodeBaseUrl: String = CIRISApiClient.LOCAL_NODE_URL,
        devices: SelfDevicesApi = ClientSelfDevices(apiClient, nodeBaseUrl),
    ) : this(apiClient, { nodeBaseUrl }, devices)


    companion object {
        private const val TAG = "IdentityMgmtVM"
        const val REASON_RELEASE_SELF_REQUIRES_FORCE = "self.release_self_requires_force"
        const val REASON_RELEASE_INCOMPLETE = "self.release_incomplete"
        /** 0.5.218: part of an eviction (revoke or release) did not complete; the body names each part. */
        const val REASON_EVICT_INCOMPLETE = "self.evict_incomplete"
    }

    /** The self fed-ID `key_id` whose roster we list / mutate (the node's bound owner). */
    private val _identityKeyId = MutableStateFlow<String?>(null)
    val identityKeyId: StateFlow<String?> = _identityKeyId.asStateFlow()

    /** The shareable fedcode of THIS device's self fed-ID, when known. */
    private val _selfFedcode = MutableStateFlow<String?>(null)
    val selfFedcode: StateFlow<String?> = _selfFedcode.asStateFlow()

    /**
     * The device roster: the ACTIVE occurrences of the self, then (on a
     * 0.5.216+ node) the revoked ones, each `revoked == true`. Revoked devices
     * are shown as revoked — not hidden, and not active.
     */
    private val _occurrences = MutableStateFlow<List<SelfOccurrence>>(emptyList())
    val occurrences: StateFlow<List<SelfOccurrence>> = _occurrences.asStateFlow()

    /**
     * The roster could not be read: the read failed, or it answered with no rows
     * at all. An owner's roster always holds at least the device asking, so an
     * empty answer is a list that could not be read, never "no devices".
     */
    private val _rosterUnreadable = MutableStateFlow(false)
    val rosterUnreadable: StateFlow<Boolean> = _rosterUnreadable.asStateFlow()

    /**
     * The fedcode this NEW device just minted (role 3) — render as text + QR for the
     * primary to enroll. Null until [enrollThisDevice] succeeds.
     */
    private val _enrolledIdentity = MutableStateFlow<MintedIdentity?>(null)
    val enrolledIdentity: StateFlow<MintedIdentity?> = _enrolledIdentity.asStateFlow()

    /**
     * A subject-blind key row on THIS operator's roster (CIRISServer#490), when
     * the node reports one. Null is the normal state and the only state that
     * renders nothing — including when the node reports the code without naming
     * a subject, because a card that says "your identity is unusable" about an
     * unidentified row is worse than no card. See [subjectBlindKeyFor].
     */
    private val _subjectBlind = MutableStateFlow<SubjectBlindKey?>(null)
    val subjectBlind: StateFlow<SubjectBlindKey?> = _subjectBlind.asStateFlow()

    /** The nodes the bound owner owns (`/v1/setup/owned-nodes`), for release. */
    private val _ownedNodes = MutableStateFlow<List<OwnedNodeDto>>(emptyList())
    val ownedNodes: StateFlow<List<OwnedNodeDto>> = _ownedNodes.asStateFlow()

    /**
     * Whether the last owned-nodes read answered (CSD-133, CSD-132). Null before the first read.
     * [ownedNodes] is only a list of what the person owns while this is [OwnedNodesRead.Read];
     * an empty list under any other state is "not read", never "none".
     */
    private val _ownedNodesRead = MutableStateFlow<OwnedNodesRead?>(null)
    val ownedNodesRead: StateFlow<OwnedNodesRead?> = _ownedNodesRead.asStateFlow()

    /** The occurrence whose name is being edited, or null. */
    private val _labelling = MutableStateFlow<String?>(null)
    val labelling: StateFlow<String?> = _labelling.asStateFlow()

    /** The node's refusal of the last label save, shown by its id. */
    private val _labelRefusal = MutableStateFlow<NodeRefusal?>(null)
    val labelRefusal: StateFlow<NodeRefusal?> = _labelRefusal.asStateFlow()

    /**
     * Seal the associated device's key in this host's hardware (`device: "tpm"`).
     * Off by default — software is the node's default. On a host without
     * hardware-sealed storage the node refuses (0.5.218, CIRISServer#639) rather
     * than quietly minting a software key, and [associateRefusal] carries that.
     */
    private val _sealInHardware = MutableStateFlow(false)
    val sealInHardware: StateFlow<Boolean> = _sealInHardware.asStateFlow()

    /** The node's refusal of the last associate, shown by its id. */
    private val _associateRefusal = MutableStateFlow<NodeRefusal?>(null)
    val associateRefusal: StateFlow<NodeRefusal?> = _associateRefusal.asStateFlow()

    private val _release = MutableStateFlow<ReleaseState>(ReleaseState.Idle)
    val release: StateFlow<ReleaseState> = _release.asStateFlow()

    private val _revoke = MutableStateFlow<RevokeState>(RevokeState.Idle)
    val revoke: StateFlow<RevokeState> = _revoke.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    init {
        load()
    }

    /**
     * Resolve THIS device's self fed-ID (from the node's self-key-record) and load
     * its device roster. The node's bound owner fed-ID IS its signer on a
     * self-claimed node, so the self-key-record key_id is the roster's
     * `identity_key_id`. Each round-trip fails independently.
     */
    fun load() {
        if (_loading.value) return
        _loading.value = true
        viewModelScope.launch {
            try {
                _error.value = null
                // Prefer the BOUND OWNER fed-ID (the human — e.g. eric-moore-v1).
                // getSelfKeyRecord() returns the NODE key (ciris-client), which is
                // the node's own signer, NOT the owner; on a self-claimed node the
                // roster we list/manage is the OWNER's occurrence roster, so the
                // owner fed-ID is the correct identity_key_id. Fall back to the node
                // self-key-record only when the node is still unclaimed (no owner).
                val owner = refreshOwnedNodes()
                val keyId = _identityKeyId.value
                    ?: owner?.takeIf { it.isNotBlank() }
                    ?: runCatching { devices.selfKeyId() }
                        .onFailure { PlatformLogger.w(TAG, "[load] self-key-record: ${it.message}") }
                        .getOrNull()
                if (keyId == null) {
                    _error.value = "Couldn't resolve this device's identity. Sign in / mint a fed-ID first."
                    _occurrences.value = emptyList()
                    _rosterUnreadable.value = true
                    return@launch
                }
                _identityKeyId.value = keyId
                refreshRoster(keyId)
            } finally {
                _loading.value = false
            }
        }
    }

    /** Reload the owner's nodes; returns the bound owner, or null when it could not be read. */
    /** Counts reads started; an answer from an older read than the newest is dropped, never shown as current. */
    private var ownedNodesReadSeq = 0

    private suspend fun refreshOwnedNodes(): String? {
        val seq = ++ownedNodesReadSeq
        // A re-read draws loading in place of the rows; the old list is not kept as if it were current.
        _ownedNodesRead.value = OwnedNodesRead.Loading
        _ownedNodes.value = emptyList()
        return runCatching { devices.ownedNodes() }
            .onSuccess {
                if (seq == ownedNodesReadSeq) {
                    _ownedNodes.value = it.nodes
                    it.nodes.forEach { n -> ai.ciris.mobile.shared.ceg.DeviceNames.learn(n.keyId, n.label) }
                    _ownedNodesRead.value = OwnedNodesRead.Read
                }
            }
            .onFailure {
                PlatformLogger.w(TAG, "[ownedNodes] ${it.message}")
                if (seq == ownedNodesReadSeq) _ownedNodesRead.value = ownedNodesReadFailed(it)
            }
            .getOrNull()
            ?.owner
    }

    private suspend fun refreshRoster(keyId: String) {
        runCatching { devices.occurrences(keyId) }
            .onSuccess {
                _occurrences.value = it.occurrences
                _rosterUnreadable.value = it.occurrences.isEmpty()
                if (it.occurrences.isEmpty()) PlatformLogger.w(TAG, "[refreshRoster] the roster answered with no rows")
                it.occurrences.forEach { o -> ai.ciris.mobile.shared.ceg.DeviceNames.learn(o.occurrenceKeyId, o.label) }
            }
            .onFailure { e ->
                PlatformLogger.w(TAG, "[refreshRoster] ${e.message}")
                _rosterUnreadable.value = true
                _error.value = "Couldn't load the device roster: ${e.message}"
            }
        refreshSubjectBlind(keyId)
    }

    /**
     * Ask the node whether any identity on this roster is subject-blind.
     *
     * AFTER the roster, and never in place of it: the scope is the roster, so a
     * failed roster load means an EMPTY scope, and an empty scope must resolve
     * to "no card" rather than to "cannot tell, show it anyway". Its own failure
     * is logged and not surfaced — the identity screen still works when the
     * node's health endpoint does not answer, and an error banner about a probe
     * the user did not ask for is noise on the screen they came here for.
     */
    private suspend fun refreshSubjectBlind(keyId: String) {
        // The ACTIVE roster only: a revoked device's key is no longer this
        // person's identity, and a repair card about it would be about nothing
        // they can use.
        val owned = buildSet {
            add(keyId)
            _occurrences.value.filter { it.revoked != true }.forEach { add(it.occurrenceKeyId) }
        }
        runCatching { devices.nodeWarnings() }
            .onSuccess { warnings ->
                val found = subjectBlindKeyFor(warnings, owned)
                _subjectBlind.value = found
                if (found != null) {
                    PlatformLogger.w(
                        TAG,
                        "[subjectBlind] ${found.keyId} is refused everywhere it replicates " +
                            "(CIRISServer#490); repair route=${found.actionUrl ?: "none given"}",
                    )
                } else {
                    // Say WHY the card is hidden when the node raised the code
                    // and this could not attribute it: silence here would look
                    // identical to a healthy roster, and the difference is a
                    // missing field in the node's warning, not a healthy key.
                    warnings
                        .filter { it.code == ai.ciris.mobile.shared.models.federation.WARNING_KEY_SUBJECT_BLIND }
                        .forEach {
                            PlatformLogger.w(
                                TAG,
                                "[subjectBlind] the node raised ${it.code} but named no subject " +
                                    "(no subject_key_id / key_id / key_id= in action_url), so it " +
                                    "cannot be attributed to this roster and no card is shown",
                            )
                        }
                }
            }
            .onFailure {
                // CLEAR IT. A probe that failed is not evidence the identity is
                // still broken, and this view model has no periodic retry — so a
                // stale value would keep a red "your identity is unusable" card
                // on screen for the rest of its life, including after the repair
                // succeeded (Codex, PR #4). Absence of evidence renders nothing
                // here, exactly as it does for an unattributed warning and an
                // empty roster.
                _subjectBlind.value = null
                PlatformLogger.w(TAG, "[subjectBlind] node health probe: ${it.message}")
            }
    }

    /** Reload the roster for the resolved self fed-ID. */
    fun refresh() {
        val keyId = _identityKeyId.value
        if (keyId == null) {
            load()
            return
        }
        _loading.value = true
        viewModelScope.launch {
            try {
                _error.value = null
                refreshOwnedNodes()
                refreshRoster(keyId)
            } finally {
                _loading.value = false
            }
        }
    }

    /**
     * ADD a device (role 2, on the primary). [code] is the NEW device's fedcode (its
     * `occurrence_key_id` — the fedcode the new device showed via [enrollThisDevice]).
     * The node signs the enrollment with the user's fed-ID. [deviceClass] is one of
     * `phone | laptop | agent`.
     */
    fun addDevice(code: String, deviceClass: String = "laptop") {
        val occurrenceKeyId = code.trim()
        val keyId = _identityKeyId.value
        if (keyId == null) {
            _error.value = "This device's identity isn't resolved yet — try again."
            return
        }
        if (occurrenceKeyId.isEmpty()) {
            _error.value = "Paste or scan the new device's fed-ID (its key_id / fedcode)."
            return
        }
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val result = apiClient.addOccurrence(
                    AddOccurrenceRequest(
                        identityKeyId = keyId,
                        occurrence = AddOccurrenceBody(
                            occurrenceKeyId = occurrenceKeyId,
                            deviceClass = deviceClass,
                        ),
                    ),
                )
                _notice.value = if (result.keyFreshlyRegistered) {
                    "Device enrolled and its key admitted."
                } else {
                    "Device enrolled."
                }
                refreshRoster(keyId)
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[addDevice] ${e.message}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") -> "Sign in as yourself first, then add the device."
                    msg.contains("400") && msg.contains("occurrence_key_record") ->
                        ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.identity_fedid_unknown_here")
                    else -> "Couldn't add the device: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    // ─── Evict a device (POST /v1/self/occurrence/revoke, 0.5.218) ─────────

    /** Put up the first confirm for evicting [occurrenceKeyId]. */
    fun askRevoke(occurrenceKeyId: String) {
        _revoke.value = RevokeState.Confirming(occurrenceKeyId.trim())
    }

    fun cancelRevoke() {
        _revoke.value = RevokeState.Idle
    }

    /** The first confirm was accepted: evict WITHOUT force. */
    fun confirmRevoke() {
        val state = _revoke.value as? RevokeState.Confirming ?: return
        revokeDevice(state.occurrenceKeyId, force = false)
    }

    /**
     * The person read why the node refused and asked to go on: put up the
     * SECOND confirm. Only reachable from [RevokeState.NeedsForce].
     */
    fun askForceRevoke() {
        val state = _revoke.value as? RevokeState.NeedsForce ?: return
        _revoke.value = RevokeState.ConfirmingForce(state.occurrenceKeyId)
    }

    /** The second confirm was accepted: the only path that sends `force_self: true`. */
    fun confirmForceRevoke() {
        val state = _revoke.value as? RevokeState.ConfirmingForce ?: return
        revokeDevice(state.occurrenceKeyId, force = true)
    }

    /** Try an incomplete eviction again — the same act, with the force it was sent with. */
    fun retryRevoke() {
        val state = _revoke.value as? RevokeState.Incomplete ?: return
        revokeDevice(state.occurrenceKeyId, state.force)
    }

    private fun revokeDevice(occurrenceKeyId: String, force: Boolean) {
        val keyId = _identityKeyId.value
        if (keyId == null) {
            _revoke.value = RevokeState.Idle
            _error.value = "This device's identity isn't resolved yet — try again."
            return
        }
        _revoke.value = RevokeState.Working(occurrenceKeyId, force)
        viewModelScope.launch {
            try {
                val result = devices.revokeOccurrence(keyId, occurrenceKeyId, null, force)
                _revoke.value = if (result.held || result.occurrencesHeld.isNotEmpty()) {
                    RevokeState.Held(occurrenceKeyId)
                } else {
                    RevokeState.Revoked(occurrenceKeyId, result.releasedSelf, result.history)
                }
                refreshRoster(keyId)
            } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "[revoke] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode} force=$force")
                val report = if (e.reasonId == REASON_EVICT_INCOMPLETE || e.reasonId == REASON_RELEASE_INCOMPLETE) {
                    ai.ciris.mobile.shared.models.federation.EvictionReport.fromBody(e.body)
                } else null
                _revoke.value = when {
                    e.reasonId == REASON_RELEASE_SELF_REQUIRES_FORCE && !force -> RevokeState.NeedsForce(occurrenceKeyId, e)
                    report != null -> RevokeState.Incomplete(occurrenceKeyId, force, e, report)
                    else -> RevokeState.Refused(occurrenceKeyId, e)
                }
                // An incomplete eviction was partly SIGNED: re-read what the node now lists.
                if (report != null) refreshRoster(keyId)
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[revoke] ${e.message}")
                _revoke.value = RevokeState.Refused(occurrenceKeyId, NodeRefusal(null, e.message, 0))
            }
        }
    }

    /**
     * "Log in as yourself on another device" (role 3, on the NEW device): mint a
     * local fed-ID. The node mints the hybrid keypair in its keyring/substrate and
     * returns the shareable fedcode; the screen renders it as text + a QR for the
     * primary to scan / paste into [addDevice].
     */
    fun enrollThisDevice() {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val minted = apiClient.mintUserIdentity()
                _enrolledIdentity.value = minted
                _notice.value = "Minted this device's fed-ID. Show its fedcode to your primary device to enroll it."
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[enrollThisDevice] ${e.message}")
                _error.value = "Couldn't mint this device's identity: ${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }

    /** Dismiss the just-minted enroll card. */
    fun clearEnrolled() {
        _enrolledIdentity.value = null
    }

    /**
     * Create a **portable software identity occurrence** into [targetDir] (a USB
     * folder). The LOCAL node mints a fresh *software* hybrid keyset there and binds
     * it as a primary-authorized occurrence of the owner's self. The app passes only
     * the path; the node writes the seeds + does the crypto. A software keyset is
     * inherently insecure — the accepted bootstrap trade-off.
     */
    fun createPortableOccurrence(targetDir: String, label: String? = null) {
        val dir = targetDir.trim()
        if (dir.isEmpty()) {
            _error.value = "Choose the USB folder to write the portable keyset into."
            return
        }
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            try {
                val result = apiClient.createPortableOccurrence(dir, label)
                _notice.value =
                    "Portable software identity occurrence created: ${result.keyId.take(20)}… — stored on $dir"
                _identityKeyId.value?.let { refreshRoster(it) }
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[createPortableOccurrence] ${e.message}")
                val msg = e.message.orEmpty()
                _error.value = when {
                    msg.contains("401") || msg.contains("403") ->
                        "Sign in as the owner first, then create the portable occurrence."
                    msg.contains("no bound owner") || msg.contains("503") ->
                        ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.identity_no_bound_owner")
                    else -> "Couldn't create the portable occurrence: ${e.message}"
                }
            } finally {
                _busy.value = false
            }
        }
    }

    fun setSealInHardware(on: Boolean) {
        _sealInHardware.value = on
        _associateRefusal.value = null
    }

    /**
     * **Associate an existing fed-ID** as THIS device's active user identity,
     * from the portable software keyset in [sourceDir]. The device key it mints
     * is sealed in hardware when [sealInHardware] is on, else software.
     *
     * [softwareCustody] is the explicit "use software instead" after the node
     * refused `tpm` on a host that has none: it sends `device: "software"`, so
     * the choice is the person's, stated, not a fallback the node made for them.
     */
    fun associateFedId(sourceDir: String?, softwareCustody: Boolean = false) {
        if (sourceDir.isNullOrBlank()) {
            _error.value = "Choose the folder holding the portable keyset to associate."
            return
        }
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        _notice.value = null
        _associateRefusal.value = null
        val device = when {
            softwareCustody -> "software"
            _sealInHardware.value -> "tpm"
            else -> null
        }
        if (softwareCustody) _sealInHardware.value = false
        viewModelScope.launch {
            try {
                val result = devices.associate(sourceDir, device)
                _notice.value =
                    "Associated this device as ${result.associatedKeyId?.take(20) ?: result.alias}…" +
                        (result.deviceCustody?.let { " (key custody: $it)" } ?: "")
                load()
            } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "[associateFedId] ${e.reasonId} ${e.detail}")
                if (e.reasonId != null) {
                    _associateRefusal.value = e
                } else {
                    _error.value = when (e.statusCode) {
                        401, 403 -> "Sign in as the owner first, then associate the fed-ID."
                        else -> "Couldn't associate the fed-ID: ${e.message}"
                    }
                }
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[associateFedId] ${e.message}")
                _error.value = "Couldn't associate the fed-ID: ${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }

    // ─── Name a device (POST /v1/self/occurrence/label, 0.5.216) ────────────

    /** Open the name editor for [occurrenceKeyId]. */
    fun startLabel(occurrenceKeyId: String) {
        _labelRefusal.value = null
        _labelling.value = occurrenceKeyId
    }

    fun cancelLabel() {
        _labelRefusal.value = null
        _labelling.value = null
    }

    /**
     * Save [label] as the name of the device being edited. The node trims it
     * and holds the rule (1–64 characters, `self.label_empty`); its refusal is
     * kept whole in [labelRefusal] so the screen names it.
     */
    fun saveLabel(label: String) {
        val occurrence = _labelling.value ?: return
        if (_busy.value) return
        _busy.value = true
        _labelRefusal.value = null
        viewModelScope.launch {
            try {
                devices.labelOccurrence(occurrence, label)
                _labelling.value = null
                _identityKeyId.value?.let { refreshRoster(it) }
                // An owned node's name lives on the owned-nodes rows (CSD-132).
                refreshOwnedNodes()
            } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "[saveLabel] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                // A status with no reason id (a 404 with no body included) is drawn like
                // any other failed save: the name was not kept, and the field stays open.
                _labelRefusal.value = e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[saveLabel] ${e.message}")
                _labelRefusal.value = NodeRefusal(null, e.message, 0)
            } finally {
                _busy.value = false
            }
        }
    }

    // ─── Announce an owned node (POST /v1/self/nodes/{id}/announce) ─────────

    private val _announcing = MutableStateFlow<String?>(null)
    /** The node whose announce is in flight, or null. */
    val announcing: StateFlow<String?> = _announcing.asStateFlow()

    private val _announceRefusal = MutableStateFlow<NodeRefusal?>(null)
    val announceRefusal: StateFlow<NodeRefusal?> = _announceRefusal.asStateFlow()

    /** Announce [nodeKeyId]'s owner-binding at `federation` (CC 3.2), then re-read the rows. */
    fun announceNode(nodeKeyId: String) {
        if (_announcing.value != null) return
        _announcing.value = nodeKeyId
        _announceRefusal.value = null
        viewModelScope.launch {
            try {
                devices.announceNode(nodeKeyId)
                refreshOwnedNodes()
            } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "[announceNode] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                _announceRefusal.value = e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[announceNode] ${e.message}")
                _announceRefusal.value = NodeRefusal(null, e.message, 0)
            } finally {
                _announcing.value = null
            }
        }
    }

    // ─── Release a node (POST /v1/self/nodes/{id}/release, 0.5.216) ─────────

    /** Put up the first confirm for releasing [nodeKeyId]. */
    fun askRelease(nodeKeyId: String) {
        val node = _ownedNodes.value.firstOrNull { it.keyId == nodeKeyId } ?: OwnedNodeDto(nodeKeyId)
        _release.value = ReleaseState.Confirming(node)
    }

    fun cancelRelease() {
        _release.value = ReleaseState.Idle
    }

    /** The first confirm was accepted: release WITHOUT force. */
    fun confirmRelease() {
        val state = _release.value as? ReleaseState.Confirming ?: return
        release(state.node, force = false)
    }

    /**
     * The person read why the node refused and asked to go on: put up the
     * SECOND confirm. Only reachable from [ReleaseState.NeedsForce].
     */
    fun askForceRelease() {
        val state = _release.value as? ReleaseState.NeedsForce ?: return
        _release.value = ReleaseState.ConfirmingForce(state.node)
    }

    /** Try an incomplete release again — the same act, with the force it was sent with. */
    fun retryRelease() {
        val state = _release.value as? ReleaseState.Incomplete ?: return
        release(state.node, state.force)
    }

    /** The second confirm was accepted: the only path that sends `force_self: true`. */
    fun confirmForceRelease() {
        val state = _release.value as? ReleaseState.ConfirmingForce ?: return
        release(state.node, force = true)
    }

    private fun release(node: OwnedNodeDto, force: Boolean) {
        _release.value = ReleaseState.Working(node, force)
        viewModelScope.launch {
            try {
                val result = devices.releaseNode(node.keyId, force)
                _release.value = if (result.held || result.occurrencesHeld.isNotEmpty()) {
                    ReleaseState.Held(node.keyId)
                } else {
                    ReleaseState.Released(node.keyId, result.releasedSelf)
                }
                refreshOwnedNodes()
            } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "[release] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                val report = if (e.reasonId == REASON_EVICT_INCOMPLETE || e.reasonId == REASON_RELEASE_INCOMPLETE) {
                    ai.ciris.mobile.shared.models.federation.EvictionReport.fromBody(e.body)
                } else null
                // Nothing readable came back (a 5xx, or a status with no reason id): not a refusal.
                // The node signs before it answers, so the release may have landed.
                val noAnswer = e.reasonId == null && (e.statusCode == 404 || e.statusCode == 0 || e.statusCode >= 500)
                _release.value = when {
                    noAnswer -> ReleaseState.NoAnswer(node, force)
                    e.reasonId == REASON_RELEASE_SELF_REQUIRES_FORCE && !force -> ReleaseState.NeedsForce(node, e)
                    // 0.5.218: the part-by-part account, when the node sent one.
                    report != null -> ReleaseState.Incomplete(node, force, e, report)
                    else -> ReleaseState.Refused(node, e)
                }
                // An incomplete release was SIGNED in part: re-read what the node now lists.
                if (noAnswer || e.reasonId == REASON_RELEASE_INCOMPLETE || e.reasonId == REASON_EVICT_INCOMPLETE) refreshOwnedNodes()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[release] ${e.message}")
                // No answer is not a refusal: the node signs before it answers, so the release may have landed.
                _release.value = ReleaseState.NoAnswer(node, force)
                refreshOwnedNodes()
            }
        }
    }

    fun clearMessages() {
        _error.value = null
        _notice.value = null
    }
}

/** What the owned-devices list draws instead of, or above, its rows (CSD-133, CSD-132). */
enum class DevicesListBody { LOADING, FAILED, REFUSED, EMPTY, LIST }

/**
 * Pure, so it is testable without Compose. Only an ANSWERED read with no rows is [DevicesListBody.EMPTY];
 * before the read, while it runs, after a lost answer and after a refusal the list says so and never
 * "no devices". A read that has not started is loading.
 */
fun devicesListBody(read: OwnedNodesRead?, rowCount: Int): DevicesListBody = when (read) {
    null, OwnedNodesRead.Loading -> DevicesListBody.LOADING
    is OwnedNodesRead.Refused -> DevicesListBody.REFUSED
    // No answer, a 5xx, or a 404 with no reason id: the read failed. The node serves this route,
    // so a bare 404 is not a fact about the node and is never drawn as one.
    is OwnedNodesRead.Failed -> DevicesListBody.FAILED
    OwnedNodesRead.Read -> if (rowCount == 0) DevicesListBody.EMPTY else DevicesListBody.LIST
}
