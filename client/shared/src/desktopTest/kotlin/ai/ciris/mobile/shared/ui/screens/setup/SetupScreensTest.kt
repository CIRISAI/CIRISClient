package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.models.HeldHandoff
import ai.ciris.mobile.shared.models.OAuthHandoffPoll
import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.SignInPlatform
import ai.ciris.mobile.shared.viewmodels.ApplyItem
import ai.ciris.mobile.shared.viewmodels.ApplyPhase
import ai.ciris.mobile.shared.viewmodels.ItemOutcome
import ai.ciris.mobile.shared.viewmodels.SignInChoice
import ai.ciris.mobile.shared.viewmodels.WizardStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * THE FIRST-RUN SCREENS, driven by tag through the headless scene the way `/click` and `/input` drive the
 * app ([TestAutomation.triggerClick], [TestAutomation.requestTextInput]), over the real [SetupWizard] and a
 * real view model whose node records every call.
 */
class SetupScreensTest {

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private val seen get() = FirstRunKit.registered

    private fun next(step: String) = "step_setup_${step}__next.$step"

    private fun click(s: FirstRunKit.Scene, tag: String, frames: Int = 20) {
        assertTrue(TestAutomation.triggerClick(tag), "no handler for $tag; registered: ${seen.keys.sorted()}")
        s.frames(frames)
    }

    private fun type(s: FirstRunKit.Scene, tag: String, text: String) {
        TestAutomation.requestTextInput(tag, text, clearFirst = true)
        s.frames(10)
    }

    private fun inView(s: FirstRunKit.Scene, tag: String) {
        val b = assertNotNull(seen[tag], "$tag is not on screen: ${seen.keys.sorted()}")
        assertTrue(b.h > 0 && b.y >= 0 && b.y + b.h <= s.heightPx, "$tag is not in view: $b (window ${s.heightPx})")
    }

    // csd-case: CSD-083 signin_read=ok
    // csd-case: CSD-083 signin_flow=done
    @Test
    fun one_phone_no_account_reaches_apply_without_scrolling_blind_and_nothing_is_written_before_apply() {
        SetupRig(hasAgent = true).use { r ->
            r.scene().use { s ->
                s.frames(30)
                assertNotNull(seen["step_setup_you.you"], "the wizard opens on step 1")
                // The Play reviewer's path: Next with the age unanswered scrolls to it and marks it.
                click(s, next("you"), 60)
                assertEquals(WizardStep.YOU, r.vm.state.value.step, "Next with a missing answer stays")
                inView(s, SetupTags.AGE)
                inView(s, "${SetupTags.AGE}__error")
                click(s, "${SetupTags.AGE}.adult")
                assertNull(seen["${SetupTags.AGE}__error"], "answering clears the mark")

                // Sign in with the provider: held, and the name comes from it, editable.
                click(s, SetupTags.PROVIDER_SIGNIN)
                assertTrue(r.vm.state.value.changes.signIn is SignInChoice.Provider)
                assertEquals("Ada Lovelace", seen[SetupTags.NAME]?.text)

                click(s, next("you"))
                assertNotNull(seen["step_setup_secure.secure"])
                click(s, next("secure"))
                assertNotNull(seen["step_setup_private.private"])
                assertEquals("visible", seen[SetupTags.VISIBILITY]?.text, "visible is the default")
                click(s, next("private"))
                assertNotNull(seen["step_setup_agent.agent"])
                click(s, next("agent"), 40)
                inView(s, "${SetupTags.WANT}__error")
                click(s, "${SetupTags.WANT}.no")
                click(s, next("agent"))
                assertNotNull(seen["step_setup_review.review"])
                assertNotNull(seen["${SetupTags.REVIEW}.name"])

                assertEquals(emptyList(), r.node.writes, "no write reaches the node before Apply")
                assertTrue(r.options.writes.isEmpty(), "no privacy write before Apply")
                assertEquals(listOf("status"), r.join.calls.distinct(), "the add-device path was only read, never sent")

                click(s, next("review"), 60)
                assertTrue(r.node.calls.contains("claim"), "Apply writes: ${r.node.calls}")
            }
        }
    }

    // csd-case: CSD-083 ownership_result=adult_required
    @Test
    fun under_eighteen_draws_the_refusal_with_help_in_reach_and_nothing_else_and_nothing_is_sent() {
        for (hasAgent in listOf(false, true)) SetupRig(hasAgent = hasAgent).use { r ->
            r.scene().use { s ->
                s.frames(30)
                // The control: before the answer, the sign-in is drawn and the refusal is not.
                assertNotNull(seen[SetupTags.PROVIDER_SIGNIN], "the sign-in is offered before the answer")
                assertNull(seen[SetupTags.REFUSED])
                assertNotNull(seen["${SetupTags.AGE}.adult"])
                assertNotNull(seen["${SetupTags.AGE}.minor"])
                assertNull(seen["${SetupTags.AGE}.declined"], "two answers, no third")

                click(s, "${SetupTags.AGE}.minor", 40)
                assertNotNull(seen[SetupTags.REFUSED], "the refusal is drawn: ${seen.keys.sorted()}")
                assertEquals("CIRIS doesn't support accounts for people under 18 yet", seen[SetupTags.REFUSED_TITLE]?.text)
                for (gone in listOf(
                    SetupTags.PROVIDER_SIGNIN, SetupTags.PROVIDER_SIGNIN_WEB, SetupTags.USE_LOCAL,
                    SetupTags.ADD_DEVICE, SetupTags.NAME, SetupTags.USERNAME, SetupTags.PASSWORD,
                )) assertNull(seen[gone], "$gone is not drawn once first run is refused")

                // Next stays on the step: a refusal, not a missing answer and not a retry.
                click(s, next("you"), 60)
                assertEquals(WizardStep.YOU, r.vm.state.value.step)
                assertEquals(ApplyPhase.NOT_STARTED, r.vm.state.value.apply.phase)

                // The documentation stays in reach, and the issue tracker is not offered (no place to send a child).
                click(s, SetupTags.REFUSED_HELP, 5)
                assertEquals(listOf(ai.ciris.mobile.shared.ui.screens.HelpLinks.DOCS), r.opened)
                assertNull(seen["btn_setup_you_refused_report"])

                assertEquals(emptyList(), r.node.writes, "agent build=$hasAgent: nothing is written for a refused person")
                assertTrue(r.options.writes.isEmpty())
                assertEquals(emptyList(), r.join.calls - "status", "no request to another device either")
                assertEquals(0, r.finishedCalls, "first run does not finish")

                // The question is still there: answering again in place lets go of the refusal, and under 18 again
                // brings it back.
                assertEquals("minor", seen[SetupTags.AGE]?.text)
                click(s, "${SetupTags.AGE}.adult", 40)
                assertNull(seen[SetupTags.REFUSED], "18 or older lets go of the refusal")
                assertNotNull(seen[SetupTags.PROVIDER_SIGNIN], "and the sign-in is offered again")
                click(s, "${SetupTags.AGE}.minor", 40)
                assertNotNull(seen[SetupTags.REFUSED], "under 18 again is refused again")
                assertNull(seen[SetupTags.PROVIDER_SIGNIN])
                assertEquals(emptyList(), r.node.writes)
            }
        }
    }

    @Test
    fun back_and_change_keep_every_answer() {
        SetupRig(hasAgent = false, nativeProvider = false).use { r ->
            r.scene().use { s ->
                s.frames(30)
                click(s, "${SetupTags.AGE}.adult")
                type(s, SetupTags.NAME, "Grace Hopper")
                type(s, SetupTags.USERNAME, "grace")
                type(s, SetupTags.PASSWORD, "correct-horse")
                type(s, SetupTags.CONFIRM, "correct-horse")
                click(s, next("you"))
                click(s, "${SetupTags.REQUIRE_SIGNIN}.yes")
                click(s, "step_setup_secure__back.secure")
                assertEquals("Grace Hopper", seen[SetupTags.NAME]?.text)
                assertEquals("grace", seen[SetupTags.USERNAME]?.text)
                assertEquals("adult", seen[SetupTags.AGE]?.text)
                click(s, next("you"))
                assertEquals("yes", seen[SetupTags.REQUIRE_SIGNIN]?.text, "Back and Next keep the Secure answer")
                click(s, next("secure"))
                click(s, "${SetupTags.VISIBILITY}.only_added")
                click(s, next("private"))
                assertNotNull(seen["step_setup_review.review"])

                // Change goes to the step that holds the answer, with the answer in place.
                click(s, "${SetupTags.REVIEW}__act.visibility")
                assertEquals("only_added", seen[SetupTags.VISIBILITY]?.text)
                click(s, next("private"))
                click(s, "${SetupTags.REVIEW}__act.name")
                assertEquals("Grace Hopper", seen[SetupTags.NAME]?.text)
                assertEquals(emptyList(), r.node.writes)
            }
        }
    }

    @Test
    fun an_absent_step_is_not_counted_or_shown() {
        SetupRig(hasAgent = false, nativeProvider = false).use { r ->
            assertEquals(listOf(WizardStep.YOU, WizardStep.SECURE, WizardStep.PRIVATE, WizardStep.REVIEW), r.vm.state.value.steps)
            r.scene().use { s ->
                s.frames(30)
                click(s, "${SetupTags.AGE}.adult")
                type(s, SetupTags.NAME, "Grace Hopper")
                type(s, SetupTags.USERNAME, "grace")
                type(s, SetupTags.PASSWORD, "correct-horse")
                type(s, SetupTags.CONFIRM, "correct-horse")
                click(s, next("you"))
                click(s, next("secure"))
                // Without an agent step the traces question lives under Private's Advanced.
                click(s, SetupTags.PRIVATE_ADVANCED)
                assertNotNull(seen[SetupTags.traces(onAgent = false)])
                click(s, next("private"))
                assertNotNull(seen["step_setup_review.review"], "Private leads straight to Review")
                assertNull(seen["step_setup_agent.agent"])
                assertEquals(4, r.vm.state.value.position)
                assertEquals(4, r.vm.state.value.count)
            }
        }
    }

    @Test
    fun a_local_login_is_not_offered_hosted_ai_and_is_told_why() {
        SetupRig(hasAgent = true, nativeProvider = false).use { r ->
            r.vm.useLocalSignIn()
            r.vm.goTo(WizardStep.AGENT)
            r.scene().use { s ->
                s.frames(30)
                click(s, "${SetupTags.WANT}.yes")
                assertNotNull(seen[SetupTags.HOSTED_ABSENT])
                assertNull(seen["${SetupTags.MODE}.hosted"], "hosted AI is absent, not greyed")
                assertNotNull(seen["${SetupTags.LLM_PROVIDER}.openai"])
            }
        }
    }

    @Test
    fun hardware_controls_are_only_on_review_and_only_when_ticked() {
        SetupRig(hasAgent = false, nativeProvider = false).use { r ->
            r.scene().use { s ->
                s.frames(20)
                r.vm.goTo(WizardStep.SECURE); s.frames(20)
                click(s, SetupTags.SECURE_ADVANCED)
                assertNull(seen[SetupTags.BACKEND], "no hardware control on Secure")
                r.vm.goTo(WizardStep.REVIEW); s.frames(20)
                assertNull(seen[SetupTags.BACKEND], "not on Review while the box is unticked")
                r.vm.goTo(WizardStep.SECURE); s.frames(20)
                click(s, SetupTags.SECURE_ADVANCED) // Advanced is closed again on a return to the step
                click(s, "${SetupTags.HARDWARE}.yes")
                r.vm.goTo(WizardStep.REVIEW); s.frames(30)
                assertNotNull(seen[SetupTags.BACKEND])
            }
        }
    }

    // csd-case: CSD-147 announce=failed @CSD-083(mode=node)
    // csd-case: CSD-147 visibility_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 announce=done @CSD-083(mode=node)
    // csd-case: CSD-147 visibility_result=done @CSD-083(mode=node)
    @Test
    fun a_failed_apply_item_is_tried_again_alone() {
        var announces = 0
        SetupRig(hasAgent = false, nativeProvider = false).use { r ->
            r.node.announceAnswer = { if (++announces == 1) throw RuntimeException("no answer") }
            r.vm.useLocalSignIn()
            r.vm.setName("Grace Hopper")
            r.vm.setAge(ai.ciris.mobile.shared.viewmodels.AgeAnswer.ADULT)
            r.vm.edit { it.copy(signIn = SignInChoice.Local("grace", "correct-horse", "correct-horse")) }
            r.vm.goTo(WizardStep.REVIEW)
            r.scene().use { s ->
                s.frames(30)
                click(s, next("review"), 80)
                val a = r.vm.state.value.apply
                assertEquals(ApplyPhase.FINISHED, a.phase, "apply: $a")
                assertTrue(a.outcome(ApplyItem.VISIBILITY) is ItemOutcome.Failed)
                assertEquals("failed", seen["${SetupTags.APPLY}.visibility"]?.text)
                assertEquals(0, r.finishedCalls, "with an item not done, the app waits for the person")
                val claims = r.node.calls.count { it == "claim" }
                click(s, "${SetupTags.APPLY}__act.visibility", 60)
                assertEquals(2, announces, "only that item is sent again")
                assertEquals(claims, r.node.calls.count { it == "claim" }, "nothing that landed is redone")
                assertEquals("done", seen["${SetupTags.APPLY}.visibility"]?.text)
                s.frames(20)
                assertEquals(1, r.finishedCalls, "once every item is done, the app opens on that answer")
                assertNotNull(r.finished, "with the owner session Apply obtained")
            }
        }
    }

    /**
     * A desktop (no native control) on a node whose `signin-state` lists google in `web_hold`: step 1 offers
     * "Continue with Google", the press opens the browser on the HELD sign-in, and the node's held answer is drawn
     * as signed in with the name from the provider. Nothing is written; the local form's link stays for a run
     * that has no Google account (CIRISClient#402).
     */
    // csd-case: CSD-083 hold_flow=done
    @Test
    fun a_desktop_offers_google_from_web_hold_and_holds_the_sign_in_without_writing() {
        SetupRig(hasAgent = false, nativeProvider = false).use { r ->
            r.node.signin = { SigninState(claimed = false, providers = listOf("google"), webHold = listOf("google")) }
            r.node.handoffs = mutableListOf(
                OAuthHandoffPoll.Pending,
                OAuthHandoffPoll.Held(HeldHandoff("hold-1", "google", "sub-1", "ada@example.com", "Ada Lovelace", "id-tok", 1800)),
            )
            r.scene().use { s ->
                s.frames(30)
                assertNotNull(seen[SetupTags.PROVIDER_SIGNIN_WEB], "Continue with Google is drawn: ${seen.keys.sorted()}")
                assertNotNull(seen[SetupTags.USE_LOCAL], "the local form stays one press away")
                assertNull(seen[SetupTags.USERNAME], "the form is not drawn while the provider is offered")
                click(s, SetupTags.PROVIDER_SIGNIN_WEB)
                var n = 0
                while (r.vm.state.value.changes.signIn !is SignInChoice.Provider && n++ < 200) { Thread.sleep(10); s.frames(2) }
                s.frames(20)
                assertEquals(1, r.opened.size)
                assertTrue(r.opened.single().contains("intent=hold"), r.opened.single())
                assertNotNull(seen[SetupTags.SIGNED_IN], "signed in with Google is drawn")
                assertEquals("Ada Lovelace", seen[SetupTags.NAME]?.text)
                assertEquals(emptyList(), r.node.writes, "nothing is written before Apply: ${r.node.calls}")
                click(s, SetupTags.PROVIDER_OTHER)
                assertNotNull(seen[SetupTags.PROVIDER_SIGNIN_WEB], "undone: the button again")
            }
        }
    }

    /** Without `web_hold` a desktop draws the form, as before: `providers` alone never offers the browser. */
    @Test
    fun a_desktop_without_web_hold_draws_the_local_form() {
        SetupRig(hasAgent = false, nativeProvider = false).use { r ->
            r.scene().use { s ->
                s.frames(30)
                assertNull(seen[SetupTags.PROVIDER_SIGNIN_WEB])
                assertNotNull(seen[SetupTags.USERNAME])
            }
        }
    }

    /** Linux and Windows offer no sign-in with Apple, also where the node could hold one. */
    @Test
    fun another_computer_offers_google_alone() {
        SetupRig(hasAgent = false, nativeProvider = false, on = SignInPlatform.DESKTOP_OTHER).use { r ->
            r.node.signin = { SigninState(claimed = false, providers = listOf("google"), webHold = listOf("google", "apple")) }
            r.scene(h = 1100).use { s ->
                s.frames(30)
                assertNotNull(seen[SetupTags.PROVIDER_SIGNIN_WEB], "${seen.keys.sorted()}")
                assertNull(seen[SetupTags.PROVIDER_SIGNIN_WEB_APPLE])
            }
        }
    }

    /** A Mac whose node holds both: two buttons of one height, Apple's first, and the one that is pressed is the one that is opened. */
    @Test
    fun a_mac_offers_apple_and_google_and_opens_the_one_that_is_pressed() {
        for ((tag, id) in listOf(SetupTags.PROVIDER_SIGNIN_WEB_APPLE to "apple", SetupTags.PROVIDER_SIGNIN_WEB to "google")) SetupRig(hasAgent = false, nativeProvider = false, on = SignInPlatform.MACOS).use { r ->
            r.node.signin = { SigninState(claimed = false, providers = listOf("google"), webHold = listOf("google", "apple")) }
            // Tall enough for both: what the window cuts off is measured shorter.
            r.scene(h = 1100).use { s ->
                s.frames(30)
                val google = assertNotNull(seen[SetupTags.PROVIDER_SIGNIN_WEB]); val apple = assertNotNull(seen[SetupTags.PROVIDER_SIGNIN_WEB_APPLE], "${seen.keys.sorted()}")
                assertEquals(apple.w to apple.h, google.w to google.h)
                assertTrue(apple.y < google.y)
                System.getenv("CIRIS_CHAT_PREVIEW")?.let { FirstRunKit.writePng(s.last!!, java.io.File(it, "setup-two.png")) }
                click(s, tag)
                assertTrue("/oauth/$id/login" in r.opened.single() && "intent=hold" in r.opened.single(), r.opened.toString())
            }
        }
    }
}
