package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

/** How long a read is out before the bar says so: one that answers at once must not make it flicker. */
internal const val REFRESH_REASON_AFTER_MS = 300L

/**
 * Why a control is off, in words, once it has been off for a moment (CSD/5 L5). Tag `<tagPrefix>__reason`, while it is drawn.
 */
@Composable
fun OffReason(tagPrefix: String, off: Boolean, reason: String = localizedString("mobile.state_loading"), maxLines: Int = 1) {
    var said by remember { mutableStateOf(false) }
    LaunchedEffect(off) {
        said = false
        if (off) {
            delay(REFRESH_REASON_AFTER_MS)
            said = true
        }
    }
    if (off && said) {
        Text(
            reason,
            style = CirisTheme.type.label,
            color = LocalContentColor.current,
            maxLines = maxLines,
            modifier = Modifier.testable("${tagPrefix}__reason", reason),
        )
    }
}

/**
 * The refresh glyph of a page's own bar. It is off while a read is out, and then the reason stands beside it (CSD/5 L5):
 * a grey button without a word reads as broken (CIRISClient#700). Off is off for a finger, a key and a test alike.
 *
 * Tags: [tagPrefix], and `<tagPrefix>__reason` while the reason is drawn. [icon] is for a page that draws its own glyph.
 */
@Composable
fun RefreshAction(
    tagPrefix: String,
    reading: Boolean,
    onRefresh: () -> Unit,
    reason: String = localizedString("mobile.state_loading"),
    icon: @Composable () -> Unit = { Icon(CIRISIcons.refresh, contentDescription = localizedString("mobile.common_refresh")) },
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OffReason(tagPrefix, off = reading, reason = reason)
        IconButton(
            onClick = onRefresh,
            enabled = !reading,
            modifier = Modifier.testableWithHandler(tagPrefix, enabled = !reading) { onRefresh() },
            content = icon,
        )
    }
}
