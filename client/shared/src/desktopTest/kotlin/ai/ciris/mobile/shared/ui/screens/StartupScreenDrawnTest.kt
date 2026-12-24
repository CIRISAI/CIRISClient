package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.backend.StartFailure
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.platform.ActiveBackend
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.LocalReducedMotion
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.viewmodels.DecidedOwnerReads
import ai.ciris.mobile.shared.viewmodels.FakeCIRISApiClient
import ai.ciris.mobile.shared.viewmodels.OwnerAnswer
import ai.ciris.mobile.shared.viewmodels.ReportingRuntime
import ai.ciris.mobile.shared.viewmodels.ReportingRuntime.Companion.URL
import ai.ciris.mobile.shared.viewmodels.ReportingRuntime.Companion.service
import ai.ciris.mobile.shared.viewmodels.StartupPhase
import ai.ciris.mobile.shared.viewmodels.StartupViewModel
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * THE STARTUP SCREEN AS DRAWN (CSD-080), read through its tags: the lights the runtime reported and no others, and why the
 * launch stopped, in the person's language.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StartupScreenDrawnTest {
    private val scheduler = TestCoroutineScheduler()

    /** Its own languages: this screen turns through them, and the kit's manager is every other test's. */
    private val words = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader())

    @BeforeTest fun setup() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        ActiveBackend.reset()
        FirstRunKit.arm()
        runBlocking { words.initialize() }
    }

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        ActiveBackend.reset()
        Dispatchers.resetMain()
    }

    private val lights = listOf("stat_startup_prep", "stat_startup_verify", "stat_startup_services")

    private fun text(tag: String): String? = FirstRunKit.registered[tag]?.text
    private fun drawn(tag: String): Boolean = tag in FirstRunKit.registered
    private fun said(key: String, vararg params: Pair<String, String>, language: String = "en"): String =
        runBlocking { words.getStringInLanguage(language, key, params.toMap()) }.also { assertNotEquals(key, it, "no sentence for $key") }

    private inner class Drawn(val vm: StartupViewModel, private val scene: FirstRunKit.Scene) {
        /** [ms] of the start, and then what is drawn. */
        fun after(ms: Long = 0) {
            scheduler.advanceTimeBy(ms)
            scheduler.runCurrent()
            scene.frames(4)
        }
    }

    private fun draw(runtime: ReportingRuntime, afterSetup: Boolean = false, check: Drawn.() -> Unit) {
        val vm = StartupViewModel(runtime, FakeCIRISApiClient(), nowMs = { scheduler.currentTime })
        FirstRunKit.Scene(420, 1600, 1f) {
            CompositionLocalProvider(LocalLocalization provides words, LocalReducedMotion provides true) {
                CirisTheme(ground = Ground.PAPER, accent = ColorTheme.SCARLET) { StartupScreen(vm, afterSetup = afterSetup) }
            }
        }.use { scene ->
            scene.frames(2)
            Drawn(vm, scene).check()
        }
    }

    // ── The start ───────────────────────────────────────────────────────────

    // csd-case: CSD-080 runtime=ok
    // csd-case: CSD-080 runtime.kind=started
    @Test
    fun aStartThatReportedNothingDrawsNoLights() = draw(ReportingRuntime()) {
        after(5_000)
        assertEquals("populated", text("state_startup_runtime"))
        assertEquals(said("startup.ready"), text("txt_startup_phase"))
        assertEquals(said("mobile.startup_runtime_ready"), text("txt_startup_status"))
        for (row in lights) assertFalse(drawn(row), "$row: ${text(row)}, which nobody counted")
    }

    @Test
    fun whatItReportedIsDrawnAgainstItsTotal() {
        val lines = listOf("[1/8] pydantic", "[2/8] pydantic_core", "VERIFY STEP 3/5 COMPLETE: OK (manifest)") + (1..10).map { service(it) }
        draw(ReportingRuntime(lines = lines, services = 10 to 22)) {
            after(12_000)
            assertEquals("populated", text("state_startup_runtime"))
            assertEquals(listOf<String?>("2/8", "3/11", "10/22"), lights.map(::text))
            // The node says that there is no AI assistant: its services are nobody's any more.
            vm.setClientMode(ClientMode.NODE)
            after()
            assertFalse(drawn("stat_startup_services"))
            assertEquals("2/8", text("stat_startup_prep"))
        }
    }

    // csd-case: CSD-080 runtime.kind=already_serving
    @Test
    fun aBackendThatWasAlreadyServingIsNoStart() = draw(ReportingRuntime(answeredFirstHealthCheck = true)) {
        after(100)
        assertEquals("populated", text("state_startup_runtime"), "it is not waited for")
        for (row in lights) assertFalse(drawn(row), row)
    }

    // csd-case: CSD-080 runtime=failed
    @Test
    fun aStartThatFailedSaysWhyAndStartsAgainOnRetry() {
        var fails = true
        val english = "Cannot connect to CIRIS server at $URL. Please ensure the server is running."
        val runtime = ReportingRuntime(start = { if (fails) Result.failure(StartFailure.NothingAnswered(URL, 600, english)) else Result.success(URL) })
        draw(runtime) {
            after(2_000)
            assertEquals("error", text("state_startup_runtime"))
            assertEquals(said("mobile.filter_error"), text("txt_startup_phase"))
            assertEquals(said("mobile.startup_node_unreachable_body", "url" to URL, "seconds" to "600"), text("txt_startup_error_reason"))
            assertFalse(drawn("txt_startup_error_hint"))
            assertFalse(drawn(StartupSetupTags.STATE), "whether it has an owner was never asked")
            fails = false
            assertTrue(TestAutomation.triggerClick("btn_startup_retry"))
            after(5_000)
            assertEquals(2, runtime.starts)
            assertEquals("populated", text("state_startup_runtime"))
            assertFalse(drawn("txt_startup_error_reason"))
        }
    }

    /** The rows a start had lit are its own picture, as while it is awaited: they stay under its error, until Retry. */
    @Test
    fun whatAStartHadCountedStaysUnderItsError() {
        val lines = listOf("[1/8] pydantic", "VERIFY STEP 3/5 COMPLETE: OK (manifest)", service(1))
        var fails = true
        val runtime = ReportingRuntime(lines = lines, start = { if (fails) Result.failure(IllegalStateException("ended")) else Result.success(URL) })
        draw(runtime) {
            after(2_000)
            assertEquals("error", text("state_startup_runtime"))
            assertEquals(listOf<String?>("1/8", "3/11", "1/22"), lights.map(::text))
            fails = false
            assertTrue(TestAutomation.triggerClick("btn_startup_retry"))
            after(500)
            assertEquals("loading_known", text("state_startup_runtime"))
            for (row in lights) assertFalse(drawn(row), "$row: ${text(row)}, which the new start has not counted")
        }
    }

    /** CIRIS answered, and its process ended while the node's address was waited for: the same error, not the host's English. */
    @Test
    fun aHostThatEndsWhileTheNodeIsWaitedForIsAStartThatFailed() {
        val english = "CIRIS ended with 1 while it was starting.\nTraceback (most recent call last):"
        val runtime = ReportingRuntime()
        draw(runtime) {
            after(5_000)
            assertFalse(runBlocking { vm.awaitNodeBound("http://127.0.0.1:4243", answers = { false }, ended = { english }) })
            after()
            assertEquals("error", text("state_startup_runtime"))
            assertEquals(said("mobile.startup_error_ended"), text("txt_startup_error_reason"))
            assertFalse(drawn(StartupNodeTags.STATE), "one error, not two")
            val asItCame = FirstRunKit.registered.filterValues { "CIRIS ended with" in it.text.orEmpty() }
            assertTrue(asItCame.isEmpty(), "drawn as the host said it: ${asItCame.keys}")
            assertTrue(TestAutomation.triggerClick("btn_startup_retry"))
            after(5_000)
            assertEquals(2, runtime.starts, "Retry starts it again")
            assertEquals("populated", text("state_startup_runtime"))
        }
    }

    // csd-case: CSD-080 runtime.kind=refused
    // csd-case: CSD-080 runtime.kind=refused:disk_space
    @Test
    fun anAssistantThatRefusesToStartIsSaidByItsReason() = draw(ReportingRuntime(services = 3 to 22, healthy = false)) {
        after(3_000)
        vm.onFatalLine("[FATAL_CODE] disk_space free_mb=22.2 required_mb=50 ciris_mb=531.4")
        vm.onFatalLine("[FATAL_EXIT] Insufficient disk space")
        after()
        assertEquals("refused", text("state_startup_runtime"))
        assertEquals(
            said("mobile.startup_fatal_disk_space", "free" to "22.2", "required" to "50", "ciris" to "531.4"),
            text("txt_startup_error_reason"),
        )
        assertTrue(drawn("txt_startup_error_hint"), "and what to do about it")
        assertTrue(drawn("btn_startup_retry"))
    }

    // ── Whether this device has an owner ────────────────────────────────────

    // csd-case: CSD-080 setup=failed
    // csd-case: CSD-080 owner_seen=failed
    @Test
    fun noAnswerWhetherItHasAnOwnerIsDrawnAsThat() = draw(ReportingRuntime(lines = listOf("[1/8] pydantic"))) {
        after(5_000)
        vm.onOwnerAsked()
        after()
        assertEquals("loading", text(StartupSetupTags.STATE))
        runBlocking { vm.onOwnerUnread(URL, OwnerAnswer.NotKnown("GET /v1/setup/status: API error: HTTP 503", 30), DecidedOwnerReads { error("no answer") }) }
        after()
        assertEquals("error", text(StartupSetupTags.STATE))
        assertEquals(said("mobile.startup_owner_unread_body", "url" to URL, "seconds" to "30"), text("txt_startup_error_reason"))
        assertEquals("populated", text("state_startup_runtime"), "CIRIS is up")
        assertEquals(said("startup.ready"), text("txt_startup_phase"), "so the heading does not say that it failed")
        assertEquals("1/8", text("stat_startup_prep"))
        assertTrue(drawn("btn_startup_retry"))
    }

    // csd-case: CSD-080 setup.kind=refused
    // csd-case: CSD-080 setup.kind=refused:auth.loopback_only
    @Test
    fun aNodeThatWillNotSayIsDrawnWithItsReason() = draw(ReportingRuntime()) {
        after(5_000)
        runBlocking { vm.onOwnerUnread(URL, OwnerAnswer.Refused("auth.loopback_only", "GET /v1/setup/status: 403 auth.loopback_only"), DecidedOwnerReads { false }) }
        after()
        assertEquals("refused", text(StartupSetupTags.STATE))
        assertEquals(said("auth.loopback_only"), text(StartupSetupTags.REFUSED))
        assertEquals(said("auth.loopback_only"), text("txt_startup_error_reason"))
        assertTrue(drawn("btn_startup_retry"))
    }

    /** The pass after the wizard asks it too, and has a look of its own until it fails. */
    @Test
    fun thePassAfterTheWizardSaysItUnderTheSameNames() = draw(ReportingRuntime(), afterSetup = true) {
        vm.onOwnerAsked()
        after()
        assertEquals("loading", text(StartupSetupTags.STATE))
        assertFalse(drawn("txt_startup_phase"), "the wizard's last step goes on: no phase word")
        runBlocking { vm.onOwnerUnread(URL, OwnerAnswer.NotKnown("no answer", 240), DecidedOwnerReads { error("no answer") }) }
        after()
        assertEquals("error", text(StartupSetupTags.STATE))
        assertEquals(said("mobile.startup_owner_unread_body", "url" to URL, "seconds" to "240"), text("txt_startup_error_reason"))
        assertTrue(drawn("btn_startup_retry"))
    }

    // ── The language ────────────────────────────────────────────────────────

    /** The screen turns through the languages while it waits, and the heading and the line stayed in English. */
    @Test
    fun theHeadingAndTheLineTurnWithTheLanguage() {
        runBlocking { words.preloadLanguages(listOf("de", "am")) }
        draw(ReportingRuntime(lines = listOf(service(1)), services = 1 to 22, healthy = false)) {
            after(3_000)
            assertEquals(StartupPhase.LOADING_SERVICES, vm.phase.value)
            for (language in listOf("de", "am")) {
                words.setTemporaryLanguage(language)
                after()
                // It may have turned on by itself: what counts is that both are in the language of the moment.
                val now = words.currentLanguage.value
                assertEquals(said("mobile.startup_phase_loading_services", language = now), text("txt_startup_phase"), now)
                assertEquals(said("mobile.status_loading_services", language = now), text("txt_startup_status"), now)
            }
        }
    }
}
