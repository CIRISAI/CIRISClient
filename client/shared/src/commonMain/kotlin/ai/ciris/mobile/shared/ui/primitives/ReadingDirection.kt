package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.readsFromTheRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * **Which way the app reads.** The page runs the way of the language chosen in the app, whatever the computer or the
 * phone is set to: from the right in Arabic, Persian and Urdu, from the left in the others, on an Arabic device too.
 */
@Composable
fun InTheLanguage(words: LocalizationManager, vararg more: ProvidedValue<*>, content: @Composable () -> Unit) {
    val language = words.currentLanguage.readOr("en")
    CompositionLocalProvider(
        LocalLocalization provides words,
        LocalLayoutDirection provides if (readsFromTheRight(language)) LayoutDirection.Rtl else LayoutDirection.Ltr,
        *more,
        content = content,
    )
}

/** For what is laid out like a program's output whatever the language: a log, code in lines. */
@Composable
fun LeftToRight(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

/** Hebrew's and Arabic's scripts and their neighbours, and the shapes made of them. */
private fun Char.ofTheRight(): Boolean = (this in '\u0590'..'\u08FF' || this in '\uFB1D'..'\uFDFF' || this in '\uFE70'..'\uFEFC') && isLetter()

/** The direction [text] has of its own on a page that reads [page]; null where the page's is right. */
internal fun ownDirection(text: CharSequence, page: LayoutDirection): LayoutDirection? {
    val right = text.any { it.ofTheRight() }
    return if (page == LayoutDirection.Rtl) LayoutDirection.Ltr.takeIf { !right && text.any { it.isLetterOrDigit() } }
    else LayoutDirection.Rtl.takeIf { right && text.none { it.isLetter() && !it.ofTheRight() } }
}

/** "[from] → [to]", with the arrow pointing at [to] whichever way the two are read. */
internal fun fromTo(from: String, to: String, page: LayoutDirection): String =
    "$from  ${if ((ownDirection(from + to, page) ?: page) == LayoutDirection.Rtl) "←" else "→"}  $to"

@Composable
fun fromTo(from: String, to: String): String = fromTo(from, to, LocalLayoutDirection.current)

/** A folder's or a file's [path] inside a sentence: read from the left as one piece, or its first slash would stand behind it on a page read from the right. */
@Composable
fun pathInWords(path: String): String = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "\u2066$path\u2069" else path

/** What stands between two of a list in [language]. */
internal fun betweenTwo(language: String): String = when (language) {
    "ar", "fa", "ur" -> "، "
    "ja", "zh" -> "、"
    "am" -> "፣ "
    "my" -> "၊ "
    else -> ", "
}

/** Several things named one after the other, as the app's language writes that. */
@Composable
fun oneAfterTheOther(named: List<String>): String = named.joinToString(betweenTwo(LocalLocalization.current?.currentLanguage?.readOr("en") ?: "en"))

/** An arrow drawn as a letter that points to where one reads on; letters of that kind are not turned by themselves. */
@Composable
fun arrowOn(): String = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "←" else "→"

/** The sign of a closed part that opens downwards ("▼"). */
@Composable
fun closedSign(): String = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "◀" else "▶"
