package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.filterAdaptersForPlatform
import ai.ciris.mobile.shared.models.optionalFeatureAdapters
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.isLoopbackUrl
import ai.ciris.mobile.shared.ui.screens.setup.ProviderSignIn
import ai.ciris.mobile.shared.ui.screens.setup.SetupSources
import ai.ciris.mobile.shared.ui.screens.setup.SetupWizard
import ai.ciris.mobile.shared.viewmodels.LlmMode
import ai.ciris.mobile.shared.viewmodels.OwnerSession
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * The first-run wizard, as `CIRISApp` shows it: [SetupWizard] over the real client's reads. The steps
 * live in `ui/screens/setup/`, one file each.
 *
 * [onSetupComplete] is called once, when Apply has finished on the node's answer, with the owner session
 * Apply obtained (null when there was none: a minor's account waits for an adult, or the claim was skipped).
 * [providerSignIn] is the platform's native Apple or Google control, or null where there is none.
 */
@Composable
fun SetupScreen(
    viewModel: SetupViewModel,
    apiClient: CIRISApiClient,
    onSetupComplete: (OwnerSession?) -> Unit,
    modifier: Modifier = Modifier,
    providerSignIn: ProviderSignIn? = null,
    claimPinProvider: suspend () -> String? = { null },
    nodeCodeProvider: suspend () -> String? = { null },
    onOwnerSignIn: (() -> Unit)? = null,
    /** An owner leaves the assistant's steps ([SetupViewModel.beginForOwner]) by Back. */
    onLeave: () -> Unit = {},
) {
    val sources = remember(apiClient, viewModel) {
        SetupSources(
            consentDisclosure = { apiClient.getConsentDisclosure() },
            adapters = {
                val platform = when (getPlatform()) {
                    Platform.ANDROID -> ai.ciris.mobile.shared.models.Platform.ANDROID
                    Platform.IOS -> ai.ciris.mobile.shared.models.Platform.IOS
                    else -> ai.ciris.mobile.shared.models.Platform.DESKTOP
                }
                val hosted = viewModel.state.value.changes.agent.llm.mode == LlmMode.HOSTED
                optionalFeatureAdapters(filterAdaptersForPlatform(apiClient.getSetupAdapters(), platform, hosted))
            },
            freeTools = { apiClient.getFreeTools() },
            toolDisclosure = { apiClient.getSetupToolDisclosure() },
            validateLlm = { r -> apiClient.validateLlmConfiguration(r.provider, r.api_key, r.base_url, r.model) },
            listModels = { r -> apiClient.listModels(r.provider, r.api_key, r.base_url) },
            // This device's own node, never one elsewhere (CSD-150).
            portMapping = {
                val node = CIRISApiClient.LOCAL_NODE_URL
                if (isLoopbackUrl(node)) apiClient.getPortMapping(node) else ai.ciris.mobile.shared.models.PortMapping(offered = false)
            },
            putPortMapping = { on -> apiClient.putPortMapping(on, CIRISApiClient.LOCAL_NODE_URL) },
        )
    }
    SetupWizard(
        viewModel = viewModel,
        sources = sources,
        onFinished = onSetupComplete,
        modifier = modifier,
        providerSignIn = providerSignIn,
        claimPin = claimPinProvider,
        nodeCode = nodeCodeProvider,
        onOwnerSignIn = onOwnerSignIn,
        onLeave = onLeave,
    )
}
