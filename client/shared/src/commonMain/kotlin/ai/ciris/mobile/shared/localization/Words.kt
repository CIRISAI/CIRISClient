package ai.ciris.mobile.shared.localization

import androidx.compose.runtime.Composable

/**
 * A sentence of the bundle and what goes into it, not yet in any language. The page that draws it puts it into the one
 * it is drawn in, so a page whose language is changed says it in the new one; a sentence resolved where it was decided
 * stays in the language of that moment.
 *
 * [named] are values that are words of the bundle themselves: the AI assistant's state in "AI assistant state: {state}".
 */
data class Words(
    val key: String,
    val params: Map<String, String> = emptyMap(),
    val named: Map<String, String> = emptyMap(),
) {
    /** In the language the app speaks now. For a log, and for what is no page. */
    fun now(): String =
        LocalizationHelper.getString(key, params + named.mapValues { (_, word) -> LocalizationHelper.getString(word) })
}

/** [this] in the language the page is drawn in. */
@Composable
fun Words.drawn(): String = localizedString(key, params + named.mapValues { (_, word) -> localizedString(word) })
