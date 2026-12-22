package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.ValidateLlmRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * NEXT ON THE AI PROVIDER STEP RUNS THE CHECK (CIRISClient#600, CSD-083 `test`).
 *
 * CIRISAgent run 50665923035 (five platforms, a real provider) pressed Next with a key and sent 0 requests to
 * `/v1/setup/validate-llm`: a wrong key, or "a server I run" with nothing running, finished setup with an assistant that
 * could not answer. Next now asks the check and goes on only on a `valid` answer; every other answer is said at the step,
 * by its reason, and the step stays. The step gates on the presence of `reason`, never on the agent's version.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SetupLlmCheckTest {
    private val dispatcher = StandardTestDispatcher()
    private val made = mutableListOf<SetupViewModel>()

    @BeforeTest fun setUp() { Dispatchers.setMain(dispatcher) }

    // lint: test-scheduler-main -- stopViewModels runs before Main is reset; a cancelled check's resume queues on the test scheduler and never runs.
    @AfterTest fun tearDown() {
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private class Agent(var answer: suspend (ValidateLlmRequest) -> LlmValidationResult) {
        val asked = mutableListOf<ValidateLlmRequest>()
        val listed = mutableListOf<ValidateLlmRequest>()
        val validate: suspend (ValidateLlmRequest) -> LlmValidationResult = { r -> asked += r; answer(r) }
        val listModels: suspend (ValidateLlmRequest) -> CIRISApiClient.ModelListResult = { r ->
            listed += r
            CIRISApiClient.ModelListResult(listOf(ModelInfo(id = "gpt-4o-mini", displayName = "GPT-4o mini")), "live")
        }
    }

    /** A wizard on Your agent with the person's own provider answered: OpenAI and a key, or a server they run. */
    private fun onAgentStep(provider: String = "openai"): SetupViewModel {
        val vm = SetupViewModel(
            FakeCIRISApiClientForBilling(),
            hasAgent = true,
            nodeOverride = RecordingSetupNode(),
            addDeviceApiOverride = RecordingAddDevice(),
            setupOptionsOverride = RecordingOptions(null as SetupOptions?),
            deviceStore = { _, _ -> },
            nativeProviderSignIn = true,
        ).also { made += it }
        vm.useLocalSignIn()
        vm.goTo(WizardStep.AGENT)
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = true, llm = it.agent.llm.withProvider(provider))) }
        if (provider == "openai") vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(apiKey = "sk-test", model = "gpt-4o-mini"))) }
        assertEquals(emptyList(), vm.state.value.missing, "the step has every answer it needs")
        return vm
    }

    private fun answer(valid: Boolean, reason: String? = null, detail: String? = null, host: String? = null, error: String? = null) =
        LlmValidationResult(valid = valid, message = if (valid) "ok" else "failed", error = error, reason = reason, detail = detail, host = host)

    private fun TestScope.pressNext(vm: SetupViewModel, agent: Agent): Boolean {
        val moved = vm.nextOnAgent(agent.validate, agent.listModels)
        runCurrent()
        return moved
    }

    // csd-case: CSD-083 test=ok
    // csd-case: CSD-083 test.kind=valid
    @Test
    fun nextAsksTheCheckAndGoesOnOnAValidAnswer() = runTest(dispatcher) {
        val vm = onAgentStep()
        val agent = Agent { answer(valid = true, reason = "valid") }
        assertFalse(vm.nextOnAgent(agent.validate, agent.listModels), "Next does not move before the check answers")
        assertTrue(vm.state.value.reads.llmValidating, "the check is drawn as running")
        assertEquals(HOSTED_BOUND_S, vm.state.value.reads.llmCheckBoundS, "a hosted provider is checked within 10 s")
        advanceUntilIdle()
        assertEquals(WizardStep.REVIEW, vm.state.value.step, "a valid answer goes on by itself")
        assertEquals(1, agent.asked.size)
        assertEquals("gpt-4o-mini", agent.asked.single().model, "the check is of the model the person named")
        // The step went on, so the model list (read for a pick on the step) is not wanted, and is not read.
        assertEquals(0, agent.listed.size)
    }

    @Test
    fun testChecksAndMovesNothingThenNextGoesOnWithoutAskingAgain() = runTest(dispatcher) {
        val vm = onAgentStep()
        val agent = Agent { answer(valid = true, reason = "valid") }
        vm.testLlm(agent.validate, agent.listModels)
        advanceUntilIdle()
        assertEquals(WizardStep.AGENT, vm.state.value.step, "Test moves nothing")
        assertEquals(ReadStatus.OK, vm.state.value.reads.llmModelsRead, "the models are offered under the field")
        assertEquals(1, agent.listed.size, "the provider's models are read once after a valid key")
        assertTrue(pressNext(vm, agent), "a check that said valid for these answers lets Next go on at once")
        assertEquals(1, agent.asked.size)
    }

    // csd-case: CSD-083 test.kind=refused
    // csd-case: CSD-083 test.kind=refused:key_rejected
    // csd-case: CSD-083 test.kind=refused:not_reachable
    // csd-case: CSD-083 test.kind=refused:model_not_found
    // csd-case: CSD-083 test.kind=refused:rate_limited
    // csd-case: CSD-083 test.kind=refused:quota
    // csd-case: CSD-083 test.kind=refused:other
    @Test
    fun eachReasonIsSaidAtTheStepAndTheStepStays() = runTest(dispatcher) {
        for (reason in LlmCheckReason.entries) {
            val vm = onAgentStep()
            val agent = Agent { answer(valid = false, reason = reason.wire, detail = "provider says no", host = "api.example.com") }
            pressNext(vm, agent)
            advanceUntilIdle()
            val r = vm.state.value.reads.llmValidation!!
            assertEquals(WizardStep.AGENT, vm.state.value.step, "${reason.wire}: the step stays")
            assertEquals(reason, r.refusalReason(), reason.wire)
            assertTrue(r.answered, "${reason.wire} is an answer, not a missing one")
            assertEquals("mobile.setup_agent_check_${reason.wire}", reason.textKey)
            assertEquals("provider says no", r.detailLine(), "the provider's own words are drawn under the reason")
            assertEquals(0, agent.listed.size, "no model list for a key that did not pass")
        }
        // The host `not_reachable` names, as it came.
        val vm = onAgentStep("local")
        val agent = Agent { answer(valid = false, reason = "not_reachable", host = "127.0.0.1:11434", detail = "no answer in 30 s") }
        pressNext(vm, agent)
        assertEquals(OWN_SERVER_BOUND_S, vm.state.value.reads.llmCheckBoundS, "a server the person runs is given 30 s")
        advanceUntilIdle()
        assertEquals("127.0.0.1:11434", vm.state.value.reads.llmValidation!!.host)
    }

    /** An agent that sends no `reason` is read as before: never by its version. */
    @Test
    fun anAnswerWithNoReasonIsReadAsBefore() = runTest(dispatcher) {
        val vm = onAgentStep()
        pressNext(vm, Agent { answer(valid = false, error = "Incorrect API key provided") })
        advanceUntilIdle()
        val r = vm.state.value.reads.llmValidation!!
        assertEquals(LlmCheckReason.OTHER, r.refusalReason(), "false with no reason is the general reason")
        assertEquals("Incorrect API key provided", r.detailLine(), "its `error` is the detail")
        assertEquals(WizardStep.AGENT, vm.state.value.step)

        val ok = onAgentStep()
        pressNext(ok, Agent { answer(valid = true) })
        advanceUntilIdle()
        assertEquals(WizardStep.REVIEW, ok.state.value.step, "true with no reason goes on")
        // An id this client does not know is the general reason, not a pass.
        assertEquals(LlmCheckReason.OTHER, answer(valid = false, reason = "brand_new").refusalReason())
    }

    // csd-case: CSD-083 test=failed
    @Test
    fun noAnswerWithinTheBoundIsSaidApartFromARefusal() = runTest(dispatcher) {
        val vm = onAgentStep()
        pressNext(vm, Agent { awaitCancellation() })
        advanceTimeBy((HOSTED_BOUND_S + LLM_CHECK_MARGIN_S) * 1_000L - 1)
        runCurrent()
        assertTrue(vm.state.value.reads.llmValidating, "still waiting inside the bound")
        advanceTimeBy(2)
        runCurrent()
        val r = vm.state.value.reads.llmValidation!!
        assertFalse(r.answered, "no answer is its own state")
        assertFalse(r.passes)
        assertFalse(vm.state.value.reads.llmValidating)
        assertEquals(WizardStep.AGENT, vm.state.value.step)
    }

    @Test
    fun stopWaitingLetsTheCheckGoAndMovesNothing() = runTest(dispatcher) {
        val vm = onAgentStep()
        val agent = Agent { delay(5_000); answer(valid = true, reason = "valid") }
        pressNext(vm, agent)
        assertTrue(vm.state.value.reads.llmValidating)
        assertFalse(pressNext(vm, agent), "Next does nothing more while the check runs")
        assertEquals(1, agent.asked.size, "one check at a time")
        vm.stopLlmCheck()
        advanceUntilIdle()
        assertFalse(vm.state.value.reads.llmValidating)
        assertNull(vm.state.value.reads.llmValidation)
        assertEquals(WizardStep.AGENT, vm.state.value.step, "the stopped check's answer moves nothing")
    }

    @Test
    fun aChangedAnswerLetsTheCheckGo() = runTest(dispatcher) {
        val vm = onAgentStep()
        val agent = Agent { answer(valid = true, reason = "valid") }
        vm.testLlm(agent.validate, agent.listModels)
        advanceUntilIdle()
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(apiKey = "sk-other"))) }
        assertNull(vm.state.value.reads.llmValidation, "a new key is checked again")
        assertFalse(pressNext(vm, agent), "Next asks again")
        advanceUntilIdle()
        assertEquals(2, agent.asked.size)
        assertEquals(WizardStep.REVIEW, vm.state.value.step)
    }

    /** Run without AI stays the way through, and hosted AI is not the person's provider to check. */
    @Test
    fun noAssistantGoesOnWithNoCheck() = runTest(dispatcher) {
        val vm = onAgentStep()
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }
        val agent = Agent { answer(valid = false, reason = "key_rejected") }
        assertTrue(pressNext(vm, agent))
        assertEquals(0, agent.asked.size)
        assertEquals(WizardStep.REVIEW, vm.state.value.step)
    }

    /**
     * Harness run 50896525601: Next sent `model: None`, which the agent refuses without a call and will not guess. A
     * provider with a key now reads its models once the key is typed, the provider's own recommended model fills the
     * empty field where the person sees it, and Next waits for a model.
     */
    @Test
    fun aModelIsInTheFieldBeforeNextRunsTheCheck() = runTest(dispatcher) {
        val vm = onAgentStep()
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(model = ""))) }
        assertEquals(listOf(SetupAnswer.LLM_MODEL), vm.state.value.missing, "a blank model is a missing answer")
        val agent = Agent { answer(valid = true, reason = "valid") }
        assertFalse(pressNext(vm, agent), "Next marks the model field and stays")
        assertEquals(0, agent.asked.size, "no check is sent without a model")
        assertTrue(vm.state.value.markMissing)
        // The key is typed: the provider's models are read, and its recommended one fills the field.
        val listed = mutableListOf<ValidateLlmRequest>()
        vm.readProviderModels { r ->
            listed += r
            CIRISApiClient.ModelListResult(
                listOf(ModelInfo("gpt-4o", "GPT-4o"), ModelInfo("gpt-4o-mini", "GPT-4o mini", cirisRecommended = true)), "live")
        }
        advanceUntilIdle()
        assertEquals(1, listed.size, "the list is read once the key is typed, before any check")
        assertEquals("gpt-4o-mini", vm.state.value.changes.agent.llm.model, "the recommended model, in the field")
        assertEquals(ReadStatus.OK, vm.state.value.reads.llmModelsRead, "a model filled in keeps the list")
        pressNext(vm, agent)
        advanceUntilIdle()
        assertEquals(WizardStep.REVIEW, vm.state.value.step)
        assertEquals("gpt-4o-mini", agent.asked.single().model, "the check is of the model the field shows")
    }

    /**
     * "Another provider" (CSD-083 `other_provider`) is the agent's `other`: an OpenAI-compatible endpoint the person names.
     * The agent sends the key to the address it is given and, with none, to OpenAI's, and `other` is not keyless, so Next
     * waits for both, and the check sends the provider, the address, the model and the key (an OpenRouter run's way in).
     */
    @Test
    fun anotherProviderSendsItsAddressModelAndKeyToTheCheck() = runTest(dispatcher) {
        val vm = onAgentStep()
        vm.edit { it.copy(agent = it.agent.copy(llm = LlmAnswers().withProvider(OTHER_PROVIDER_ID))) }
        assertEquals(listOf(SetupAnswer.LLM_API_KEY), vm.state.value.missing, "`other` needs a key")
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(apiKey = "sk-or-test"))) }
        assertEquals(listOf(SetupAnswer.LLM_BASE_URL), vm.state.value.missing, "`other` needs an address")
        val agent = Agent { answer(valid = true, reason = "valid") }
        assertFalse(pressNext(vm, agent), "Next marks the address field and stays")
        assertEquals(0, agent.asked.size, "no check is sent without an address: the key would go to OpenAI")
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(baseUrl = "https://openrouter.ai/api/v1"))) }
        assertEquals(listOf(SetupAnswer.LLM_MODEL), vm.state.value.missing)
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(model = "qwen/qwen3.6-35b-a3b"))) }
        assertEquals(emptyList(), vm.state.value.missing)
        pressNext(vm, agent)
        advanceUntilIdle()
        assertEquals(WizardStep.REVIEW, vm.state.value.step)
        val sent = agent.asked.single()
        assertEquals("other", sent.provider)
        assertEquals("https://openrouter.ai/api/v1", sent.base_url)
        assertEquals("qwen/qwen3.6-35b-a3b", sent.model)
        assertEquals("sk-or-test", sent.api_key)
    }

    @Test
    fun anotherProviderWithNoKeyIsNeverChecked() = runTest(dispatcher) {
        val vm = onAgentStep()
        vm.edit {
            it.copy(agent = it.agent.copy(llm = LlmAnswers().withProvider(OTHER_PROVIDER_ID)
                .copy(baseUrl = "https://openrouter.ai/api/v1", model = "qwen/qwen3.6-35b-a3b")))
        }
        assertEquals(listOf(SetupAnswer.LLM_API_KEY), vm.state.value.missing, "`other` is not keyless")
        val agent = Agent { answer(valid = true, reason = "valid") }
        assertFalse(pressNext(vm, agent))
        advanceUntilIdle()
        assertEquals(0, agent.asked.size, "no check is sent without a key")
        assertEquals(WizardStep.AGENT, vm.state.value.step)
    }

    /** list-models with a wrong key answers a saved list (`source: static`, CIRISAgent#1484): never proof of the key. */
    @Test
    fun aSavedListThenARejectedKeyIsSaidAsARejectedKey() = runTest(dispatcher) {
        val vm = onAgentStep()
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(apiKey = "sk-wrong", model = ""))) }
        vm.readProviderModels {
            CIRISApiClient.ModelListResult(listOf(ModelInfo("gpt-4o", "GPT-4o")), "static",
                "Live query failed: 401. Showing cached model data.")
        }
        advanceUntilIdle()
        assertEquals(ReadStatus.OK, vm.state.value.reads.llmModelsRead, "the saved list is offered, and says so")
        assertFalse(vm.state.value.reads.llmModels!!.isLive)
        assertEquals("", vm.state.value.changes.agent.llm.model, "a saved list fills nothing in by itself")
        vm.pickModel("gpt-4o")
        val agent = Agent { answer(valid = false, reason = "key_rejected", detail = "Incorrect API key provided") }
        pressNext(vm, agent)
        advanceUntilIdle()
        assertEquals(WizardStep.AGENT, vm.state.value.step, "only the check says whether the key works")
        val r = vm.state.value.reads.llmValidation!!
        assertEquals(LlmCheckReason.KEY_REJECTED, r.refusalReason())
        assertEquals("mobile.setup_agent_check_key_rejected", r.refusalReason()!!.lineKey(vm.state.value.changes.agent.llm))
    }

    @Test
    fun aListThatCannotBeReadLeavesTheFieldToType() = runTest(dispatcher) {
        val vm = onAgentStep()
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(model = ""))) }
        vm.readProviderModels { CIRISApiClient.ModelListResult(emptyList(), "error", "HTTP 500") }
        advanceUntilIdle()
        assertEquals(ReadStatus.FAILED, vm.state.value.reads.llmModelsRead, "said at the step")
        assertEquals(listOf(SetupAnswer.LLM_MODEL), vm.state.value.missing, "the person types one")
    }

    /** The agent's answers to a missing key and a missing model come with no call; the step asks for the field. */
    @Test
    fun aMissingKeyOrModelIsAskedForNotCalledRefused() {
        val blankKey = LlmAnswers(provider = "openai", apiKey = "", model = "gpt-4o")
        val blankModel = LlmAnswers(provider = "openai", apiKey = "sk", model = "")
        assertEquals("mobile.setup_agent_check_key_missing", LlmCheckReason.KEY_REJECTED.lineKey(blankKey))
        assertEquals("mobile.setup_agent_check_model_missing", LlmCheckReason.MODEL_NOT_FOUND.lineKey(blankModel))
        assertEquals("mobile.setup_agent_check_model_not_found", LlmCheckReason.MODEL_NOT_FOUND.lineKey(blankKey))
    }

    /** The agent's `bound_s` is the wait the step draws for the next check; `waited_s` is said with no answer. */
    @Test
    fun theWaitFollowsTheAgentsBound() = runTest(dispatcher) {
        val vm = onAgentStep("local")
        val agent = Agent { answer(valid = false, reason = "not_reachable", host = "127.0.0.1:9").copy(boundS = 20, waitedS = 0) }
        pressNext(vm, agent)
        assertEquals(OWN_SERVER_BOUND_S, vm.state.value.reads.llmCheckBoundS, "before any answer, the agreed 30 s")
        advanceUntilIdle()
        assertEquals("127.0.0.1:9", vm.state.value.reads.llmValidation!!.host, "a closed port is said with its host")
        pressNext(vm, agent)
        assertEquals(20, vm.state.value.reads.llmCheckBoundS, "the agent's own bound from then on")
        advanceUntilIdle()
    }

    @Test
    fun theBoundIsThirtySecondsForAServerThePersonRuns() {
        assertEquals(OWN_SERVER_BOUND_S, llmCheckBoundSeconds(LlmAnswers(provider = "local")))
        assertEquals(OWN_SERVER_BOUND_S, llmCheckBoundSeconds(LlmAnswers(provider = "openai_compatible", baseUrl = "http://192.168.1.20:8000/v1")))
        assertEquals(HOSTED_BOUND_S, llmCheckBoundSeconds(LlmAnswers(provider = "openai_compatible", baseUrl = "https://api.together.xyz/v1")))
        assertEquals(HOSTED_BOUND_S, llmCheckBoundSeconds(LlmAnswers(provider = "anthropic")))
    }
}
