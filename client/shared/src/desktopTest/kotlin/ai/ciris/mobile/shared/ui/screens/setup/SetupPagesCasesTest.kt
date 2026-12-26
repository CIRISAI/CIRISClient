package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.models.CommunicationAdapter
import ai.ciris.mobile.shared.models.ConsentDisclosure
import ai.ciris.mobile.shared.models.ConsentGrantDisclosure
import ai.ciris.mobile.shared.models.DisclosureString
import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.english
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.noAnswer
import ai.ciris.mobile.shared.viewmodels.SignInChoice
import ai.ciris.mobile.shared.viewmodels.WizardStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The pages of setup (CSD-083) when a read they stand on failed or came back, and when the person's sign-in did not finish. */
class SetupPagesCasesTest {

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private fun next(step: String) = "step_setup_${step}__next.$step"

    // csd-case: CSD-083 signin_read=failed
    @Test
    fun without_an_answer_about_sign_in_the_local_form_is_there_by_itself_and_leads_on() {
        for (phone in listOf(false, true)) for ((case, read) in listOf<Pair<String, () -> SigninState?>>("no answer" to { null }, "the read broke" to { noAnswer() })) {
            SetupCase(nativeProvider = phone).use { c ->
                val at = "a phone's own sign-in: $phone, $case"
                c.node.signin = read
                c.open()
                c.press("${SetupTags.AGE}.adult")
                for (offer in listOf(SetupTags.PROVIDER_SIGNIN, SetupTags.PROVIDER_SIGNIN_WEB, SetupTags.USE_PROVIDER, SetupTags.USE_LOCAL)) {
                    assertFalse(c.drawn(offer), "$at: $offer is not offered, nobody said this device takes it")
                }
                c.type(SetupTags.NAME, "Ada Lovelace")
                c.type(SetupTags.USERNAME, "ada")
                c.type(SetupTags.PASSWORD, "correct-horse")
                c.type(SetupTags.CONFIRM, "correct-horse")
                c.press(next("you"))
                assertTrue(c.drawn("step_setup_secure.secure"), "$at: the form is enough to go on: ${c.tags()}")
                assertEquals<SignInChoice>(SignInChoice.Local("ada", "correct-horse", "correct-horse"), c.vm.state.value.changes.signIn, at)
                assertEquals(emptyList(), c.sent, "$at: nothing is sent yet")
            }
        }
    }

    // csd-case: CSD-083 signin_flow=refused
    // csd-case: CSD-083 signin_flow=failed
    @Test
    fun a_sign_in_the_person_cancelled_says_nothing_one_that_failed_says_so_and_both_can_be_tried_again() =
        SetupCase(nativeProvider = true).use { c ->
            val failed = english("mobile.setup_you_signin_failed")
            lateinit var answer: (ProviderSignInResult) -> Unit
            c.onProvider = { answer = it }
            fun ended(case: String, sentence: String?) {
                assertEquals(sentence, c.text(SetupTags.SIGNIN_ERROR), "$case: what is said")
                assertEquals(if (sentence == null) 0 else 1, c.words().count { it == failed }, "$case: said once, or not at all")
                assertTrue(c.pressable(SetupTags.PROVIDER_SIGNIN), "$case: the button is there again")
                assertTrue(c.pressable(SetupTags.USE_LOCAL), "$case: and so is the way without it")
                assertFalse(c.drawn(SetupTags.SIGNED_IN), "$case: nobody is signed in")
                assertEquals<SignInChoice>(SignInChoice.None, c.vm.state.value.changes.signIn, "$case: nothing is kept")
            }
            c.open()
            c.press("${SetupTags.AGE}.adult")
            c.press(SetupTags.PROVIDER_SIGNIN)
            assertFalse(c.pressable(SetupTags.PROVIDER_SIGNIN), "one sign-in at a time")
            answer(ProviderSignInResult.Cancelled)
            c.frames()
            ended("cancelled", sentence = null)

            c.press(SetupTags.PROVIDER_SIGNIN)
            answer(ProviderSignInResult.Failed(failed))
            c.frames()
            ended("failed", sentence = failed)

            // The next press lets go of the sentence at once, and a cancel doesn't bring it back.
            c.press(SetupTags.PROVIDER_SIGNIN)
            assertFalse(c.drawn(SetupTags.SIGNIN_ERROR), "a new try starts without the old sentence")
            answer(ProviderSignInResult.Cancelled)
            c.frames()
            ended("cancelled after a failure", sentence = null)

            c.press(SetupTags.PROVIDER_SIGNIN)
            c.holdProvider()
            answer(ProviderSignInResult.Held)
            c.frames()
            assertTrue(c.drawn(SetupTags.SIGNED_IN), "a later try can still succeed")
            assertEquals("Ada Lovelace", c.text(SetupTags.NAME))
            assertFalse(c.drawn(SetupTags.SIGNIN_ERROR))
            assertEquals(emptyList(), c.sent, "nothing reaches the node for any of them")
        }

    // csd-case: CSD-083 options=failed
    @Test
    fun privacy_choices_the_node_did_not_give_are_not_made_up_and_can_be_asked_for_again() {
        for (mode in SetupMode.entries) SetupCase(mode).use { c ->
            val given = c.options.options
            val sorry = english("mobile.setup_privacy_error")
            c.options.options = null
            c.open()
            c.press("${SetupTags.AGE}.adult")
            c.vm.goTo(WizardStep.PRIVATE)
            c.frames()
            assertFalse(c.drawn(SetupTags.PRIVACY_RETRY), "$mode: closed, Advanced asks for nothing")
            c.press(SetupTags.PRIVATE_ADVANCED)
            fun notRead(case: String) {
                assertFalse(c.drawn(SetupTags.SHAPING), "$mode, $case: no choice the node didn't offer")
                assertFalse(c.drawn(SetupTags.RELAY), "$mode, $case: no choice the node didn't offer")
                assertEquals(1, c.words().count { it == sorry }, "$mode, $case: that they couldn't be loaded is said, once")
                assertTrue(c.drawn(SetupTags.LOCATION), "$mode, $case: what is kept on this device needs no answer")
                assertTrue(c.pressable(SetupTags.PRIVACY_RETRY), "$mode, $case: they can be asked for again")
            }
            notRead("not read")
            var asked = c.options.reads
            c.press(SetupTags.PRIVACY_RETRY)
            assertEquals(++asked, c.options.reads, "$mode: Try again asks the node")
            notRead("not read the second time either")

            c.options.options = given
            c.press(SetupTags.PRIVACY_RETRY)
            assertEquals(++asked, c.options.reads, "$mode: Try again asks the node")
            assertTrue(c.drawn(SetupTags.SHAPING), "$mode: the node's choices are drawn once it gave them: ${c.tags()}")
            assertTrue(c.drawn(SetupTags.RELAY), "$mode: the node's choices are drawn once it gave them")
            assertFalse(c.drawn(SetupTags.PRIVACY_RETRY), "$mode: nothing left to try again")
            assertFalse(sorry in c.words(), "$mode: and nothing left to be sorry for")
        }
    }

    // csd-case: CSD-083 disclosure=ok
    // csd-case: CSD-083 disclosure=failed
    @Test
    fun sharing_traces_is_asked_where_the_node_names_that_grant_or_did_not_say() {
        for ((case, read, asked) in listOf<Triple<String, suspend () -> ConsentDisclosure, Boolean>>(
            Triple("the grant is named", { disclosure("analyze", "replication") }, true),
            Triple("the grant isn't named", { disclosure("analyze") }, false),
            Triple("no answer", { noAnswer() }, true),
        )) for (mode in SetupMode.entries) SetupCase(mode, disclosure = read).use { c ->
            val question = SetupTags.traces(onAgent = mode.hasAgent)
            c.open()
            c.press("${SetupTags.AGE}.adult")
            c.vm.goTo(if (mode.hasAgent) WizardStep.AGENT else WizardStep.PRIVATE)
            c.frames()
            if (!mode.hasAgent) c.press(SetupTags.PRIVATE_ADVANCED)
            assertEquals(asked, c.drawn(question), "$mode, $case: the question")
            assertEquals(asked, english("mobile.setup_traces_question") in c.words(), "$mode, $case: its words")
            if (asked) {
                assertEquals("", c.text(question).orEmpty(), "$mode, $case: nobody answered it for the person")
                c.press("$question.yes")
                assertEquals("yes", c.text(question), "$mode, $case: the person answers it")
                // A device without an assistant has one key, and a key never scores itself: nobody is asked there.
                assertEquals(mode.hasAgent, english("mobile.setup_traces_scored") in c.words(), "$mode, $case: having them scored is asked where there is an assistant")
            }
            c.vm.goTo(WizardStep.REVIEW)
            c.frames()
            assertEquals(asked, c.drawn("${SetupTags.REVIEW}.traces"), "$mode, $case: Review lists an answer only to a question that was asked")
        }
    }

    // csd-case: CSD-083 adapters=ok
    // csd-case: CSD-083 adapters=failed
    @Test
    fun the_assistants_features_are_the_ones_it_named_and_a_read_that_failed_is_not_none() {
        val door = CommunicationAdapter("api", "REST API", "Always on")
        val none = english("mobile.setup_adapters_empty")
        val sorry = english("mobile.setup_adapters_error")
        for ((case, read, drawn) in listOf<Triple<String, suspend () -> List<CommunicationAdapter>, Pair<List<String>, String?>>>(
            Triple(
                "two features",
                { listOf(door, CommunicationAdapter("discord", "Discord", "Chat on Discord"), CommunicationAdapter("home_assistant", "Home Assistant", "Your home", enabled_by_default = true)) },
                listOf("discord", "home_assistant") to null,
            ),
            Triple("only its own way in", { listOf(door) }, emptyList<String>() to none),
            Triple("no answer", { noAnswer() }, emptyList<String>() to sorry),
        )) SetupCase(SetupMode.AGENT, adapters = read).use { c ->
            fun chips() = c.tags().filter { it.startsWith("${SetupTags.ADAPTERS}.") }.map { it.substringAfterLast('.') }
            c.open()
            c.press("${SetupTags.AGE}.adult")
            c.vm.goTo(WizardStep.AGENT)
            c.frames()
            assertEquals(emptyList(), chips(), "$case: Advanced is closed")
            c.press(SetupTags.AGENT_ADVANCED)
            assertEquals(drawn.first, chips(), "$case: a chip for each, and none for its own way in")
            assertEquals(listOfNotNull(drawn.second), c.words().filter { it == none || it == sorry }, "$case: what is said when there is no chip")
            if (drawn.first.isNotEmpty()) {
                assertEquals(setOf("api", "home_assistant"), c.vm.state.value.changes.agent.enabledAdapterIds, "$case: what it turns on by itself is on")
                c.press("${SetupTags.ADAPTERS}.discord")
                assertEquals(setOf("api", "home_assistant", "discord"), c.vm.state.value.changes.agent.enabledAdapterIds, "$case: a press turns one on")
            }
            // None of it is needed to go on.
            c.press("${SetupTags.WANT}.no")
            c.press(next("agent"))
            assertTrue(c.drawn("step_setup_review.review"), "$case: the step goes on: ${c.tags()}")
        }
    }

    /** The server says it to the first run only, and says nothing of who released it. */
    @Test
    fun aReleasedDeviceSaysSoOnTheFirstStepAndAnotherOneDoesNot() {
        for (mode in SetupMode.entries) {
            SetupCase(mode).use { c -> c.open(); assertFalse(c.drawn(SetupTags.RELEASED), "$mode") }
            SetupCase(mode).use { c ->
                c.node.released = { true }
                c.open()
                assertEquals(english("mobile.setup_you_released"), c.text(SetupTags.RELEASED), "$mode")
                c.press("${SetupTags.AGE}.adult")
                assertTrue(c.drawn("step_setup_you.you"), "$mode: it is a note; the step goes on as always")
            }
        }
    }

    /** Setup asks none of an adapter's own questions, so it says which chosen one still has some. */
    @Test
    fun a_chosen_feature_with_questions_of_its_own_says_that_they_come_after_setup() {
        val offered = listOf(
            CommunicationAdapter("discord", "Discord", "Chat on Discord", requires_config = true),
            CommunicationAdapter("weather", "Weather", "The weather", enabled_by_default = true),
        )
        SetupCase(SetupMode.AGENT, adapters = { offered }).use { c ->
            c.open()
            c.press("${SetupTags.AGE}.adult")
            c.vm.goTo(WizardStep.AGENT)
            c.frames()
            c.press(SetupTags.AGENT_ADVANCED)
            assertFalse(c.drawn(SetupTags.ADAPTERS_LATER), "the one that is on asks nothing")
            c.press("${SetupTags.ADAPTERS}.discord")
            assertTrue(c.words().any { it.startsWith("Discord: ") }, "${c.words()}")
            c.press("${SetupTags.ADAPTERS}.discord")
            assertFalse(c.drawn(SetupTags.ADAPTERS_LATER), "nothing is left to answer")
        }
    }

    private fun disclosure(vararg grants: String): ConsentDisclosure {
        fun said(id: String) = DisclosureString(id = id, text = id)
        return ConsentDisclosure(
            primaryAction = said("primary"), announceRequirement = said("announce"), independent = said("independent"),
            grants = grants.map { ConsentGrantDisclosure(id = it, title = said("$it.title"), permits = said("$it.permits"), dimension = it) },
        )
    }
}
