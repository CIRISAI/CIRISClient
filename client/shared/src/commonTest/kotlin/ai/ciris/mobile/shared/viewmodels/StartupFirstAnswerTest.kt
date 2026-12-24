package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the person sees while a node changes its store at its first start: the waiting line, not an error (CSD-080 2.3). */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupFirstAnswerTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setup() = Dispatchers.setMain(dispatcher)
    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    /** A runtime whose start takes [seconds] and then answers, or ends with [failure]. */
    private class Slow(private val seconds: Int, private val failure: String? = null) :
        PythonRuntimeProtocol by FakePythonRuntime(servicesOnline = 22, healthy = true) {
        var line: ((String) -> Unit)? = null
        override fun setOutputLineCallback(callback: ((String) -> Unit)?) { line = callback }
        override suspend fun startServer(): Result<String> {
            delay(seconds * 1_000L)
            return failure?.let { Result.failure(Exception(it)) } ?: Result.success(serverUrl)
        }
    }

    private val waiting = LocalizationHelper.getString("mobile.startup_waiting_node", mapOf("seconds" to "0")).substringBefore("0")

    @Test
    fun the_waiting_line_runs_for_nine_minutes_and_no_error_is_drawn() = runTest(dispatcher) {
        val vm = StartupViewModel(Slow(9 * 60), FakeCIRISApiClient())
        vm.startCIRIS()
        for (at in listOf(30, 180, 530)) {
            advanceTimeBy(at * 1_000L - testScheduler.currentTime)
            assertTrue(vm.line.value.text.startsWith(waiting), "after $at s: ${vm.line.value}")
            assertEquals(StartupPhase.STARTING_SERVER, vm.phase.value)
            assertFalse(vm.hasError.value)
            assertNull(vm.errorMessage.value)
        }
        advanceTimeBy(30_000)
        assertFalse(vm.line.value.text.startsWith(waiting), "it answered: ${vm.line.value}")
        vm.setPhase(StartupPhase.READY); vm.setKeepTimerAlive(false)
        advanceUntilIdle()
    }

    @Test
    fun a_step_the_backend_names_stands_first() = runTest(dispatcher) {
        val slow = Slow(60)
        val vm = StartupViewModel(slow, FakeCIRISApiClient())
        vm.startCIRIS()
        advanceTimeBy(20_500)
        slow.line!!.invoke("[STARTUP] Registering API routes...")
        advanceTimeBy(1_000)
        assertEquals("mobile.startup_registering_routes", vm.line.value.words.key)
        // One the bundle has no words for is English from the console: it goes to the log and not on the screen.
        slow.line!!.invoke("[STARTUP] a step of its own")
        advanceTimeBy(500)
        assertEquals("mobile.startup_registering_routes", vm.line.value.words.key)
        assertEquals("a step of its own", vm.serverStartupStatus.value)
        advanceTimeBy(5_000)
        assertTrue(vm.line.value.text.startsWith(waiting), vm.line.value.text)
        advanceTimeBy(60_000)
        vm.setPhase(StartupPhase.READY); vm.setKeepTimerAlive(false)
        advanceUntilIdle()
    }

    @Test
    fun one_that_ended_is_an_error_at_once() = runTest(dispatcher) {
        val vm = StartupViewModel(Slow(40, failure = "it ended"), FakeCIRISApiClient())
        vm.startCIRIS()
        advanceTimeBy(42_000)
        assertEquals(StartupPhase.ERROR, vm.phase.value)
        assertEquals("it ended", vm.errorMessage.value)
        advanceUntilIdle()
    }

    @Test
    fun the_node_read_waits_ten_minutes_until_somebody_has_heard_it_and_stops_when_it_ended() = runTest(dispatcher) {
        val node = "http://127.0.0.1:4243"
        val vm = StartupViewModel(FakePythonRuntime(), FakeCIRISApiClient())
        assertFalse(vm.awaitNodeBound(node, answers = { false }, nowMs = { testScheduler.currentTime }))
        assertEquals(600_000L, testScheduler.currentTime)
        assertEquals(NodeWait.TimedOut(node, 600), vm.nodeWait.value)
        assertFalse(vm.awaitNodeBound(node, answers = { false }, ended = { "it ended" }, nowMs = { testScheduler.currentTime }))
        assertEquals(600_000L, testScheduler.currentTime)
        // The start's own error, in the bundle's words. What the host said of it is for the logs, never drawn as it came.
        assertEquals(StartupPhase.ERROR, vm.phase.value)
        assertEquals(StartupError.Ended("it ended"), vm.startupError.value)
        assertEquals(NodeWait.Idle, vm.nodeWait.value, "one error, not two")
        vm.setPhase(StartupPhase.READY); vm.setKeepTimerAlive(false)
        advanceUntilIdle()
    }

    @Test
    fun an_error_that_nothing_answered_goes_away_when_something_does() = runTest(dispatcher) {
        val runtime = FakePythonRuntime(serverSuccess = false, servicesOnline = 22)
        val vm = StartupViewModel(runtime, FakeCIRISApiClient())
        vm.startCIRIS()
        advanceUntilIdle()
        assertEquals(StartupPhase.ERROR, vm.phase.value)
        assertFalse(vm.retryIfAnswering(), "still silent")
        assertEquals(StartupPhase.ERROR, vm.phase.value)

        // The supervisor started it meanwhile.
        runtime.serverSuccess = true
        runtime.startServer()
        runtime.healthy = true
        assertTrue(vm.retryIfAnswering())
        assertNull(vm.errorMessage.value)
        advanceUntilIdle()
        assertEquals(StartupPhase.READY, vm.phase.value)
        assertFalse(vm.retryIfAnswering())
    }

    @Test
    fun an_error_with_another_cause_stays() = runTest(dispatcher) {
        val runtime = FakePythonRuntime(healthy = true)
        val vm = StartupViewModel(runtime, FakeCIRISApiClient())
        vm.onErrorDetected(StartupError.Raw("another cause"))
        runtime.initialize(""); runtime.startServer()
        assertFalse(vm.retryIfAnswering())
        assertEquals("another cause", vm.errorMessage.value)
    }

    @Test
    fun the_error_of_a_host_that_ended_goes_away_once_it_was_started_again() = runTest(dispatcher) {
        val runtime = FakePythonRuntime(servicesOnline = 22)
        val vm = StartupViewModel(runtime, FakeCIRISApiClient())
        assertFalse(vm.awaitNodeBound("http://127.0.0.1:4243", answers = { false }, ended = { "it ended" }, nowMs = { testScheduler.currentTime }))
        assertFalse(vm.retryIfAnswering(), "nobody has started it yet")
        assertEquals("it ended", vm.errorMessage.value)

        // The supervisor did.
        runtime.initialize(""); runtime.startServer()
        runtime.healthy = true
        assertTrue(vm.retryIfAnswering())
        assertNull(vm.startupError.value)
        advanceUntilIdle()
        assertEquals(StartupPhase.READY, vm.phase.value)
    }

    @Test
    fun the_node_reads_error_goes_away_too() = runTest(dispatcher) {
        val vm = StartupViewModel(FakePythonRuntime(), FakeCIRISApiClient())
        var up = false
        assertFalse(vm.awaitNodeBound("http://127.0.0.1:4243", answers = { up }, deadlineSeconds = 2, nowMs = { testScheduler.currentTime }))
        assertFalse(vm.retryIfAnswering())
        up = true
        assertTrue(vm.retryIfAnswering())
        assertEquals(NodeWait.Idle, vm.nodeWait.value)
        assertEquals(1, vm.nodeWaitRetries.value)
        vm.setPhase(StartupPhase.READY); vm.setKeepTimerAlive(false)
        advanceUntilIdle()
    }
}
