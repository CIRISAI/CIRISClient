package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.auth.OwnerLinkAnswer
import ai.ciris.mobile.shared.auth.OwnerLinkRefusal
import ai.ciris.mobile.shared.models.HeldHandoff
import ai.ciris.mobile.shared.models.OAuthHandoffPoll
import ai.ciris.mobile.shared.models.OwnerSigninOffer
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
 * **The sign-in chosen at setup reaches the owner** (CIRISClient#436, CIRISServer#992): right after the owner
 * session (the add-device session, or the claim's), the held web sign-in or the native ID token is linked with
 * `POST /v1/auth/oauth/link`, or a local account's password is set. Gated on `signin-state` `owner_signin`; an
 * older node (no such key) sees no line and setup ends as before. Proven against the recording fake only.
 */
class SignInLinkTest {

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    private val made = mutableListOf<SetupViewModel>()
    @AfterTest fun tearDown() {
        made.forEach { it.resetState() }
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private var clock = 1_000_000L

    private val held = HeldHandoff(
        hold = "hold-value-1", provider = "google", externalId = "sub-123", email = "ada@example.com",
        name = "Ada Lovelace", idToken = "google-id-token", expiresIn = 1800,
    )

    private val offered = OwnerSigninOffer(remember = true, link = true, ownerPassword = true)

    private fun rig(
        offer: OwnerSigninOffer? = offered,
        native: Boolean = false,
        node: RecordingSetupNode = RecordingSetupNode(),
        join: RecordingAddDevice = RecordingAddDevice(),
        hasAgent: Boolean = false,
    ): Pair<SetupViewModel, RecordingSetupNode> {
        node.signin = { SigninState(claimed = false, providers = listOf("google"), webHold = listOf("google"), ownerSignin = offer) }
        val vm = SetupViewModel(
            FakeCIRISApiClientForBilling(),
            hasAgent = hasAgent,
            nodeOverride = node,
            addDeviceApiOverride = join,
            setupOptionsOverride = RecordingOptions(null),
            deviceStore = { _, _ -> },
            signInAlwaysRequired = true,
            nativeProviderSignIn = native,
            signInProviders = signInProvidersOn(SignInPlatform.DESKTOP_OTHER),
            addDevicePollMs = 1,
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
                throw AssertionError("never reached: $what (state: ${state.value.apply})", e)
            }
        }

    private suspend fun SetupViewModel.signInHeld(node: RecordingSetupNode) {
        node.handoffs = mutableListOf(OAuthHandoffPoll.Pending, OAuthHandoffPoll.Held(held))
        loadSigninState()
        until("signin-state read") { it.reads.signinRead == ReadStatus.OK }
        startHeldSignIn { true }
        until("held") { it.changes.signIn is SignInChoice.Provider }
    }

    private suspend fun SetupViewModel.applyNow(): ApplyState {
        while (!state.value.isReview) assertTrue(next(), "Next did not move from ${state.value.step}: ${state.value.missing}")
        assertTrue(apply(claimPin = { "PIN-1234" }))
        return until("apply settled") { it.apply.phase != ApplyPhase.RUNNING && it.apply.phase != ApplyPhase.NOT_STARTED }.apply
    }

    /** Signed in with Google (held), then "Already use CIRIS on another device?": the join path. */
    private suspend fun joinWithHeldSignIn(offer: OwnerSigninOffer? = offered, node: RecordingSetupNode = RecordingSetupNode()): Pair<ApplyState, RecordingSetupNode> {
        val (vm, n) = rig(offer = offer, node = node)
        vm.signInHeld(n)
        vm.chooseIdentityPath(IdentityPath.EXISTING)
        vm.setAddDeviceContact("CIRIS-V3-OTHER")
        return vm.applyNow() to n
    }

    private suspend fun claimWithHeldSignIn(node: RecordingSetupNode = RecordingSetupNode()): Pair<ApplyState, RecordingSetupNode> {
        val (vm, n) = rig(node = node)
        vm.signInHeld(n)
        vm.setAge(AgeAnswer.ADULT)
        return vm.applyNow() to n
    }

    // csd-case: CSD-147 link=done:linked @CSD-083(mode=node)
    // csd-case: CSD-147 link_result=done @CSD-083(mode=node)
    @Test
    fun theJoinLinksTheHeldSignInWithTheAddDeviceSessionWhileTheHoldLives() = runBlocking {
        val (a, node) = joinWithHeldSignIn()
        assertEquals(listOf(ApplyItem.JOIN, ApplyItem.OWNER_SESSION, ApplyItem.SIGN_IN_LINK), a.items.take(3))
        assertEquals(ItemOutcome.Done(SetupApplyRunner.LINK_LINKED), a.outcome(ApplyItem.SIGN_IN_LINK))
        assertEquals(listOf("tok-joined", "google", "hold-value-1", null), node.linked.single(), "the hold, with the owner session as Bearer")
        assertFalse(node.calls.any { it.startsWith("redeem") }, "a join never redeems the hold: it is the link's to present")
        assertEquals(ApplyPhase.FINISHED, a.phase)
    }

    @Test
    fun aClaimThatRedeemedTheHoldLinksWithTheIdTokenNotTheSpentHold() = runBlocking {
        val (a, node) = claimWithHeldSignIn()
        assertTrue(node.calls.indexOf("redeem:google") < node.calls.indexOf("link:google:id_token"), node.calls.toString())
        assertEquals(listOf("tok-held", "google", null, "google-id-token"), node.linked.single())
        assertEquals(ItemOutcome.Done(SetupApplyRunner.LINK_LINKED), a.outcome(ApplyItem.SIGN_IN_LINK))
    }

    @Test
    fun aHoldTheNodeNoLongerHasFallsBackToTheIdToken() = runBlocking {
        val node = RecordingSetupNode()
        node.linkAnswers = mutableListOf(
            OwnerLinkAnswer.Refused(OwnerLinkRefusal.HOLD_EXPIRED, 410),
            OwnerLinkAnswer.Linked("wa-root", "google"),
        )
        val (a, _) = joinWithHeldSignIn(node = node)
        assertEquals(listOf("link:google:hold", "link:google:id_token"), node.calls.filter { it.startsWith("link") })
        assertEquals(ItemOutcome.Done(SetupApplyRunner.LINK_LINKED), a.outcome(ApplyItem.SIGN_IN_LINK))
    }

    // csd-case: CSD-147 link=refused @CSD-083(mode=node)
    // csd-case: CSD-147 link_result=refused @CSD-083(mode=node)
    @Test
    fun everyRefusalIsKeptByItsIdWithNoTryAgain() = runBlocking {
        val ids = listOf(
            OwnerLinkRefusal.LINK_TAKEN, OwnerLinkRefusal.HOLD_WRONG_PROVIDER, OwnerLinkRefusal.NATIVE_TOKEN_INVALID,
            OwnerLinkRefusal.NOT_OWNER, OwnerLinkRefusal.INVALID_SESSION, OwnerLinkRefusal.MISSING_BEARER,
            OwnerLinkRefusal.LOOPBACK_ONLY, OwnerLinkRefusal.OWNER_PENDING_ID, OwnerLinkRefusal.LINK_OWNER_HAS_ONE, OwnerLinkRefusal.LINK_NOT_OWNER, OwnerLinkRefusal.LINK_MISSING_PROOF, OwnerLinkRefusal.LINK_BAD_REQUEST, OwnerLinkRefusal.LINK_STORE_UNAVAILABLE,
        )
        for (id in ids) {
            val node = RecordingSetupNode()
            node.linkAnswers = mutableListOf(OwnerLinkAnswer.Refused(id, 409))
            val (a, _) = joinWithHeldSignIn(node = node)
            val o = assertIs<ItemOutcome.Refused>(a.outcome(ApplyItem.SIGN_IN_LINK), id)
            assertEquals(id, o.reasonId)
            assertFalse(o.retryable, "$id: another try with the same credential cannot change it")
            assertTrue(OwnerLinkRefusal.key(id)?.startsWith("mobile.signin_link_") == true, "$id has a line of its own")
            assertEquals(ApplyPhase.FINISHED, a.phase, "$id: a refused link does not stop setup; the session stands")
            assertEquals("tok-joined", a.session?.accessToken)
        }
        assertNull(OwnerLinkRefusal.key("auth.something.else"), "an id with no line is never drawn raw")
    }

    // csd-case: CSD-147 link=failed @CSD-083(mode=node)
    // csd-case: CSD-147 link_result=failed @CSD-083(mode=node)
    @Test
    fun noAnswerMayBeTriedAgain() = runBlocking {
        val node = RecordingSetupNode()
        node.linkAnswers = mutableListOf(OwnerLinkAnswer.Unanswered)
        val (a, _) = joinWithHeldSignIn(node = node)
        val o = assertIs<ItemOutcome.Failed>(a.outcome(ApplyItem.SIGN_IN_LINK))
        assertTrue(o.retryable)
    }

    // csd-case: CSD-147 link=done:not_served @CSD-083(mode=node)
    @Test
    fun anOlderNodeWithoutOwnerSigninSeesNoLineAndSetupEndsAsBefore() = runBlocking {
        val (a, node) = joinWithHeldSignIn(offer = null)
        assertFalse(ApplyItem.SIGN_IN_LINK in a.items, "no owner_signin: the line goes")
        assertFalse(node.calls.any { it.startsWith("link") }, "the route is never asked: ${node.calls}")
        assertEquals(ApplyPhase.FINISHED, a.phase)
        assertTrue(a.items.all { a.outcome(it) is ItemOutcome.Done }, "every line done: the app opens by itself, as before")

        // A node that says false for this caller is the same; a 404 behind a yes is the defence.
        val (b, n2) = joinWithHeldSignIn(offer = OwnerSigninOffer(link = false))
        assertFalse(ApplyItem.SIGN_IN_LINK in b.items)
        assertFalse(n2.calls.any { it.startsWith("link") })
        val n3 = RecordingSetupNode().also { it.linkAnswers = mutableListOf(OwnerLinkAnswer.NotServed) }
        val (c, _) = joinWithHeldSignIn(node = n3)
        assertFalse(ApplyItem.SIGN_IN_LINK in c.items, "a 404 takes the line away too")
        assertEquals(ApplyPhase.FINISHED, c.phase)
    }

    @Test
    fun aLocalAccountOnTheJoinPathSetsTheOwnersPassword() = runBlocking {
        val (vm, node) = rig()
        vm.edit { it.copy(signIn = SignInChoice.Local("ada", "correct-horse", "correct-horse")) }
        vm.chooseIdentityPath(IdentityPath.EXISTING)
        vm.setAddDeviceContact("CIRIS-V3-OTHER")
        val a = vm.applyNow()
        assertEquals(listOf("tok-joined", "correct-horse", "ada"), node.lastOwnerPassword)
        assertEquals(ItemOutcome.Done(SetupApplyRunner.LINK_PASSWORD_SET), a.outcome(ApplyItem.SIGN_IN_LINK))

        for (id in listOf(OwnerLinkRefusal.PASSWORD_TOO_SHORT, OwnerLinkRefusal.USERNAME_TAKEN)) {
            val (v2, n2) = rig()
            n2.passwordAnswer = { OwnerLinkAnswer.Refused(id, 400) }
            v2.edit { it.copy(signIn = SignInChoice.Local("ada", "correct-horse", "correct-horse")) }
            v2.chooseIdentityPath(IdentityPath.EXISTING)
            v2.setAddDeviceContact("CIRIS-V3-OTHER")
            assertEquals(id, assertIs<ItemOutcome.Refused>(v2.applyNow().outcome(ApplyItem.SIGN_IN_LINK)).reasonId)
        }
    }

    @Test
    fun aNewIdsLocalAccountNeedsNoLinkTheClaimCarriesThePassword() {
        val c = SetupChanges(signIn = SignInChoice.Local("ada", "correct-horse", "correct-horse"))
        assertNull(signInToLink(c))
        assertFalse(ApplyItem.SIGN_IN_LINK in applyItems(SetupBuild(hasAgent = false, signInAlwaysRequired = true, nativeProviderSignIn = false), c, null))
        assertTrue(ApplyItem.SIGN_IN_LINK in applyItems(SetupBuild(hasAgent = false, signInAlwaysRequired = true, nativeProviderSignIn = false), c.copy(path = IdentityPath.EXISTING), null))
    }

    // csd-case: CSD-147 link=done:linked @CSD-083(mode=agent)
    // csd-case: CSD-147 link_result=done @CSD-083(mode=agent)
    @Test
    fun onAnAgentBuildTheLinkRunsBeforeTheAssistantsSetup() = runBlocking {
        val (vm, node) = rig(native = true, hasAgent = true)
        vm.holdProviderSignIn("google", "native-id-token", "sub-1", "ada@example.com", "Ada")
        vm.setAge(AgeAnswer.ADULT)
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }
        val a = vm.applyNow()
        assertEquals(ItemOutcome.Done(SetupApplyRunner.LINK_LINKED), a.outcome(ApplyItem.SIGN_IN_LINK))
        assertTrue(node.calls.indexOf("link:google:id_token") < node.calls.indexOf("complete"), node.calls.toString())
    }

    @Test
    fun aNativeIdTokenIsLinkedAfterTheClaimsSession() = runBlocking {
        val (vm, node) = rig(native = true)
        node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", identityKeyId = "k-1", role = "SYSTEM_ADMIN", accessToken = "tok-owner") }
        vm.holdProviderSignIn("google", "native-id-token", "sub-1", "ada@example.com", "Ada")
        vm.setAge(AgeAnswer.ADULT)
        val a = vm.applyNow()
        assertEquals(listOf("tok-owner", "google", null, "native-id-token"), node.linked.single())
        assertEquals(ItemOutcome.Done(SetupApplyRunner.LINK_LINKED), a.outcome(ApplyItem.SIGN_IN_LINK))
    }
}
