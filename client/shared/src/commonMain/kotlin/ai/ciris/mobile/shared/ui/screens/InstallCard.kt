package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.CLIENT_VERSION
import ai.ciris.mobile.shared.models.InstallInfo
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/**
 * This install's versions, and the one command that upgrades it (plan item 2.6; CIRISAgent
 * 2.24 `install`). Shown only where an agent answers with it. "Upgrade now" runs the
 * agent's own `upgrade_argv` as given, on a desktop, after one inline confirm (never a
 * dialog): it closes CIRIS, upgrades this install, and starts it again. Elsewhere the
 * command is shown to paste. A running app whose version differs from the one this install
 * holds is said plainly: it is how two copies of CIRIS on one machine show themselves.
 */
@Composable
fun InstallCard(load: suspend () -> InstallInfo?, run: (List<String>) -> Boolean, modifier: Modifier = Modifier) {
    var info by remember { mutableStateOf<InstallInfo?>(null) }
    LaunchedEffect(Unit) { info = load() }
    val i = info ?: return
    var confirming by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<Boolean?>(null) }

    Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium, modifier = modifier.fillMaxWidth().testable("card_install")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(localizedString("mobile.install_title"), style = MaterialTheme.typography.titleMedium)
            Line("mobile.install_agent", i.agentVersion, "txt_install_agent")
            i.serverVersion?.let { Line("mobile.install_node", it, "txt_install_node") }
            i.clientVersion?.let { Line("mobile.install_app", it, "txt_install_app") }
            Line("mobile.install_python", i.pythonVersion, "txt_install_python")
            i.pythonExecutable?.let { Line("mobile.install_python_location", it, "txt_install_python_at", mono = true) }
            if (i.clientVersion != null && i.clientVersion != CLIENT_VERSION) {
                Text(
                    localizedString("mobile.install_app_mismatch", mapOf("running" to CLIENT_VERSION, "installed" to i.clientVersion)),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testable("txt_install_app_mismatch"),
                )
            }
            val argv = i.upgradeArgv
            when {
                argv == null -> Text(
                    localizedString("mobile.install_sign_in_to_upgrade"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("txt_install_sign_in"),
                )
                outcome == true -> Text(localizedString("mobile.install_upgrade_started"), modifier = Modifier.testable("txt_install_upgrade_started"))
                confirming -> {
                    Text(localizedString("mobile.install_upgrade_says"), modifier = Modifier.testable("txt_install_upgrade_says"))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val go = { outcome = run(argv); confirming = false }
                        Button(onClick = go, modifier = Modifier.testableClickable("btn_install_upgrade_confirm") { go() }) {
                            Text(localizedString("mobile.install_upgrade_confirm"))
                        }
                        OutlinedButton(
                            onClick = { confirming = false },
                            modifier = Modifier.testableClickable("btn_install_upgrade_cancel") { confirming = false },
                        ) { Text(localizedString("mobile.install_upgrade_cancel")) }
                    }
                }
                else -> {
                    if (outcome == false) {
                        Text(localizedString("mobile.install_upgrade_failed"), color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testable("txt_install_upgrade_failed"))
                    }
                    if (outcome == null && canRun()) {
                        Button(
                            onClick = { confirming = true },
                            modifier = Modifier.testableClickable("btn_install_upgrade") { confirming = true },
                        ) { Text(localizedString("mobile.install_upgrade")) }
                    }
                    i.upgradeCommand?.let { cmd ->
                        Text(localizedString("mobile.install_paste_command"), style = MaterialTheme.typography.bodySmall)
                        SelectionContainer {
                            Text(cmd, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testable("txt_install_upgrade_command"))
                        }
                    }
                }
            }
        }
    }
}

/** Only a desktop can start the upgrade itself. */
private fun canRun(): Boolean = ai.ciris.mobile.shared.platform.getPlatform() == ai.ciris.mobile.shared.platform.Platform.DESKTOP

@Composable
private fun Line(labelKey: String, value: String, tag: String, mono: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(localizedString(labelKey), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = if (mono) FontFamily.Monospace else null,
            modifier = Modifier.testable(tag, value))
    }
}
