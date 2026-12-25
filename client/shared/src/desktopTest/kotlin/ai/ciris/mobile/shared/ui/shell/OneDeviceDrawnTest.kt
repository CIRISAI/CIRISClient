package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import ai.ciris.mobile.shared.platform.testable
import androidx.compose.runtime.Composable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** One device answers (CSD-084 section 2.0): what the pages of the device in hand, the stop and the question say, in every language. */
@OptIn(ExperimentalCoroutinesApi::class)
class OneDeviceDrawnTest {
    @BeforeTest fun setUp() = FirstRunKit.arm()
    @AfterTest fun tearDown() = FirstRunKit.disarm()

    private fun text(tag: String) = FirstRunKit.registered[tag]?.text
    private fun drawn(tag: String) = tag in FirstRunKit.registered

    private fun draw(content: @Composable () -> Unit, check: (FirstRunKit.Scene) -> Unit) {
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(360, 640, 1f) { FirstRunKit.Themed { content() } }.use { it.frames(40); check(it) }
    }

    @Test
    fun a_page_of_the_device_in_hand_gives_way_while_the_app_is_elsewhere() {
        val page = @Composable { Text("the page", Modifier.testable("the_page")) }
        draw({ OfThisDevice(InHand.Connected, page) }) { assertTrue(drawn("the_page")); assertFalse(drawn("txt_this_device_only")) }
        var back = 0
        draw({ OfThisDevice(InHand.Elsewhere("Study", back = { back++ }), page) }) {
            assertFalse(drawn("the_page"))
            assertEquals("This page is about this device. The app is connected to Study.", text("txt_this_device_only"))
            assertTrue(TestAutomation.triggerClick("btn_this_device_only_back")); assertEquals(1, back)
        }
        // A browser has no device to go back to.
        draw({ OfThisDevice(InHand.Browser, page) }) {
            assertFalse(drawn("the_page") || drawn("btn_this_device_only_back"))
            assertEquals("This works only in the CIRIS app on the device itself.", text("txt_this_device_only"))
        }
    }

    @Test
    fun the_stop_names_the_other_device_and_says_nothing_of_this_one() {
        fun facts() = listOf("stop_fact_1", "stop_fact_2").map { text(it).orEmpty() }
        draw({ StopSheet(hasAgent = true, onConfirm = {}, onDismiss = {}, device = "Study") }) {
            assertTrue("The AI assistant on Study shuts down now." in facts()[0], facts().toString())
            assertFalse(facts().any { "this device" in it.lowercase() }, facts().toString())
            assertTrue(drawn("btn_stop_confirm"), "never behind a way back")
        }
        draw({ StopSheet(hasAgent = true, onConfirm = {}, onDismiss = {}) }) { assertTrue("on this device" in facts()[0], facts().toString()) }
    }

    @Test
    fun a_switch_is_one_question_that_names_what_would_end() {
        val lost = "What you've typed here and not sent."; val call = "The call you're in."
        for ((what, facts) in listOf((true to false) to listOf(call), (false to true) to listOf(lost), (true to true) to listOf(call, lost))) {
            for ((button, says) in listOf("btn_connect_leaves_confirm" to true, "btn_connect_leaves_cancel" to false)) {
                val asked = Leaving("Study", call = what.first, typed = what.second)
                draw({ ConnectLeaves(asked) }) {
                    val drawn = (1..3).mapNotNull { n -> text("connect_leaves_fact_$n") }
                    assertEquals(facts.size + 1, drawn.size, drawn.toString())
                    for ((n, fact) in facts.withIndex()) assertTrue(fact in drawn[n], drawn.toString())
                    assertTrue("Study" in drawn.last())
                    assertFalse(asked.answer.isCompleted)
                    assertTrue(TestAutomation.triggerClick(button), "$button: ${FirstRunKit.registered.keys}")
                    assertEquals(says, asked.answer.getCompleted())
                }
            }
        }
    }

    @Test
    fun nobody_is_asked_where_nothing_would_end() = kotlinx.coroutines.runBlocking {
        val session = ai.ciris.mobile.shared.AppSessions().current
        assertTrue(session.askToLeave("Study")); assertEquals(null, session.leaving)
    }
}
