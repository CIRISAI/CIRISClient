package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ThemePickerDialog
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.primitives.WordScene.Companion.NO_SPACES
import ai.ciris.mobile.shared.ui.theme.BrightnessPreference
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.ui.theme.Ground
import ai.ciris.mobile.shared.viewmodels.LookChoice
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.prefs.AbstractPreferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **The look of the app on the settings page** (CSD-022): the 13 palettes and the three brightnesses are named in the
 * person's language, there and in the theme window, and a choice this device did not keep says so under itself.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LookSettingsDrawnTest {
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-look-${UUID.randomUUID()}")
    private val made = mutableListOf<ViewModel>()
    private val every = SUPPORTED_LANGUAGES.map { it.code }

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); home.mkdirs(); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); stopViewModels(made); Dispatchers.resetMain(); home.deleteRecursively() }

    // ── This device's store, which can refuse a value ────────────────────────

    private val held = ConcurrentHashMap<String, String>()
    private var refuses: (String) -> Boolean = { false }

    private inner class Store(parent: Store?, name: String) : AbstractPreferences(parent, name) {
        override fun putSpi(key: String, value: String) { check(!refuses(key)) { "the keyring is locked" }; held[key] = value }
        override fun getSpi(key: String): String? = held[key]
        override fun removeSpi(key: String) { held -= key }
        override fun removeNodeSpi() = Unit
        override fun keysSpi(): Array<String> = held.keys.toTypedArray()
        override fun childrenNamesSpi(): Array<String> = emptyArray()
        override fun childSpi(name: String): AbstractPreferences = Store(this, name)
        override fun syncSpi() = Unit
        override fun flushSpi() = Unit
    }
    private val store by lazy { Store(null, "") }
    private val storage by lazy { SecureStorage(home, home) { store } }
    private val api by lazy { CIRISApiClient("http://127.0.0.1:9", "tok") }

    /** The app as it starts: it reads what this device kept. */
    private fun start() = SettingsViewModel(storage, api, EnvFileUpdater(home)).also { made += it }

    private fun words(languages: List<String>) = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader()).also {
        runBlocking { it.initialize(); it.preloadLanguages(languages) }
    }

    // ── The names ────────────────────────────────────────────────────────────

    /** "Babydoll" and "Eggplant" stood there in Japanese and in Arabic. */
    @Test
    fun everyPaletteAndEveryBrightnessHasANameInEachLanguage() {
        val words = words(every)
        val keys = ColorTheme.entries.map { it.nameKey } + BrightnessPreference.entries.map { it.nameKey }
        val english = keys.map { FirstRunKit.english.getString(it) }
        for (language in every) {
            words.setTemporaryLanguage(language)
            val names = keys.map { words.getString(it) }
            assertTrue(names.none { it.isBlank() || it.startsWith("mobile.") || it.startsWith("[") }, "$language: $names")
            assertEquals(ColorTheme.entries.size, names.take(ColorTheme.entries.size).distinct().size, "two palettes with one name in $language: $names")
            // A few names are the same word in a few languages: gold is gold in German too.
            assertTrue(language == "en" || names.zip(english).count { (name, inEnglish) -> name == inEnglish } <= 3, "$language: $names")
        }
    }

    /** On a phone, and with larger text: no name with an ellipsis, none cut inside a word, all three of a row as high as each other. */
    @Test
    fun everyNameIsWholeOnAPhoneInEachLanguage() {
        val words = words(every)
        var textSize by mutableStateOf(1f)
        val settings = start()
        val wrong = mutableListOf<String>()
        WordScene(360, 9_000) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides words, LocalDensity provides Density(1f, textSize)) {
                    SettingsScreen(settings, api, storage, onNavigateBack = {}, onLogout = {}, onResetSetup = {}, hasAgent = false)
                }
            }
        }.use { page ->
            for (language in every) for (size in listOf(1f, 1.3f, 2f)) {
                words.setTemporaryLanguage(language)
                textSize = size
                page.frames(4)
                for (row in ColorTheme.entries.chunked(3)) {
                    val seen = row.map { theme ->
                        val tag = "chip_color_${theme.name.lowercase()}"
                        val name = page.laid(tag).single()
                        assertEquals(words.getString(theme.nameKey), name.text.layoutInput.text.text)
                        if (name.cut || (language !in NO_SPACES && name.broken().isNotEmpty())) wrong += "settings, $language, text at $size: $name ${name.broken()}"
                        FirstRunKit.registered.getValue(tag)
                    }
                    if (seen.map { it.h }.distinct().size != 1) wrong += "settings, $language, text at $size: $row of different heights: $seen"
                }
                for (brightness in BrightnessPreference.entries) {
                    val chip = FirstRunKit.registered.getValue("chip_brightness_${brightness.name.lowercase()}")
                    val name = page.laid("chip_brightness_${brightness.name.lowercase()}").single()
                    assertEquals(words.getString(brightness.nameKey), name.text.layoutInput.text.text)
                    if (chip.x < 0 || chip.x + chip.w > 360 || name.text.lineCount != 1 || name.cut) wrong += "settings, $language, text at $size: $name in $chip"
                }
            }
        }
        // The window over the top bar, whose tiles are narrower.
        WordScene(360, 3_000) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides words, LocalDensity provides Density(1f, textSize)) {
                    ThemePickerDialog(ColorTheme.SCARLET, BrightnessPreference.SYSTEM, {}, {}, {})
                }
            }
        }.use { page ->
            for (language in every) for (size in listOf(1f, 1.3f, 2f)) {
                words.setTemporaryLanguage(language)
                textSize = size
                page.frames(4)
                val texts = page.laid()
                for (key in ColorTheme.entries.map { it.nameKey } + BrightnessPreference.entries.map { it.nameKey } + "mobile.nav_app_theme") {
                    val name = texts.firstOrNull { it.text.layoutInput.text.text == words.getString(key) }
                    if (name == null) wrong += "window, $language, text at $size: ${words.getString(key)} is not among $texts"
                    else if (name.cut || (language !in NO_SPACES && name.broken().isNotEmpty())) wrong += "window, $language, text at $size: $name ${name.broken()}"
                }
            }
        }
        assertTrue(wrong.isEmpty(), "${wrong.size} are wrong: ${wrong.take(40)}")
    }

    /** Beside a longer "Yes, I'm interested" the second answer, "Not now", had room for a letter a line. */
    @Test
    fun bothAnswersAboutACommunityAreWholeOnAPhoneInEachLanguage() {
        val words = words(every)
        var textSize by mutableStateOf(1f)
        val settings = start()
        val wrong = mutableListOf<String>()
        WordScene(360, 9_000) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides words, LocalDensity provides Density(1f, textSize)) {
                    SettingsScreen(settings, api, storage, onNavigateBack = {}, onLogout = {}, onResetSetup = {}, hasAgent = false)
                }
            }
        }.use { page ->
            for (language in every) for (size in listOf(1f, 1.3f, 1.6f, 2f)) {
                words.setTemporaryLanguage(language)
                textSize = size
                page.frames(4)
                for (answer in listOf("yes", "no")) {
                    val said = page.laid("opt_settings_local_communities.$answer").single()
                    assertEquals(words.getString("mobile.setup_place_$answer"), said.text.layoutInput.text.text)
                    // As wide as it needs, or as the page is: a language without spaces has no word that could be broken.
                    val narrow = said.text.lineCount > 1 && said.place.width < 200
                    if (said.cut || narrow || said.place.right > 360 || (language !in NO_SPACES && said.broken().isNotEmpty())) {
                        wrong += "$language, text at $size: $said, ${said.text.lineCount} lines ${said.broken()}"
                    }
                }
            }
        }
        assertTrue(wrong.isEmpty(), "${wrong.size} are wrong: ${wrong.take(40)}")
    }

    /** The name of the palette that is chosen had that palette's own colour: white on white with "Contrast", yellow on yellow with "Gold". */
    @Test
    fun theNameOfTheChosenPaletteCanBeRead() {
        val settings = start()
        var look by mutableStateOf(Ground.PAPER to ColorTheme.SCARLET)
        WordScene(720, 9_000, inFull = true) {
            CompositionLocalProvider(LocalLocalization provides FirstRunKit.english, LocalDensity provides Density(2f)) {
                CirisTheme(ground = look.first, accent = look.second) {
                    SettingsScreen(settings, api, storage, onNavigateBack = {}, onLogout = {}, onResetSetup = {}, hasAgent = false)
                }
            }
        }.use { page ->
            for (ground in Ground.entries) for (palette in ColorTheme.entries) {
                look = ground to palette
                settings.setColorTheme(palette)
                page.frames(4)
                val name = page.laid("chip_color_${palette.name.lowercase()}").single()
                assertTrue(page.contrast(name.place) >= 4.5, "$palette on $ground: $name is ${page.contrast(name.place)} to 1")
            }
        }
    }

    /** The window over the top bar said "System", "Light", "Dark" and every palette in English. */
    @Test
    fun theThemeWindowSpeaksThePersonsLanguage() {
        val picked = mutableListOf<Any>()
        WordScene(360, 800) {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLocalization provides WordScene.wordsIn("de")) {
                    ThemePickerDialog(ColorTheme.SCARLET, BrightnessPreference.SYSTEM, { picked += it }, { picked += it }, {})
                }
            }
        }.use { page ->
            page.frames()
            val german = WordScene.wordsIn("de")
            val said = page.words()
            for (key in BrightnessPreference.entries.map { it.nameKey } + ColorTheme.entries.map { it.nameKey }) {
                assertTrue(german.getString(key) in said, "${german.getString(key)} is not in $said")
            }
            assertEquals(emptyList(), said.filter { it in listOf("System", "Light", "Dark", "Scarlet", "Forest", "Eggplant") })
        }
    }

    // ── What this device keeps ───────────────────────────────────────────────

    private inner class Page(val scene: WordScene) {
        fun until(what: String, holds: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!holds()) {
                assertTrue(System.currentTimeMillis() < end, "$what did not come: ${FirstRunKit.registered.mapValues { it.value.text }}")
                scene.frames(2)
                Thread.sleep(8)
            }
            scene.frames(3)
        }
        fun line(choice: LookChoice): String? = FirstRunKit.registered["txt_agent_settings_${choice.name.lowercase()}_unsaved"]?.text
        fun press(tag: String) {
            assertTrue(TestAutomation.triggerClick(tag), "$tag can't be pressed")
            scene.frames(4)
        }
    }

    private fun visit(settings: SettingsViewModel, check: Page.() -> Unit) {
        FirstRunKit.registered.clear()
        WordScene(520, 4200) {
            FirstRunKit.Themed { SettingsScreen(settings, api, storage, onNavigateBack = {}, onLogout = {}, onResetSetup = {}, hasAgent = false) }
        }.use { scene -> Page(scene).apply { until("the page") { controls.all { (_, control) -> control in FirstRunKit.registered } } }.check() }
    }

    private fun lost(what: String) = "Some changes didn't save on this device ($what). They'll go back to their previous values next time the app starts."

    private val controls = listOf(
        Triple(LookChoice.LIVE_BACKGROUND, "switch_live_background", "Live Memory Background"),
        Triple(LookChoice.THEME, "chip_color_forest", "Color Palette"),
        Triple(LookChoice.BRIGHTNESS, "chip_brightness_dark", "Brightness"),
        Triple(LookChoice.CLASSIC_VIZ, "switch_force_classic_viz", "Use classic visualization"),
    )

    /** It was drawn as chosen, was gone at the next start, and only the log knew. */
    // csd-case: CSD-022 kept=ok
    @Test
    fun aChoiceThisDeviceDidNotKeepIsSaidUnderIt() {
        for ((choice, control, name) in controls) {
            held.clear(); refuses = { it == choice.storedAs }
            val settings = start()
            visit(settings) {
                assertEquals(emptyList(), LookChoice.entries.filter { line(it) != null }, "before anything was pressed")
                press(control)
                until("the line under $choice") { line(choice) != null }
                assertEquals(lost(name), line(choice))
                assertEquals(listOf(choice), LookChoice.entries.filter { line(it) != null })
            }
            // Back on the page, it is still so.
            visit(settings) { until("the line of the last visit") { line(choice) == lost(name) } }
            // The next start draws what this device holds, and has nothing to say.
            refuses = { false }
            visit(start()) { assertEquals(null, line(choice)) }
        }
    }

    @Test
    fun aChoiceThatIsKeptAfterwardsTakesItsLineAway() {
        refuses = { true }
        val settings = start()
        visit(settings) {
            press("chip_color_forest")
            until("the line") { line(LookChoice.THEME) != null }
            refuses = { false }
            press("chip_color_lapis")
            until("the line to go") { line(LookChoice.THEME) == null }
        }
        assertEquals("LAPIS", runBlocking { storage.get("color_theme") }.getOrNull(), "kept by the palette's own name, whatever the person's language calls it")
        assertEquals(ColorTheme.LAPIS, start().colorTheme.value)
    }
}
