package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * NO BAR LABEL IS EVER CUT, ON ANY FONT (CIRISAgent run 50953197024 drew "AI assi…" at 320 dp; its stills "AI assist…" on
 * an iPhone 17 Pro; a fixed rule held on this Mac's fonts and cut Bengali on Linux CI's).
 *
 * The rule, not a font: the bar measures its labels with whatever font the machine has. Every drawn label is whole (no
 * ellipsis, no third line, no broken word) at 10 sp or more; when not every label fits, only the open entry's is drawn.
 * Every entry keeps its name and its tag whether or not its label is drawn. Checked at 320, 360, 393 and 402 dp, in each
 * of the 29 languages, with six entries (an AI assistant) and five, through the probe [BarLabelProbe] (the bar's own
 * decision, and the text the screen really laid out) and the registry the harness reads.
 */
class BottomBarNarrowTest {
    private val density = 3f
    private val registered = mutableMapOf<String, String?>()

    @BeforeTest
    fun arm() = TestAutomation.configure(
        onRegister = { tag, _, _, _, _, text -> registered[tag] = text },
        onUnregister = { registered.remove(it) },
        onSetScreen = {},
        onClear = { registered.clear() },
        isEnabled = { true },
    )

    @AfterTest
    fun disarm() {
        BarLabelProbe.onLaid = null
        BarLabelProbe.onLayout = null
        TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
    }

    private val keys = listOf("nav.tab.chats", "nav.tab.people", "nav.tab.files", "nav.destination.me",
        "nav.destination.more", "mobile.source_agent")

    private fun labels(locale: String): List<String> {
        val doc = Json.parseToJsonElement(File("src/desktopMain/resources/localization/$locale.json").readText()) as JsonObject
        return keys.map { key ->
            var o: Any? = doc
            for (part in key.split('.')) o = (o as? JsonObject)?.get(part)
            (o as? JsonPrimitive)?.content ?: error("$locale.json has no $key")
        }
    }

    private fun locales(): List<String> = File("src/desktopMain/resources/localization").listFiles()!!
        .map { it.name }.filter { it.endsWith(".json") && it != "manifest.json" }.map { it.removeSuffix(".json") }.sorted()

    private class Drawn(val layout: BarLayout?, val laid: Map<String, Boolean>, val names: Map<String, String?>)

    /** The bar's entries at [widthDp], [open] the open one: what it decided, each drawn label's fit, each entry's name. */
    private fun render(widthDp: Int, labels: List<String>, open: Int = 0): Drawn {
        val laid = mutableMapOf<String, Boolean>()
        var layout: BarLayout? = null
        registered.clear()
        BarLabelProbe.onLaid = { tag, _, fits -> laid[tag] = fits }
        BarLabelProbe.onLayout = { layout = it }
        val entries = labels.mapIndexed { i, l -> BarEntry(GlyphName.PERSON, l, "bar_$i", on = i == open) {} }
        // The registry is read while the bar is on screen: closing the scene takes every entry off it.
        val names = ImageComposeScene(width = (widthDp * density).toInt(), height = (160 * density).toInt(), density = Density(density)) {
            BarRow(entries, Modifier.width(widthDp.dp))
        }.use { scene -> repeat(4) { scene.render().close() }; registered.toMap() }
        return Drawn(layout, laid.toMap(), names)
    }

    private val widths = listOf(320, 360, 393, 402)

    @Test
    fun everyDrawnLabelIsWholeAndEveryEntryKeepsItsNameInEveryLanguageAtEveryPhoneWidth() {
        val all = locales()
        assertEquals(29, all.size, "the 29 bundles")
        val wrong = mutableListOf<String>()
        var selectedOnly = 0
        for (count in listOf(6, 5)) for (width in widths) for (locale in all) {
            val labels = labels(locale).take(count)
            for (open in listOf(0, count - 1)) {
                val d = render(width, labels, open)
                val where = "$count entries, $width dp, $locale, open ${labels[open]}"
                if (d.layout == null) { wrong += "$where: the bar decided nothing"; continue }
                if (d.layout !is BarLayout.All) selectedOnly++
                // Every drawn label is whole.
                d.laid.filterValues { !it }.keys.forEach { wrong += "$where: `${labels[it.removePrefix("bar_").toInt()]}` cut" }
                // What is drawn is what the bar decided: all of them, or the open one.
                val expected = if (d.layout is BarLayout.All) labels.indices.map { "bar_$it" }.toSet() else setOf("bar_$open")
                if (d.laid.keys != expected) wrong += "$where: drew ${d.laid.keys}, decided ${d.layout}"
                // Every entry keeps its tag and its name, drawn or not.
                labels.forEachIndexed { i, l -> if (d.names["bar_$i"] != l) wrong += "$where: bar_$i is named ${d.names["bar_$i"]}" }
            }
        }
        assertTrue(wrong.isEmpty(), "the bar broke its rule:\n" + wrong.take(40).joinToString("\n"))
        println("bottom bar: $selectedOnly of ${2 * widths.size * all.size * 2} layouts drew the open label only")
    }

    /** A change of page changes a colour. Measured again for it, a label can be drawn while it has no layout, and that ended the app on an iPhone. */
    @Test
    fun aChangeOfPageMeasuresNoLabelAgain() {
        val labels = labels("en")
        var laid = 0
        BarLabelProbe.onLaid = { _, _, _ -> laid++ }
        val open = androidx.compose.runtime.mutableStateOf(3)
        ImageComposeScene(width = (600 * density).toInt(), height = (160 * density).toInt(), density = Density(density)) {
            BarRow(labels.mapIndexed { i, l -> BarEntry(GlyphName.PERSON, l, "bar_$i", on = i == open.value) {} }, Modifier.width(600.dp))
        }.use { scene ->
            var t = 0L
            fun frames() = repeat(4) { scene.render(t).close(); t += 16_000_000L }
            frames()
            assertTrue(laid >= 6, "every label was laid out once: $laid")
            laid = 0
            for (page in listOf(4, 0, 3, 4)) { open.value = page; frames() }
            assertEquals(0, laid, "labels measured again though only the open entry changed")
        }
    }

    @Test
    fun aBarTooNarrowForEveryLabelDrawsTheOpenOneWhole() {
        val labels = labels("en")
        val d = render(200, labels, open = 5)
        assertTrue(d.layout !is BarLayout.All, "at 200 dp six labels do not all fit at 10 sp: ${d.layout}")
        assertEquals(mapOf("bar_5" to true), d.laid, "only \"AI assistant\" is drawn, and whole")
        assertEquals("AI assistant", d.names["bar_5"])
        assertEquals("Chats", d.names["bar_0"], "an entry whose label is not drawn keeps its name")
    }

    @Test
    fun aWordWiderThanAnyEntryTakesALineOfItsOwn() {
        val labels = listOf("Chats", "People", "Files", "Me", "More", "Aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
        val d = render(320, labels, open = 5)
        assertTrue(d.layout is BarLayout.SelectedOwnLine, "${d.layout}")
        assertEquals(setOf("bar_5"), d.laid.keys)
    }

    @Test
    fun aWideBarDrawsEveryLabelAtTheThemesSize() {
        val d = render(600, labels("en"))
        assertTrue(d.layout is BarLayout.All && (d.layout as BarLayout.All).sizeSp >= BAR_LABEL_FLOOR_SP, "${d.layout}")
        assertEquals(6, d.laid.size)
        assertTrue(d.laid.values.all { it })
    }
}
