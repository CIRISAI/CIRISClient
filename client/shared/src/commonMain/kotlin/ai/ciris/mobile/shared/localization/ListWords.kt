package ai.ciris.mobile.shared.localization

import ai.ciris.mobile.shared.ui.primitives.readOr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState

/** What stands between two names in a line, in the languages that have a sign of their own for it. */
private val BETWEEN = mapOf("ar" to "، ", "fa" to "، ", "ur" to "، ", "am" to "፣ ", "my" to "၊ ", "ja" to "、", "zh" to "、")

/** The languages of this app that are written from the right. A page is laid out from there in them, whatever the device is set to ([ai.ciris.mobile.shared.ui.primitives.InTheLanguage]). */
private val FROM_THE_RIGHT = setOf("ar", "fa", "ur")

fun readsFromTheRight(language: String): Boolean = language in FROM_THE_RIGHT

/** Names in a row, "Ada, Sam", as [language] writes them. */
fun inARow(names: List<String>, language: String): String = names.joinToString(BETWEEN[language] ?: ", ")

@Composable
fun inARow(names: List<String>): String = inARow(names, LocalLocalization.current?.currentLanguage.readOr("en"))
