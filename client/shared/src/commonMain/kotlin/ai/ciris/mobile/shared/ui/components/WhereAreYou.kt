package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.primitives.Field
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.ui.theme.CirisShape
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.LlmRead
import ai.ciris.mobile.shared.viewmodels.PlaceFinder
import ai.ciris.mobile.shared.viewmodels.answer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * "Where are you?", the one form of the question: first run asks it (CSD-083 §2.7) and Around you changes it (CSD-002).
 *
 * With a [finder] the AI assistant on this device looks the city up in its own list, and a place counts once it is picked.
 * Without one there is no list, and what is typed is the answer. The tags are the caller's page's.
 */
@Composable
internal fun WhereAreYou(
    tag: String,
    value: String,
    onValueChange: (String) -> Unit,
    finder: PlaceFinder?,
    onPick: (LocationResultData) -> Unit,
    /** The tag of one place that was found, from where it is: it has no id, and two can share a name. */
    foundTag: (String) -> String,
    /** The tags of the line under the field, which says how the search stands. */
    searchLine: (LlmRead<List<LocationResultData>>, String) -> Modifier,
    hint: String? = null,
    optional: Boolean = false,
    enabled: Boolean = true,
    /** Drawn between the field and the search, and in place of the search: what was picked. */
    picked: (@Composable () -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(
            tag = tag,
            label = localizedString("mobile.setup_private_place"),
            value = value,
            onValueChange = onValueChange,
            placeholder = localizedString("mobile.settings_search_city"),
            hint = hint,
            optional = optional,
            enabled = enabled,
        )
        if (finder == null) return@Column
        picked?.invoke()
        val open by finder.open.collectAsState()
        val read by finder.found.collectAsState()
        if (!open || picked != null) return@Column
        val found = read.answer().orEmpty()
        val line = when {
            read == LlmRead.Loading -> localizedString("mobile.state_loading")
            found.isNotEmpty() -> localizedString("mobile.setup_private_place_pick")
            else -> placeSearchLine(read)
        }
        if (line != null) Text(line, style = CirisTheme.type.body, color = CirisTheme.tokens.dim, modifier = searchLine(read, line))
        found.forEach { result ->
            Box(
                Modifier.fillMaxWidth().clip(CirisShape.input)
                    .testableClickable(foundTag("${result.latitude}_${result.longitude}"), result.displayName) { onPick(result) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) { FoundPlace(result) }
        }
    }
}
