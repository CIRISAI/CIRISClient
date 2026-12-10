package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AddDeviceSetupApi
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Add a device, on the NEW device** (CSD-093; CIRISServer `e06b8e71`
 * `src/add_device.rs`, `src/bootstrap.rs`).
 *
 * The wizard against a scripted node: the first question, the request and
 * each refusal by id, polling to an answer, the end of first run (apply, then
 * collect the session, then the agent's setup-complete) and the restart-resume.
 * The wire half is `AddDeviceWireTest` (desktopTest, a real socket).
 */
class AddDeviceSetupTest {

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    /** Every wizard a test made: its poll is stopped before Main is reset, or it leaks into the next test. */
    private val made = mutableListOf<SetupViewModel>()
    private fun track(vm: SetupViewModel) = vm.also { made += it }

    @AfterTest fun tearDown() {
        made.forEach { it.resetState() }
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    /** A node that answers from a script and records every call, in order. */
    private class ScriptedNode : AddDeviceSetupApi {
        val calls = mutableListOf<String>()
        var startAnswer: () -> AddDeviceProgress = { progress("requested", code = "482913") }
        val statusAnswers = ArrayDeque<() -> AddDeviceProgress>()
        var statusFallback: () -> AddDeviceProgress = { progress("requested", code = "482913") }
        var sessionAnswer: (String) -> ClaimedSessionGrant = { grant() }
        var lastStart: Pair<String, String?>? = null
        var lastClass: String? = null
        var lastPickup: String? = null
        var inFlight = 0
        var maxInFlight = 0

        override suspend fun startSix(code: String, label: String?, deviceClass: String): AddDeviceProgress {
            calls += "start"
            lastStart = code to label
            lastClass = deviceClass
            return startAnswer()
        }

        override suspend fun status(): AddDeviceProgress {
            calls += "status"
            inFlight++
            maxInFlight = maxOf(maxInFlight, inFlight)
            try {
                kotlinx.coroutines.delay(2)
                return (statusAnswers.removeFirstOrNull() ?: statusFallback)()
            } finally {
                inFlight--
            }
        }

        override suspend fun collectAddDeviceSession(pickup: String): ClaimedSessionGrant {
            calls += "claimed-session"
            lastPickup = pickup
            return sessionAnswer(pickup)
        }

        var cancelAnswer: () -> AddDeviceProgress = { progress("cancelled") }

        override suspend fun cancel(): AddDeviceProgress {
            calls += "cancel"
            return cancelAnswer()
        }
    }

    private companion object {
        /** The old words (`requested`, `approved`, `applied`) are the 0.6 states `waiting_for_owner`, `seating`, `seated`. */
        fun progress(state: String, code: String? = null, owner: String? = null, detail: String? = null, words: List<String>? = null, session: String? = null, nodeOwner: String? = null, pickup: String? = null) =
            AddDeviceProgress(
                state = when (state) { "requested" -> "waiting_for_owner"; "approved" -> "seating"; "applied" -> "seated"; else -> state },
                digits = code, person = owner, detail = detail, words = words, session = session, nodeOwner = nodeOwner, sessionPickup = pickup,
            )

        fun grant() = ClaimedSessionGrant(
            accessToken = "tok-owner", tokenType = "Bearer", expiresIn = 86_400, role = "SYSTEM_ADMIN", userId = "wa-root",
        )

        fun refusal(status: Int, id: String?) = NodeRefusal(id, id?.let { "english for $it" }, status)
    }

    private fun vm(node: ScriptedNode, hasAgent: Boolean = false) =
        track(
            SetupViewModel(
                FakeCIRISApiClientForBilling(), hasAgent = hasAgent, addDeviceApiOverride = node, addDevicePollMs = 5,
                addDeviceRetryMs = 5, addDeviceRetryWindowMs = 40,
            ),
        )

    private suspend fun SetupViewModel.until(what: String, pred: (SetupFormState) -> Boolean): SetupFormState =
        withContext(Dispatchers.Default) {
            try {
                withTimeout(10_000) { state.first(pred) }
            } catch (e: Exception) {
                throw AssertionError("never reached: $what (state: ${state.value.addDevice} ${state.value.ownershipClaim})", e)
            }
        }

    private fun SetupViewModel.asked(contact: String = "  CIRIS-V3-EXAMPLE-LONG-FORM  ", name: String = "S23 Phone") {
        chooseIdentityPath(IdentityPath.EXISTING)
        setDeviceName(name)
        setAddDeviceContact(contact)
        sendAddDeviceRequest()
    }

    // ── The first question ───────────────────────────────────────────────────

    private suspend fun SetupViewModel.cancelled(): SetupFormState {
        askCancelAddDevice() // one step: no sheet asks first
        return until("cancel settled") { !it.addDevice.cancelling && it.addDevice.cancelOutcome != null }
    }

    @Test
    fun theFirstStepIsAChoiceAndNeitherAnswerIsPreselected() {
        val vm = vm(ScriptedNode())
        val fresh = vm.state.value
        assertNull(fresh.identityPath, "no default: a default would mint a second identity for someone who has one")
        assertFalse(fresh.canProceedFromCurrentStep())
        assertNotNull(fresh.getStepValidationError())

        vm.chooseIdentityPath(IdentityPath.EXISTING)
        assertEquals(IdentityPath.EXISTING, vm.state.value.identityPath)
        assertFalse(vm.state.value.canProceedFromCurrentStep(), "the add-device path needs the fedID first")

        vm.chooseIdentityPath(IdentityPath.NEW)
        assertEquals(IdentityPath.NEW, vm.state.value.identityPath)
    }

    @Test
    fun theAddDevicePathAsksForNoFedIdNameAndNoAge() = runBlocking {
        val node = ScriptedNode()
        val vm = vm(node)
        vm.asked()
        val s = vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        assertEquals("", s.federationIdentity.label)
        assertNull(s.ageRange.selectedBandToken)
        assertTrue(s.canProceedFromCurrentStep(), "the fedID is all the YOU step needs on this path")
        assertNull(s.getStepValidationError())
    }

    @Test
    fun theRequestCarriesTheContactAndTheDeviceNameAndShowsTheMatchCode() = runBlocking {
        val node = ScriptedNode()
        val vm = vm(node)
        vm.asked()
        val s = vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        assertEquals("CIRIS-V3-EXAMPLE-LONG-FORM" to "S23 Phone", node.lastStart, "contact trimmed; the name is the label")
        assertEquals("482913", s.addDevice.matchCode)
    }

    @Test
    fun eachRefusalOfTheRequestLandsByIdAndOffersTryAgain() = runBlocking {
        val cases = listOf(
            409 to "add_device.not_accepting",
            404 to "add_device.unknown_identity",
            404 to "add_device.no_device",
            502 to "add_device.unreachable",
            409 to "add_device.already_owned",
            503 to "add_device.no_transport",
        )
        for ((status, id) in cases) {
            val node = ScriptedNode().apply { startAnswer = { throw refusal(status, id) } }
            val vm = vm(node)
            vm.asked()
            val s = vm.until("refused $id") { it.addDevice.phase == AddDevicePhase.REFUSED }
            assertEquals(id, s.addDevice.refusalReasonId)
            assertEquals(status, s.addDevice.refusalStatus)
            assertEquals("english for $id", s.addDevice.detail, "the node's English rides beside the id")
            assertTrue(s.canProceedFromCurrentStep(), "$id: the request goes out on the last step, so a refusal here does not shut Next")
        }
    }

    @Test
    fun notAcceptingThenRetryAfterTheOtherDeviceOpensSucceeds() = runBlocking {
        var first = true
        val node = ScriptedNode().apply {
            startAnswer = {
                if (first) { first = false; throw refusal(409, "add_device.not_accepting") }
                progress("requested", code = "111222")
            }
        }
        val vm = vm(node)
        vm.asked()
        vm.until("refused") { it.addDevice.phase == AddDevicePhase.REFUSED }
        vm.sendAddDeviceRequest()
        val s = vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        assertEquals("111222", s.addDevice.matchCode)
        assertNull(s.addDevice.refusalReasonId)
    }

    @Test
    fun deniedExpiredAndFailedEachEndTheRequestAndOfferANewOne() = runBlocking {
        for ((state, phase) in listOf("denied" to AddDevicePhase.DENIED, "expired" to AddDevicePhase.EXPIRED, "failed" to AddDevicePhase.FAILED)) {
            val node = ScriptedNode()
            node.statusAnswers += { progress(state, detail = if (state == "failed") "the owner-binding does not verify" else null) }
            val vm = vm(node)
            vm.asked()
            val s = vm.until(state) { it.addDevice.phase == phase }
            assertTrue(s.addDevice.phase.needsNewRequest, "$state needs a new request")
            assertTrue(s.canProceedFromCurrentStep(), "$state: the name and the fedID are what the YOU step needs; the request is sent at the last step")
            if (state == "failed") assertEquals("the owner-binding does not verify", s.addDevice.detail)
        }
    }

    @Test
    fun expiredThenSendANewRequestStartsAgainWithFreshKeysOnTheNode() = runBlocking {
        val node = ScriptedNode()
        node.statusAnswers += { progress("expired") }
        val vm = vm(node)
        vm.asked()
        vm.until("expired") { it.addDevice.phase == AddDevicePhase.EXPIRED }
        node.startAnswer = { progress("requested", code = "777888") }
        node.statusFallback = { progress("requested", code = "777888") }

        vm.sendAddDeviceRequest()

        val s = vm.until("requested again") { it.addDevice.phase == AddDevicePhase.REQUESTED && it.addDevice.matchCode == "777888" }
        assertEquals(2, node.calls.count { it == "start" }, "a NEW request: the node mints fresh device keys for each")
        assertTrue(s.canProceedFromCurrentStep())
    }

    @Test
    fun theOtherDeviceNoLongerHoldingTheRequestIsExpiredWithItsOwnSentence() = runBlocking {
        // fix/client-copy-0.5.232 (b3e05e27) src/add_device.rs:649-655: the
        // approving device answered Unknown (its 15 minutes, or an approval not
        // collected within 15), and B says `expired` with this detail.
        val gone = "your other device no longer holds this request — send a new one"
        val node = ScriptedNode()
        node.statusAnswers += { progress("expired", detail = gone) }
        val vm = vm(node)
        vm.asked()
        val s = vm.until("expired") { it.addDevice.phase == AddDevicePhase.EXPIRED }
        assertEquals(gone, s.addDevice.detail, "the detail picks the 'no longer holds it' sentence on screen")
        assertTrue(s.addDevice.phase.needsNewRequest)

        node.startAnswer = { progress("requested", code = "135790") }
        node.statusFallback = { progress("requested", code = "135790") }
        vm.sendAddDeviceRequest()
        val again = vm.until("requested again") { it.addDevice.phase == AddDevicePhase.REQUESTED && it.addDevice.matchCode == "135790" }
        assertNull(again.addDevice.detail, "a new request clears the old answer")
    }

    @Test
    fun aRealFailureStaysAFailure() = runBlocking {
        val node = ScriptedNode()
        node.statusAnswers += { progress("failed", detail = "the owner-binding does not verify") }
        val vm = vm(node)
        vm.asked()
        vm.until("failed") { it.addDevice.phase == AddDevicePhase.FAILED }
        Unit
    }

    @Test
    fun anIdleAnswerForASentRequestIsALostRequestNotAFreshStart() = runBlocking {
        val node = ScriptedNode()
        node.statusAnswers += { progress("idle") }
        val vm = vm(node)
        vm.asked()
        val s = vm.until("interrupted") { it.addDevice.phase == AddDevicePhase.INTERRUPTED }
        assertTrue(s.addDevice.phase.needsNewRequest)
    }

    @Test
    fun aLiveRequestLocksTheFirstQuestionUntilCancelled() = runBlocking {
        // Finding 3: NEW over a live request would mint and self-claim a second identity.
        val node = ScriptedNode()
        val vm = vm(node)
        vm.asked()
        vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }

        vm.chooseIdentityPath(IdentityPath.NEW)
        assertEquals(IdentityPath.EXISTING, vm.state.value.identityPath, "refused while requested")
        assertTrue(vm.state.value.addDevice.pathLocked)

        vm.askCancelAddDevice() // one step, no sheet
        val s = vm.state.value.addDevice
        assertEquals(AddDevicePhase.IDLE, s.phase)
        assertNull(s.matchCode)
        assertFalse(s.pathLocked)
        val polls = node.calls.count { it == "status" }
        kotlinx.coroutines.delay(60)
        assertEquals(polls, node.calls.count { it == "status" }, "cancelling stops the poll")

        vm.chooseIdentityPath(IdentityPath.NEW)
        assertEquals(IdentityPath.NEW, vm.state.value.identityPath, "allowed once cancelled")
    }

    @Test
    fun aRefusedCancelKeepsTheRequestLive() = runBlocking {
        val node = ScriptedNode().apply { cancelAnswer = { throw refusal(500, "add_device.unexpected") } }
        val vm = vm(node)
        vm.asked()
        vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        vm.askCancelAddDevice() // one step, no sheet
        val s = vm.until("refused") { it.addDevice.cancelError != null && !it.addDevice.cancelling }
        assertEquals(AddDevicePhase.REQUESTED, s.addDevice.phase)
        assertTrue(s.addDevice.pathLocked)
    }

    @Test
    fun unreachableIsResentUntilTheOtherDeviceAnswers() = runBlocking {
        var tries = 0
        val node = ScriptedNode().apply {
            startAnswer = {
                tries++
                if (tries <= 3) throw refusal(502, "add_device.unreachable")
                progress("requested", code = "246810")
            }
        }
        val vm = vm(node)
        vm.asked()
        vm.until("retrying") { it.addDevice.phase == AddDevicePhase.RETRYING }
        assertTrue(vm.state.value.addDevice.cancellable, "Cancel is available while it keeps trying")
        assertTrue(vm.state.value.addDevice.pathLocked)
        val s = vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        assertEquals("246810", s.addDevice.matchCode)
        assertEquals(4, tries)
        assertNull(s.addDevice.refusalReasonId)
    }

    @Test
    fun unreachableStopsAtItsBoundAndOffersAManualRetry() = runBlocking {
        val node = ScriptedNode().apply { startAnswer = { throw refusal(502, "add_device.unreachable") } }
        val vm = vm(node) // retry every 5 ms for 40 ms
        vm.asked()
        val s = vm.until("refused") { it.addDevice.phase == AddDevicePhase.REFUSED }
        assertEquals("add_device.unreachable", s.addDevice.refusalReasonId)
        val tries = node.calls.count { it == "start" }
        assertTrue(tries in 2..10, "bounded: $tries sends over a 40 ms window at 5 ms")
        kotlinx.coroutines.delay(60)
        assertEquals(tries, node.calls.count { it == "start" }, "nothing more after the bound")

        vm.sendAddDeviceRequest() // the manual Retry
        vm.until("retrying again") { it.addDevice.phase == AddDevicePhase.RETRYING }
        Unit
    }

    @Test
    fun cancellingWhileRetryingStopsWithoutAskingTheNode() = runBlocking {
        val node = ScriptedNode().apply { startAnswer = { throw refusal(502, "add_device.unreachable") } }
        val vm = track(
            SetupViewModel(
                FakeCIRISApiClientForBilling(), addDeviceApiOverride = node, addDevicePollMs = 5,
                addDeviceRetryMs = 5, addDeviceRetryWindowMs = 60_000,
            ),
        )
        vm.asked()
        vm.until("retrying") { it.addDevice.phase == AddDevicePhase.RETRYING }
        vm.askCancelAddDevice()
        val s = vm.state.value.addDevice
        assertEquals(AddDeviceCancelOutcome.STOPPED_RETRYING, s.cancelOutcome)
        assertEquals(AddDevicePhase.IDLE, s.phase)
        assertFalse("cancel" in node.calls, "no request reached the other device, so there is nothing to withdraw")
        val tries = node.calls.count { it == "start" }
        kotlinx.coroutines.delay(60)
        assertEquals(tries, node.calls.count { it == "start" }, "the re-send loop stops")
    }

    private fun routePending(retryAfter: Int?) = NodeRefusal(
        "add_device.owner_route_pending", "english for add_device.owner_route_pending", 503, retryAfterSeconds = retryAfter,
    )

    @Test
    fun ownerRoutePendingIsResentAfterTheNodesRetryAfterNotTheCadence() = runBlocking {
        val sentAt = mutableListOf<kotlin.time.TimeMark>()
        val node = ScriptedNode().apply {
            startAnswer = {
                sentAt += kotlin.time.TimeSource.Monotonic.markNow()
                if (sentAt.size == 1) throw routePending(1)
                progress("requested", code = "135790")
            }
        }
        val vm = track(
            SetupViewModel(
                FakeCIRISApiClientForBilling(), addDeviceApiOverride = node, addDevicePollMs = 5,
                addDeviceRetryMs = 5, addDeviceRetryWindowMs = 60_000,
            ),
        )
        vm.asked()
        val r = vm.until("retrying") { it.addDevice.phase == AddDevicePhase.RETRYING }
        assertEquals("add_device.owner_route_pending", r.addDevice.refusalReasonId, "the retrying line is the node's id, which names the unannounced case")
        assertTrue(r.addDevice.cancellable)
        val s = vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        assertEquals("135790", s.addDevice.matchCode)
        assertEquals(2, sentAt.size)
        val gap = sentAt[0].elapsedNow() - sentAt[1].elapsedNow()
        assertTrue(gap.inWholeMilliseconds >= 900, "waited the node's Retry-After (1 s), not the 5 ms cadence: $gap")
    }

    @Test
    fun aRetryAfterBeyondTheCapIsBounded() = runBlocking {
        var tries = 0
        val node = ScriptedNode().apply {
            startAnswer = {
                tries++
                if (tries == 1) throw routePending(3_600)
                progress("requested", code = "135790")
            }
        }
        val vm = track(
            SetupViewModel(
                FakeCIRISApiClientForBilling(), addDeviceApiOverride = node, addDevicePollMs = 5,
                addDeviceRetryMs = 5, addDeviceRetryWindowMs = 60_000, addDeviceRetryAfterCapMs = 20,
            ),
        )
        vm.asked()
        vm.until("requested despite an hour's Retry-After") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        assertEquals(2, tries)
    }

    @Test
    fun ownerRoutePendingStopsAtTheRetryWindowWithItsId() = runBlocking {
        val node = ScriptedNode().apply { startAnswer = { throw routePending(null) } }
        val vm = vm(node) // every 5 ms for 40 ms
        vm.asked()
        val s = vm.until("refused") { it.addDevice.phase == AddDevicePhase.REFUSED }
        assertEquals("add_device.owner_route_pending", s.addDevice.refusalReasonId)
        assertEquals(503, s.addDevice.refusalStatus)
    }

    @Test
    fun anIdleNodeLeavesTheFirstQuestionOpen() = runBlocking {
        val node = ScriptedNode().apply { statusFallback = { progress("idle") } }
        val vm = vm(node)
        vm.probeAddDevice()
        val s = vm.until("available") { it.addDevice.availability == AddDeviceAvailability.AVAILABLE }
        assertNull(s.identityPath)
        assertEquals(AddDevicePhase.IDLE, s.addDevice.phase)
    }

    @Test
    fun a404WithNoReasonIdOnTheProbeIsAReadThatFailedAndBothPathsStayOffered() = runBlocking {
        // csd-case: CSD-093 join=failed
        val node = ScriptedNode().apply { statusFallback = { throw refusal(404, null) } }
        val vm = vm(node)

        vm.probeAddDevice()

        vm.chooseIdentityPath(IdentityPath.EXISTING)
        val s = vm.until("existing") { it.identityPath == IdentityPath.EXISTING }
        assertEquals(AddDeviceAvailability.UNKNOWN, s.addDevice.availability, "nothing is concluded about this device")
        vm.chooseIdentityPath(IdentityPath.NEW)
        assertEquals(IdentityPath.NEW, vm.state.value.identityPath)
    }

    @Test
    fun a404WithNoReasonIdOnTheRequestIsARefusedSendWithNoId() = runBlocking {
        val node = ScriptedNode().apply { startAnswer = { throw refusal(404, null) } }
        val vm = vm(node)
        vm.asked()
        val s = vm.until("refused") { it.addDevice.phase == AddDevicePhase.REFUSED }
        assertEquals(AddDeviceAvailability.UNKNOWN, s.addDevice.availability, "it says nothing about this device")
        assertNull(s.addDevice.refusalReasonId)
        assertEquals(404, s.addDevice.refusalStatus)
    }

    // ── 0.6: the live join, the words, the seat and the session ─────────────

    private val words = listOf("amber", "otter", "lantern")

    private suspend fun SetupViewModel.finish(): SetupFormState {
        claimLocalNodeOwnership(claimPinProvider = { null })
        return until("settled") { it.ownershipClaim.claimed && !it.ownershipClaim.inProgress }
    }

    @Test
    fun theDigitsAndTheWordsAreShownTogetherAndTheDeviceClassGoesWithTheRequest(): Unit = runBlocking {
        // csd-case: CSD-093 join.phase=waiting
        val node = ScriptedNode().apply { startAnswer = { progress("requested", code = "482913", words = words, pickup = "pickup-held-in-memory") } }
        val vm = vm(node)
        vm.asked()
        val s = vm.until("shown") { it.addDevice.matchWords == words }
        assertEquals("482913", s.addDevice.matchCode)
        assertEquals(AddDevicePhase.REQUESTED, s.addDevice.phase)
        assertNotNull(node.lastClass)
    }

    @Test
    fun theOtherDevicesConfirmIsSeatingNotYetJoinedAndCancelStopsBeingOffered() = runBlocking {
        // csd-case: CSD-093 join.phase=approved
        val node = ScriptedNode()
        node.statusAnswers += { progress("requested", code = "482913") }
        node.statusFallback = { progress("approved", code = "482913", owner = "eric-moore-v1") }
        val vm = vm(node)
        vm.asked()
        val live = vm.until("waiting") { it.addDevice.serverState == "waiting_for_owner" }
        assertTrue(live.addDevice.cancellable)
        val s = vm.until("seating") { it.addDevice.serverState == "seating" }
        assertEquals(AddDevicePhase.REQUESTED, s.addDevice.phase, "seating is still a live request: nothing is joined yet")
        assertEquals("eric-moore-v1", s.addDevice.ownerKeyId, "the person is named from the answer, never asked for")
        assertFalse(s.addDevice.cancellable, "once the other device confirmed, cancel would stop only this side")
    }

    @Test
    fun seatedWithAWaitingSessionCollectsItOnceWithThePickupAndHandsItToTheApp() = runBlocking {
        // csd-case: CSD-093 join.phase=joined
        // csd-case: CSD-093 join.node=bound
        // csd-case: CSD-093 collect_session=done
        val saved = CIRISApiClient.LOCAL_NODE_URL
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:1")
        try {
            val api = CIRISApiClient("http://127.0.0.1:1", null)
            val node = ScriptedNode().apply {
                startAnswer = { progress("requested", code = "482913", pickup = "pickup-held-in-memory") }
                statusFallback = { progress("applied", owner = "eric-moore-v1", session = "waiting", nodeOwner = "bound") }
            }
            val vm = track(SetupViewModel(api, hasAgent = false, addDeviceApiOverride = node, addDevicePollMs = 5))
            vm.setAnnounceOwnership(false)
            vm.asked()
            vm.until("seated") { it.addDevice.phase == AddDevicePhase.APPLIED }

            val s = vm.finish()

            assertEquals(1, node.calls.count { it == "claimed-session" }, "the one collect is made once")
            assertEquals("pickup-held-in-memory", node.lastPickup)
            assertEquals("SYSTEM_ADMIN", s.ownershipClaim.role)
            assertNull(s.ownershipClaim.error)
            assertEquals(ClaimedSessionState.Collected("SYSTEM_ADMIN"), vm.claimedSession.value)
            assertEquals("tok-owner", api.getAccessToken())
            assertEquals("tok-owner", vm.takeCollectedSession()?.accessToken)
            assertNull(vm.takeCollectedSession(), "taken once: a credential is not left lying in the model")
        } finally {
            CIRISApiClient.setLocalNodeUrl(saved)
        }
    }

    @Test
    fun aSeatWithNoSessionToCollectSaysSoAndNeverTellsThePersonToSetUpAgain() = runBlocking {
        // csd-case: CSD-093 join.phase=joined
        // csd-case: CSD-093 join.node=owned_by_another
        for (session in listOf("unavailable", "collected", null)) {
            val node = ScriptedNode().apply {
                startAnswer = { progress("requested", code = "482913", pickup = "pickup-held-in-memory") }
                statusFallback = { progress("applied", owner = "eric-moore-v1", session = session, nodeOwner = "owned_by_another") }
            }
            val vm = vm(node)
            vm.asked()
            vm.until("seated") { it.addDevice.phase == AddDevicePhase.APPLIED }

            val s = vm.finish()

            assertFalse("claimed-session" in node.calls, "nothing is collected when the node does not say waiting ($session)")
            assertNotNull(s.ownershipClaim.errorReasonId)
            assertFalse(s.ownershipClaim.errorRecoverable)
            assertNull(vm.takeCollectedSession())
        }
    }

    @Test
    fun aRefusedCollectLeavesTheDeviceSeatedAndNamesTheId() = runBlocking {
        // csd-case: CSD-093 collect_session=refused
        val node = ScriptedNode().apply {
            startAnswer = { progress("requested", code = "482913", pickup = "pickup-held-in-memory") }
            statusFallback = { progress("applied", owner = "eric-moore-v1", session = "waiting", nodeOwner = "bound") }
            sessionAnswer = { throw refusal(404, "auth.claim.no_pending_session") }
        }
        val vm = vm(node)
        vm.asked()
        vm.until("seated") { it.addDevice.phase == AddDevicePhase.APPLIED }

        val s = vm.finish()

        assertEquals(AddDevicePhase.APPLIED, s.addDevice.phase)
        assertTrue(vm.claimedSession.value is ClaimedSessionState.Refused)
        assertNull(vm.takeCollectedSession())
    }

    @Test
    fun theLiveJoinHoldsTheLastStepUntilItIsSeated() = runBlocking {
        // csd-case: CSD-093 join.phase=waiting
        val node = ScriptedNode()
        val vm = vm(node)
        vm.asked()
        vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }

        vm.claimLocalNodeOwnership(claimPinProvider = { null })

        val s = vm.until("waiting") { it.ownershipClaim.awaitingApproval }
        assertFalse(s.ownershipClaim.claimed)
        assertNull(s.ownershipClaim.error, "waiting is not an error")
        assertFalse("claimed-session" in node.calls)
    }

    @Test
    fun theAddDevicePathAsksForNoLocalAccount() = runBlocking {
        val vm = vm(ScriptedNode(), hasAgent = true)
        vm.asked()
        val s = vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        assertTrue(s.canProceedFromCurrentStep(), "the join writes the account on this device: none is asked")
        assertNull(s.getStepValidationError())
    }

    @Test
    fun aDenyEndsTheRequestAndOffersANewOne() = runBlocking {
        // csd-case: CSD-093 join.phase=denied
        val node = ScriptedNode()
        node.statusAnswers += { progress("denied") }
        val vm = vm(node)
        vm.asked()
        val s = vm.until("denied") { it.addDevice.phase == AddDevicePhase.DENIED }
        assertTrue(s.addDevice.phase.needsNewRequest)
    }

    @Test
    fun cancellingStopsOnlyThisDevicesSideAndSaysSo() = runBlocking {
        // csd-case: CSD-093 cancel_join=done
        val node = ScriptedNode()
        val vm = vm(node)
        vm.asked()
        vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }

        val s = vm.cancelled()

        assertEquals(AddDeviceCancelOutcome.WITHDRAWN, s.addDevice.cancelOutcome)
        assertEquals(AddDevicePhase.IDLE, s.addDevice.phase)
        assertEquals(1, node.calls.count { it == "cancel" })
        assertFalse(s.addDevice.pathLocked)
        vm.chooseIdentityPath(IdentityPath.NEW)
        assertEquals(IdentityPath.NEW, vm.state.value.identityPath)
    }

    @Test
    fun aCancelAfterTheSeatSaysThereIsNothingToCancel() = runBlocking {
        val node = ScriptedNode().apply { cancelAnswer = { throw refusal(409, "add_device.already_owned") } }
        val vm = vm(node)
        vm.asked()
        vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }

        val s = vm.cancelled()

        assertEquals(AddDeviceCancelOutcome.ALREADY_APPLIED, s.addDevice.cancelOutcome)
        assertEquals(AddDevicePhase.APPLIED, s.addDevice.phase)
    }

    @Test
    fun aBareNotFoundOnCancelIsNotAnsweredAndKeepsTheRequestLive() = runBlocking {
        // csd-case: CSD-093 cancel_join=refused
        val node = ScriptedNode().apply { cancelAnswer = { throw refusal(404, null) } }
        val vm = vm(node)
        vm.asked()
        vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        vm.askCancelAddDevice() // one step, no sheet
        val s = vm.until("not done") { !it.addDevice.cancelling && it.addDevice.cancelError != null }
        assertEquals(AddDevicePhase.REQUESTED, s.addDevice.phase)
    }

    // ── Restart-resume ───────────────────────────────────────────────────────

    @Test
    fun aRestartWhileTheOtherDeviceIsSeatingResumesTheAddDevicePath() = runBlocking {
        val node = ScriptedNode().apply { statusFallback = { progress("approved", code = "482913", owner = "eric-moore-v1") } }
        val vm = vm(node)

        vm.probeAddDevice()

        val s = vm.until("resumed") { it.addDevice.serverState == "seating" }
        assertEquals(IdentityPath.EXISTING, s.identityPath, "resume the add-device path, do not start over")
        assertEquals("eric-moore-v1", s.addDevice.ownerKeyId)
        assertEquals(AddDeviceAvailability.AVAILABLE, s.addDevice.availability)
    }

    @Test
    fun aRestartWhileWaitingResumesAndKeepsPolling() = runBlocking {
        val node = ScriptedNode()
        node.statusAnswers += { progress("requested", code = "482913") }
        node.statusAnswers += { progress("requested", code = "482913") }
        node.statusFallback = { progress("applied", owner = "eric-moore-v1", session = "unavailable") }
        val vm = vm(node)

        vm.probeAddDevice()

        val s = vm.until("seated after resume") { it.addDevice.phase == AddDevicePhase.APPLIED }
        assertEquals(IdentityPath.EXISTING, s.identityPath)
    }
}
