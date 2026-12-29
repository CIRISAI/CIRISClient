package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.viewmodels.LlmRead
import ai.ciris.mobile.shared.viewmodels.answer
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/** One place a search found: its name with the region and the country, and how many people live there. */
@Composable
internal fun FoundPlace(result: LocationResultData) {
    Column {
        Text(text = result.displayName, style = MaterialTheme.typography.bodyMedium)
        if (result.population > 0) {
            Text(
                text = localizedString("mobile.settings_place_population", mapOf("count" to grouped(result.population))),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Why a search has no place to offer: it failed, or it found none. Null while it has one, or has not ended. */
@Composable
internal fun placeSearchLine(read: LlmRead<List<LocationResultData>>): String? {
    val failed = read as? LlmRead.Failed
    if (failed == null) return if (read.answer()?.isEmpty() == true) localizedString("mobile.settings_places_none") else null
    val why = failed.failure.reasonKey()?.let { localizedString(it) }
    return listOfNotNull(why, localizedString("mobile.settings_places_failed")).joinToString("\n")
}

/** A whole number in groups of three with a space between them: read the same way in every language. */
internal fun grouped(number: Int): String =
    number.toString().reversed().chunked(3).joinToString("\u00A0").reversed()
