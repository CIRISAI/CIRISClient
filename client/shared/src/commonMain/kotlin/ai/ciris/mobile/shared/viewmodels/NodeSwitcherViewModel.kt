package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.asAgentUser
// NODE VENDOR DRIFT #28 (restored after the 2.9.28 re-vendor dropped it):
// the node-switch mode re-derive (CIRISServer#390) needs the gate types back.
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.models.NodeProfile
import ai.ciris.mobile.shared.models.brainUnconfiguredFrom
import ai.ciris.mobile.shared.models.clientModeFrom
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.platform.HOME_ADDRESS_EXAMPLE
import ai.ciris.mobile.shared.platform.NodeRoutes
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.mayConnect
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.readTextFile
import ai.ciris.mobile.shared.platform.util.DecodedNodeCode
import ai.ciris.mobile.shared.platform.util.NodeCodeCodec
import ai.ciris.mobile.shared.platform.util.NodeCodeException
import ai.ciris.mobile.shared.platform.writeTextFile
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Drives the first-class **node switcher** surfaced in the main page top bar.
 *
 * In fabric terms: the user participates in several nodes (occurrences). This
 * VM holds the list of [NodeProfile]s, knows which one is active, and performs
 * the *switch* — repointing the shared [CIRISApiClient] at the chosen node's
 * base URL (via the existing [CIRISApiClient.updateBaseUrl]) and re-applying
 * that node's session token. Reloading of the per-node UI state is the
 * responsibility of the screens reacting to [activeProfile] changing, exactly
 * like the existing ServerConnection reconnect path.
 *
 * **CIRISServer#125 (live, stateless client).** The node list is read LIVE from
 * the local node's `GET /v1/setup/owned-nodes` projection (owner + the key_ids
 * the owner holds an owner-binding for), NOT from a client-side Java-prefs cache.
 * The old `NodeProfileStore` (a `~/.java/.userPrefs` side store OUTSIDE the ciris
 * folder) was the source of the #125 staleness bugs: a wipe left phantom nodes in
 * the switcher, the identity name was only correct after a restart, etc. There is
 * now NO cross-launch persistence of nodes here — the local node is the source of
 * truth, rebuilt on every [reload]. Nodes the user adds by URL / NodeCode within a
 * session ([saveProfile] / [connectByNodeCode]) live in memory only and are gone
 * on relaunch (re-add from the live node, mirroring the stateless posture).
 */
class NodeSwitcherViewModel(
    private val apiClient: CIRISApiClient,
    /** The claim-time base-link approval; null = the real client's, built when a claim lands. */
    private val claimAnchorOverride: ai.ciris.mobile.shared.approvals.ClaimAnchor? = null,
    /** Who this client's session is on the attached node (`GET /v1/auth/me`); null = not known. The client's by default. */
    private val sessionWaIdReader: (suspend () -> String?)? = null,
    /** The signed-in person's own age band as their node reads it (`GET /v1/self/age`); null = the client's read. */
    private val ageBandReader: (suspend () -> String)? = null,
    /** The claim itself (`POST /v1/setup/claim-remote` on this device's node); null = the client's. A test records it. */
    private val claimSender: (suspend (nodeCode: String, claimPin: String, cohortScope: String, targetUrl: String) ->
        ai.ciris.mobile.shared.models.federation.ClaimRemoteResponse)? = null,
) : ViewModel() {

    companion object {
        private const val TAG = "NodeSwitcherVM"

        /**
         * The valid cohort scopes for a node-ownership claim (CIRISServer v0.4.3):
         * who the owner is adding the node to. CIRISServer validates the
         * `cohort_scope` body field against exactly these values (else `400`).
         */
        val COHORT_SCOPES = listOf("self", "family", "community")

        /** Filename of the node list written to / read from a chosen USB folder. */
        const val NODE_LIST_FILENAME = "ciris-nodes.json"

        /**
         * NODE VENDOR DRIFT #28 (restored after the 2.9.28 re-vendor dropped it).
         *
         * Bounded retry (seconds) for an UNDETERMINED mode probe during a node
         * switch — brain folded but not answering yet (CIRISServer#390). Short,
         * unlike the startup budget: the switch target is a node the user can
         * already see running, so a brain still binding is the rare case, and
         * this delay sits inside the switch spinner.
         */
        private const val SWITCH_MODE_POLLS = 10

        private val NODE_LIST_JSON = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    private val _profiles = MutableStateFlow<List<NodeProfile>>(emptyList())
    val profiles: StateFlow<List<NodeProfile>> = _profiles.asStateFlow()

    private val _activeProfileId = MutableStateFlow<String?>(null)
    val activeProfileId: StateFlow<String?> = _activeProfileId.asStateFlow()

    private val _isSwitching = MutableStateFlow(false)
    val isSwitching: StateFlow<Boolean> = _isSwitching.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Transient success notice (e.g. "Saved 3 nodes to USB"); cleared by the UI. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /**
     * NODE VENDOR DRIFT #28 (restored after the 2.9.28 re-vendor dropped it).
     *
     * The node-vs-agent mode re-derived for the most recently switched-to node
     * (CIRISServer#390). The gate is probed once at startup against the ORIGINAL
     * node, so without a re-derive here a switch from an agent to a bare node
     * (or back) left the whole UI branching on the OLD node's answer — stale
     * mode on node switch was a live bug. `CIRISApp` collects this to keep its
     * composable gate (and the startup lights count) in step; the shared API
     * client's own gate is pushed directly in [switchTo]. Null until the device
     * last switched to has answered: what another one said is not this one's.
     */
    private val _switchedMode = MutableStateFlow<ClientMode?>(null)
    val switchedMode: StateFlow<ClientMode?> = _switchedMode.asStateFlow()

    /**
     * Session-scoped, in-memory nodes the user added by URL or NodeCode this run
     * (NOT persisted — #125). Carried across [reload] so a live owned-nodes refresh
     * doesn't drop a node the user just typed in. Keyed/de-duped by [NodeProfile.id].
     *
     * AN IMMUTABLE LIST IN A STATE FLOW, replaced whole and atomically. It was a
     * plain mutable list: [reload] reads it on a background dispatcher while
     * [forgetWipedNode], [removeProfile] and an add change it from another
     * thread, and the reader threw `ConcurrentModificationException` (seen in CI
     * as a stray exception charged to the next test, CIRISClient PR #306; in the
     * app it is a crash of the switcher's reload). A reader now takes whichever
     * whole list is current.
     */
    private val sessionProfiles = MutableStateFlow<List<NodeProfile>>(emptyList())

    /**
     * Whether the owned-nodes projection was READ (CSD-035 §2.2). A failed read
     * still lists the local node so the loopback stays usable, and that fallback
     * row must not be mistaken for "you own this one node and nothing else".
     * Null while the first read is in flight.
     */
    private val _ownedNodesRead = MutableStateFlow<OwnedNodesRead?>(null)
    val ownedNodesRead: StateFlow<OwnedNodesRead?> = _ownedNodesRead.asStateFlow()

    /**
     * What the last read answered, or null when it did not answer: whom the device names as owner, and what it lists.
     * [profiles] is the app's own list and always holds this device, listed or not; this is what the device said.
     */
    private val _ownedAnswer = MutableStateFlow<OwnedNodesDto?>(null)
    val ownedAnswer: StateFlow<OwnedNodesDto?> = _ownedAnswer.asStateFlow()

    /** How many callers wait for the read just now, and what was known before the first of them asked. */
    private var ownedAskers = 0
    private var ownedKnown: OwnedNodesRead? = null

    /** A caller that leaves before the answer (the app moved on to another page) leaves things as they were known. */
    private suspend fun askOwned(): OwnedNodesDto {
        if (ownedAskers++ == 0) ownedKnown = _ownedNodesRead.value
        _ownedNodesRead.value = OwnedNodesRead.Loading
        try {
            return apiClient.getOwnedNodes()
        } catch (e: kotlinx.coroutines.CancellationException) {
            if (ownedAskers == 1) _ownedNodesRead.compareAndSet(OwnedNodesRead.Loading, ownedKnown)
            throw e
        } finally {
            ownedAskers--
        }
    }

    val activeProfile: NodeProfile?
        get() = _profiles.value.firstOrNull { it.id == _activeProfileId.value }

    /**
     * Reload the node list LIVE. **CEG-native, no client cache:** the list is the
     * set of nodes this fed ID owns — the local node's `delegates_to(user → node)`
     * owner-binding objects, read via `GET /v1/setup/owned-nodes` (now
     * self-replicated across the owner's devices). The local node (the one this app
     * launches + drives at [CIRISApiClient.LOCAL_NODE_URL]) is always listed once
     * self-claimed. Owned REMOTE nodes are listed by their `key_id` but carry no
     * reachable endpoint yet — mesh addressing by key_id is a separate transport
     * phase (see [switchTo]). Any node the user added this session ([saveProfile] /
     * [connectByNodeCode]) is appended (de-duped). If the local node can't be
     * reached, fall back to a bare local-node entry so the loopback stays usable.
     *
     * @return what the node answered, or null when the list could not be read.
     */
    suspend fun reload(): ai.ciris.mobile.shared.models.federation.OwnedNodesDto? {
        val owned = try {
            askOwned().also { _ownedAnswer.value = it; _ownedNodesRead.value = OwnedNodesRead.Read }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[reload] owned-nodes unavailable (${errorForLog(e)}) — local node only")
            _ownedAnswer.value = null
            _ownedNodesRead.value = switcherReadFailed(e)
            null
        }

        // Fed-ID presence for the logged-in owner: owner key_id present = has a
        // fed-ID; null/blank = legacy WA owner with no fed-ID (offer Add Fed ID);
        // owned==null = unknown (leave the entry hidden).
        _ownerHasFedId.value = owned?.let { !it.owner.isNullOrBlank() }

        val projected: List<NodeProfile> = if (owned != null) {
            PlatformLogger.i(
                TAG,
                "[reload] owned-nodes projection: owner=${owned.owner} nodes=${owned.nodes.size} — " +
                    owned.nodes.joinToString { "${it.keyId}(self=${it.isSelf})" },
            )
            // Ensure the local node is always present even if owned-nodes hasn't
            // listed a self entry yet (e.g. freshly booted, not yet self-claimed).
            val fromGraph = owned.nodes.map { on ->
                if (on.isSelf) {
                    localNodeProfile(on.keyId)
                } else {
                    // An owned REMOTE node — present per the graph but URL-less:
                    // reachable over the mesh by key_id, which is not wired yet.
                    NodeProfile(
                        id = on.keyId,
                        // The owner's own name for it, where they gave one.
                        name = on.label?.takeIf { it.isNotBlank() } ?: on.keyId,
                        baseUrl = "",
                        pinnedKeyId = on.keyId,
                        isOwned = true,
                    )
                }
            }
            if (fromGraph.any { it.isLocal }) fromGraph else listOf(localNodeProfile(null)) + fromGraph
        } else {
            // Local node unreachable for the projection — still list it so the
            // loopback node remains selectable/usable (the common, field-proven case).
            listOf(localNodeProfile(null))
        }

        // Append session-added nodes the projection didn't already represent
        // (de-dup by id, then by pinned key_id).
        val projectedIds = projected.map { it.id }.toSet()
        val projectedKeys = projected.mapNotNull { it.pinnedKeyId }.toSet()
        val extra = sessionProfiles.value.filter { sp ->
            sp.id !in projectedIds && (sp.pinnedKeyId == null || sp.pinnedKeyId !in projectedKeys)
        }
        _profiles.value = projected + extra
        PlatformLogger.i(
            TAG,
            "[reload] FINAL node list: ${_profiles.value.size} — " +
                _profiles.value.joinToString { "${it.id}(local=${it.isLocal}, owned=${it.isOwned})" },
        )

        // Keep the current selection if it's still present, else default to local.
        val current = _activeProfileId.value
        _activeProfileId.value = _profiles.value.firstOrNull { it.id == current }?.id
            ?: _profiles.value.firstOrNull { it.isLocal }?.id
            ?: _profiles.value.firstOrNull()?.id
        return owned
    }

    /**
     * The canonical local-node profile, tagged with its CEG key_id when the device's answer lists it. Only then is it known
     * to be this person's: without an answer, or with one that does not list it, nothing says who owns this device.
     */
    private fun localNodeProfile(keyId: String?): NodeProfile = NodeProfile(
        id = NodeProfile.idFor(CIRISApiClient.LOCAL_NODE_URL),
        name = NodeProfile.LOCAL_STORED_NAME,
        baseUrl = CIRISApiClient.LOCAL_NODE_URL,
        pinnedKeyId = keyId,
        isLocal = true,
        isOwned = keyId != null,
    )

    /** A line of this page, in the person's language: what went wrong, or what went right. */
    private fun said(key: String, vararg params: Pair<String, String>): String =
        ai.ciris.mobile.shared.localization.LocalizationHelper.getString(key, params.toMap())

    /** What a line calls a node: this device by the bundle's name for it, every other by its own. */
    private fun shownName(profile: NodeProfile): String =
        if (profile.isLocal && profile.name == NodeProfile.LOCAL_STORED_NAME) said("mobile.identity_node_this") else profile.name

    private fun profileAt(address: String): NodeProfile? =
        _profiles.value.firstOrNull { it.baseUrl.isNotBlank() && sameAddress(NodeRoutes.baseFor(it.baseUrl), address) }

    /** What another device is called: the name it has here, else its [address]. */
    fun nameAt(address: String): String = profileAt(address)?.takeIf { !it.isLocal }?.name ?: address

    /** Insert or replace a session profile in both the in-memory list and the UI flow. */
    private fun upsertSessionProfile(profile: NodeProfile) {
        sessionProfiles.update { held ->
            if (held.any { it.id == profile.id }) held.map { if (it.id == profile.id) profile else it } else held + profile
        }
        val cur = _profiles.value.toMutableList()
        val ci = cur.indexOfFirst { it.id == profile.id }
        if (ci >= 0) cur[ci] = profile else cur.add(profile)
        _profiles.value = cur
    }

    /**
     * Add or update a node profile (by URL) for THIS session only. Mirrors the
     * add/edit path of ServerConnectionScreen but holds a full [NodeProfile] in
     * memory rather than persisting it (#125 — no client cache).
     */
    fun saveProfile(name: String, baseUrl: String, sessionToken: String? = null) {
        val normalized = baseUrl.trim().trimEnd('/')
        upsertSessionProfile(
            NodeProfile(
                id = NodeProfile.idFor(normalized),
                name = name.ifBlank { normalized },
                baseUrl = normalized,
                sessionToken = sessionToken,
                lastUsedEpochMs = kotlinx.datetime.Clock.System.now().toEpochMilliseconds(),
            ),
        )
    }

    fun removeProfile(id: String) {
        sessionProfiles.update { held -> held.filterNot { it.id == id } }
        _profiles.value = _profiles.value.filterNot { it.id == id }
        // A live owned/local node reappears on the next reload — only session-added
        // nodes are truly removable. That is by design: the graph is the truth.
    }

    /**
     * Forget [wiped] after a Data Management wipe (CIRISClient#87). The rule is
     * [ai.ciris.mobile.shared.auth.profilesAfterWipe] — by identity, not by URL
     * alone, so every other node stays. Applied to the session-added nodes too,
     * so a later [reload] cannot merge the dead node (or its token) back.
     */
    fun forgetWipedNode(wiped: ai.ciris.mobile.shared.auth.WipedNode) {
        sessionProfiles.update { held -> ai.ciris.mobile.shared.auth.profilesAfterWipe(held, wiped) }
        val kept = ai.ciris.mobile.shared.auth.profilesAfterWipe(_profiles.value, wiped)
        _profiles.value = if (kept.any { it.isLocal }) kept else listOf(localNodeProfile(null)) + kept
        // Same selection rule as [reload]: keep it if it survived, else local.
        val current = _activeProfileId.value
        _activeProfileId.value = _profiles.value.firstOrNull { it.id == current }?.id
            ?: _profiles.value.firstOrNull { it.isLocal }?.id
        PlatformLogger.i(
            TAG,
            "[forgetWipedNode] key=${wiped.keyId ?: "<unknown>"} @ ${wiped.baseUrl} — " +
                "node list now ${_profiles.value.size}: " + _profiles.value.joinToString { it.id },
        )
    }

    /**
     * Rename a node in place for this session (in-memory; reverts on the next live
     * [reload] for graph-derived nodes). Used by the Manage Nodes CRUD surface.
     */
    fun renameProfile(id: String, newName: String) {
        val name = newName.trim()
        if (name.isBlank()) return
        val existing = _profiles.value.firstOrNull { it.id == id } ?: return
        upsertSessionProfile(existing.copy(name = name))
    }

    /**
     * Re-token a session profile: replace (or clear when blank) the in-memory
     * session token. Manage Nodes "retoken" affordance.
     */
    fun retokenProfile(id: String, token: String?) {
        val existing = _profiles.value.firstOrNull { it.id == id } ?: return
        val trimmed = token?.trim()?.takeIf { it.isNotBlank() }
        upsertSessionProfile(existing.copy(sessionToken = trimmed))
    }

    /**
     * Switch the active node. Repoints the shared API client at the chosen node and
     * applies its token (in memory — the session token is NOT persisted, #125), then
     * marks it active. Screens observing [activeProfileId] should reload their data.
     *
     * The device is asked first. The app does not go to one whose CIRIS is too old for it ([NodeRoutes.servesOldEdition]):
     * nothing but the page that turns it away could be drawn there. A device that does not answer is not called old.
     *
     * REMOTE-by-key_id is OUT OF SCOPE: an owned remote node from the live
     * owned-nodes projection carries no reachable endpoint (`baseUrl == ""`).
     * Selecting one is refused, and the line says what is missing, until mesh
     * addressing-by-key_id is wired.
     */
    fun switchTo(profile: NodeProfile) {
        if (_isSwitching.value) return
        // TODO(#125 mesh-addressing phase): reach an owned remote node by its
        // key_id over the mesh. Today owned-nodes returns only {key_id, is_self}
        // with no endpoint, so a URL-less node cannot be selected. Nodes added by
        // URL / NodeCode this session DO carry a baseUrl and remain switchable.
        if (profile.baseUrl.isBlank()) {
            _error.value = said("mobile.manage_nodes_switch_no_address", "name" to shownName(profile))
            return
        }
        // Before the first request: `http://` goes to this device and to addresses at home only (CSD-084).
        val address = NodeRoutes.baseFor(profile.baseUrl)
        if (!mayConnect(address)) {
            _error.value = said("mobile.address_not_encrypted", "address" to address, "example" to HOME_ADDRESS_EXAMPLE)
            return
        }
        _isSwitching.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                val caps = asAgentUser { apiClient.getNodeCapabilities(NodeRoutes.baseFor(profile.baseUrl)) }
                if (NodeRoutes.servesOldEdition(caps)) {
                    PlatformLogger.w(TAG, "[switchTo] '${profile.id}' ${NodeRoutes.refusal(caps)}: not switched")
                    _error.value = if (profile.isLocal) said("mobile.node_too_old_for_app")
                        else said("mobile.device_too_old_for_app", "name" to profile.name)
                    return@launch
                }
                PlatformLogger.i(TAG, "[switchTo] Switching to node '${profile.id}' @ ${profile.baseUrl} (local=${profile.isLocal})")
                // The session in hand stays with its node; the profile's own, if it has one, is set below (CSD-084).
                apiClient.keepSessionWithCurrentNode()
                apiClient.updateBaseUrl(profile.baseUrl)
                // Apply (or skip) the node's session token on the shared client.
                // In-memory only — #125 drops cross-launch token persistence.
                if (profile.isAuthenticated) {
                    apiClient.setAccessToken(profile.sessionToken!!)
                }
                val now = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
                _switchedMode.value = null
                _activeProfileId.value = profile.id
                _profiles.value = _profiles.value.map {
                    if (it.id == profile.id) it.copy(lastUsedEpochMs = now) else it
                }
                // NODE VENDOR DRIFT #28 (restored after the 2.9.28 re-vendor
                // dropped it): re-derive the ONE node-vs-agent gate against the
                // NEW node (CIRISServer#390) — the startup probe answered for
                // the node we just left, and branching the UI on that stale
                // verdict was a live bug. After marking active, so screens
                // reloading off [activeProfileId] are not held behind the
                // probe. Non-fatal: a failed probe must not fail the switch.
                deriveModeFor(profile.baseUrl)
                PlatformLogger.i(
                    TAG,
                    "[switchTo] active='${profile.id}' — node list (${_profiles.value.size}): " +
                        _profiles.value.joinToString { "${it.id}(local=${it.isLocal}, active=${it.id == profile.id})" },
                )
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "[switchTo] Failed: ${errorForLog(e)}")
                _error.value = said("mobile.manage_nodes_switch_failed", "name" to shownName(profile))
            } finally {
                _isSwitching.value = false
            }
        }
    }

    /**
     * Server Connection moved the app to [address], away from the active device, which is too old for it: the one there is
     * active from now on. That page asked it, kept its address and moved the client; here it only takes the other's place.
     */
    fun movedTo(address: String) {
        val profile = profileAt(address) ?: run { saveProfile("", address); profileAt(address) } ?: return
        _switchedMode.value = null
        _activeProfileId.value = profile.id
        viewModelScope.launch { deriveModeFor(profile.baseUrl) }
    }

    /**
     * NODE VENDOR DRIFT #28 (restored after the 2.9.28 re-vendor dropped it).
     *
     * Probe the switched-to node's merged `/v1/system/health` and re-derive the
     * node-vs-agent gate (CIRISServer#390). Pushes the verdict into the shared
     * API client (so its endpoint gating follows the new node) and publishes it
     * on [switchedMode] for `CIRISApp`'s composable gate.
     *
     * UNDETERMINED (`agent.folded && !reachable` — a brain EXISTS but is not
     * answering yet) is retried briefly and then GIVEN UP on without touching
     * the gate: latching NODE against a brain we know exists is the exact
     * defect this probe replaces, and keeping the previous verdict beats
     * committing a wrong one. No `getSystemStatus` fallback here, deliberately:
     * after [CIRISApiClient.updateBaseUrl] it would hit the very same
     * `/v1/system/health` on the very same base URL — a switch target carries
     * ONE URL, so there is no second port to ask.
     *
     * The setup-status question (CIRISAgent#1075) is asked too, exactly as
     * `CIRISApp`'s startup gate asks it: a brain that is up but still
     * unconfigured runs 10 wizard services and reports `cognitive_state=SETUP`,
     * and promoting THAT to AGENT on a switch would restart the 503 poll storm
     * against the new node. [CIRISApiClient.updateBaseUrl] has already
     * repointed the SDK instances, so this asks the node we switched TO. A
     * failed probe defaults to `false` — never a downgrade.
     */
    private suspend fun deriveModeFor(baseUrl: String) {
        try {
            // On a node that forwards the assistant's routes, the assistant's own SETUP in the folded
            // health answers; elsewhere the setup status, as before (brainUnconfiguredFrom, CIRISClient#605).
            val forwards = apiClient.getNodeCapabilities(baseUrl)
                .hasFeature(ai.ciris.mobile.shared.models.capability.Capability.NODE_FORWARDS_AGENT_ROUTES)
            val setupStatusUnconfigured = !forwards && runCatching {
                val s = apiClient.getSetupStatus().data
                s.setup_required && !s.has_env_file
            }.getOrDefault(false)
            var health = apiClient.getNodeHealth(baseUrl)
            var brainUnconfigured = brainUnconfiguredFrom(forwards, health.cognitiveState, setupStatusUnconfigured)
            var probe = clientModeFrom(
                health.cognitiveState, health.serviceCount,
                health.agentFolded, health.agentReachable,
                brainUnconfigured,
            )
            var polls = 0
            while (probe.undetermined && polls < SWITCH_MODE_POLLS) {
                kotlinx.coroutines.delay(1000)
                polls++
                runCatching { apiClient.getNodeHealth(baseUrl) }.onSuccess { nh ->
                    health = nh
                    brainUnconfigured = brainUnconfiguredFrom(forwards, nh.cognitiveState, setupStatusUnconfigured)
                    probe = clientModeFrom(
                        nh.cognitiveState, nh.serviceCount,
                        nh.agentFolded, nh.agentReachable,
                        brainUnconfigured,
                    )
                }
            }
            if (probe.undetermined) {
                PlatformLogger.w(
                    TAG,
                    "[switchTo] mode UNDETERMINED after ${polls}s (brain folded, not answering) — keeping the previous gate rather than latching NODE",
                )
                return
            }
            apiClient.setClientMode(probe.mode)
            _switchedMode.value = probe.mode
            PlatformLogger.i(
                TAG,
                "[switchTo] clientMode re-derived for $baseUrl → ${probe.mode} " +
                    "(cognitive_state=${health.cognitiveState}, services=${health.serviceCount}, " +
                    "folded=${health.agentFolded}, reachable=${health.agentReachable}, " +
                    "brainUnconfigured=$brainUnconfigured)",
            )
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[switchTo] mode probe failed for $baseUrl (${errorForLog(e)}) — keeping the previous gate")
        }
    }

    fun clearError() { _error.value = null }

    fun clearNotice() { _notice.value = null }

    // ─── Save / Restore node list to USB (private/offline sneakernet) ──────────
    //
    // After #125 the client is stateless: the switcher derives its list LIVE from
    // owned-nodes, and owned bindings self-replicate to the owner's devices ONLY
    // over their mesh (once announced/connected). An owner who stays PRIVATE — or
    // sets up a fresh/offline device — has no way to carry their known nodes
    // across devices. This is the USB sneakernet for the node list, mirroring the
    // fed-ID USB import UX. Restored nodes carry a baseUrl, so they land in the
    // session list AND become switchable — which also fills the interim
    // remote-reachability gap until mesh addressing-by-key_id is wired.

    /**
     * The nodes worth carrying to another device: everything EXCEPT this device's
     * pure local-loopback entry (its [CIRISApiClient.LOCAL_NODE_URL] is
     * device-specific, not portable). Owned remotes with an empty baseUrl are
     * included for completeness; the switchable value is the ones with a real
     * endpoint (session/URL/NodeCode-added).
     */
    private fun exportableNodes(): List<NodeProfile> =
        _profiles.value.filterNot { it.isLocal || it.baseUrl == CIRISApiClient.LOCAL_NODE_URL }

    /**
     * Serialize the user's known nodes to the portable node-list JSON. Pure +
     * testable — the file write is [saveNodeListToUsb]'s job.
     */
    fun exportNodeListJson(): String =
        NODE_LIST_JSON.encodeToString(
            ExportedNodeList(
                nodes = exportableNodes().map {
                    ExportedNode(keyId = it.pinnedKeyId.orEmpty(), name = it.name, baseUrl = it.baseUrl)
                },
            ),
        )

    /**
     * Parse a portable node-list JSON and ADD each switchable entry (non-empty
     * baseUrl) into the in-memory session list so it shows in the switcher and can
     * be switched to. De-dupes by [NodeProfile.idFor] (the normalised baseUrl), so
     * re-importing the same node just refreshes it. Returns the count added. Pure +
     * testable — the file read is [restoreNodeListFromUsb]'s job.
     */
    fun importNodeListJson(json: String): Int {
        val parsed = try {
            NODE_LIST_JSON.decodeFromString<ExportedNodeList>(json)
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[importNodeListJson] parse failed: ${errorForLog(e)}")
            _error.value = said("mobile.manage_nodes_usb_not_a_list", "file" to NODE_LIST_FILENAME)
            return 0
        }
        var added = 0
        for (entry in parsed.nodes) {
            val url = entry.baseUrl.trim().trimEnd('/')
            // Owned remotes carry no endpoint yet (not switchable) and a foreign
            // device's loopback is meaningless here — skip both.
            if (url.isBlank() || url == CIRISApiClient.LOCAL_NODE_URL) continue
            upsertSessionProfile(
                NodeProfile(
                    id = NodeProfile.idFor(url),
                    name = entry.name.ifBlank { url },
                    baseUrl = url,
                    pinnedKeyId = entry.keyId.ifBlank { null },
                ),
            )
            added++
        }
        PlatformLogger.i(TAG, "[importNodeListJson] restored $added switchable node(s)")
        return added
    }

    /** Write the node list to [NODE_LIST_FILENAME] in the chosen USB [dir]. */
    fun saveNodeListToUsb(dir: String) {
        val target = dir.trim()
        if (target.isBlank()) return
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            val count = exportableNodes().size
            val ok = writeTextFile(target, NODE_LIST_FILENAME, exportNodeListJson())
            if (ok) {
                PlatformLogger.i(TAG, "[saveNodeListToUsb] wrote $count node(s) to $target/$NODE_LIST_FILENAME")
                _notice.value = said("mobile.manage_nodes_usb_saved", "file" to NODE_LIST_FILENAME, "count" to count.toString())
            } else {
                _error.value = said("mobile.manage_nodes_usb_not_saved", "file" to NODE_LIST_FILENAME)
            }
        }
    }

    /** Read [NODE_LIST_FILENAME] from the chosen USB [dir] and add its nodes. */
    fun restoreNodeListFromUsb(dir: String) {
        val target = dir.trim()
        if (target.isBlank()) return
        _error.value = null
        _notice.value = null
        viewModelScope.launch {
            val json = readTextFile(target, NODE_LIST_FILENAME)
            if (json == null) {
                _error.value = said("mobile.manage_nodes_usb_no_file", "file" to NODE_LIST_FILENAME)
                return@launch
            }
            val count = importNodeListJson(json)
            if (count > 0) {
                _notice.value = said("mobile.manage_nodes_usb_restored", "file" to NODE_LIST_FILENAME, "count" to count.toString())
            } else if (_error.value == null) {
                _notice.value = said("mobile.manage_nodes_usb_none", "file" to NODE_LIST_FILENAME)
            }
        }
    }

    private val _fedIdAdd = MutableStateFlow<FedIdAdd>(FedIdAdd.Idle)
    /** Where Add Federation ID stands. Its own: [error] is Manage Nodes' (CIRISClient#701). */
    val fedIdAdd: StateFlow<FedIdAdd> = _fedIdAdd.asStateFlow()

    /** Add Federation ID opens: what the last visit came to is put away. An add that is still out stays, and is never sent again. */
    fun enterAddFedId() {
        if (_fedIdAdd.value != FedIdAdd.Running) _fedIdAdd.value = FedIdAdd.Idle
    }

    /** What an add came to ([outcome]) has been said to the person: it is put away, and not said a second time. */
    fun fedIdAddSaid(outcome: FedIdAdd) {
        if (outcome != FedIdAdd.Running) _fedIdAdd.compareAndSet(outcome, FedIdAdd.Idle)
    }

    /**
     * **Does the logged-in owner already have a federation ID?** — detected from the
     * local node's `GET /v1/setup/owned-nodes` projection: [OwnedNodesDto.owner] is
     * the bound owner's *fed-ID key_id*, and is null/blank when the node is owned the
     * legacy way (a password/OAuth ROOT WA with NO fed-ID). Within the management UI
     * the user is always the authenticated owner, so:
     *   - `false` = owner is bound but has NO fed-ID → offer "Add Federation ID".
     *   - `true`  = owner already has a fed-ID → hide the entry.
     *   - `null`  = unknown (owned-nodes not reachable) → hide the entry (fail-closed;
     *     don't offer an upgrade we can't reason about).
     * Refreshed on every [reload].
     */
    private val _ownerHasFedId = MutableStateFlow<Boolean?>(null)
    val ownerHasFedId: StateFlow<Boolean?> = _ownerHasFedId.asStateFlow()

    /**
     * **Upgrade THIS device's local node to a fed-ID owner-binding** — the
     * WAs-need-fed-IDs migration (the agent team's 2.9.7). For a node owned the
     * legacy way (a password/OAuth ROOT WA with NO fed-ID), this mints the owner's
     * hardware-rooted fed-ID (secure-only: YubiKey → TPM → software, the app does
     * NO crypto) and re-roots the node on it via `POST /v1/self/upgrade-owner` —
     * the existing login is PRESERVED (non-destructive owner-binding model).
     *
     * Requires the caller to be authenticated as the existing owner (the shared
     * client carries that session). [associateKeyId] is reserved for the
     * adopt-existing-fed-ID path (pkcs11/provision=false) — left for the YubiKey
     * reclaim case; null mints a fresh hardware-rooted fed-ID.
     */
    fun upgradeToFedId(
        label: String? = null,
        announce: Boolean = false,
    ) {
        if (_fedIdAdd.value == FedIdAdd.Running) return
        _fedIdAdd.value = FedIdAdd.Running
        _notice.value = null
        viewModelScope.launch { _fedIdAdd.value = addFedId(label, announce) }
    }

    private suspend fun addFedId(label: String?, announce: Boolean): FedIdAdd {
        try {
            // 1) Mint the owner's fed-ID on the local node (owner-gated; uses the
            //    current owner session). Secure-only — substrate auto-picks custody.
            //    A validated, non-generic label is passed by the guided flow to
            //    avoid the ciris-client-user identity collision.
            apiClient.mintUserIdentity(
                label = label?.trim()?.ifBlank { null },
                backend = null,
                localNodeUrl = CIRISApiClient.LOCAL_NODE_URL,
            )
            // 2) Re-root the existing node on the just-minted fed-ID (login
            //    preserved — non-destructive owner-binding model).
            apiClient.upgradeOwnerToFedId(localNodeUrl = CIRISApiClient.LOCAL_NODE_URL)
            PlatformLogger.i(TAG, "[upgradeToFedId] node re-rooted on a fed-ID owner-binding")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.e(TAG, "[upgradeToFedId] failed: ${errorForLog(e)}")
            val refusal = refusalOrNoAnswer(e)
            // No answer: the ID may be there all the same, so this device's list is asked.
            if (refusal == null) reload()
            return FedIdAdd.NotAdded(refusal, announceNotSent = announce && refusal == null)
        }

        // 3) If the user chose to announce, promote the owner-binding
        //    self→FEDERATION + enable the identity announce. This is UPSTREAM
        //    of traces/community. The federation sees the binding at once; only
        //    the node's own identity announce waits for its next start. Non-fatal
        //    — a failed announce must not undo the (successful) fed-ID upgrade, so
        //    it is an outcome of its own rather than an error (mirrors first-run
        //    handling).
        var said = listOf("mobile.add_fedid_added", "mobile.add_fedid_private")
        if (announce) {
            try {
                val ann = apiClient.announceOwnership(localNodeUrl = CIRISApiClient.LOCAL_NODE_URL)
                // The next start only where the answer promises it, as Share my code says it.
                said = listOf(
                    "mobile.add_fedid_added",
                    if (ann.nextStartAnnounced == true) "mobile.contact_code_reach_done_next_start" else "mobile.contact_code_reach_done",
                )
                PlatformLogger.i(
                    TAG,
                    "[upgradeToFedId] announced to federation owner=${ann.owner} " +
                        "scope=${ann.cohortScope} effect=${ann.announceTakesEffect}",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[upgradeToFedId] federation announce failed (non-fatal): ${errorForLog(e)}")
                reload()
                return FedIdAdd.NotAnnounced(refusalOrNoAnswer(e))
            }
        }

        // There is no step 4. The reasoning-traces opt-in
        // (`PUT /v1/my-data/accord-settings`) is the Data card's write
        // (CSD-039): it used to be issued from here as well, against
        // `baseUrl` — a host that does not exist on a run-without-AI
        // install — with the failure swallowed, so a person who ticked
        // "send traces" was told nothing (CSD-086 §3). One write path,
        // read back where it is written; the catch-up points at it.

        _notice.value = said.joinToString(" ") { ai.ciris.mobile.shared.localization.LocalizationHelper.getString(it) }
        reload()
        return FedIdAdd.Done(said)
    }

    /** The device's no, or null where no answer came: then nothing is known. */
    private fun refusalOrNoAnswer(e: Exception): NodeRefusal? = (e as? NodeRefusal)?.takeUnless { it.isNoAnswer() }

    // ─── Connect-by-NodeCode: decode → connect → identity-pin → claim ─────────
    //
    // The secure "become admin of a remote node" bootstrap (CEG §0.10). The
    // founder enters a node's CIRIS-V1- code (pasted or scanned). We decode it
    // LOCALLY (no server round-trip to learn what node it is), derive a base URL
    // from the transport hint, connect, then identity-pin: fetch the node's own
    // served NodeCode and refuse unless its key_id + pubkey match the decoded
    // code. Only a pinned node is added as a session profile.

    private val _bootstrap = MutableStateFlow(NodeBootstrapState())
    val bootstrap: StateFlow<NodeBootstrapState> = _bootstrap.asStateFlow()

    fun clearBootstrap() { pinRun++; _bootstrap.value = NodeBootstrapState() }

    /**
     * Which press of Connect & pin the state belongs to. An answer belongs to the code it was asked for: once the code was
     * edited or its panel closed ([clearBootstrap]), what is still out comes to nothing, neither a line nor a node.
     */
    private var pinRun = 0

    /** A code whose node was not added, and why: typed for the page that draws it, in words for the one that draws words. */
    private fun notPinned(problem: PinProblem, decoded: DecodedNodeCode? = null, address: String? = null) = NodeBootstrapState(
        decoded = decoded,
        pinProblem = problem,
        pinAddress = address,
        error = said(problem.messageKey, "address" to address.orEmpty(), "example" to HOME_ADDRESS_EXAMPLE),
        phase = if (problem == PinProblem.NO_ADDRESS) BootstrapPhase.NEED_URL else BootstrapPhase.IDLE,
    )

    /** The connect step still out (reads only); the Claim page's next opening doesn't wait for it. */
    private var connectJob: kotlinx.coroutines.Job? = null

    /**
     * The Claim page opens (CIRISClient#701): what the last visit reached, was told or was refused is put away, and the two
     * things the page needs first are asked. A claim that is still out stays as it is: it is waited for, never sent again.
     */
    fun enterClaim() {
        if (!_bootstrap.value.claimInProgress) {
            connectJob?.cancel()
            clearBootstrap()
        }
        readClaimAge()
        checkLocalSigner()
    }

    /**
     * Derive a reachable base URL from a decoded code's [DecodedNodeCode.transportHint].
     * Accepts an explicit [overrideUrl] for when the hint is absent/unusable.
     * Normalises like [NodeProfile.idFor]. Returns null when nothing usable.
     */
    private fun baseUrlFor(decoded: DecodedNodeCode, overrideUrl: String?): String? {
        val raw = overrideUrl?.takeIf { it.isNotBlank() }
            ?: decoded.transportHint?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        return raw?.trim()?.trimEnd('/')
    }

    /**
     * Connect to a node from a pasted/scanned NodeCode and identity-pin it.
     *
     * On success a verified [NodeProfile] (carrying the pinned key_id + pubkey)
     * is added (session-only) and the bootstrap state reports
     * [NodeBootstrapState.pinnedProfile] so the UI can offer "Claim admin" next.
     * [overrideUrl] lets the user supply the base URL when the code carries no
     * usable transport hint.
     */
    fun connectByNodeCode(code: String, name: String? = null, overrideUrl: String? = null) {
        if (_bootstrap.value.inProgress) return
        val run = ++pinRun
        // Capture the raw CIRIS-V1- code now: the claim step hands it verbatim to
        // the LOCAL node, which re-decodes + signs the owner-binding delegation.
        _bootstrap.value = NodeBootstrapState(inProgress = true, phase = BootstrapPhase.DECODING, nodeCode = code)
        connectJob = viewModelScope.launch {
            val decoded = try {
                NodeCodeCodec.decode(code)
            } catch (e: NodeCodeException) {
                PlatformLogger.w(TAG, "[connectByNodeCode] decode failed: ${errorForLog(e)}")
                if (run == pinRun) _bootstrap.value = notPinned(PinProblem.UNDECODABLE)
                return@launch
            }

            val baseUrl = baseUrlFor(decoded, overrideUrl)
            if (baseUrl == null) {
                if (run == pinRun) _bootstrap.value = notPinned(PinProblem.NO_ADDRESS, decoded)
                return@launch
            }

            if (!mayConnect(baseUrl)) {
                if (run == pinRun) _bootstrap.value = notPinned(PinProblem.UNENCRYPTED, decoded, baseUrl)
                return@launch
            }

            if (run != pinRun) return@launch
            _bootstrap.value = _bootstrap.value.copy(decoded = decoded, phase = BootstrapPhase.PINNING)
            try {
                // Identity-pin: the node must serve back a NodeCode matching the
                // one we decoded. Refuse on any mismatch (defeats a spoof node).
                val served = apiClient.getNodeCode(baseUrl)
                val servedDecoded = NodeCodeCodec.decode(served.code)
                if (run != pinRun) return@launch
                // A v3 code also commits to the node's ML-DSA-65 key: the node must serve
                // the same commitment, or this is not the node the code names (CC 2.6.8).
                if (!servedCodeMatches(scanned = decoded, served = servedDecoded)) {
                    PlatformLogger.e(
                        TAG,
                        "[connectByNodeCode] PIN MISMATCH: scanned key=${decoded.keyId} served=${servedDecoded.keyId}",
                    )
                    _bootstrap.value = notPinned(PinProblem.MISMATCH, decoded, baseUrl)
                    return@launch
                }

                val profile = NodeProfile(
                    id = NodeProfile.idFor(baseUrl),
                    name = (name ?: decoded.aliasHint ?: served.aliasHint).orEmpty().ifBlank { baseUrl },
                    baseUrl = baseUrl,
                    lastUsedEpochMs = kotlinx.datetime.Clock.System.now().toEpochMilliseconds(),
                    pinnedKeyId = decoded.keyId,
                    pinnedPubkeyBase64 = decoded.pubkeyEd25519Base64,
                )
                upsertSessionProfile(profile)
                PlatformLogger.i(TAG, "[connectByNodeCode] pinned node '${profile.id}' @ $baseUrl key=${decoded.keyId}")
                _bootstrap.value = _bootstrap.value.copy(
                    decoded = decoded,
                    pinnedProfile = profile,
                    phase = BootstrapPhase.PINNED,
                    inProgress = false,
                    error = null,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "[connectByNodeCode] connect/pin failed: ${errorForLog(e)}")
                if (run == pinRun) _bootstrap.value = notPinned(PinProblem.NO_ANSWER, decoded, baseUrl)
            }
        }
    }

    /**
     * Claim ownership of a pinned target node — the owner becomes SYSTEM_ADMIN.
     *
     * ARCHITECTURE: the app is a NODE and does NO federation crypto. It DRIVES its
     * LOCAL node's `POST /v1/setup/claim-remote { node_code, claim_pin,
     * cohort_scope }`. The local node decodes the NodeCode, builds +
     * JCS-canonicalizes + HYBRID-SIGNS the owner-binding `delegates_to(user →
     * target, infra:*)` in its substrate with the owner's identity, and POSTs it
     * to the target node's `/v1/setup/root`. This call is a plain UNSIGNED
     * localhost POST; the local node authenticates the operator via the session.
     *
     * @param profile the identity-pinned target node (its decoded NodeCode is
     *        replayed as the `node_code` the local node claims).
     */
    fun claimAdmin(
        profile: NodeProfile,
        claimPin: String,
        cohortScope: String = "self",
    ) {
        if (_bootstrap.value.claimInProgress) return
        // A minor band on record: the claim never starts (CIRISClient#357). Not an error, and nothing to retry.
        if (_claimAge.value == ClaimAgeGate.ADULT_REQUIRED) return
        if (!profile.isPinned) {
            _bootstrap.value = _bootstrap.value.copy(claimError = "This node was not identity-pinned — cannot safely claim it.")
            return
        }
        if (claimPin.isBlank()) {
            _bootstrap.value = _bootstrap.value.copy(
                // The PIN is the node's claim_pin FILE; no console carries it (#184).
                claimError = ai.ciris.mobile.shared.localization.LocalizationHelper
                    .getString("mobile.claim_node_err_pin_blank"),
            )
            return
        }
        // The cohort scope (self|family|community) is required by the local node;
        // a missing/invalid value → 400. Validate before the round-trip.
        if (cohortScope !in COHORT_SCOPES) {
            _bootstrap.value = _bootstrap.value.copy(
                claimError = "Choose who this node belongs to (self, family, or community) before claiming it.",
            )
            return
        }
        // The target node's full NodeCode (captured during connect). The local
        // node re-decodes it and signs the owner-binding delegation against it. We
        // need the original CIRIS-V1- string, not just the pinned halves.
        val targetNodeCode = _bootstrap.value.nodeCode
        if (targetNodeCode.isNullOrBlank()) {
            _bootstrap.value = _bootstrap.value.copy(
                claimError = "Missing the node's code — re-scan or paste the CIRIS-V1- code before claiming.",
            )
            return
        }
        _bootstrap.value = _bootstrap.value.copy(
            claimInProgress = true,
            claimError = null,
            claimFailure = null,
            claimErrorDetail = null,
            claimMaybeYours = false,
            claimNoAnswer = null,
            claimedRole = null,
            claimAnchor = StepOutcome(),
            claimAnchorTemplate = null,
            claimAnchorDigest = null,
        )
        viewModelScope.launch { sendClaim(profile, targetNodeCode, claimPin, cohortScope) }
    }

    /**
     * The one place the claim leaves this device. **Before it is sent, the person's own age band is read**
     * (once; the screen asks on entry): a minor band on record ends here, with nothing signed and no claim sent
     * (Eric 2026-12-11, CIRISClient#357; CC 3.2: a binding whose owner a row on record places in a minor band
     * counts for nothing). No band on record (`unknown`), `adult`, or a read that got no answer all go on: the
     * refusal is only for a band the node holds.
     */
    internal suspend fun sendClaim(profile: NodeProfile, targetNodeCode: String, claimPin: String, cohortScope: String) {
        run {
            if (ensureClaimAge() == ClaimAgeGate.ADULT_REQUIRED) {
                PlatformLogger.i(TAG, "[claimAdmin] not started")
                _bootstrap.value = _bootstrap.value.copy(claimInProgress = false)
                return
            }
            try {
                // Drive the LOCAL node to claim the target. The local node does ALL
                // canonicalization + hybrid signing in its substrate; the app sends
                // only the NodeCode + PIN + cohort scope over plain localhost HTTP.
                // The address is the one this client reached and identity-pinned the
                // target at. 0.5.218 refuses another device's code with no
                // transport hint unless the claim names where it answers
                // (`claim.no_route`); a desktop or phone code has no hint.
                val resp = (claimSender ?: { code, pin, scope, url ->
                    apiClient.claimRemote(nodeCode = code, claimPin = pin, cohortScope = scope, targetUrl = url)
                }).invoke(targetNodeCode, claimPin.trim(), cohortScope, profile.baseUrl)
                PlatformLogger.i(TAG, "[claimAdmin] local node claimed ${profile.baseUrl} → role=${resp.role}")
                if (resp.role != null) claimsUnanswered -= profile.pinnedKeyId
                _bootstrap.value = _bootstrap.value.copy(
                    claimInProgress = false,
                    claimedRole = resp.role,
                    claimError = if (resp.role == null) resp.error else null,
                )
                // Refresh the node list LIVE (the claim minted a new owner-binding).
                reload()
                if (resp.role != null) anchorAfterRemoteClaim(profile.baseUrl, resp.waId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                // A cancelled scope is not a failed claim.
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "[claimAdmin] failed: ${errorForLog(e)}")
                // An answer is a NodeRefusal with an id, or a 4xx. Anything else (no answer at all, or a 5xx that names no
                // reason) doesn't say whether the claim landed: this device's own list is asked (CIRISClient#680).
                val refusal = e as? ai.ciris.mobile.shared.api.NodeRefusal
                if (refusal == null || refusal.isNoAnswer()) {
                    claimWithoutAnAnswer(profile)
                    return
                }
                // FOUR OUTCOMES, NOT TWO. See [ClaimFailure]: a wrong PIN, an
                // already-owned node, an unreachable target and a malformed
                // NodeCode need different next actions, and the previous
                // two-way split (PIN prose, else the raw message) made the
                // three non-PIN cases indistinguishable to an operator
                // claiming a fleet. Classified on the server's stable codes.
                val said = ai.ciris.mobile.shared.models.claimRefusalText(refusal.statusCode, refusal.reasonId, refusal.body)
                val failure = ai.ciris.mobile.shared.models.classifyClaimFailure(said)
                // This device says the same whether the claim never got to the other one or that one's answer was lost
                // (CIRISServer 0.7.8, `src/claim_remote.rs`: every failed send is this id): not known either.
                if (refusal.reasonId == "claim.target_unreachable") {
                    claimWithoutAnAnswer(profile, failure)
                    return
                }
                _bootstrap.value = _bootstrap.value.copy(
                    claimInProgress = false,
                    claimFailure = failure,
                    claimMaybeYours = failure == ai.ciris.mobile.shared.models.ClaimFailure.ALREADY_CLAIMED &&
                        profile.pinnedKeyId in claimsUnanswered,
                    // What was said is KEPT whole alongside the classification,
                    // never replaced by it.
                    claimErrorDetail = said,
                    // By id, through the bundle (#184): the PIN is a file,
                    // never a console, and an owned node has none at all.
                    claimError = failure.messageKey?.let { ai.ciris.mobile.shared.localization.LocalizationHelper.getString(it) }
                        ?: unknownClaimRefusal(refusal),
                )
            }
        }
    }

    /** The devices (by key) whose claim got no answer: an owner one of them has afterwards can be this person. */
    private val claimsUnanswered = mutableSetOf<String?>()

    /**
     * The claim got no answer, so it isn't known whether it landed (CSD-085, CIRISClient#680). This device's own list of
     * what its owner owns is read once and the page says what it holds, after [because] where this device said why. The
     * claim is never sent again from here.
     */
    private suspend fun claimWithoutAnAnswer(profile: NodeProfile, because: ai.ciris.mobile.shared.models.ClaimFailure? = null) {
        val asked = _bootstrap.value.copy(claimInProgress = false, claimFailure = because, claimNoAnswer = ClaimAfterNoAnswer.READING)
        _bootstrap.value = asked
        val owned = reload()
        val found = when {
            owned == null -> ClaimAfterNoAnswer.UNREAD
            owned.nodes.any { it.keyId == profile.pinnedKeyId } -> ClaimAfterNoAnswer.YOURS
            else -> ClaimAfterNoAnswer.NOT_LISTED
        }
        if (found == ClaimAfterNoAnswer.YOURS) claimsUnanswered -= profile.pinnedKeyId else claimsUnanswered += profile.pinnedKeyId
        // Only on the claim it is about: the person may have started over while the list was read.
        _bootstrap.update { if (it === asked) it.copy(claimNoAnswer = found) else it }
    }

    /**
     * A claim refusal that is none of the outcomes [ai.ciris.mobile.shared.models.ClaimFailure] tells apart: the
     * bundle's sentence for its id, else the node's own English, else its status. Never a raw id.
     */
    private fun unknownClaimRefusal(r: ai.ciris.mobile.shared.api.NodeRefusal): String {
        val l10n = ai.ciris.mobile.shared.localization.LocalizationHelper
        r.reasonId?.let { id -> l10n.getString(id).takeIf { it != id && it.isNotBlank() }?.let { return it } }
        return r.detail ?: l10n.getString("households.refusal_status", mapOf("status" to r.statusCode.toString()))
    }

    private val _claimAge = MutableStateFlow(ClaimAgeGate.UNREAD)
    /** Whether the signed-in person may claim a node here, from their own age band as their node reads it. */
    val claimAge: StateFlow<ClaimAgeGate> = _claimAge.asStateFlow()

    /** Read the band once (the Claim screen asks on entry; [sendClaim] asks if it has not been). Never logged: it is the person's answer. */
    internal suspend fun ensureClaimAge(): ClaimAgeGate {
        if (_claimAge.value != ClaimAgeGate.UNREAD) return _claimAge.value
        val gate = try {
            claimAgeGate((ageBandReader ?: { apiClient.getAgeSelf() }).invoke())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ClaimAgeGate.UNREADABLE
        }
        _claimAge.value = gate
        return gate
    }

    /** The Claim screen's entry read of the age band: asked again each time the screen opens (the answer can be restated on the Safety card). */
    fun readClaimAge() {
        _claimAge.value = ClaimAgeGate.UNREAD
        viewModelScope.launch { ensureClaimAge() }
    }

    private var claimAnchor: ai.ciris.mobile.shared.approvals.ClaimAnchor? = claimAnchorOverride

    /**
     * THE OWNER APPROVES THE SIGNED TEMPLATE'S BASE LINK AT CLAIM (Eric, 2026-12-05), remote half.
     * Called once when a remote claim lands ([ai.ciris.mobile.shared.approvals.ClaimAnchor] is
     * once per target). It can only act where this client holds a session on the claimed agent:
     * when the attached backend IS the claimed node. Anywhere else it does nothing and the
     * deferral stays the normal Wise Authority card (CSD-082 code_gaps).
     */
    internal suspend fun anchorAfterRemoteClaim(targetBaseUrl: String, claimedWaId: String?) {
        val here = apiClient.baseUrl.trim().trimEnd('/')
        // The claimed address as the client would reach it: :8080 names that assistant's node (CIRISServer#1041).
        if (here != ai.ciris.mobile.shared.platform.NodeRoutes.baseFor(targetBaseUrl)) {
            PlatformLogger.i(TAG, "[claimAnchor] no session on the claimed node; left to the normal review")
            return
        }
        // Only with the session of the identity that made the claim.
        val sessionWa = try {
            (sessionWaIdReader ?: { apiClient.getSessionUserId() }).invoke()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        if (claimedWaId.isNullOrBlank() || sessionWa != claimedWaId) {
            PlatformLogger.i(TAG, "[claimAnchor] this session is not the claiming identity's; left to the normal review")
            return
        }
        val anchor = claimAnchor
            ?: ai.ciris.mobile.shared.approvals.ClaimAnchor(ai.ciris.mobile.shared.approvals.CIRISApprovalsApi(apiClient))
                .also { claimAnchor = it }
        var drawn: String? = null
        var drawnDigest: String? = null
        val result = anchor.run(here, ai.ciris.mobile.shared.approvals.ClaimAnchor.CLAIM_LOOK_MS) { label, digest ->
            drawn = label
            drawnDigest = digest
            _bootstrap.value = _bootstrap.value.copy(claimAnchorTemplate = label, claimAnchorDigest = digest)
        }
        val (outcome, _) = when (result) {
            is ai.ciris.mobile.shared.approvals.ClaimAnchorResult.Anchored ->
                StepOutcome(StepOutcomeKind.DONE) to drawn
            is ai.ciris.mobile.shared.approvals.ClaimAnchorResult.Refused -> StepOutcome(StepOutcomeKind.REFUSED, result.reasonId) to null
            ai.ciris.mobile.shared.approvals.ClaimAnchorResult.StillPending -> StepOutcome(StepOutcomeKind.FAILED, ANCHOR_STILL_PENDING) to null
            ai.ciris.mobile.shared.approvals.ClaimAnchorResult.NotKnown -> StepOutcome(StepOutcomeKind.FAILED) to null
            else -> return
        }
        PlatformLogger.i(TAG, "[claimAnchor] ${outcome.kind} reason=${outcome.reasonId}")
        _bootstrap.value = _bootstrap.value.copy(claimAnchor = outcome, claimAnchorTemplate = drawn, claimAnchorDigest = drawnDigest)
    }

    /**
     * Is the local node -- the thing that SIGNS a claim -- reachable?
     *
     * Desktop, Android and iOS all ship a local node, so this is normally true;
     * it is false when that node is not running yet, and on the web build,
     * which has no local runtime at all and therefore cannot claim anything.
     */
    fun checkLocalSigner() {
        _localSignerReady.value = null
        viewModelScope.launch {
            val ready = runCatching {
                apiClient.isLocalNodeUp(ai.ciris.mobile.shared.api.CIRISApiClient.LOCAL_NODE_URL)
            }.getOrDefault(false)
            PlatformLogger.i(TAG, "[claimAdmin] local signer ready=$ready")
            _localSignerReady.value = ready
            if (ready) {
                val declared = apiClient.getNodeCohortScopes(ai.ciris.mobile.shared.api.CIRISApiClient.LOCAL_NODE_URL)
                PlatformLogger.i(TAG, "[claimAdmin] cohort scopes declared=${declared ?: "none (older node)"}")
                _cohortScopes.value = cohortChoices(declared)
            }
        }
    }

    private val _localSignerReady = MutableStateFlow<Boolean?>(null)
    /**
     * Can this device sign a claim at all?
     *
     * The owner-binding is built and hybrid-signed by the operator's OWN node --
     * the app performs no crypto by design -- so claiming requires the local
     * node to be up. `null` while it is asked, `false` when it is not reachable.
     *
     * Asked BEFORE the operator is asked for a NodeCode and a one-time PIN.
     * Collecting both secrets and only then failing at the POST wastes a
     * console trip, and the one-time PIN may be consumed or re-read for nothing.
     * It is about this device and not about one claim, so starting over keeps it.
     */
    val localSignerReady: StateFlow<Boolean?> = _localSignerReady.asStateFlow()

    private val _cohortScopes = MutableStateFlow(cohortChoices(null))
    /** The scopes the claim may name, narrowest first; `self` is always first. */
    val cohortScopes: StateFlow<List<String>> = _cohortScopes.asStateFlow()

    // LAST in the class, on purpose. `reload()` writes `_ownerHasFedId`, which is
    // declared far below where this block used to sit, and initializers run in
    // text order. On an immediate or unconfined Main the launch runs inside the
    // constructor, so a fast failed read (a refused connection resuming on the
    // engine's thread) could reach that write before the field existed: an NPE
    // thrown outside any test, pinned on the next runTest as
    // UncaughtExceptionsBeforeTest (WipeForgetsNodeTest -> WiseAuthorityViewModelTest,
    // 2-core run). Here, every property is initialized first.
    init {
        viewModelScope.launch { reload() }
    }
}

/**
 * Whether the signed-in person may become a node's owner from the Claim screen (CIRISClient#357).
 * [ADULT_REQUIRED] is the app's own refusal (CIRISConstitution has not named it; CIRISConstitution#249).
 */
enum class ClaimAgeGate {
    /** Not asked yet: the form is not drawn and no claim is sent. */
    UNREAD,
    /** `adult`, or no band on record (`unknown`): the person claims. An owner with no band on record counts (CC 3.2). */
    OPEN,
    /** The read got no answer (or the node does not serve it): nothing is known against the person, so they claim. */
    UNREADABLE,
    /** A minor band on record: the claim never starts. */
    ADULT_REQUIRED,
}

/** The node's minor bands, as `GET /v1/self/age` reads them ([selfAgeStatus] draws the same set as one band). */
val MINOR_BANDS: Set<String> = setOf("minor", "under_13", "13_15", "16_17")

/** Only a minor band on record refuses; `adult`, `unknown` and anything unrecognised do not. */
fun claimAgeGate(band: String): ClaimAgeGate = if (band in MINOR_BANDS) ClaimAgeGate.ADULT_REQUIRED else ClaimAgeGate.OPEN

/** The three scopes every node's claim routes accept (before CIRISServer#666). */
val LEGACY_COHORT_SCOPES = listOf("self", "family", "community")

/**
 * The cohort choices to offer for a claim: the node's own list
 * (`data.cohort_scopes`, widening order) when it declares one that includes
 * `self`, otherwise the three every node accepts. `self` always leads, because
 * a claim is normally `self` and announcing re-signs it at `federation` (CC 3.2).
 */
fun cohortChoices(declared: List<String>?): List<String> {
    val scopes = declared?.distinct()?.takeIf { "self" in it } ?: return LEGACY_COHORT_SCOPES
    return listOf("self") + scopes.filter { it != "self" }
}

/**
 * Why a code's node was not added (CSD-035). The first three are a no: this device can't read the code, the code says no
 * address, the device at the address is another one. The last is no answer to go by, which is not a no.
 */
enum class PinProblem(val messageKey: String) {
    UNDECODABLE("auth.claim.node_code_invalid"),
    NO_ADDRESS("mobile.manage_nodes_pin_no_address"),
    MISMATCH("mobile.manage_nodes_pin_mismatch"),
    NO_ANSWER("mobile.manage_nodes_pin_no_answer"),
    /** `http://` to an address that isn't at home: nothing was sent there. */
    UNENCRYPTED("mobile.address_not_encrypted"),
}

/** Phase of the NodeCode bootstrap, for driving the connect/pin/claim UI. */
enum class BootstrapPhase { IDLE, DECODING, NEED_URL, PINNING, PINNED }

/**
 * UI state for the "add a node by NodeCode" bootstrap (connect → pin → claim).
 */
data class NodeBootstrapState(
    val inProgress: Boolean = false,
    val phase: BootstrapPhase = BootstrapPhase.IDLE,
    /** The raw CIRIS-V1- code as submitted; replayed verbatim to the local node. */
    val nodeCode: String? = null,
    /** The locally-decoded code, available as soon as decode succeeds. */
    val decoded: DecodedNodeCode? = null,
    /** Set once the node is reached AND identity-pinned; ready to claim/switch. */
    val pinnedProfile: NodeProfile? = null,
    /** Why the code's node was not added; [pinAddress] is where it was asked for. */
    val pinProblem: PinProblem? = null,
    val pinAddress: String? = null,
    val error: String? = null,
    val claimInProgress: Boolean = false,
    /** Non-null on a successful claim (e.g. "SYSTEM_ADMIN"). */
    val claimedRole: String? = null,
    val claimError: String? = null,
    /**
     * WHY the claim failed, as a fact the UI can branch on -- see [ClaimFailure].
     * `null` when no claim has failed.
     */
    val claimFailure: ai.ciris.mobile.shared.models.ClaimFailure? = null,
    /**
     * The node's own message, kept verbatim beside the classification. The
     * classification is for deciding what to OFFER; this is what actually
     * happened, and an unrecognised refusal must still reach the operator.
     */
    val claimErrorDetail: String? = null,
    /** The device has an owner already, and an earlier claim of it got no answer: that owner can be this person. */
    val claimMaybeYours: Boolean = false,
    /** The claim got no answer: what this device's own list said about it. `null` when the claim was answered. */
    val claimNoAnswer: ClaimAfterNoAnswer? = null,
    /** The owner's approval of the signed template's base link, folded into the claim; NONE when nothing was approved. */
    val claimAnchor: StepOutcome = StepOutcome(),
    /** The template the anchor line names, when the profile was seen anchored. */
    val claimAnchorTemplate: String? = null,
    /** The full digest the approval sent. */
    val claimAnchorDigest: String? = null,
) {
    val isPinned: Boolean get() = pinnedProfile != null
    val isAdminClaimed: Boolean get() = claimedRole != null
}

/** Where Add Federation ID stands (CSD-086): one chain, from one confirm. */
sealed interface FedIdAdd {
    data object Idle : FedIdAdd
    /** From the confirm to the end of the chain. */
    data object Running : FedIdAdd
    /** All that was asked for went through: the sentences that say so, by key. */
    data class Done(val words: List<String>) : FedIdAdd
    /**
     * The ID was not made, or this device not re-rooted on it: [refusal], or null where no answer came and it isn't known.
     * [announceNotSent]: it isn't known, and the chain stopped before the announcement the person had said yes to.
     */
    data class NotAdded(val refusal: NodeRefusal?, val announceNotSent: Boolean = false) : FedIdAdd
    /** The ID is added, and the announce did not land: [refusal], or null where no answer came and it isn't known. */
    data class NotAnnounced(val refusal: NodeRefusal?) : FedIdAdd
}

/** What this device's own list of owned devices said after a claim that got no answer (CSD-085): each has its own sentence. */
enum class ClaimAfterNoAnswer(val messageKey: String) {
    /** The list is being read. */
    READING("mobile.claim_node_no_answer_not_known"),
    /** The device is on the list: it is this person's. */
    YOURS("mobile.claim_node_no_answer_yours"),
    /** It is not on the list. The other device may still have taken the claim, so this is not a no. */
    NOT_LISTED("mobile.claim_node_no_answer_not_listed"),
    /** The list could not be read either. */
    UNREAD("mobile.claim_node_no_answer_not_known"),
}

/** One node in the portable USB node-list file ([NodeSwitcherViewModel.NODE_LIST_FILENAME]). */
@Serializable
data class ExportedNode(
    val keyId: String = "",
    val name: String = "",
    val baseUrl: String = "",
)

/** The portable USB node-list file payload. */
@Serializable
data class ExportedNodeList(
    val version: Int = 1,
    val nodes: List<ExportedNode> = emptyList(),
)

/** CSD-035: did the owned-nodes projection answer? */
sealed interface OwnedNodesRead {
    data object Read : OwnedNodesRead
    /** A read is in flight (a re-read after a release, or the first read). Never an answer. */
    data object Loading : OwnedNodesRead
    /** No answer, or an answer that is not a list ([ReadFailure.Failed]), or a node with no such route ([ReadFailure.NotOnThisNode]). */
    data class Failed(val failure: ReadFailure) : OwnedNodesRead
    /** The node answered with a refusal (`auth.loopback_only`, ...). Says nothing about what the person owns. */
    data class Refused(val refusal: ai.ciris.mobile.shared.api.NodeRefusal) : OwnedNodesRead
}

/**
 * CSD-035: what a thrown read is on the Nodes page: the device's no with its reason, or a read that failed. Every node this
 * app serves mounts the route, so a bare 404 is no answer of the device's own ([servedEverywhere]).
 */
fun switcherReadFailed(e: Throwable): OwnedNodesRead = when (val read = ownedNodesReadFailed(e)) {
    is OwnedNodesRead.Failed -> OwnedNodesRead.Failed(read.failure.servedEverywhere())
    else -> read
}

/** CSD-132 / CSD-133: classify a thrown owned-nodes read. A refusal by id, or a 401/403, is [OwnedNodesRead.Refused]. */
fun ownedNodesReadFailed(e: Throwable): OwnedNodesRead =
    if (e is ai.ciris.mobile.shared.api.NodeRefusal && (e.reasonId != null || e.statusCode == 401 || e.statusCode == 403)) {
        OwnedNodesRead.Refused(e)
    } else {
        OwnedNodesRead.Failed(ReadFailure.of(e))
    }

/** What the Nodes page draws above/instead of its rows. */
enum class NodesListBody { LOADING, EMPTY, LIST, LIST_UNVERIFIED }

/**
 * CSD-035 §2.2, pure so it is testable without Compose. A failed projection
 * read draws its rows as UNVERIFIED (the local fallback plus anything added
 * this session) under an error block, never as a plain list: an unreachable
 * local node and a node that owns nothing are different facts. While the read
 * is out there is no list at all: what an earlier read said is not its answer.
 */
fun nodesListBody(read: OwnedNodesRead?, rows: List<NodeProfile>): NodesListBody = when {
    read is OwnedNodesRead.Failed || read is OwnedNodesRead.Refused -> NodesListBody.LIST_UNVERIFIED
    read == null || read == OwnedNodesRead.Loading -> NodesListBody.LOADING
    rows.isEmpty() -> NodesListBody.EMPTY
    else -> NodesListBody.LIST
}

/**
 * CSD-035: which of the app's own list the Nodes page draws, in the graph and in the list alike. That list always holds this
 * device, so that the app has somewhere to stand; an answer that [listed] nothing is not a list of one. Beside a node added
 * this session this device stays, because it is the way back.
 */
fun nodesDrawn(read: OwnedNodesRead?, listed: Boolean, profiles: List<NodeProfile>): List<NodeProfile> = when {
    read == null || read == OwnedNodesRead.Loading -> emptyList()
    read == OwnedNodesRead.Read && !listed && profiles.all { it.isLocal } -> emptyList()
    else -> profiles
}

/**
 * The identity pin: the code a node serves back must name the node the person
 * scanned. Same key_id and Ed25519 key, and when the scanned code is v3, the same
 * ML-DSA-65 commitment (CC 2.6.8). A v1 code commits to Ed25519 only, so a served
 * commitment is not required to match nothing.
 */
internal fun servedCodeMatches(scanned: DecodedNodeCode, served: DecodedNodeCode): Boolean =
    served.keyId == scanned.keyId &&
        served.pubkeyEd25519Base64 == scanned.pubkeyEd25519Base64 &&
        (scanned.mlDsa65PubkeySha256 == null || served.mlDsa65PubkeySha256 == scanned.mlDsa65PubkeySha256)
