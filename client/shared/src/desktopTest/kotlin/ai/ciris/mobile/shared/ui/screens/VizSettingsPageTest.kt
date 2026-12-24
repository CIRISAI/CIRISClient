package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.graph.CellVizConfig
import ai.ciris.mobile.shared.ui.screens.graph.CellVizConfigStore
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **The page that tunes the cell, over this device's own store** (CSD-026, CIRISClient#703): the real page and its view
 * model, over a store that can refuse a value. The page asks no server anything.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VizSettingsPageTest {
    private val home = File(System.getProperty("java.io.tmpdir"), "ciris-viz-page-${UUID.randomUUID()}")
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); home.mkdirs(); FirstRunKit.arm() }
    @AfterTest fun disarm() {
        FirstRunKit.disarm(); stopViewModels(made); Dispatchers.resetMain()
        home.deleteRecursively()
    }

    // ── This device's store ──────────────────────────────────────────────────

    private val held = ConcurrentHashMap<String, String>()
    private var refuses: (String) -> Boolean = { false }
    private var writes = 0

    private inner class Store(parent: Store?, name: String) : AbstractPreferences(parent, name) {
        override fun putSpi(key: String, value: String) { check(!refuses(key)) { "the keyring is locked" }; writes++; held[key] = value }
        override fun getSpi(key: String): String? = held[key]
        override fun removeSpi(key: String) { check(!refuses(key)) { "the keyring is locked" }; held -= key }
        override fun removeNodeSpi() = Unit
        override fun keysSpi(): Array<String> = held.keys.toTypedArray()
        override fun childrenNamesSpi(): Array<String> = emptyArray()
        override fun childSpi(name: String): AbstractPreferences = Store(this, name)
        override fun syncSpi() = Unit
        override fun flushSpi() = Unit
    }
    private val store by lazy { Store(null, "") }
    private fun heldSettings() = held.keys.filter { it.startsWith(CellVizConfigStore.KEY_PREFIX) }

    /** The app as it starts: it reads what this device kept. */
    private fun start() = SettingsViewModel(SecureStorage(home, home) { store }, CIRISApiClient("http://127.0.0.1:9", "tok"), EnvFileUpdater(home)).also { made += it }

    // ── The page ─────────────────────────────────────────────────────────────

    private inner class Page(val scene: FirstRunKit.Scene) {
        fun until(what: String, holds: () -> Boolean) {
            val end = System.currentTimeMillis() + 15_000
            while (!holds()) {
                assertTrue(System.currentTimeMillis() < end, "$what did not come: ${FirstRunKit.registered.mapValues { it.value.text }}")
                scene.frames(2)
                Thread.sleep(8)
            }
            scene.frames(3)
        }
        operator fun get(tag: String): String? = FirstRunKit.registered[tag]?.text
        operator fun contains(tag: String) = tag in FirstRunKit.registered
        fun press(tag: String) {
            until(tag) { tag in this }
            assertTrue(TestAutomation.triggerClick(tag), "$tag can't be pressed")
            scene.frames(4)
        }
        fun drag(tag: String, to: String) {
            until(tag) { tag in this }
            TestAutomation.requestTextInput(tag, to, clearFirst = true)
            scene.frames(10)
        }
        fun gone(tag: String) = until("$tag to go") { tag !in this }
    }

    private fun visit(settings: SettingsViewModel, capable: Boolean = true, check: Page.() -> Unit) {
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(520, 5200, 1f) {
            FirstRunKit.Themed { VizSettingsScreen(settings, onBack = {}, cellCapable = capable) }
        }.use { Page(it).check() }
    }

    private val d = CellVizConfig.DEFAULT
    private fun notSaved(count: Int) =
        "Some changes didn't save on this device ($count of 23 settings). They'll go back to their previous values next time the app starts."

    // csd-case: CSD-026 save=done
    @Test
    fun whatTheLastMoveDrewIsWhatTheNextStartReads() {
        val settings = start()
        visit(settings) {
            press("viz_settings_minOpenings_plus")
            until("the step") { this["viz_settings_minOpenings"] == "4" }
            for (at in listOf("20.0", "7.5", "12.5")) drag("viz_settings_rotationDegPerSec", at)
            until("the last position") { this["viz_settings_rotationDegPerSec"] == "12.5" }
            assertFalse("viz_settings_error" in this)
        }
        assertEquals(d.copy(minOpenings = 4, rotationDegPerSec = 12.5f), settings.cellVizConfig.value)
        assertEquals(settings.cellVizConfig.value, start().cellVizConfig.value)
    }

    // csd-case: CSD-026 save=failed
    @Test
    fun aChangeThisDeviceDidNotKeepIsSaidAndCountedOverThePage() = visit(start()) {
        refuses = { it == CellVizConfigStore.KEY_MIN_OPENINGS }
        press("viz_settings_minOpenings_plus")
        until("the line") { this["viz_settings_error"] == notSaved(1) }
        refuses = { it.startsWith(CellVizConfigStore.KEY_PREFIX) }
        press("viz_settings_minOpenings_plus")
        until("the line for all of them") { this["viz_settings_error"] == notSaved(23) }
        refuses = { false }
        press("viz_settings_minOpenings_minus")
        gone("viz_settings_error")

        // One of the seven values the page doesn't offer: there is nothing on it to be told about.
        refuses = { it == CellVizConfigStore.KEY_MAX_CAUGHT_BUBBLES }
        press("viz_settings_minOpenings_minus")
        scene.frames(10)
        assertFalse("viz_settings_error" in this, "said: ${this["viz_settings_error"]}")
    }

    // csd-case: CSD-026 reset=done
    @Test
    fun aResetAsksFirstAndIsDoneOnlyOnAYes() {
        val settings = start()
        val tuned = d.copy(minOpenings = 4, rotationDegPerSec = 12.5f)
        visit(settings) {
            settings.updateCellVizConfig(tuned)
            refuses = { it == CellVizConfigStore.KEY_MIN_OPENINGS }
            settings.updateCellVizConfig(tuned)
            refuses = { false }
            until("a line an earlier write left") { this["viz_settings_error"] == notSaved(1) }

            press("viz_settings_reset")
            until("the question") { this["sheet_client_interface_reset"] == "Reset to defaults?" }
            assertEquals(tuned, settings.cellVizConfig.value, "one press took everything away")
            press("btn_client_interface_reset_cancel")
            gone("sheet_client_interface_reset")
            assertEquals(tuned, settings.cellVizConfig.value)
            assertEquals(CellVizConfigStore.ALL_KEYS.size, heldSettings().size)

            press("viz_settings_reset")
            press("btn_client_interface_reset_confirm")
            gone("sheet_client_interface_reset")
            until("the default") { this["viz_settings_minOpenings"] == "3" }
            gone("viz_settings_error")
        }
        assertEquals(emptyList(), heldSettings())
        assertEquals(d, start().cellVizConfig.value)
    }

    // csd-case: CSD-026 reset=failed
    @Test
    fun aResetThisDeviceDidNotDoIsSaid() {
        val settings = start()
        settings.updateCellVizConfig(d.copy(minOpenings = 5, rotationDegPerSec = 12.5f))
        refuses = { it == CellVizConfigStore.KEY_MIN_OPENINGS || it == CellVizConfigStore.KEY_ROTATION_DEG_PER_SEC }
        visit(settings) {
            press("viz_settings_reset")
            press("btn_client_interface_reset_confirm")
            until("the line") { this["viz_settings_error"] == notSaved(2) }
            assertEquals("3", this["viz_settings_minOpenings"])
        }
        assertEquals(d.copy(minOpenings = 5, rotationDegPerSec = 12.5f), start().cellVizConfig.value, "the line says they go back, and they do")
    }

    // csd-case: CSD-026 drawn=ok
    @Test
    fun whereTheChatDrawsNoCellThePageSaysSoAndWhatStandsInTheWay() {
        val line = "txt_client_interface_no_effect"
        val settings = start()
        visit(settings) {
            until("the page") { "viz_settings_reset" in this }
            assertFalse(line in this, "the cell is drawn: ${this[line]}")
            settings.toggleForceClassicViz(true)
            until("the classic view") { this[line].orEmpty().contains("Use classic visualization") }
            settings.toggleLiveBackground(false)
            until("no background") { this[line].orEmpty().contains("Live Memory Background") }
            settings.toggleLiveBackground(true); settings.toggleForceClassicViz(false)
            gone(line)
        }
        visit(settings, capable = false) { until("the device can't") { this[line].orEmpty().contains("can't draw the cell") } }
    }

    @Test
    fun aStepAtTheEndOfItsRangeIsOffAndSaysWhy() {
        val settings = start()
        settings.updateCellVizConfig(d.copy(minOpenings = 0, maxOpenings = 8))
        visit(settings) {
            until("why less can't be") { this["viz_settings_minOpenings_minus__reason"] == "The value can't go lower." }
            until("why more can't be") { this["viz_settings_maxOpenings_plus__reason"] == "The value can't go higher." }
            assertFalse("viz_settings_minOpenings_plus__reason" in this)
            assertFalse("viz_settings_maxOpenings_minus__reason" in this)
            assertFalse(TestAutomation.triggerClick("viz_settings_minOpenings_minus"))
            assertFalse(TestAutomation.triggerClick("viz_settings_maxOpenings_plus"))
            press("viz_settings_minOpenings_plus")
            gone("viz_settings_minOpenings_minus__reason")
        }
    }

    /** Three highest values can't be under their lowest: a press or a drag there wrote everything and moved nothing. */
    @Test
    fun aHighestValueStartsAtItsLowest() {
        val settings = start()
        val narrow = d.copy(minOpenings = 5, maxOpenings = 5, openingStableMinSec = 3.21f, openingStableMaxSec = 6.5f, openingMinWidthDeg = 7.3f, openingMaxWidthDeg = 9.9f)
        settings.updateCellVizConfig(narrow)
        visit(settings) {
            until("why less can't be") { "viz_settings_maxOpenings_minus__reason" in this }
            assertFalse(TestAutomation.triggerClick("viz_settings_maxOpenings_minus"))
            val before = writes
            drag("viz_settings_openingStableMaxSec", "1.0")
            drag("viz_settings_openingMaxWidthDeg", "2.0")
            assertEquals(before, writes, "a value the setting can't take was written")
            assertEquals(narrow, settings.cellVizConfig.value)
            drag("viz_settings_openingStableMaxSec", "3.5")
            until("one it can take") { this["viz_settings_openingStableMaxSec"] == "3.5" }
        }
        SkillsScene(520, 5200) { FirstRunKit.Themed { VizSettingsScreen(settings, onBack = {}) } }.use { page ->
            page.frames(10)
            val words = page.words()
            assertEquals(listOf("0..8", "5..8"), words.filter { ".." in it && it.endsWith("8") && !it.startsWith("1") })
            assertEquals(1, words.count { it == "3.21" }, "where Opening stable max starts")
            assertEquals(1, words.count { it == "7.3" }, "where Opening max width starts")
        }
        // The one place where a range is a single value: the page is drawn, and nothing breaks.
        settings.updateCellVizConfig(d.copy(openingMinWidthDeg = 45f, openingMaxWidthDeg = 45f, minOpenings = 8, maxOpenings = 8))
        visit(settings) {
            until("the page") { this["viz_settings_openingMaxWidthDeg"] == "45.0" }
            until("both ends") { "viz_settings_maxOpenings_minus__reason" in this && "viz_settings_maxOpenings_plus__reason" in this }
        }
    }

    @Test
    fun theLineAboutThisDeviceNamesTheOneValueThatIsSent() = visit(start()) {
        until("the line") { "viz_settings_locality_note" in this }
        val said = this["viz_settings_locality_note"].orEmpty()
        assertTrue("Memory load window" in said, said)
        assertFalse("Nothing here is sent" in said, said)
    }

    /**
     * The page is drawn with a bundle in which no sentence has a Latin letter: a Latin word left on it is written in code,
     * and is English for everybody.
     */
    @Test
    fun noWordOfThePageIsWrittenInCode() {
        val marked = markedBundle(home, SecureStorage(home, home) { store })
        val settings = start()
        settings.updateCellVizConfig(d.copy(minOpenings = 0, maxOpenings = 8))
        refuses = { it.startsWith(CellVizConfigStore.KEY_PREFIX) }
        settings.updateCellVizConfig(d.copy(minOpenings = 0, maxOpenings = 8))
        refuses = { false }
        settings.toggleForceClassicViz(true)
        fun words(capable: Boolean): List<String> = SkillsScene(520, 5200) {
            FirstRunKit.Themed { CompositionLocalProvider(LocalLocalization provides marked) { VizSettingsScreen(settings, onBack = {}, cellCapable = capable) } }
        }.use { page ->
            page.frames(40)
            assertTrue(TestAutomation.triggerClick("viz_settings_reset"))
            page.frames(60)
            assertTrue("sheet_client_interface_reset" in FirstRunKit.registered)
            page.words()
        }
        val drawn = words(capable = true) + words(capable = false).also { settings.toggleLiveBackground(false) } + words(capable = true)
        assertTrue(drawn.count { "ж" in it } > 100, "the page was not drawn with the marked bundle: $drawn")
        // "Close sheet" is what Material says of the shade behind any sheet, from its own words, not the app's.
        assertEquals(listOf("Close sheet"), drawn.filter { Regex("[A-Za-z]").containsMatchIn(it) }.distinct())
    }
}
