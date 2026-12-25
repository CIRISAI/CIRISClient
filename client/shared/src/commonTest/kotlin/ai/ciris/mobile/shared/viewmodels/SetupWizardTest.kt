package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.CapacityAnswer
import ai.ciris.mobile.shared.api.CaptureWrite
import ai.ciris.mobile.shared.approvals.ClaimAnchorResult
import ai.ciris.mobile.shared.models.NodeOwnership
import ai.ciris.mobile.shared.models.NodeOwnershipProbe
import ai.ciris.mobile.shared.models.OwnedNodeClaim
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.SetupOptionsWrite
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.models.federation.ClaimRemoteResponse
import ai.ciris.mobile.shared.models.federation.MintedIdentity
import ai.ciris.mobile.shared.platform.ClaimPinFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **First run, rebuilt** (CIRISClient#384): the change set, the step logic and Apply, against a node that
 * records every call. The add-device request and poll are in [AddDeviceSetupTest].
 */
class SetupWizardTest {

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    private val made = mutableListOf<SetupViewModel>()
    @AfterTest fun tearDown() {
        made.forEach { it.resetState() }
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private val optionsJson = """{"announce":{"default":true},"anonymous":{"available":false,"refusal_token":"onion_tier_unavailable_floor","relays_per_layer":[0,0,0]},"relay":{"can_opt_out":true,"default":{"off":true,"offering":true,"shaped_only":true},"is_fact":false},"shaping":{"classes":[],"default_position":"off","files_max_bytes":{},"link_count":8,"node_class":"home","positions":["off","offering","shaped_only"]}}"""

    private class Rig(val vm: SetupViewModel, val node: RecordingSetupNode, val options: RecordingOptions, val join: RecordingAddDevice, val kept: MutableMap<String, String>)

    private fun rig(
        hasAgent: Boolean = true,
        signInAlwaysRequired: Boolean = false,
        node: RecordingSetupNode = RecordingSetupNode(),
        options: RecordingOptions = RecordingOptions(SetupOptions.fromBody(Json.parseToJsonElement(optionsJson))),
        join: RecordingAddDevice = RecordingAddDevice(),
        itemTimeoutMs: Long = 5_000,
        /** What the wizard talks to instead of [node], for a call that has to suspend. */
        over: SetupNode = node,
    ): Rig {
        val kept = mutableMapOf<String, String>()
        val vm = SetupViewModel(
            FakeCIRISApiClientForBilling(),
            hasAgent = hasAgent,
            nodeOverride = over,
            addDeviceApiOverride = join,
            setupOptionsOverride = options,
            deviceStore = { k, v -> kept[k] = v },
            signInAlwaysRequired = signInAlwaysRequired,
            nativeProviderSignIn = true,
            addDevicePollMs = 5,
            itemTimeoutMs = itemTimeoutMs,
            ownerStandingAskMs = 1,
            ownerStandingMaxAskMs = 2,
            ownerStandingWindowMs = 6,
        ).also { made += it }
        return Rig(vm, node, options, join, kept)
    }

    private suspend fun SetupViewModel.until(what: String, pred: (SetupUiState) -> Boolean): SetupUiState =
        withContext(Dispatchers.Default) {
            try {
                withTimeout(10_000) { state.first(pred) }
            } catch (e: Exception) {
                throw AssertionError("never reached: $what (apply: ${state.value.apply})", e)
            }
        }

    private suspend fun SetupViewModel.settled(): ApplyState =
        until("apply settled") { it.apply.phase != ApplyPhase.RUNNING && it.apply.phase != ApplyPhase.NOT_STARTED }.apply

    /** An adult with a local account who wants no assistant and shares traces, scored. */
    private fun SetupViewModel.answerLocalAdult(traces: Boolean = true, scored: Boolean = true) {
        useLocalSignIn()
        setName("Ada Lovelace")
        setAge(AgeAnswer.ADULT)
        edit { it.copy(signIn = SignInChoice.Local("ada", "correct-horse", "correct-horse"), deviceName = "Mac mini") }
        edit { it.copy(traces = TraceAnswers(share = traces, beScored = scored)) }
        edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }
    }

    /** Walk Next to Review; asserts each Next moved. */
    private fun SetupViewModel.toReview() {
        while (!state.value.isReview) assertTrue(next(), "Next did not move from ${state.value.step}: ${state.value.missing}")
    }

    private suspend fun Rig.applied(pin: String? = "PIN-1234"): ApplyState {
        vm.toReview()
        assertTrue(vm.apply(claimPin = { pin }))
        return vm.settled()
    }

    // ── No write before Apply ──────────────────────────────────────────────────────────────────

    @Test
    fun noEditAndNoNextReachesTheNode() = runBlocking {
        val r = rig()
        val vm = r.vm
        vm.holdProviderSignIn("google", "id-token", "sub-1", "ada@example.com", "Ada")
        vm.setAge(AgeAnswer.ADULT)
        vm.next(); vm.back(); vm.next()
        vm.edit { it.copy(requireSignInEveryTime = true, deviceName = "Pixel", useHardwareOrStoredIdentity = true) }
        vm.next()
        vm.edit { it.copy(visibility = Visibility.NOT_VISIBLE, privacy = it.privacy.copy(shapingPick = "offering", relayOff = true, localCommunity = LocalCommunityIntent.YES)) }
        vm.tapAnonymous()
        vm.next()
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = true, llm = it.agent.llm.copy(mode = LlmMode.HOSTED)), traces = TraceAnswers(true, true)) }
        vm.toggleAdapter("discord", true)
        vm.next()
        vm.edit { it.copy(hardware = HardwareChoices(backend = "pkcs11", secondFactor = true, linkExistingKey = "my-key", importDir = "/media/usb")) }
        vm.goTo(WizardStep.YOU); vm.setName("Ada L."); vm.goTo(WizardStep.REVIEW)
        assertEquals(WizardStep.REVIEW, vm.state.value.step)
        assertEquals(emptyList(), r.node.calls, "no edit, Next, Back or Change called the node")
        assertEquals(emptyList(), r.options.writes)
        assertEquals(emptyList(), r.join.calls)
        assertTrue(r.kept.isEmpty(), "nothing is kept even on this device before Apply")
    }

    @Test
    fun readsAreAllowedAndWriteNothing() = runBlocking {
        val r = rig()
        r.vm.loadSigninState()
        r.vm.loadPrivacyOptions()
        r.vm.until("reads") { it.reads.signinRead == ReadStatus.OK && it.reads.privacyRead == ReadStatus.OK }
        assertEquals(listOf("signin-state"), r.node.calls)
        assertEquals(1, r.options.reads)
        assertEquals(emptyList(), r.node.writes)
        assertEquals(emptyList(), r.options.writes)
    }

    @Test
    fun theOneEarlyActIsAnExplicitCallAndNothingElse() = runBlocking {
        val r = rig()
        r.join.statusAnswer = r.join.startAnswer // the other device's owner hasn't answered yet
        r.vm.chooseIdentityPath(IdentityPath.EXISTING)
        r.vm.setAddDeviceContact("CIRIS-V3-OTHER")
        assertEquals(emptyList(), r.join.calls, "typing the other device's ID sends nothing")
        r.vm.sendAddDeviceRequest()
        r.vm.until("requested") { it.addDevice.phase == AddDevicePhase.REQUESTED }
        assertEquals("start", r.join.calls.first())
    }

    // ── Steps and what each still needs ────────────────────────────────────────────────────────

    @Test
    fun aNodeOnlyBuildHasNoAgentStepAndCountsOnlyWhatIsThere() {
        val node = rig(hasAgent = false).vm.state.value
        assertEquals(listOf(WizardStep.YOU, WizardStep.SECURE, WizardStep.PRIVATE, WizardStep.REVIEW), node.steps)
        assertEquals(1 to 4, node.position to node.count)
        assertTrue(node.tracesOnPrivate)
        val agent = rig(hasAgent = true).vm.state.value
        assertEquals(listOf(WizardStep.YOU, WizardStep.SECURE, WizardStep.PRIVATE, WizardStep.AGENT, WizardStep.REVIEW), agent.steps)
        assertEquals(5, agent.count)
        assertFalse(agent.tracesOnPrivate)
    }

    @Test
    fun aProviderSignInNeedsOnlyTheAgeAndPrefillsTheName() {
        val vm = rig().vm
        assertEquals(listOf(SetupAnswer.SIGN_IN, SetupAnswer.NAME, SetupAnswer.AGE), vm.state.value.missing)
        vm.holdProviderSignIn("apple", "id-token", "001234.abcdef", null, "Ada Lovelace")
        assertEquals("Ada Lovelace", vm.state.value.changes.name, "the provider's display name, never its user id (#361)")
        assertTrue(vm.state.value.namePrefilled)
        assertEquals(listOf(SetupAnswer.AGE), vm.state.value.missing)
        vm.setName("Ada")
        vm.holdProviderSignIn("apple", "id-token-2", "001234.abcdef", null, "Someone Else")
        assertEquals("Ada", vm.state.value.changes.name, "an edited name is never overwritten")
        vm.setAge(AgeAnswer.ADULT)
        assertEquals(emptyList(), vm.state.value.missing)
    }

    @Test
    fun aProviderWithNoDisplayNameLeavesTheNameToThePersonNotTheSubject() {
        val vm = rig().vm
        vm.holdProviderSignIn("google", "t", "109876543210", "ada@example.com", null)
        assertEquals("", vm.state.value.changes.name)
        assertEquals(SetupAnswer.NAME, vm.state.value.missing.first())
    }

    @Test
    fun theLocalFormNeedsEachAnswerInScreenOrder() {
        val vm = rig().vm
        vm.useLocalSignIn()
        assertEquals(
            listOf(SetupAnswer.NAME, SetupAnswer.AGE, SetupAnswer.USERNAME, SetupAnswer.PASSWORD),
            vm.state.value.missing,
        )
        vm.setName("ciris-client")
        vm.edit { it.copy(signIn = SignInChoice.Local("admin", "short", "shorter")) }
        assertEquals(
            listOf(SetupAnswer.NAME_GENERIC, SetupAnswer.AGE, SetupAnswer.USERNAME_RESERVED, SetupAnswer.PASSWORD_SHORT, SetupAnswer.PASSWORD_MISMATCH),
            vm.state.value.missing,
        )
        vm.setName("Ada")
        vm.setAge(AgeAnswer.ADULT)
        vm.edit { it.copy(signIn = SignInChoice.Local("ada", "long-enough", "long-enough")) }
        assertEquals(emptyList(), vm.state.value.missing)
    }

    @Test
    fun nextIsAlwaysPressableAndOnlyMarksWhatIsMissing() {
        val vm = rig().vm
        assertFalse(vm.next())
        assertEquals(WizardStep.YOU, vm.state.value.step)
        assertTrue(vm.state.value.markMissing)
        assertEquals(SetupAnswer.SIGN_IN, vm.state.value.missing.first(), "the screen scrolls to the first")
        vm.holdProviderSignIn("google", "t", "s", null, "Ada")
        vm.setAge(AgeAnswer.ADULT)
        assertTrue(vm.next())
        assertEquals(WizardStep.SECURE, vm.state.value.step)
        assertFalse(vm.state.value.markMissing, "the marks are for the step they were made on")
        assertEquals(2, vm.state.value.position)
    }

    // ── Under 18: first run is refused, before anything is signed or sent (CIRISClient#357) ────────────────────

    // csd-case: CSD-083 ownership_result=adult_required
    @Test
    fun underEighteenIsRefusedOnStepOneAndNothingReachesTheNode() = runBlocking {
        for (hasAgent in listOf(false, true)) {
            val r = rig(hasAgent = hasAgent)
            val vm = r.vm
            // Everything else answered first, so the refusal is the only thing in the way.
            vm.holdProviderSignIn("google", "id-token", "sub-1", "ada@example.com", "Ada")
            vm.setAge(AgeAnswer.UNDER_18)
            assertTrue(vm.state.value.changes.refusedAsMinor)
            assertEquals(listOf(SetupAnswer.ADULT_REQUIRED), vm.state.value.missing, "the refusal, and nothing else asked for")
            // Next stays; no later step opens; Apply does not start; the runner starts nothing either.
            assertFalse(vm.next())
            vm.goTo(WizardStep.REVIEW)
            assertEquals(WizardStep.YOU, vm.state.value.step)
            assertFalse(vm.apply(claimPin = { "PIN-1234" }))
            assertEquals(ApplyPhase.NOT_STARTED, vm.state.value.apply.phase)
            assertEquals(emptyList(), applyItems(vm.state.value.build, vm.state.value.changes, null), "Apply lists no item")
            // Nothing was made, claimed, signed or sent, and nothing kept on this device.
            assertEquals(emptyList(), r.node.calls, "agent build=$hasAgent")
            assertEquals(emptyList(), r.node.writes)
            assertEquals(emptyList(), r.options.writes)
            assertEquals(emptyList(), r.join.calls)
            assertTrue(r.kept.isEmpty())
            assertNull(vm.takeOwnerSession())
        }
    }

    // Re-answering in place (Eric 2026-12-11): under 18 -> the refusal -> the question again -> 18 or older goes
    // on and claims; and answering under 18 again is refused again. Nothing is kept for the refused answer.
    // csd-case: CSD-083 ownership_result=adult_required
    @Test
    fun theQuestionCanBeAnsweredAgainInPlaceAndUnderEighteenIsRefusedEachTime() = runBlocking {
        val r = rig(hasAgent = false)
        val vm = r.vm
        vm.answerLocalAdult()
        vm.setAge(AgeAnswer.UNDER_18)
        assertTrue(vm.state.value.changes.refusedAsMinor)
        assertFalse(vm.next())
        vm.setAge(AgeAnswer.ADULT)
        assertFalse(vm.state.value.changes.refusedAsMinor, "the next answer is simply the answer")
        assertEquals(emptyList(), vm.state.value.missing)
        assertTrue(vm.next(), "18 or older goes on")
        vm.goTo(WizardStep.YOU)
        vm.setAge(AgeAnswer.UNDER_18)
        assertEquals(listOf(SetupAnswer.ADULT_REQUIRED), vm.state.value.missing, "under 18 again is refused again")
        assertFalse(vm.next())
        assertFalse(vm.apply(claimPin = { "PIN-1234" }))
        assertEquals(emptyList(), r.node.calls, "nothing was sent for either under-18 answer")
        assertTrue(r.kept.isEmpty(), "and nothing is kept on this device for it")
        vm.setAge(AgeAnswer.ADULT)
        r.applied()
        assertTrue("claim" in r.node.calls && "age:adult" in r.node.calls, "the adult answer claims: ${r.node.calls}")
        assertFalse(r.node.calls.any { it == "age:minor" }, "no minor row is ever signed")
    }

    // The control for the test above: the same answers with "18 or older" DO reach the node, so an empty call
    // list there is the refusal's doing and not a rig that records nothing.
    // csd-case: CSD-083 ownership_result=adult_required
    @Test
    fun theSameAnswersAsAnAdultDoReachTheNode() = runBlocking {
        val r = rig(hasAgent = false)
        r.vm.answerLocalAdult()
        r.applied()
        assertTrue("mint" in r.node.calls && "claim" in r.node.calls && "age:adult" in r.node.calls, r.node.calls.toString())
    }

    // csd-case: CSD-083 ownership_result=adult_required
    @Test
    fun theRunnerItselfStartsNothingForAPersonUnderEighteen() = runBlocking {
        val node = RecordingSetupNode()
        var state = ApplyState()
        val host = object : ApplyHost {
            override val build = SetupBuild(hasAgent = true, signInAlwaysRequired = false, nativeProviderSignIn = true)
            override val changes = SetupChanges(age = AgeAnswer.UNDER_18, name = "Sam", signIn = SignInChoice.Local("sam", "correct-horse", "correct-horse"))
            override val privacyOptions: SetupOptions? = null
            override val optionsApi: ai.ciris.mobile.shared.api.SetupOptionsApi? = null
            override val addDevice: AddDeviceFlow get() = error("not used")
            override fun apply() = state
            override fun updateApply(f: (ApplyState) -> ApplyState) { state = f(state) }
            override suspend fun keepOnDevice(keyId: String?) { error("nothing is kept") }
            override fun setupRequest(): ai.ciris.mobile.shared.models.CompleteSetupRequest = error("no setup request is built")
        }
        SetupApplyRunner(node, host).start({ "PIN-1234" }, { null })
        assertEquals(ApplyPhase.NOT_STARTED, state.phase)
        assertEquals(emptyList(), node.calls)
    }

    @Test
    fun theAgeQuestionHasTwoAnswersAndOnlyAnAdultIsEverSent() {
        assertEquals(listOf(AgeAnswer.ADULT, AgeAnswer.UNDER_18), AgeAnswer.entries.toList(), "no third answer")
        val vm = rig().vm
        vm.holdProviderSignIn("google", "t", "s", null, "Sam")
        assertEquals(listOf(SetupAnswer.AGE), vm.state.value.missing, "setup does not go on without an answer")
        vm.setAge(AgeAnswer.ADULT)
        assertEquals(emptyList(), vm.state.value.missing)
        assertEquals(Visibility.VISIBLE, vm.state.value.changes.visibility, "visible is on and recommended")
        assertTrue(ApplyItem.AGE in applyItems(vm.state.value.build, vm.state.value.changes, null))
    }

    @Test
    fun hostedAiIsOfferedOnlyWithAProviderSignIn() {
        val vm = rig().vm
        vm.useLocalSignIn()
        assertFalse(vm.state.value.hostedAiOffered)
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = true, llm = it.agent.llm.copy(mode = LlmMode.HOSTED))) }
        assertEquals(null, vm.state.value.changes.agent.llm.mode, "a local login cannot keep hosted AI")
        vm.goTo(WizardStep.AGENT)
        assertEquals(listOf(SetupAnswer.LLM_MODE), vm.state.value.missing)

        vm.holdProviderSignIn("google", null, "s", null, "Ada")
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(mode = LlmMode.HOSTED))) }
        assertEquals(listOf(SetupAnswer.HOSTED_NEEDS_TOKEN), vm.state.value.missing)
        vm.holdProviderSignIn("google", "tok", "s", null, "Ada")
        assertEquals(emptyList(), vm.state.value.missing)
    }

    @Test
    fun theAgentStepNeedsAnAnswerAndAWayToRunIt() {
        val vm = rig().vm
        vm.goTo(WizardStep.AGENT)
        assertEquals(listOf(SetupAnswer.WANTS_ASSISTANT), vm.state.value.missing)
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = true)) }
        assertEquals(listOf(SetupAnswer.LLM_MODE), vm.state.value.missing)
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.withProvider("openai"))) }
        assertEquals(listOf(SetupAnswer.LLM_API_KEY), vm.state.value.missing)
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.withProvider("local"))) }
        assertEquals(emptyList(), vm.state.value.missing, "a local server needs no key")
        assertEquals(LOCAL_OLLAMA_BASE_URL, vm.state.value.changes.agent.llm.baseUrl)
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }
        assertEquals(emptyList(), vm.state.value.missing, "no assistant is a complete answer")
        assertTrue(vm.state.value.changes.agent.runWithoutAi)
    }

    @Test
    fun theHardwareControlsAreOnlyOnReviewAndOnlyWhenTicked() {
        val vm = rig().vm
        vm.holdProviderSignIn("google", "t", "s", null, "Ada")
        vm.setAge(AgeAnswer.ADULT)
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }
        vm.edit { it.copy(hardware = HardwareChoices(backend = "pkcs11")) }
        vm.toReview()
        assertFalse(vm.state.value.hardwareControlsShown)
        assertEquals(null, vm.state.value.changes.mintBackend, "unticked, no hardware choice applies")
        vm.goTo(WizardStep.SECURE)
        vm.edit { it.copy(useHardwareOrStoredIdentity = true) }
        assertFalse(vm.state.value.hardwareControlsShown, "never drawn on Secure")
        vm.goTo(WizardStep.REVIEW)
        assertTrue(vm.state.value.hardwareControlsShown)
        assertEquals("pkcs11", vm.state.value.changes.mintBackend)
        assertEquals(emptyList(), vm.state.value.missing)
    }

    @Test
    fun requireSignInIsFixedOnWhereThePlatformSaysSo() {
        val phone = rig(signInAlwaysRequired = false).vm
        assertFalse(phone.state.value.requireSignInEveryTime, "off by default on a phone")
        assertTrue(phone.state.value.requireSignInChangeable)
        phone.edit { it.copy(requireSignInEveryTime = true) }
        assertTrue(phone.state.value.requireSignInEveryTime)
        val desktop = rig(signInAlwaysRequired = true).vm
        desktop.edit { it.copy(requireSignInEveryTime = false) }
        assertTrue(desktop.state.value.requireSignInEveryTime)
        assertFalse(desktop.state.value.requireSignInChangeable)
    }

    @Test
    fun scoringLivesOnlyUnderAYesToTraces() {
        val vm = rig().vm
        vm.edit { it.copy(traces = TraceAnswers(share = true, beScored = true)) }
        vm.edit { it.copy(traces = it.traces.copy(share = false)) }
        assertNull(vm.state.value.changes.traces.beScored)
        assertNull(TraceAnswers().share, "the traces question starts unanswered")
    }

    // ── Apply: order and gating ────────────────────────────────────────────────────────────────

    // csd-case: CSD-147 identity=done @CSD-083(mode=agent)
    // csd-case: CSD-147 identity_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 claim=done @CSD-083(mode=agent)
    // csd-case: CSD-147 claim_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 session=done @CSD-083(mode=agent)
    // csd-case: CSD-147 session_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 record_age=done @CSD-083(mode=agent)
    // csd-case: CSD-147 age_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 announce=done @CSD-083(mode=agent)
    // csd-case: CSD-147 visibility_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 options=done @CSD-083(mode=agent)
    // csd-case: CSD-147 privacy_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 grant=done @CSD-083(mode=agent)
    // csd-case: CSD-147 scoring_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 capture=done @CSD-083(mode=agent)
    // csd-case: CSD-147 traces_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 complete=done @CSD-083(mode=agent)
    // csd-case: CSD-147 agent_result=done @CSD-083(mode=agent)
    @Test
    fun applyRunsTheItemsInOrderAndFinishesOnTheNodesAnswersAlone() = runBlocking {
        val r = rig()
        r.vm.answerLocalAdult()
        r.vm.loadPrivacyOptions()
        r.vm.until("options") { it.reads.privacyRead == ReadStatus.OK }
        val a = r.applied()
        assertEquals(
            listOf(ApplyItem.IDENTITY, ApplyItem.CLAIM, ApplyItem.OWNER_SESSION, ApplyItem.AGE, ApplyItem.VISIBILITY,
                ApplyItem.PRIVACY, ApplyItem.SCORING, ApplyItem.TRACES, ApplyItem.AGENT_SETUP, ApplyItem.ANCHOR),
            a.items,
        )
        assertEquals(
            listOf("mint", "node-code", "claim", "age:adult", "announce", "edition", "grant", "capture", "complete", "anchor"),
            r.node.calls,
        )
        assertEquals(1, r.options.writes.size, "the privacy options go once, after the claim")
        assertTrue(a.items.all { a.outcome(it) is ItemOutcome.Done }, "${a.outcomes}")
        assertEquals(ApplyPhase.FINISHED, a.phase)
        assertEquals(SessionSource.CLAIM, a.session?.source, "the claim's own session: no re-authentication")
        assertEquals(listOf("tok-owner"), r.node.sessions)
        assertEquals("adult", a.ageRecordedBand)
        assertEquals(mapOf("username" to "ada", "password" to "correct-horse", "provider" to null, "subject" to null, "pin" to "PIN-1234"), r.node.lastClaim)
        assertEquals("Mac mini", r.kept[SetupViewModel.PREF_DEVICE_NAME])
        assertEquals(true, r.node.lastRequest?.run_without_ai)
    }

    @Test
    fun finishedIsAStateNotATimer() = runBlocking {
        val r = rig(hasAgent = false)
        r.vm.answerLocalAdult(traces = false)
        val a = r.applied()
        assertEquals(ApplyPhase.FINISHED, a.phase)
        kotlinx.coroutines.delay(50)
        assertEquals(ApplyPhase.FINISHED, r.vm.state.value.apply.phase, "nothing moves on by itself")
        val session = assertNotNull(r.vm.takeOwnerSession())
        assertEquals("tok-owner", session.accessToken)
        assertFalse("tok-owner" in session.toString(), "the token is never printed")
        assertNull(r.vm.takeOwnerSession(), "handed over once")
    }

    @Test
    fun nothingAfterAFailedClaimRuns() = runBlocking {
        val r = rig()
        r.node.claimAnswer = { throw RecordingSetupNode.refusal(409, "auth.claim.pin_invalid") }
        r.vm.answerLocalAdult()
        val a = r.applied()
        assertEquals(ApplyPhase.STOPPED, a.phase)
        assertEquals(ItemOutcome.Refused("auth.claim.pin_invalid", 409, retryable = false), a.outcome(ApplyItem.CLAIM))
        assertEquals(listOf("mint", "node-code", "claim", "owner-probe"), r.node.calls, "who owns the device is asked after a refusal")
        assertTrue(a.items.dropWhile { it != ApplyItem.OWNER_SESSION }.all { a.outcome(it) == ItemOutcome.Waiting })
        assertFalse(r.vm.retry(ApplyItem.CLAIM), "a spent PIN is refused again every time")
    }

    @Test
    fun aRetriedClaimDoesNotMakeASecondIdentity() = runBlocking {
        val r = rig(hasAgent = false)
        var first = true
        r.node.claimAnswer = {
            if (first) { first = false; throw RecordingSetupNode.refusal(409, "auth.claim.not_ready") }
            ClaimRemoteResponse(waId = "wa-1", role = "SYSTEM_ADMIN", accessToken = "tok-owner")
        }
        r.vm.answerLocalAdult(traces = false)
        val a = r.applied()
        assertTrue(a.outcome(ApplyItem.CLAIM).retryable)
        r.node.calls.clear()
        assertTrue(r.vm.retry(ApplyItem.CLAIM))
        val b = r.vm.settled()
        assertEquals(ApplyPhase.FINISHED, b.phase)
        assertEquals(listOf("node-code", "claim", "age:adult", "announce"), r.node.calls, "no second mint")
    }

    @Test
    fun aFailedItemIsRetriedAloneWithoutRedoingTheOthers() = runBlocking {
        val r = rig(hasAgent = false)
        var refuse = true
        r.node.age = { if (refuse) throw RecordingSetupNode.refusal(409, "self.age_conflict") }
        r.vm.answerLocalAdult(traces = false)
        val a = r.applied()
        assertEquals(ItemOutcome.Refused("self.age_conflict", 409), a.outcome(ApplyItem.AGE))
        assertEquals(ItemOutcome.Done(), a.outcome(ApplyItem.VISIBILITY), "a refused age does not stop the rest")
        assertEquals(ApplyPhase.FINISHED, a.phase, "settled: the app decides, the line is there to read")
        refuse = false
        r.node.calls.clear()
        assertTrue(r.vm.retry(ApplyItem.AGE))
        val b = r.vm.until("age again") { it.apply.outcome(ApplyItem.AGE) is ItemOutcome.Done }
        assertEquals(listOf("age:adult"), r.node.calls)
        assertEquals(ItemOutcome.Done(), b.apply.outcome(ApplyItem.VISIBILITY))
    }

    @Test
    fun withNoOwnerSessionTheAnswersAreNotSentAndARetriedSessionSendsThem() = runBlocking {
        val r = rig(hasAgent = false)
        r.node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", role = "SYSTEM_ADMIN", accessToken = null) }
        var loginFails = true
        r.node.login = { if (loginFails) throw RecordingSetupNode.refusal(401, "auth.invalid_credentials") else "tok-password" }
        r.vm.answerLocalAdult(traces = false)
        val a = r.applied()
        assertEquals(ItemOutcome.Refused("auth.invalid_credentials", 401), a.outcome(ApplyItem.OWNER_SESSION))
        assertEquals(SetupApplyRunner.NOT_SENT, a.outcome(ApplyItem.AGE))
        assertEquals(SetupApplyRunner.NOT_SENT, a.outcome(ApplyItem.VISIBILITY))
        assertFalse("age:adult" in r.node.calls)
        loginFails = false
        assertTrue(r.vm.retry(ApplyItem.OWNER_SESSION))
        val b = r.vm.settled()
        assertEquals(ItemOutcome.Done("password"), b.outcome(ApplyItem.OWNER_SESSION))
        assertEquals(ItemOutcome.Done(), b.outcome(ApplyItem.AGE))
        assertEquals(SessionSource.PASSWORD, b.session?.source)
    }

    @Test
    fun applyIsOnePressOneRun() = runBlocking {
        val r = rig(hasAgent = false)
        r.vm.answerLocalAdult(traces = false)
        r.vm.toReview()
        assertTrue(r.vm.apply(claimPin = { awaitCancellation() }))
        assertEquals(ApplyPhase.RUNNING, r.vm.state.value.apply.phase)
        assertFalse(r.vm.apply(claimPin = { "p" }), "a second press while it runs is refused (two owners, #69)")
        assertFalse(r.vm.retry(ApplyItem.CLAIM), "nor is a retry")
    }

    @Test
    fun applyWithAnAnswerMissingGoesToThatStepInstead() {
        val r = rig()
        r.vm.holdProviderSignIn("google", "t", "s", null, "Ada")
        r.vm.goTo(WizardStep.REVIEW)
        assertFalse(r.vm.apply(claimPin = { "p" }))
        assertEquals(WizardStep.YOU, r.vm.state.value.step)
        assertTrue(r.vm.state.value.markMissing)
        assertEquals(emptyList(), r.node.calls)
    }

    // ── Apply: every outcome of every item reaches state ─────────────────────────────────────

    // csd-case: CSD-147 identity=refused @CSD-083(mode=node)
    // csd-case: CSD-147 identity=failed @CSD-083(mode=node)
    // csd-case: CSD-147 identity_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 identity_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 owner_probe=ok @CSD-083(mode=node)
    @Test
    fun identityOutcomes() = runBlocking {
        // Made, loaded from a folder, linked from a token.
        rig(hasAgent = false).let { r ->
            r.vm.answerLocalAdult(traces = false)
            r.vm.edit { it.copy(useHardwareOrStoredIdentity = true, hardware = HardwareChoices(importDir = "/media/usb")) }
            assertEquals(ItemOutcome.Done(SetupApplyRunner.IDENTITY_LOADED), r.applied().outcome(ApplyItem.IDENTITY))
            assertEquals("import", r.node.calls.first())
        }
        rig(hasAgent = false).let { r ->
            r.vm.answerLocalAdult(traces = false)
            r.vm.edit { it.copy(useHardwareOrStoredIdentity = true, hardware = HardwareChoices(linkExistingKey = "my-yubikey")) }
            assertEquals(ItemOutcome.Done(SetupApplyRunner.IDENTITY_LINKED), r.applied().outcome(ApplyItem.IDENTITY))
        }
        // alias_held with the chosen, active key: claims with it.
        rig(hasAgent = false).let { r ->
            r.node.mint = { _, _, _ -> throw RecordingSetupNode.refusal(409, SetupViewModel.ALIAS_HELD, """{"reason_id":"self_identity.alias_held","held":{"alias":"ada","backend":"software","key_id":"k-held","active":true}}""") }
            r.vm.answerLocalAdult(traces = false)
            val a = r.applied()
            assertEquals(ItemOutcome.Done(SetupViewModel.ALIAS_HELD), a.outcome(ApplyItem.IDENTITY))
            assertEquals("ada", a.identity?.heldAlias)
            assertTrue("claim" in r.node.calls)
        }
        // alias_held with a key that is not the active one: refused by its verdict, no claim.
        for ((held, verdict) in listOf(
            """"held":{"alias":"ada","backend":"software","key_id":"k","active":false}""" to HELD_NOT_ACTIVE,
            "" to HELD_UNVERIFIED,
        )) rig(hasAgent = false).let { r ->
            r.node.mint = { _, _, _ -> throw RecordingSetupNode.refusal(409, SetupViewModel.ALIAS_HELD, """{"reason_id":"self_identity.alias_held"${if (held.isEmpty()) "" else ",$held"}}""") }
            r.vm.answerLocalAdult(traces = false)
            val a = r.applied()
            assertEquals(ItemOutcome.Refused(SetupViewModel.ALIAS_HELD, 409, retryable = true, detailId = verdict), a.outcome(ApplyItem.IDENTITY))
            assertFalse("claim" in r.node.calls)
            assertEquals(ApplyPhase.STOPPED, a.phase)
        }
        // A software key when hardware was chosen.
        rig(hasAgent = false).let { r ->
            r.node.mint = { _, _, _ -> throw RecordingSetupNode.refusal(409, SetupViewModel.ALIAS_HELD, """{"reason_id":"x","held":{"alias":"ada","backend":"software","active":true}}""") }
            r.vm.answerLocalAdult(traces = false)
            r.vm.edit { it.copy(useHardwareOrStoredIdentity = true, hardware = HardwareChoices(secondFactor = true)) }
            assertEquals(HELD_WRONG_KIND, (r.applied().outcome(ApplyItem.IDENTITY) as ItemOutcome.Refused).detailId)
        }
        // Another refusal, a bare 404, and no answer.
        for ((thrown, expected) in listOf(
            RecordingSetupNode.refusal(403, "self_identity.owner_gated") to ItemOutcome.Refused("self_identity.owner_gated", 403),
            RecordingSetupNode.refusal(404, null, body = null) to ItemOutcome.Refused("http.404", 404),
            RuntimeException("socket closed") to ItemOutcome.Failed(),
        )) rig(hasAgent = false).let { r ->
            r.node.mint = { _, _, _ -> throw thrown }
            r.vm.answerLocalAdult(traces = false)
            assertEquals(expected, r.applied().outcome(ApplyItem.IDENTITY))
        }
        // A mint turned away by a node that already has an owner: the owner's sign-in, not an ID failure.
        rig(hasAgent = false).let { r ->
            r.node.mint = { _, _, _ -> throw RecordingSetupNode.refusal(403, "auth.owner_required") }
            r.node.probe = { NodeOwnershipProbe.Known(NodeOwnership.CLAIMED) }
            r.vm.answerLocalAdult(traces = false)
            val a = r.applied()
            assertEquals(ItemOutcome.Refused(OwnedNodeClaim.ALREADY_CLAIMED, retryable = false), a.outcome(ApplyItem.IDENTITY))
            assertEquals(ApplyPhase.OWNER_SIGN_IN, a.phase)
            assertEquals(OwnedNodeClaim.ALREADY_CLAIMED, a.ownerSignIn)
        }
    }

    // csd-case: CSD-147 claim=refused @CSD-083(mode=node)
    // csd-case: CSD-147 claim=failed @CSD-083(mode=node)
    // csd-case: CSD-147 claim_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 claim_result=failed @CSD-083(mode=node)
    @Test
    fun claimOutcomes() = runBlocking {
        suspend fun claimWith(setup: RecordingSetupNode.() -> Unit, pin: String? = "PIN"): Pair<ApplyState, RecordingSetupNode> {
            val r = rig(hasAgent = false)
            r.node.setup()
            r.vm.answerLocalAdult(traces = false)
            return r.applied(pin) to r.node
        }
        // No PIN file, on a fresh node; on an owned node; on a node too old to say.
        assertEquals(ItemOutcome.Failed(ClaimPinFile.PIN_FILE_ABSENT, retryable = true), claimWith({}, pin = null).first.outcome(ApplyItem.CLAIM))
        claimWith({ probe = { NodeOwnershipProbe.Known(NodeOwnership.LEGACY_OWNED) } }, pin = null).first.let {
            assertEquals(ItemOutcome.Refused(OwnedNodeClaim.OWNER_UPGRADE, retryable = false), it.outcome(ApplyItem.CLAIM))
            assertEquals(ApplyPhase.OWNER_SIGN_IN, it.phase)
        }
        claimWith({ probe = { NodeOwnershipProbe.RouteAbsent } }, pin = null).first.let {
            assertEquals(ItemOutcome.Refused(OwnedNodeClaim.NODE_TOO_OLD, retryable = true), it.outcome(ApplyItem.CLAIM), "its sentence says to update and try again")
            assertEquals(ApplyPhase.STOPPED, it.phase, "too old is named, and is not the owner's sign-in")
        }
        // An answer with no role; a refusal by id that another try may change.
        assertEquals(ItemOutcome.Refused(SetupApplyRunner.CLAIM_NOT_CONFIRMED), claimWith({ claimAnswer = { ClaimRemoteResponse(error = "no") } }).first.outcome(ApplyItem.CLAIM))
        assertEquals(ItemOutcome.Refused("auth.claim.wrong_node", 409, retryable = false), claimWith({ claimAnswer = { throw RecordingSetupNode.refusal(409, "auth.claim.wrong_node") } }).first.outcome(ApplyItem.CLAIM))
        // No answer: the owner is read; owned, fresh, or still not known.
        claimWith({ claimAnswer = { throw RuntimeException("timeout") }; probe = { NodeOwnershipProbe.Known(NodeOwnership.CLAIMED) } }).first.let {
            assertEquals(ItemOutcome.Refused(OwnedNodeClaim.ALREADY_CLAIMED, retryable = false), it.outcome(ApplyItem.CLAIM))
            assertEquals(ApplyPhase.OWNER_SIGN_IN, it.phase)
        }
        assertEquals(
            ItemOutcome.Failed(SetupApplyRunner.CLAIM_DID_NOT_LAND, retryable = true),
            claimWith({ claimAnswer = { throw RuntimeException("timeout") } }).first.outcome(ApplyItem.CLAIM),
        )
        assertEquals(
            ItemOutcome.Failed(SetupViewModel.CLAIM_NOT_KNOWN, retryable = false),
            claimWith({ claimAnswer = { throw RuntimeException("timeout") }; probe = { NodeOwnershipProbe.Unknown("down") } }).first.outcome(ApplyItem.CLAIM),
        )
        assertEquals(
            ItemOutcome.Failed(SetupViewModel.CLAIM_NOT_KNOWN, retryable = false),
            claimWith({ claimAnswer = { throw RecordingSetupNode.refusal(502, null) }; probe = { NodeOwnershipProbe.Unknown("down") } }).first.outcome(ApplyItem.CLAIM),
        )
    }

    /** No answer when its time is over is no answer: the claim may have landed, so who owns the device is asked before anything is said. */
    @Test
    fun aClaimThatNeverAnswersAsksWhoOwnsTheDeviceWhenItsTimeIsOver() = runBlocking {
        for ((owner, claim, phase) in listOf(
            Triple(NodeOwnership.FRESH, ItemOutcome.Failed(SetupApplyRunner.CLAIM_DID_NOT_LAND, retryable = true), ApplyPhase.STOPPED),
            Triple(NodeOwnership.CLAIMED, ItemOutcome.Refused(OwnedNodeClaim.ALREADY_CLAIMED, retryable = false), ApplyPhase.OWNER_SIGN_IN),
        )) {
            val r = rig(hasAgent = false, itemTimeoutMs = 50)
            r.node.probe = { NodeOwnershipProbe.Known(owner) }
            r.vm.answerLocalAdult(traces = false)
            r.vm.toReview()
            assertTrue(r.vm.apply(claimPin = { kotlinx.coroutines.delay(10_000); "p" }))
            val a = r.vm.settled()
            assertEquals(claim to phase, a.outcome(ApplyItem.CLAIM) to a.phase, "$owner")
        }
    }

    // csd-case: CSD-147 session=refused @CSD-083(mode=node)
    // csd-case: CSD-147 session_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 session=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 session_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 session_result=failed @CSD-083(mode=node)
    @Test
    fun ownerSessionOutcomes() = runBlocking {
        // A provider owner: the claim carries the pair; with no session from the claim the held token is exchanged.
        rig(hasAgent = false).let { r ->
            r.node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", role = "SYSTEM_ADMIN") }
            r.vm.holdProviderSignIn("google", "held-id-token", "sub-9", "ada@example.com", "Ada")
            r.vm.setAge(AgeAnswer.ADULT)
            val a = r.applied()
            assertEquals(mapOf("username" to null, "password" to null, "provider" to "google", "subject" to "sub-9", "pin" to "PIN-1234"), r.node.lastClaim)
            assertEquals(ItemOutcome.Done("provider"), a.outcome(ApplyItem.OWNER_SESSION))
            assertTrue(r.node.calls.indexOf("exchange") > r.node.calls.indexOf("claim"), "exchanged only after the claim")
        }
        // A provider token that the claim made unnecessary is never exchanged.
        rig(hasAgent = false).let { r ->
            r.vm.holdProviderSignIn("apple", "held", "sub", null, "Ada")
            r.vm.setAge(AgeAnswer.ADULT)
            r.applied()
            assertFalse("exchange" in r.node.calls)
        }
        // A held token past its lifetime: the node refuses it, with an assistant and without.
        for (agent in listOf(false, true)) rig(hasAgent = agent).let { r ->
            r.node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", role = "SYSTEM_ADMIN") }
            r.node.exchange = { throw RecordingSetupNode.refusal(401, "auth.oauth.token_expired") }
            r.vm.holdProviderSignIn("apple", "old-token", "sub", null, "Ada")
            r.vm.setAge(AgeAnswer.ADULT)
            // Only a device with an assistant asks whether one is wanted.
            if (agent) r.vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }
            assertEquals(ItemOutcome.Refused("auth.oauth.token_expired", 401), r.applied().outcome(ApplyItem.OWNER_SESSION), "assistant=$agent")
        }
        // No token and no session: not sent, said.
        rig(hasAgent = false).let { r ->
            r.node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", role = "SYSTEM_ADMIN") }
            r.vm.holdProviderSignIn("google", null, "sub", null, "Ada")
            r.vm.setAge(AgeAnswer.ADULT)
            assertEquals(ItemOutcome.Failed(SetupViewModel.NO_OWNER_SESSION, retryable = false), r.applied().outcome(ApplyItem.OWNER_SESSION))
        }
    }

    /** Right after a join the device's ownership is still being proven, and its announce answers 500 for some seconds. */
    @Test
    fun anAnnounceTheDeviceCannotKeepYetIsAskedAgain() = runBlocking {
        val notYet = { NodeRefusal.fromBody(500, """{"error":"announce (enable Reticulum identity announce) failed: live_config: waiting on [] (not presentable: [(RowId(d8), VoiceUnproven)])"}""") }
        rig(hasAgent = false).let { r ->
            var asked = 0
            r.node.announceAnswer = { if (++asked < 5) throw notYet() }
            r.vm.answerLocalAdult(traces = false)
            assertEquals(ItemOutcome.Done(), r.applied().outcome(ApplyItem.VISIBILITY))
            assertEquals(5, asked)
        }
        // A device that never gets there ends as failed, and the person can try again.
        rig(hasAgent = false).let { r ->
            r.node.announceAnswer = { throw notYet() }
            r.vm.answerLocalAdult(traces = false)
            assertEquals(ItemOutcome.Failed(), r.applied().outcome(ApplyItem.VISIBILITY))
            assertEquals(SetupApplyRunner.ANNOUNCE_TRIES, r.node.calls.count { it == "announce" })
        }
    }

    // csd-case: CSD-147 record_age=refused @CSD-083(mode=node)
    // csd-case: CSD-147 record_age=failed @CSD-083(mode=node)
    // csd-case: CSD-147 age_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 age_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 announce=refused @CSD-083(mode=node)
    // csd-case: CSD-147 announce=failed @CSD-083(mode=node)
    // csd-case: CSD-147 visibility_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 visibility_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 options=refused @CSD-083(mode=node)
    // csd-case: CSD-147 options=failed @CSD-083(mode=node)
    // csd-case: CSD-147 privacy_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 privacy_result=failed @CSD-083(mode=node)
    @Test
    fun ageVisibilityAndPrivacyOutcomes() = runBlocking {
        for ((thrown, expected) in listOf(
            RecordingSetupNode.refusal(404, null, body = null) to ItemOutcome.Refused("http.404", 404),
            RecordingSetupNode.refusal(501, "self.age_awaits_persist") to ItemOutcome.Refused("self.age_awaits_persist", 501),
            RecordingSetupNode.refusal(400, "self.age_band_invalid") to ItemOutcome.Refused("self.age_band_invalid", 400),
            RuntimeException("reset") to ItemOutcome.Failed(),
        )) rig(hasAgent = false).let { r ->
            r.node.age = { throw thrown }
            r.node.announceAnswer = { throw thrown }
            r.vm.answerLocalAdult(traces = false)
            val a = r.applied()
            assertEquals(expected, a.outcome(ApplyItem.AGE))
            assertEquals(expected, a.outcome(ApplyItem.VISIBILITY))
            assertNull(a.ageRecordedBand)
        }
        // Asked once: neither a refusal nor silence is asked again by itself.
        rig(hasAgent = false).let { r ->
            r.node.announceAnswer = { throw RecordingSetupNode.refusal(409, "federation.announce_refused") }
            r.vm.answerLocalAdult(traces = false)
            assertEquals(ItemOutcome.Refused("federation.announce_refused", 409), r.applied().outcome(ApplyItem.VISIBILITY))
            assertEquals(1, r.node.calls.count { it == "announce" })
        }
        // Not visible: no announce at all.
        rig(hasAgent = false).let { r ->
            r.vm.answerLocalAdult(traces = false)
            r.vm.edit { it.copy(visibility = Visibility.NOT_VISIBLE) }
            assertFalse(ApplyItem.VISIBILITY in r.applied().items)
            assertFalse("announce" in r.node.calls)
        }
        // The privacy write: kept, refused with its field, no answer.
        for ((answer, expected) in listOf(
            SetupOptionsWrite.Kept("next_start") to ItemOutcome.Done(),
            SetupOptionsWrite.Refused(409, "setup_seat_must_relay", "relay", "english", emptyList()) to ItemOutcome.Refused("setup_seat_must_relay", 409, true, "relay"),
            SetupOptionsWrite.NoAnswer to ItemOutcome.Failed(),
        )) rig(hasAgent = false).let { r ->
            r.options.onWrite = { answer }
            r.vm.answerLocalAdult(traces = false)
            r.vm.loadPrivacyOptions()
            r.vm.until("options") { it.reads.privacyRead == ReadStatus.OK }
            val a = r.applied()
            assertEquals(expected, a.outcome(ApplyItem.PRIVACY))
            if (answer is SetupOptionsWrite.Refused) assertEquals("relay", a.privacyRefusal?.field)
            assertEquals(true, r.options.writes.single().announce)
        }
        // Only the device-only answers: nothing goes to the node, and the rough-location answer stays here.
        rig(hasAgent = false, options = RecordingOptions(null)).let { r ->
            r.vm.answerLocalAdult(traces = false)
            r.vm.edit { it.copy(privacy = it.privacy.copy(localCommunity = LocalCommunityIntent.YES)) }
            val a = r.applied()
            assertEquals(ItemOutcome.Done(SetupApplyRunner.PRIVACY_DEVICE_ONLY), a.outcome(ApplyItem.PRIVACY))
            assertEquals(emptyList(), r.options.writes)
        }
    }

    // csd-case: CSD-147 grant=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 grant=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 grant_seen=ok @CSD-083(mode=agent)
    // csd-case: CSD-147 scoring_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 scoring_result=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 capture=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 capture=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 traces_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 traces_result=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 traces_result=skipped @CSD-083(mode=node)
    @Test
    fun scoringAndTracesOutcomes() = runBlocking {
        suspend fun applyWith(hasAgent: Boolean = true, setup: RecordingSetupNode.() -> Unit): Pair<ApplyState, List<String>> {
            val r = rig(hasAgent = hasAgent)
            r.node.setup()
            r.vm.answerLocalAdult(traces = true, scored = true)
            return r.applied() to r.node.calls
        }
        assertEquals(ItemOutcome.Failed(ANALYSIS_EDITION_UNKNOWN, retryable = true), applyWith { editionAnswer = { NodeEdition.UNKNOWN } }.first.outcome(ApplyItem.SCORING))
        assertEquals(ItemOutcome.Refused("consent.single_key_node", 409), applyWith { grant = { CapacityAnswer.Refused(409, "consent.single_key_node") } }.first.outcome(ApplyItem.SCORING))
        assertEquals(ItemOutcome.Refused("http.404", 404), applyWith { grant = { CapacityAnswer.NotServed } }.first.outcome(ApplyItem.SCORING))
        applyWith { grant = { CapacityAnswer.NoAnswer } }.let { (a, calls) ->
            assertEquals(ItemOutcome.Done(), a.outcome(ApplyItem.SCORING), "the one re-read said granted")
            assertEquals(1, calls.count { it == "grant" }, "never re-sent")
        }
        assertEquals(
            ItemOutcome.Failed(ANALYSIS_NOT_GRANTED, retryable = false),
            applyWith { grant = { CapacityAnswer.NoAnswer }; readGrant = { CapacityAnswer.Done("unspecified", null) } }.first.outcome(ApplyItem.SCORING),
        )
        assertEquals(ItemOutcome.Refused("http.404", 404), applyWith { capture = { CaptureWrite.NotServed } }.first.outcome(ApplyItem.TRACES))
        assertEquals(ItemOutcome.Refused("config.denied", 403), applyWith { capture = { CaptureWrite.Refused(403, "config.denied") } }.first.outcome(ApplyItem.TRACES))
        assertEquals(ItemOutcome.Failed(retryable = false), applyWith { capture = { CaptureWrite.NoAnswer } }.first.outcome(ApplyItem.TRACES))
        // The capture goes before the agent's setup (CIRISClient#366).
        applyWith {}.second.let { assertTrue(it.indexOf("capture") < it.indexOf("complete")) }
        // There is no edition 1 (retired 2026-12-05): what a Yes sends is the capture and the one grant, whatever is read there.
        applyWith { editionAnswer = { NodeEdition.EDITION_1 } }.let { (a, calls) ->
            assertEquals(listOf("capture"), calls.filter { it in setOf("grant", "capture") || "consent" in it })
            assertEquals(ItemOutcome.Done(), a.outcome(ApplyItem.TRACES))
            assertEquals(ItemOutcome.Failed(ANALYSIS_EDITION_UNKNOWN, retryable = true), a.outcome(ApplyItem.SCORING))
        }
        // A build with no agent has no traces of its own to capture.
        assertEquals(ItemOutcome.Skipped(SetupApplyRunner.TRACES_NO_AGENT), applyWith(hasAgent = false) {}.first.outcome(ApplyItem.TRACES))
        // Not scored: no scoring item, no grant.
        rig().let { r ->
            r.vm.answerLocalAdult(traces = true, scored = false)
            val a = r.applied()
            assertFalse(ApplyItem.SCORING in a.items)
            assertFalse("grant" in r.node.calls)
        }
    }

    // csd-case: CSD-147 complete=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 complete=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 agent_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 agent_result=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 completion=ok @CSD-083(mode=agent)
    // csd-case: CSD-147 setup_seen=ok @CSD-083(mode=agent)
    @Test
    fun agentSetupOutcomes() = runBlocking {
        suspend fun applyWith(answers: List<SetupCompletionResult>, read: Boolean? = false): Pair<ApplyState, List<String>> {
            val r = rig()
            val queue = ArrayDeque(answers)
            r.node.complete = { queue.removeFirstOrNull() ?: answers.last() }
            r.node.setupRequiredAnswer = { read }
            r.vm.answerLocalAdult(traces = false)
            return r.applied() to r.node.calls
        }
        fun refusal(status: Int, refusal: String, reason: String? = null, checked: Boolean? = null) =
            SetupCompletionResult(success = false, message = "", status = status, refusal = refusal, refusalReason = reason, refusalChecked = checked)

        applyWith(listOf(refusal(409, "owner_not_verifiable", "owner_standing_unreadable"))).let { (a, calls) ->
            assertEquals(SetupCompletePhase.WAITING_STOPPED, a.completion.phase)
            assertTrue(a.outcome(ApplyItem.AGENT_SETUP).retryable, "Check again, only after the wait ran out")
            assertTrue(calls.count { it == "complete" } > 1, "asked again by itself while waiting")
        }
        applyWith(listOf(refusal(409, "owner_not_verifiable", "owner_standing_unreadable"), SetupCompletionResult(true, "ok"))).let { (a, _) ->
            assertEquals(ItemOutcome.Done(), a.outcome(ApplyItem.AGENT_SETUP))
        }
        for ((result, phase) in listOf(
            refusal(409, "owner_not_verifiable", SetupViewModel.OWNER_STANDING_UNAVAILABLE, checked = false) to SetupCompletePhase.UNAVAILABLE,
            refusal(423, "stopped_by_owner") to SetupCompletePhase.STOPPED_BY_OWNER,
            refusal(423, "paused") to SetupCompletePhase.HELD,
            refusal(409, "something_else") to SetupCompletePhase.FAILED,
        )) applyWith(listOf(result)).let { (a, calls) ->
            assertEquals(phase, a.completion.phase)
            assertFalse(a.outcome(ApplyItem.AGENT_SETUP).retryable)
            assertEquals(1, calls.count { it == "complete" })
        }
        // No answer: ONE read of the agent's status, never a re-send.
        for ((read, expected) in listOf(
            false to ItemOutcome.Done(SetupApplyRunner.COMPLETE_READ_BACK),
            true to ItemOutcome.Failed(SetupApplyRunner.COMPLETE_STILL_REQUIRED, retryable = false),
            null to ItemOutcome.Failed(SetupApplyRunner.COMPLETE_NOT_KNOWN, retryable = false),
        )) applyWith(listOf(SetupCompletionResult(false, "", status = 503)), read = read).let { (a, calls) ->
            assertEquals(expected, a.outcome(ApplyItem.AGENT_SETUP))
            assertEquals(1, calls.count { it == "complete" })
            assertEquals(1, calls.count { it == "setup-status" })
        }
    }

    // csd-case: CSD-147 anchor=done:anchored @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor=done:nothing @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor_result=failed @CSD-083(mode=agent)
    @Test
    fun anchorOutcomes() = runBlocking {
        suspend fun applyWith(result: ClaimAnchorResult): ApplyState {
            val r = rig()
            r.node.anchor = { draw -> draw("default 3.0", "full-digest"); result }
            r.vm.answerLocalAdult(traces = false)
            return r.applied()
        }
        applyWith(ClaimAnchorResult.Anchored("default", "3.0", "full-digest")).let {
            assertEquals(ItemOutcome.Done(), it.outcome(ApplyItem.ANCHOR))
            assertEquals("default 3.0", it.anchorTemplate)
            assertEquals("full-digest", it.anchorDigest)
        }
        assertEquals(ItemOutcome.Refused("profile_contested", retryable = false), applyWith(ClaimAnchorResult.Refused("profile_contested")).outcome(ApplyItem.ANCHOR))
        assertEquals(ItemOutcome.Failed(ANCHOR_STILL_PENDING, retryable = false), applyWith(ClaimAnchorResult.StillPending).outcome(ApplyItem.ANCHOR))
        assertEquals(ItemOutcome.Failed(retryable = false), applyWith(ClaimAnchorResult.NotKnown).outcome(ApplyItem.ANCHOR))
        applyWith(ClaimAnchorResult.None).let {
            assertFalse(ApplyItem.ANCHOR in it.items, "nothing to approve: no line")
            assertEquals(ApplyPhase.FINISHED, it.phase)
        }
    }

    /**
     * The assistant's setup ended without landing (no answer, read back as still required): the base link cannot be
     * approved, so its item leaves the list and Apply finishes. It used to wait forever with nothing to press (a dead
     * end CSD-147's model found: `drop_anchor`).
     */
    // csd-case: CSD-147 complete=failed @CSD-083(mode=agent)
    @Test
    fun aBaseLinkThatCanNoLongerBeApprovedLeavesTheListAndApplyFinishes() = runBlocking {
        val r = rig()
        r.node.complete = { SetupCompletionResult(false, "", status = 503) }
        r.node.setupRequiredAnswer = { true }
        r.vm.answerLocalAdult(traces = false)
        val a = r.applied()
        assertEquals(ItemOutcome.Failed(SetupApplyRunner.COMPLETE_STILL_REQUIRED, retryable = false), a.outcome(ApplyItem.AGENT_SETUP))
        assertFalse(ApplyItem.ANCHOR in a.items, "the approval cannot run: no line waits for it")
        assertEquals(ApplyPhase.FINISHED, a.phase, "Open is offered: the person is not left with nothing to press")
    }

    /** As with the claim. A second try is safe where nobody owns the device: a name it made after all is held, and said to be. */
    @Test
    fun aCirisIdThatNeverAnswersAsksWhoOwnsTheDeviceWhenItsTimeIsOver() = runBlocking {
        for ((owner, identity, phase) in listOf(
            Triple(NodeOwnership.FRESH, ItemOutcome.Failed(SetupViewModel.STEP_TIMED_OUT, retryable = true), ApplyPhase.STOPPED),
            Triple(NodeOwnership.CLAIMED, ItemOutcome.Refused(OwnedNodeClaim.ALREADY_CLAIMED, retryable = false), ApplyPhase.OWNER_SIGN_IN),
        )) {
            val node = RecordingSetupNode()
            val r = rig(hasAgent = false, node = node, itemTimeoutMs = 50, over = object : SetupNode by node {
                override suspend fun mintIdentity(label: String?, backend: String?, provision: Boolean?): MintedIdentity = awaitCancellation()
            })
            node.probe = { NodeOwnershipProbe.Known(owner) }
            r.vm.answerLocalAdult(traces = false)
            val a = r.applied()
            assertEquals(identity to phase, a.outcome(ApplyItem.IDENTITY) to a.phase, "$owner")
            assertFalse("claim" in node.calls, "$owner: nothing is claimed without it")
        }
    }

    @Test
    fun finishingWithoutTheClaimSendsOnlyTheAgentsSetup() = runBlocking {
        val r = rig()
        r.node.claimAnswer = { throw RecordingSetupNode.refusal(409, "auth.claim.not_ready") }
        r.vm.answerLocalAdult(traces = false)
        assertEquals(ApplyPhase.STOPPED, r.applied().phase)
        r.node.calls.clear()
        assertTrue(r.vm.finishWithoutClaim())
        val a = r.vm.settled()
        assertEquals(ApplyPhase.FINISHED, a.phase)
        assertEquals(listOf("complete"), r.node.calls)
        assertNull(a.session)
    }

    // ── Adding this device ─────────────────────────────────────────────────────────────────────

    // csd-case: CSD-147 join=done @CSD-083(mode=node)
    @Test
    fun theJoinPathSendsAtApplyWhenStepOneDidNotAndTakesTheSeatsSession() = runBlocking {
        val r = rig(hasAgent = false)
        r.vm.chooseIdentityPath(IdentityPath.EXISTING)
        r.vm.setAddDeviceContact("CIRIS-V3-OTHER")
        assertEquals(emptyList(), r.join.calls)
        val a = r.applied()
        assertEquals(listOf(ApplyItem.JOIN, ApplyItem.OWNER_SESSION, ApplyItem.VISIBILITY), a.items.take(3))
        assertEquals("start", r.join.calls.first())
        assertEquals(1, r.join.calls.count { it == "session" })
        assertEquals(ItemOutcome.Done(), a.outcome(ApplyItem.JOIN))
        assertEquals(ItemOutcome.Done("add_device"), a.outcome(ApplyItem.OWNER_SESSION))
        assertEquals(SessionSource.ADD_DEVICE, a.session?.source)
        assertFalse("mint" in r.node.calls || "claim" in r.node.calls, "nothing is made or claimed on this path")
        assertEquals("tok-joined", r.vm.takeCollectedSession()?.accessToken)
    }

    /**
     * CIRISClient#408: Eric's laptop joined, the app took the seat's session, and the owner's surface then
     * answered 401 ("Your devices are the owner's own surface"). The session is asked about first, again while
     * the node refuses it, and a session still refused is not handed to the app: the person signs in, told why.
     */
    @Test
    fun aJoinedSessionTheOwnersSurfaceRefusesIsNotKeptAndThePersonSignsIn() = runBlocking {
        val r = rig(hasAgent = false)
        r.node.ownerSurfaces = mutableListOf(OwnerSurface.REFUSED)
        r.vm.chooseIdentityPath(IdentityPath.EXISTING)
        r.vm.setAddDeviceContact("CIRIS-V3-OTHER")
        val a = r.applied()
        assertEquals(ItemOutcome.Done(), a.outcome(ApplyItem.JOIN))
        assertEquals(ItemOutcome.Failed(SetupApplyRunner.ADD_DEVICE_SIGN_IN_WITH_KEY, retryable = false), a.outcome(ApplyItem.OWNER_SESSION))
        assertNull(a.session, "no session that 401s is handed to the app")
        assertNull(r.vm.takeOwnerSession())
        assertEquals(1, r.node.dropped, "and this device stops sending it")
        assertTrue(r.node.calls.count { it == "owner-surface" } > 1, "asked again while it refused: ${r.node.calls}")
        // Login then says why, in one sentence, and not "sign in with the same credentials".
        assertEquals(SetupApplyRunner.ADD_DEVICE_SIGN_IN_WITH_KEY, joinedWithoutSessionNotice(a, null))
    }

    @Test
    fun onlyAJoinWithoutASessionPutsASentenceOnLogin() = runBlocking {
        val r = rig(hasAgent = false)
        r.node.claimAnswer = { throw RecordingSetupNode.refusal(409, "auth.claim.not_ready") }
        r.vm.answerLocalAdult(traces = false)
        assertNull(joinedWithoutSessionNotice(r.applied(), null), "a new ID keeps its own banner")
        val j = rig(hasAgent = false)
        j.vm.chooseIdentityPath(IdentityPath.EXISTING)
        j.vm.setAddDeviceContact("CIRIS-V3-OTHER")
        val a = j.applied()
        assertNull(joinedWithoutSessionNotice(a, a.session), "a join that kept its session goes straight in")
    }

    @Test
    fun aJoinedSessionTheNodeAcceptsAfterAMomentIsKept() = runBlocking {
        val r = rig(hasAgent = false)
        r.node.ownerSurfaces = mutableListOf(OwnerSurface.REFUSED, OwnerSurface.REFUSED, OwnerSurface.OPENS)
        r.vm.chooseIdentityPath(IdentityPath.EXISTING)
        r.vm.setAddDeviceContact("CIRIS-V3-OTHER")
        val a = r.applied()
        assertEquals(ItemOutcome.Done("add_device"), a.outcome(ApplyItem.OWNER_SESSION))
        assertEquals("tok-joined", r.vm.takeOwnerSession()?.accessToken)
        assertEquals(3, r.node.calls.count { it == "owner-surface" })
        assertEquals(0, r.node.dropped)
    }

    // csd-case: CSD-147 join=refused @CSD-083(mode=node)
    @Test
    fun aJoinThatEndsUnapprovedIsRefusedAndRetryable() = runBlocking {
        val r = rig(hasAgent = false)
        r.join.statusAnswer = { AddDeviceProgress(state = "denied") }
        r.vm.chooseIdentityPath(IdentityPath.EXISTING)
        r.vm.setAddDeviceContact("CIRIS-V3-OTHER")
        val a = r.applied()
        assertEquals(ItemOutcome.Refused("add_device.denied", null, retryable = true), a.outcome(ApplyItem.JOIN))
        assertEquals(ApplyPhase.STOPPED, a.phase)
    }

    @Test
    fun aSeatWithNoSessionToCollectSaysWhichAndNeverAsksToSetUpAgain() = runBlocking {
        for ((progress, expected) in listOf(
            AddDeviceProgress(state = "seated", nodeOwner = "owned_by_another", session = "unavailable") to SetupApplyRunner.ADD_DEVICE_SESSION_UNAVAILABLE,
            AddDeviceProgress(state = "seated", nodeOwner = "bound", session = "collected") to SetupApplyRunner.ADD_DEVICE_SIGN_IN_WITH_KEY,
        )) rig(hasAgent = false).let { r ->
            r.join.statusAnswer = { progress }
            r.vm.chooseIdentityPath(IdentityPath.EXISTING)
            r.vm.setAddDeviceContact("CIRIS-V3-OTHER")
            val a = r.applied()
            assertEquals(ItemOutcome.Done(), a.outcome(ApplyItem.JOIN))
            assertEquals(ItemOutcome.Failed(expected, retryable = false), a.outcome(ApplyItem.OWNER_SESSION))
        }
    }

    // ── The agent's request ────────────────────────────────────────────────────────────────────

    @Test
    fun theAgentsRequestIsBuiltFromTheChangeSet() {
        val build = SetupBuild(hasAgent = true, signInAlwaysRequired = false, nativeProviderSignIn = true)
        val hosted = SetupChanges(
            signIn = SignInChoice.Provider("google", "id-tok", "sub", "a@x", "Ada"),
            agent = AgentAnswers(wantsAssistant = true, llm = LlmAnswers(mode = LlmMode.HOSTED)),
            traces = TraceAnswers(share = true, beScored = false),
        )
        completeSetupRequest(build, hosted, "admin-pw").let {
            assertEquals("other", it.llm_provider)
            assertEquals("id-tok", it.llm_api_key)
            assertEquals("oauth_google_user", it.admin_username)
            assertNull(it.admin_password)
            assertEquals("sub", it.oauth_external_id)
            assertTrue("ciris_accord_metrics" in it.enabled_adapters)
            assertFalse(it.trace_analyze)
            assertFalse(it.run_without_ai)
        }
        val own = SetupChanges(
            signIn = SignInChoice.Local("ada", "pw-long-enough", "pw-long-enough"),
            agent = AgentAnswers(wantsAssistant = true, llm = LlmAnswers().onDevice()),
        )
        completeSetupRequest(build, own, "admin-pw").let {
            assertEquals(LOCAL_ON_DEVICE_PROVIDER_ID, it.llm_provider)
            assertEquals("", it.llm_api_key)
            assertEquals("ada", it.admin_username)
            assertEquals("pw-long-enough", it.admin_password)
            assertTrue("mobile_local_llm" in it.enabled_adapters)
            assertEquals(DEFAULT_TEMPLATE_ID, it.template_id)
        }
        completeSetupRequest(build, SetupChanges(agent = AgentAnswers(wantsAssistant = false)), "p").let {
            assertTrue(it.run_without_ai)
        }
    }

    @Test
    fun secretsAreNeverPrinted() {
        val c = SetupChanges(
            signIn = SignInChoice.Local("ada", "hunter2-hunter2", "hunter2-hunter2"),
            agent = AgentAnswers(llm = LlmAnswers(apiKey = "sk-secret")),
        )
        val p = SetupChanges(signIn = SignInChoice.Provider("google", "id-token-secret", "sub-secret", null, null))
        for (s in listOf(c.toString(), p.toString())) {
            for (secret in listOf("hunter2", "sk-secret", "id-token-secret", "sub-secret")) assertFalse(secret in s, "$secret in $s")
        }
    }
}
