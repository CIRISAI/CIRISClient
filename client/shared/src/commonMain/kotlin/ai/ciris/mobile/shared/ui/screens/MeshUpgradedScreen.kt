package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The clean-mesh upgrade, said before the wizard (CSD-088 §2.3). Shown only when the
 * node reports `prior_mesh`: this install was on the earlier mesh, and the node reset
 * it. It says what changed, what must be added again, and what happens to the old
 * data, and its one button goes on to the first run. It asks nothing and writes nothing.
 */
@Composable
fun MeshUpgradedScreen(onContinue: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().testable("screen_mesh_upgraded"), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().testableVerticalScroll(name = "mesh_upgraded").padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                localizedString("mobile.mesh_upgraded_title"),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.testable("txt_mesh_upgraded_title"),
            )
            Text(
                localizedString("mobile.mesh_upgraded_body"),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testable("txt_mesh_upgraded_body"),
            )
            Text(
                localizedString("mobile.mesh_upgraded_readd"),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testable("txt_mesh_upgraded_readd"),
            )
            Text(
                localizedString("mobile.mesh_upgraded_archive"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("txt_mesh_upgraded_archive"),
            )
            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().testableClickable("btn_mesh_upgraded_continue") { onContinue() },
            ) { Text(localizedString("mobile.mesh_upgraded_continue")) }
            HelpLink(Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
