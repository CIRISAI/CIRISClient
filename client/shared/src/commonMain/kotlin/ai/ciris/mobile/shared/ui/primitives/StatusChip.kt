package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.ui.theme.CirisShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** How much of a status's colour stands behind its words: enough to tell the statuses apart, little enough to read on. */
internal const val STATUS_TINT = 0.2f

/**
 * How a row stands: shown, never pressed. The words are the page's own text colour on a tint of the status's colour, with a
 * line of that colour around them. The words don't take the status's colour, and don't stand on it whole: amber on white,
 * grey on near-black and white on amber can't be read.
 */
@Composable
internal fun StatusChip(words: String, colour: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CirisShape.chip,
        color = colour.copy(alpha = STATUS_TINT),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(CirisShape.hairlineWidth, colour),
    ) {
        Text(words, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}
