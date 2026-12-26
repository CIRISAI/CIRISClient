package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.federation.FederationConsentScopes

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientConsentWithdraw
import ai.ciris.mobile.shared.api.ClientPeeringApi
import ai.ciris.mobile.shared.api.ConsentWithdrawApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.PeeringApi
import ai.ciris.mobile.shared.api.isRouteMissing
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.models.NodeProfile
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.PeeringRequest
import ai.ciris.mobile.shared.models.federation.PeeringResponse
import ai.ciris.mobile.shared.models.federation.SignedKeyRecord
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Status of one direction of a bilateral consent:replication grant.
 */
enum class GrantDirectionState { IDLE, IN_PROGRESS, GRANTED, FAILED }

/**
 * The read of the person's own devices (CSD-053 `nodes`). Not asked, still out and failed are three things, and none of
 * them says that the person has only one device: that takes an answer.
 */
sealed interface NodesRead {
    data object Idle : NodesRead
    data object Pending : NodesRead
    data class Failed(val failure: ReadFailure) : NodesRead

    /** Answered: the pair it named is [ConsentObjectsState.nodeA] and [ConsentObjectsState.nodeB]. */
    data object Answered : NodesRead
}

/**
 * UI state for the consent-objects card.
 *
 * The bilateral grant is **ratified iff both directions are [GrantDirectionState.GRANTED]**.
 */
data class ConsentObjectsState(
    val nodes: NodesRead = NodesRead.Idle,
    /** Which mesh this device is on; null until it answered. Only edition 1 links two devices this way ([canRun]). */
    val edition: NodeEdition? = null,
    /** The pair, held only while [nodes] is answered. [nodeB] null then means that the person has one device. */
    val nodeA: NodeProfile? = null,
    val nodeB: NodeProfile? = null,
    /** Direction A→B: node A grants consent:replication to B (e.g. prefixes ["capacity:"]). */
    val aToB: GrantDirectionState = GrantDirectionState.IDLE,
    /** Direction B→A: node B grants consent:replication to A (e.g. prefixes ["health:"]). */
    val bToA: GrantDirectionState = GrantDirectionState.IDLE,
    /** The kinds a direction allows, when the device granted fewer than it was asked for; null when it is not narrower. */
    val aToBOnly: List<String>? = null,
    val bToAOnly: List<String>? = null,
    val isRunning: Boolean = false,
    /** A bundle key: a set-up that sent nothing, or got no answer. */
    val error: String? = null,
    /** A bundle key (`mobile.manage_consent_msg_*`) for a set-up both devices answered; the [messageParams] are keys too. */
    val message: String? = null,
    val messageParams: Map<String, String> = emptyMap(),
    /**
     * The A→B grant's `attestation_id`, as node A named it when it granted —
     * the id `POST /v1/federation/peering/revoke` takes. Null when this screen
     * has not seen the grant: the node serves no read of its peering grants, so
     * a grant made elsewhere cannot be named here.
     */
    val aToBGrantId: String? = null,
    val isRevoking: Boolean = false,
    /**
     * Grants the node reported STILL ACTIVE after a withdraw: node-authored rows
     * (written before the person re-signed them), which the person cannot
     * withdraw. Non-empty means the withdraw did NOT happen for these.
     */
    val remainingGrants: List<String> = emptyList(),
    /** The `withdraws` row the node signed as the person, after a complete revoke. */
    val withdrawnBy: String? = null,
    /** The node's refusal of the last revoke, if any. The screen says it in the bundle's words, never in the node's. */
    val revokeRefused: NodeRefusal? = null,
    /**
     * The last revoke got no answer (nothing arrived, a 5xx, or a status with no
     * reason id): it is not known whether the grant was withdrawn. Never drawn
     * as a refusal, and the grant stays named so the person can ask again.
     */
    val revokeNotKnown: Boolean = false,
) {
    val isRatified: Boolean
        get() = aToB == GrantDirectionState.GRANTED && bToA == GrantDirectionState.GRANTED

    /**
     * This state with the LAST revoke's outcome forgotten: the still-active
     * list, the `withdraws` id, the refusal and the set-up's own lines. Taken at the
     * start of a revoke, at the start of a new bilateral set-up and when its
     * A→B grant is accepted — a fresh grant under "Withdrawn. The node recorded
     * your withdrawal" would be reporting the previous grant's fate as this
     * one's (Codex, PR #115).
     */
    fun withoutRevokeOutcome(): ConsentObjectsState = copy(
        error = null,
        message = null,
        messageParams = emptyMap(),
        remainingGrants = emptyList(),
        withdrawnBy = null,
        revokeRefused = null,
        revokeNotKnown = false,
    )

    /** From edition 2 on the device refuses every set-up of this kind, and an edition nobody read is no permission to try. */
    val offersSetup: Boolean
        get() = nodeA != null && nodeB != null && edition == NodeEdition.EDITION_1
    /** One change at a time: a revoke's answer that lands after a new grant would take that grant's name away. */
    val canRun: Boolean
        get() = offersSetup && !isRunning && !isRevoking
    /** Revoke is live when there is a named grant to withdraw and nothing is running. */
    val canRevoke: Boolean
        get() = nodeA != null && !aToBGrantId.isNullOrBlank() && !isRevoking && !isRunning
}

/**
 * Is there a session for the consent card to serve — the rule CIRISApp's
 * token effect applies before it tells [ConsentObjectsViewModel.sessionChanged].
 *
 * A null token is NOT a logout in Home Assistant add-on mode: there,
 * authentication is supplied by ingress headers and `currentAccessToken`
 * deliberately stays null for the whole session, exactly as the approval
 * watch and the fed-ID catch-up effects already treat it. Keying the reset
 * on the token alone reset the card right after its load and never started
 * it (Codex, PR #116).
 */
fun consentSessionAuthenticated(currentAccessToken: String?, isHAAddonMode: Boolean): Boolean =
    currentAccessToken != null || isHAAddonMode

/**
 * Drives the **consent-objects card** — the bilateral consent:replication setup
 * across the two connected fabric nodes.
 *
 * Flow (using the multi-node connections from the node switcher, change #1):
 *   1. GET A's self-key-record (from node A)
 *   2. GET B's self-key-record (from node B)
 *   3. POST /v1/federation/peering to A with peer=B, prefixes [aToBPrefixes]
 *   4. POST /v1/federation/peering to B with peer=A, prefixes [bToAPrefixes]
 *   5. report both directions; ratified iff both grants present.
 *
 * Each node is addressed by its own [NodeProfile.baseUrl] + session token
 * through [PeeringApi] and [ConsentWithdrawApi].
 *
 * SESSION-SCOPED, APP-LIVED. This model outlives the owner's session, so every
 * coroutine captures [sessionEpoch] at launch and publishes only while it still
 * matches: a revoke or set-up suspended across a logout must not resume and
 * write the previous owner's grant back over the reset (Codex, PR #116) — the
 * same gate [ContactsViewModel] keeps. And because a mutating request is an
 * ACT on the owner's behalf, not a read, the epoch is asked again immediately
 * before every POST, and [resetSession] cancels the jobs outright: after a
 * node switch node A's recorded token can still be valid, and a set-up that
 * resumed from its key-record read would otherwise write a grant for an owner
 * who had already left.
 */
class ConsentObjectsViewModel(
    private val apiClient: CIRISApiClient,
    private val withdraw: ConsentWithdrawApi = ClientConsentWithdraw(apiClient),
    /** The owned-nodes read, the key records and the peering POSTs. The real client's by default; a fake in tests. */
    private val peering: PeeringApi = ClientPeeringApi(apiClient),
    /** Where the card starts. Empty in the app; a test seeds a granted A→B to revoke. */
    initialState: ConsentObjectsState = ConsentObjectsState(),
) : ViewModel() {

    companion object {
        private const val TAG = "ConsentObjectsVM"
        val DEFAULT_A_TO_B_PREFIXES = FederationConsentScopes.TO_CANONICAL
        val DEFAULT_B_TO_A_PREFIXES = FederationConsentScopes.FROM_PEER
    }

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<ConsentObjectsState> = _state.asStateFlow()

    /** Advanced by [resetSession]; a coroutine from an older epoch publishes nothing. */
    private var sessionEpoch = 0L

    /** The one read of the pair: a new one ends the one before it, so that only the newest can answer. Cancelled by [resetSession]. */
    private var loadJob: Job? = null

    /** Node A's own session, kept across re-reads and visits (see [loadNodes]). Forgotten by [resetSession]. */
    private var sessionOfA: String? = initialState.nodeA?.sessionToken

    /** The set-up and revoke in flight, if any — cancelled by [resetSession] before they can write. */
    private var setupJob: Job? = null
    private var revokeJob: Job? = null

    init {
        reload()
    }

    /**
     * The page opened. A visit starts with nothing read and asks anew, and a read of the visit before can no longer answer
     * it. What a set-up or a revoke came to is said once, in the visit it happened in; one still out is left alone and says
     * it here. The grant this session named stays: the device serves no read it could be learned from again.
     */
    fun enter() {
        _state.value = _state.value.withoutRevokeOutcome()
        reload()
    }

    /** Ask the device again. Nothing while it is being asked already. */
    fun refresh() {
        if (_state.value.nodes != NodesRead.Pending) reload()
    }

    private fun reload() {
        loadJob?.cancel()
        _state.value = _state.value.copy(nodes = NodesRead.Pending, edition = null, nodeA = null, nodeB = null)
        loadJob = viewModelScope.launch { loadNodes() }
    }

    /** Is this still the session the request belongs to? Asked immediately before every mutating request. */
    private fun live(epoch: Long): Boolean = epoch == sessionEpoch

    /** Apply [f] to the state — unless the session it belongs to has ended. */
    private fun publish(epoch: Long, f: (ConsentObjectsState) -> ConsentObjectsState): Boolean {
        if (!live(epoch)) return false
        _state.value = f(_state.value)
        return true
    }

    /**
     * Default the two peering endpoints LIVE from the local node's owned-nodes
     * projection (#125 — no client-side profile cache): node A = this local node,
     * node B = the first owned REMOTE node, if any. The card lets the user re-pick.
     * A read that fails names no pair and is said as a failure, never as one device only.
     *
     * NOTE: owned REMOTE nodes carry no reachable endpoint yet (a key_id and a label), so
     * a live B has an empty [NodeProfile.baseUrl] and the bilateral peering POSTs
     * are part of the OUT-OF-SCOPE mesh-addressing phase; the card surfaces the
     * pair but the cross-node grant needs the mesh transport to land first.
     *
     * Node A's SESSION is kept across a re-read. The client's token is the
     * ACTIVE node's, which after a switch is B's; rebuilding A with it would
     * make the next probe and revoke authenticate to A as B (Codex, PR #116).
     * Only a card holding no session for A takes the client's — the first
     * load, and the first load after [resetSession].
     */
    private suspend fun loadNodes() = coroutineScope {
        val epoch = sessionEpoch
        val edition = async { peering.edition(CIRISApiClient.LOCAL_NODE_URL) }
        val owned = try {
            peering.ownedNodes().nodes
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "[loadNodes] owned-nodes unavailable (${errorForLog(e)})")
            // Every device serves this read itself, so a 404 is a failure and not "it isn't here".
            publish(epoch) { it.copy(nodes = NodesRead.Failed(ReadFailure.of(e).servedEverywhere())) }
            null
        }
        if (owned != null && live(epoch)) {
            val token = sessionOfA ?: apiClient.getAccessToken().also { sessionOfA = it }
            val a = NodeProfile(
                id = NodeProfile.idFor(CIRISApiClient.LOCAL_NODE_URL),
                name = NodeProfile.LOCAL_STORED_NAME,
                baseUrl = CIRISApiClient.LOCAL_NODE_URL,
                sessionToken = token,
                pinnedKeyId = owned.firstOrNull { it.isSelf }?.keyId,
                isLocal = true,
                isOwned = true,
            )
            val b = owned.firstOrNull { !it.isSelf }?.let { on ->
                NodeProfile(
                    id = on.keyId,
                    // The person's own name for the device; its key, cut short, only where they gave it none.
                    name = on.label?.takeIf { it.isNotBlank() } ?: shortKey(on.keyId),
                    // The answer carries no address for another device (CSD-053 §3).
                    baseUrl = "",
                    pinnedKeyId = on.keyId,
                    isOwned = true,
                )
            }
            publish(epoch) { it.copy(nodes = NodesRead.Answered, nodeA = a, nodeB = b) }
        }
        val answered = edition.await()
        publish(epoch) { it.copy(edition = answered) }
        Unit
    }

    /**
     * Withdraw node A's grant to B — `POST {A}/v1/federation/peering/revoke`,
     * signed by the PERSON (the node wields the owner's pen; it never withdraws
     * consent as itself).
     *
     * The row moves on what the node ANSWERS the POST with, not on the click:
     * a direction leaves GRANTED only when the node says it withdrew that grant
     * and signed the `withdraws`; a node-authored grant comes back in
     * [ConsentObjectsState.remainingGrants] and its direction stays GRANTED,
     * because it is. There is no read of the node's peering grants to re-read
     * the row from. The [loadNodes] afterwards refreshes the node pair, which
     * is readable.
     */
    fun revokeAToB() {
        val s = _state.value
        val nodeA = s.nodeA
        val grantId = s.aToBGrantId
        if (!s.canRevoke || nodeA == null || grantId.isNullOrBlank()) {
            PlatformLogger.w(TAG, "[revokeAToB] nothing to revoke (grant=$grantId revoking=${s.isRevoking})")
            return
        }
        val epoch = sessionEpoch
        _state.value = s.withoutRevokeOutcome().copy(isRevoking = true)
        revokeJob = viewModelScope.launch {
            try {
                // The withdrawal is an act on the owner's behalf: not for an
                // owner who has left, whatever token node A still holds.
                if (!live(epoch)) return@launch
                // As node A's OWN session: the client's token is the active
                // node's, which after a switch is not A (Codex, PR #115).
                val resp = withdraw.revokeGrant(nodeA.baseUrl, grantId, nodeA.sessionToken)
                if (resp.complete && resp.attestationId == grantId) {
                    PlatformLogger.i(TAG, "[revokeAToB] withdrawn grant=${grantId.take(16)}… withdraws=${resp.withdraws?.take(16)}")
                    publish(epoch) {
                        it.copy(
                            aToB = GrantDirectionState.IDLE,
                            aToBOnly = null,
                            aToBGrantId = null,
                            withdrawnBy = resp.withdraws,
                        )
                    }
                } else {
                    PlatformLogger.w(TAG, "[revokeAToB] NOT withdrawn — still active: ${resp.remainingGrants}")
                    publish(epoch) {
                        it.copy(
                            remainingGrants = resp.remainingGrants.ifEmpty { listOf(grantId) },
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                if (e.isNoAnswer() || e.isRouteMissing()) {
                    // Nothing readable came back (no answer, a 5xx, or a status with no reason
                    // id): the withdrawal may or may not have happened. Said as that.
                    PlatformLogger.w(TAG, "[revokeAToB] no answer status=${e.statusCode}")
                    publish(epoch) { it.copy(revokeNotKnown = true) }
                } else {
                    PlatformLogger.w(TAG, "[revokeAToB] refused reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                    publish(epoch) { it.copy(revokeRefused = e) }
                }
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "[revokeAToB] ${errorForLog(e)}")
                publish(epoch) { it.copy(revokeNotKnown = true) }
            } finally {
                publish(epoch) { it.copy(isRevoking = false) }
            }
            // THE RE-READ of what can be read: the node pair. Not for a session that ended while the POST was out.
            if (live(epoch)) reload()
        }
    }


    fun clearMessages() {
        _state.value = _state.value.copy(error = null, message = null)
    }

    /**
     * CIRISApp's token effect: [authenticated] is [consentSessionAuthenticated]
     * of the token and the add-on mode. A session ends → [resetSession]; a
     * session exists → [sessionStarted].
     */
    fun sessionChanged(authenticated: Boolean) {
        if (authenticated) sessionStarted() else resetSession()
    }

    /**
     * The session ended — every way out: the three logout menus, a session
     * expiring under Interact, Billing's sign-in-again. CIRISApp calls this
     * from the one effect that sees the session go (Codex, PR #116).
     *
     * This ViewModel is CIRISApp-scoped and outlives the session, so without
     * this the next signer-in inherits the previous owner's grant id, direction
     * rows, revoke outcome, route answer, node pair (the remote node's identity,
     * and with it `canRun`) and — through [NodeProfile.sessionToken] on node A —
     * their bearer token. Everything goes; the epoch advances so a request
     * still out cannot write any of it back; the load, set-up and revoke in
     * flight are CANCELLED, so a set-up suspended at its key-record read cannot
     * go on to POST a grant with the departed owner's token, and a load
     * suspended across the reset is not mistaken by [sessionStarted] for the
     * next owner's; [sessionStarted] reloads the pair for the next owner.
     */
    fun resetSession() {
        sessionEpoch += 1
        loadJob?.cancel()
        setupJob?.cancel()
        revokeJob?.cancel()
        loadJob = null
        setupJob = null
        revokeJob = null
        sessionOfA = null
        _state.value = ConsentObjectsState()
    }

    /**
     * A session began (CIRISApp's token effect). Loads the node pair when it was
     * not asked for since [resetSession], and otherwise does nothing, so the
     * effect firing on first composition does not double the load [init]
     * already owns.
     */
    fun sessionStarted() {
        if (_state.value.nodes == NodesRead.Idle) reload()
    }

    /**
     * Run the full bilateral peering. Each direction is reported independently
     * so a partial success (one grant emitted, the other failing) is visible.
     */
    fun runBilateralPeering(
        aToBPrefixes: List<String> = DEFAULT_A_TO_B_PREFIXES,
        bToAPrefixes: List<String> = DEFAULT_B_TO_A_PREFIXES,
    ) {
        val s = _state.value
        val nodeA = s.nodeA
        val nodeB = s.nodeB
        if (!s.canRun || nodeA == null || nodeB == null) {
            PlatformLogger.w(TAG, "[runBilateralPeering] not offered (a=${nodeA != null} b=${nodeB != null} edition=${s.edition} running=${s.isRunning})")
            return
        }
        val epoch = sessionEpoch
        // What each direction said BEFORE this run: a POST that gets no answer
        // leaves its direction here, never at FAILED (the node may have written the grant).
        val priorA = s.aToB
        val priorB = s.bToA

        // A new set-up starts from nothing the last revoke said: its outcome
        // was about a grant this run replaces.
        _state.value = s.withoutRevokeOutcome().copy(
            isRunning = true,
            aToB = GrantDirectionState.IN_PROGRESS,
            bToA = GrantDirectionState.IN_PROGRESS,
        )

        setupJob = viewModelScope.launch {
            // 1 + 2: fetch each node's self-key-record. Until both are here nothing has been sent, and a set-up that ends
            // here says so: whether they refused or didn't answer, no grant can have been written.
            PlatformLogger.i(TAG, "[runBilateralPeering] fetching self-key-records A=${nodeA.baseUrl} B=${nodeB.baseUrl}")
            val (recordA, recordB) = try {
                peering.selfKeyRecord(nodeA.baseUrl, nodeA.sessionToken) to peering.selfKeyRecord(nodeB.baseUrl, nodeB.sessionToken)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[runBilateralPeering] a key record could not be read, nothing was sent: ${errorForLog(e)}")
                publish(epoch) {
                    it.copy(isRunning = false, aToB = priorA, bToA = priorB, error = "mobile.manage_consent_msg_nothing_sent")
                }
                if (live(epoch)) reload()
                return@launch
            }

            // The owner may have left while the records were read. A grant
            // is written for a person, and node A's token being still
            // valid does not make it theirs to write.
            if (!live(epoch)) return@launch

            // 3: POST peering to A with peer = B. Keep the grant row id the
            // node names: it is the only handle the revoke route takes.
            val a = ask("A→B", nodeA, recordB, aToBPrefixes)
            // An accepted grant is a NEW grant: whatever the last revoke
            // reported was about its predecessor.
            if (!publish(epoch) {
                    it.withoutRevokeOutcome().copy(
                        aToB = a.after(priorA),
                        aToBOnly = if (a is Direction.Granted) a.only else it.aToBOnly,
                        // Refused or no answer: a grant this screen already names is still there to be withdrawn.
                        aToBGrantId = if (a is Direction.Granted) a.grantId else it.aToBGrantId,
                    )
                }
            ) return@launch

            // 4: POST peering to B with peer = A — again only for a session
            // that is still on.
            if (!live(epoch)) return@launch
            val b = ask("B→A", nodeB, recordA, bToAPrefixes)
            val anyNoAnswer = a is Direction.NoAnswer || b is Direction.NoAnswer
            publish(epoch) {
                it.copy(
                    bToA = b.after(priorB),
                    bToAOnly = if (b is Direction.Granted) b.only else it.bToAOnly,
                    isRunning = false,
                    error = if (anyNoAnswer) peeringNoAnswerMessage(a is Direction.NoAnswer, it.aToBGrantId) else null,
                    message = when {
                        anyNoAnswer -> null
                        a is Direction.Granted && b is Direction.Granted -> "mobile.manage_consent_msg_ratified"
                        else -> "mobile.manage_consent_msg_partial"
                    },
                    messageParams = mapOf("a" to a.word(), "b" to b.word()),
                )
            }
            // A direction with no answer may have been written. The only read there
            // is is the node list; the node serves no read of its peering grants.
            if (anyNoAnswer && live(epoch)) reload()
        }
    }

    /** What one direction's POST came to. */
    private sealed interface Direction {
        /** [grantId]: the row a revoke names. [only]: the kinds that landed, when fewer than were asked for. */
        data class Granted(val grantId: String?, val only: List<String>?) : Direction
        data object Refused : Direction

        /** Nothing readable came back: the node may have written the grant. */
        data object NoAnswer : Direction

        /** The row after it. No answer moves nothing, and a refusal takes nothing away that was granted before. */
        fun after(prior: GrantDirectionState): GrantDirectionState = when {
            this is Granted -> GrantDirectionState.GRANTED
            this is NoAnswer || prior == GrantDirectionState.GRANTED -> prior
            else -> GrantDirectionState.FAILED
        }

        /** The bundle key of its word in the line about both. */
        fun word(): String = if (this is Granted) "mobile.manage_consent_granted" else "mobile.manage_consent_failed"
    }

    /** One grant, asked of [node] for the device [peer] describes. */
    private suspend fun ask(leg: String, node: NodeProfile, peer: SignedKeyRecord, prefixes: List<String>): Direction = try {
        val answer = peering.peer(
            node.baseUrl,
            node.sessionToken,
            PeeringRequest(peerKeyId = peer.keyId, peerKeyRecord = peer, attestationPrefixes = prefixes),
        )
        if (answer.isGranted) Direction.Granted(answer.grantRowId, answer.narrowerThan(prefixes)) else Direction.Refused
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PlatformLogger.e(TAG, "[runBilateralPeering] $leg failed: ${errorForLog(e)}")
        if (peeringNoAnswer(e)) Direction.NoAnswer else Direction.Refused
    }
}

/** The kinds the node says it granted, when they are fewer than [asked]; null when all landed, or the node named none. */
internal fun PeeringResponse.narrowerThan(asked: List<String>): List<String>? =
    attestationPrefixes.takeIf { landed -> landed.isNotEmpty() && asked.any { it !in landed } }

/**
 * A peering POST got no answer: it threw something that
 * is not a typed refusal, or the refusal is a 5xx with no `reason_id`. The node may
 * have written the grant, so the direction is not drawn as failed. A refusal that
 * carries an id is an answer.
 */
internal fun peeringNoAnswer(e: Exception): Boolean =
    e !is ai.ciris.mobile.shared.api.NodeRefusal || e.isNoAnswer()

/**
 * The line for a run where a direction got no answer. When A→B is the one that got
 * none and no grant id is held, the node may have written a grant this screen cannot
 * name or withdraw, and the line says so; otherwise it says only that nothing is claimed.
 */
internal fun peeringNoAnswerMessage(aNoAnswer: Boolean, heldGrantId: String?): String =
    if (aNoAnswer && heldGrantId.isNullOrBlank()) "mobile.manage_consent_msg_no_answer_unnamed"
    else "mobile.manage_consent_msg_no_answer"
