package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.HeldHandoff
import ai.ciris.mobile.shared.models.OAuthHandoffPoll
import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.models.federation.ClaimRemoteResponse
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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Desktop Google sign-in through the node's HELD web sign-in** (CIRISClient#402, CIRISServer#980): offered only
 * from `signin-state` `web_hold` where there is no native control, kept in the change set with nothing written,
 * presented as `{"hold": …}` at Apply, and each of the node's refusals said in the client's own words.
 */
class HeldSignInTest {

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    private val made = mutableListOf<SetupViewModel>()
    @AfterTest fun tearDown() {
        made.forEach { it.resetState() }
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private var clock = 1_000_000L
    private val opened = mutableListOf<String>()

    private val held = HeldHandoff(
        hold = "hold-value-1", provider = "google", externalId = "sub-123", email = "ada@example.com",
        name = "Ada Lovelace", idToken = "google-id-token", expiresIn = 1800,
    )

    private fun rig(
        node: RecordingSetupNode = RecordingSetupNode(),
        webHold: List<String> = listOf("google"),
        native: Boolean = false,
        providers: Set<String> = signInProvidersOn(SignInPlatform.DESKTOP_OTHER),
    ): Pair<SetupViewModel, RecordingSetupNode> {
        node.signin = { SigninState(claimed = false, providers = listOf("google"), webHold = webHold) }
        val vm = SetupViewModel(
            FakeCIRISApiClientForBilling(),
            hasAgent = true,
            nodeOverride = node,
            addDeviceApiOverride = RecordingAddDevice(),
            setupOptionsOverride = RecordingOptions(null),
            deviceStore = { _, _ -> },
            signInAlwaysRequired = true,
            nativeProviderSignIn = native,
            // The rig is a desktop, whatever runs the test: the held sign-in is a desktop flow, and without this
            // the provider set was the host's (on the iOS simulator Apple only, so a Google hold never started).
            signInProviders = providers,
            itemTimeoutMs = 5_000,
            ownerStandingAskMs = 1, ownerStandingMaxAskMs = 2, ownerStandingWindowMs = 6,
            heldPollMs = 1,
            heldMaxAttempts = 50,
            nowMs = { clock },
            nonceSource = { "nonce-1" },
        ).also { made += it }
        return vm to node
    }

    private suspend fun SetupViewModel.until(what: String, pred: (SetupUiState) -> Boolean): SetupUiState =
        withContext(Dispatchers.Default) {
            try { withTimeout(10_000) { state.first(pred) } } catch (e: Exception) {
                throw AssertionError("never reached: $what (state: ${state.value.held}, ${state.value.apply})", e)
            }
        }

    private suspend fun SetupViewModel.readSignin() {
        loadSigninState()
        until("signin-state read") { it.reads.signinRead == ReadStatus.OK }
    }

    /** Signed in through the browser and held: the hand-off waits twice, then answers held. */
    private suspend fun SetupViewModel.signInHeld(node: RecordingSetupNode) {
        node.handoffs = mutableListOf(OAuthHandoffPoll.Pending, OAuthHandoffPoll.Pending, OAuthHandoffPoll.Held(held))
        readSignin()
        startHeldSignIn { opened += it; true }
        until("held") { it.changes.signIn is SignInChoice.Provider }
    }

    private suspend fun SetupViewModel.applyHeld(): ApplyState {
        setAge(AgeAnswer.ADULT)
        edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }
        while (!state.value.isReview) assertTrue(next(), "Next did not move from ${state.value.step}: ${state.value.missing}")
        assertTrue(apply(claimPin = { "PIN-1234" }))
        return until("apply settled") { it.apply.phase != ApplyPhase.RUNNING && it.apply.phase != ApplyPhase.NOT_STARTED }.apply
    }

    /** A Mac that can't draw Apple's own button offers no Apple: there is none of ours in its place. */
    @Test
    fun aMacThatCannotDrawApplesButtonLeavesAppleOut() = runBlocking {
        val (mac, _) = rig(webHold = listOf("google", "apple"), providers = signInProvidersOn(SignInPlatform.MACOS))
        mac.readSignin()
        assertEquals(listOf("apple", "google"), mac.state.value.webHoldProviders)
        mac.leaveOutApple()
        assertEquals(listOf("google"), mac.state.value.webHoldProviders)
        mac.startHeldSignIn("apple") { opened += it; true }
        assertTrue(opened.isEmpty(), "a sign-in that isn't offered opened the browser")
        val (appleOnly, _) = rig(webHold = listOf("apple"), providers = signInProvidersOn(SignInPlatform.MACOS))
        appleOnly.readSignin(); appleOnly.leaveOutApple()
        assertNull(appleOnly.state.value.webHoldProvider, "the local form then")
    }

    // csd-case: CSD-083 signin_read=ok
    @Test
    fun theHeldSignInIsOfferedFromWebHoldAndNothingElse() = runBlocking {
        val (onDesktop, _) = rig(webHold = listOf("google"))
        onDesktop.readSignin()
        assertEquals("google", onDesktop.state.value.webHoldProvider)

        // `providers` lists google; without `web_hold` nothing is offered (its browser flow would claim the node).
        val (oldNode, n2) = rig(webHold = emptyList())
        oldNode.readSignin()
        assertNull(oldNode.state.value.webHoldProvider)
        oldNode.startHeldSignIn { opened += it; true }
        assertTrue(opened.isEmpty(), "no browser opened where web_hold is empty")
        assertFalse("handoff" in n2.calls)

        // A platform with the native control never offers the browser hold.
        val (phone, _) = rig(native = true)
        phone.readSignin()
        assertNull(phone.state.value.webHoldProvider)

        // A provider this platform may not offer (Google where only Apple is, CIRISClient#389) is not offered
        // either, and asking for it anyway ends in a named refusal: no browser, no hand-off, not silence.
        val (appleOnly, n3) = rig(providers = signInProvidersOn(SignInPlatform.IOS))
        appleOnly.readSignin()
        assertNull(appleOnly.state.value.webHoldProvider)
        appleOnly.startHeldSignIn { opened += it; true }
        assertTrue(opened.isEmpty(), "no browser opened for a provider the platform does not offer")
        assertFalse("handoff" in n3.calls)
        assertEquals(HeldSignInPhase.FAILED, appleOnly.state.value.held.phase)
        assertEquals(SetupViewModel.HELD_NOT_OFFERED, appleOnly.state.value.held.reasonId)
        assertEquals(SetupViewModel.HELD_NOT_OFFERED, oldNode.state.value.held.reasonId)
    }

    // csd-case: CSD-083 hold_flow=done
    @Test
    fun aHeldSignInIsKeptInTheChangeSetAndNothingIsWrittenToTheNode() = runBlocking {
        val (vm, node) = rig()
        vm.signInHeld(node)
        assertEquals(listOf("http://127.0.0.1:4243/v1/auth/oauth/google/login?app_nonce=nonce-1&intent=hold"), opened)
        val p = assertIs<SignInChoice.Provider>(vm.state.value.changes.signIn)
        assertEquals("google", p.provider)
        assertEquals("google-id-token", p.idToken, "the ID token is what pays for hosted AI")
        assertEquals("sub-123", p.subject, "the claim stamps the provider pair")
        assertEquals("ada@example.com", p.email)
        assertEquals("hold-value-1", p.hold?.value)
        assertEquals(clock + 1_800_000, p.hold?.expiresAtMs)
        assertEquals("Ada Lovelace", vm.state.value.changes.name, "the name comes from the provider, editable")
        assertTrue(vm.state.value.hostedAiOffered, "hosted AI is offered after a held Google sign-in")
        assertFalse(p.toString().contains("hold-value-1") || p.toString().contains("google-id-token"), "secrets never printed")
        assertEquals(emptyList(), node.writes, "the held sign-in writes nothing to the node: ${node.calls}")

        // Undo: the choice goes, and still nothing was written.
        vm.clearProviderSignIn()
        assertEquals(SignInChoice.None, vm.state.value.changes.signIn)
        assertEquals(emptyList(), node.writes)
    }

    // csd-case: CSD-147 session=done @CSD-083(mode=agent)
    @Test
    fun applyClaimsWithTheProviderPairThenPresentsTheHold() = runBlocking {
        val (vm, node) = rig()
        vm.signInHeld(node)
        val a = vm.applyHeld()
        assertEquals("google", node.lastClaim["provider"])
        assertEquals("sub-123", node.lastClaim["subject"])
        assertTrue(node.calls.indexOf("redeem:google") > node.calls.indexOf("claim"), "the hold is presented after the claim: ${node.calls}")
        assertEquals("hold-value-1", node.lastHold)
        assertFalse("exchange" in node.calls, "a held sign-in is never exchanged as an ID token")
        assertEquals(ItemOutcome.Done("provider"), a.outcome(ApplyItem.OWNER_SESSION))
        assertEquals("tok-held", a.session?.accessToken)
    }

    // csd-case: CSD-147 session=refused @CSD-083(mode=agent)
    @Test
    fun eachHoldRefusalAtApplyIsKeptByItsIdWithNoTryAgain() = runBlocking {
        for (id in listOf(SetupViewModel.HOLD_EXPIRED, SetupViewModel.HOLD_UNKNOWN, SetupViewModel.HOLD_WRONG_PROVIDER)) {
            val node = RecordingSetupNode()
            // An older node's claim brings no session: the hold is the only way to one.
            node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", identityKeyId = "k-1", role = "SYSTEM_ADMIN", accessToken = null) }
            node.redeem = { _, _ -> throw RecordingSetupNode.refusal(if (id == SetupViewModel.HOLD_WRONG_PROVIDER) 400 else 410, id) }
            val (vm, _) = rig(node)
            vm.signInHeld(node)
            val a = vm.applyHeld()
            val o = assertIs<ItemOutcome.Refused>(a.outcome(ApplyItem.OWNER_SESSION), id)
            assertEquals(id, o.reasonId)
            assertFalse(o.retryable, "$id: the same hold cannot be redeemed again")
        }
    }

    @Test
    fun aRefusedHoldLeavesTheClaimsOwnSessionStanding() = runBlocking {
        val node = RecordingSetupNode()
        node.redeem = { _, _ -> throw RecordingSetupNode.refusal(410, SetupViewModel.HOLD_UNKNOWN) }
        val (vm, _) = rig(node)
        vm.signInHeld(node)
        val a = vm.applyHeld()
        assertEquals(ItemOutcome.Done("claim"), a.outcome(ApplyItem.OWNER_SESSION))
        assertEquals("tok-owner", a.session?.accessToken)
    }

    // csd-case: CSD-083 hold_flow=refused
    @Test
    fun aRefusalOnTheHandOffIsSaidOnStepOneAndNothingIsHeld() = runBlocking {
        val (vm, node) = rig()
        node.handoffs = mutableListOf(OAuthHandoffPoll.Pending, OAuthHandoffPoll.Failed(SetupViewModel.HOLD_INTENT_INVALID, "failed"))
        vm.readSignin()
        vm.startHeldSignIn { opened += it; true }
        val s = vm.until("failed") { it.held.phase == HeldSignInPhase.FAILED }
        assertEquals(SetupViewModel.HOLD_INTENT_INVALID, s.held.reasonId)
        assertEquals(SignInChoice.None, s.changes.signIn)
        assertEquals(emptyList(), node.writes)
    }

    // csd-case: CSD-083 hold_flow=failed
    @Test
    fun aBrowserThatNeverAnswersEndsAsTimedOutAndNothingIsHeld() = runBlocking {
        val (vm, node) = rig()
        node.handoffs = mutableListOf(OAuthHandoffPoll.Pending)
        vm.readSignin()
        vm.startHeldSignIn { opened += it; true }
        val s = vm.until("timed out") { it.held.phase == HeldSignInPhase.FAILED }
        assertEquals(SetupViewModel.HELD_TIMED_OUT, s.held.reasonId)
        assertEquals(SignInChoice.None, s.changes.signIn)
        assertEquals(emptyList(), node.writes)
    }

    @Test
    fun aHoldThatWillLapseBeforeTheClaimSendsThePersonBackToStepOne() = runBlocking {
        val (vm, node) = rig()
        vm.signInHeld(node)
        vm.setAge(AgeAnswer.ADULT)
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }
        while (!vm.state.value.isReview) assertTrue(vm.next())
        clock += 26 * 60_000L // 4 of the 30 minutes left: less than the identity and the claim may take
        assertFalse(vm.apply(claimPin = { "PIN-1234" }), "Apply does not start on a lapsing hold")
        val s = vm.state.value
        assertEquals(WizardStep.YOU, s.step)
        assertEquals(SignInChoice.None, s.changes.signIn)
        assertEquals(SetupViewModel.HOLD_EXPIRED, s.held.reasonId)
        assertEquals(ApplyPhase.NOT_STARTED, s.apply.phase)
        assertEquals(emptyList(), node.writes, "nothing was written: ${node.calls}")
    }

    @Test
    fun theHandOffReadsAHeldAnswerAsHeldNotAsANotYet() {
        val body = """{"held":true,"hold":"h-1","provider":"google","external_id":"sub-1","email":"a@b.c","name":"Ada","id_token":"tok","expires_in":1800,"status":"held"}"""
        val r = assertIs<OAuthHandoffPoll.Held>(OAuthHandoffPoll.classify(200, body))
        assertEquals("h-1", r.held.hold)
        assertEquals("sub-1", r.held.externalId)
        assertEquals(1800, r.held.expiresIn)
    }
}
