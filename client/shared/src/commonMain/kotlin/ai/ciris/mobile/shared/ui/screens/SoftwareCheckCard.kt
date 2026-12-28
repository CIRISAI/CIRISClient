package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.viewmodels.SoftwareCheck
import ai.ciris.mobile.shared.viewmodels.SoftwareTone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Whose software a check is about: the key its tags end in. */
internal object SoftwarePart {
    const val DEVICE = "device"
    const val ASSISTANT = "assistant"
}

/**
 * One software check (CSD-052 section 2.2): this device's and the AI assistant's are drawn by this one component.
 *
 * The sentence says the state; the icon and its colour only repeat it. A driver reads the state and the reason from the tags' text,
 * as the ids the answer sent; neither is drawn.
 */
@Composable
internal fun SoftwareCheckCard(part: String, title: String, check: SoftwareCheck) {
    val (color, icon) = when (check.tone) {
        SoftwareTone.GOOD -> SemanticColors.Default.success to CIRISIcons.check
        SoftwareTone.PROBLEM -> SemanticColors.Default.error to CIRISIcons.xmark
        SoftwareTone.ATTENTION -> SemanticColors.Default.warning to CIRISIcons.warning
        SoftwareTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant to CIRISIcons.info
    }
    val facts = check.facts
    CardShell(tag = "card_trust_check.$part") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().testable("txt_trust_check_state.$part", check.state.wire),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = color)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = check.sentence { key, params -> localizedString(key, params) },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testable("txt_trust_check_reason.$part", check.reason.orEmpty()),
            )
            val counts = listOfNotNull(
                facts.checked?.let { "mobile.trust_checked" to it },
                facts.passed?.let { "mobile.trust_passed" to it },
                facts.notChecked?.let { "mobile.trust_not_checked" to it },
                facts.failedCount?.takeIf { it > 0 }?.let { "mobile.trust_failed_count" to it },
            )
            counts.forEach { (key, count) -> Fact(localizedString(key, "count", count.toString())) }
            facts.checkedAt?.let {
                Fact(localizedString("mobile.data_receipt_checked_at") + " " + formatAttestationTimestamp(it))
            }
            if (facts.failed.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().testable("txt_trust_check_files.$part", facts.failed.joinToString("\n"))) {
                    facts.failed.forEach { path ->
                        Text(
                            text = path,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Fact(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)
