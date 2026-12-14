package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.ActiveBackend
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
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
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * A backend that is already serving is not a startup (CIRISClient#459).
 *
 * The report, client 0.6.9 on a phone: a second `MainActivity` was created
 * while the process, the Python runtime and the node all lived. `startCIRIS()`
 * ran again, the server answered healthy on its first check at 805 ms, and the
 * screen then sat on "LOADING SERVICES 0 / 22" for about ten seconds: a backend
 * already running prints no new "service started" lines, so the wait ended only
 * on its "healthy for a while" branch. The person read it as a restart.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupAlreadyServingTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setup() {
        Dispatchers.setMain(dispatcher)
        // The agent's endpoint: a node-only one never waits on service lights at
        // all, and these tests are about that wait.
        ActiveBackend.reset()
    }

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest fun tearDown() {
        ActiveBackend.reset()
        Dispatchers.resetMain()
    }

    /**
     * A backend as the recreated screen meets it. [healthyAfterMs] is how long
     * `startServer()` polls before health answers: 0 is "healthy on the first
     * check". [serviceLines] are the `[SERVICE n/m]` lines it prints while it
     * is polled; a backend that is already running prints none.
     */
    private class Backend(
        private val healthyAfterMs: Long,
        private val serviceLines: Int = 0,
        private val prepSteps: Int = 0,
    ) : PythonRuntimeProtocol {
        private var onLine: ((String) -> Unit)? = null
        private var started = false
        private var printed = 0

        override val answeredFirstHealthCheck: Boolean get() = started && healthyAfterMs == 0L

        override suspend fun initialize(pythonHome: String): Result<Unit> {
            delay(41) // the report's "Python initialised in 41 ms"
            return Result.success(Unit)
        }

        override suspend fun startServer(): Result<String> {
            repeat(serviceLines) { n ->
                onLine?.invoke("[SERVICE ${n + 1}/22] Service${n + 1} STARTED")
                printed++
            }
            delay(healthyAfterMs + 764) // one health check: the report's 805 ms, less the 41
            started = true
            return Result.success(serverUrl)
        }

        override suspend fun startPythonServer(onStatus: ((String) -> Unit)?): Result<String> = startServer()
        override fun injectPythonConfig(config: Map<String, String>) = Unit
        override suspend fun checkHealth(): Result<Boolean> = Result.success(started)
        override suspend fun getServicesStatus(): Result<Pair<Int, Int>> = Result.success(printed to 22)
        override suspend fun getPrepStatus(): Result<Pair<Int, Int>> = Result.success(prepSteps to 8)
        override fun shutdown() = Unit
        override fun isInitialized(): Boolean = true
        override fun isServerStarted(): Boolean = started
        override val serverUrl: String = "http://localhost:8080"
        override fun setOutputLineCallback(callback: ((String) -> Unit)?) { onLine = callback }
    }

    private fun vm(backend: Backend) = StartupViewModel(backend, FakeCIRISApiClient())

    // ── the rule ────────────────────────────────────────────────────────────

    @Test
    fun healthy_on_the_first_check_with_no_lights_counted_skips_the_lights() {
        assertTrue(skipsStartupLights(healthyOnFirstCheck = true, prepCounted = 0, verifyCounted = 0, servicesCounted = 0))
    }

    @Test
    fun healthy_on_the_first_check_with_lights_already_counting_is_a_start() {
        assertFalse(skipsStartupLights(healthyOnFirstCheck = true, prepCounted = 3, verifyCounted = 0, servicesCounted = 0))
        assertFalse(skipsStartupLights(healthyOnFirstCheck = true, prepCounted = 0, verifyCounted = 5, servicesCounted = 0))
        assertFalse(skipsStartupLights(healthyOnFirstCheck = true, prepCounted = 0, verifyCounted = 0, servicesCounted = 1))
    }

    @Test
    fun a_server_that_had_to_be_waited_for_is_a_start() {
        assertFalse(skipsStartupLights(healthyOnFirstCheck = false, prepCounted = 0, verifyCounted = 0, servicesCounted = 0))
        assertFalse(skipsStartupLights(healthyOnFirstCheck = false, prepCounted = 8, verifyCounted = 11, servicesCounted = 22))
    }

    // ── the view model ──────────────────────────────────────────────────────

    @Test
    fun an_already_healthy_backend_is_READY_within_a_second_of_startCIRIS() = runTest(dispatcher) {
        // Healthy on the first check, and it prints no service lines.
        val vm = vm(Backend(healthyAfterMs = 0))

        vm.startCIRIS()
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(
            StartupPhase.READY, vm.phase.value,
            "a backend that was already serving must be READY within a second, not after the lights wait " +
                "(at ${currentTime}ms: ${vm.phase.value}, \"${vm.statusMessage.value}\")",
        )
        assertTrue(vm.backendAlreadyServing, "the view model must say the backend was already serving")
        assertTrue(vm.lightsSkipped.value, "no start, so no lights are drawn")
        // No count is invented for lights nobody counted.
        assertEquals(0, vm.servicesOnline.value)
        assertTrue(vm.startedServiceSlots.value.isEmpty())
    }

    @Test
    fun a_backend_that_had_to_be_waited_for_still_waits_on_its_lights() = runTest(dispatcher) {
        // Not healthy on the first check, and no lights: the existing wait, unchanged.
        val vm = vm(Backend(healthyAfterMs = 1_000))

        vm.startCIRIS()
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(StartupPhase.LOADING_SERVICES, vm.phase.value, "a real start waits on the service lights")
        assertFalse(vm.backendAlreadyServing)
        assertFalse(vm.lightsSkipped.value)

        advanceUntilIdle()
        assertEquals(StartupPhase.READY, vm.phase.value)
    }

    @Test
    fun healthy_on_the_first_check_with_lights_counting_keeps_the_lights() = runTest(dispatcher) {
        // It answered at once, but this launch saw service lights: a start, shown as one.
        val vm = vm(Backend(healthyAfterMs = 0, serviceLines = 4))

        vm.startCIRIS()
        advanceTimeBy(1_000)
        runCurrent()

        assertNotEquals(StartupPhase.READY, vm.phase.value, "lights already counting: the normal wait")
        assertFalse(vm.lightsSkipped.value)
        assertEquals(4, vm.servicesOnline.value)
        // It was serving all the same, which is what returning the person to their screen asks.
        assertTrue(vm.backendAlreadyServing)
    }

    @Test
    fun healthy_on_the_first_check_with_prep_counting_keeps_the_lights() = runTest(dispatcher) {
        val vm = vm(Backend(healthyAfterMs = 0, prepSteps = 3))

        vm.startCIRIS()
        advanceTimeBy(1_000)
        runCurrent()

        assertNotEquals(StartupPhase.READY, vm.phase.value)
        assertFalse(vm.lightsSkipped.value)
    }

    @Test
    fun retry_after_a_skipped_start_shows_its_lights_again() = runTest(dispatcher) {
        val vm = vm(Backend(healthyAfterMs = 0))
        vm.startCIRIS()
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(vm.lightsSkipped.value)

        vm.retry()
        assertFalse(vm.lightsSkipped.value, "a retry is a start until its first health check says otherwise")
    }
}
