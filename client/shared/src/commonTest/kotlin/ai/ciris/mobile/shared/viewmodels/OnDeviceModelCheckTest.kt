package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.SetupOptions
import ai.ciris.mobile.shared.models.ValidateLlmRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The model on this device is checked by the AI assistant, as every other one is: the app gives no answer of its own (CSD-083 `test`). */
@OptIn(ExperimentalCoroutinesApi::class)
class OnDeviceModelCheckTest {
    private val dispatcher = StandardTestDispatcher()
    private val made = mutableListOf<SetupViewModel>()
    private val asked = mutableListOf<ValidateLlmRequest>()
    private val listed = mutableListOf<ValidateLlmRequest>()
    private val listModels: suspend (ValidateLlmRequest) -> CIRISApiClient.ModelListResult = { r ->
        listed += r
        CIRISApiClient.ModelListResult(emptyList(), "live")
    }

    @BeforeTest fun setUp() { Dispatchers.setMain(dispatcher) }

    // lint: test-scheduler-main -- stopViewModels runs before Main is reset; a cancelled check's resume queues on the test scheduler and never runs.
    @AfterTest fun tearDown() {
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private fun answering(answer: suspend () -> LlmValidationResult): suspend (ValidateLlmRequest) -> LlmValidationResult = { r -> asked += r; answer() }

    private fun onAgentStep(): SetupViewModel {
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
        vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = true, llm = it.agent.llm.onDevice())) }
        assertEquals(emptyList(), vm.state.value.missing, "the step has every answer it needs")
        return vm
    }

    @Test
    fun testAsksTheAssistantOnceAndSaysWhatItAnswered() = runTest(dispatcher) {
        val vm = onAgentStep()
        vm.testLlm(answering { LlmValidationResult(valid = true, message = "On-device inference", reason = "valid") }, listModels)
        assertNull(vm.state.value.reads.llmValidation, "nothing is said before the assistant answers")
        advanceUntilIdle()
        assertEquals(listOf("mobile_local"), asked.map { it.provider }, "one check, of this provider")
        assertTrue(vm.state.value.reads.llmValidation!!.passes)
        assertEquals(WizardStep.AGENT, vm.state.value.step, "Test moves nothing")
        assertEquals(emptyList(), listed, "the step draws no model field for it, so no list is read")

        assertTrue(vm.nextOnAgent(answering { error("asked again") }, listModels), "that yes lets Next go on at once")
        assertEquals(1, asked.size)
    }

    @Test
    fun nextStaysOnTheStepWhenTheAssistantSaysNoOrNothing() = runTest(dispatcher) {
        val no = onAgentStep()
        assertFalse(no.nextOnAgent(answering { LlmValidationResult(valid = false, message = "failed", reason = "other", detail = "no model is loaded") }, listModels))
        advanceUntilIdle()
        assertEquals(WizardStep.AGENT, no.state.value.step)
        assertEquals("no model is loaded", no.state.value.reads.llmValidation!!.detailLine(), "the assistant's own words are drawn")

        val silent = onAgentStep()
        assertFalse(silent.nextOnAgent(answering { awaitCancellation() }, listModels))
        advanceUntilIdle()
        assertEquals(WizardStep.AGENT, silent.state.value.step)
        assertFalse(silent.state.value.reads.llmValidation!!.answered, "no answer is said as none")
        assertFalse(silent.state.value.reads.llmValidation!!.passes)

        val yes = onAgentStep()
        assertFalse(yes.nextOnAgent(answering { LlmValidationResult(valid = true, message = "ok", reason = "valid") }, listModels))
        advanceUntilIdle()
        assertEquals(WizardStep.REVIEW, yes.state.value.step, "and only a yes goes on")
        assertEquals(3, asked.size, "one check for each press")
    }
}
