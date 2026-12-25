package ai.ciris.mobile.shared.viewmodels

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A node that ANSWERS but whose gate probe fails must not leave Setup holding
 * forever (CIRISClient#149, second form).
 *
 * Setup will not compose the wizard until the gate probe (`/v1/system/health`
 * on the node) has told it whether there is an agent. That probe used to be
 * tried once inline: a throw left the gate unset with a log line and nothing
 * else, and an undetermined answer was retried for 60 s in the background and
 * then dropped silently. Either way Setup composed StartupScreen indefinitely.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupBrainProbeWaitTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setup() = Dispatchers.setMain(dispatcher)
    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private val target = "http://127.0.0.1:4243/v1/system/health"

    /** A gate probe that fails its first [failures] attempts, naming why, then resolves. */
    private class FakeGateProbe(
        private val failures: Int,
        private val failure: Exception = IllegalStateException("HTTP 500 from /v1/system/health"),
    ) {
        var attempts = 0
            private set
        suspend fun probe() {
            attempts++
            if (attempts <= failures) throw failure
        }
    }

    private fun vm() = StartupViewModel(FakePythonRuntime(), FakeCIRISApiClient())

    private fun TestScope.await(vm: StartupViewModel, gate: FakeGateProbe) =
        async { vm.awaitBrainProbe(target, gate::probe, deadlineSeconds = 90) { currentTime } }

    // csd-case: CSD-080 gate=ok
    @Test
    fun a_probe_that_fails_then_resolves_is_retried_on_the_backoff() = runTest(dispatcher) {
        val vm = vm()
        val gate = FakeGateProbe(failures = 2)
        val result = await(vm, gate)
        runCurrent()
        assertIs<NodeWait.Waiting>(vm.brainWait.value, "a failed probe must put the splash into a WAITING state")

        advanceUntilIdle()
        assertTrue(result.await())
        assertEquals(3, gate.attempts)
        assertEquals(750L, currentTime, "250 + 500 ms: the same backoff as the node bind")
        assertEquals(NodeWait.Idle, vm.brainWait.value)
    }

    @Test
    fun a_probe_that_never_succeeds_ends_in_an_error_and_retry_works() = runTest(dispatcher) {
        val vm = vm()
        val gate = FakeGateProbe(failures = Int.MAX_VALUE)
        val result = await(vm, gate)

        advanceTimeBy(89_000)
        runCurrent()
        assertIs<NodeWait.Waiting>(vm.brainWait.value, "inside the deadline: still waiting, and saying so")

        advanceUntilIdle()
        assertFalse(result.await())
        assertEquals(90_000L, currentTime, "the error lands ON the deadline")
        val timedOut = assertIs<NodeWait.TimedOut>(vm.brainWait.value, "past the deadline: an error, never a silent hold")
        assertEquals(target, timedOut.nodeUrl)
        assertEquals(90, timedOut.waitedSeconds)
        assertNull(timedOut.detail, "what failed is the app's own English: it is in the log, and not under the error")
        assertFalse(timedOut.assistantSilent, "and of an AI assistant nobody said a word")
        assertEquals(NodeWait.Idle, vm.nodeWait.value, "the node wait is a different question and stays untouched")

        val before = vm.brainProbeRetries.value
        vm.retryBrainProbe()
        assertEquals(NodeWait.Idle, vm.brainWait.value, "Retry clears the error")
        assertEquals(before + 1, vm.brainProbeRetries.value, "and relaunches the probe")
    }

    /** The usual way into that error: the node says an AI assistant is attached, which stays silent (`probeGateOnce`). */
    @Test
    fun an_ai_assistant_that_stays_silent_is_said_as_that() = runTest(dispatcher) {
        val vm = vm()
        val silent = AssistantSilent("the agent is folded into this node but not answering yet (folded=true, reachable=false)")
        val result = await(vm, FakeGateProbe(failures = Int.MAX_VALUE, failure = silent))
        advanceUntilIdle()
        assertFalse(result.await())
        assertEquals(NodeWait.TimedOut(target, 90, detail = null, assistantSilent = true), vm.brainWait.value)
    }
}
