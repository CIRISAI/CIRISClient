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

    /** The agent refuses a blank model ("No model selected"): the step reads the provider's list for a pick. */
    @Test
    fun aBlankModelIsRefusedAndTheProvidersListIsOffered() = runTest(dispatcher) {
        val vm = onAgentStep()
        vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(model = ""))) }
        val agent = Agent { answer(valid = false, error = "Select a model before validating.") }
        pressNext(vm, agent)
        advanceUntilIdle()
        assertEquals(WizardStep.AGENT, vm.state.value.step)
        assertEquals(1, agent.listed.size, "the list is read so the person can pick")
        vm.pickModel("gpt-4o-mini")
        assertEquals(ReadStatus.OK, vm.state.value.reads.llmModelsRead, "a picked model keeps the provider's list")
        agent.answer = { answer(valid = true, reason = "valid") }
        pressNext(vm, agent)
        advanceUntilIdle()
        assertEquals(WizardStep.REVIEW, vm.state.value.step)
        assertEquals("gpt-4o-mini", agent.asked.last().model)
    }

    @Test
    fun theBoundIsThirtySecondsForAServerThePersonRuns() {
        assertEquals(OWN_SERVER_BOUND_S, llmCheckBoundSeconds(LlmAnswers(provider = "local")))
        assertEquals(OWN_SERVER_BOUND_S, llmCheckBoundSeconds(LlmAnswers(provider = "openai_compatible", baseUrl = "http://192.168.1.20:8000/v1")))
        assertEquals(HOSTED_BOUND_S, llmCheckBoundSeconds(LlmAnswers(provider = "openai_compatible", baseUrl = "https://api.together.xyz/v1")))
        assertEquals(HOSTED_BOUND_S, llmCheckBoundSeconds(LlmAnswers(provider = "anthropic")))
    }
}
