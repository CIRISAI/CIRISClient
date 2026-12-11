package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.viewmodels.OwnerSession
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import ai.ciris.mobile.shared.viewmodels.WizardStep
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize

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
) {
    val s by viewModel.state.collectAsState()
    val env = remember(viewModel, sources, providerSignIn, onFinished, onOwnerSignIn) {
        SetupEnv(viewModel, sources, providerSignIn, claimPin, nodeCode, onFinished, onOwnerSignIn, openBrowser)
    }
    LaunchedEffect(viewModel) {
        viewModel.probeAddDevice()
        // Read where a provider could be offered: the native control, or (no native control) a held browser sign-in.
        if (!s.build.nativeProviderSignIn || providerSignIn != null) viewModel.loadSigninState()
        viewModel.loadPrivacyOptions()
        sources.consentDisclosure?.let { viewModel.loadConsentDisclosure(it) }
        if (s.build.hasAgent) {
            sources.toolDisclosure?.let { viewModel.loadToolDisclosure(it) }
            sources.adapters?.let { viewModel.loadAvailableAdapters(it) }
        }
    }
    Box(modifier.fillMaxSize()) {
        when (s.step) {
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
