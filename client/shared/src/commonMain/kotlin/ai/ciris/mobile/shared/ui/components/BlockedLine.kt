package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp

/**
 * The line in the place of a message, or of a [file], from somebody this device refuses (CSD-152): that it is hidden on
 * this device, with the way to see it here and to hide it again. Nothing is asked or sent by either.
 */
@Composable
fun BlockedLine(
    file: Boolean, tag: String, showTag: String, open: Boolean,
    /** How many rows in a row this one line stands for: all by the same person. */
    count: Int = 1,
    onToggle: () -> Unit,
) {
    val said = if (count > 1) localizedString("mobile.block_hidden_messages", "count", count.toString())
    else localizedString(if (file) "mobile.block_hidden_file" else "mobile.block_hidden_message")
    Row(
        Modifier.fillMaxWidth().testable(tag, said),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(said, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
        TextButton(onClick = onToggle, modifier = Modifier.testableClickable(showTag) { onToggle() }) {
            Text(localizedString(if (open) "mobile.settings_hide" else "mobile.settings_show"), fontSize = 12.sp)
        }
    }
}
