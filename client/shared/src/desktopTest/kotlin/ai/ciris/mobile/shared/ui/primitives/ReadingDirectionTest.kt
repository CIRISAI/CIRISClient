package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.Image

/** The page reads the way of the language chosen in the app, and a key, an address and a code keep their own order on it. */
class ReadingDirectionTest {
    private val rtl = LayoutDirection.Rtl
    private val ltr = LayoutDirection.Ltr

    /** A page in [language] on a computer that reads [device]. */
    private fun drawn(language: String, device: LayoutDirection = ltr, content: @Composable () -> Unit): Image =
        FirstRunKit.Scene(400, 200, 1f) { CompositionLocalProvider(LocalLayoutDirection provides device) { FirstRunKit.Themed { InTheLanguage(WordScene.wordsIn(language), content = content) } } }.use { s ->
            Image.makeFromEncoded(s.frames(4).encodeToData()!!.bytes)
        }

    @Test
    fun thePageAndItsWindowsReadTheWayOfTheLanguage() {
        for (device in listOf(ltr, rtl)) for (code in listOf("ar", "fa", "ur", "en", "de", "ja")) {
            var page: LayoutDirection? = null; var window: LayoutDirection? = null; var menu: LayoutDirection? = null; var first = 0f; var second = 0f
            drawn(code, device) {
                page = LocalLayoutDirection.current
                Row(Modifier.fillMaxWidth()) {
                    Box(Modifier.size(20.dp).onGloballyPositioned { first = it.positionInRoot().x })
                    Box(Modifier.size(20.dp).onGloballyPositioned { second = it.positionInRoot().x })
                }
                Dialog(onDismissRequest = {}) { window = LocalLayoutDirection.current }
                Popup(properties = PopupProperties(focusable = true)) { menu = LocalLayoutDirection.current }
            }
            val fromTheRight = code in setOf("ar", "fa", "ur")
            assertEquals(if (fromTheRight) rtl else ltr, page, "$code on a device that reads $device")
            assertEquals(listOf(page, page), listOf(window, menu), "$code: what opens over the page")
            assertEquals(fromTheRight, first > second, "$code: the first of a row at $first, the second at $second")
        }
    }

    @Test
    fun aTextWithoutALetterOfThePagesScriptKeepsItsOwnOrder() {
        for (own in listOf("482 915", "https://example.org/a/", "ciris-client-0aeb", "See you at ten.", "+49 170 1234", "2026-12-25 16:27", "٤٨٢ 915")) assertEquals(ltr, ownDirection(own, rtl), own)
        for (pages in listOf("نراك في العاشرة.", "CIRIS يعمل على هذا الجهاز.", "الرمز 482 915", "…", " · ", "", "—")) assertNull(ownDirection(pages, rtl), pages)
        for (own in listOf("نراك في العاشرة.", "ليلى", "سلام 12")) assertEquals(rtl, ownDirection(own, ltr), own)
        for (pages in listOf("See you at ten.", "Ask ليلى for it.", "482 915", "Grüße")) assertNull(ownDirection(pages, ltr), pages)
    }

    /** Seen on a real page: "Saved to" with the path's first slash behind it, and a Latin comma between Arabic words. */
    @Test
    fun aPathStaysOnePieceAndAListHasTheLanguagesOwnComma() {
        val said = mutableMapOf<String, String>(); val listed = mutableMapOf<String, String>()
        for (code in listOf("en", "ar", "fa", "ur", "ja", "am", "my", "de")) drawn(code) { said[code] = pathInWords("/home/a.jpg"); listed[code] = oneAfterTheOther(listOf("1", "2")) }
        for (code in listOf("ar", "fa", "ur")) { assertEquals("\u2066/home/a.jpg\u2069", said[code]); assertEquals("1، 2", listed[code]) }
        for (code in listOf("en", "de")) { assertEquals("/home/a.jpg", said[code]); assertEquals("1, 2", listed[code]) }
        assertEquals(listOf("1、2", "1፣ 2", "1၊ 2"), listOf("ja", "am", "my").map { listed[it] })
        val app = java.io.File("src/commonMain/kotlin/ai/ciris/mobile/shared")
        for (f in app.walk().filter { it.extension == "kt" }) assertTrue("\"mobile.files_saved_to\"" !in f.readText() || "pathInWords(" in f.readText(), f.name)
        assertTrue("oneAfterTheOther(it)" in java.io.File(app, "ui/screens/ChatPhotosStrip.kt").readText())
    }

    @Test
    fun anArrowPointsToWhomItIsFor() {
        assertEquals("Sam  →  Ada", fromTo("Sam", "Ada", ltr))
        assertEquals("Sam  →  Ada", fromTo("Sam", "Ada", rtl), "two names from the left read from the left there too")
        assertEquals("سام  ←  ليلى", fromTo("سام", "ليلى", rtl))
        assertEquals("سام  ←  ليلى", fromTo("سام", "ليلى", ltr))
        assertEquals("سام  ←  Ada", fromTo("سام", "Ada", rtl))
        assertEquals("سام  →  Ada", fromTo("سام", "Ada", ltr))
    }

    @Test
    fun theSignsAlongTheLineTurnAndTheOthersDoNot() {
        fun pixels(language: String, name: GlyphName): List<List<Float>> {
            val map = drawn(language) { Column { Row(Modifier.size(40.dp)) { Glyph(name, size = 40.dp) } } }.toComposeImageBitmap().toPixelMap()
            val x0 = if (language == "ar") 360 else 0
            return (0 until 40).map { y -> (0 until 40).map { x -> map[x0 + x, y].luminance() } }
        }
        for (name in listOf(GlyphName.ARROW_FORWARD, GlyphName.SEND, GlyphName.CHECK, GlyphName.QUESTION)) {
            val en = pixels("en", name); val ar = pixels("ar", name)
            assertTrue(en.flatten().distinct().size > 3, "$name wasn't drawn")
            val turned = name == GlyphName.ARROW_FORWARD || name == GlyphName.SEND
            val wanted = if (turned) en.map { it.reversed() } else en
            val off = wanted.flatten().zip(ar.flatten()).count { (a, b) -> kotlin.math.abs(a - b) > 0.25f }
            assertTrue(off < 40, "$name: $off points are not as wanted")
            if (turned) assertNotEquals(en, ar)
        }
    }

    private fun androidx.compose.ui.graphics.Color.luminance(): Float = 0.3f * red + 0.6f * green + 0.1f * blue
}
