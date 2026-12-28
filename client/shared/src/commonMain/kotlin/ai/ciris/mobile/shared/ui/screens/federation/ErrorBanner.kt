package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.theme.CIRISColors
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A line over a page of what is already there: an act that failed, until the person closes it. */
@Composable
internal fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    /** The two tags, for a screen whose card names the banner itself. */
    tag: String = "banner_federation_error",
    dismissTag: String = "btn_dismiss_error",
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable(tag, message),
        colors = CardDefaults.cardColors(
            containerColor = CIRISColors.ErrorRed.copy(alpha = 0.15f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = CIRISColors.ErrorRed,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = CIRISColors.ErrorRed,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testableClickable(dismissTag) { onDismiss() },
            ) {
                Icon(
                    imageVector = CIRISIcons.close,
                    contentDescription = null,
                    tint = CIRISColors.ErrorRed,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
