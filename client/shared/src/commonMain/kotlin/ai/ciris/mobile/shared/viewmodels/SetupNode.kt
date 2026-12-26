package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.CIRISApiClientProtocol
import ai.ciris.mobile.shared.api.CapacityAnswer
import ai.ciris.mobile.shared.api.CaptureSetting
import ai.ciris.mobile.shared.api.CaptureWrite
import ai.ciris.mobile.shared.approvals.ClaimAnchorResult
import ai.ciris.mobile.shared.models.CompleteSetupRequest
import ai.ciris.mobile.shared.models.NodeOwnershipProbe
import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.AssociateResponse
import ai.ciris.mobile.shared.models.federation.ClaimRemoteResponse
import ai.ciris.mobile.shared.models.federation.KeysetInspection
import ai.ciris.mobile.shared.models.federation.MintedIdentity
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** What the owner's own surface said to a session (CIRISClient#408). */
enum class OwnerSurface { OPENS, REFUSED, UNKNOWN }

/**
 * **Every call first run makes to this device's node and agent, in one place.**
 *
 * Reads may be made while the steps are open. Writes are made only by the apply chain ([SetupApplyRunner]),
 * and by the one act allowed earlier (the add-device request, which has its own port,
 * [ai.ciris.mobile.shared.api.AddDeviceSetupApi]). A test hands the wizard a fake that records each call, which
 * is how "no edit or Next reaches the node" is checked. The real one is [ClientSetupNode].
 *
 * Every non-2xx answer the node explained is an [ai.ciris.mobile.shared.api.NodeRefusal]; any other exception
 * is no answer.
 */
interface SetupNode {
    // ── Reads ───────────────────────────────────────────────────────────────────────────────────
    /** `GET /v1/auth/signin-state`: which providers the node offers, and what a new identity would get. Null = no answer. */
    suspend fun signinState(): SigninState?
    /** `GET /v1/federation/conformance`: the node's edition. Unreadable is [NodeEdition.UNKNOWN]. */
    suspend fun edition(): NodeEdition
    /** `GET /v1/setup/owned-nodes` (+ status): does this node already have an owner? */
    suspend fun ownerProbe(): NodeOwnershipProbe
    /** `POST /v1/self/identity/inspect`: what is in a keyset folder, WITHOUT importing it. Null = the node could not be asked. */
    suspend fun inspectKeyset(dir: String): KeysetInspection?
    /** `GET /v1/setup/status` on the agent: is setup still required? Null = no answer. */
    suspend fun setupRequired(): Boolean?
    /** `GET /v1/setup/status` on the node: is its first run still open, whoever it reads as its owner? Null = no answer. */
    suspend fun nodeFirstRunOpen(): Boolean? = null

    /** `GET /v1/setup/status` on the node: did its former owner release it, and did it erase itself for that? */
    suspend fun wasReleased(): Boolean = false
    /** The assistant's own `cognitive_state` in `GET /v1/system/health`: has it not been set up yet? Null = it doesn't say. */
    suspend fun assistantInSetup(): Boolean? = null

    // ── The held browser sign-in (CIRISServer#980): verified by the node, nothing created ───────
    /** The browser URL that starts a held sign-in for [provider], bound to [nonce]. Opening it creates no user, session or claim. */
    fun heldSignInUrl(provider: String, nonce: String): String =
        "${CIRISApiClient.LOCAL_NODE_URL}/v1/auth/oauth/$provider/login?app_nonce=$nonce&intent=hold"
    /** `GET /v1/auth/oauth/handoff?app_nonce=` for that sign-in. Its answer is handed over once; it writes nothing. */
    suspend fun pollHandoff(nonce: String): ai.ciris.mobile.shared.models.OAuthHandoffPoll =
        ai.ciris.mobile.shared.models.OAuthHandoffPoll.Unclear

    // ── Apply only ──────────────────────────────────────────────────────────────────────────────
    /** `POST /v1/self/identity`: make the CIRIS ID (or, with `provision=false`, read an existing key off a token). */
    suspend fun mintIdentity(label: String?, backend: String?, provision: Boolean?): MintedIdentity
    /** `POST /v1/self/associate`: load an identity from a keyset folder (it replaces this home's active one). */
    suspend fun importIdentity(dir: String): AssociateResponse
    /** `GET /v1/federation/node-code`: this node's own code, for the self-claim. */
    suspend fun nodeCode(): String
    /** `POST /v1/setup/claim-remote`, the self-claim. */
    suspend fun claim(
        nodeCode: String,
        claimPin: String,
        cohortScope: String,
        ownerUsername: String?,
        ownerPassword: String?,
        ownerOauthProvider: String?,
        ownerOauthSubject: String?,
    ): ClaimRemoteResponse
    /** `POST /v1/auth/login` at the node with the owner's password: an owner session token. */
    suspend fun loginOwner(username: String, password: String): String
    /** The held provider ID token exchanged for a session (`/v1/auth/native/{provider}`): an owner session token. */
    suspend fun exchangeProviderToken(idToken: String, subject: String?, provider: String): String
    /** A held browser sign-in redeemed (`POST /v1/auth/native/{provider}` `{"hold": …}`): an owner session token. */
    suspend fun redeemHold(provider: String, hold: String): String =
        throw UnsupportedOperationException("this node port cannot redeem a held sign-in")
    /** Use [token] for every later call (the owner session). */
    fun useSession(token: String)
    /** Let the session [useSession] took go: it is not this device's to keep. */
    fun dropSession() {}
    /**
     * `POST /v1/auth/oauth/link` with [ownerSession] (CIRISClient#436, CIRISServer#992): the provider sign-in chosen
     * at setup reaches the owner. [hold] when there is one, else [idToken]. A port without it answers NotServed,
     * as an older node does.
     */
    suspend fun linkSignIn(ownerSession: String, provider: String, hold: String?, idToken: String?): ai.ciris.mobile.shared.auth.OwnerLinkAnswer =
        ai.ciris.mobile.shared.auth.OwnerLinkAnswer.NotServed
    /** `POST /v1/auth/owner/password` with [ownerSession]: the local sign-in chosen at setup reaches the owner. */
    suspend fun setOwnerPassword(ownerSession: String, password: String, username: String?): ai.ciris.mobile.shared.auth.OwnerLinkAnswer =
        ai.ciris.mobile.shared.auth.OwnerLinkAnswer.NotServed
    /**
     * Does the session in use open the owner's own surface on this node (CIRISClient#408)? Asked with
     * `GET /v1/self/contact-code?nodes=none`, the route that answered 401 ("Your devices are the owner's own
     * surface") on a laptop whose join handed back a session: 401 or 403 is [OwnerSurface.REFUSED], any other
     * answer from the route (a code, or a refusal by id past the owner gate) is [OwnerSurface.OPENS], and no
     * answer is [OwnerSurface.UNKNOWN].
     */
    suspend fun ownerSurfaceOpens(): OwnerSurface = OwnerSurface.UNKNOWN
    /** `POST /v1/self/age`. */
    suspend fun setAge(band: String)
    /** `GET /v1/self/age`: the age band on record for the person whose session is in use. Null = no answer. Never logged. */
    suspend fun ageOnRecord(): String? = null
    /** `POST /v1/federation/announce`. */
    suspend fun announce()
    /**
     * `GET /v1/config?prefix=net.announce_ownership`: does the node keep the announce? It writes this only once the
     * owner's statement stands at `federation`, so it says both; the statement alone doesn't, on a device that joined and
     * had it from the join. False = not set. Null = it doesn't say.
     */
    suspend fun announceKept(): Boolean? = null
    /** Edition 2: `POST /v1/self/consent/capacity-analysis {}`. */
    suspend fun grantScoring(): CapacityAnswer
    /** Edition 2: `GET /v1/self/consent/capacity-analysis`, the one re-read after a grant that got no answer. */
    suspend fun readScoring(): CapacityAnswer
    /** `PUT /v1/config/traces.capture {"value": true}` on the node. */
    suspend fun putCapture(): CaptureWrite
    /** `GET /v1/config/traces.capture` on the node, the one re-read after a write that got no answer. Null = not known. */
    suspend fun captureOn(): Boolean? = null
    /** `POST /v1/setup/complete` on the agent. */
    suspend fun completeSetup(request: CompleteSetupRequest): SetupCompletionResult
    /**
     * The owner's approval of the signed template's base link (CC 2.7.11), once per node and digest.
     * [lookForMs] is how long to keep looking for a deferral the agent has not opened yet (zero is one look).
     */
    suspend fun anchorBaseLink(lookForMs: Long, onApproving: (label: String, digest: String) -> Unit): ClaimAnchorResult
}

/** The node's own setting behind "visible to others": it announces its owner again at every start while this is true. */
private const val ANNOUNCE_KEPT = "net.announce_ownership"

/** [SetupNode] over the real client, on the LOCAL node (`CIRISApiClient.LOCAL_NODE_URL`). */
class ClientSetupNode(
    private val api: CIRISApiClientProtocol,
    private val editionReader: (suspend () -> NodeEdition)? = null,
) : SetupNode {
    private val client: CIRISApiClient?
        get() = api as? CIRISApiClient

    private fun need(): CIRISApiClient =
        client ?: throw IllegalStateException("Local node unavailable: API client does not support it")

    // Read at each call, never captured: the app sets the local node's URL after this object exists (Android
    // resolves it from the bring-up), and a captured copy sent the first-run mint to :8080 on the emulator
    // while every other write went to :4243 (five-platform run 48569107904).
    private val node: String get() = CIRISApiClient.LOCAL_NODE_URL

    private var anchor: ai.ciris.mobile.shared.approvals.ClaimAnchor? = null

    override suspend fun signinState(): SigninState? = client?.getSigninState(node)

    override suspend fun edition(): NodeEdition = editionReader?.invoke() ?: NodeEdition.UNKNOWN

    override suspend fun ownerProbe(): NodeOwnershipProbe =
        client?.probeNodeOwnershipForClaim(node) ?: NodeOwnershipProbe.Unknown("no client")

    override suspend fun inspectKeyset(dir: String): KeysetInspection? = client?.inspectKeysetFolder(dir = dir)

    override suspend fun setupRequired(): Boolean? = api.getSetupStatus().data.setup_required

    override suspend fun nodeFirstRunOpen(): Boolean? = need().nodeSetupRequired(node)

    override suspend fun wasReleased(): Boolean = need().nodeWasReleased(node)

    override suspend fun assistantInSetup(): Boolean? =
        need().getNodeHealth(node).cognitiveState?.let { it == ai.ciris.mobile.shared.models.COGNITIVE_STATE_SETUP }

    override fun heldSignInUrl(provider: String, nonce: String): String =
        client?.oauthHoldLoginUrl(provider, nonce, node) ?: super.heldSignInUrl(provider, nonce)

    override suspend fun pollHandoff(nonce: String): ai.ciris.mobile.shared.models.OAuthHandoffPoll =
        client?.pollOAuthHandoff(nonce, node, allowUnbound = false) ?: ai.ciris.mobile.shared.models.OAuthHandoffPoll.Unclear

    override suspend fun mintIdentity(label: String?, backend: String?, provision: Boolean?): MintedIdentity =
        need().mintUserIdentity(label = label, backend = backend, provision = provision, localNodeUrl = node)

    override suspend fun importIdentity(dir: String): AssociateResponse = need().associateFedId(sourceDir = dir)

    override suspend fun nodeCode(): String = need().getNodeCode(node).code

    override suspend fun claim(
        nodeCode: String,
        claimPin: String,
        cohortScope: String,
        ownerUsername: String?,
        ownerPassword: String?,
        ownerOauthProvider: String?,
        ownerOauthSubject: String?,
    ): ClaimRemoteResponse = need().claimRemote(
        nodeCode = nodeCode,
        claimPin = claimPin,
        cohortScope = cohortScope,
        localNodeUrl = node,
        ownerPassword = ownerPassword,
        ownerUsername = ownerUsername,
        ownerOauthProvider = ownerOauthProvider,
        ownerOauthExternalId = ownerOauthSubject,
    ).also { claimed ->
        // This device claims itself here, so the session in the answer is its own. A claim of another device passes that one's on.
        val session = claimed.accessToken?.takeIf { it.isNotBlank() }
        if (session != null) ai.ciris.mobile.shared.auth.deviceAt(node)?.let { need().knowSession(session, it) }
    }

    override suspend fun loginOwner(username: String, password: String): String = need().loginToNode(username, password, node)

    override suspend fun exchangeProviderToken(idToken: String, subject: String?, provider: String): String =
        api.nativeAuth(idToken, subject, provider).access_token

    override suspend fun redeemHold(provider: String, hold: String): String = need().redeemHeldSignIn(provider, hold, node)

    override fun useSession(token: String) {
        api.setAccessToken(token)
    }

    override fun dropSession() {
        client?.clearAccessToken()
    }

    override suspend fun linkSignIn(ownerSession: String, provider: String, hold: String?, idToken: String?): ai.ciris.mobile.shared.auth.OwnerLinkAnswer =
        client?.linkSignInToOwner(ownerSession, provider, hold, idToken, node) ?: ai.ciris.mobile.shared.auth.OwnerLinkAnswer.NotServed

    override suspend fun setOwnerPassword(ownerSession: String, password: String, username: String?): ai.ciris.mobile.shared.auth.OwnerLinkAnswer =
        client?.setOwnerPassword(ownerSession, password, username, node) ?: ai.ciris.mobile.shared.auth.OwnerLinkAnswer.NotServed

    override suspend fun ownerSurfaceOpens(): OwnerSurface {
        val c = client ?: return OwnerSurface.UNKNOWN
        return try {
            c.getContactCode("none", nodeUrl = node)
            OwnerSurface.OPENS
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: ai.ciris.mobile.shared.api.NodeRefusal) {
            when {
                e.statusCode == 401 || e.statusCode == 403 -> OwnerSurface.REFUSED
                e.reasonId != null && e.statusCode in 400..499 -> OwnerSurface.OPENS
                else -> OwnerSurface.UNKNOWN
            }
        } catch (e: Exception) {
            OwnerSurface.UNKNOWN
        }
    }

    override suspend fun setAge(band: String) {
        need().setAgeSelf(band = band, localNodeUrl = node)
    }

    override suspend fun ageOnRecord(): String? = need().getAgeSelf(localNodeUrl = node)

    override suspend fun announce() {
        need().announceOwnership(localNodeUrl = node)
    }

    override suspend fun announceKept(): Boolean? {
        val row = need().listConfigs(prefix = ANNOUNCE_KEPT, host = node).configs.firstOrNull { it.key == ANNOUNCE_KEPT } ?: return false
        return (row.rawValue as? JsonPrimitive)?.booleanOrNull
    }

    override suspend fun grantScoring(): CapacityAnswer = need().grantCapacityAnalysis(node)

    override suspend fun readScoring(): CapacityAnswer = need().readCapacityAnalysis(node)

    override suspend fun putCapture(): CaptureWrite = need().putTraceCapture(true, nodeUrl = node)

    override suspend fun captureOn(): Boolean? = when (need().getTraceCapture(node)) {
        CaptureSetting.ON -> true
        CaptureSetting.OFF -> false
        CaptureSetting.NOT_KNOWN -> null
    }

    override suspend fun completeSetup(request: CompleteSetupRequest): SetupCompletionResult = api.completeSetup(request)

    override suspend fun anchorBaseLink(lookForMs: Long, onApproving: (label: String, digest: String) -> Unit): ClaimAnchorResult {
        val real = client ?: return ClaimAnchorResult.None
        val a = anchor ?: ai.ciris.mobile.shared.approvals.ClaimAnchor(ai.ciris.mobile.shared.approvals.CIRISApprovalsApi(real))
            .also { anchor = it }
        return a.run(real.baseUrl.trim().trimEnd('/'), lookForMs, onApproving)
    }
}
