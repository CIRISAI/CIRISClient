package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.platform.testable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** What an act or a read came to, as a line that stays on the page. [urgent]: the person has to know it before they go on. */
@Composable
fun OutcomeLine(sentence: String, tag: String, urgent: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = if (urgent) scheme.errorContainer else scheme.surfaceVariant,
        contentColor = if (urgent) scheme.onErrorContainer else scheme.onSurfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().testable(tag, sentence),
    ) {
        Text(sentence, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}
