package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.DeferralData
import ai.ciris.mobile.shared.api.IdentityResolveData
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.api.ResolveDeferralData
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.api.TicketData
import ai.ciris.mobile.shared.api.WAStatusData
import ai.ciris.mobile.shared.approvals.ApprovalNotificationSink
import ai.ciris.mobile.shared.approvals.ApprovalNotifier
import ai.ciris.mobile.shared.approvals.ApprovalsApi
import ai.ciris.mobile.shared.approvals.BudgetGrantError
import ai.ciris.mobile.shared.approvals.BudgetGrantOutcome
import ai.ciris.mobile.shared.approvals.InMemoryNotifiedApprovalStore
import ai.ciris.mobile.shared.approvals.ResolveSubject
import ai.ciris.mobile.shared.approvals.TicketBudgetState
import ai.ciris.mobile.shared.approvals.TicketUpdateOutcome
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Whoever approves or rejects something is told what came of it** (CSD-041, CIRISClient#688), and the page says of
 * each of its reads what it came to (#710). One decision goes out for one press, a decision without an answer is not
 * told as a no, and the list is read again whatever came of it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ApprovalOutcomesTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest fun tearDown() { Dispatchers.resetMain() }

    private class Api : ApprovalsApi {
        var status: suspend () -> WAStatusData = { WAStatusData(true, 1, 1, 1, 0.0, null) }
        var list: suspend () -> List<DeferralData> = { listOf(deferral("d1")) }
        var tickets: suspend () -> List<TicketData> = { listOf(proposal("t1")) }
        var resolve: suspend () -> Boolean = { true }
        var grant: suspend () -> BudgetGrantOutcome = { BudgetGrantOutcome(true) }
        var update: suspend () -> TicketUpdateOutcome = { TicketUpdateOutcome.OK }
        var statusNow: suspend () -> String = { "blocked" }
        var listAsks = 0
        var ticketAsks = 0

        /** What went out as a decision, in order. */
        val sent = mutableListOf<String>()

        override suspend fun fetchWAStatus() = status()
        override suspend fun fetchDeferrals(): List<DeferralData> { listAsks++; return list() }
        override suspend fun fetchProposals(): List<TicketData> { ticketAsks++; return tickets() }
        override suspend fun resolveDeferral(deferralId: String, resolution: String, guidance: String): ResolveDeferralData {
            sent += "$resolution $deferralId"
            return ResolveDeferralData(deferralId, resolve(), "2026-12-24T08:01:00Z")
        }
        override suspend fun resolveIdentityDeferral(deferralId: String, resolution: String, guidance: String, subject: ResolveSubject?): IdentityResolveData {
            sent += "identity $resolution $deferralId"
            return IdentityResolveData(deferralId, resolve(), null, null, null)
        }
        override suspend fun fetchTicketBudget(ticketId: String): TicketBudgetState? = null
        override suspend fun grantBudget(ticketId: String, amount: String, currency: String, purpose: String, expiresInHours: Int): BudgetGrantOutcome {
            sent += "grant $ticketId"
            return grant()
        }
        override suspend fun updateTicketStatus(ticketId: String, status: String, notes: String?, expectedStatus: String?): TicketUpdateOutcome {
            sent += "$status $ticketId"
            return update()
        }
        override suspend fun readTicketStatus(ticketId: String) = statusNow()
    }

    private class Sink : ApprovalNotificationSink {
        val shown = mutableListOf<String>()
        override fun hasPermission() = true
        override suspend fun requestPermission() = true
        override fun show(id: String, title: String, body: String) { shown += id }
    }

    private companion object {
        val refusedOnce = AnsweredError("API error: HTTP 400", NodeRefusal(null, "It may have already been resolved.", 400))
        val stopped = AnsweredError("API error: HTTP 423", NodeRefusal(null, null, 423), heldKind = "stopped_by_owner")
        val broke = AnsweredError("API error: HTTP 503", NodeRefusal(null, "Service Unavailable", 503))
        val noAnswer = RuntimeException("Request timeout has expired")

        fun deferral(id: String) = DeferralData(
            deferralId = id, createdAt = "2026-12-24T08:00:00Z", deferredBy = "agent", taskId = "task-$id", thoughtId = "th-$id",
            reason = "It asks", channelId = null, userId = null, priority = "high", assignedWaId = null, requiresRole = null,
            status = "pending", resolution = null, resolvedAt = null, question = "May I?", context = null, timeoutAt = null,
        )

        fun proposal(id: String) = TicketData(
            ticketId = id, sop = "AGENT_PROPOSAL", ticketType = "proposal", status = "blocked", priority = 5, email = "agent@example.org",
            userIdentifier = null, submittedAt = "2026-12-24T08:00:00Z", deadline = null, lastUpdated = "2026-12-24T08:00:00Z",
            completedAt = null, notes = "It asks for money", automated = false,
            metadata = Json.parseToJsonElement(
                """{"__proposal__":{"proposed_by":"agent","goal_description":"Pay the fee"},
                    "__requested_budget__":{"requested_amount":"25.00","requested_currency":"USDC","purpose":"The fee","justification":"registry"}}""",
            ) as JsonObject,
        )
    }

    /** An open page polls without an end, and runTest runs what is left until nothing is: a test that fails lets go of it too. */
    private fun TestScope.page(api: Api, sink: Sink = Sink()) =
        WiseAuthorityViewModel(api, ApprovalNotifier(sink, InMemoryNotifiedApprovalStore()))
            .also { vm -> backgroundScope.coroutineContext.job.invokeOnCompletion { vm.viewModelScope.cancel() } }

    // ── The reads ────────────────────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-041 status=failed
    @Test
    fun aStatusThatFailsTakesNoOtherReadWithIt() = runTest {
        val api = Api().apply { status = { throw noAnswer } }
        val vm = page(api)
        vm.refresh(); advanceUntilIdle()
        assertNull(vm.waStatus.value, "a status nobody answered is not drawn")
        assertEquals(listOf("d1", "t1"), vm.approvals.value.map { it.id })
        assertEquals(ApprovalsReads(listRead = true, proposalsRead = true), vm.reads.value)

        api.status = { WAStatusData(true, 1, 1, 1, 0.0, null) }
        vm.refresh(); advanceUntilIdle()
        assertEquals(1, vm.waStatus.value?.pendingDeferrals)
        api.status = { throw noAnswer }
        vm.startPolling(); runCurrent()
        assertNull(vm.waStatus.value, "nor is the one before it, after a read that failed")
    }

    // csd-case: CSD-041 deferrals=failed
    // csd-case: CSD-041 deferrals.answer=refused
    // csd-case: CSD-041 deferrals.answer=not_here
    @Test
    fun aListThatGaveNoneSaysWhyAndTheBadgeKeepsWhatItKnew() = runTest {
        val api = Api()
        val vm = page(api)
        vm.refresh(); advanceUntilIdle()
        assertEquals(2, vm.pendingApprovalCount.value)

        for ((thrown, why) in listOf(
            noAnswer to ReadFailure.Failed(noAnswer.message),
            stopped to ReadFailure.Refused(RefusedText.STOPPED, stopped.message),
            RouteNotOnThisHost("/v1/wa/deferrals") to null,
        )) {
            api.list = { throw thrown }
            vm.refresh(); advanceUntilIdle()
            assertFalse(vm.reads.value.listRead, "$thrown")
            if (why != null) assertEquals(why, vm.reads.value.listFailure) else assertIs<ReadFailure.NotOnThisNode>(vm.reads.value.listFailure)
            assertTrue(vm.reads.value.proposalsRead, "the proposals answered for themselves")
            assertEquals(2, vm.pendingApprovalCount.value, "the badge is no answer of this read, and keeps its own")
        }

        api.list = { listOf(deferral("d1"), deferral("d2")) }
        vm.refresh(); advanceUntilIdle()
        assertEquals(ApprovalsReads(listRead = true, proposalsRead = true), vm.reads.value)
        assertEquals(3, vm.pendingApprovalCount.value)
    }

    // csd-case: CSD-041 proposals=failed
    // csd-case: CSD-041 proposals.answer=refused
    @Test
    fun proposalsThatGaveNoneSayWhyAndTheBadgeKeepsWhatItKnew() = runTest {
        val api = Api()
        val vm = page(api)
        vm.refresh(); advanceUntilIdle()
        for ((thrown, came) in listOf(
            stopped to ApprovalsReads(listRead = true, proposalsRead = true, proposalsFailure = ReadFailure.Refused(RefusedText.STOPPED, stopped.message)),
            noAnswer to ApprovalsReads(listRead = true, proposalsFailure = ReadFailure.Failed(noAnswer.message)),
        )) {
            api.tickets = { throw thrown }
            vm.refresh(); advanceUntilIdle()
            assertEquals(came, vm.reads.value, "a no is an answer, and silence is none")
            assertEquals(2, vm.pendingApprovalCount.value, "the request for money still waits")
        }

        val out = CompletableDeferred<List<TicketData>>()
        api.tickets = { out.await() }
        vm.refresh(); runCurrent()
        assertEquals(ApprovalsReads(listRead = true), vm.reads.value, "asked anew, nothing is said of the read before it")
        out.complete(emptyList()); advanceUntilIdle()
        assertEquals(ApprovalsReads(listRead = true, proposalsRead = true), vm.reads.value)
        assertEquals(1, vm.pendingApprovalCount.value)
    }

    @Test
    fun theListIsOnItsWayWhoeverAskedForIt() = runTest {
        var gate = CompletableDeferred<List<DeferralData>>()
        val api = Api().apply { list = { gate.await() } }
        val vm = page(api)
        vm.startPolling(); runCurrent()
        assertTrue(vm.isLoading.value, "the first read of a visit")
        assertFalse(vm.reads.value.listRead)
        gate.complete(listOf(deferral("d1"))); runCurrent()
        assertFalse(vm.isLoading.value)
        assertTrue(vm.reads.value.listRead)

        gate = CompletableDeferred()
        advanceTimeBy(10_001)
        assertTrue(vm.isLoading.value, "the timed read")
        assertTrue(vm.reads.value.listRead, "which leaves the last answer up")
        assertEquals(2, api.listAsks)
        advanceTimeBy(60_000)
        assertEquals(2, api.listAsks, "and is not asked again while it is out")

        // Refresh lets go of it, and the answer of the read before it does not come back.
        val late = gate
        gate = CompletableDeferred()
        vm.refresh(); runCurrent()
        assertFalse(vm.reads.value.listRead)
        assertEquals(3, api.listAsks)
        late.complete(listOf(deferral("d-late"))); runCurrent()
        assertTrue(vm.isLoading.value)
        assertFalse(vm.reads.value.listRead)
        gate.complete(emptyList()); runCurrent()
        assertFalse(vm.isLoading.value)
        assertEquals(emptyList(), vm.deferrals.value)
    }

    // ── A decision on a deferral ─────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-041 result=approved
    // csd-case: CSD-041 result=rejected
    // csd-case: CSD-041 result=refused
    // csd-case: CSD-041 result=unknown
    @Test
    fun whatCameOfADecisionIsSaidAndTheListIsReadAgain() = runTest {
        fun refused(e: AnsweredError) = IdentityResolveOutcome.Refused(e.refusal, e.heldKind)
        val answers: List<Triple<String, suspend () -> Boolean, IdentityResolveOutcome>> = listOf(
            Triple("approve", { true }, IdentityResolveOutcome.PlainApproved),
            Triple("reject", { true }, IdentityResolveOutcome.PlainRejected),
            Triple("modify", { true }, IdentityResolveOutcome.PlainRejected),
            Triple("approve", { false }, IdentityResolveOutcome.NotResolved),
            Triple("approve", { throw refusedOnce }, refused(refusedOnce)),
            Triple("reject", { throw stopped }, refused(stopped)),
            Triple("approve", { throw broke }, IdentityResolveOutcome.Unknown()),
            Triple("approve", { throw noAnswer }, IdentityResolveOutcome.Unknown()),
        )
        for ((decision, answer, outcome) in answers) {
            val api = Api().apply { resolve = answer }
            val vm = page(api)
            vm.refresh(); advanceUntilIdle()
            vm.resolveDeferral("d1", decision, "It is safe"); advanceUntilIdle()
            assertEquals(outcome, vm.identityOutcome.value, decision)
            assertEquals(listOf("$decision d1"), api.sent, "sent once, whatever came of it")
            assertEquals(2, api.listAsks, "$outcome: the list is read again at once")
            assertFalse(vm.isResolving.value)

            vm.resolveIdentityDeferral("d1", decision, "It is safe", null); advanceUntilIdle()
            val same = when (outcome) {
                IdentityResolveOutcome.PlainApproved -> IdentityResolveOutcome.Approved(null, null)
                IdentityResolveOutcome.PlainRejected -> IdentityResolveOutcome.Rejected
                else -> outcome
            }
            assertEquals(same, vm.identityOutcome.value, "identity $decision")
            assertEquals(3, api.listAsks, "identity $outcome: the list is read again at once")
        }
    }

    @Test
    fun aRefusalIsSaidInTheBundlesWordsOrTheAssistantsOwn() {
        val refused = { status: Int, id: String?, said: String?, held: String? ->
            IdentityResolveOutcome.Refused(NodeRefusal(id, said, status), held).textKey
        }
        assertEquals(RefusedText.STOPPED, refused(423, null, null, "stopped_by_owner"))
        assertEquals(RefusedText.SESSION_ENDED, refused(401, null, "Invalid session token", null))
        assertNull(refused(400, null, "It may have already been resolved.", null))
        assertNull(refused(403, null, "Not authorized to resolve a medical deferral.", null), "not a matter of who owns this device")
    }

    @Test
    fun aDecisionThatLandedIsCountedNoMoreAndNotAnnouncedAgain() = runTest {
        val api = Api()
        val sink = Sink()
        val vm = page(api, sink)
        vm.refresh(); advanceUntilIdle()
        assertEquals(listOf("d1", "t1"), sink.shown)
        val again = CompletableDeferred<List<DeferralData>>()
        api.list = { again.await() }
        vm.resolveDeferral("d1", "approve", "It is safe"); advanceUntilIdle()
        assertEquals(1, vm.pendingApprovalCount.value)
        assertTrue(vm.isLoading.value)
        again.complete(emptyList()); advanceUntilIdle()
        assertEquals(1, vm.pendingApprovalCount.value)
        assertEquals(listOf("d1", "t1"), sink.shown)
    }

    @Test
    fun aSecondPressWhileOneIsOnItsWaySendsNothing() = runTest {
        val gate = CompletableDeferred<Boolean>()
        val api = Api().apply { resolve = { gate.await() }; statusNow = { gate.await(); "blocked" } }
        val vm = page(api)
        vm.refresh(); advanceUntilIdle()
        vm.resolveDeferral("d1", "approve", "It is safe")
        vm.resolveDeferral("d1", "approve", "It is safe")
        vm.resolveIdentityDeferral("d1", "reject", "No", null)
        vm.rejectProposal("t1", null)
        vm.promoteProposal("t1", null)
        runCurrent()
        assertTrue(vm.isResolving.value)
        gate.complete(true); advanceUntilIdle()
        assertEquals(listOf("approve d1"), api.sent)
        assertEquals(IdentityResolveOutcome.PlainApproved, vm.identityOutcome.value)

        vm.rejectProposal("t1", null)
        vm.rejectProposal("t1", null)
        vm.promoteProposal("t1", null)
        advanceUntilIdle()
        assertEquals(listOf("approve d1", "cancelled t1"), api.sent)
    }

    // ── A decision on a proposal ─────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-041 decision_result=declined
    // csd-case: CSD-041 decision_result=unknown
    @Test
    fun aDecisionOnAProposalThatDidNotLandIsSaidAndTheProposalsAreReadAgain() = runTest {
        val changed = ProposalDecision.Declined("mobile.wa_update_changed")
        val failed = ProposalDecision.Declined("mobile.wa_update_failed")
        val answers: List<Triple<suspend () -> TicketUpdateOutcome, String, ProposalDecision?>> = listOf(
            Triple({ TicketUpdateOutcome.OK }, "taken", null),
            Triple({ TicketUpdateOutcome.NOT_ALLOWED }, "not allowed", ProposalDecision.Declined("mobile.wa_update_not_allowed")),
            Triple({ TicketUpdateOutcome.CHANGED }, "changed", changed),
            Triple({ TicketUpdateOutcome.FAILED }, "no reason", failed),
            Triple({ throw stopped }, "stopped", ProposalDecision.Declined(RefusedText.STOPPED)),
            Triple({ TicketUpdateOutcome.UNKNOWN }, "a 500", ProposalDecision.NotKnown()),
            Triple({ throw broke }, "a 503", ProposalDecision.NotKnown()),
            Triple({ throw noAnswer }, "no answer", ProposalDecision.NotKnown()),
        )
        for ((answer, name, said) in answers) {
            val api = Api().apply { update = answer }
            val vm = page(api)
            vm.refresh(); advanceUntilIdle()
            vm.rejectProposal("t1", null); advanceUntilIdle()
            assertEquals(said, vm.proposalDecision.value, name)
            assertEquals(listOf("cancelled t1"), api.sent, name)
            assertEquals(2, api.ticketAsks, "$name: the proposals are read again at once")
            assertFalse(vm.isResolving.value)
            vm.loadBudgetState("t1")
            assertNull(vm.proposalDecision.value, "a dialog that opens starts with nothing said")
            advanceUntilIdle()
        }

        // Nothing went out: the look at where the proposal stands failed, or found it decided.
        val before: List<Triple<suspend () -> String, String, ProposalDecision>> = listOf(
            Triple({ throw noAnswer }, "not known where it stands", failed),
            Triple({ throw broke }, "a 503", failed),
            Triple({ throw AnsweredError("API error: HTTP 404", NodeRefusal(null, "Ticket t1 not found", 404)) }, "gone", changed),
            Triple({ "cancelled" }, "decided", changed),
        )
        for ((now, name, said) in before) {
            val api = Api().apply { statusNow = now }
            val vm = page(api)
            vm.refresh(); advanceUntilIdle()
            vm.promoteProposal("t1", null); advanceUntilIdle()
            assertEquals(said, vm.proposalDecision.value, name)
            assertEquals(emptyList(), api.sent, name)
            assertEquals(2, api.ticketAsks, name)
        }
    }

    @Test
    fun aGrantWithoutAnAnswerIsNotToldAsANo() = runTest {
        for (answer in listOf<suspend () -> BudgetGrantOutcome>(
            { BudgetGrantOutcome(false, BudgetGrantError.NO_ANSWER) },
            { throw noAnswer },
        )) {
            val api = Api().apply { grant = answer }
            val vm = page(api)
            vm.refresh(); advanceUntilIdle()
            vm.grantBudget("t1", "25.00", "USDC", "The fee", 24, promote = true); advanceUntilIdle()
            assertEquals(ProposalDecision.NotKnown(), vm.proposalDecision.value)
            assertEquals(listOf("grant t1"), api.sent, "and the work is not started on it")
            assertEquals(2, api.ticketAsks)
        }

        val api = Api().apply { grant = { BudgetGrantOutcome(false, BudgetGrantError.UNKNOWN, RefusedText.STOPPED) } }
        val vm = page(api)
        vm.refresh(); advanceUntilIdle()
        vm.grantBudget("t1", "25.00", "USDC", "The fee", 24, promote = false); advanceUntilIdle()
        assertEquals(ProposalDecision.Declined(RefusedText.STOPPED), vm.proposalDecision.value)
    }

    @Test
    fun aBudgetThatIsApprovedWhileTheStartIsNotConfirmedSaysBoth() = runTest {
        for (answer in listOf<suspend () -> TicketUpdateOutcome>(
            { TicketUpdateOutcome.UNKNOWN }, { TicketUpdateOutcome.CHANGED }, { throw noAnswer }, { throw stopped },
        )) {
            val api = Api().apply { update = answer }
            val vm = page(api)
            vm.refresh(); advanceUntilIdle()
            var told: BudgetGrantOutcome? = null
            vm.grantBudget("t1", "25.00", "USDC", "The fee", 24, promote = true) { told = it }
            advanceUntilIdle()
            assertEquals(true, told?.ok, "the budget stands")
            assertEquals(ProposalDecision.NotKnown("mobile.wa_budget_start_not_confirmed"), vm.proposalDecision.value)
            assertEquals(listOf("grant t1", "pending t1"), api.sent, "neither is sent a second time")
        }
    }

    // ── Whose answer it is ───────────────────────────────────────────────────────────────────────────────────

    @Test
    fun theNextPersonDoesNotReadWhatCameOfTheLastOnesDecision() = runTest {
        val first = CompletableDeferred<Boolean>()
        val second = CompletableDeferred<Boolean>()
        val api = Api().apply { resolve = { first.await() } }
        val vm = page(api)
        vm.resolveDeferral("d1", "approve", "It is safe"); runCurrent()
        vm.stopApprovalWatch() // signed out
        assertFalse(vm.isResolving.value)

        api.resolve = { second.await() }
        vm.resolveDeferral("d2", "reject", "No"); runCurrent()
        first.complete(true); runCurrent()
        assertNull(vm.identityOutcome.value, "the answer to somebody else's decision")
        assertTrue(vm.isResolving.value, "and it does not free the one on its way")
        second.complete(true); advanceUntilIdle()
        assertEquals(IdentityResolveOutcome.PlainRejected, vm.identityOutcome.value)
    }

    @Test
    fun whatWasSaidOnOneVisitIsNotSaidOnTheNext() = runTest {
        val api = Api().apply { update = { TicketUpdateOutcome.NOT_ALLOWED } }
        val vm = page(api)
        vm.startPolling(); runCurrent()
        vm.resolveDeferral("d1", "approve", "It is safe"); runCurrent()
        vm.rejectProposal("t1", null); runCurrent()
        assertEquals(IdentityResolveOutcome.PlainApproved, vm.identityOutcome.value)
        assertEquals(ProposalDecision.Declined("mobile.wa_update_not_allowed"), vm.proposalDecision.value)
        vm.stopPolling()
        assertNull(vm.identityOutcome.value)
        assertNull(vm.proposalDecision.value)

        // One that is still on its way as the person leaves is there when they come back.
        val gate = CompletableDeferred<Boolean>()
        api.resolve = { gate.await() }
        vm.startPolling(); runCurrent()
        vm.resolveDeferral("d1", "approve", "It is safe"); runCurrent()
        vm.stopPolling()
        gate.complete(true); runCurrent()
        vm.startPolling(); runCurrent()
        assertEquals(IdentityResolveOutcome.PlainApproved, vm.identityOutcome.value)
    }
}
