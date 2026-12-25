package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AddDeviceSetupApi
import ai.ciris.mobile.shared.api.CapacityAnswer
import ai.ciris.mobile.shared.api.CaptureWrite
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.SetupOptionsApi
import ai.ciris.mobile.shared.approvals.ClaimAnchorResult
import ai.ciris.mobile.shared.models.CompleteSetupRequest
import ai.ciris.mobile.shared.models.NodeOwnership
import ai.ciris.mobile.shared.models.NodeOwnershipProbe
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SetupOptionsBody
import ai.ciris.mobile.shared.models.SetupOptionsWrite
import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.models.federation.AssociateResponse
import ai.ciris.mobile.shared.models.federation.ClaimRemoteResponse
import ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant
import ai.ciris.mobile.shared.models.federation.KeysetInspection
import ai.ciris.mobile.shared.models.federation.MintedIdentity

/**
 * A node (and agent) for the first-run tests that records every call, in order, and answers from a script.
 * Each answer is a lambda so a test can make it refuse ([NodeRefusal]), not answer (any other exception) or
 * suspend. A test whose poll records from a thread of its own gives the list, one that takes that.
 */
class RecordingSetupNode(val calls: MutableList<String> = mutableListOf()) : SetupNode {
    /** The writes only: what "nothing reaches the node before Apply" is checked against. */
    val writes: List<String> get() = calls.filter { it !in READS }

    var signin: () -> SigninState? = { SigninState(claimed = false, providers = listOf("google")) }
    var editionAnswer: () -> NodeEdition = { NodeEdition.EDITION_2 }
    var probe: () -> NodeOwnershipProbe = { NodeOwnershipProbe.Known(NodeOwnership.FRESH) }
    var setupRequiredAnswer: () -> Boolean? = { false }
    var firstRunOpen: () -> Boolean? = { null }
    var released: () -> Boolean = { false }
    /** The assistant's own word on whether it still needs its setup. */
    var assistantWaits: () -> Boolean? = { null }
    var mint: (String?, String?, Boolean?) -> MintedIdentity = { _, _, _ -> MintedIdentity(keyId = "k-1", fedcode = "CIRIS-V2-X") }
    var claimAnswer: () -> ClaimRemoteResponse = {
        ClaimRemoteResponse(waId = "wa-1", identityKeyId = "k-1", role = "SYSTEM_ADMIN", accessToken = "tok-owner")
    }
    var lastClaim: Map<String, String?> = emptyMap()
    var login: () -> String = { "tok-password" }
    var exchange: () -> String = { "tok-provider" }
    var age: () -> Unit = {}
    var announceAnswer: () -> Unit = {}
    /** What the node holds when it is read back: the age band on record, the kept announce, the capture switch. Null = it doesn't say. */
    var ageBand: () -> String? = { null }
    var announceStands: () -> Boolean? = { null }
    var captureSwitch: () -> Boolean? = { null }
    var grant: () -> CapacityAnswer = { CapacityAnswer.Done("granted", "row-1") }
    var readGrant: () -> CapacityAnswer = { CapacityAnswer.Done("granted", null) }
    var capture: () -> CaptureWrite = { CaptureWrite.Done(true) }
    var complete: () -> SetupCompletionResult = { SetupCompletionResult(success = true, message = "ok") }
    var lastRequest: CompleteSetupRequest? = null
    var anchor: ((String, String) -> Unit) -> ClaimAnchorResult = { draw ->
        draw("default 3.0", "digest-full"); ClaimAnchorResult.Anchored("default", "3.0", "digest-full")
    }
    var sessions = mutableListOf<String>()
    /** The hand-off's answers for a held sign-in, in order; the last repeats. */
    var handoffs: MutableList<ai.ciris.mobile.shared.models.OAuthHandoffPoll> = mutableListOf(ai.ciris.mobile.shared.models.OAuthHandoffPoll.Pending)
    var redeem: (String, String) -> String = { _, _ -> "tok-held" }
    var lastHold: String? = null

    override suspend fun signinState(): SigninState? { calls += "signin-state"; return signin() }
    override suspend fun edition(): NodeEdition { calls += "edition"; return editionAnswer() }
    override suspend fun ownerProbe(): NodeOwnershipProbe { calls += "owner-probe"; return probe() }
    override suspend fun inspectKeyset(dir: String): KeysetInspection? { calls += "inspect"; return null }
    override suspend fun setupRequired(): Boolean? { calls += "setup-status"; return setupRequiredAnswer() }
    override suspend fun nodeFirstRunOpen(): Boolean? { calls += "node-first-run"; return firstRunOpen() }
    override suspend fun wasReleased(): Boolean { calls += "released"; return released() }
    override suspend fun assistantInSetup(): Boolean? { calls += "assistant-state"; return assistantWaits() }
    override suspend fun mintIdentity(label: String?, backend: String?, provision: Boolean?): MintedIdentity {
        calls += "mint"; return mint(label, backend, provision)
    }
    override suspend fun importIdentity(dir: String): AssociateResponse { calls += "import"; return AssociateResponse(associatedKeyId = "k-imported") }
    override suspend fun nodeCode(): String { calls += "node-code"; return "NODE-CODE" }
    override suspend fun claim(
        nodeCode: String, claimPin: String, cohortScope: String, ownerUsername: String?, ownerPassword: String?,
        ownerOauthProvider: String?, ownerOauthSubject: String?,
    ): ClaimRemoteResponse {
        calls += "claim"
        lastClaim = mapOf("username" to ownerUsername, "password" to ownerPassword, "provider" to ownerOauthProvider, "subject" to ownerOauthSubject, "pin" to claimPin)
        return claimAnswer()
    }
    override suspend fun loginOwner(username: String, password: String): String { calls += "login"; return login() }
    override suspend fun exchangeProviderToken(idToken: String, subject: String?, provider: String): String { calls += "exchange"; return exchange() }
    override fun useSession(token: String) { sessions += token }
    /** How often the session taken last was let go again. */
    var dropped = 0
    override fun dropSession() { dropped++ }
    /** What the owner's surface answers after a join, in order; the last repeats (CIRISClient#408). */
    var ownerSurfaces: MutableList<OwnerSurface> = mutableListOf(OwnerSurface.OPENS)
    override suspend fun ownerSurfaceOpens(): OwnerSurface {
        calls += "owner-surface"
        return if (ownerSurfaces.size > 1) ownerSurfaces.removeAt(0) else ownerSurfaces.first()
    }
    override suspend fun setAge(band: String) { calls += "age:$band"; age() }
    override suspend fun announce() { calls += "announce"; announceAnswer() }
    override suspend fun ageOnRecord(): String? { calls += "read-age"; return ageBand() }
    override suspend fun announceKept(): Boolean? { calls += "read-announce"; return announceStands() }
    override suspend fun captureOn(): Boolean? { calls += "read-capture"; return captureSwitch() }
    override suspend fun grantScoring(): CapacityAnswer { calls += "grant"; return grant() }
    override suspend fun readScoring(): CapacityAnswer { calls += "read-grant"; return readGrant() }
    override suspend fun putCapture(): CaptureWrite { calls += "capture"; return capture() }
    override suspend fun completeSetup(request: CompleteSetupRequest): SetupCompletionResult {
        calls += "complete"; lastRequest = request; return complete()
    }
    /** The look window the last anchor call was given (CIRISClient#434: one look when run without AI). */
    var lastAnchorLookMs: Long? = null
    override suspend fun anchorBaseLink(lookForMs: Long, onApproving: (label: String, digest: String) -> Unit): ClaimAnchorResult {
        calls += "anchor"; lastAnchorLookMs = lookForMs; return anchor(onApproving)
    }
    override fun heldSignInUrl(provider: String, nonce: String): String =
        "http://127.0.0.1:4243/v1/auth/oauth/$provider/login?app_nonce=$nonce&intent=hold"
    override suspend fun pollHandoff(nonce: String): ai.ciris.mobile.shared.models.OAuthHandoffPoll {
        calls += "handoff"
        return if (handoffs.size > 1) handoffs.removeAt(0) else handoffs.first()
    }
    override suspend fun redeemHold(provider: String, hold: String): String {
        calls += "redeem:$provider"; lastHold = hold; return redeem(provider, hold)
    }
    /** `POST /v1/auth/oauth/link` (CIRISClient#436): answers in order, the last repeats. Recorded as `link:<provider>:hold|id_token`. */
    var linkAnswers: MutableList<ai.ciris.mobile.shared.auth.OwnerLinkAnswer> =
        mutableListOf(ai.ciris.mobile.shared.auth.OwnerLinkAnswer.Linked("wa-root", "google"))
    /** What each link presented: (bearer, provider, hold, idToken). */
    val linked = mutableListOf<List<String?>>()
    override suspend fun linkSignIn(ownerSession: String, provider: String, hold: String?, idToken: String?): ai.ciris.mobile.shared.auth.OwnerLinkAnswer {
        calls += "link:$provider:" + (if (hold != null) "hold" else "id_token")
        linked += listOf(ownerSession, provider, hold, idToken)
        return if (linkAnswers.size > 1) linkAnswers.removeAt(0) else linkAnswers.first()
    }
    var passwordAnswer: () -> ai.ciris.mobile.shared.auth.OwnerLinkAnswer = { ai.ciris.mobile.shared.auth.OwnerLinkAnswer.Linked("wa-root", null) }
    var lastOwnerPassword: List<String?>? = null
    override suspend fun setOwnerPassword(ownerSession: String, password: String, username: String?): ai.ciris.mobile.shared.auth.OwnerLinkAnswer {
        calls += "owner-password"; lastOwnerPassword = listOf(ownerSession, password, username); return passwordAnswer()
    }

    companion object {
        val READS = setOf(
            "signin-state", "edition", "owner-probe", "inspect", "setup-status", "read-grant", "node-code", "handoff", "owner-surface",
            "read-age", "read-announce", "read-capture", "node-first-run", "assistant-state", "released",
        )
        fun refusal(status: Int, id: String?, body: String? = id?.let { """{"reason_id":"$it"}""" }) =
            NodeRefusal(id, id?.let { "english for $it" }, status, body)
    }
}

/** The privacy options' two calls, recorded. */
class RecordingOptions(var options: SetupOptions? = null) : SetupOptionsApi {
    val writes = mutableListOf<SetupOptionsBody>()
    var reads = 0
    var onWrite: (SetupOptionsBody) -> SetupOptionsWrite = { SetupOptionsWrite.Kept("next_start") }
    override suspend fun read(): SetupOptions? { reads++; return options }
    override suspend fun write(body: SetupOptionsBody): SetupOptionsWrite { writes += body; return onWrite(body) }
    override val isThisDevice: Boolean = true
}

/** The add-device calls, recorded. */
class RecordingAddDevice : AddDeviceSetupApi {
    val calls = mutableListOf<String>()
    var startAnswer: () -> AddDeviceProgress = { AddDeviceProgress(state = "waiting_for_owner", digits = "482913", sessionPickup = "pickup") }
    var statusAnswer: () -> AddDeviceProgress = { AddDeviceProgress(state = "seated", person = "eric-v1", nodeOwner = "bound", session = "waiting") }
    var sessionAnswer: () -> ClaimedSessionGrant = { ClaimedSessionGrant(accessToken = "tok-joined", role = "SYSTEM_ADMIN") }
    override suspend fun startSix(code: String, label: String?, deviceClass: String): AddDeviceProgress { calls += "start"; return startAnswer() }
    override suspend fun status(): AddDeviceProgress { calls += "status"; return statusAnswer() }
    override suspend fun collectAddDeviceSession(pickup: String): ClaimedSessionGrant { calls += "session"; return sessionAnswer() }
    override suspend fun cancel(): AddDeviceProgress { calls += "cancel"; return AddDeviceProgress(state = "cancelled") }
}
