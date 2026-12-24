package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The app refuses, rather than half-working (CIRISServer#1041; server 0.7.4). The app sends every
 * route to the node, so on an install with an AI assistant the node must forward the assistant's
 * routes (`node:forwards-agent-routes`, [ai.ciris.mobile.shared.platform.NodeRoutes.gate]). A node
 * that does not is said here, and nothing else is drawn. The versions go to the log, not the
 * sentence. It asks nothing and writes nothing.
 */
@Composable
fun NodeTooOldForAppScreen(modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxSize().testable("screen_node_too_old_for_app")) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                localizedString("mobile.node_too_old_for_app"),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(24.dp)
                    .testable("txt_node_too_old_for_app"),
            )
            HelpLink()
        }
    }
}
