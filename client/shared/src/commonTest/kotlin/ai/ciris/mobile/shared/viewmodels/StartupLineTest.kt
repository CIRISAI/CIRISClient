package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.platform.ActiveBackend
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The startup screen's heading and status line read one state (client 0.7.0).
 *
 * The report: on Windows, macOS and Android a first run's `end` still showed
 * "LOADING SERVICES · 25.0s" above "CIRIS is ready" (CIRISAgent runs 50667551922
 * and 50675152654). The ready line was written 1.2 s before the phase moved, and
 * the screen drew the two from separate flows. Both now come from
 * [StartupViewModel.line].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupLineTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setup() {
        Dispatchers.setMain(dispatcher)
        ActiveBackend.reset()
    }

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest fun tearDown() {
        ActiveBackend.reset()
        Dispatchers.resetMain()
    }

    /** A real start: health answers after a wait, and every service line is printed while it is polled. */
    private class Starting : PythonRuntimeProtocol {
        private var onLine: ((String) -> Unit)? = null
        private var started = false
        private var printed = 0
        override val answeredFirstHealthCheck: Boolean get() = false
        override suspend fun initialize(pythonHome: String): Result<Unit> = Result.success(Unit)
        override suspend fun startServer(): Result<String> {
            repeat(22) { n ->
                onLine?.invoke("[SERVICE ${n + 1}/22] Service${n + 1} STARTED")
                printed++
            }
            delay(2_000)
            started = true
            return Result.success(serverUrl)
        }
        override suspend fun startPythonServer(onStatus: ((String) -> Unit)?): Result<String> = startServer()
        override fun injectPythonConfig(config: Map<String, String>) = Unit
        override suspend fun checkHealth(): Result<Boolean> = Result.success(started)
        override suspend fun getServicesStatus(): Result<Pair<Int, Int>> = Result.success(printed to 22)
        override suspend fun getPrepStatus(): Result<Pair<Int, Int>> = Result.success(8 to 8)
        override fun shutdown() = Unit
        override fun isInitialized(): Boolean = true
        override fun isServerStarted(): Boolean = started
        override val serverUrl: String = "http://localhost:8080"
        override fun setOutputLineCallback(callback: ((String) -> Unit)?) { onLine = callback }
    }

    @Test
    fun the_ready_line_is_never_drawn_under_another_phase() = runTest(dispatcher) {
        val vm = StartupViewModel(Starting(), FakeCIRISApiClient())
        val ready = LocalizationHelper.getString("mobile.startup_runtime_ready")
        // Every line the screen could draw, with the routing phase at that moment.
        val seen = mutableListOf<Pair<StartupPhase, StartupLine>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.line.collect { seen += vm.phase.value to it }
        }

        vm.startCIRIS()
        advanceUntilIdle()

        assertEquals(StartupPhase.READY, vm.phase.value)
        val readyLines = seen.filter { (_, line) -> line.text == ready }
        assertTrue(readyLines.isNotEmpty(), "the start must say it is ready: $seen")
        // The case of the report: the ready line is up while routing has not yet moved.
        assertTrue(
            readyLines.any { (routing, _) -> routing != StartupPhase.READY },
            "the ready pause was not reached, so this test proves nothing: $seen",
        )
        // And in it, the heading already reads READY.
        readyLines.forEach { (_, line) ->
            assertEquals(StartupPhase.READY, line.phase, "\"$ready\" drawn under ${line.phase.displayName}")
        }
    }

    @Test
    fun a_phase_change_re_stamps_the_line() = runTest(dispatcher) {
        val vm = StartupViewModel(Starting(), FakeCIRISApiClient())
        vm.setStatusKey("mobile.status_checking_setup")
        vm.setPhase(StartupPhase.AUTHENTICATING)
        assertEquals(StartupLine(StartupPhase.AUTHENTICATING, Words(StartupPhase.AUTHENTICATING.wordKey)), vm.line.value)
        vm.setStatusKey("mobile.status_token_loaded")
        assertEquals(StartupLine(StartupPhase.AUTHENTICATING, Words("mobile.status_token_loaded")), vm.line.value)
        assertEquals(vm.line.value.text, vm.statusMessage.value, "the status line and the debug bundle's copy agree")
    }
}
