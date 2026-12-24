package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.PythonRuntimeProtocol
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.nav.LocalInsideShell
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.screens.setup.SetupRig
import ai.ciris.mobile.shared.ui.screens.setup.SetupWizard
import ai.ciris.mobile.shared.viewmodels.FakeCIRISApiClient
import ai.ciris.mobile.shared.viewmodels.FakePythonRuntime
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.viewmodels.ServerConnectionViewModel
import ai.ciris.mobile.shared.viewmodels.StartupViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import java.nio.file.Files
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Help (CSD-042): reached from a page before sign-in too, and saying what is so on this device. */
class HelpDrawnTest {
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun tearDown() {
        stopViewModels(made)
        FirstRunKit.disarm()
        Dispatchers.resetMain()
    }

    private fun drawn(tag: String) = tag in FirstRunKit.registered
    private fun text(tag: String) = FirstRunKit.registered[tag]?.text
    private fun english(key: String, params: Map<String, String> = emptyMap()) =
        FirstRunKit.english.getString(key, params).also { assertFalse(it == key, "$key has no sentence") }

    private fun WordScene.press(tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "$tag takes no press; drawn: ${FirstRunKit.registered.keys.sorted()}")
        frames()
    }

    /** Tall enough that every section of the list is on it. */
    private fun page(words: LocalizationManager = FirstRunKit.english, content: @Composable () -> Unit) = WordScene(420, 4200) {
        FirstRunKit.Themed { CompositionLocalProvider(LocalLocalization provides words, content = content) }
    }.also { it.frames() }

    // ── Reached without the shell ────────────────────────────────────────────────────────────────

    @Test
    fun helpLiesOverThePageAndGivesItBackAsItWas() = page {
        HelpDoor("0.7.8") {
            var presses by remember { mutableIntStateOf(0) }
            TextButton(onClick = { presses++ }, modifier = Modifier.testableClickable("btn_page_act") { presses++ }) { Text("act") }
            Text("$presses", Modifier.testable("txt_page_presses", "$presses"))
            HelpLink()
        }
    }.use { s ->
        s.press("btn_page_act")
        s.press("btn_page_act")
        assertFalse(drawn("help_sections"), "nothing over the page yet")
        assertEquals(listOf(english("mobile.nav_help")), s.words("btn_help_open"))

        s.press("btn_help_open")
        assertTrue(drawn("help_sections"), "Help is over the page")
        s.press("btn_help_back")
        assertFalse(drawn("help_sections"), "and gone again")
        assertEquals("2", text("txt_page_presses"), "the page is as it was left")
    }

    /** The start ended while a person read Help over it: the app opened, and Help was gone with the starting page. */
    @Test
    fun helpStaysWhenTheAppOpensBehindIt() {
        val inShell = mutableStateOf(false)
        page {
            HelpDoor("0.7.8", offered = !inShell.value) {
                if (inShell.value) Text("home", Modifier.testable("txt_page_home", "home"))
                HelpLink()
            }
        }.use { s ->
            s.press("btn_help_open")
            s.press("item_help_limits")
            inShell.value = true
            s.frames()
            assertTrue(drawn("help_sections"), "Help went with the starting page")
            assertTrue(s.words("txt_help_answer.limits").isNotEmpty(), "and what was being read is still open")
            s.press("btn_help_back")
            assertFalse(drawn("help_sections"))
            assertEquals("home", text("txt_page_home"), "closing it leads to the app")
            assertFalse(drawn("btn_help_open"), "where Help is a row of More")
        }
        // CIRISApp has no Compose harness, so its source is read: one door stands around the pages without a shell and the shell.
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        val app = roots.map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()
        val behindTheDoor = app.substringAfter("HelpDoor(nodeVersion, offered = !showSidebar) {").substringBefore("SignOutConfirm(")
        for (drawn in listOf("if (!showSidebar)", "DestinationsShell(")) assertTrue(drawn in behindTheDoor, "$drawn is not behind the door to Help")
    }

    /** The page behind Help is there and out of reach: a key meant for Help never comes to what lies under it. */
    @Test
    fun noKeyReachesThePageBehindHelp() {
        val reached = mutableListOf<String>()
        var inField = false
        fun Modifier.noted(name: String) = onFocusChanged { if (it.isFocused) reached += name; if (name == "field") inField = it.isFocused }
        val typed = mutableStateOf("Ada")
        page {
            HelpDoor("0.7.8") {
                Column {
                    BasicTextField(typed.value, { typed.value = it }, Modifier.noted("field"), singleLine = true)
                    TextButton(onClick = {}, modifier = Modifier.noted("act")) { Text("act") }
                    HelpLink()
                }
            }
        }.use { s ->
            s.key(Key.Tab)
            s.key(Key.Tab)
            s.key(Key.Tab, shift = true)
            assertEquals(listOf("field", "act", "field"), reached, "with the page in front the keyboard comes to its field and its act")
            assertTrue(inField)

            s.press("btn_help_open")
            assertFalse(inField, "the field lets go of the keyboard")
            reached.clear()
            for (back in listOf(false, true)) repeat(16) { s.key(Key.Tab, shift = back) }
            assertTrue(drawn("help_sections"), "Help is still what is read")
            assertEquals(emptyList(), reached, "nothing behind it is reached")
        }
    }

    @Test
    fun aPageWithoutADoorDrawsNoLink() = page { HelpLink() }.use { assertFalse(drawn("btn_help_open")) }

    /** Inside the shell Help is a row of More, and the shell's own back leaves it. */
    @Test
    fun insideTheShellHelpDrawsNoArrowOfItsOwn() = page {
        CompositionLocalProvider(LocalInsideShell provides true) { HelpScreen(onNavigateBack = {}, deviceVersion = null) }
    }.use {
        assertTrue(drawn("help_sections"))
        assertFalse(drawn("btn_help_back"))
    }

    /** A runtime that is still starting, for as long as the test looks. */
    private class Starting : PythonRuntimeProtocol by FakePythonRuntime() {
        override suspend fun startServer(): Result<String> = awaitCancellation()
    }

    /** Every page the app draws without the shell opens Help and gets the person back to itself. */
    @Test
    fun everyPageBeforeSignInOpensHelp() {
        val home = Files.createTempDirectory("help-").toFile()
        val kept = Preferences.userRoot().node("ai.ciris.test.help")
        try {
            val address = ServerConnectionViewModel(CIRISApiClient("http://127.0.0.1:9", null), null, SecureStorage(home, home) { kept }).also { made += it }
            val launch = StartupViewModel(Starting(), FakeCIRISApiClient()).also { made += it }
            val afterSetup = StartupViewModel(Starting(), FakeCIRISApiClient()).also { made += it }
            SetupRig().use { setup ->
                val pages = linkedMapOf<String, @Composable () -> Unit>(
                    "sign in" to { LoginScreen(onGoogleSignIn = {}, onLocalLogin = {}, isFirstRun = false) },
                    "the address of a device" to { ServerConnectionScreen(address, onBack = {}) },
                    "a device that is too old" to { NodeTooOldForAppScreen() },
                    "the mesh was upgraded" to { MeshUpgradedScreen(onContinue = {}) },
                    "the start" to { StartupScreen(launch) },
                    "the wait after setup" to { StartupScreen(afterSetup, afterSetup = true) },
                    "setup" to { SetupWizard(viewModel = setup.vm, sources = setup.sources, onFinished = {}, providerSignIn = null, claimPin = { null }, openBrowser = { false }) },
                )
                for ((name, content) in pages) page { HelpDoor("0.7.8", page = content) }.use { s ->
                    assertTrue(drawn("btn_help_open"), "$name has no way to Help; drawn: ${FirstRunKit.registered.keys.sorted()}")
                    s.press("btn_help_open")
                    assertEquals(english("mobile.help_version_device", mapOf("version" to "v0.7.8")), text("txt_help_device_version"), "$name opens Help")
                    s.press("btn_help_back")
                    assertFalse(drawn("help_sections"), "$name is back")
                }
            }
        } finally {
            kept.removeNode()
            home.deleteRecursively()
        }
    }

    /** The starting page turns through the languages; Help over it is read in the person's own. */
    @Test
    fun theStartStopsTurningThroughTheLanguagesWhileHelpIsRead() {
        val home = Files.createTempDirectory("help-").toFile()
        val kept = Preferences.userRoot().node("ai.ciris.test.help.turn")
        try {
            val words = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(home, home) { kept }, LocalizationResourceLoader())
            runBlocking { words.initialize() }
            val launch = StartupViewModel(Starting(), FakeCIRISApiClient()).also { made += it }
            page(words) { HelpDoor(null) { StartupScreen(launch) } }.use { s ->
                s.until("the page to turn to another language") { words.currentLanguage.value != "en" }
                s.press("btn_help_open")
                s.until("the person's own language") { words.currentLanguage.value == "en" }
                val end = System.nanoTime() + 3_000_000_000L
                while (System.nanoTime() < end) {
                    Thread.sleep(50)
                    s.frames(1)
                    assertEquals("en", words.currentLanguage.value, "it turned under the reader")
                }
                s.press("btn_help_back")
                s.until("the page to turn again") { words.currentLanguage.value != "en" }
            }
        } finally {
            kept.removeNode()
            home.deleteRecursively()
        }
    }

    // ── What it says ─────────────────────────────────────────────────────────────────────────────

    private val sections = listOf("getting_started", "features", "settings", "privacy", "troubleshooting", "limits")

    private fun WordScene.answers(section: String): List<String> {
        press("item_help_$section")
        return words("txt_help_answer.$section")
    }

    @Test
    fun theLimitsOfThisAppAreSaidEachWithThePlaceThatSaysSo() = page { HelpScreen(onNavigateBack = {}, deviceVersion = null) }.use { s ->
        assertEquals(english("mobile.help_section_limits"), text("row_help_section.limits"))
        val limits = listOf("translation" to "CC 1.15.4", "scores" to "CC 3.4.5", "removed_device" to "CC 4.5.12.1, CC 3.3.6.1", "deletion" to "CC 3.3.1")
        assertEquals(
            limits.flatMap { (id, cc) -> listOf(english("mobile.help_q_limit_$id"), english("mobile.help_a_limit_$id"), cc) },
            s.answers("limits"),
        )
    }

    @Test
    fun theAnswersSayWhatThisDeviceKeepsAndWhatErasingDoes() = page { HelpScreen(onNavigateBack = {}, deviceVersion = null) }.use { s ->
        val said = sections.associateWith { s.answers(it).joinToString("\n") }
        assertTrue("one of ${SUPPORTED_LANGUAGES.size} languages" in said.getValue("settings"), said["settings"])
        assertTrue(english("mobile.help_a_memory_graph") in said.getValue("features"), said["features"])
        assertTrue(english("mobile.help_a_data_kept") in said.getValue("privacy") && english("mobile.help_a_data_erase") in said.getValue("privacy"), said["privacy"])
        // What the old answers promised and nothing here does.
        for (claim in listOf("GDPR", "16 supported", "data export", "Identity, User, Service, Community", "securely stored")) {
            assertFalse(claim in said.values.joinToString("\n"), "\"$claim\" is said")
        }
    }

    @Test
    fun theVersionsAreTheAppsOwnAndTheDevicesAsItAnswered() {
        page { HelpScreen(onNavigateBack = {}, deviceVersion = "0.7.8") }.use { s ->
            assertTrue(text("txt_help_version").orEmpty().startsWith("This app: v"), text("txt_help_version"))
            assertEquals("This device: v0.7.8", text("txt_help_device_version"))
            assertTrue("This device: v0.7.8" in s.words("card_help_about"))
        }
        page { HelpScreen(onNavigateBack = {}, deviceVersion = null) }.use {
            assertEquals("This device hasn't answered, so its version isn't known.", text("txt_help_device_version"))
        }
    }

    /** It said "All rights reserved" of software whose LICENSE file gives them to everyone. */
    @Test
    fun theLicenceIsTheOneOfTheLicenseFile() {
        val file = listOf("LICENSE", "../LICENSE", "../../LICENSE").map { File(it) }.first { it.exists() }
        assertEquals(listOf("GNU AFFERO GENERAL PUBLIC LICENSE", "Version 3, 19 November 2007"), file.readLines().take(2).map { it.trim() })
        page { HelpScreen(onNavigateBack = {}, deviceVersion = null) }.use { s ->
            assertEquals("© 2024 CIRIS AI. CIRIS is free software under the GNU AGPL, version 3.", s.words("card_help_about").last())
        }
        val words = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader())
        runBlocking { words.initialize(); words.preloadLanguages(SUPPORTED_LANGUAGES.map { it.code }) }
        val without = SUPPORTED_LANGUAGES.map { it.code }.filterNot { words.setTemporaryLanguage(it); "GNU AGPL" in words.getString("mobile.help_copyright") }
        assertEquals(emptyList(), without, "the languages that don't name it")
    }

    @Test
    fun theArrowOfASectionSpeaksThePersonsLanguage() {
        val german = WordScene.wordsIn("de")
        page(german) { HelpScreen(onNavigateBack = {}, deviceVersion = null) }.use { s ->
            assertEquals(listOf(german.getString("mobile.common_expand")), s.spoken("row_help_section.limits"))
            s.press("item_help_limits")
            assertEquals(listOf(german.getString("mobile.common_collapse")), s.spoken("row_help_section.limits"))
            assertFalse(s.spoken().any { it in setOf("Expand", "Collapse", "Back") }, "${s.spoken()}")
        }
    }
}
