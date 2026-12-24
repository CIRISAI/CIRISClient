package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.api.parseRuntimeStepBody
import ai.ciris.mobile.shared.ui.screens.NextStep
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.RuntimeAct
import ai.ciris.mobile.shared.ui.screens.RuntimeActNote
import ai.ciris.mobile.shared.ui.screens.RuntimeData
import ai.ciris.mobile.shared.ui.screens.RuntimeRead
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.BROKEN
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.MAY_NOT
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.NOBODY
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.NO_ROUTE
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.SIGNED_OUT
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.STOPPED
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.TOO_MANY
import ai.ciris.mobile.shared.viewmodels.StubbedDevice.Companion.awaitThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The runtime page against an AI assistant on a socket: what its read says, what a press came to, and a visit (CSD-024). */
@OptIn(ExperimentalCoroutinesApi::class)
class RuntimeWireTest {
    private val device = StubbedDevice()
    private lateinit var vm: RuntimeViewModel

    /** What the state read answers now. A pause and a resume change it, as they do in the AI assistant. */
    @Volatile private var state: Pair<Int, String>? = runs()

    /** What Pause, Resume and Step answer; without one they do what they are asked. */
    @Volatile private var acts: Pair<Int, String>? = 200 to DOES_IT

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        device.says = { sent ->
            val act = sent.path.substringAfterLast('/')
            when {
                act == "state" -> state
                acts?.second != DOES_IT -> acts
                act == "pause" -> { state = isPaused(); isPaused("Processing paused") }
                act == "resume" -> { state = runs(); runs("Processing resumed") }
                else -> step()
            }
        }
        vm = RuntimeViewModel(device.client)
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(listOf(vm))
        device.close()
        Dispatchers.resetMain()
    }

    private fun runs(message: String = "Current runtime state retrieved", word: String = "active", cognitive: String = "WORK", queue: Int = 3) =
        200 to """{"data":{"success":true,"message":"$message","processor_state":"$word","cognitive_state":"$cognitive","queue_depth":$queue}}"""

    private fun isPaused(message: String = "Current runtime state retrieved") = runs(message, "paused")

    private fun step(point: String? = null, action: String? = null, ms: Double = 0.0) = 200 to """{"data":{"success":true,"message":"Single step completed: No additional info",
        "processor_state":"paused","cognitive_state":"WORK","queue_depth":2,"step_point":${point?.let { "\"$it\"" }},"processing_time_ms":$ms,"tokens_used":null,
        "step_result":${action?.let { """{"steps_processed":1,"results_by_round":{},"summary":{"step_point":"$point","step_data":{"selected_action":"$it","conscience_passed":true}}}""" }}}}"""

    private fun saysNo(message: String) = 200 to """{"data":{"success":false,"message":"$message","processor_state":"active"}}"""

    private val now get() = vm.runtimeData.value
    private val reads get() = device.sent("POST /v1/system/runtime/state").size

    /** Every pause, resume and step that was sent. The state read is a POST too, and changes nothing. */
    private fun pressed() = device.writes().map { it.substringAfterLast('/') }.filterNot { it == "state" }

    private suspend fun answered() = awaitThat("the read") { !now.loading && now.read != RuntimeRead.Idle }

    /** Opens the page over an AI assistant that is paused. */
    private suspend fun openPaused() {
        state = isPaused()
        vm.startPolling()
        answered()
        assertEquals(true, (now.read as RuntimeRead.Answered).paused)
    }

    /** What [act] presses gets no answer in between, however quick the AI assistant is, and then the one it came to. */
    private suspend fun press(act: () -> Unit) {
        device.keeps = { true }
        act()
        device.keeps = { false }
        answered()
    }

    // csd-case: CSD-024 runtime=ok
    // csd-case: CSD-024 runtime=failed
    // csd-case: CSD-024 runtime.answer=running
    // csd-case: CSD-024 runtime.answer=paused
    // csd-case: CSD-024 runtime.answer=forbidden
    // csd-case: CSD-024 runtime.answer=signed_out
    // csd-case: CSD-024 runtime.answer=held
    // csd-case: CSD-024 runtime.answer=not_here
    // csd-case: CSD-024 runtime.answer=throttled
    @Test
    fun each_answer_to_the_read_is_its_own() = runBlocking {
        suspend fun readOf(answer: Pair<Int, String>?): RuntimeRead {
            state = answer
            vm.refresh()
            answered()
            return now.read
        }
        vm.startPolling()
        answered()
        assertEquals(RuntimeRead.Answered(paused = false, cognitiveState = "WORK", queueDepth = 3), readOf(runs()))
        assertEquals(RuntimeRead.Answered(paused = true, cognitiveState = null, queueDepth = 0), readOf(runs(word = "paused", cognitive = "None", queue = 0)),
            "the word None is no state, and a 0 that was sent is a 0")
        assertEquals(RuntimeRead.Forbidden, readOf(MAY_NOT))
        assertEquals(RuntimeRead.Held, readOf(STOPPED))
        assertEquals(RuntimeRead.Lapsed(RefusedText.SESSION_ENDED), readOf(SIGNED_OUT))
        assertEquals(RuntimeRead.NotRead(ReadFailure.NotOnThisNode()), readOf(NOBODY))
        for (broken in listOf(BROKEN, null, 502 to "upstream", 200 to """{"data":null}""", runs(word = "unknown"))) {
            assertEquals(RuntimeRead.NotRead(ReadFailure.Failed(null)), readOf(broken), "$broken: a failed read, and no English of an exception with it")
        }
        assertEquals(RuntimeRead.NotRead(ReadFailure.Refused(RefusedText.TOO_MANY_REQUESTS)), readOf(TOO_MANY))
    }

    /** The view model outlives the page: the next visit opened on the last one's words, controls and steps. */
    @Test
    fun a_second_visit_starts_with_nothing_of_the_first() = runBlocking {
        openPaused()
        press { vm.singleStep() }
        acts = saysNo("Not paused")
        press { vm.resumeRuntime() }
        assertTrue(now.steps != null && now.actNote != null, "the first visit had something to leave behind: $now")
        vm.stopPolling()
        assertEquals(RuntimeData(), now, "nothing is held for the first moment of the next visit")
        device.keeps = { true }
        vm.startPolling()
        assertEquals(RuntimeData(read = RuntimeRead.Pending), now)
        state = runs()
        device.keeps = { false }
        answered()
        assertEquals(RuntimeData(read = RuntimeRead.Answered(false, "WORK", 3)), now)
    }

    /** Asked again, the old answer goes at once: it is not what holds now. */
    @Test
    fun a_refresh_draws_nothing_of_the_old_answer_and_takes_the_last_line_away() = runBlocking {
        openPaused()
        acts = saysNo("Not paused")
        press { vm.resumeRuntime() }
        device.keeps = { true }
        vm.refresh()
        assertEquals(RuntimeRead.Pending to null, now.read to now.actNote)
        val asked = reads
        vm.refresh()
        delay(200)
        assertTrue(reads <= asked + 1, "a second press while the read is out asks nothing more")
        state = BROKEN
        device.keeps = { false }
        answered()
        assertEquals(RuntimeRead.NotRead(ReadFailure.Failed(null)), now.read)
    }

    // csd-case: CSD-024 pause=done
    // csd-case: CSD-024 resume=done
    @Test
    fun a_pause_and_a_resume_are_what_the_ai_assistant_says_afterwards() = runBlocking {
        vm.startPolling()
        answered()
        press { vm.pauseRuntime() }
        assertEquals(true to null, (now.read as RuntimeRead.Answered).paused to now.actNote)
        press { vm.singleStep() }
        assertTrue(now.steps != null)
        press { vm.resumeRuntime() }
        assertEquals(false, (now.read as RuntimeRead.Answered).paused)
        assertNull(now.steps, "where a step stopped is over once it runs again")
        assertEquals(listOf("pause", "step", "resume"), pressed())
    }

    // csd-case: CSD-024 pause=refused
    // csd-case: CSD-024 resume=refused
    // csd-case: CSD-024 step=refused
    @Test
    fun a_no_is_said_with_its_reason_and_the_state_is_read_again() = runBlocking {
        suspend fun declined(act: RuntimeAct, answer: Pair<Int, String>, press: () -> Unit): Throwable {
            acts = answer
            val before = reads
            press(press)
            assertTrue(reads > before, "$act: the state is read again at once")
            val note = assertIs<RuntimeActNote.Declined>(now.actNote, "$act, $answer")
            assertEquals(act, note.act)
            return note.why
        }
        vm.startPolling()
        answered()
        assertEquals("Already paused", declined(RuntimeAct.PAUSE, saysNo("Already paused"), vm::pauseRuntime).message)
        for (answer in listOf(MAY_NOT, STOPPED, SIGNED_OUT)) declined(RuntimeAct.PAUSE, answer, vm::pauseRuntime)
        acts = 200 to DOES_IT
        press { vm.pauseRuntime() }
        press { vm.singleStep() }
        val steps = now.steps
        declined(RuntimeAct.RESUME, saysNo("Not paused"), vm::resumeRuntime)
        val why = declined(RuntimeAct.STEP, saysNo("Single step failed: Cannot single-step unless paused"), vm::singleStep)
        assertEquals("Cannot single-step unless paused", assertIs<RuntimeActionDeclined>(why).message, "the page says itself that no step was taken")
        assertEquals(steps, now.steps, "a step that was not taken moved nothing")
    }

    // csd-case: CSD-024 pause=failed
    // csd-case: CSD-024 resume=failed
    // csd-case: CSD-024 step=failed
    // csd-case: CSD-024 step_dispatch=failed
    @Test
    fun no_answer_is_not_a_no() = runBlocking {
        vm.startPolling()
        answered()
        for (answer in listOf(BROKEN, 503 to """{"detail":"Runtime control service not available"}""", 502 to "upstream", NOBODY, NO_ROUTE, null)) {
            acts = answer
            val before = reads
            press { vm.pauseRuntime() }
            assertEquals(RuntimeActNote.Unconfirmed, now.actNote, "$answer")
            assertTrue(reads > before, "$answer: the state is read again at once")
        }
        state = isPaused()
        vm.refresh()
        answered()
        acts = 200 to DOES_IT
        press { vm.singleStep() }
        acts = BROKEN
        press { vm.singleStep() }
        assertEquals(RuntimeActNote.Unconfirmed to null, now.actNote to now.steps, "nobody knows where it stands now")
        press { vm.resumeRuntime() }
        assertEquals(RuntimeActNote.Unconfirmed, now.actNote)
    }

    // csd-case: CSD-024 step=done:thinking
    // csd-case: CSD-024 step=done:dispatch
    // csd-case: CSD-024 step=done:unseen
    // csd-case: CSD-024 step_dispatch=done:thinking
    // csd-case: CSD-024 step_dispatch=done:dispatch
    // csd-case: CSD-024 step_dispatch=done:unseen
    @Test
    fun a_step_says_where_it_stopped_and_what_the_next_one_does() = runBlocking {
        openPaused()
        suspend fun stepped(answer: Pair<Int, String>): NextStep {
            acts = answer
            press { vm.singleStep() }
            return now.steps!!.next
        }
        assertEquals(NextStep.Thinking, stepped(step("perform_dmas", ms = 412.7)))
        assertEquals("PERFORM_DMAS" to 412L, now.steps!!.point to now.steps!!.timeMs)
        assertEquals(NextStep.Action("speak"), stepped(step("finalize_action", action = "speak")))
        assertEquals(setOf("PERFORM_DMAS", "FINALIZE_ACTION"), now.steps!!.passed)
        assertEquals(NextStep.Thinking, stepped(step("perform_action")))
        assertEquals(NextStep.Unseen, stepped(step("finalize_action")), "an action it does not name is an action nobody can see")
        assertEquals(NextStep.Unseen, stepped(step()), "AI assistant 3.1.1 does not say where a step stopped")
        assertEquals(null to null, now.steps!!.point to now.steps!!.timeMs, "a time of 0.0 is one it did not measure")
    }

    /** Somebody lets it run again from another screen: the timed read says so, and the steps of this one are over. */
    @Test
    fun an_answer_that_is_not_paused_ends_the_steps_and_a_read_that_fails_does_not() = runBlocking {
        openPaused()
        press { vm.singleStep() }
        state = BROKEN
        awaitThat("the timed read that failed") { now.read is RuntimeRead.NotRead }
        assertTrue(now.steps != null, "no answer says nothing of them")
        state = runs()
        awaitThat("the timed read") { (now.read as? RuntimeRead.Answered)?.paused == false }
        assertNull(now.steps)
    }

    /**
     * After a Resume the AI assistant may have run on, even when the next read finds it paused: what the last step said of the
     * next one is over, or that one would go out without the question and could carry out an action.
     */
    @Test
    fun a_resume_ends_the_steps_even_when_it_is_paused_again() = runBlocking {
        openPaused()
        for (answer in listOf(runs("Processing resumed"), BROKEN, null)) {
            acts = step("perform_dmas")
            press { vm.singleStep() }
            assertEquals(NextStep.Thinking, now.steps?.next)
            acts = answer
            press { vm.resumeRuntime() }
            assertEquals(true to null, (now.read as RuntimeRead.Answered).paused to now.steps, "$answer")
        }
    }

    /** Two presses before the screen has drawn the first one: the second was sent as well, and Step ran two steps. */
    @Test
    fun one_press_is_one_act_and_only_where_it_applies() = runBlocking {
        vm.pauseRuntime()
        press {
            vm.startPolling()
            vm.pauseRuntime()
        }
        vm.resumeRuntime()
        vm.singleStep()
        delay(200)
        assertEquals(emptyList(), pressed(), "nothing is sent before an answer, nor Resume and Step while it runs")
        press {
            repeat(3) { vm.pauseRuntime() }
            vm.resumeRuntime()
        }
        assertEquals(listOf("pause"), pressed())
        press {
            repeat(3) { vm.singleStep() }
            vm.resumeRuntime()
            vm.pauseRuntime()
        }
        assertEquals(listOf("pause", "step"), pressed())
        state = MAY_NOT
        vm.refresh()
        answered()
        vm.pauseRuntime()
        vm.resumeRuntime()
        vm.singleStep()
        delay(200)
        assertEquals(listOf("pause", "step"), pressed(), "a sign-in that may not see it changes nothing")
    }

    @Test
    fun a_press_that_is_out_when_the_page_is_left_is_not_sent_again_and_its_answer_is_not_the_next_visits() = runBlocking {
        vm.startPolling()
        answered()
        acts = saysNo("Already paused")
        device.keeps = { it.path.endsWith("/pause") }
        vm.pauseRuntime()
        vm.stopPolling()
        vm.startPolling()
        awaitThat("the next visit's read") { now.read is RuntimeRead.Answered }
        assertTrue(now.loading, "it may be changing just now")
        vm.pauseRuntime()
        val before = reads
        device.keeps = { false }
        answered()
        assertEquals(1, device.sent("POST /v1/system/runtime/pause").size)
        assertNull(now.actNote)
        awaitThat("the state asked again") { reads > before }
    }

    @Test
    fun a_step_names_its_action_wherever_the_answer_carries_it() {
        fun action(result: String) = parseRuntimeStepBody("""{"data":{"success":true,"step_result":$result}}""").let { it.stepPoint to it.selectedAction }
        assertEquals("FINALIZE_ACTION" to "tool", action("""{"step_point":"finalize_action","selected_action":"TOOL"}"""))
        assertEquals("FINALIZE_ACTION" to "speak", action("""{"summary":{"step_point":"finalize_action","step_data":{"selected_action":"speak"}}}"""))
        assertEquals(null to null, action("null"))
        assertEquals("", assertFailsWith<RuntimeActionDeclined> { parseRuntimeStepBody("""{"data":{"success":false}}""") }.message, "no reason was given, and none is made up")
    }

    private companion object {
        /** The act is done, and the state read says so from then on. */
        const val DOES_IT = "does it"
    }
}
