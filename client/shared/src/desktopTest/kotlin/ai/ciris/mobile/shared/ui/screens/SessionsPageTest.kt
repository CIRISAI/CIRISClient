package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.SessionsViewModel
import ai.ciris.mobile.shared.viewmodels.TransitionOutcome
import ai.ciris.mobile.shared.viewmodels.awaitThat
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Sessions: the state this visit read, and what a request came to** (CSD-011). Nothing of an earlier visit stands as the
 * AI assistant's state, a read that failed is one thing and an answer that names no state another, and a request that was
 * not taken says so (CIRISClient#700, #701, #704).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionsPageTest {

    private val made = mutableListOf<ViewModel>()
    private val on get() = FirstRunKit.registered
    private fun text(tag: String): String? = on[tag]?.text

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        FirstRunKit.arm()
    }

    @AfterTest
    fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    // ── The read and the request, on a real socket ──────────────────────────

    private val health = "/v1/system/health"
    private val move = "/v1/system/state/transition"
    private fun named(state: String?) = 200 to """{"data":{"status":"ok","role":"fabric-node","cognitive_state":${state?.let { "\"$it\"" }}}}"""
    private val took = 200 to """{"data":{"success":true,"message":"Transition to WORK initiated successfully","current_state":"work","previous_state":"dream"}}"""

    private fun device(vararg served: Pair<String, Pair<Int, String>>, block: suspend (PageDevice, SessionsViewModel) -> Unit) = PageDevice(*served).use { device ->
        val vm = SessionsViewModel(CIRISApiClient(device.url, "tok")).also { made += it }
        runBlocking { block(device, vm) }
    }

    private suspend fun SessionsViewModel.read() = awaitThat("the state") { !isLoading.value && !isTransitioning.value }

    // csd-case: CSD-011 health=ok
    @Test
    fun the_page_asks_as_it_opens_and_a_second_visit_starts_with_nothing_read() = device(health to named("work")) { device, vm ->
        vm.startPolling()
        assertTrue(vm.isLoading.value, "the read is out as the page opens, not 3 seconds later")
        vm.read()
        assertEquals("WORK", vm.currentState.value.state)
        vm.stopPolling()
        device.hold = CountDownLatch(1)
        val before = device.askedFor(health)
        vm.startPolling()
        assertEquals(CognitiveStateReading(), vm.currentState.value, "the last visit's state is no answer to this one")
        assertTrue(vm.isLoading.value)
        awaitThat("this visit's read, before the 3 seconds of a timed one", ms = 2_500) { device.askedFor(health) > before }
    }

    @Test
    fun a_press_of_refresh_is_loading_until_its_own_answer() = device(health to named("work")) { device, vm ->
        vm.startPolling()
        vm.read()
        device.routes[health] = named("dream")
        device.hold = CountDownLatch(1)
        vm.refresh()
        assertEquals(CognitiveStateReading(), vm.currentState.value)
        assertTrue(vm.isLoading.value)
        device.hold!!.countDown()
        vm.read()
        assertEquals("DREAM", vm.currentState.value.state)
    }

    // csd-case: CSD-011 health=failed
    @Test
    fun a_404_is_a_read_that_failed_and_an_answer_without_a_state_is_an_answer() {
        for (answer in listOf(404 to "", 503 to "{}")) device(health to answer) { _, vm ->
            vm.startPolling()
            vm.read()
            assertEquals("error", vm.currentState.value.failure?.stateWord(), "every device serves this route: ${answer.first}")
        }
        device(health to named(null)) { _, vm ->
            vm.startPolling()
            vm.read()
            assertEquals(CognitiveStateReading(answered = true), vm.currentState.value)
        }
    }

    // csd-case: CSD-011 transition_result=declined
    // csd-case: CSD-011 transition_result=unknown
    // csd-case: CSD-011 work=refused
    // csd-case: CSD-011 work=failed
    @Test
    fun a_request_that_was_not_taken_says_so_and_the_state_is_read_again() {
        val stopped = """{"detail":{"kind":"stopped_by_owner","message":"This agent was stopped by its owner","since":"2026-12-24T07:00:00Z"}}"""
        val nothingChanged = TransitionOutcome.Declined("mobile.telemetry_declined")
        val outcomes = listOf(
            (200 to """{"data":{"success":false,"message":"Transition to WORK could not be initiated","current_state":"dream"}}""") to nothingChanged,
            (400 to """{"detail":"Invalid target state 'WORK'."}""") to nothingChanged,
            (401 to """{"detail":"Invalid session token"}""") to TransitionOutcome.Declined("auth.session_expired"),
            (403 to """{"detail":"Insufficient permissions. Requires ADMIN role or higher."}""") to TransitionOutcome.Declined("mobile.sessions_error_forbidden"),
            (423 to stopped) to TransitionOutcome.Declined("notice.stop.text"),
            (503 to """{"detail":"Runtime control service not available"}""") to TransitionOutcome.Unknown,
            (404 to "") to TransitionOutcome.Unknown,
        )
        for ((answer, outcome) in outcomes) device(health to named("dream"), move to answer) { device, vm ->
            vm.initiateSession("WORK")
            vm.read()
            assertEquals(outcome, vm.transition.value, "${answer.first}")
            assertEquals("DREAM", vm.currentState.value.state, "what holds is read, whatever came of the request")
            assertEquals(1, device.sent.size, "nothing is sent again by itself")
            vm.refresh()
            assertNull(vm.transition.value, "a refresh clears the line about the last request")
        }
    }

    // csd-case: CSD-011 work=done
    @Test
    fun a_request_goes_out_once_and_leaving_does_not_take_it_back() = device(health to named("work"), move to took) { device, vm ->
        vm.startPolling()
        vm.read()
        device.hold = CountDownLatch(1)
        vm.initiateSession("WORK")
        vm.initiateSession("WORK")
        vm.stopPolling()
        assertTrue(vm.isTransitioning.value)
        device.hold!!.countDown()
        awaitThat("the request's answer") { !vm.isTransitioning.value }
        assertEquals(1, device.sent.size)
        assertNull(vm.transition.value)
    }

    @Test
    fun what_the_last_visits_request_came_to_is_not_said_on_the_next_one() = device(health to named("dream"), move to (503 to "{}")) { _, vm ->
        vm.startPolling()
        vm.read()
        vm.initiateSession("WORK")
        vm.read()
        assertEquals(TransitionOutcome.Unknown, vm.transition.value)
        vm.stopPolling()
        vm.startPolling()
        assertNull(vm.transition.value)
    }

    // ── The page, drawn and pressed ─────────────────────────────────────────

    private class Hand(val frames: () -> Unit) {
        fun press(tag: String) {
            assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${FirstRunKit.registered.keys}")
            frames()
        }
    }

    private val asked = mutableListOf<String>()

    private fun drawn(reading: CognitiveStateReading, loading: Boolean = false, transition: TransitionOutcome? = null, look: Hand.() -> Unit) {
        on.clear()
        FirstRunKit.Scene(500, 2000, 1f) {
            FirstRunKit.Themed {
                SessionsScreen(reading, isLoading = loading, onInitiateSession = { asked += it }, onRefresh = {}, transition = transition)
            }
        }.use { scene ->
            scene.frames(60)
            if (loading) scene.framesUntil { "btn_sessions_refresh__reason" in on }
            Hand { scene.frames(20) }.look()
        }
    }

    private fun held(state: String?) = CognitiveStateReading(state = state, answered = true)
    private val starts = listOf("dream", "play", "solitude")

    /** Everything that stands for the state: exactly one of the four is drawn. */
    private val blocks = listOf("state_sessions_agent_state__loading", "sessions_error", "sessions_state_unknown", "txt_sessions_current_state")

    @Test
    fun the_state_is_drawn_or_why_there_is_none_and_never_two_of_them() {
        for ((reading, loading, tag) in listOf(
            Triple(CognitiveStateReading(), false, blocks[0]),
            Triple(held("WORK"), true, blocks[0]),
            Triple(CognitiveStateReading(failure = ReadFailure.Failed(null)), false, blocks[1]),
            Triple(held(null), false, blocks[2]),
            Triple(held("WORK"), false, blocks[3]),
        )) drawn(reading, loading) {
            assertEquals(listOf(tag), blocks.filter { it in on }, "$reading, loading=$loading")
        }
        drawn(held(null)) { assertEquals("This device didn't say which state the AI assistant is in.", text("sessions_state_unknown")) }
    }

    @Test
    fun a_start_is_on_from_work_alone_and_says_why_it_is_off() {
        drawn(held("WORK")) {
            for (session in starts) assertFalse("btn_sessions_start_${session}__reason" in on, session)
            assertFalse("btn_return_to_work" in on)
            press("btn_sessions_start_dream")
            press("btn_confirm_session")
        }
        assertEquals(listOf("DREAM"), asked)
        for (reading in listOf(held("DREAM"), held("WAKEUP"), held(null), CognitiveStateReading())) drawn(reading) {
            for (session in starts) {
                assertEquals("A session starts only while the AI assistant is in WORK.", text("btn_sessions_start_${session}__reason"), "$reading")
                TestAutomation.triggerClick("btn_sessions_start_$session")
            }
            frames()
            assertFalse("btn_confirm_session" in on, "a start that is off is off for every hand")
        }
        assertEquals(listOf("DREAM"), asked)
    }

    @Test
    fun return_to_work_is_offered_from_the_three_sessions_and_no_other_state() {
        for (state in starts) drawn(held(state.uppercase())) {
            assertTrue("btn_return_to_work" in on, state)
            assertEquals(listOf("chip_sessions_${state}_active"), starts.map { "chip_sessions_${it}_active" }.filter { it in on })
        }
        for (state in listOf("WORK", "WAKEUP", "SHUTDOWN", "SETUP", "WAKEUP_ERROR", "SOMETHING")) drawn(held(state)) {
            assertEquals(state, text("txt_sessions_current_state"))
            assertFalse("btn_return_to_work" in on, state)
        }
        // Some AI assistants send the state in small letters: it is the same word of the bundle.
        drawn(held("work")) { assertEquals("WORK", text("txt_sessions_current_state")) }
        drawn(held("DREAM")) {
            press("btn_return_to_work")
            press("btn_confirm_session")
            assertEquals(listOf("WORK"), asked)
        }
    }

    @Test
    fun what_a_request_came_to_and_why_refresh_is_off_are_said() {
        drawn(held("DREAM"), transition = TransitionOutcome.Declined("mobile.sessions_error_forbidden")) {
            assertEquals("Only an administrator can change this AI assistant's cognitive state.", text("txt_sessions_transition_declined"))
        }
        drawn(held("DREAM"), transition = TransitionOutcome.Unknown) {
            assertEquals("No answer: it isn't known whether this was done.", text("txt_sessions_transition_unknown"))
        }
        drawn(held("WORK"), loading = true) { assertEquals("Loading", text("btn_sessions_refresh__reason")) }
    }
}
