package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.viewmodels.AgeAnswer
import ai.ciris.mobile.shared.viewmodels.IdentityPath
import ai.ciris.mobile.shared.viewmodels.RecordingSetupNode
import ai.ciris.mobile.shared.viewmodels.SignInChoice
import ai.ciris.mobile.shared.viewmodels.WizardStep
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * THE REAL FIRST-RUN SCREENS, rendered: every step on both grounds at a phone (390dp) and a wide window
 * (1280dp), and the hard cases, driven by a real [ai.ciris.mobile.shared.viewmodels.SetupViewModel] over a
 * recording node. PNGs land in `client/shared/build/first-run-screens/`. On each, the bar's Next (when the
 * step has one) lies inside the window.
 */
class SetupPreviewTest {

    private val out = File("build/first-run-screens")

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private fun shot(
        name: String,
        ground: Ground = Ground.PAPER,
        wide: Boolean = false,
        hasAgent: Boolean = true,
        nativeProvider: Boolean = false,
        fixed: Boolean = false,
        node: RecordingSetupNode = RecordingSetupNode(),
        itemTimeoutMs: Long = 5_000,
        setup: (SetupRig) -> Unit = {},
        act: (SetupRig, FirstRunKit.Scene) -> Unit = { _, _ -> },
        expectNext: Boolean = true,
        beforeClose: () -> Unit = {},
    ) {
        FirstRunKit.registered.clear()
        SetupRig(hasAgent = hasAgent, nativeProvider = nativeProvider, signInAlwaysRequired = fixed, itemTimeoutMs = itemTimeoutMs, node = node).use { r ->
            setup(r)
            val scene = if (wide) r.scene(1280, 800, 1.5f, ground) else r.scene(390, 844, 2f, ground)
            scene.use { s ->
                s.frames(40)
                act(r, s)
                val img = s.frames(40)
                FirstRunKit.writePng(img, File(out, "$name.png"))
                beforeClose()
                if (expectNext) {
                    val step = r.vm.state.value.step.key
                    val tag = "step_setup_${step}__next.$step"
                    val b = assertNotNull(FirstRunKit.registered[tag], "$name: $tag not registered")
                    assertTrue(b.y + b.h <= s.heightPx && b.w > 0, "$name: Next is off screen at $b")
                }
            }
        }
    }

    /** A local adult who has answered step 1, so every later step can be shown as reached. */
    private fun answered(r: SetupRig) {
        r.vm.useLocalSignIn()
        r.vm.setName("Grace Hopper")
        r.vm.setAge(AgeAnswer.ADULT)
        r.vm.edit { it.copy(signIn = SignInChoice.Local("grace", "correct-horse", "correct-horse"), deviceName = "Pixel 8") }
    }

    @Test
    fun renders_every_step_on_both_grounds_at_phone_and_wide() {
        for (ground in Ground.entries) {
            val g = ground.name.lowercase()
            for (wide in listOf(false, true)) {
                val w = if (wide) "wide" else "phone"
                shot("${g}_${w}_1_you", ground, wide, nativeProvider = true)
                for (step in listOf(WizardStep.SECURE, WizardStep.PRIVATE, WizardStep.AGENT, WizardStep.REVIEW)) {
                    shot("${g}_${w}_${step.ordinal + 1}_${step.key}", ground, wide, setup = { r ->
                        answered(r)
                        r.vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = true)) }
                        r.vm.goTo(step)
                    })
                }
            }
        }
    }

    @Test
    fun renders_the_hard_cases() {
        // Step 1 where the node offers provider sign-in, and after it (the name prefilled).
        shot("you_provider", nativeProvider = true)
        shot("you_provider_signed_in", nativeProvider = true, act = { r, s ->
            TestAutomation.triggerClick("${SetupTags.AGE}.adult"); s.frames(10)
            TestAutomation.triggerClick(SetupTags.PROVIDER_SIGNIN); s.frames(20)
        })
        // Step 1 as the local form (desktop and web, or no provider offered).
        shot("you_local", nativeProvider = false)
        shot("you_local_wide", wide = true, nativeProvider = false)
        // Next with the age unanswered: scrolled to it and marked.
        shot("you_marked", nativeProvider = false, act = { _, s ->
            TestAutomation.triggerClick("step_setup_you__next.you"); s.frames(40)
        })
        // Under 18: the adult card, before and after the request.
        shot("you_minor", nativeProvider = false, setup = { r -> r.vm.setAge(AgeAnswer.UNDER_18) }, act = { _, s ->
            TestAutomation.triggerClick("step_setup_you__more.you"); s.frames(40)
        })
        shot("you_minor_asked", nativeProvider = false,
            node = RecordingSetupNode().apply { editionAnswer = { ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1 } },
            setup = { r -> r.vm.setAge(AgeAnswer.UNDER_18); r.vm.requestSteward() },
            act = { _, s -> TestAutomation.triggerClick("step_setup_you__more.you"); s.frames(40) })
        shot("private_minor", setup = { r -> answered(r); r.vm.setAge(AgeAnswer.UNDER_18); r.vm.goTo(WizardStep.PRIVATE) })
        // Secure with Advanced open; Private with Advanced open.
        shot("secure_open", setup = { r -> answered(r); r.vm.goTo(WizardStep.SECURE) }, act = { _, s ->
            TestAutomation.triggerClick(SetupTags.SECURE_ADVANCED); s.frames(30)
        })
        shot("secure_fixed_wide", wide = true, fixed = true, setup = { r -> answered(r); r.vm.goTo(WizardStep.SECURE) })
        shot("private_open", setup = { r -> answered(r); r.vm.goTo(WizardStep.PRIVATE) }, act = { _, s ->
            TestAutomation.triggerClick(SetupTags.PRIVATE_ADVANCED); s.frames(30)
            TestAutomation.triggerClick("step_setup_private__more.private"); s.frames(30)
        })
        // The agent step for a local login: hosted AI absent, one sentence why.
        shot("agent_local", setup = { r ->
            answered(r); r.vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = true)) }; r.vm.goTo(WizardStep.AGENT)
        }, act = { r, s -> r.vm.edit { it.copy(agent = it.agent.copy(llm = it.agent.llm.copy(mode = ai.ciris.mobile.shared.viewmodels.LlmMode.OWN))) }; s.frames(10) })
        shot("agent_provider", nativeProvider = true, setup = { r ->
            r.vm.holdProviderSignIn("google", "id-token", "sub-1", "ada@example.com", "Ada Lovelace")
            r.vm.setAge(AgeAnswer.ADULT)
            r.vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = true)) }
            r.vm.goTo(WizardStep.AGENT)
        })
        // Review with the hardware controls.
        shot("review_hardware", setup = { r ->
            answered(r); r.vm.edit { it.copy(useHardwareOrStoredIdentity = true, agent = it.agent.copy(wantsAssistant = false)) }
            r.vm.goTo(WizardStep.REVIEW)
        }, act = { _, s -> TestAutomation.triggerClick("step_setup_review__more.review"); s.frames(40) })
        // Apply in progress with one failed item (the agent's setup still waiting on its answer).
        val hold = CompletableDeferred<Unit>()
        val node = RecordingSetupNode().apply {
            announceAnswer = { throw RuntimeException("no answer") }
            complete = { runBlocking { hold.await() }; ai.ciris.mobile.shared.viewmodels.SetupCompletionResult(success = true, message = "ok") }
        }
        run {
            shot("apply_running_failed", node = node, itemTimeoutMs = 600_000, expectNext = false, beforeClose = { hold.complete(Unit) }, setup = { r ->
                answered(r); r.vm.edit { it.copy(agent = it.agent.copy(wantsAssistant = false)) }; r.vm.goTo(WizardStep.REVIEW)
            }, act = { r, s ->
                Thread { r.vm.apply(claimPin = { "PIN-1234" }) }.start()
                repeat(30) { s.frames(5); Thread.sleep(20) }
            })
        }
        shot("apply_finished_failed", hasAgent = false, node = RecordingSetupNode().apply { announceAnswer = { throw RuntimeException("no answer") } },
            setup = { r -> answered(r); r.vm.goTo(WizardStep.REVIEW) },
            act = { r, s -> r.vm.apply(claimPin = { "PIN-1234" }); repeat(20) { s.frames(5); Thread.sleep(20) } })
        // The add-a-device path.
        shot("add_device", nativeProvider = true, setup = { r -> r.vm.chooseIdentityPath(IdentityPath.EXISTING) })
        shot("add_device_wide", wide = true, ground = Ground.INSTRUMENT, setup = { r -> r.vm.chooseIdentityPath(IdentityPath.EXISTING) })
    }
}
