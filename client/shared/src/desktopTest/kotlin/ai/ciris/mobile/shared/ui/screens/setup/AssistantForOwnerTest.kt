package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ApplyItem.AGENT_SETUP
import ai.ciris.mobile.shared.viewmodels.AssistantSetupDue
import ai.ciris.mobile.shared.viewmodels.IdentityPath
import ai.ciris.mobile.shared.viewmodels.OTHER_PROVIDER_ID
import ai.ciris.mobile.shared.viewmodels.SetupCompletionResult
import ai.ciris.mobile.shared.viewmodels.TraceAnswers
import ai.ciris.mobile.shared.viewmodels.WizardStep
import ai.ciris.mobile.shared.viewmodels.withProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The signed-in owner of a device sets up its AI assistant (CIRISClient#743): the assistant's own steps and nothing else.
 * Before, the whole first run opened, and its end was "sign in as its owner" without the assistant's setup being sent.
 */
class AssistantForOwnerTest {
    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    /** On a device whose app runs without an assistant ([SetupMode.NODE]): the steps are there because the owner opened them. */
    private fun owner(run: SetupCase.() -> Unit) = SetupCase(SetupMode.NODE).use {
        it.vm.setName("somebody else's half-typed name")
        it.vm.beginForOwner()
        it.frames(30)
        it.run()
    }

    private fun SetupCase.answered(traces: TraceAnswers = TraceAnswers()) {
        vm.edit { c ->
            c.copy(traces = traces, agent = c.agent.copy(llm = c.agent.llm.withProvider(OTHER_PROVIDER_ID).copy(apiKey = "k", baseUrl = "https://ai.example/v1", model = "m")))
        }
        vm.goTo(WizardStep.REVIEW)
        frames(30)
    }

    private fun SetupCase.ended() = until("it ends") { opened.isNotEmpty() || drawn(SetupCase.OPEN) }

    @Test
    fun itOpensOnTheAssistantAndBackLeavesWithNothingSent() = owner {
        assertEquals(listOf(WizardStep.AGENT, WizardStep.REVIEW), vm.state.value.steps)
        assertTrue(tags().any { it.startsWith("step_setup_agent") }, "${tags()}")
        assertFalse(tags().any { it.startsWith(SetupTags.WANT) }, "that they want one is why they are here")
        assertEquals("", vm.state.value.changes.name, "nothing of an earlier run is left")
        press("step_setup_agent__back.agent")
        assertEquals(1, left)
        assertEquals(emptyList(), calls, "nothing was asked and nothing was sent")
    }

    @Test
    fun reviewNamesTheAssistantAndWhatStaysAndApplySendsItsSetupAlone() = owner {
        answered()
        assertTrue(drawn(SetupTags.UNCHANGED), "${tags()}")
        for (gone in listOf("name", "sign_in", "age", "require_sign_in", "visibility")) assertFalse(tags().any { it.contains(SetupTags.REVIEW) && it.endsWith(".$gone") }, gone)
        assertEquals(listOf(AGENT_SETUP), vm.state.value.applyPreview)
        apply()
        ended()
        assertEquals(listOf("complete"), calls, "no CIRIS ID, no claim, no owner asked for, no age, no sign-in")
        val sent = node.lastRequest!!
        assertEquals(listOf("other", "k", "https://ai.example/v1", "m"), listOf(sent.llm_provider, sent.llm_api_key, sent.llm_base_url, sent.llm_model))
        assertFalse(sent.run_without_ai)
        assertEquals(null, sent.admin_password)
        assertEquals(listOf(null), opened.toList(), "the app goes on with the session it has")
        assertFalse(drawn(SetupTags.OWNER_SIGN_IN))
    }

    @Test
    fun tracesAreSwitchedOnOnlyWhereTheAnswerWasYes() {
        owner { answered(TraceAnswers(share = false)); apply(); ended(); assertEquals(listOf("complete"), calls) }
        owner { answered(TraceAnswers(share = true)); apply(); ended(); assertEquals(listOf("capture", "complete"), sent) }
    }

    /** The device's own setup is over, so after no answer the assistant is asked, and the request isn't sent again. */
    @Test
    fun aSetupWithoutAnAnswerIsReadBackFromTheAssistant() {
        for ((waits, line) in listOf(true to "failed", null to "failed", false to "done")) owner {
            node.complete = { SetupCompletionResult(success = false, message = "", error = "timeout") }
            node.assistantWaits = { waits }
            answered()
            apply()
            ended()
            assertEquals(line, text("${SetupTags.APPLY}__flag.agent_setup"), "waits for its setup: $waits; ${tags()}")
            assertEquals(listOf("complete", "assistant-state"), calls, "$waits")
        }
    }

    @Test
    fun aRefusedSetupIsSaidOnItsLineAndLeadsToNoSignIn() = owner {
        node.complete = { SetupCompletionResult(success = false, message = "", error = "x", status = 400, refusal = "bad") }
        answered()
        apply()
        ended()
        assertEquals("failed", text("${SetupTags.APPLY}__flag.agent_setup"))
        assertEquals(listOf("complete"), calls)
        assertFalse(drawn(SetupTags.OWNER_SIGN_IN))
    }

    @Test
    fun theNextRunOfTheWizardIsAFirstRunAgain() = owner {
        vm.resetState()
        assertEquals(IdentityPath.NEW, vm.state.value.changes.path)
        assertEquals(WizardStep.YOU, vm.state.value.step)
        assertFalse(vm.state.value.build.hasAgent)
    }

    /** One yes is kept over the restart, and nothing else. */
    @Test
    fun theMarkIsAYesAndGoes() = runBlocking {
        val kept = mutableListOf<String?>(null)
        val due = AssistantSetupDue({ kept.last() }, { kept += it })
        assertFalse(due.isDue())
        due.ask()
        assertTrue(due.isDue())
        due.done()
        assertFalse(due.isDue())
        assertEquals(listOf(null, "yes", null), kept.toList())
    }
}
