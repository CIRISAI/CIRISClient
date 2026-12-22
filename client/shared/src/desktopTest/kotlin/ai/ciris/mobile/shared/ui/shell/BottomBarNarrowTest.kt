package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * NO BAR LABEL IS CUT AT 320 DP (CIRISAgent run 50953197024, the 0.6.19 preview on Android).
 *
 * With the AI assistant's entry the phone's bottom bar has six entries, and at 320 dp "AI assistant" was drawn
 * "AI assi…". The words stay (the owner's ruling: "AI assistant", never "Assistant" alone); the label may take two lines
 * and steps its size down to a floor so that no word is broken. The Agent's stills showed the same cut on an iPhone 17 Pro
 * (402 pt, "AI assist…"), so it is not only a small phone's. Rendered here as the bar draws them, in every one of the 29
 * languages, at each phone width in [WIDTHS_DP], with the probe [BarLabelProbe] telling how each label was laid out.
 */
class BottomBarNarrowTest {
    private val density = 3f

    @AfterTest
    fun disarm() { BarLabelProbe.onLaid = null }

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

    /** The bar's six entries at [widthDp], as BottomBar lays them out; each label's last layout. */
    private fun render(widthDp: Int, labels: List<String>): Map<String, Pair<Boolean, Float>> {
        val laid = mutableMapOf<String, Pair<Boolean, Float>>()
        BarLabelProbe.onLaid = { label, fits, size -> laid[label] = fits to size }
        val px = (widthDp * density).toInt()
        ImageComposeScene(width = px, height = (120 * density).toInt(), density = Density(density)) {
            Row(Modifier.width(widthDp.dp).fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                for ((i, label) in labels.withIndex()) BarItem(GlyphName.PERSON, label, "bar_$i", on = i == 0) {}
            }
        }.use { scene -> repeat(16) { scene.render().close() } }
        return laid
    }

    /** A small Android phone, a common one, an iPhone 15/16, an iPhone 17 Pro (402 pt). */
    private val WIDTHS_DP = listOf(320, 360, 393, 402)

    @Test
    fun everyLanguageFitsSixEntriesAtEveryPhoneWidth() {
        val all = locales()
        assertEquals(29, all.size, "the 29 bundles")
        val cut = mutableListOf<String>()
        for (width in WIDTHS_DP) {
            for (locale in all) {
                val labels = labels(locale)
                val laid = render(width, labels)
                for (label in labels) {
                    val (fits, size) = laid[label] ?: error("$width dp, $locale: `$label` was never laid out")
                    if (!fits) cut += "$width dp, $locale: `$label` at ${size}sp"
                }
            }
        }
        assertTrue(cut.isEmpty(), "labels cut: $cut")
    }

    @Test
    fun englishKeepsItsWordsAndItsSizeWhereThereIsRoom() {
        val laid = render(420, labels("en"))
        assertEquals(true to BAR_LABEL_SP, laid["AI assistant"], "a wide phone draws it whole at the usual size")
        val narrow = render(320, labels("en"))
        assertEquals(true, narrow["AI assistant"]?.first, "\"AI assistant\", whole, at 320 dp")
    }

    @Test
    fun aBrokenWordIsNotAFit() {
        val laid = render(60, listOf("Assistant", "b", "c", "d", "e", "f"))
        assertEquals(BAR_LABEL_FLOOR_SP, laid["Assistant"]?.second, "the size stepped down to the floor")
    }
}
