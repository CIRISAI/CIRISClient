package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AddDeviceSetupApi
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.DeferralData
import ai.ciris.mobile.shared.api.IdentityResolveData
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.ResolveDeferralData
import ai.ciris.mobile.shared.api.TicketData
import ai.ciris.mobile.shared.api.WAStatusData
import ai.ciris.mobile.shared.approvals.ApprovalsApi
import ai.ciris.mobile.shared.approvals.BudgetGrantOutcome
import ai.ciris.mobile.shared.approvals.ClaimAnchor
import ai.ciris.mobile.shared.approvals.DeferralList
import ai.ciris.mobile.shared.approvals.ResolveSubject
import ai.ciris.mobile.shared.approvals.ClaimAnchorResult
import ai.ciris.mobile.shared.approvals.TicketBudgetState
import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The claim-time base-link approval runs from the two places a claim ends, once each:
 * the wizard's setup-complete and a remote claim. Not at launch, never twice.
 */
class ClaimAnchorPathsTest {
    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    @AfterTest fun tearDown() {
        made.filterIsInstance<SetupViewModel>().forEach { it.resetState() }
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private val digest = "c".repeat(64)
    private val deferral = DeferralData(
        "d-base", "2026-12-05T00:00:00Z", "agent", "BASE_LINK_${digest.take(16)}_20261205", "th", "base link", null, null, "normal", null, null,
        "pending", null, null, null,
        mapOf(
            "proposed_base_link" to """{"template_name":"default","template_version":"3.0","manifest_digest":"$digest","pre_approved":true}""",
            "identity_change" to """{"kind":"base_link","template":{"template_name":"default","template_version":"3.0","manifest_digest":"$digest"}}""",
        ),
        null,
    )

    private class Api(val list: List<DeferralData>) : ApprovalsApi {
        val resolves = mutableListOf<List<Any?>>()
        /** The agent shows the profile anchored once a base link was approved. */
        private val approved get() = resolves.isNotEmpty()
        var answer: () -> IdentityResolveData = { IdentityResolveData("d-base", true, null, "req", "res") }
        override suspend fun fetchWAStatus() = WAStatusData(true, 1, 0, 0, 0.0, null)
        override suspend fun fetchDeferrals(): List<DeferralData> = list
        override suspend fun fetchDeferralList() = DeferralList(
            if (approved) emptyList() else list,
            ai.ciris.mobile.shared.approvals.DeferralListMeta(
                profile = ai.ciris.mobile.shared.approvals.IdentityProfile(
                    if (approved) ai.ciris.mobile.shared.approvals.IdentityProfileStatus.ANCHORED
                    else ai.ciris.mobile.shared.approvals.IdentityProfileStatus.UNANCHORED,
                    null,
                ),
            ),
        )
        override suspend fun resolveDeferral(deferralId: String, resolution: String, guidance: String): ResolveDeferralData = error("unused")
        override suspend fun resolveIdentityDeferral(deferralId: String, resolution: String, guidance: String, subject: ResolveSubject?): IdentityResolveData {
            resolves += listOf(deferralId, resolution, subject)
            return answer()
        }
        override suspend fun fetchProposals(): List<TicketData> = emptyList()
        override suspend fun fetchTicketBudget(ticketId: String): TicketBudgetState? = null
        override suspend fun grantBudget(ticketId: String, amount: String, currency: String, purpose: String, expiresInHours: Int): BudgetGrantOutcome = error("unused")
        override suspend fun updateTicketStatus(ticketId: String, status: String, notes: String?, expectedStatus: String?) = error("unused")
        override suspend fun readTicketStatus(ticketId: String): String = error("unused")
    }

    private class Node : AddDeviceSetupApi {
        override suspend fun startSix(code: String, label: String?, deviceClass: String) = AddDeviceProgress(state = "waiting_for_owner", digits = "482913", sessionPickup = "pickup-held-in-memory")
        override suspend fun status() = AddDeviceProgress(state = "seated", person = "eric-moore-v1", nodeOwner = "bound", session = "waiting")
        override suspend fun collectAddDeviceSession(pickup: String) =
            ClaimedSessionGrant(accessToken = "tok-owner", tokenType = "Bearer", expiresIn = 86_400, role = "SYSTEM_ADMIN", userId = "wa-root")
        override suspend fun cancel() = AddDeviceProgress(state = "cancelled")
    }

    private suspend fun SetupViewModel.until(pred: (SetupFormState) -> Boolean): SetupFormState =
        withContext(Dispatchers.Default) { withTimeout(10_000) { state.first(pred) } }

    private suspend fun claimedWizard(anchor: ClaimAnchor): SetupViewModel {
        val vm = SetupViewModel(
            FakeCIRISApiClientForBilling(), hasAgent = true, addDeviceApiOverride = Node(), addDevicePollMs = 5,
            ownerStandingAskMs = 1, ownerStandingMaxAskMs = 1, ownerStandingWindowMs = 3, claimAnchorOverride = anchor,
        ).also { made += it }
        vm.setRunWithoutAi(true)
        vm.chooseIdentityPath(IdentityPath.EXISTING)
        vm.setDeviceName("S23 Phone")
        vm.setAddDeviceContact("CIRIS-V3-EXAMPLE-LONG-FORM")
        vm.sendAddDeviceRequest()
        vm.setUsername("qaadmin")
        vm.setUserPassword("hunter2hunter2")
        vm.setUserPasswordConfirm("hunter2hunter2")
        vm.until { it.addDevice.phase == AddDevicePhase.APPLIED }
        vm.nextStep()
        vm.setAccordMetricsConsent(false)
        vm.finishAgentSetup(claimPinProvider = { "7F3K-Q9MZ" }, submit = { SetupCompletionResult(true, "ok") })
        vm.until { it.ownershipClaim.setupComplete.phase == SetupCompletePhase.DONE }
        return vm
    }

    private fun anchor(api: Api) = ClaimAnchor(api, pollMs = 1, windowMs = 5)

    @BeforeTest fun forget() { ClaimAnchor.forgetWrittenForTests() }

    @Test
    fun theWizardApprovesOnceWithTheOwnerSessionAndNamesTheTemplate() = runBlocking<Unit> {
        val api = Api(listOf(deferral))
        val vm = claimedWizard(anchor(api))
        // the join collected the owner session (applyNodeOptionsAfterClaim keeps it), so the first completion already approved once
        assertEquals(1, api.resolves.size)
        assertTrue(vm.ownerSessionKept)
        vm.runSetupComplete { SetupCompletionResult(true, "ok") }
        assertEquals(listOf<List<Any?>>(listOf("d-base", "approve", ResolveSubject.BaseLinkDigest(digest))), api.resolves)
        assertEquals(StepOutcome(StepOutcomeKind.DONE), vm.state.value.ownershipClaim.anchor)
        assertEquals("default 3.0 (cccccccc…cccc)", vm.state.value.ownershipClaim.anchorTemplate)
        assertEquals(digest, vm.state.value.ownershipClaim.anchorDigest, "the revealed digest is the one the resolve sent")
        // a second completion event does not post again
        vm.runSetupComplete { SetupCompletionResult(true, "ok") }
        assertEquals(1, api.resolves.size)
    }

    @Test
    fun theWizardDrawsARefusalByItsReasonId() = runBlocking<Unit> {
        val api = Api(listOf(deferral)).also { it.answer = { throw NodeRefusal("wa.base_link_digest_mismatch", null, 400, null) } }
        val vm = claimedWizard(anchor(api))
        vm.ownerSessionKept = true
        vm.runSetupComplete { SetupCompletionResult(true, "ok") }
        assertEquals(StepOutcome(StepOutcomeKind.REFUSED, "wa.base_link_digest_mismatch"), vm.state.value.ownershipClaim.anchor)
        assertEquals(true, vm.state.value.ownershipClaim.hasPendingStepNote, "a refusal holds COMPLETE to be read")
    }

    @Test
    fun theWizardDrawsNothingWhenThereIsNothingToApprove() = runBlocking<Unit> {
        val api = Api(emptyList())
        val vm = claimedWizard(anchor(api))
        vm.ownerSessionKept = true
        vm.runSetupComplete { SetupCompletionResult(true, "ok") }
        assertEquals(StepOutcome(), vm.state.value.ownershipClaim.anchor)
        assertEquals(0, api.resolves.size)
    }

    // csd-case: CSD-085 claim_result=claimed
    // csd-case: CSD-085 session_seen=ok
    // csd-case: CSD-085 session_seen=failed
    // csd-case: CSD-085 anchor=done
    // csd-case: CSD-085 anchor_result=anchored
    @Test
    fun aRemoteClaimApprovesOnlyWithTheClaimingIdentitysSessionOnTheAttachedNode() = runBlocking<Unit> {
        val api = Api(listOf(deferral))
        val agent = CIRISApiClient(baseUrl = "http://agent.invalid:8080")
        var sessionWa: String? = "wa-claimer"
        val vm = NodeSwitcherViewModel(agent, claimAnchorOverride = anchor(api), sessionWaIdReader = { sessionWa }).also { made += it }
        // a node this client holds no session on
        vm.anchorAfterRemoteClaim("http://other.invalid:8080", "wa-claimer")
        assertEquals(0, api.resolves.size)
        // a session that is not the claiming identity's, or not known
        vm.anchorAfterRemoteClaim("http://agent.invalid:8080", "wa-someone-else")
        sessionWa = null
        vm.anchorAfterRemoteClaim("http://agent.invalid:8080", "wa-claimer")
        vm.anchorAfterRemoteClaim("http://agent.invalid:8080", null)
        assertEquals(0, api.resolves.size)
        sessionWa = "wa-claimer"
        vm.anchorAfterRemoteClaim("http://agent.invalid:8080/", "wa-claimer")
        assertEquals(1, api.resolves.size)
        assertEquals(StepOutcome(StepOutcomeKind.DONE), vm.bootstrap.value.claimAnchor)
        assertEquals("default 3.0 (cccccccc…cccc)", vm.bootstrap.value.claimAnchorTemplate)
        assertEquals(digest, vm.bootstrap.value.claimAnchorDigest)
        vm.anchorAfterRemoteClaim("http://agent.invalid:8080", "wa-claimer")
        assertEquals(1, api.resolves.size, "the same claim never posts twice")
    }

    // csd-case: CSD-085 anchor=done
    @Test
    fun theWizardAndARemoteClaimOnTheSameNodeShareOneGuard() = runBlocking<Unit> {
        val agent = CIRISApiClient(baseUrl = "http://agent.invalid:8080")
        val remoteApi = Api(listOf(deferral))
        val vm = NodeSwitcherViewModel(agent, claimAnchorOverride = anchor(remoteApi), sessionWaIdReader = { "wa-claimer" }).also { made += it }
        vm.anchorAfterRemoteClaim("http://agent.invalid:8080", "wa-claimer")
        assertEquals(1, remoteApi.resolves.size)
        // a second path on that node, with its own instance and its own fake, writes nothing
        val other = Api(listOf(deferral))
        assertEquals(ClaimAnchorResult.AlreadyRan, anchor(other).run("http://agent.invalid:8080"))
        assertEquals(0, other.resolves.size)
    }
}
