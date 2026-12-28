package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.viewmodels.LOCAL_ON_DEVICE_PROVIDER_ID
import ai.ciris.mobile.shared.viewmodels.ON_DEVICE_INFERENCE_ENABLED
import ai.ciris.mobile.shared.viewmodels.ON_DEVICE_NOT_YET
import ai.ciris.mobile.shared.viewmodels.onDeviceNotYet
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The LLM settings screen's tag for the reason the on-device choice is closed (CSD-021). */
const val LLM_ON_DEVICE_NOT_YET_TAG = "txt_llm_on_device_not_yet"

/**
 * One row of the LLM settings provider list (CSD-021): [enabled] false is drawn disabled with [reason] (a text key)
 * beside it. The on-device provider is closed while [ON_DEVICE_INFERENCE_ENABLED] is false, except for the provider the
 * agent already runs ([running]): picking what one has changes nothing, and an install already on it keeps it.
 */
data class LlmProviderRow(val id: String, val label: String, val enabled: Boolean, val reason: String?)

fun llmProviderRows(
    available: List<Pair<String, String>>,
    running: String?,
    enabled: Boolean = ON_DEVICE_INFERENCE_ENABLED,
): List<LlmProviderRow> = available.map { (id, label) ->
    val closed = id == LOCAL_ON_DEVICE_PROVIDER_ID && onDeviceNotYet(enabled) != null
    val pickable = !closed || running == LOCAL_ON_DEVICE_PROVIDER_ID
    LlmProviderRow(id, label, enabled = pickable, reason = if (closed) ON_DEVICE_NOT_YET else null)
}

/** Whether the screen draws the note under the current provider: the agent runs on-device and it is closed. */
fun showsOnDeviceNote(provider: String?, enabled: Boolean = ON_DEVICE_INFERENCE_ENABLED): Boolean =
    provider == LOCAL_ON_DEVICE_PROVIDER_ID && onDeviceNotYet(enabled) != null

/** "Needs more testing. Coming soon. ..." under the on-device choice, tagged [tag]. */
@Composable
fun OnDeviceNotYetNote(tag: String = LLM_ON_DEVICE_NOT_YET_TAG, modifier: Modifier = Modifier) {
    val line = localizedString(ON_DEVICE_NOT_YET)
    Text(
        text = line,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.testable(tag, line),
    )
}
