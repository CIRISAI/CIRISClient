package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.viewmodels.IdentityPath
import ai.ciris.mobile.shared.viewmodels.OwnerSession
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import ai.ciris.mobile.shared.viewmodels.WizardStep
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding

/**
 * **First run** (CIRISClient#384): You · Secure · Private · Your agent (only when present) · Review and
 * apply, and the add-a-device path from a link on step 1. Each step edits the one change set the view model
 * holds; only Apply writes to the node.
 *
 * The reads every step needs are made once, here, when the wizard opens: which providers the node offers,
 * the privacy options, the consent disclosure, the agent's optional features, and whether a request to add
 * this device is already live. All are reads.
 */
@Composable
fun SetupWizard(
    viewModel: SetupViewModel,
    sources: SetupSources,
    onFinished: (OwnerSession?) -> Unit,
    modifier: Modifier = Modifier,
    providerSignIn: ProviderSignIn? = null,
    claimPin: suspend () -> String? = { null },
    nodeCode: suspend () -> String? = { null },
    onOwnerSignIn: (() -> Unit)? = null,
    /** Opens the held sign-in's address in the system browser; false when no browser took it. Tests record it. */
    openBrowser: (String) -> Boolean = { ai.ciris.mobile.shared.platform.openUrlInBrowser(it) },
    /** Back from the assistant's own step, for an owner who opened the wizard for it ([SetupViewModel.beginForOwner]). */
    onLeave: () -> Unit = {},
) {
    val s by viewModel.state.collectAsState()
    // Apply is done. Where this device's node says to, one question is put before the app opens (CSD-150, [RouterStep]).
    val question = remember(sources) {
        sources.portMapping?.let { read -> sources.putPortMapping?.let { write -> ai.ciris.mobile.shared.ui.shell.DirectConnect(read, write) } }
    }
    var applied by remember { mutableStateOf<OwnerSession?>(null) }
    var asking by remember { mutableStateOf(false) }
    val finish: (OwnerSession?) -> Unit = remember(question, onFinished) {
        { session ->
            // With no owner session nothing can be asked or stored. A second press of Open changes nothing.
            if (applied == null) { if (session == null || question == null) onFinished(session) else applied = session }
        }
    }
    applied?.let { session ->
        LaunchedEffect(session) { if (question != null && routerQuestionDue(question)) asking = true else onFinished(session) }
    }
    val env = remember(viewModel, sources, providerSignIn, finish, onOwnerSignIn, s.changes.path == IdentityPath.OWNER) {
        SetupEnv(viewModel, sources, providerSignIn, claimPin, nodeCode, finish, onOwnerSignIn, openBrowser, onLeave.takeIf { s.changes.path == IdentityPath.OWNER })
    }
    LaunchedEffect(viewModel) {
        if (s.changes.path != IdentityPath.OWNER) {
            viewModel.loadPreviousName()
            viewModel.loadReleased()
            viewModel.probeAddDevice()
            // Read where a provider could be offered: the native control, or (no native control) a held browser sign-in.
            if (!s.build.nativeProviderSignIn || providerSignIn != null) viewModel.loadSigninState()
            viewModel.loadPrivacyOptions()
        }
        sources.consentDisclosure?.let { viewModel.loadConsentDisclosure(it) }
        if (s.build.hasAgent) {
            sources.toolDisclosure?.let { viewModel.loadToolDisclosure(it) }
            sources.adapters?.let { viewModel.loadAvailableAdapters(it) }
        }
    }
    // The wizard fills the window before any shell exists, so it takes the status bar's inset itself: on an
    // iPhone its headings were drawn under the clock and the island (CIRISAgent run 50667551922, ios stills
    // you_step, agent_step; client 0.6.17). Zero on a desktop.
    Box(modifier.fillMaxSize().statusBarsPadding()) {
        if (asking && question != null) RouterStep(s, question) { applied?.let(onFinished) } else when (s.step) {
            WizardStep.YOU -> YouStep(s, env)
            WizardStep.SECURE -> SecureStep(s, env)
            WizardStep.PRIVATE -> PrivateStep(s, env)
            WizardStep.AGENT -> AgentStep(s, env)
            WizardStep.REVIEW -> ReviewStep(s, env)
        }
    }
}

/** This build's [ai.ciris.mobile.shared.viewmodels.SignInPlatform]. */
fun currentSignInPlatform(): ai.ciris.mobile.shared.viewmodels.SignInPlatform = when (getPlatform()) {
    Platform.IOS -> ai.ciris.mobile.shared.viewmodels.SignInPlatform.IOS
    Platform.ANDROID -> ai.ciris.mobile.shared.viewmodels.SignInPlatform.ANDROID
    Platform.WEB -> ai.ciris.mobile.shared.viewmodels.SignInPlatform.WEB
    Platform.DESKTOP ->
        if (ai.ciris.mobile.shared.platform.isMacDesktop()) ai.ciris.mobile.shared.viewmodels.SignInPlatform.MACOS
        else ai.ciris.mobile.shared.viewmodels.SignInPlatform.DESKTOP_OTHER
}

/** The platform's own sign-in provider: Apple on iOS, Google on Android; none elsewhere (no native control). */
fun nativeSignInProvider(): String? = when (getPlatform()) {
    Platform.IOS -> "apple"
    Platform.ANDROID -> "google"
    else -> null
}
