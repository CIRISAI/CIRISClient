package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AddDeviceSetupApi
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.readSetupCompleteRefusal
import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * CODE BATCH B: the first-run wizard's outcome handling (CSD-082, CSD-083).
 * A claim and the agent's completion are separate outcomes; a refused, failed or
 * timed-out claim holds on COMPLETE; each follow-up write keeps its outcome; the
 * agent's 409 and 423 are read by name, never by their sentence.
 */
class SetupOutcomesTest {

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    private val made = mutableListOf<SetupViewModel>()
    private fun track(vm: SetupViewModel) = vm.also { made += it }

    @AfterTest fun tearDown() {
        made.forEach { it.resetState() }
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    /** An add-device node that answers from a script; the session collect can hang for the timeout test. */
    private class Node : AddDeviceSetupApi {
        var completeAnswer: suspend () -> Unit = {}
        override suspend fun startSix(code: String, label: String?, deviceClass: String) = progress("requested", code = "482913", pickup = "pickup-held-in-memory")
        override suspend fun status() = progress("applied", owner = "eric-moore-v1", session = "waiting", nodeOwner = "bound")
        override suspend fun collectAddDeviceSession(pickup: String): ClaimedSessionGrant {
            completeAnswer()
            return ClaimedSessionGrant(accessToken = "tok-owner", tokenType = "Bearer", expiresIn = 86_400, role = "SYSTEM_ADMIN", userId = "wa-root")
        }
        override suspend fun cancel() = progress("cancelled")
    }

    private companion object {
        fun progress(state: String, code: String? = null, owner: String? = null, detail: String? = null, session: String? = null, nodeOwner: String? = null, pickup: String? = null) =
            AddDeviceProgress(
                state = when (state) { "requested" -> "waiting_for_owner"; "applied" -> "seated"; else -> state },
                digits = code, person = owner, detail = detail, session = session, nodeOwner = nodeOwner, sessionPickup = pickup,
            )
    }

    private suspend fun SetupViewModel.until(what: String, pred: (SetupFormState) -> Boolean): SetupFormState =
        withContext(Dispatchers.Default) {
            try {
                withTimeout(10_000) { state.first(pred) }
            } catch (e: Exception) {
                throw AssertionError("never reached: $what (state: ${state.value.ownershipClaim})", e)
            }
        }

    /** An agent-build wizard at the final step on the add-device path, with the other device's approval in. */
    private suspend fun agentAtFinalStep(
        node: Node,
        api: ai.ciris.mobile.shared.api.CIRISApiClientProtocol = FakeCIRISApiClientForBilling(),
        settleMs: Long = 90_000,
        windowMs: Long = 3,
        declineAge: Boolean = false,
    ): SetupViewModel {
        val vm = track(
            SetupViewModel(
                api, hasAgent = true, addDeviceApiOverride = node, addDevicePollMs = 5,
                claimSettleTimeoutMs = settleMs, ownerStandingAskMs = 1, ownerStandingMaxAskMs = 1,
                ownerStandingWindowMs = windowMs,
            ),
        )
        if (declineAge) vm.declineAgeRange()
        vm.setRunWithoutAi(true)
        vm.chooseIdentityPath(IdentityPath.EXISTING)
        vm.setDeviceName("S23 Phone")
        vm.setAddDeviceContact("CIRIS-V3-EXAMPLE-LONG-FORM")
        vm.sendAddDeviceRequest()
        vm.setUsername("qaadmin")
        vm.setUserPassword("hunter2hunter2")
        vm.setUserPasswordConfirm("hunter2hunter2")
        vm.until("approved") { it.addDevice.phase == AddDevicePhase.APPLIED }
        assertTrue(vm.nextStep())
        vm.setAccordMetricsConsent(false)
        return vm
    }

    private fun refused(refusal: String?, reason: String? = null, checked: Boolean? = null, status: Int = 409) =
        SetupCompletionResult(success = false, message = "Setup failed", status = status, refusal = refusal, refusalReason = reason, refusalChecked = checked)

    // ── shouldAutoFinishSetup ────────────────────────────────────────────────

    @Test
    fun completeLeavesOnlyOnAClaimThatLandedWithNothingNamedPending() {
        val landed = NodeOwnershipClaimState(claimed = true, role = "SYSTEM_ADMIN")
        for (path in listOf(true, false)) {
            assertTrue(shouldAutoFinishSetup(landed, addDevicePath = path))
            assertFalse(shouldAutoFinishSetup(NodeOwnershipClaimState(error = "refused"), addDevicePath = path), "refused holds")
            assertFalse(shouldAutoFinishSetup(NodeOwnershipClaimState(), addDevicePath = path), "no claim holds")
            assertFalse(shouldAutoFinishSetup(landed.copy(error = "x"), addDevicePath = path))
            for (kind in listOf(StepOutcomeKind.REFUSED, StepOutcomeKind.FAILED, StepOutcomeKind.NOT_SERVED)) {
                assertFalse(
                    shouldAutoFinishSetup(landed.copy(age = StepOutcome(kind, "x")), addDevicePath = path),
                    "a $kind step is read before leaving",
                )
            }
            assertTrue(shouldAutoFinishSetup(landed.copy(age = StepOutcome(StepOutcomeKind.DONE)), addDevicePath = path))
        }
    }

    @Test
    fun aMinorsSkippedClaimIsNamedAndMayLeaveOnTheNewIdPathOnly() {
        val skipped = NodeOwnershipClaimState(skipped = true)
        assertTrue(shouldAutoFinishSetup(skipped, addDevicePath = false))
        assertFalse(shouldAutoFinishSetup(skipped, addDevicePath = true))
    }

    @Test
    fun onTheAgentBuildCompleteWaitsForTheAgentsAnswer() {
        val landed = NodeOwnershipClaimState(claimed = true)
        for (phase in SetupCompletePhase.values().filter { it != SetupCompletePhase.DONE }) {
            assertFalse(
                shouldAutoFinishSetup(landed.copy(setupComplete = SetupCompleteOutcome(phase)), addDevicePath = false, needsSetupComplete = true),
                "$phase holds",
            )
        }
        assertTrue(
            shouldAutoFinishSetup(landed.copy(setupComplete = SetupCompleteOutcome(SetupCompletePhase.DONE)), addDevicePath = false, needsSetupComplete = true),
        )
        assertTrue(shouldAutoFinishSetup(landed, addDevicePath = false), "no agent: nothing to wait for")
    }

    // ── The agent's refusals are read by name ────────────────────────────────

    @Test
    fun the409IsReadByItsMembersAndTheMessageIsNeverKept() {
        val wait = readSetupCompleteRefusal(
            409,
            """{"error":"owner_not_verifiable","reason":"owner_standing_unreadable","checked":false,"message":"SECRET SENTENCE"}""",
        )
        assertEquals("owner_not_verifiable", wait?.refusal)
        assertEquals("owner_standing_unreadable", wait?.reason)
        assertEquals(false, wait?.checked)
        assertFalse(wait.toString().contains("SECRET"))
        assertEquals("node_unclaimed", readSetupCompleteRefusal(409, """{"error":"node_unclaimed","checked":true}""")?.refusal)
        assertEquals(
            "owner_not_verifiable",
            readSetupCompleteRefusal(409, """{"detail":{"error":"owner_not_verifiable","reason":"x.y","checked":true}}""")?.refusal,
        )
        assertNull(readSetupCompleteRefusal(409, """{"error":"something_else"}"""), "an unknown 409 is a generic failure")
        assertNull(readSetupCompleteRefusal(409, "not json"))
    }

    @Test
    fun theWrappedNodeUnclaimedBodyIsReadAndItsPathIsNeverKept() {
        val r = readSetupCompleteRefusal(
            409,
            """{"detail":{"error":"node_unclaimed","message":"m","claim_pin_file":"/home/x/claim_pin","claim_route":"/v1/setup/root","upgrade_claim_routes":["a"]}}""",
        )
        assertEquals("node_unclaimed", r?.refusal)
        assertFalse(r.toString().contains("claim_pin"))
    }

    @Test
    fun wrappedAndBareBodiesReadTheSame() {
        val wrapped = readSetupCompleteRefusal(409, """{"detail":{"error":"owner_not_verifiable","reason":"r","checked":false}}""")
        val bare = readSetupCompleteRefusal(409, """{"error":"owner_not_verifiable","reason":"r","checked":false}""")
        assertEquals(bare, wrapped)
        assertEquals(
            readSetupCompleteRefusal(423, """{"kind":"stopped_by_owner","message":"m","since":"t"}"""),
            readSetupCompleteRefusal(423, """{"detail":{"kind":"stopped_by_owner","message":"m","since":"t"}}"""),
        )
        assertEquals("stopped_by_owner", readSetupCompleteRefusal(423, """{"kind":"stopped_by_owner"}""")?.refusal)
    }

    @Test
    fun the423IsTheOwnersStopOnlyWhenItSaysSo() {
        assertEquals(
            "stopped_by_owner",
            readSetupCompleteRefusal(423, """{"detail":{"kind":"stopped_by_owner","message":"m","since":"t"}}""")?.refusal,
        )
        assertEquals("paused", readSetupCompleteRefusal(423, """{"detail":{"kind":"paused","message":"m"}}""")?.refusal, "any named hold")
        assertNull(readSetupCompleteRefusal(423, """{"detail":"Locked"}"""))
        assertNull(readSetupCompleteRefusal(500, """{"error":"owner_not_verifiable"}"""))
    }

    // ── A refused or failed claim is never shown as done, and never completes ─

    // A seat whose session pickup never answers is `aTimeoutWhileCollectingTheSessionLeavesNothingInFlightAndCompletes`
    // below: seated, not signed in, the reason stated, and the wizard not stranded (CSD-093 §2.2).

    // ── The agent's completion is its own outcome ────────────────────────────

    @Test
    fun aWaitIsAskedAgainByItselfAndTheClaimIsNeverSentAgain() = runBlockingTest {
        val node = Node()
        var claims = 0
        val inner = node.completeAnswer
        node.completeAnswer = { claims++; inner() }
        val vm = agentAtFinalStep(node)
        var asks = 0
        vm.finishAgentSetup(
            claimPinProvider = { "7F3K-Q9MZ" },
            submit = {
                asks++
                if (asks < 3) refused("owner_not_verifiable", "owner_standing_unreadable", checked = false) else SetupCompletionResult(true, "ok")
            },
        )

        val s = vm.until("done") { it.ownershipClaim.setupComplete.phase == SetupCompletePhase.DONE && !it.isSubmitting }
        assertEquals(3, asks)
        assertEquals(3, s.ownershipClaim.setupComplete.asks)
        assertEquals(1, claims, "the wait re-asks completion, never the claim")
        assertTrue(s.ownershipClaim.claimed)
        assertNull(s.submissionError)
        assertTrue(shouldAutoFinishSetup(s.ownershipClaim, addDevicePath = true, needsSetupComplete = true))
    }

    @Test
    fun theWaitRunsItsWindowThenStopsWithCheckAgainNotFailure() = runBlockingTest {
        val vm = agentAtFinalStep(Node(), windowMs = 3)
        var asks = 0
        vm.finishAgentSetup(
            claimPinProvider = { "7F3K-Q9MZ" },
            // checked=true with a node token is a wait, however often it comes.
            submit = { asks++; refused("owner_not_verifiable", "signer_key_record_waiting", checked = true) },
        )

        val s = vm.until("window over") { it.ownershipClaim.setupComplete.phase == SetupCompletePhase.WAITING_STOPPED }
        assertEquals(4, asks, "gaps of 1 ms for a 3 ms window: asks at 0, 1, 2, 3")
        assertEquals("signer_key_record_waiting", s.ownershipClaim.setupComplete.reasonId)
        assertTrue(s.ownershipClaim.claimed, "the claim stands; only the completion is asked again")
        assertEquals(setOf("check_again", "continue"), completeActions(s.ownershipClaim, true))
    }

    @Test
    fun theWaitCadenceDoublesToACapAndIsBoundedByTheWindow() = runBlockingTest {
        var asks = 0
        val vm = track(SetupViewModel(FakeCIRISApiClientForBilling(), hasAgent = true, ownerStandingAskMs = 2, ownerStandingMaxAskMs = 8, ownerStandingWindowMs = 30))
        vm.runSetupComplete {
            asks++
            refused("owner_not_verifiable", "owner_standing_unreadable", checked = false)
        }
        // 2 + 4 + 8 + 8 + 8 = 30: five gaps, so six asks, then the window is over.
        assertEquals(6, asks)
        assertEquals(SetupCompletePhase.WAITING_STOPPED, vm.state.value.ownershipClaim.setupComplete.phase)
    }

    @Test
    fun anUnavailableOrNoNodeReasonIsTerminalAfterOneAsk() = runBlockingTest {
        for (reason in listOf("owner_standing_unavailable", "no_node")) {
            val vm = agentAtFinalStep(Node())
            var asks = 0
            vm.finishAgentSetup(
                claimPinProvider = { "7F3K-Q9MZ" },
                submit = { asks++; refused("owner_not_verifiable", reason, checked = false) },
            )
            val s = vm.until("terminal $reason") { it.ownershipClaim.setupComplete.phase == SetupCompletePhase.UNAVAILABLE }
            assertEquals(1, asks, "asking again can never succeed")
            assertEquals(reason, s.ownershipClaim.setupComplete.reasonId)
        }
    }

    @Test
    fun theOwnersStopIsItsOwnStateAndNotAGenericError() = runBlockingTest {
        val vm = agentAtFinalStep(Node())
        var asks = 0
        vm.finishAgentSetup(
            claimPinProvider = { "7F3K-Q9MZ" },
            submit = { asks++; refused("stopped_by_owner", status = 423) },
        )
        val s = vm.until("stopped") { it.ownershipClaim.setupComplete.phase == SetupCompletePhase.STOPPED_BY_OWNER && !it.isSubmitting }
        assertEquals(1, asks, "a stop is not asked again")
        assertNull(s.submissionError, "no generic error panel over a named state")
    }

    @Test
    fun nodeUnclaimedIsAWaitAfterAClaimAndItsOwnStateWithout() = runBlockingTest {
        val claimed = agentAtFinalStep(Node(), windowMs = 2)
        claimed.finishAgentSetup(claimPinProvider = { "7F3K-Q9MZ" }, submit = { refused("node_unclaimed", checked = true) })
        claimed.until("waited then stopped") { it.ownershipClaim.setupComplete.phase == SetupCompletePhase.WAITING_STOPPED }

        // No claim was made (the person chose to finish unclaimed): nothing will change it.
        val unclaimed = track(SetupViewModel(FakeCIRISApiClientForBilling(), hasAgent = true, ownerStandingAskMs = 1))
        val result = unclaimed.runSetupComplete { refused("node_unclaimed", checked = true) }
        assertFalse(result.success)
        assertEquals(SetupCompletePhase.NODE_UNCLAIMED, unclaimed.state.value.ownershipClaim.setupComplete.phase)
    }

    @Test
    fun anUnnamedFailureKeepsItsGenericErrorAndIsNeverReSent() = runBlockingTest {
        val vm = track(SetupViewModel(FakeCIRISApiClientForBilling(), hasAgent = true))
        // An ANSWER (a 400 with no name), not a missing one: nothing to re-read.
        vm.runSetupComplete { SetupCompletionResult(false, "Setup failed", error = "HTTP 400: boom", status = 400) }
        val s = vm.state.value
        assertEquals(SetupCompletePhase.FAILED, s.ownershipClaim.setupComplete.phase)
        assertEquals("HTTP 400: boom", s.submissionError)
        // CIRISAgent#1193: the completion may have gone; the only way out is to leave.
        assertEquals(setOf("continue"), completeActions(s.ownershipClaim, true))
    }

    @Test
    fun anotherHeldKindIsAHoldWithAWayOutAndNoReSend() = runBlockingTest {
        val vm = agentAtFinalStep(Node())
        var asks = 0
        vm.finishAgentSetup(claimPinProvider = { "7F3K-Q9MZ" }, submit = { asks++; refused("halted", status = 423) })
        val s = vm.until("held") { it.ownershipClaim.setupComplete.phase == SetupCompletePhase.HELD && !it.isSubmitting }
        assertEquals(1, asks)
        assertEquals("halted", s.ownershipClaim.setupComplete.reasonId)
        assertEquals(setOf("continue"), completeActions(s.ownershipClaim, true))
    }

    // ── B1: a declined or under-18 setup on the agent build ──────────────────

    @Test
    fun aDeclinedAgeOnTheAgentBuildEndsNamedWithNoClaimOfferedAndAWayOut() = runBlockingTest {
        // The agent build with no claim made on purpose: a minor or declined answer.
        val vm = track(SetupViewModel(FakeCIRISApiClientForBilling(), hasAgent = true, ownerStandingAskMs = 1))
        vm.declineAgeRange()
        vm.claimLocalNodeOwnership(claimPinProvider = { null })
        assertTrue(vm.state.value.ownershipClaim.skipped)
        val result = vm.runSetupComplete { refused("node_unclaimed", checked = true) }
        assertFalse(result.success)
        val c = vm.state.value.ownershipClaim
        assertEquals(SetupCompletePhase.NEEDS_STEWARD, c.setupComplete.phase)
        val acts = completeActions(c, true)
        assertFalse("retry_claim" in acts, "a claim that is refused on purpose is not offered again")
        assertTrue("continue" in acts)
    }

    // ── B2: every ending has a way out; only the right ones re-send ──────────

    @Test
    fun noEndingOfTheAgentsCompletionIsLeftWithoutAWayOut() {
        val landed = NodeOwnershipClaimState(claimed = true)
        for (phase in listOf(
            SetupCompletePhase.UNAVAILABLE, SetupCompletePhase.STOPPED_BY_OWNER, SetupCompletePhase.HELD,
            SetupCompletePhase.NEEDS_STEWARD, SetupCompletePhase.FAILED, SetupCompletePhase.NOT_KNOWN, SetupCompletePhase.NODE_UNCLAIMED,
            SetupCompletePhase.WAITING_STOPPED,
        )) {
            val acts = completeActions(landed.copy(setupComplete = SetupCompleteOutcome(phase)), true)
            assertTrue("continue" in acts, "$phase leaves by Continue")
            assertEquals(phase == SetupCompletePhase.WAITING_STOPPED, "check_again" in acts, "$phase: only a wait that ran out is asked again")
        }
        // The claim is offered again only when the refusal was not final.
        val unclaimed = NodeOwnershipClaimState(setupComplete = SetupCompleteOutcome(SetupCompletePhase.NODE_UNCLAIMED))
        assertTrue("retry_claim" in completeActions(unclaimed.copy(error = "x", errorRecoverable = true), true))
        assertFalse("retry_claim" in completeActions(unclaimed.copy(error = "pin rejected", errorRecoverable = false), true))
        // In flight, and while waiting by itself, nothing is offered.
        assertEquals(emptySet(), completeActions(landed.copy(inProgress = true), true))
        assertEquals(emptySet(), completeActions(landed.copy(setupComplete = SetupCompleteOutcome(SetupCompletePhase.WAITING_FOR_OWNER_STANDING)), true))
        // A done completion with a line to read, and a node client with one.
        assertEquals(setOf("continue"), completeActions(landed.copy(age = StepOutcome(StepOutcomeKind.NOT_SERVED), setupComplete = SetupCompleteOutcome(SetupCompletePhase.DONE)), true))
        assertEquals(setOf("continue"), completeActions(landed.copy(age = StepOutcome(StepOutcomeKind.NOT_SERVED)), false))
        assertEquals(emptySet(), completeActions(landed, false))
    }

    // ── retryClaim on the node client never calls the agent ──────────────────

    @Test
    fun retryClaimOnTheNodeClientNeverCallsTheAgent() = runBlockingTest {
        val node = Node()
        val vm = track(SetupViewModel(FakeCIRISApiClientForBilling(), hasAgent = false, addDeviceApiOverride = node, addDevicePollMs = 5))
        vm.chooseIdentityPath(IdentityPath.EXISTING)
        vm.setAddDeviceContact("CIRIS-V3-EXAMPLE-LONG-FORM")
        vm.sendAddDeviceRequest()
        vm.until("approved") { it.addDevice.phase == AddDevicePhase.APPLIED }
        var submitted = 0
        assertTrue(vm.retryClaim(claimPinProvider = { "7F3K-Q9MZ" }, submit = { submitted++; SetupCompletionResult(true, "ok") }))
        vm.until("claimed") { it.ownershipClaim.claimed && !it.isSubmitting }
        assertEquals(0, submitted)
    }

    // ── A cancel during the session collection does not strand the wizard ─────

    @Test
    fun aTimeoutWhileCollectingTheSessionLeavesNothingInFlightAndCompletes() = runBlockingTest {
        val node = object : AddDeviceSetupApi {
            override suspend fun startSix(code: String, label: String?, deviceClass: String) = progress("requested", code = "482913", pickup = "pickup-held-in-memory")
            override suspend fun status() = progress("applied", owner = "eric-moore-v1", session = "waiting", nodeOwner = "bound")
            override suspend fun collectAddDeviceSession(pickup: String): ClaimedSessionGrant = awaitCancellation()
            override suspend fun cancel() = progress("cancelled")
        }
        var submitted = 0
        val vm = track(
            SetupViewModel(
                FakeCIRISApiClientForBilling(), hasAgent = true, addDeviceApiOverride = node, addDevicePollMs = 5,
                claimSettleTimeoutMs = 150, ownerStandingAskMs = 1,
            ),
        )
        vm.setRunWithoutAi(true)
        vm.chooseIdentityPath(IdentityPath.EXISTING)
        vm.setAddDeviceContact("CIRIS-V3-EXAMPLE-LONG-FORM")
        vm.sendAddDeviceRequest()
        vm.setUsername("qaadmin"); vm.setUserPassword("hunter2hunter2"); vm.setUserPasswordConfirm("hunter2hunter2")
        vm.until("approved") { it.addDevice.phase == AddDevicePhase.APPLIED }
        vm.nextStep()
        vm.setAccordMetricsConsent(false)
        vm.finishAgentSetup(claimPinProvider = { "7F3K-Q9MZ" }, submit = { submitted++; SetupCompletionResult(true, "ok") })

        val s = vm.until("settled") { it.ownershipClaim.setupComplete.phase == SetupCompletePhase.DONE && !it.isSubmitting }
        assertFalse(s.ownershipClaim.inProgress, "nothing left turning")
        assertTrue(s.ownershipClaim.claimed, "the node IS owned once complete applied the claim")
        assertNotNull(s.ownershipClaim.error, "seated and not signed in, with the reason stated (CSD-093 §2.2)")
        assertEquals(1, submitted, "the agent's completion is sent once and is its own outcome")
    }

    // ── Follow-up writes keep their outcomes ─────────────────────────────────

    @Test
    fun anAnnounceAndATraceAnswerThatWereNotTakenAreKeptAndHoldCompleteForReading() = runBlockingTest {
        // A real client with nothing listening: the node's own options go nowhere,
        // and each one's failure is the outcome to keep.
        val saved = CIRISApiClient.LOCAL_NODE_URL
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:1")
        try {
            val api = CIRISApiClient("http://127.0.0.1:1", null)
            val vm = track(SetupViewModel(api, hasAgent = false, addDeviceApiOverride = Node(), addDevicePollMs = 5, nodeEditionProvider = { ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 }))
            vm.setAnnounceOwnership(true)
            vm.setAccordMetricsConsent(true)
            vm.chooseIdentityPath(IdentityPath.EXISTING)
            vm.setAddDeviceContact("CIRIS-V3-EXAMPLE-LONG-FORM")
            vm.sendAddDeviceRequest()
            vm.until("approved") { it.addDevice.phase == AddDevicePhase.APPLIED }

            vm.claimLocalNodeOwnership(claimPinProvider = { "7F3K-Q9MZ" })

            val s = vm.until("settled") { it.ownershipClaim.claimed && !it.ownershipClaim.inProgress }
            assertTrue(s.ownershipClaim.announce.needsNote, "announce: ${s.ownershipClaim.announce}")
            assertTrue(s.ownershipClaim.trace.needsNote, "trace: ${s.ownershipClaim.trace}")
            assertTrue(s.ownershipClaim.hasPendingStepNote)
            assertFalse(shouldAutoFinishSetup(s.ownershipClaim, addDevicePath = true), "the lines are read first")
        } finally {
            CIRISApiClient.setLocalNodeUrl(saved)
        }
    }

    // ── complete-no-reread: no answer is "not known"; the agent's status decides ──

    private fun agentVm(setupRequired: suspend () -> Boolean) =
        track(SetupViewModel(FakeCIRISApiClientForBilling(), hasAgent = true, ownerStandingAskMs = 1, setupRequiredReader = setupRequired))

    private val noAnswer = SetupCompletionResult(false, "Setup failed", error = "timed out")

    @Test
    fun aCompletionWithNoAnswerThatTheReadFindsAppliedIsDoneAndNotReSent() = runBlockingTest {
        val vm = agentVm { false }
        var sent = 0
        vm.runSetupComplete { sent++; noAnswer }
        assertEquals(SetupCompletePhase.DONE, vm.state.value.ownershipClaim.setupComplete.phase)
        assertEquals(1, sent)
    }

    @Test
    fun aCompletionWithNoAnswerThatTheReadFindsNotAppliedIsFailedAndNotReSent() = runBlockingTest {
        val vm = agentVm { true }
        var sent = 0
        vm.runSetupComplete { sent++; noAnswer }
        assertEquals(SetupCompletePhase.FAILED, vm.state.value.ownershipClaim.setupComplete.phase)
        assertEquals(1, sent)
    }

    @Test
    fun aCompletionWithNoAnswerAndNoReadStaysNotKnownWithAWayOut() = runBlockingTest {
        val vm = agentVm { throw RuntimeException("no answer") }
        var sent = 0
        vm.runSetupComplete { sent++; SetupCompletionResult(false, "Setup failed", error = "HTTP 502", status = 502) }
        val c = vm.state.value.ownershipClaim
        assertEquals(SetupCompletePhase.NOT_KNOWN, c.setupComplete.phase)
        assertEquals(1, sent)
        assertEquals(setOf("continue"), completeActions(c, true))
    }

    private fun runBlockingTest(body: suspend () -> Unit) = runBlocking { body() }
}
