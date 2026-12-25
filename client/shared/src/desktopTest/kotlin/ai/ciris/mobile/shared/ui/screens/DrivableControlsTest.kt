package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.DeferralData
import ai.ciris.mobile.shared.models.ToolDefinition
import ai.ciris.mobile.shared.platform.DisabledControls
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.testing.TestAutomationHandler
import ai.ciris.mobile.shared.ui.components.ToolEditDialog
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What a finger can do on a control, the keyboard, a mouse on its rim and a test can do, and no more
 * (CIRISClient#629, point 8).
 *
 * `testableClickable` adds a press of its own, and 121 controls did not hand it their `enabled`: while the button was
 * grey, Tab and Enter ran its act and so did `/click`. And a control with a tag and no press was closed to a test
 * altogether. Real pages are drawn here and their controls used in every way: a grey one starts nothing, one that is
 * on runs its act once for each press, and a dialog can be filled in and saved.
 */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class DrivableControlsTest {

    private val boxes = mutableMapOf<String, Rect>()
    private val ran = mutableListOf<String>()

    @AfterTest
    fun disarm() = TestAutomation.configure(
        onRegister = { _, _, _, _, _, _ -> },
        onUnregister = {},
        onSetScreen = {},
        onClear = {},
        isEnabled = { false },
    )

    private fun draw(content: @Composable () -> Unit, use: Page.() -> Unit) {
        boxes.clear()
        TestAutomation.configure(
            onRegister = { tag, x, y, w, h, _ ->
                boxes[tag] = Rect(Offset(x.toFloat(), y.toFloat()), Size(w.toFloat(), h.toFloat()))
            },
            onUnregister = { boxes.remove(it) },
            onSetScreen = {},
            onClear = { boxes.clear() },
            isEnabled = { true },
        )
        ImageComposeScene(width = 900, height = 1600) { content() }.use { Page(it).use() }
    }

    private inner class Page(private val scene: ImageComposeScene) {
        private var clock = 0L

        init { frames(3) } // onGloballyPositioned lands after the first layout pass

        fun frames(n: Int) = repeat(n) {
            scene.render(clock).close()
            clock += 16_000_000L
        }

        private fun after(press: () -> Unit): List<String> {
            ran.clear()
            press()
            frames(3)
            return ran.toList()
        }

        private fun key(key: Key, shift: Boolean = false) {
            for (type in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) scene.sendKeyEvent(KeyEvent(key, type, isShiftPressed = shift))
            frames(1)
        }

        /** Tab from stop to stop over the whole page, with an Enter at each: what every Enter ran. */
        fun byKeyboard(): List<List<String>> = List(24) {
            key(Key.Tab)
            after { key(Key.Enter) }
        }

        /** [stops] steps back with Shift and Tab (a text field of several lines keeps a plain Tab), then Enter: what it ran. */
        fun byKeyboardBack(stops: Int): List<String> {
            repeat(stops) { key(Key.Tab, shift = true) }
            return after { key(Key.Enter) }
        }

        /** A press on the few pixels between the drawn control and its 48 dp target. */
        fun onRim(tag: String, by: PointerType = PointerType.Mouse): List<String> = after {
            val at = boxes.getValue(tag).let { Offset(it.center.x, it.top + 1f) }
            if (by == PointerType.Mouse) scene.sendPointerEvent(PointerEventType.Move, at, type = by)
            for (type in listOf(PointerEventType.Press, PointerEventType.Release)) scene.sendPointerEvent(type, at, type = by)
        }

        /** What `/input` types, taken by the field before the next word. */
        fun type(tag: String, text: String) {
            TestAutomation.requestTextInput(tag, text, clearFirst = true)
            frames(3)
        }

        /** The press `/click` makes. */
        fun byTest(tag: String): List<String> = after { TestAutomation.triggerClick(tag) }
    }

    @Test
    fun the_runtime_page_draws_a_button_where_it_applies_and_its_grey_refresh_starts_nothing() {
        val buttons = listOf("btn_runtime_refresh", "btn_runtime_pause", "btn_runtime_resume", "btn_runtime_step")
        val (refresh, pause, resume, step) = buttons
        val running = RuntimeRead.Answered(paused = false, cognitiveState = "WORK", queueDepth = 0)
        val paused = running.copy(paused = true)
        val stepped = StepsTaken("PERFORM_DMAS", timeMs = 12, passed = setOf("PERFORM_DMAS"), next = NextStep.Thinking)
        val pages = listOf(
            RuntimeData(running) to setOf(refresh, pause),
            RuntimeData(paused, stepped) to setOf(refresh, resume, step),
            RuntimeData(running, pressing = true) to emptySet(),
            RuntimeData(paused, stepped, pressing = true) to emptySet(),
            RuntimeData(RuntimeRead.Forbidden) to setOf(refresh),
        )
        for ((page, on) in pages) {
            draw({
                RuntimeScreen(
                    runtimeData = page,
                    onPause = { ran += pause },
                    onResume = { ran += resume },
                    onSingleStep = { ran += step },
                    onAskStep = {},
                    onRefresh = { ran += refresh },
                    onNavigateBack = {},
                )
            }) {
                assertEquals(on + refresh, buttons.filter { it in boxes }.toSet(), "$page: what is drawn")
                val enters = byKeyboard()
                assertEquals(on, enters.flatten().toSet(), "$page: what Tab and Enter ran")
                assertEquals(emptyList(), enters.filter { it.size > 1 }, "$page: one Enter, one act")
                for (tag in buttons) {
                    val once = if (tag in on) listOf(tag) else emptyList()
                    if (tag in boxes) {
                        assertEquals(once, onRim(tag, PointerType.Touch), "$page: a finger on the rim of $tag")
                        // An icon's button takes a mouse on its drawn circle only; what must never be is two acts, or one of a grey control.
                        assertTrue(onRim(tag, PointerType.Mouse).size <= once.size, "$page: a mouse on the rim of $tag")
                    }
                    assertEquals(once, byTest(tag), "$page: a test's press of $tag")
                    assertEquals(tag in boxes && tag !in on, DisabledControls.isDisabled(tag), "$page: /click says $tag is disabled")
                }
                assertEquals(emptyList(), boxes.keys.filter { TestAutomationHandler.isUndrivable(it) }, "$page: /undrivable")
            }
        }
    }

    @Test
    fun a_decision_on_its_way_is_not_sent_again() {
        val deferral = DeferralData(
            deferralId = "d1", createdAt = "2026-12-24T08:00:00Z", deferredBy = "agent", taskId = "t1", thoughtId = "th1",
            reason = "It asks", channelId = null, userId = null, priority = "high", assignedWaId = null, requiresRole = null,
            status = "pending", resolution = null, resolvedAt = null, question = "May I?", context = null, timeoutAt = null,
        )
        val out = mutableStateOf(false)
        draw({
            WiseAuthorityScreen(
                waStatus = null,
                deferrals = listOf(deferral),
                isLoading = false,
                isResolving = out.value,
                onResolveDeferral = { id, decision, why -> ran += "$id $decision: $why" },
                onRefresh = {},
            )
        }) {
            // Every way to press, in the open dialog with its reason written, while one decision is on its way or none is.
            fun sent(onItsWay: Boolean, press: () -> List<String>): List<String> {
                out.value = false
                frames(3)
                byTest("btn_wise_authority_open_deferral.d1")
                type("input_wisdom_guidance", "It is safe")
                out.value = onItsWay
                frames(3)
                return press()
            }
            // The words go with the yes; a no has none.
            val decisions = mapOf("approve" to "It is safe", "reject" to "")
            for ((decision, words) in decisions) {
                val tag = "btn_resolution_$decision"
                for ((way, press) in listOf("a mouse on the rim" to { onRim(tag) }, "a test's press" to { byTest(tag) })) {
                    assertEquals(listOf("d1 $decision: $words"), sent(onItsWay = false, press), "$way of $tag")
                    assertEquals(emptyList(), sent(onItsWay = true, press), "$way of $tag, while one is on its way")
                }
            }
            fun byKeyboard(onItsWay: Boolean) = (1..10).flatMap { stops -> sent(onItsWay) { byKeyboardBack(stops) } }.toSet()
            assertEquals(decisions.map { (it, words) -> "d1 $it: $words" }.toSet(), byKeyboard(onItsWay = false), "Tab and Enter")
            assertEquals(emptySet(), byKeyboard(onItsWay = true), "Tab and Enter, while one is on its way")
        }
    }

    @Test
    fun a_test_fills_in_and_saves_a_tool_as_a_person_does() {
        var saved: ToolDefinition? = null
        draw({
            ToolEditDialog(tool = ToolDefinition(name = ""), isNew = true, index = 0, onSave = { saved = it }, onDismiss = {}, onAddParameter = {})
        }) {
            byTest("btn_save_tool")
            assertEquals(null, saved, "Save is off while the tool has no name")
            type("input_tool_name", "Look Up")
            type("input_tool_description", "Finds a word")
            type("input_tool_cost", "12 credits")
            type("input_tool_when_to_use", "When asked")
            byTest("btn_save_tool")
            // The name and the cost went through the same filters as a person's typing.
            assertEquals(ToolDefinition(name = "look_up", description = "Finds a word", whenToUse = "When asked", cost = 12), saved)
            assertEquals(emptyList(), boxes.keys.filter { TestAutomationHandler.isUndrivable(it) }, "/undrivable")
        }
    }

    @Test
    fun the_fault_is_one_this_can_see() {
        // The button as 121 of them were: grey, and the press the test modifier adds not told so.
        draw({
            Button(onClick = {}, enabled = false, modifier = Modifier.testableClickable("btn_old_shape") { ran += "act" }) {
                Text("Send")
            }
        }) {
            assertEquals(setOf(listOf("act")), byKeyboard().toSet())
            assertEquals(listOf("act"), onRim("btn_old_shape"))
            assertEquals(listOf("act"), byTest("btn_old_shape"))
        }
    }
}
