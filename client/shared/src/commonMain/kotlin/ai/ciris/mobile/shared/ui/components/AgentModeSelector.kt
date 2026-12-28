package ai.ciris.mobile.shared.ui.components

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.AgentMode
import ai.ciris.mobile.shared.models.AgentModeStatus
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.screens.NOT_READ
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The mode's name, as the page and what it says of a switch write it. */
@Composable
fun agentModeName(mode: AgentMode): String = when (mode) {
    AgentMode.CLIENT -> localizedString("network.mode_card.client_label")
    AgentMode.PROXY -> localizedString("network.mode_card.proxy_label")
    AgentMode.SERVER -> localizedString("network.mode_card.server_label")
}

@Composable
private fun agentModeDescription(mode: AgentMode): String = when (mode) {
    AgentMode.CLIENT -> localizedString("network.mode_card.client_description")
    AgentMode.PROXY -> localizedString("network.mode_card.proxy_description")
    AgentMode.SERVER -> localizedString("network.mode_card.server_description")
}

/**
 * The AI assistant's network mode (CSD-022): the one it is set to as a line, and a button for each other one. It is drawn
 * from an answer only, so no mode and no figure here is one that the AI assistant didn't send.
 *
 * Server needs free space where the AI assistant keeps its data. Without it the button is off and says how much is free and
 * how much is needed; it is never hidden, so a person sees that there is such a mode. While a switch is out ([switchingTo])
 * no other can be started, and the buttons say that too.
 */
@Composable
fun AgentModeSelector(
    status: AgentModeStatus,
    switchingTo: AgentMode?,
    onSwitch: (AgentMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().testable("segment_agent_mode"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val now = localizedString("mobile.settings_agent_mode_now", mapOf("mode" to agentModeName(status.mode)))
        Text(
            text = now,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.testable("txt_agent_settings_mode_now", now),
        )
        Text(
            text = agentModeDescription(status.mode),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val saving = switchingTo != null
        if (status.mode != AgentMode.CLIENT) ModeButton(AgentMode.CLIENT, "btn_mode_client", enabled = !saving, saving = saving, onSwitch = onSwitch)
        if (status.mode != AgentMode.PROXY) ModeButton(AgentMode.PROXY, "btn_mode_proxy", enabled = !saving, saving = saving, onSwitch = onSwitch)
        if (status.mode != AgentMode.SERVER) {
            ModeButton(AgentMode.SERVER, "btn_mode_server", enabled = !saving && status.serverEligible == true, saving = saving, onSwitch = onSwitch)
            if (status.serverEligible != true) {
                val gate = localizedString(
                    "network.mode_card.server_disk_gate",
                    mapOf(
                        "available" to (status.availableDiskBytes?.let { humanGiB(it) } ?: NOT_READ),
                        "required" to (status.serverMinimumDiskBytes?.let { humanGiB(it) } ?: NOT_READ),
                    ),
                )
                Text(
                    text = gate,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("tooltip_mode_disk_gate", gate),
                )
            }
        }
    }
}

@Composable
private fun ModeButton(target: AgentMode, tag: String, enabled: Boolean, saving: Boolean, onSwitch: (AgentMode) -> Unit) {
    OutlinedButton(
        onClick = { onSwitch(target) },
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().testableWithHandler(tag, enabled = enabled) { onSwitch(target) },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(text = agentModeName(target), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(text = agentModeDescription(target), style = MaterialTheme.typography.bodySmall)
        }
    }
    OffReason(tag, off = saving, reason = localizedString("mobile.settings_saving"))
}

/** Format bytes as integer GiB for compact UI display ("256 GB"). */
internal fun humanGiB(bytes: Long): String {
    if (bytes <= 0) return "0 GB"
    val gib = bytes / (1024.0 * 1024.0 * 1024.0)
    return when {
        gib >= 100 -> "${gib.toInt()} GB"
        gib >= 10 -> "${(gib * 10).toInt() / 10.0} GB"
        else -> "${(gib * 100).toInt() / 100.0} GB"
    }
}
