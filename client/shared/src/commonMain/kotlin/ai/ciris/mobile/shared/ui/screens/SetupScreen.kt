package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.viewmodels.ApplyPhase
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * PLACEHOLDER FOR THE UI AGENT — not the first-run screen.
 *
 * The wizard's logic was rebuilt (CIRISClient#384): [SetupViewModel] now holds one change set
 * ([ai.ciris.mobile.shared.viewmodels.SetupChanges]), the step logic and the apply chain. The old 4,357-line
 * screen bound to the API that was removed, so this stands in for it only to keep the module compiling: it
 * shows the current step's name, "n of m", Back and Next, Apply on the last step, and the hand-off when
 * Apply has finished. Every real control is the UI agent's, built on the shared parts and `CirisTheme`.
 * The signature is the one `CIRISApp` already calls.
 */
@Composable
fun SetupScreen(
    viewModel: SetupViewModel,
    @Suppress("UNUSED_PARAMETER") apiClient: CIRISApiClient,
    onSetupComplete: () -> Unit,
    @Suppress("UNUSED_PARAMETER") hasAgent: Boolean = false,
    onBackToLogin: (() -> Unit)? = null,
    claimPinProvider: suspend () -> String? = { null },
    nodeCodeProvider: suspend () -> String? = { null },
    onOwnerSignIn: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val s by viewModel.state.collectAsState()
    LaunchedEffect(Unit) { viewModel.probeAddDevice() }
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("${s.step.name} · ${s.position} of ${s.count}", modifier = Modifier.testable("txt_setup_placeholder_step"))
        if (s.markMissing && s.missing.isNotEmpty()) Text("Missing: ${s.missing.joinToString { it.name }}")
        if (s.isReview) {
            s.apply.items.forEach { item -> Text("${item.name}: ${s.apply.outcome(item)}") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (s.isFirst) {
                onBackToLogin?.let { Button(onClick = it, modifier = Modifier.testable("btn_back")) { Text("Back") } }
            } else {
                Button(onClick = { viewModel.back() }, modifier = Modifier.testable("btn_back")) { Text("Back") }
            }
            when {
                !s.isReview -> Button(onClick = { viewModel.next() }, modifier = Modifier.testable("btn_next")) { Text("Next") }
                s.apply.phase == ApplyPhase.NOT_STARTED ->
                    Button(onClick = { viewModel.apply(claimPinProvider, nodeCodeProvider) }, modifier = Modifier.testable("btn_apply")) { Text("Apply") }
                s.apply.phase == ApplyPhase.FINISHED ->
                    Button(onClick = onSetupComplete, modifier = Modifier.testable("btn_setup_continue")) { Text("Continue") }
                s.apply.phase == ApplyPhase.OWNER_SIGN_IN ->
                    Button(onClick = { onOwnerSignIn?.invoke() }, modifier = Modifier.testable("btn_setup_owner_sign_in")) { Text("Sign in") }
                else -> Unit
            }
        }
    }
}
