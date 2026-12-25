package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.backend.HomeHeldBy
import ai.ciris.mobile.shared.backend.HomeInUseException
import ai.ciris.mobile.shared.backend.StartFailure
import ai.ciris.mobile.shared.backend.silent
import ai.ciris.mobile.shared.localization.Words
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.platform.ActiveBackend
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import ai.ciris.mobile.shared.viewmodels.ReportingRuntime.Companion.URL
import ai.ciris.mobile.shared.viewmodels.ReportingRuntime.Companion.service
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A runtime whose every answer the test decides. Without any it is a computer's: it counts nothing. */
internal class ReportingRuntime(
    private val lines: List<String> = emptyList(),
    var services: Pair<Int, Int> = 0 to 0,
    var healthy: Boolean = true,
    /** It was serving before the app asked. */
    override val answeredFirstHealthCheck: Boolean = false,
    /** The steps before the start, as Android counts them: for the process, so the count outlives a start. */
    var prep: Pair<Int, Int> = 0 to 0,
    private val start: () -> Result<String> = { Result.success(URL) },
) : PythonRuntimeProtocol {
    var starts = 0
        private set
    private var onLine: ((String) -> Unit)? = null
    override suspend fun initialize(pythonHome: String): Result<Unit> = Result.success(Unit)
    override suspend fun startServer(): Result<String> {
        starts++
        if (!answeredFirstHealthCheck) delay(1_000)
        lines.forEach { onLine?.invoke(it) }
        return start()
    }
    override suspend fun startPythonServer(onStatus: ((String) -> Unit)?): Result<String> = startServer()
    override fun injectPythonConfig(config: Map<String, String>) = Unit
    override suspend fun checkHealth(): Result<Boolean> = Result.success(healthy)
    override suspend fun getServicesStatus(): Result<Pair<Int, Int>> = Result.success(services)
    override suspend fun getPrepStatus(): Result<Pair<Int, Int>> = Result.success(prep)
    override fun shutdown() = Unit
    override fun isInitialized(): Boolean = true
    override fun isServerStarted(): Boolean = starts > 0
    override val serverUrl: String = URL
    override fun setOutputLineCallback(callback: ((String) -> Unit)?) { onLine = callback }

    companion object {
        const val URL = "http://127.0.0.1:4243"
        fun service(n: Int) = "[SERVICE $n/22] Service$n STARTED"
    }
}

/** The node's two answers about its owner, as the test decides them. */
internal class DecidedOwnerReads(var answer: () -> Boolean) : OwnerReads {
    override suspend fun setupRequired(): Boolean = answer()
    override suspend fun owner(): String? {
        answer()
        return null
    }
}

/**
 * THE START SAYS WHAT WAS REPORTED TO IT, AND WHY IT STOPPED (CSD-080 section 2.2).
 *
 * A start that printed nothing ended on 8 of 8, 11 of 11 and every service lit; one whose console stopped in the middle
 * of its consolidation counted for good; and a device that did not say whether it has an owner was drawn as an engine
 * that had failed to start, or as a new device.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupReportedTest {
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

    private fun TestScope.vm(runtime: ReportingRuntime) = StartupViewModel(runtime, FakeCIRISApiClient(), nowMs = { currentTime })

    private fun TestScope.started(runtime: ReportingRuntime, ms: Long = 5_000): StartupViewModel = vm(runtime).also {
        it.startCIRIS()
        advanceTimeBy(ms)
        runCurrent()
    }

    // ── What was counted ────────────────────────────────────────────────────

    @Test
    fun aStartThatCountedNothingEndsReadyWithNothingCounted() = runTest(dispatcher) {
        val vm = started(ReportingRuntime())
        assertEquals(StartupPhase.READY, vm.phase.value)
        assertEquals(0, vm.prepStepsCompleted.value)
        assertEquals(0, vm.verifyStepsCompleted.value)
        assertEquals(0, vm.servicesOnline.value)
        assertEquals(emptySet(), vm.startedServiceSlots.value)
        assertFalse(vm.lightsSkipped.value, "it was a start, and shown as one")
    }

    @Test
    fun aStartThatStoppedCountingKeepsWhatItCounted() = runTest(dispatcher) {
        // Ten services, the first run's: ready once health has answered three times.
        val vm = started(ReportingRuntime(lines = listOf("[1/8] pydantic", "[2/8] pydantic_core") + (1..10).map { service(it) }, services = 10 to 22), ms = 12_000)
        assertEquals(StartupPhase.READY, vm.phase.value)
        assertEquals(2, vm.prepStepsCompleted.value, "the six it never reported stay dark")
        assertEquals(10, vm.servicesOnline.value)
        assertEquals((1..10).toSet(), vm.startedServiceSlots.value)
    }

    /** "18/22 services online" stood over the ten lights whose lines had come before the backend answered. */
    @Test
    fun eachServiceTheRuntimeCountsHasItsLight() = runTest(dispatcher) {
        val runtime = ReportingRuntime(lines = listOf(1, 2, 5).map { service(it) }, services = 18 to 22, healthy = false)
        val vm = started(runtime)
        assertEquals(18, vm.servicesOnline.value)
        assertEquals(18, vm.startedServiceSlots.value.size)
        assertTrue(vm.startedServiceSlots.value.containsAll(listOf(1, 2, 5)), "the lines it heard keep their own lights")
        // The iPhone answers 0 of 22 wherever it has no count: that takes no light away.
        runtime.services = 0 to 22
        advanceTimeBy(2_000)
        assertEquals(18, vm.servicesOnline.value)
        assertEquals(22, vm.totalServices.value)
    }

    // ── A start that ends ───────────────────────────────────────────────────

    @Test
    fun aConsoleThatStopsInItsConsolidationIsAnErrorAfterAMinute() = runTest(dispatcher) {
        val runtime = ReportingRuntime(lines = listOf(service(1), service(2), service(3), "[CONSOLIDATOR] Consolidating 5 of 9 periods"), services = 3 to 22, healthy = false)
        val vm = started(runtime, ms = 55_000)
        assertEquals("Consolidating 5 of 9 periods", vm.consolidatorStatus.value, "the line is still open")
        assertNull(vm.startupError.value)
        advanceTimeBy(10_000)
        assertEquals(StartupPhase.ERROR, vm.phase.value)
        assertEquals(StartupError.ServicesTimeout(3, 22), vm.startupError.value)
    }

    /** One that was only slow ends that error itself: a person who has gone away comes back to the app and not to it. */
    @Test
    fun oneThatWasOnlySlowEndsItsErrorItself() = runTest(dispatcher) {
        val runtime = ReportingRuntime(lines = listOf(service(1)), services = 1 to 22, healthy = false)
        val vm = started(runtime, ms = 65_000)
        assertIs<StartupError.ServicesTimeout>(vm.startupError.value)
        assertFalse(vm.retryIfAnswering())
        runtime.healthy = true
        runtime.services = 22 to 22
        assertTrue(vm.retryIfAnswering())
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(StartupPhase.READY, vm.phase.value)
        assertNull(vm.startupError.value)
    }

    @Test
    fun aComputersNodeThatStopsAnsweringIsSaidWithItsAddress() = runTest(dispatcher) {
        val vm = started(ReportingRuntime(healthy = false), ms = 65_000)
        val error = assertIs<StartupError.NothingAnswered>(vm.startupError.value)
        assertEquals(URL, error.url)
        assertEquals(60, error.seconds)
    }

    /** What the runtime says is English and for the log. What the person reads is a sentence of the bundle. */
    @Test
    fun aFailedStartIsSaidByItsKindAndNeverByItsEnglishText() = runTest(dispatcher) {
        val kinds = listOf(
            silent(URL) to StartupErrorText("mobile.startup_node_unreachable_body", mapOf("url" to URL, "seconds" to "600")),
            StartFailure.Ended("Cannot connect to CIRIS server. The process ended with code 1") to
                StartupErrorText(if (ai.ciris.mobile.shared.platform.isIOS()) "mobile.startup_error_ended_iphone" else "mobile.startup_error_ended"),
            StartFailure.NotInstalled("pip install --upgrade ciris-server", "Could not find the 'ciris-server' executable") to
                StartupErrorText("mobile.startup_error_not_installed", mapOf("command" to "pip install --upgrade ciris-server")),
            HomeInUseException("held", HomeHeldBy.ASSISTANT) to StartupErrorText("mobile.startup_error_home_assistant"),
            HomeInUseException("held", HomeHeldBy.ANOTHER_CIRIS) to StartupErrorText("mobile.startup_error_home_ciris"),
            HomeInUseException("held", HomeHeldBy.PORT) to StartupErrorText("mobile.startup_error_home_port"),
            StartFailure.NeverReady("not ready in 60 reads") to StartupErrorText("mobile.startup_services_timeout", mapOf("online" to "0", "total" to "22")),
            RuntimeException("FFI call returned -7") to StartupErrorText("mobile.startup_error_not_started"),
        )
        for ((failure, said) in kinds) {
            val vm = started(ReportingRuntime(start = { Result.failure(failure) }))
            assertEquals(StartupPhase.ERROR, vm.phase.value, "$failure")
            val reason = assertNotNull(vm.startupError.value, "$failure")
            assertEquals(said, reason.localizedText(), "$failure")
            if (reason !is StartupError.ServicesTimeout) assertEquals(failure.message, reason.detail, "the log keeps what the runtime said")
        }
    }

    // ── Retry ───────────────────────────────────────────────────────────────

    @Test
    fun retryLetsGoOfEveryAnswerOfTheLastLaunch() = runTest(dispatcher) {
        val runtime = ReportingRuntime(lines = listOf("[1/8] pydantic", service(1)), services = 1 to 22, healthy = false)
        val vm = started(runtime)
        vm.setClientMode(ClientMode.NODE)
        assertEquals(0, vm.totalServices.value)
        vm.onOwnerAsked()
        vm.onErrorDetected(StartupError.Raw("ended"))
        vm.retry()
        assertNull(vm.clientMode.value, "a kept NODE answer hid the service lights of the new start")
        assertEquals(22, vm.totalServices.value)
        assertEquals(1, vm.launches.value, "the app lets go of its own copies on this")
        assertEquals(listOf(0, 0, 0), listOf(vm.prepStepsCompleted.value, vm.verifyStepsCompleted.value, vm.servicesOnline.value))
        assertFalse(vm.askingOwner.value)
        assertNull(vm.startupError.value)
        advanceTimeBy(3_000)
        assertEquals(1, vm.servicesOnline.value, "and the new start's line has its light")
    }

    /**
     * A phone's counts are its process's and outlive a start. Over a start that still lives a Retry draws them again. Those
     * of a start that has ended end with it (`PythonRuntimeService`): kept, they were drawn as the new start's within
     * 100 ms, and 22 of 22 ended its wait at once.
     */
    @Test
    fun aRetryDrawsWhatTheRuntimeStillCounts() = runTest(dispatcher) {
        val runtime = ReportingRuntime(services = 10 to 22, healthy = false, prep = 8 to 8)
        val vm = started(runtime)
        val lights = { vm.prepStepsCompleted.value to vm.servicesOnline.value }
        assertEquals(8 to 10, lights())
        vm.onErrorDetected(StartupError.Raw("no answer"))
        vm.retry()
        advanceTimeBy(3_000)
        assertEquals(8 to 10, lights(), "the start still lives: they are its own")
        vm.onErrorDetected(StartupError.Raw("ended"))
        runtime.prep = 0 to 8
        runtime.services = 0 to 22
        advanceTimeBy(3_000)
        assertEquals(8 to 10, lights(), "what the start that failed had counted stays under its error")
        vm.retry()
        advanceTimeBy(3_000)
        assertEquals(0 to 0, lights(), "the new start has counted nothing yet")
        assertEquals(StartupPhase.LOADING_SERVICES, vm.phase.value, "and is waited for")
    }

    /** The start that ended was still being waited for: its time-out was drawn over the start the person had asked for. */
    @Test
    fun theLastLaunchsWaitDrawsNothingOverTheNewOne() = runTest(dispatcher) {
        val vm = started(ReportingRuntime(lines = listOf(service(1)), services = 1 to 22, healthy = false), ms = 30_000)
        vm.onFatalLine("[FATAL_EXIT] the store could not be opened")
        assertIs<StartupError.Ended>(vm.startupError.value)
        vm.retry()
        // The first wait would have ended at 61 s, the new one ends at 91 s.
        advanceTimeBy(40_000)
        assertNull(vm.startupError.value)
        assertEquals(StartupPhase.LOADING_SERVICES, vm.phase.value)
        advanceTimeBy(25_000)
        assertIs<StartupError.ServicesTimeout>(vm.startupError.value)
    }

    // ── Whether this device has an owner ────────────────────────────────────

    private val noAnswer = DecidedOwnerReads { error("Connection refused") }

    @Test
    fun noAnswerWhetherItHasAnOwnerIsNotAStartThatFailed() = runTest(dispatcher) {
        val vm = started(ReportingRuntime())
        val line = vm.line.value
        vm.onOwnerAsked()
        assertTrue(vm.askingOwner.value)
        vm.onOwnerUnread(URL, OwnerAnswer.NotKnown("GET /v1/setup/status: 503", 30), noAnswer)
        assertFalse(vm.askingOwner.value)
        assertEquals(StartupPhase.ERROR, vm.phase.value, "the launch stops: neither the wizard nor a sign-in opens")
        assertFalse(vm.hasError.value, "and no light turns red: the start had finished")
        assertEquals(line, vm.line.value, "the phase word goes on reading what the start came to")
        val said = assertNotNull(vm.startupError.value).localizedText()
        assertEquals("mobile.startup_owner_unread_body", said.key)
        assertEquals(mapOf("url" to URL, "seconds" to "30"), said.params)
        assertEquals("mobile.startup_owner_unread_title", said.titleKey)
    }

    @Test
    fun itGoesAwayWhenTheNodeSays() = runTest(dispatcher) {
        val runtime = ReportingRuntime()
        val vm = started(runtime)
        val reads = DecidedOwnerReads { error("Connection refused") }
        vm.onOwnerUnread(URL, OwnerAnswer.NotKnown("no answer", 30), reads)
        assertFalse(vm.retryIfAnswering())
        assertEquals(1, runtime.starts)
        reads.answer = { false }
        assertTrue(vm.retryIfAnswering())
        advanceTimeBy(5_000)
        runCurrent()
        assertNull(vm.startupError.value)
        assertEquals(StartupPhase.READY, vm.phase.value, "the launch runs again, and asks again")
        assertEquals(2, runtime.starts)
    }

    @Test
    fun aNodeThatRefusesToSayIsSaidByItsReasonAndNotAskedAgain() = runTest(dispatcher) {
        val vm = started(ReportingRuntime())
        val answering = DecidedOwnerReads { false }
        vm.onOwnerUnread(URL, OwnerAnswer.Refused("auth.loopback_only", "GET /v1/setup/status: 403 auth.loopback_only"), answering)
        val said = assertNotNull(vm.startupError.value).localizedText()
        assertEquals("auth.loopback_only", said.key)
        assertEquals("mobile.startup_owner_unread_title", said.titleKey)
        assertEquals(StartupPhase.ERROR, vm.phase.value)
        assertFalse(vm.retryIfAnswering(), "a no is not a silence: it stays until the person presses Retry")
        assertEquals(StartupPhase.ERROR, vm.phase.value)
    }

    @Test
    fun anAnswerDrawsNoError() = runTest(dispatcher) {
        val vm = started(ReportingRuntime())
        for (answer in listOf(OwnerAnswer.FirstRun, OwnerAnswer.Owned)) {
            vm.onOwnerAsked()
            vm.onOwnerUnread(URL, answer, noAnswer)
            assertFalse(vm.askingOwner.value)
            assertNull(vm.startupError.value)
            assertEquals(StartupPhase.READY, vm.phase.value)
        }
    }

    /** A CIRIS that does not come back after a reset or an erase is said as that (CSD-039), whichever way it is silent. */
    @Test
    fun afterAResetASilenceIsSaidAsTheResetsEnd() = runTest(dispatcher) {
        val lines = listOf("could not clear the graph", "exit 1")
        val notBack = NotBack("mobile.data_start_over_not_back", hint = null, tail = lines)
        suspend fun saidBy(stop: suspend (StartupViewModel) -> Unit): StartupError? = started(ReportingRuntime()).let { vm ->
            vm.notBack = { notBack }
            stop(vm)
            runCurrent()
            vm.startupError.value
        }
        for (error in listOf(
            saidBy { it.onOwnerUnread(URL, OwnerAnswer.NotKnown("no answer", 30), noAnswer) },
            saidBy { it.onFatalLine("[FATAL_EXIT] the store could not be cleared") },
        )) {
            assertEquals(notBack, assertIs<StartupError.NotBackAfterReset>(error).said)
            assertEquals(StartupErrorText("mobile.data_start_over_not_back", titleKey = null), error.localizedText())
        }
        // One with a cause of its own keeps it, and so does a node that refuses.
        assertIs<StartupError.OwnerRefused>(saidBy { it.onOwnerUnread(URL, OwnerAnswer.Refused("auth.loopback_only", "403"), noAnswer) })
    }

    // ── The words ───────────────────────────────────────────────────────────

    /** The heading's word and the line are keys: what is drawn is in the language of the moment, not of the start. */
    @Test
    fun theLineIsKeptAsWordsOfTheBundle() = runTest(dispatcher) {
        val vm = vm(ReportingRuntime())
        vm.onPrepStepCompleted(3)
        assertEquals(StartupLine(StartupPhase.PREPARING, Words("mobile.startup_preparing_progress", mapOf("current" to "3", "total" to "8"))), vm.line.value)
        vm.onVerifyLogMessage("VERIFY STEP 2/5 COMPLETE: OK (manifest)")
        assertEquals(Words("mobile.startup_attestation_progress", mapOf("current" to "2", "total" to "11")), vm.line.value.words)
        vm.onVerifyLogMessage("Unified attestation complete, valid=false, level=1, level_pending=false, checks_passed=5, checks_total=6")
        assertEquals(Words("mobile.startup_attestation_complete"), vm.line.value.words, "what it found is the trust shield's to say")
        for (phase in StartupPhase.entries) assertNotEquals(phase.displayName, phase.wordKey, "$phase is drawn by its log name")
    }
}
