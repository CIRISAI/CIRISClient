package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.PortMapping
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.shell.DirectConnect
import ai.ciris.mobile.shared.viewmodels.AgeAnswer
import ai.ciris.mobile.shared.viewmodels.SignInChoice
import ai.ciris.mobile.shared.viewmodels.WizardStep
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The last thing setup asks (CSD-150): after Apply, only when the node says to, and never in the way of finishing. */
class RouterStepTest {
    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private val seen get() = FirstRunKit.registered
    private val allow = "btn_direct_connect_allow"
    private val notNow = "btn_direct_connect_not_now"
    private val open = "step_direct_connect_question__next.question"
    private val ask = PortMapping(setting = null, applies = "now", ask = true, enabled = false, offered = true)

    /** The wizard at Review with its answers given; Apply is pressed and every item lands. */
    private fun applied(read: suspend () -> PortMapping, write: suspend (Boolean) -> PortMapping = { error("nobody pressed") }, then: (SetupRig, FirstRunKit.Scene) -> Unit) {
        SetupRig(hasAgent = false, nativeProvider = false, readRouter = read, writeRouter = write).use { r ->
            r.vm.useLocalSignIn()
            r.vm.setName("Grace Hopper")
            r.vm.setAge(AgeAnswer.ADULT)
            r.vm.edit { it.copy(signIn = SignInChoice.Local("grace", "correct-horse", "correct-horse")) }
            r.vm.goTo(WizardStep.REVIEW)
            r.scene().use { s ->
                s.frames(30)
                assertFalse(allow in seen, "never before Apply")
                click(s, "step_setup_review__next.review")
                s.frames(80)
                then(r, s)
            }
        }
    }

    private fun click(s: FirstRunKit.Scene, tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "no handler for $tag; registered: ${seen.keys.sorted()}")
        s.frames(20)
    }

    @Test
    fun theNodeSaysToAskAndEitherAnswerIsStoredAndOpensTheApp() {
        for ((press, want) in listOf(allow to true, notNow to false)) {
            val stored = mutableListOf<Boolean>()
            applied({ ask }, { on -> stored += on; PortMapping(setting = on, applies = "now", ask = false, enabled = on, offered = true) }) { r, s ->
                assertEquals(0, r.finishedCalls, "the question is put before the app opens")
                assertNotNull(seen["txt_direct_connect_what"], "with what it opens and who can then reach the device")
                assertNotNull(seen[allow]); assertNotNull(seen[notNow])
                assertNull(seen[open], "two answers and nothing else to press")
                assertEquals(emptyList(), stored, "nothing is stored until one is pressed")
                click(s, press); s.frames(20)
                assertEquals(listOf(want), stored)
                assertEquals(1, r.finishedCalls)
                assertNotNull(r.finished, "with the owner session")
            }
        }
    }

    @Test
    fun withoutAnAskSetupGoesOn() {
        for ((why, read) in mapOf<String, suspend () -> PortMapping>(
            "ask is false" to { ask.copy(ask = false) },
            "an older node: no such member" to { PortMapping(setting = null, applies = "now") },
            "not offered here" to { ask.copy(offered = false) },
            "no such route" to { throw NodeRefusal(null, null, 404) },
            "not the owner" to { throw NodeRefusal("auth.owner_gate.not_owner", null, 403) },
        )) applied(read) { r, _ ->
            assertEquals(1, r.finishedCalls, why)
            assertFalse(allow in seen, why)
        }
    }

    @Test
    fun aNodeThatNeverAnswersHoldsSetupForABoundedTimeAndNoLonger() = runTest {
        assertFalse(routerQuestionDue(DirectConnect({ awaitCancellation() }, { error("nobody pressed") })))
        assertEquals(ROUTER_ASK_WAIT_MS, currentTime)
        var tries = 0
        assertTrue(routerQuestionDue(DirectConnect({ if (++tries < 3) error("restarting") else ask }, { error("nobody pressed") })), "a node restarting after setup is asked again within the bound")
    }

    @Test
    fun anAnswerThatWasNotStoredSaysSoAndLeavesAWayOn() {
        applied({ ask }, { throw NodeRefusal("config.write_failed", null, 503) }) { r, s ->
            click(s, allow)
            assertNotNull(seen["txt_direct_connect_not_saved"])
            assertEquals(0, r.finishedCalls)
            click(s, open)
            assertEquals(1, r.finishedCalls)
        }
    }

    @Test
    fun anAnswerThatTakesLongDoesNotHoldSetup() {
        val never = CompletableDeferred<PortMapping>()
        applied({ ask }, { never.await() }) { r, s ->
            click(s, notNow)
            assertNull(seen[open])
            val end = System.currentTimeMillis() + ROUTER_SAVE_WAIT_MS + 5_000
            while (open !in seen && System.currentTimeMillis() < end) { Thread.sleep(50); s.frames(1) }
            click(s, open)
            assertEquals(1, r.finishedCalls)
        }
        never.complete(ask)
    }
}
