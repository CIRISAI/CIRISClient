package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.viewmodels.RuntimeViewModel
import ai.ciris.mobile.shared.viewmodels.StubbedDevice
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the runtime page draws in each of its states, and what a press on it asks first (CSD-024). */
@OptIn(ExperimentalCoroutinesApi::class)
class RuntimeScreenDrawnTest {
    private var data by mutableStateOf(RuntimeData())
    private val pressed = mutableListOf<String>()
    private val made = mutableListOf<ViewModel>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private fun page(use: PageOnScreen.() -> Unit) = PageOnScreen {
        RuntimeScreen(
            runtimeData = data,
            onPause = { pressed += "pause" },
            onResume = { pressed += "resume" },
            onSingleStep = { pressed += "step" },
            onAskStep = { pressed += "ask" },
            onRefresh = { pressed += "refresh" },
            onNavigateBack = {},
        )
    }.use(use)

    private fun PageOnScreen.draw(next: RuntimeData) {
        data = next
        settle()
    }

    private val running = RuntimeRead.Answered(paused = false, cognitiveState = "WORK", queueDepth = 0)
    private val paused = running.copy(paused = true, cognitiveState = null, queueDepth = 3)
    private fun after(next: NextStep, point: String? = "PERFORM_DMAS", ms: Long? = 412) = StepsTaken(point, ms, setOfNotNull(point), next)

    private val controls = listOf("btn_runtime_pause", "btn_runtime_resume", "btn_runtime_step", "btn_runtime_step_ask")
    private val values = listOf(
        "chip_runtime_processor_state", "txt_runtime_cognitive_state", "stat_runtime_queue_depth",
        "txt_runtime_step_point", "txt_runtime_step_time", "txt_runtime_next_action",
    )

    /** What was on the page before the first answer, under a no and under a failure: the last words and grey controls. */
    @Test
    fun a_state_without_an_answer_draws_its_own_body_and_nothing_of_an_answer() = page {
        val steps = after(NextStep.Thinking)
        val states = listOf(
            Triple(RuntimeData(RuntimeRead.Pending, steps), "loading", "state_runtime_processor__loading"),
            Triple(RuntimeData(running, pressing = true), "loading", "state_runtime_processor__loading"),
            Triple(RuntimeData(paused, steps, pressing = true), "loading", "state_runtime_processor__loading"),
            Triple(RuntimeData(RuntimeRead.Forbidden), "refused", "state_runtime_processor__refused"),
            Triple(RuntimeData(RuntimeRead.Held), "refused", "state_runtime_processor__refused"),
            Triple(RuntimeData(RuntimeRead.NotRead(ReadFailure.Refused(RefusedText.TOO_MANY_REQUESTS)), steps), "refused", "state_runtime_processor__refused"),
            Triple(RuntimeData(RuntimeRead.Lapsed(RefusedText.SESSION_ENDED)), "lapsed", "state_runtime_processor__lapsed"),
            Triple(RuntimeData(RuntimeRead.NotRead(ReadFailure.Failed(null)), steps), "error", "state_runtime_processor__error"),
            Triple(RuntimeData(RuntimeRead.NotRead(ReadFailure.NotOnThisNode())), "not_on_this_node", "state_runtime_processor__not_on_this_node"),
        )
        for ((state, word, body) in states) {
            draw(state)
            assertEquals(word, this["state_runtime_processor"], "$state")
            assertEquals(listOf(body), tags.filter { it.startsWith("state_runtime_processor__") }, "$state: one state, one body")
            assertEquals(emptyList(), (controls + values).filter { it in this }, "$state: nothing that needs an answer")
        }
        draw(RuntimeData())
        assertEquals("idle", this["state_runtime_processor"])
        assertEquals(emptyList(), (controls + values).filter { it in this })
    }

    @Test
    fun each_no_is_said_in_its_own_words() = page {
        draw(RuntimeData(RuntimeRead.Forbidden))
        assertEquals("This sign-in can't see or change whether the AI assistant is paused.", this["txt_runtime_forbidden"])
        assertFalse("txt_runtime_held" in this)
        draw(RuntimeData(RuntimeRead.Held))
        assertEquals("Your AI assistant on this device is stopped. It stays stopped until its owner resumes it.", this["txt_runtime_held"])
        assertFalse("txt_runtime_forbidden" in this)
        draw(RuntimeData(RuntimeRead.Lapsed(RefusedText.SESSION_ENDED)))
        assertEquals("Your session is no longer valid. Sign in again to continue.", this["state_runtime_processor__lapsed"])
        draw(RuntimeData(RuntimeRead.NotRead(ReadFailure.NotOnThisNode())))
        assertEquals("This device doesn't have an AI assistant runtime to control.", this["state_runtime_processor__not_on_this_node"])
    }

    @Test
    fun an_answer_draws_its_words_its_numbers_and_only_the_controls_that_apply() = page {
        draw(RuntimeData(running))
        assertEquals("populated", this["state_runtime_processor"])
        assertEquals("RUNNING", this["chip_runtime_processor_state"], "the wire's word for it is active")
        assertEquals("WORK" to "0", this["txt_runtime_cognitive_state"] to this["stat_runtime_queue_depth"])
        assertEquals(listOf("btn_runtime_pause"), controls.filter { it in this })
        draw(RuntimeData(running.copy(cognitiveState = "work")))
        assertEquals("WORK", this["txt_runtime_cognitive_state"], "the bundle's word, and not what the AI assistant calls it")
        press("btn_runtime_pause")
        draw(RuntimeData(paused))
        assertEquals("PAUSED", this["chip_runtime_processor_state"])
        assertEquals(NOT_READ to "3", this["txt_runtime_cognitive_state"] to this["stat_runtime_queue_depth"], "a state it did not name is a dash")
        assertEquals(listOf("btn_runtime_resume", "btn_runtime_step_ask"), controls.filter { it in this })
        assertEquals(emptyList(), values.drop(3).filter { it in this }, "no step was taken, so no step is drawn")
        press("btn_runtime_resume")
        assertEquals(listOf("pause", "resume"), pressed)
    }

    @Test
    fun a_step_is_drawn_with_its_name_and_its_time_and_what_was_not_said_is_a_dash() = page {
        draw(RuntimeData(paused, after(NextStep.Thinking)))
        assertEquals("2. Perform DMAs" to "Time: 412ms", this["txt_runtime_step_point"] to this["txt_runtime_step_time"])
        assertFalse("txt_runtime_next_action" in this)
        draw(RuntimeData(paused, after(NextStep.Unseen, point = null, ms = null)))
        assertEquals(NOT_READ to NOT_READ, this["txt_runtime_step_point"] to this["txt_runtime_step_time"])
        draw(RuntimeData(paused, after(NextStep.Action("speak"), point = "FINALIZE_ACTION")))
        assertEquals("5. Finalize Action" to "Speak", this["txt_runtime_step_point"] to this["txt_runtime_next_action"])
        draw(RuntimeData(paused, after(NextStep.Action("sing"), point = "FINALIZE_ACTION")))
        assertEquals("sing", this["txt_runtime_next_action"], "an action this app has no word for is said as it was sent")
    }

    @Test
    fun a_step_that_only_thinks_is_one_press_and_any_other_is_asked_about_first() = page {
        draw(RuntimeData(paused, after(NextStep.Thinking)))
        press("btn_runtime_step")
        assertEquals(listOf("step"), pressed)
        assertFalse("sheet_runtime_step_sheet" in this)

        pressed.clear()
        draw(RuntimeData(paused))
        press("btn_runtime_step_ask")
        assertEquals(listOf("ask"), pressed, "nothing is sent yet")
        assertEquals("This step may carry out an action the AI assistant has chosen. This device can't see which action.", this["runtime_step_sheet_fact_1"])
        assertEquals("It can't be undone.", this["runtime_step_sheet_note"])
        press("btn_runtime_step_sheet_cancel")
        assertFalse("sheet_runtime_step_sheet" in this)
        assertEquals(listOf("ask"), pressed)

        draw(RuntimeData(paused, after(NextStep.Action("speak"), point = "FINALIZE_ACTION")))
        press("btn_runtime_step_ask")
        assertEquals("Speak", this["runtime_step_sheet_fact_1"], "the action, as the last step named it")
        press("btn_runtime_step_sheet_confirm")
        assertEquals(listOf("ask", "ask", "step"), pressed)
        assertFalse("sheet_runtime_step_sheet" in this)
    }

    /** Asked about a step, it began to run again: the question is about something that is no longer so. */
    @Test
    fun the_question_goes_when_the_ai_assistant_is_no_longer_paused() = page {
        draw(RuntimeData(paused))
        press("btn_runtime_step_ask")
        assertTrue("sheet_runtime_step_sheet" in this)
        draw(RuntimeData(running))
        assertFalse("sheet_runtime_step_sheet" in this)
        draw(RuntimeData(paused))
        assertFalse("sheet_runtime_step_sheet" in this, "and it does not come back by itself")
        assertEquals(listOf("ask"), pressed)
    }

    @Test
    fun what_the_last_press_came_to_is_said() = page {
        fun note(note: RuntimeActNote): String? {
            draw(RuntimeData(running, actNote = note))
            return this["txt_runtime_act_note"]
        }
        assertEquals("The AI assistant didn't pause: Already paused", note(RuntimeActNote.Declined(RuntimeAct.PAUSE, RuntimeActionDeclined("Already paused"))))
        assertEquals("The AI assistant didn't resume: Your AI assistant on this device is stopped. It stays stopped until its owner resumes it.",
            note(RuntimeActNote.Declined(RuntimeAct.RESUME, AnsweredError.of("API error: HTTP 423", 423, StubbedDevice.STOPPED.second, carriedSession = true))))
        assertEquals("The AI assistant didn't take the step: No reason given", note(RuntimeActNote.Declined(RuntimeAct.STEP, RuntimeActionDeclined(""))))
        assertEquals("The AI assistant didn't pause: This sign-in can't see or change whether the AI assistant is paused.",
            note(RuntimeActNote.Declined(RuntimeAct.PAUSE, AnsweredError.of("API error: HTTP 403", 403, StubbedDevice.MAY_NOT.second, carriedSession = true))))
        assertEquals("Couldn't tell whether the AI assistant got that. What it says now is shown here.", note(RuntimeActNote.Unconfirmed))
        draw(RuntimeData(running))
        assertFalse("txt_runtime_act_note" in this)
    }

    @Test
    fun refresh_is_off_while_a_read_or_a_press_is_out_and_says_why() = page {
        for (out in listOf(RuntimeData(RuntimeRead.Pending), RuntimeData(running, pressing = true))) {
            draw(out)
            await("the reason") { "btn_runtime_refresh__reason" in this }
            assertEquals("Loading", this["btn_runtime_refresh__reason"])
            assertFalse(canPress("btn_runtime_refresh"))
        }
        draw(RuntimeData(running))
        press("btn_runtime_refresh")
        assertEquals(listOf("refresh"), pressed)
    }

    /** The page on the real view model and a real socket: pause it, step it, and let it run. */
    // csd-case: CSD-024 step_dispatch=refused
    @Test
    fun pause_step_and_resume_on_a_real_socket() {
        val device = StubbedDevice()
        var word = "active"
        var stepAnswer = """{"data":{"success":true,"message":"Single step completed: No additional info","step_point":null,"processing_time_ms":0.0}}"""
        device.says = { sent ->
            when (sent.path.substringAfterLast('/')) {
                "pause" -> word = "paused"
                "resume" -> word = "active"
            }
            200 to if (sent.path.endsWith("/step")) stepAnswer
            else """{"data":{"success":true,"message":"ok","processor_state":"$word","cognitive_state":"None","queue_depth":2}}"""
        }
        val vm = RuntimeViewModel(device.client).also { made += it }
        try {
            PageOnScreen {
                val drawn by vm.runtimeData.collectAsState()
                RuntimeScreen(drawn, vm::pauseRuntime, vm::resumeRuntime, vm::singleStep, vm::clearActNote, vm::refresh, onNavigateBack = {})
            }.use {
                it.run {
                    vm.startPolling()
                    await("running") { "btn_runtime_pause" in this }
                    press("btn_runtime_pause")
                    await("paused") { "btn_runtime_step_ask" in this }
                    press("btn_runtime_step_ask")
                    assertEquals(0, device.sent("POST /v1/system/runtime/step").size, "asked first")
                    press("btn_runtime_step_sheet_confirm")
                    await("the step") { "txt_runtime_step_point" in this }
                    stepAnswer = """{"data":{"success":false,"message":"Single step failed: accord halt"}}"""
                    press("btn_runtime_step_ask")
                    press("btn_runtime_step_sheet_confirm")
                    await("the no") { "txt_runtime_act_note" in this && "btn_runtime_resume" in this }
                    assertEquals("The AI assistant didn't take the step: accord halt", this["txt_runtime_act_note"])
                    assertEquals(2, device.sent("POST /v1/system/runtime/step").size)
                    press("btn_runtime_resume")
                    await("running again") { "btn_runtime_pause" in this }
                    assertFalse("txt_runtime_step_point" in this || "txt_runtime_act_note" in this)
                }
            }
        } finally {
            device.close()
        }
    }
}
