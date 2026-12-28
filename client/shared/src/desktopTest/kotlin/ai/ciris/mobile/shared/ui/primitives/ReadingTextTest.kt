package ai.ciris.mobile.shared.ui.primitives

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the pages' own `Text` and text field do: a key, an address and a code keep their order, and all else is Material's to the pixel. */
class ReadingTextTest {
    private val rtl = LayoutDirection.Rtl
    private val ltr = LayoutDirection.Ltr

    private fun <T> drawn(language: String, then: (FirstRunKit.Scene) -> T, content: @Composable () -> Unit): T =
        FirstRunKit.Scene(400, 200, 1f) { FirstRunKit.Themed { InTheLanguage(WordScene.wordsIn(language), content = content) } }.use { s -> s.frames(4); then(s) }

    /** What the letters of [text] do on a page in [language]: the order they stand in, and the side of the page. */
    private fun laid(language: String, text: String, align: TextAlign? = null): Pair<TextLayoutResult, Float> {
        var r: TextLayoutResult? = null
        drawn(language, {}) { Text(text, Modifier.fillMaxWidth(), textAlign = align, onTextLayout = { r = it }) }
        return r!! to (r!!.getBoundingBox(0).center.x + r!!.getBoundingBox(text.lastIndex).center.x) / 2
    }

    @Test
    fun aCodeReadsFromTheLeftAndStandsOnThePagesSide() {
        val (code, middle) = laid("ar", "482 915")
        assertTrue(code.getBoundingBox(0).left < code.getBoundingBox(4).left, "the second half stands first")
        assertTrue(middle > 200, "it stands at $middle, away from the page's side")
        val (address, _) = laid("ar", "https://example.org/")
        assertTrue(address.getBoundingBox(19).left > address.getBoundingBox(0).left, "the last slash stands at the front")
        val (sentence, _) = laid("ar", "نراك في العاشرة.")
        assertEquals(ResolvedTextDirection.Rtl, sentence.getParagraphDirection(0))
        assertTrue(sentence.getBoundingBox(15).left < sentence.getBoundingBox(0).left, "the full stop stands at the start of the sentence")
        assertTrue(laid("ar", "a {\n  b\n}").second < 100, "code in lines keeps its indents")
        assertTrue(laid("ar", "482 915", TextAlign.Center).second in 150f..250f, "a side that was asked for is kept")
    }

    @Test
    fun aMessageInArabicReadsFromTheRightOnAnEnglishPage() {
        val (m, middle) = laid("en", "نراك في العاشرة.")
        assertEquals(ResolvedTextDirection.Rtl, m.getParagraphDirection(0))
        assertTrue(middle < 200, "it stands at $middle, away from the page's side")
        assertEquals(ResolvedTextDirection.Ltr, laid("en", "See you at ten.").first.getParagraphDirection(0))
    }

    @Test
    fun whatIsTypedReadsItsOwnWay() {
        fun typed(value: String, page: LayoutDirection, keyboard: KeyboardType = KeyboardType.Text): TextStyle {
            var out: TextStyle? = null
            FirstRunKit.Scene(100, 100, 1f) { CompositionLocalProvider(LocalLayoutDirection provides page) { out = typedStyle(value, TextStyle(), keyboard) } }.use { it.frames(1) }
            return out!!
        }
        assertEquals(TextDirection.Ltr to TextAlign.Right, typed("ciris.example", rtl).let { it.textDirection to it.textAlign })
        assertEquals(TextDirection.Unspecified, typed("مرحبا", rtl).textDirection)
        assertEquals(TextDirection.Rtl to TextAlign.Left, typed("مرحبا", ltr).let { it.textDirection to it.textAlign })
        // An address and a password from the first letter on: what a password is made of isn't told by where it stands.
        assertEquals(TextDirection.Ltr, typed("", rtl, KeyboardType.Uri).textDirection)
        assertEquals(typed("مرحبا", rtl, KeyboardType.Password), typed("hello", rtl, KeyboardType.Password))
        assertEquals(typed("مرحبا", ltr, KeyboardType.Password), typed("hello", ltr, KeyboardType.Password))
    }

    /** Lines, heights, breaks and weight: nothing of a text that reads the page's way is this wrapper's doing. */
    @Test
    fun whatReadsThePagesWayIsMaterialsTextToThePixel() {
        val long = "Grüße aus dem Garten, a longer line that has to break somewhere, 482 915, and it ends here. ".repeat(3)
        val arabic = "تعمل CIRIS على هذا الجهاز، والرمز 482 915 صالح لدقيقة واحدة فقط. ".repeat(3)
        for ((language, words) in listOf("en" to long, "de" to "16:27", "ar" to arabic)) for (mono in listOf(false, true)) {
            val family = if (mono) FontFamily.Monospace else null
            fun bytes(content: @Composable () -> Unit) = drawn(language, { it.last!!.encodeToData()!!.bytes }, content)
            val style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp)
            assertContentEquals(
                bytes { MaterialText(words, fontFamily = family, fontWeight = FontWeight.Bold, maxLines = 5, overflow = TextOverflow.Ellipsis, style = style) },
                bytes { Text(words, fontFamily = family, fontWeight = FontWeight.Bold, maxLines = 5, overflow = TextOverflow.Ellipsis, style = style) }, "$language, mono $mono",
            )
        }
    }

    /** A line that is turned keeps its size: a page doesn't move by it. */
    @Test
    fun aTurnedTextTakesTheSameRoom() {
        for (words in listOf("482 915", "https://example.org/a/very/long/address/that/breaks/into/lines?and=more&of=it", "ciris-client-0aeb")) {
            fun size(content: @Composable ((TextLayoutResult) -> Unit) -> Unit): Pair<Int, Int> { var r: TextLayoutResult? = null; drawn("ar", {}) { Box { content { r = it } } }; return r!!.size.width to r!!.size.height }
            assertEquals(size { MaterialText(words, onTextLayout = it) }, size { Text(words, onTextLayout = it) }, words)
        }
    }

    /** What it costs is printed; the bound only catches something gone badly wrong, on a machine under load too. */
    @Test
    fun aPageOfManyTextsIsNotSlowerForIt() {
        fun ms(content: @Composable (Int) -> Unit): Double {
            val t = System.nanoTime()
            FirstRunKit.Scene(800, 4000, 1f) { FirstRunKit.Themed { Column { repeat(300) { content(it) } } } }.use { it.frames(1) }
            return (System.nanoTime() - t) / 1e6
        }
        fun words(n: Int) = "Row $n: a sentence of the usual length, as pages have them."
        repeat(3) { ms { MaterialText(words(it)) }; ms { Text(words(it)) } }
        val pairs = List(9) { ms { n -> MaterialText(words(n)) } to ms { n -> Text(words(n)) } }
        val material = pairs.map { it.first }.sorted()[4]; val own = pairs.map { it.second }.sorted()[4]
        println("[measured] 300 texts on a page, median of 9: Material's ${material.toInt()} ms, the pages' own ${own.toInt()} ms")
        assertTrue(own < material * 2 + 50, "$own ms against $material ms")
    }
}
