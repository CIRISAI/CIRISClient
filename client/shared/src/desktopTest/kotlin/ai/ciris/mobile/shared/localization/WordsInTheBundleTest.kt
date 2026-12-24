package ai.ciris.mobile.shared.localization

import ai.ciris.mobile.shared.NativeSignInResult
import ai.ciris.mobile.shared.auth.BrowserSignInResult
import ai.ciris.mobile.shared.auth.LoginOutcome
import ai.ciris.mobile.shared.auth.loginOutcomeOf
import ai.ciris.mobile.shared.auth.waitingInState
import ai.ciris.mobile.shared.backend.HomeHeldBy
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.FatalCode
import ai.ciris.mobile.shared.viewmodels.StartupError
import ai.ciris.mobile.shared.viewmodels.StartupPhase
import ai.ciris.mobile.shared.viewmodels.localizedText
import ai.ciris.mobile.shared.viewmodels.startupStepKey
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * **A key kept as data is drawn as the key itself where the bundle has no sentence under it.** The localization check
 * sees only a key written into a `localizedString("…")`; the launch and the sign-in keep theirs until the page is drawn,
 * so the page can turn with the language. Each of those keys is read here, and that nothing in its sentence is left open.
 */
class WordsInTheBundleTest {
    private fun assertSaid(key: String, given: Set<String> = emptySet(), at: String = key) {
        val said = FirstRunKit.english.getString(key)
        assertNotEquals(key, said, "no sentence for $key ($at)")
        val open = Regex("""\{(\w+)\}""").findAll(said).map { it.groupValues[1] }.toSet() - given
        assertEquals(emptySet(), open, "$at: values nobody gives to $key: $said")
    }

    private fun assertSaid(words: Words, at: String) {
        assertSaid(words.key, words.params.keys + words.named.keys, at)
        words.named.values.forEach { assertSaid(it, at = at) }
    }

    @Test
    fun everyKeyTheCodeNamesAsWordsIsASentence() {
        val named = Regex("""\b(?:Words|setStatusKey)\(\s*"([^"$]+)"(?:\s*,\s*(?:named = )?mapOf\(([^)]*)\))?""")
        val root = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin").map(::File).first { it.exists() }
        val found = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f -> named.findAll(f.readText()).map { f.name to it } }.toList()
        assertTrue(found.size > 25, "only ${found.size} keys were found: the scan is wrong, not the app")
        for ((file, m) in found) assertSaid(m.groupValues[1], Regex(""""(\w+)" to""").findAll(m.groupValues[2]).map { it.groupValues[1] }.toSet(), file)
    }

    @Test
    fun everyPhaseAndEveryStepOfTheLaunchIsASentence() {
        for (phase in StartupPhase.entries) assertSaid(phase.wordKey, at = phase.name)
        val steps = listOf(
            "creating_api", "configuring_middleware", "initializing_runtime", "registering_routes", "routes_registered", "api_ready",
            "checking_port", "binding_port", "starting_server", "server_listening", "server_ready",
            "Creating API", "Configuring middleware", "Initializing runtime", "Registering API routes", "Routes registered", "API application ready",
            "Checking port", "Binding to port", "Starting server", "listening on port", "ready for connections",
        )
        for (step in steps) assertSaid(assertNotNull(startupStepKey(step), step), at = step)
    }

    @Test
    fun everyFailureOfTheLaunchIsASentence() {
        val failures = HomeHeldBy.entries.map { StartupError.HomeInUse(it, "d") } + listOf(
            StartupError.Raw("d"), StartupError.Ended("d"), StartupError.NothingAnswered("http://u", 90, "d"), StartupError.NotInstalled("get it", "d"),
            StartupError.ServicesTimeout(1, 22), StartupError.OwnerUnread("http://u", 30, "d"), StartupError.OwnerRefused("auth.loopback_only", "d"),
            StartupError.Fatal(FatalCode("disk_space", mapOf("free_mb" to "1", "required_mb" to "50")), "d"),
            StartupError.Fatal(FatalCode("disk_space", mapOf("free_mb" to "1", "required_mb" to "50", "ciris_mb" to "9")), "d"),
            StartupError.Fatal(FatalCode("some_new_code", emptyMap()), "d"),
        )
        for (failure in failures) for (onIphone in listOf(false, true)) failure.localizedText(onIphone).let {
            assertSaid(it.key, it.params.keys, "$failure")
            listOfNotNull(it.titleKey, it.hintKey).forEach { key -> assertSaid(key, at = "$failure") }
        }
    }

    /** An iPhone runs CIRIS as a thread of the app, and no Retry starts one that has ended: it isn't told to press it. */
    @Test
    fun anIphoneIsToldToOpenTheAppAgainWhereItsCirisHasEnded() {
        fun said(onIphone: Boolean) = FirstRunKit.english.getString(StartupError.Ended("d").localizedText(onIphone).key)
        assertTrue("press retry" in said(onIphone = false).lowercase(), said(onIphone = false))
        assertTrue("retry" !in said(onIphone = true).lowercase(), said(onIphone = true))
        assertTrue("open it again" in said(onIphone = true), said(onIphone = true))
    }

    @Test
    fun everyOutcomeOfASignInAndEveryStateItWaitsInIsASentence() {
        val outcomes = listOf(
            LoginOutcome.NoAnswer(), LoginOutcome.NotLinked,
            loginOutcomeOf(NativeSignInResult.Error("Sign-in failed: 10")), loginOutcomeOf(NativeSignInResult.Error("The operation couldn't be completed.")),
            loginOutcomeOf(BrowserSignInResult.Refused("some.new_reason")) { false }, loginOutcomeOf(BrowserSignInResult.TimedOut(180)),
            loginOutcomeOf(BrowserSignInResult.BrowserNeverArrived(180)),
        )
        for (outcome in outcomes) assertSaid(assertNotNull(outcome?.words, "$outcome"), "$outcome")
        for (state in listOf("WAKEUP", "WORK", "PLAY", "SOLITUDE", "DREAM", "SHUTDOWN", "SOMETHING_NEW", null)) assertSaid(waitingInState(state), "$state")
    }
}
