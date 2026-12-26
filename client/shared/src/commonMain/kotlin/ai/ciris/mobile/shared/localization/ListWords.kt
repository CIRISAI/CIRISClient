package ai.ciris.mobile.shared.localization

import ai.ciris.mobile.shared.ui.primitives.readOr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState

/** What stands between two names in a line, in the languages that have a sign of their own for it. */
private val BETWEEN = mapOf("ar" to "، ", "fa" to "، ", "ur" to "، ", "am" to "፣ ", "my" to "၊ ", "ja" to "、", "zh" to "、")

/** Names in a row, "Ada, Sam", as [language] writes them. */
fun inARow(names: List<String>, language: String): String = names.joinToString(BETWEEN[language] ?: ", ")

@Composable
fun inARow(names: List<String>): String = inARow(names, LocalLocalization.current?.currentLanguage.readOr("en"))
