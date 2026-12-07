package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.CheckState
import ai.ciris.mobile.shared.api.checkLlmConfig
import ai.ciris.mobile.shared.ui.components.LlmCheckRow
import ai.ciris.mobile.shared.ui.components.VerticalScrollbar
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.viewmodels.IdentityPath
import androidx.compose.foundation.layout.imePadding
import ai.ciris.mobile.shared.models.ConsentDisclosure
import ai.ciris.mobile.shared.models.ConsentGrantDisclosure
import ai.ciris.mobile.shared.models.DecliningDisclosure
import ai.ciris.mobile.shared.models.DisclosureString
import ai.ciris.mobile.shared.models.Platform
import ai.ciris.mobile.shared.models.SetupMode
import ai.ciris.mobile.shared.models.safety.AgeBand
import ai.ciris.mobile.shared.models.filterAdaptersForPlatform
import ai.ciris.mobile.shared.models.optionalFeatureAdapters
import androidx.compose.material3.RadioButton
import ai.ciris.mobile.shared.models.forAdapter
import ai.ciris.mobile.shared.ui.components.setup.AdapterToolDisclosure
import ai.ciris.mobile.shared.ui.components.setup.ALWAYS_ON_DISCLOSURE_ID
import ai.ciris.mobile.shared.ui.components.setup.AlwaysOnToolDisclosure
import ai.ciris.mobile.shared.platform.DirectoryPickerDialog
import ai.ciris.mobile.shared.platform.LocalInferenceCapability
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.getOAuthProviderName
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.probeLocalInferenceCapability
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.platform.TestAutomation

import ai.ciris.mobile.shared.platform.rememberInputSinks
import ai.ciris.mobile.shared.models.ConfigCompleteData
import ai.ciris.mobile.shared.models.ConfigSessionData
import ai.ciris.mobile.shared.models.ConfigStepResultData
import ai.ciris.mobile.shared.models.DiscoveredItemData
import ai.ciris.mobile.shared.models.LoadableAdaptersData
import ai.ciris.mobile.shared.ui.components.AdapterWizardDialog
import ai.ciris.mobile.shared.ui.components.LocalLlmServerDiscovery
import ai.ciris.mobile.shared.ui.components.rememberLocalLlmDiscoveryState
import ai.ciris.mobile.shared.viewmodels.DeviceAuthStatus
import ai.ciris.mobile.shared.viewmodels.FederationIdentitySetupState
import ai.ciris.mobile.shared.viewmodels.LlmValidationResult
import ai.ciris.mobile.shared.viewmodels.ModelInfo
import ai.ciris.mobile.shared.viewmodels.SetupStep
import ai.ciris.mobile.shared.viewmodels.hasAiStep
import ai.ciris.mobile.shared.viewmodels.isFinalSetupStep
import ai.ciris.mobile.shared.viewmodels.SetupFormState
import ai.ciris.mobile.shared.viewmodels.SetupViewModel
import ai.ciris.mobile.shared.viewmodels.DEFAULT_TEMPLATE_ID
import ai.ciris.mobile.shared.viewmodels.templatesDefaultFirst
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.viewmodels.LocationGranularity
import androidx.compose.animation.AnimatedVisibility
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import ai.ciris.mobile.shared.platform.openUrlInBrowser
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.ui.components.setup.SetupCollapsibleSection
import ai.ciris.mobile.shared.ui.components.LanguageSelector
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.filled.Settings
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.platform.rememberTestableScrollState

private const val TAG = "SetupScreen"

/**
 * Setup Wizard Screen - EXACTLY matches android/app/.../setup/ fragments
 *
 * Uses LIGHT THEME with colors from android/app/src/main/res/values/colors.xml:
 * - text_primary: #1F2937 (dark gray)
 * - text_secondary: #6B7280 (medium gray)
 * - success_light: #D1FAE5, success_dark: #065F46, success_text: #047857
 * - info_light: #DBEAFE, info_dark: #1E40AF, info_text: #1D4ED8
 */

// Colors for light-themed setup wizard
// Uses SemanticColors for status indicators (success/error/warning/info)
// while maintaining the light background design
internal object SetupColors {
    // Get semantic colors for light mode
    private val semantic = SemanticColors.forTheme(ColorTheme.DEFAULT, isDark = false)

    val Background = Color.White
    val TextPrimary = Color(0xFF1F2937)
    val TextSecondary = Color(0xFF6B7280)

    // Success (green) - derived from SemanticColors light mode
    val SuccessLight = semantic.surfaceSuccess
    val SuccessBorder = Color(0xFF6EE7B7)
    val SuccessDark = semantic.onSuccess
    val SuccessText = semantic.success

    // Info (blue) - derived from SemanticColors light mode
    val InfoLight = semantic.surfaceInfo
    val InfoBorder = Color(0xFF93C5FD)
    val InfoDark = semantic.onInfo
    val InfoText = semantic.info

    // Error (red) - derived from SemanticColors light mode
    val ErrorLight = semantic.surfaceError
    val ErrorDark = semantic.onError
    val ErrorText = semantic.error

    // Warning (amber) - derived from SemanticColors light mode. Used by the
    // under-18 stewardship panel (protective, attention-drawing, but kind).
    val WarningLight = semantic.surfaceWarning
    val WarningDark = semantic.onWarning
    val WarningText = semantic.warning

    // Gray for cards
    val GrayLight = Color(0xFFF3F4F6)

    // Primary accent
    val Primary = Color(0xFF667eea)
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    viewModel: SetupViewModel,
    apiClient: CIRISApiClient,
    onSetupComplete: () -> Unit,
    /**
     * Does the attached node carry a brain? (CIRISServer#479 — the probed
     * `ClientMode`.) Decides whether the wizard offers the AI/assistant steps.
     * Defaults to `false` for the same reason the landing screen does: asking a
     * brainless node's owner to configure an LLM is the worse wrong guess.
     */
    hasAgent: Boolean = false,
    onBackToLogin: (() -> Unit)? = null,  // Optional callback to return to login screen
    // The one-time ownership CLAIM PIN, read from the LOCAL node's claim_pin
    // FILE (ClaimPinFile.await over readLocalClaimPin — never a log banner,
    // CIRISClient#184). Used on setup COMPLETE to self-claim ownership of the
    // local node for the just-created user. SUSPEND providers so the consumer
    // can AWAIT the file (the node writes it a few seconds after health
    // answers) instead of snapshotting a possibly-null value.
    // Default null providers → claim is skipped with an honest error (no local
    // node launched on this platform, so nothing to capture).
    claimPinProvider: suspend () -> String? = { null },
    nodeCodeProvider: suspend () -> String? = { null },
    /**
     * The local node turned out to HAVE AN OWNER already (CIRISClient#184
     * item 3): leave the wizard for that owner's sign-in. Null keeps the
     * named state as a failure panel with no way on but Finish.
     */
    onOwnerSignIn: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val semantic = SemanticColors.forTheme(ColorTheme.DEFAULT, isDark = false)

    // Observe text input requests for test automation
    val textInputRequest by TestAutomation.textInputRequests.collectAsState()

    // The tags the dispatch below handles. Registration lives HERE, on the
    // line after the collector, so it cannot be forgotten separately —
    // check_ui_drivable.py fails the build if a dispatched tag is missing.
    rememberInputSinks("input_device_name", "input_fedid_label", "input_llm_base_url", "input_llm_model_text", "input_password", "input_password_confirm", "input_public_api_email", "input_username", "quick_input_llm_base_url", "quick_input_llm_model_text")
    // The provider key: applied by /input, never stored or echoed on /tree
    // (SensitiveInputs). The with-AI gate types a real one (SetupApiKeySinkTest).
    rememberInputSinks("input_api_key", "quick_input_api_key", sensitive = true)
    // Handle incoming text input requests
    LaunchedEffect(textInputRequest) {
        textInputRequest?.let { request ->
            when (request.testTag) {
                "input_public_api_email" -> {
                    if (request.clearFirst) {
                        viewModel.setPublicApiEmail(request.text)
                    } else {
                        viewModel.setPublicApiEmail(state.publicApiEmail + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                "input_username" -> {
                    if (request.clearFirst) {
                        viewModel.setUsername(request.text)
                    } else {
                        viewModel.setUsername(state.username + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                "input_password" -> {
                    if (request.clearFirst) {
                        viewModel.setUserPassword(request.text)
                    } else {
                        viewModel.setUserPassword(state.userPassword + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                "input_password_confirm" -> {
                    if (request.clearFirst) {
                        viewModel.setUserPasswordConfirm(request.text)
                    } else {
                        viewModel.setUserPasswordConfirm(state.userPasswordConfirm + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                // REQUIRED federation-identity name (FEDERATION_IDENTITY_SETUP).
                "input_fedid_label" -> {
                    if (request.clearFirst) {
                        viewModel.setFederationLabel(request.text)
                    } else {
                        viewModel.setFederationLabel(state.federationIdentity.label + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                // OPTIONAL friendly per-device name (e.g. "Mac mini") — distinct
                // from the fed-ID label. Empty is allowed.
                "input_device_name" -> {
                    if (request.clearFirst) {
                        viewModel.setDeviceName(request.text)
                    } else {
                        viewModel.setDeviceName(state.deviceName + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                // Both the advanced-setup tags (input_*) and the Quick Setup
                // tags (quick_input_*) route here: Android text input is
                // dispatched by resourceId through this handler, so a field
                // whose tag is absent is silently dropped (the test server
                // still returns success). Keep these in sync with every LLM
                // input field rendered in either flow.
                "input_api_key", "quick_input_api_key" -> {
                    if (request.clearFirst) {
                        viewModel.setLlmApiKey(request.text)
                    } else {
                        viewModel.setLlmApiKey(state.llmApiKey + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                "input_llm_model_text", "quick_input_llm_model_text" -> {
                    if (request.clearFirst) {
                        viewModel.setLlmModel(request.text)
                    } else {
                        viewModel.setLlmModel(state.llmModel + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
                "input_llm_base_url", "quick_input_llm_base_url" -> {
                    if (request.clearFirst) {
                        viewModel.setLlmBaseUrl(request.text)
                    } else {
                        viewModel.setLlmBaseUrl(state.llmBaseUrl + request.text)
                    }
                    TestAutomation.clearTextInputRequest()
                }
            }
        }
    }

    // ADD A DEVICE (CIRISServer 0.5.231): ask this node, once, whether an
    // add-device request is already outstanding (resume it after a restart) and
    // whether it has the plane at all (a bare 404 disables "Add this device").
    LaunchedEffect(Unit) { viewModel.probeAddDevice() }

    // Set up the wizard API for adapter configuration
    LaunchedEffect(Unit) {
        viewModel.setWizardApi(object : SetupViewModel.AdapterWizardApi {
            override suspend fun getLoadableAdapters(): LoadableAdaptersData {
                return apiClient.getLoadableAdapters()
            }
            override suspend fun startAdapterConfiguration(adapterType: String): ConfigSessionData {
                return apiClient.startAdapterConfiguration(adapterType)
            }
            override suspend fun executeConfigurationStep(sessionId: String, stepData: Map<String, String>): ConfigStepResultData {
                return apiClient.executeConfigurationStep(sessionId, stepData)
            }
            override suspend fun getConfigurationSessionStatus(sessionId: String): ConfigSessionData {
                return apiClient.getConfigurationSessionStatus(sessionId)
            }
            override suspend fun completeAdapterConfiguration(sessionId: String): ConfigCompleteData {
                return apiClient.completeAdapterConfiguration(sessionId)
            }
        })
    }

    // Adapter Wizard Dialog (shown when configuring adapters that require setup)
    if (state.showAdapterWizard) {
        // Create a minimal LoadableAdaptersData for the dialog to show wizard steps
        // The wizard session is what drives the actual steps
        val wizardLoadableAdapters = state.adapterWizardType?.let { adapterType ->
            state.availableAdapters.find { it.id == adapterType }?.let { adapter ->
                LoadableAdaptersData(
                    adapters = listOf(
                        ai.ciris.mobile.shared.models.LoadableAdapterData(
                            adapterType = adapter.id,
                            name = adapter.name,
                            description = adapter.description,
                            requiresConfiguration = adapter.requires_config,
                            workflowType = null,
                            stepCount = state.adapterWizardSession?.totalSteps ?: 0,
                            requiresOauth = false,
                            serviceTypes = emptyList(),
                            platformAvailable = true
                        )
                    ),
                    totalCount = 1,
                    configurableCount = 1,
                    directLoadCount = 0
                )
            }
        }

        AdapterWizardDialog(
            loadableAdapters = wizardLoadableAdapters,
            wizardSession = state.adapterWizardSession,
            isLoading = state.adapterWizardLoading,
            error = state.adapterWizardError,
            discoveredItems = state.adapterDiscoveredItems,
            discoveryExecuted = state.adapterDiscoveryExecuted,
            oauthUrl = state.adapterOAuthUrl,
            awaitingOAuthCallback = state.adapterAwaitingOAuthCallback,
            selectOptions = state.adapterSelectOptions,
            onSelectType = { /* Not used - we go directly to wizard session */ },
            onLoadDirectly = { /* Not used during setup */ },
            onSubmitStep = { stepData -> viewModel.submitAdapterWizardStep(stepData) },
            onSelectDiscoveredItem = { item -> viewModel.selectAdapterDiscoveredItem(item) },
            onSubmitManualUrl = { url -> viewModel.submitAdapterManualUrl(url) },
            onRetryDiscovery = { viewModel.executeAdapterDiscoveryStep() },
            onInitiateOAuth = { viewModel.initiateAdapterOAuthStep() },
            onCheckOAuthStatus = { viewModel.checkAdapterOAuthOnResume() },
            onBack = { viewModel.adapterWizardBack() },
            onDismiss = { viewModel.closeAdapterWizard() }
        )
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = SetupColors.Background
    ) {
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            // Step indicators at top
            StepIndicators(
                hasAiStep = hasAiStep(hasAgent, state.runWithoutAi),
                currentStep = state.currentStep,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp, horizontal = 24.dp)
            )

            // Step content — shrinks when keyboard appears, buttons stay visible
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (state.currentStep) {
                    SetupStep.YOU -> YouStep(viewModel, state, hasAgent)
                    SetupStep.JOIN_FEDERATION -> JoinFederationStep(viewModel, state, apiClient)
                    SetupStep.PRIVACY -> PrivacyStep(viewModel, state)
                    SetupStep.AI -> AiStep(viewModel, state, apiClient)
                    SetupStep.COMPLETE ->
                        CompleteStep(
                            onSetupComplete,
                            state.ownershipClaim,
                            addDevice = if (state.identityPath == IdentityPath.EXISTING) state.addDevice else null,
                            minorStewardship = state.minorStewardship,
                            isSubmitting = state.isSubmitting,
                            onRetryAddDevice = {
                                viewModel.retryAddDeviceFinish(
                                    claimPinProvider = claimPinProvider,
                                    submit = { apiClient.completeSetup(it) },
                                )
                            },
                            onNewAddDeviceRequest = { viewModel.sendAddDeviceRequest() },
                            onAskCancelAddDevice = { viewModel.askCancelAddDevice() },
                            onConfirmCancelAddDevice = { viewModel.confirmCancelAddDevice() },
                            onDismissCancelAddDevice = { viewModel.dismissCancelAddDevice() },
                            // NODE VENDOR DRIFT #14: the SAME providers the first
                            // attempt used — a retry that read the PIN differently
                            // would be a second way to claim, not a retry of the
                            // first.
                            onRetryClaim = {
                                // The ViewModel's path, so a claim that does not settle
                                // ends as a failed claim and nothing completes over it.
                                viewModel.retryClaim(
                                    claimPinProvider = claimPinProvider,
                                    nodeCodeProvider = nodeCodeProvider,
                                    submit = { apiClient.completeSetup(it) },
                                )
                            },
                            needsSetupComplete = hasAgent,
                            agentRuns = hasAgent && !state.runWithoutAi,
                            onRetryComplete = {
                                viewModel.retrySetupComplete(submit = { apiClient.completeSetup(it) })
                            },
                            onFinishUnclaimed = {
                                if (viewModel.beginFinalStep()) {
                                    coroutineScope.launch {
                                        try {
                                            PlatformLogger.i(TAG, "[ORDER] finishing setup WITHOUT a claim, by the person's choice")
                                            // The person chose this; leaving is theirs to
                                            // do, and only once the agent answered (or there
                                            // is no agent to ask).
                                            // The node client has no agent to ask: leaving is the whole act.
                                            val answered = if (hasAgent) {
                                                viewModel.runSetupComplete { apiClient.completeSetup(it) }.success
                                            } else {
                                                true
                                            }
                                            // A capture line not yet read holds the leave; Continue carries the person out.
                                            if (answered && !viewModel.state.value.ownershipClaim.capture.needsNote) onSetupComplete()
                                        } finally {
                                            viewModel.endFinalStep()
                                        }
                                    }
                                }
                            },
                            onOwnerSignIn = onOwnerSignIn,
                        )
                }
            }

            // Error display for submission failures
            state.submissionError?.let { error ->
                val isAlreadyConfigured = error.contains("already", ignoreCase = true) ||
                                          error.contains("configured", ignoreCase = true) ||
                                          error.contains("completed", ignoreCase = true)
                // Backend code for the "CIRISVerify FFI genuinely unusable on
                // this device" terminal state. (Renamed from
                // UNSUPPORTED_PLATFORM_CIRIS_VERIFY in release/2.9.5 — the old
                // name was misleading; the device's architecture is fine, the
                // signing capability is the thing that's broken.) We still
                // match the old token for backward compat with any agent that
                // hasn't shipped the rename yet.
                val isSigningUnavailable =
                    error.contains("CIRIS_VERIFY_SIGNING_UNAVAILABLE", ignoreCase = true) ||
                    error.contains("UNSUPPORTED_PLATFORM_CIRIS_VERIFY", ignoreCase = true)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            when {
                                isAlreadyConfigured -> semantic.surfaceWarning
                                isSigningUnavailable -> SetupColors.ErrorLight
                                else -> SetupColors.ErrorLight
                            }
                        )
                        .padding(16.dp)
                ) {
                    Text(
                        text = when {
                            isAlreadyConfigured -> localizedString("mobile.setup_already_complete")
                            isSigningUnavailable -> localizedString("mobile.setup_error_signing_unavailable_title")
                            else -> localizedString("mobile.setup_error")
                        },
                        fontWeight = FontWeight.Bold,
                        color = if (isAlreadyConfigured) semantic.onWarning else SetupColors.ErrorDark
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isSigningUnavailable) {
                            localizedString("mobile.setup_error_signing_unavailable_body")
                        } else {
                            error
                        },
                        fontSize = 14.sp,
                        color = if (isAlreadyConfigured) semantic.onWarning else SetupColors.ErrorDark
                    )
                    if (isSigningUnavailable) {
                        // Always render the raw backend message verbatim under
                        // a localized "Technical details" header — that's the
                        // only place engineers can read the underlying
                        // exception class + message that initialize() captured
                        // in _last_init_error. Critical for diagnosis.
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "${localizedString("mobile.setup_error_technical_details")}: $error",
                            fontSize = 12.sp,
                            color = SetupColors.ErrorDark.copy(alpha = 0.7f)
                        )
                    }
                    if (isAlreadyConfigured) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                PlatformLogger.i(TAG, " User chose to skip setup (already configured)")
                                onSetupComplete()
                            },
                            modifier = Modifier.testableClickable("btn_continue_to_app") {
                                PlatformLogger.i(TAG, " User chose to skip setup (already configured)")
                                onSetupComplete()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SetupColors.Primary
                            )
                        ) {
                            Text(localizedString("mobile.setup_continue_app"))
                        }
                    }
                }
            }

            // Navigation buttons - with navigation bar padding to avoid overlap
            NavigationButtons(
                hasAiStep = hasAiStep(hasAgent, state.runWithoutAi),
                currentStep = state.currentStep,
                canProceed = state.canProceedFromCurrentStep(),
                validationError = state.getStepValidationError(),
                isSubmitting = state.isSubmitting,
                onNext = {
                  // PRIVACY writes once, then leaves by the same road as every other step (CSD-088 §4.3).
                  val advance: () -> Unit = {
                    PlatformLogger.i(TAG, " onNext clicked, currentStep=${state.currentStep}, canProceed=${state.canProceedFromCurrentStep()}")
                    // YOU → JOIN_FEDERATION → [AI] → COMPLETE. The final step is
                    // AI on the agent build and JOIN_FEDERATION on the node
                    // client; on COMPLETE we ALSO self-claim ownership of the
                    // local node for the just-created user.
                    val isFinalStep = isFinalSetupStep(state.currentStep, hasAiStep(hasAgent, state.runWithoutAi))

                    if (isFinalStep && !hasAgent) {
                        // NODE CLIENT final step: there is NO agent /v1/setup/complete
                        // on ciris-server. The fed-ID was already minted (fed-ID step,
                        // first-run); the automated LAST step is the ownership
                        // self-claim. Then advance to COMPLETE, which renders the claim
                        // result (in-progress / owned / retry). Non-blocking — a
                        // missing PIN or failed claim surfaces in the UI, never traps.
                        // One press, one claim (#69): the ViewModel checks the step
                        // against its own state and holds isSubmitting until the
                        // claim settles, so a second press is refused.
                        PlatformLogger.i(TAG, " Final step (node client) - self-claiming local node ownership")
                        if (!viewModel.finishNodeClientSetup(
                                claimPinProvider = claimPinProvider,
                                nodeCodeProvider = nodeCodeProvider,
                            )
                        ) {
                            PlatformLogger.i(TAG, " Final step already ran or is running — ignoring the second press (#69)")
                        }
                    } else if (isFinalStep) {
                        // AGENT BUILD: CLAIM THEN COMPLETE. The self-claim
                        // (POST /v1/setup/claim-remote) needs a LIVE :4243 bearer
                        // session, and completeSetup restarts the runtime — which
                        // INVALIDATES that session. So we must claim FIRST (while
                        // the setup session is still valid) and only THEN write the
                        // config + reload. Doing complete-first left the claim to
                        // hit a dead session → 401 → node stays unclaimed → the
                        // first-run nav loop.
                        // The order lives in ONE function the tests drive:
                        // SetupViewModel.finishAgentSetup (claim settles, then
                        // the agent's setup-complete). On the add-device path the
                        // claim is add-device/complete, then claimed-session.
                        PlatformLogger.i(TAG, " Final step - CLAIM then COMPLETE")
                        if (!viewModel.finishAgentSetup(
                                claimPinProvider = claimPinProvider,
                                nodeCodeProvider = nodeCodeProvider,
                                submit = { request ->
                                    PlatformLogger.i(TAG, " Calling apiClient.completeSetup with provider=${request.llm_provider}")
                                    apiClient.completeSetup(request)
                                },
                            )
                        ) {
                            PlatformLogger.i(TAG, " Final step already running — ignoring the second press (#69)")
                        }
                    } else {
                        // AUTO-MINT ON NEXT: leaving the fed-ID step without an
                        // identity? The proceed-gate allows advancing on a valid
                        // *typed* label alone (so "Create fed-ID" is optional to
                        // tap), but the later self-claim REQUIRES a minted fed-ID.
                        // So if the user typed a name and didn't tap Create, mint it
                        // now from that name as they advance. The mint runs async and
                        // surfaces on this step; the claim also mints-if-absent as a
                        // backstop. An association-in-progress is left alone.
                        val fed = state.federationIdentity
                        // Never on the add-device path: it joins an existing
                        // identity, and minting here is the second identity
                        // CSD-093 exists to prevent.
                        if (state.currentStep == SetupStep.YOU &&
                            state.identityPath == IdentityPath.NEW &&
                            !fed.minted && !fed.admitted && !fed.inProgress &&
                            fed.isLabelValid()
                        ) {
                            PlatformLogger.i(TAG, " fed-ID not minted but name is set — auto-minting on Next")
                            viewModel.runFederationIdentitySetup()
                        }
                        PlatformLogger.i(TAG, " Not final step - calling viewModel.nextStep()")
                        viewModel.nextStep()
                    }
                  }
                  if (state.currentStep == SetupStep.PRIVACY) viewModel.keepPrivacyThen(advance) else advance()
                },
                onBack = { viewModel.previousStep() },
                onBackToLogin = onBackToLogin,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            )
        }
    }
}

// ========== Step Indicators ==========
@Composable
private fun StepIndicators(
    currentStep: SetupStep,
    /**
     * Whether an LLM screen will be visited: the probed mode (CIRISServer#479)
     * AND the person's answer on screen 1. Three dots when there is one, two
     * when there is not — a third dot for a screen the wizard will skip is a
     * progress bar that lies about how much is left.
     */
    hasAiStep: Boolean,
    modifier: Modifier = Modifier
) {
    // You → Join the federation → AI. A node client has no brain to configure,
    // and someone who chose to run without an AI assistant has nothing to
    // configure either; both show two.
    val steps = if (hasAiStep) {
        listOf(SetupStep.YOU to "1", SetupStep.JOIN_FEDERATION to "2", SetupStep.PRIVACY to "3", SetupStep.AI to "4")
    } else {
        listOf(SetupStep.YOU to "1", SetupStep.JOIN_FEDERATION to "2", SetupStep.PRIVACY to "3")
    }
    val currentFlowIndex = steps.indexOfFirst { it.first == currentStep }

    Row(
        modifier = modifier.testable("setup_step_indicators"),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { index, (step, number) ->
            val isActive = if (currentFlowIndex >= 0) currentFlowIndex >= index else currentStep >= step
            val isComplete = if (currentFlowIndex >= 0) currentFlowIndex > index else currentStep > step
            val stepName = step.name.lowercase()

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .testable("step_indicator_$stepName", if (isComplete) "complete" else if (isActive) "active" else "inactive")
                    .background(
                        color = if (isActive) SetupColors.Primary else SetupColors.GrayLight,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isComplete) "✓" else number,
                    color = if (isActive) Color.White else SetupColors.TextSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (index < steps.size - 1) {
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .height(2.dp)
                        .background(
                            color = if (isComplete) SetupColors.Primary else SetupColors.GrayLight
                        )
                )
            }
        }
    }
}



/**
 * Localized string with an English fallback for keys not yet in the 29-locale
 * manifest. [localizedString] returns the KEY itself when a key is absent (not
 * ""), so treat "blank OR equal to the key" as missing and render [fallback].
 * Same pattern as `AnnounceDecisionCard.l10nOr` — it lets new UI ship before the
 * catalogue catches up, without machine-translating 29 locales badly.
 */
@Composable
private fun l10nOr(key: String, fallback: String): String {
    val v = localizedString(key)
    return if (v.isBlank() || v == key) fallback else v
}

// ========== Screen 1 — You ==========

/**
 * **Who are you?** One screen, one question.
 *
 * WELCOME, ACCOUNT_AND_CONFIRMATION, FEDERATION_IDENTITY_SETUP and AGE_RANGE all
 * asked it, in four vocabularies, on four consecutive screens. WELCOME collected
 * nothing at all — 169 lines with no interactive element — and its "what CIRIS
 * is" paragraph is this screen's header. The rest are sections of one form.
 *
 * The fed-ID mint keeps its OWN button inside its card: it is an apex act with a
 * hardware ceremony (TPM / Secure Enclave / StrongBox), and folding it into Next
 * would strand the user mid-screen with no legible cause when the ceremony
 * fails.
 */
@Composable
private fun YouStep(
    viewModel: SetupViewModel,
    state: SetupFormState,
    /** The probed mode (CIRISServer#479) — the welcome copy differs. */
    hasAgent: Boolean,
    modifier: Modifier = Modifier
) {
    // ONE scroll for the whole screen — the sections below deliberately do not
    // scroll themselves (nesting two vertical scrolls is a Compose crash).
    // A VISIBLE SCROLLBAR, FOR THE PLATFORM THAT HAS NO OTHER HINT.
    // Every step already scrolled; on desktop nothing SAID so, because a
    // pointer gets no momentum indicator the way a finger does — so a page
    // taller than the window looked like a page that was simply cut off.
    // VerticalScrollbar is an expect/actual that draws on desktop and is a
    // no-op on mobile, where the platform already indicates it.
    val scrollState = rememberTestableScrollState()
    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(scrollState)
    ) {
        Text(
            text = localizedString("setup.welcome_title"),
            color = SetupColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Text(
            text = if (hasAgent) {
                localizedString("setup.welcome_desc")
            } else {
                localizedString("mobile.setup_welcome_desc_node")
            },
            color = SetupColors.TextSecondary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            modifier = Modifier.padding(bottom = 20.dp)
        )

        // EVERYTHING ON THIS SCREEN IS REQUIRED, AND IT READS IN THE ORDER A
        // PERSON WOULD ASK IT.
        //
        //   1. Do you want an AI assistant?  — decides whether there is a third
        //      screen at all, so it is asked before anything is configured.
        //      Agent builds only: a node client has no brain to switch on, and
        //      offering the choice there would be offering something that cannot
        //      happen.
        //   2. How old are you?              — gates minor-stewardship and seeds
        //      the fed-ID, so nothing below it can be judged until it is answered.
        //   3. Who do you sign in as?        — username/password, non-OAuth only.
        //   4. What is the identity called?  — auto-populates from 3, overridable.
        //
        // Optional fields live at the BOTTOM of their own section rather than
        // between two required ones, so a person filling only what is required
        // never has to skip past something to reach the next thing that blocks.
        // 0. THE FIRST QUESTION (CIRISServer 0.5.231, FSD/ADD_DEVICE.md §1):
        //    a new CIRIS ID, or this device added to one the person already
        //    has. Everything below depends on the answer, so nothing below it
        //    is shown until it is given.
        IdentityPathChoice(
            path = state.identityPath,
            onChoose = { viewModel.chooseIdentityPath(it) },
            locked = state.identityPath == IdentityPath.EXISTING && state.addDevice.pathLocked,
        )
        Spacer(modifier = Modifier.height(24.dp))
        when (state.identityPath) {
            IdentityPath.NEW -> {
                if (hasAgent) {
                    AiPreferenceSection(viewModel = viewModel, state = state)
                    Spacer(modifier = Modifier.height(24.dp))
                }
                AgeRangeSection(viewModel = viewModel, state = state)
                Spacer(modifier = Modifier.height(24.dp))
                AccountSection(viewModel = viewModel, state = state)
                Spacer(modifier = Modifier.height(24.dp))
                FederationIdentitySection(viewModel = viewModel, state = state)
            }
            // ADD THIS DEVICE: the device's name and the person's fedID, and
            // NOTHING that names the identity. No age band either: the age is
            // the identity's, already recorded where it was minted. With an
            // agent the local account stays, because the agent's own
            // setup-complete creates its user from it.
            IdentityPath.EXISTING -> {
                if (hasAgent) {
                    AiPreferenceSection(viewModel = viewModel, state = state)
                    Spacer(modifier = Modifier.height(24.dp))
                }
                AddThisDeviceSection(
                    state = state.addDevice,
                    deviceName = state.deviceName,
                    onDeviceName = { viewModel.setDeviceName(it) },
                    onContact = { viewModel.setAddDeviceContact(it) },
                    // No onSend: the request goes out at the LAST step, after consent and
                    // the AI step (CSD-093). This step only asks for the name and the fedID.
                    onAskCancel = { viewModel.askCancelAddDevice() },
                    onConfirmCancel = { viewModel.confirmCancelAddDevice() },
                    onDismissCancel = { viewModel.dismissCancelAddDevice() },
                )
            }
            null -> Unit
        }
    }
    VerticalScrollbar(
        scrollState = scrollState,
        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
    )
    }
}

// ========== Screen 2 — Join the federation ==========

/**
 * **Do you join?** The consent decision, RENDERED from
 * `ciris_server.consent_disclosure()`.
 *
 * Not composed here, deliberately: the export exists so the wizard shows the
 * substrate's own words, because "a wizard that writes its own version of that
 * paragraph drifts from the substrate the moment either changes". Every string
 * arrives with a catalogue key, so [disclosureText] renders the user's locale
 * and falls back to the substrate's wording rather than to a raw key.
 *
 * Announce is stated as the FLOOR for service, not offered as a preference. The
 * two grants are separate toggles on opposite edges — sending traces and being
 * scored — and location leads with what it is FOR, because "presented first as a
 * restriction mechanism it reads as a pure cost, and an operator declines it".
 */
@Composable
private fun JoinFederationStep(
    viewModel: SetupViewModel,
    state: SetupFormState,
    apiClient: CIRISApiClient,
    modifier: Modifier = Modifier
) {
    var disclosure by remember { mutableStateOf<ConsentDisclosure?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var loadAttempt by remember { mutableStateOf(0) }

    LaunchedEffect(loadAttempt) {
        loadError = null
        try {
            val d = apiClient.getConsentDisclosure()
            disclosure = d
            viewModel.noteConsentDisclosureShown()
            // No replication grant → no question to answer. Say so, and let the
            // step be left; without this Next stayed disabled with no cause shown.
            if (d.grant("replication") == null) viewModel.noteTraceQuestionAbsent()
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "consent disclosure unavailable: ${e.message}")
            loadError = e.message ?: "unavailable"
        }
    }

    // A VISIBLE SCROLLBAR, FOR THE PLATFORM THAT HAS NO OTHER HINT.
    // Every step already scrolled; on desktop nothing SAID so, because a
    // pointer gets no momentum indicator the way a finger does — so a page
    // taller than the window looked like a page that was simply cut off.
    // VerticalScrollbar is an expect/actual that draws on desktop and is a
    // no-op on mobile, where the platform already indicates it.
    val scrollState = rememberTestableScrollState()
    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(scrollState)
    ) {
        val d = disclosure
        if (d == null) {
            // No hand-written substitute. Rendering our own version of this copy
            // is the exact drift the disclosure export prevents, so an
            // unreachable node shows why, not an invented paragraph.
            Text(
                text = l10nOr("setup.federation_title", "Join the federation"),
                color = SetupColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            val err = loadError
            if (err == null) {
                Text(
                    text = l10nOr("mobile.status_loading", "Loading…"),
                    color = SetupColors.TextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.testable("setup_consent_loading"),
                )
            } else {
                // ERROR, never an empty page: the question cannot be asked
                // without the substrate's words, so Next stays disabled and the
                // step says why, with a way to ask again.
                Text(
                    text = localizedString("mobile.setup_consent_error", mapOf("reason" to err)),
                    color = SetupColors.ErrorText,
                    fontSize = 14.sp,
                    modifier = Modifier.testable("setup_consent_error", err),
                )
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = { loadAttempt++ },
                    modifier = Modifier.testableClickable("btn_setup_consent_retry") { loadAttempt++ },
                ) { Text(localizedString("mobile.setup_consent_retry"), color = SetupColors.Primary) }
            }
            // The local-communities question reads nothing from the node and writes nothing to it, so it is
            // drawn even when the disclosure did not load.
            LocalCommunityQuestion(
                answer = state.localCommunityIntent,
                onAnswer = { viewModel.setLocalCommunityIntent(it) },
            )
            return@Column
        }

        // ── The primary action ──────────────────────────────────────────────
        Text(
            text = disclosureText(d.primaryAction),
            color = SetupColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // ── Announce: a REQUIREMENT, stated as one ──────────────────────────
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SetupColors.InfoLight,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = disclosureText(d.announceRequirement),
                    color = SetupColors.InfoText,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (state.isMinorBand()) {
                    // Not offered to an under-18 or undeclared account: minors are
                    // not discoverable by unconnected adults (CIRISConstitution#111)
                    // and the server's limit for them has not landed (0.5.218).
                    Text(
                        text = localizedString("mobile.setup_announce_not_offered_minor"),
                        color = SetupColors.InfoText,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.testable("txt_announce_not_offered"),
                    )
                } else {
                    // Per device (CIRISServer#655): this switch announces THIS
                    // device, the one people can reach you through.
                    ConsentToggleRow(
                        label = localizedString("mobile.announce_decision_toggle_label"),
                        checked = state.announceOwnership,
                        onCheckedChange = { viewModel.setAnnounceOwnership(it) },
                        testTag = "toggle_announce_ownership",
                    )
                }
            }
        }

        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.testableClickable("btn_consent_details") { expanded = !expanded }
        ) {
            Text(
                text = if (expanded) "▾ " + l10nOr("mobile.setup_hide_details", "Hide details")
                       else "▸ " + l10nOr("mobile.setup_show_details", "Show details"),
                color = SetupColors.Primary,
                fontSize = 14.sp,
            )
        }

        // ── Send traces: a QUESTION, not a switch ───────────────────────────
        // The substrate's own title and permits line, then Yes / No with
        // neither pre-selected — the same shape as the age band on screen 1,
        // and for the same reason: a default the person can leave alone is
        // not an answer. Next is disabled until one is chosen
        // (SetupFormState.traceConsentAnswered). The cost of No is stated on
        // the question, before the choice: no capacity score, no commons
        // credits. What follows — be scored, location — only applies to traces
        // that are sent, so it appears once the answer is Yes.
        val replication = d.grant("replication")
        if (replication != null) {
            TraceConsentQuestion(
                grant = replication,
                answered = state.traceConsentAnswered,
                consented = state.accordMetricsConsent,
                onAnswer = { viewModel.setAccordMetricsConsent(it) },
            )
        } else {
            // CSD-082 §2 `empty`: the node offered no trace grant, so there is
            // nothing to answer and nothing is sent. Said on screen, not implied.
            Text(
                text = localizedString("mobile.setup_consent_no_trace_grant"),
                color = SetupColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(vertical = 8.dp).testable("setup_consent_empty"),
            )
        }

        val sendsTraces = state.traceConsentAnswered && state.accordMetricsConsent
        if (sendsTraces) {
            d.grant("analyze")?.let { g ->
                ConsentGrantRow(
                    grant = g,
                    checked = state.traceAnalyze,
                    onCheckedChange = { viewModel.setTraceAnalyze(it) },
                    testTag = "toggle_trace_analyze",
                    showDetail = expanded,
                    declining = d.decliningAnalyze,
                )
            }

            if (expanded) {
                Text(
                    text = disclosureText(d.independent),
                    color = SetupColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )
            }
        }

        // ── Local communities: its own question, kept on this device ─────────
        LocalCommunityQuestion(
            answer = state.localCommunityIntent,
            onAnswer = { viewModel.setLocalCommunityIntent(it) },
        )
    }
    VerticalScrollbar(
        scrollState = scrollState,
        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
    )
    }
}

/**
 * "Local communities tied to your geographic location are available if you share your rough location."
 *
 * Yes / No, neither selected (CC 4.5.13: an answer a person can leave on its default is not an answer);
 * Next does not wait for it. Local communities are coming soon, so this only records an interest: the answer is
 * kept on THIS DEVICE and sent nowhere, and the screen says so. It is not an answer to any location grant, and it
 * never stands in for one: you are asked again before anything about where you are is shared.
 * Tags: `opt_setup_place.yes`, `opt_setup_place.no`, `txt_setup_place_unanswered`.
 */
@Composable
private fun LocalCommunityQuestion(
    answer: ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent,
    onAnswer: (ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent) -> Unit,
) {
    val yes = ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent.YES
    val no = ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent.NO
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SetupColors.GrayLight,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = localizedString("mobile.setup_place_question"),
                color = SetupColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testable("txt_setup_place_question"),
            )
            Text(
                text = localizedString("mobile.setup_place_coming_soon"),
                color = SetupColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(top = 6.dp).testable("txt_setup_place_coming_soon"),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                listOf(yes to ("yes" to "mobile.setup_place_yes"), no to ("no" to "mobile.setup_place_no")).forEach { (value, tagText) ->
                    val (tag, key) = tagText
                    val selected = answer == value
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testableClickable("opt_setup_place.$tag") { onAnswer(value) },
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(
                            text = localizedString(key),
                            color = SetupColors.TextPrimary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
            val note = when (answer) {
                ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent.UNANSWERED -> "mobile.setup_place_unanswered"
                yes -> "mobile.setup_place_kept_here"
                else -> "mobile.setup_place_no_cost"
            }
            Text(
                text = localizedString(note),
                color = SetupColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 6.dp).testable("txt_setup_place_note", answer.name.lowercase()),
            )
            if (answer == no) {
                Text(
                    text = localizedString("mobile.setup_place_kept_here"),
                    color = SetupColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/**
 * Render a substrate string in the user's language.
 *
 * [DisclosureString.id] is a dot-notation key into the 29-locale catalogue and
 * [DisclosureString.text] is the substrate's own wording. `localizedString`
 * returns the KEY when it has no entry, so treat that as "missing" and fall back
 * to the substrate — a locale that has not caught up degrades to correct English
 * rather than to a raw identifier.
 */
@Composable
private fun disclosureText(s: DisclosureString): String {
    val localized = localizedString(s.id)
    return if (localized.isBlank() || localized == s.id) s.text else localized
}

/**
 * The send-traces question. Yes / No side by side, nothing pre-selected, the
 * cost of No stated underneath so it is read before choosing — the age band's
 * shape (see [AgeRangeSection]), because it is the same kind of question: one
 * the person has to answer, not one they may leave on its default.
 *
 * Tags mirror the age band's: `trace_consent_yes` / `trace_consent_no`.
 */
@Composable
private fun TraceConsentQuestion(
    grant: ConsentGrantDisclosure,
    answered: Boolean,
    consented: Boolean,
    onAnswer: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(
            text = disclosureText(grant.title),
            color = SetupColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = disclosureText(grant.permits),
            color = SetupColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
        )
        // THE TWO ANSWERS SHARE ONE ROW, AND NOTHING ELSE JOINS THEM — the
        // zero-width lesson of CIRISClient#42 (an unweighted child in a Row of
        // weighted ones takes the whole row).
        val options = listOf(
            true to ("yes" to localizedString("mobile.common_yes")),
            false to ("no" to localizedString("mobile.common_no")),
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEach { (value, meta) ->
                val (token, label) = meta
                val selected = answered && consented == value
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) SetupColors.Primary.copy(alpha = 0.18f) else SetupColors.InfoLight,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = if (value) 8.dp else 0.dp)
                        .testableClickable("trace_consent_$token") { onAnswer(value) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { onAnswer(value) },
                        )
                        Text(
                            text = label,
                            color = SetupColors.InfoDark,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
        // The consequence, on the question rather than discovered afterwards.
        Text(
            text = localizedString("mobile.trace_consent_decline_note"),
            color = SetupColors.TextSecondary,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
        // CC 4.5.13: unanswered is allowed, and says what it means.
        if (!answered) {
            Text(
                text = localizedString("mobile.trace_consent_unanswered_note"),
                color = SetupColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 4.dp).testable("txt_trace_consent_unanswered"),
            )
        }
    }
}

@Composable
private fun ConsentToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = SetupColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testableClickable(testTag) { onCheckedChange(!checked) },
        )
    }
}

/**
 * One consent grant. [declining] is rendered when the substrate says the grant
 * may be declined and names what declining costs — the operator is entitled to
 * both halves before answering.
 */
@Composable
private fun ConsentGrantRow(
    grant: ConsentGrantDisclosure,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    showDetail: Boolean,
    declining: DecliningDisclosure?,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        ConsentToggleRow(
            label = disclosureText(grant.title),
            checked = checked,
            onCheckedChange = onCheckedChange,
            testTag = testTag,
        )
        Text(
            text = disclosureText(grant.permits),
            color = SetupColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
        if (showDetail && declining?.allowed == true) {
            declining.summary?.let {
                Text(
                    text = disclosureText(it),
                    color = SetupColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            declining.costs.forEach { cost ->
                Text(
                    text = "• ${disclosureText(cost)}",
                    color = SetupColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

// ========== Screen 3 — AI ==========
/**
 * **What powers it?** Arrives pre-answered for almost everyone.
 *
 * The old default was `OpenAI` with an empty key: Next disabled, "API key is
 * required", and nothing signposting the way out — while three keyless paths
 * existed, two of them buried at positions 12 and 13 of a 15-item dropdown. So
 * the platform picks the default it can actually run: the CIRIS proxy where an
 * OAuth token is the credential, on-device inference where the hardware allows
 * it, and otherwise the keyless-first provider list.
 *
 * "Run without AI" is offered LAST and is never a default — defaulting it would
 * disable a working agent on capable hardware. It is also not a no-op: it writes
 * `CIRIS_SERVICES_DISABLED=true`, without which the next boot makes
 * `llm_service` critical and initialization aborts instead of degrading.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiStep(
    viewModel: SetupViewModel,
    state: SetupFormState,
    apiClient: CIRISApiClient,
    modifier: Modifier = Modifier
) {
    // State for connection testing
    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<LlmValidationResult?>(null) }
    var availableModels by remember { mutableStateOf<List<ModelInfo>>(emptyList()) }

    /** Shared key/model-list/selected-model verdict (#1062), same as LLM settings. */
    var configCheck by remember { mutableStateOf<ai.ciris.mobile.shared.api.LlmConfigCheck?>(null) }
    val coroutineScope = rememberCoroutineScope()

    // State for local LLM server discovery (finds running servers on network)
    val discoveryState = rememberLocalLlmDiscoveryState()

    // Probe on-device inference capability (checks if system CAN run local inference)
    // Cheap: ActivityManager/NSProcessInfo call + disk check
    val localInference: LocalInferenceCapability = remember { probeLocalInferenceCapability() }

    // Platform default, applied ONCE and only while the provider is still the
    // untouched `OpenAI` — never overwrite a choice the user has made.
    //
    // The CIRIS proxy is offered wherever the person signed in with Google or
    // Apple, desktop included: the OAuth ID token IS the credential, so an
    // OAuth sign-in lands on the free CIRIS models (`initialSetupMode`) and can
    // switch to BYOK. `!state.isGoogleAuth` below only keeps this on-device
    // default from overriding that landing.
    LaunchedEffect(localInference.isReady) {
        val untouched = state.llmProvider.equals("OpenAI", ignoreCase = true) &&
            state.llmApiKey.isEmpty() && !state.runWithoutAi
        if (untouched && !state.isGoogleAuth && localInference.isReady) {
            PlatformLogger.i(TAG, "[AI] defaulting to on-device inference (device is capable)")
            viewModel.setLlmProvider(SetupViewModel.LOCAL_ON_DEVICE_PROVIDER_ID)
        }
    }

    // A VISIBLE SCROLLBAR, FOR THE PLATFORM THAT HAS NO OTHER HINT.
    // Every step already scrolled; on desktop nothing SAID so, because a
    // pointer gets no momentum indicator the way a finger does — so a page
    // taller than the window looked like a page that was simply cut off.
    // VerticalScrollbar is an expect/actual that draws on desktop and is a
    // no-op on mobile, where the platform already indicates it.
    val scrollState = rememberTestableScrollState()
    Box(modifier = modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(scrollState)
    ) {
        Text(
            text = localizedString("setup.llm_title"),
            color = SetupColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        Text(
            text = localizedString("setup.llm_desc"),
            color = SetupColors.TextSecondary,
            fontSize = 14.sp,
            modifier = Modifier.padding(bottom = 24.dp)
        )

        // NO "run without AI" TOGGLE HERE ANY MORE.
        //
        // The question moved to screen 1, where it is asked before anything is
        // configured: "CIRIS can run with or without an AI assistant, which
        // would you like?" Reaching THIS screen now means the person said yes,
        // so offering to undo it here would be asking twice and answering once.
        //
        // It also removes a real defect. While the toggle lived here, flipping
        // it made `hasAiStep` false while the user was standing ON the AI step,
        // so `isFinalSetupStep` stopped calling it final and the button read
        // "Next" on the last screen. Moving the question makes that state
        // unreachable rather than handled.

        // CIRIS Proxy card (for Google users in CIRIS_PROXY mode)
        if (state.isGoogleAuth && state.setupMode == SetupMode.CIRIS_PROXY) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SetupColors.SuccessLight,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        Text(
                            text = "✓",
                            color = SetupColors.SuccessDark,
                            fontSize = 20.sp,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = localizedString("mobile.setup_free_ready"),
                            color = SetupColors.SuccessDark,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = localizedString("mobile.setup_free_desc").replace("{provider}", getOAuthProviderName()),
                        color = SetupColors.SuccessText,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }
            }

            // Advanced option link
            TextButton(
                onClick = { viewModel.setSetupMode(SetupMode.BYOK) },
                modifier = Modifier
                    .padding(bottom = 16.dp)
                    .testableClickable("btn_switch_to_byok") { viewModel.setSetupMode(SetupMode.BYOK) }
            ) {
                Text(
                    text = localizedString("mobile.setup_own_provider"),
                    color = SetupColors.TextSecondary,
                    fontSize = 14.sp
                )
            }
        }

        // BYOK mode header (for Google users who switched to BYOK)
        if (state.isGoogleAuth && state.setupMode == SetupMode.BYOK) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SetupColors.InfoLight,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localizedString("mobile.setup_using_own"),
                            color = SetupColors.InfoDark,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = localizedString("mobile.setup_switch_back"),
                            color = SetupColors.InfoText,
                            fontSize = 12.sp
                        )
                    }
                    TextButton(
                        onClick = { viewModel.setSetupMode(SetupMode.CIRIS_PROXY) },
                        modifier = Modifier.testableClickable("btn_use_free_ai") {
                            viewModel.setSetupMode(SetupMode.CIRIS_PROXY)
                        }
                    ) {
                        Text(localizedString("mobile.setup_use_free"), color = SetupColors.InfoDark)
                    }
                }
            }
        }

        // BYOK configuration (shown when in BYOK mode or for non-Google users)
        if (state.setupMode == SetupMode.BYOK || !state.isGoogleAuth) {
            // Provider selection
            Text(
                text = localizedString("mobile.setup_provider"),
                color = SetupColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            var providerExpanded by remember { mutableStateOf(false) }

            // Dynamic provider list from ViewModel - includes:
            // - Cloud/hosted providers (OpenAI, Anthropic, etc.)
            // - Discovered local servers (Ollama, llama.cpp, etc.)
            // - On-device Gemma 4 (when localInference.isReady or .isComingSoon)
            val providers = viewModel.availableProviders

            // Add on-device option if capable (mobile or desktop with sufficient resources)
            val showOnDeviceProvider = localInference.isReady || localInference.isComingSoon
            val onDeviceEntry = SetupViewModel.LOCAL_ON_DEVICE_DISPLAY_NAME

            // Get display name for current provider
            val currentProviderDisplay = providers.find { it.first == state.llmProvider }?.second ?: state.llmProvider

            ExposedDropdownMenuBox(
                expanded = providerExpanded,
                onExpandedChange = { providerExpanded = it }
            ) {
                OutlinedTextField(
                    value = currentProviderDisplay,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                        .testableClickable("input_llm_provider") { providerExpanded = !providerExpanded },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = SetupColors.TextPrimary,
                        unfocusedTextColor = SetupColors.TextPrimary,
                        focusedBorderColor = SetupColors.Primary,
                        unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                        cursorColor = SetupColors.Primary
                    )
                )

                ExposedDropdownMenu(
                    expanded = providerExpanded,
                    onDismissRequest = { providerExpanded = false }
                ) {
                    providers.forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                viewModel.setLlmProvider(key)
                                providerExpanded = false
                            },
                            modifier = Modifier.testableClickable("menu_provider_$key") {
                                viewModel.setLlmProvider(key)
                                providerExpanded = false
                            }
                        )
                    }

                    // Show on-device option if capable (includes DESKTOP_CAPABLE)
                    if (showOnDeviceProvider) {
                        val isStub = localInference.isComingSoon
                        // iOS-stub devices still advertise the option so
                        // users know it exists, but the click is disabled
                        // until a model bundle is installed.
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = if (isStub) {
                                            "$onDeviceEntry — Coming Soon"
                                        } else {
                                            onDeviceEntry
                                        },
                                        color = if (isStub) SetupColors.TextSecondary else SetupColors.TextPrimary,
                                    )
                                    Text(
                                        text = localInference.reason,
                                        color = SetupColors.TextSecondary,
                                        fontSize = 11.sp,
                                    )
                                }
                            },
                            enabled = !isStub,
                            onClick = {
                                viewModel.selectLocalOnDeviceProvider()
                                providerExpanded = false
                            },
                            modifier = Modifier.testableClickable("menu_provider_mobile_local", enabled = !isStub) {
                                if (!isStub) {
                                    viewModel.selectLocalOnDeviceProvider()
                                    providerExpanded = false
                                }
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Local providers that need endpoint URL
            val isLocalProvider = state.llmProvider in listOf("local", "local_inference", "openai_compatible", "other")

            // Performance warning for local inference providers
            val isMobileLocalProvider = state.llmProvider == SetupViewModel.LOCAL_ON_DEVICE_PROVIDER_ID ||
                state.llmProvider == SetupViewModel.LOCAL_ON_DEVICE_DISPLAY_NAME
            if (state.llmProvider == "local_inference" || isMobileLocalProvider) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SetupColors.InfoLight.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = CIRISIcons.info,
                            contentDescription = null,
                            tint = SetupColors.Primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = localizedString("mobile.llm_local_inference_performance_warning"),
                            style = MaterialTheme.typography.bodySmall,
                            color = SetupColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Local Inference Server Discovery UI
            if (state.llmProvider == "local_inference") {
                LocalLlmServerDiscovery(
                    state = discoveryState,
                    apiClient = apiClient,
                    localInferenceCapability = localInference,
                    onServerSelected = { server ->
                        // Set base URL from discovered server
                        val baseUrl = when (server.serverType) {
                            "ollama" -> "${server.url}/v1"
                            else -> "${server.url}/v1"
                        }
                        viewModel.setLlmBaseUrl(baseUrl)

                        // Populate availableModels from discovered server
                        if (server.models.isNotEmpty()) {
                            availableModels = server.models.map { modelId ->
                                ModelInfo(
                                    id = modelId,
                                    displayName = modelId,
                                    contextWindow = null,
                                    cirisCompatible = true,
                                    cirisRecommended = false
                                )
                            }
                            // Auto-select first model
                            viewModel.setLlmModel(server.models.first())
                        }
                    },
                    primaryColor = SetupColors.Primary,
                    surfaceColor = SetupColors.Background,
                    textColor = SetupColors.TextPrimary,
                    secondaryTextColor = SetupColors.TextSecondary
                )

                Spacer(modifier = Modifier.height(16.dp))
            }

            // Endpoint URL for local providers (show for all local providers)
            if (isLocalProvider) {
                Text(
                    text = "Endpoint URL (optional)",
                    color = SetupColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                OutlinedTextField(
                    value = state.llmBaseUrl,
                    onValueChange = { viewModel.setLlmBaseUrl(it) },
                    modifier = Modifier.fillMaxWidth().testable("input_llm_base_url"),
                    placeholder = { Text("http://localhost:11434/v1", color = SetupColors.TextSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = SetupColors.TextPrimary,
                        unfocusedTextColor = SetupColors.TextPrimary,
                        focusedBorderColor = SetupColors.Primary,
                        unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                        cursorColor = SetupColors.Primary
                    ),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(16.dp))
            }

            // API Key input: skip for local/keyless providers
            // - LocalAI (uses Ollama with no key)
            // - local, local_inference (discovered local servers)
            // - mobile_local (on-device Gemma 4)
            // Note: isMobileLocalProvider already defined above for performance warning
            val isKeylessProvider = state.llmProvider in listOf("local", "local_inference", "LocalAI")
            if (!isKeylessProvider && !isMobileLocalProvider) {
                val apiKeyLabel = if (state.llmProvider == "OpenAI Compatible") {
                    "API Key (optional)"
                } else {
                    localizedString("mobile.setup_api_key_label")
                }
                Text(
                    text = apiKeyLabel,
                    color = SetupColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                var showApiKey by remember { mutableStateOf(false) }

                OutlinedTextField(
                    value = state.llmApiKey,
                    onValueChange = { viewModel.setLlmApiKey(it) },
                    modifier = Modifier.fillMaxWidth().testable("input_api_key"),
                    placeholder = { Text("sk-...", color = SetupColors.TextSecondary) },
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(
                            onClick = { showApiKey = !showApiKey },
                            modifier = Modifier.testableClickable("btn_toggle_api_key") { showApiKey = !showApiKey }
                        ) {
                            Text(
                                text = if (showApiKey) "Hide" else "Show",
                                color = SetupColors.Primary,
                                fontSize = 12.sp
                            )
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = SetupColors.TextPrimary,
                        unfocusedTextColor = SetupColors.TextPrimary,
                        focusedBorderColor = SetupColors.Primary,
                        unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                        cursorColor = SetupColors.Primary
                    ),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(16.dp))
            }

            // Model selection - dropdown if models available, text field otherwise
            Text(
                text = if (availableModels.isNotEmpty()) "Model" else "Model (optional)",
                color = SetupColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            if (availableModels.isNotEmpty()) {
                // Show dropdown with live models from provider
                var modelExpanded by remember { mutableStateOf(false) }
                val selectedModel = availableModels.find { it.id == state.llmModel }

                ExposedDropdownMenuBox(
                    expanded = modelExpanded,
                    onExpandedChange = { modelExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedModel?.displayName ?: state.llmModel.ifEmpty { "Select a model" },
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor()
                            .testableClickable("input_llm_model") { modelExpanded = !modelExpanded },
                        trailingIcon = {
                            if (selectedModel?.cirisRecommended == true) {
                                Icon(CIRISIcons.star, contentDescription = "Recommended", tint = SetupColors.Primary, modifier = Modifier.size(16.dp))
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = SetupColors.TextPrimary,
                            unfocusedTextColor = SetupColors.TextPrimary,
                            focusedBorderColor = SetupColors.Primary,
                            unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                            cursorColor = SetupColors.Primary
                        )
                    )

                    ExposedDropdownMenu(
                        expanded = modelExpanded,
                        onDismissRequest = { modelExpanded = false },
                        // A provider's live list is longer than the menu is tall
                        // (run 43438260138, Windows: the chosen model sat below the
                        // fold). The menu scrolls for a person; this lets the test
                        // driver scroll it too. Only while open: a closed menu must
                        // not become the newest scrollable and take the page's scrolls.
                        scrollState = if (modelExpanded) {
                            rememberTestableScrollState(name = "setup_model_menu")
                        } else {
                            rememberScrollState()
                        }
                    ) {
                        // Show recommended models first
                        val sortedModels = availableModels.sortedByDescending {
                            when {
                                it.cirisRecommended -> 2
                                it.cirisCompatible -> 1
                                else -> 0
                            }
                        }
                        sortedModels.forEach { model ->
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = model.displayName,
                                                fontWeight = if (model.cirisRecommended) FontWeight.Bold else FontWeight.Normal
                                            )
                                            if (model.contextWindow != null) {
                                                Text(
                                                    text = "${model.contextWindow / 1000}K context",
                                                    fontSize = 11.sp,
                                                    color = SetupColors.TextSecondary
                                                )
                                            }
                                        }
                                        Row {
                                            if (model.cirisRecommended) {
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = SetupColors.SuccessLight
                                                ) {
                                                    Text(
                                                        "[*] Best",
                                                        fontSize = 10.sp,
                                                        color = SetupColors.SuccessDark,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                    )
                                                }
                                            } else if (model.cirisCompatible) {
                                                Surface(
                                                    shape = RoundedCornerShape(4.dp),
                                                    color = SetupColors.InfoLight
                                                ) {
                                                    Text(
                                                        "Compatible",
                                                        fontSize = 10.sp,
                                                        color = SetupColors.InfoDark,
                                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                },
                                onClick = {
                                    viewModel.setLlmModel(model.id)
                                    modelExpanded = false
                                },
                                modifier = Modifier.testableClickable("menu_model_${model.id.replace("/", "_").replace(":", "_")}") {
                                    viewModel.setLlmModel(model.id)
                                    modelExpanded = false
                                }
                            )
                        }
                    }
                }

                Text(
                    text = "[*] =" + localizedString("mobile.setup_configured"), // Using "Configured" as best match for "Recommended"
                    color = SetupColors.TextSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            } else {
                // Fallback to text input before validation
                OutlinedTextField(
                    value = state.llmModel,
                    onValueChange = { viewModel.setLlmModel(it) },
                    modifier = Modifier.fillMaxWidth().testable("input_llm_model_text"),
                    placeholder = {
                        Text(
                            text = when (state.llmProvider) {
                                "openai" -> "gpt-4o"
                                "anthropic" -> "claude-sonnet-4-5-20250514"
                                "google" -> "gemini-2.0-flash"
                                "openrouter" -> "anthropic/claude-sonnet-4"
                                "groq" -> "llama-3.3-70b-versatile"
                                "together" -> "meta-llama/Llama-3.3-70B-Instruct-Turbo"
                                "local", "local_inference" -> "llama3.2"
                                else -> "model-name"
                            },
                            color = SetupColors.TextSecondary
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = SetupColors.TextPrimary,
                        unfocusedTextColor = SetupColors.TextPrimary,
                        focusedBorderColor = SetupColors.Primary,
                        unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                        cursorColor = SetupColors.Primary
                    ),
                    singleLine = true
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Test Connection button
            // ONE ACTION, TWO DOORS (CIRISClient#28).
            //
            // `.testable()` only sets a testTag; it registers no handler, so the
            // test server had nothing to invoke and fell back to a blind mouse
            // click at fixed coordinates. That is luck about DPI and window
            // size: it worked on Linux and Windows and missed on macOS five
            // times running, and a miss produced no verdict, no log line, and a
            // screenshot identical to a working screen.
            //
            // Hoisted so the programmatic path and the human path run the same
            // code, rather than two things that have to be kept in agreement.
            val runConnectionTest: () -> Unit = {
                    if (!isTesting) {
                        isTesting = true
                        testResult = null
                        coroutineScope.launch(Dispatchers.Default) {
                            try {
                                // Provider is now stored as key directly (e.g., "openai", "local")
                                val providerId = state.llmProvider
                                // THE SAME CHECK LLM SETTINGS RUNS (#1062).
                                //
                                // This used to hand-roll the sequence — validate,
                                // then list, then decide — while the settings
                                // screen ran only half of it. Two screens asking
                                // the same question two different ways is how
                                // they drifted apart in the first place. Both now
                                // call checkLlmConfig and get identical verdicts.
                                val check = apiClient.checkLlmConfig(
                                    provider = providerId,
                                    apiKey = state.llmApiKey,
                                    baseUrl = state.llmBaseUrl.takeIf { it.isNotEmpty() },
                                    selectedModel = state.llmModel.takeIf { it.isNotEmpty() },
                                )
                                configCheck = check
                                val result = LlmValidationResult(
                                    valid = check.usable,
                                    message = check.keyMessage ?: "Connection verified",
                                    error = check.firstProblem,
                                )
                                val models = check.availableModels
                                val modelsAreLive = check.models == CheckState.OK

                                withContext(Dispatchers.Main) {
                                    testResult = result
                                    availableModels = models
                                    isTesting = false

                                    // Auto-select the best model if none is currently selected
                                    // Only auto-select from a list the provider
                                    // actually gave us. Picking a cached model on
                                    // the user's behalf is what shipped him a
                                    // config that could never work.
                                    if (modelsAreLive && models.isNotEmpty() && state.llmModel.isEmpty()) {
                                        // Prefer recommended, then compatible, then first available
                                        val bestModel = models.firstOrNull { it.cirisRecommended }
                                            ?: models.firstOrNull { it.cirisCompatible }
                                            ?: models.first()
                                        viewModel.setLlmModel(bestModel.id)
                                        PlatformLogger.i(TAG, "Auto-selected model: ${bestModel.id}")
                                    }
                                }
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    testResult = LlmValidationResult(
                                        valid = false,
                                        message = "Connection failed",
                                        error = e.message ?: "Unknown error"
                                    )
                                    isTesting = false
                                }
                            }
                        }
                    }
            }

            OutlinedButton(
                onClick = runConnectionTest,
                modifier = Modifier.fillMaxWidth()
                    .testableWithHandler("btn_test_connection") { runConnectionTest() },
                enabled = !isTesting && (isLocalProvider || isMobileLocalProvider || state.llmApiKey.isNotEmpty()),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = SetupColors.Primary
                )
            ) {
                if (isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = SetupColors.Primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(localizedString("mobile.setup_testing"))
                } else {
                    Text(localizedString("mobile.setup_test_connection"))
                }
            }

            // Show test result
            // THE SAME THREE INDICATORS LLM SETTINGS SHOWS (#1062).
            //
            // The single ✓/✗ below collapses three independent facts into one
            // verdict, and they do not fail together: a valid key with a model
            // the provider does not serve reads as "✓ connection verified" and
            // then fails every request. Break them out.
            configCheck?.let { c ->
                Spacer(modifier = Modifier.height(12.dp))
                if (c.key != CheckState.UNKNOWN) {
                    LlmCheckRow(state = c.key, message = c.keyMessage)
                }
                if (c.models != CheckState.UNKNOWN) {
                    LlmCheckRow(state = c.models, message = c.modelsMessage)
                }
                if (c.selectedModel != CheckState.UNKNOWN) {
                    LlmCheckRow(state = c.selectedModel, message = c.selectedModelMessage)
                }
            }

            // A VERDICT SURFACE THAT IS ALWAYS PRESENT AND ALWAYS CARRIES TEXT.
            //
            // The QA gate reads `txt_llm_*` and got `verdicts: {}` — no element
            // carried any text: not an error, not a "checking…", nothing. It
            // could not tell a failed probe from a probe that never ran, and
            // neither could the screenshot beside it (CIRISClient#28, ask 4).
            //
            // The block below renders only when testResult is non-null, so
            // before a run and DURING one there was nothing to read at all. An
            // empty element and an absent one are the same to automation, so
            // this one is unconditional and its text names the state.
            Text(
                text = when {
                    isTesting -> "testing"
                    testResult == null -> "not run"
                    testResult?.valid == true -> "ok"
                    else -> "failed"
                },
                fontSize = 1.sp,
                color = Color.Transparent,
                modifier = Modifier.testable(
                    "txt_llm_state",
                    when {
                        isTesting -> "testing"
                        testResult == null -> "not run"
                        testResult?.valid == true -> "ok"
                        else -> "failed"
                    },
                ),
            )

            testResult?.let { result ->
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (result.valid) SetupColors.SuccessLight else SetupColors.ErrorLight,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (result.valid) "✓" else "✗",
                            fontSize = 18.sp,
                            color = if (result.valid) SetupColors.SuccessDark else SetupColors.ErrorDark,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Column {
                            Text(
                                modifier = Modifier.testable("txt_llm_verdict", result.message),
                                text = result.message,
                                color = if (result.valid) SetupColors.SuccessDark else SetupColors.ErrorDark,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            result.error?.let { error ->
                                Text(
                                    text = error,
                                    color = SetupColors.ErrorText,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // What the agent will be able to DO — templates, optional features, and
        // the tools each one grants. Read from the agent's setup routes; nothing
        // here was reached before the setup review (CSD-082 §3).
        OptionalFeaturesSection(viewModel = viewModel, state = state, apiClient = apiClient)
    }
    VerticalScrollbar(
        scrollState = scrollState,
        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
    )
    }
}


// ========== Federation Identity Step (Create your federation ID) ==========
//
// MINTS the founder's hardware-rooted USER federation identity by DRIVING this
// device's local ciris-server: POST /v1/self/identity. The local node does ALL
// the crypto (keygen + sealing + genesis-object signing) in its substrate,
// custodied by a YubiKey / TPM·SE / software seed; the app holds NO keys and
// signs nothing — it only POSTs the mint and surfaces the public result (the
// CIRIS-V2-… fedcode + key_id + hardware tier).
@Composable
private fun FederationIdentitySection(
    viewModel: SetupViewModel,
    state: SetupFormState,
    modifier: Modifier = Modifier
) {
    val fed = state.federationIdentity
    val clipboardManager = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    // Probe the local node first: if it already holds an identity we don't offer
    // to mint a duplicate, we just report it. The app holds NO keys.
    LaunchedEffect(Unit) {
        viewModel.probeFederationIdentity()
    }

    // Reset the "Copied" pill shortly after a copy.
    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = localizedString("mobile.federation_create_title"),
            color = SetupColors.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Text(
            text = localizedString("mobile.federation_create_explainer"),
            color = SetupColors.TextSecondary,
            fontSize = 14.sp,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        // Plain-language explanation of the whole identity flow (middle-school
        // English): what a federation ID is, why the name must be unique, that
        // it's created once + can be restored elsewhere as the same you, and that
        // the app holds no keys.
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SetupColors.GrayLight,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                listOf(
                    "mobile.setup_fedid_explain_what",
                    "mobile.setup_fedid_explain_name",
                    "mobile.setup_fedid_explain_once",
                    "mobile.setup_fedid_explain_keys",
                ).forEachIndexed { index, key ->
                    Text(
                        text = "• ${localizedString(key)}",
                        color = SetupColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(top = if (index == 0) 0.dp else 8.dp)
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SetupColors.InfoLight,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Text(text = "🔑", fontSize = 20.sp, modifier = Modifier.padding(end = 8.dp))
                    Text(
                        text = localizedString("mobile.federation_create_card_title"),
                        color = SetupColors.InfoDark,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                when {
                    // Show the result ONLY after a real USER fed-ID was minted or
                    // associated THIS session. (Do NOT treat "node reachable + HW
                    // available" as "you already have a fed-ID" — that conflated the
                    // node's steward key with the user's identity and skipped the mint.)
                    fed.minted || fed.admitted -> {
                        Text(
                            text = if (fed.minted) {
                                localizedString("mobile.federation_create_minted")
                            } else {
                                localizedString("mobile.federation_create_exists")
                            },
                            color = SetupColors.InfoDark,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )

                        // The shareable fedcode — prominent, monospace, copyable.
                        fed.fedcode?.let { code ->
                            Text(
                                text = localizedString("mobile.federation_create_fedcode_label"),
                                color = SetupColors.InfoText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 8.dp)
                            ) {
                                Text(
                                    text = code,
                                    color = SetupColors.InfoDark,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                            Button(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(code))
                                    copied = true
                                },
                                modifier = Modifier.testableClickable("btn_federation_copy_fedcode") {
                                    clipboardManager.setText(AnnotatedString(code))
                                    copied = true
                                }
                            ) {
                                Text(
                                    if (copied) {
                                        localizedString("mobile.federation_create_copied")
                                    } else {
                                        localizedString("mobile.federation_create_copy")
                                    }
                                )
                            }
                        }

                        fed.identityKeyId?.let {
                            Text(
                                text = localizedString("mobile.federation_create_keyid", "key_id", it),
                                color = SetupColors.InfoText,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                        fed.hardwareLabel?.let {
                            Text(
                                text = localizedString("mobile.federation_create_hardware", "hardware", it),
                                color = SetupColors.InfoText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }

                    // Not minted yet → the mint UX: optional label + backend choice
                    // + the "Create my federation ID" button.
                    else -> {
                        Text(
                            text = localizedString("mobile.federation_create_prompt"),
                            color = SetupColors.InfoText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )

                        // REQUIRED federation-identity name. This names + keys the
                        // ONE canonical "you" (via the node's derive_key_id) — so it
                        // must be present and must not be a generic default. The
                        // field is invalid (and Next is blocked) until the user
                        // enters a real, unique name like `firstname-lastname-v1`.
                        val labelTrimmed = fed.label.trim()
                        val labelIsGeneric = labelTrimmed.lowercase() in
                            FederationIdentitySetupState.REJECTED_GENERIC_LABELS
                        val labelHasError = labelTrimmed.isEmpty() || labelIsGeneric
                        OutlinedTextField(
                            value = fed.label,
                            onValueChange = { viewModel.setFederationLabel(it) },
                            label = { Text(localizedString("mobile.setup_fedid_label")) },
                            placeholder = { Text(localizedString("mobile.setup_fedid_label_hint")) },
                            singleLine = true,
                            isError = labelHasError,
                            enabled = !fed.inProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testable("input_fedid_label", fed.label),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = SetupColors.TextPrimary,
                                unfocusedTextColor = SetupColors.TextPrimary,
                                focusedBorderColor = SetupColors.Primary,
                                unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                                cursorColor = SetupColors.Primary,
                                errorBorderColor = SetupColors.ErrorText
                            )
                        )
                        // Inline requirement / rejection hint under the field.
                        Text(
                            text = when {
                                labelTrimmed.isEmpty() ->
                                    localizedString("mobile.setup_fedid_label_required")
                                labelIsGeneric ->
                                    localizedString("mobile.setup_fedid_label_generic")
                                else -> localizedString("mobile.setup_fedid_label_ok")
                            },
                            color = if (labelHasError) SetupColors.ErrorText else SetupColors.SuccessText,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                        )

                        // OPTIONAL friendly per-device name (e.g. "Mac mini") —
                        // distinct from the fed-ID name above. Empty is allowed; it
                        // labels THIS device in the UI and is stored client-side
                        // (no server field on the wizard's mint/claim yet).
                        OutlinedTextField(
                            value = state.deviceName,
                            onValueChange = { viewModel.setDeviceName(it) },
                            label = {
                                Text(
                                    localizedString("mobile.setup_device_name_label")
                                        .ifEmpty { "Name this device (optional)" }
                                )
                            },
                            placeholder = {
                                Text(
                                    localizedString("mobile.setup_device_name_hint")
                                        .ifEmpty { "e.g. Mac mini" }
                                )
                            },
                            singleLine = true,
                            enabled = !fed.inProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testable("input_device_name"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = SetupColors.TextPrimary,
                                unfocusedTextColor = SetupColors.TextPrimary,
                                focusedBorderColor = SetupColors.Primary,
                                unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                                cursorColor = SetupColors.Primary,
                            )
                        )
                        Text(
                            text = localizedString("mobile.setup_device_name_helper")
                                .ifEmpty { "A friendly name for this device. You can leave this blank." },
                            color = SetupColors.TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                        )

                        // No custody choice: the only option is the SECURE one.
                        // `backend = null` lets the substrate auto-pick the most
                        // secure custody available (YubiKey → TPM/Secure-Enclave →
                        // software), so the user never has to choose. Keep it easy.
                        Text(
                            text = localizedString("mobile.federation_create_secure_note"),
                            color = SetupColors.InfoText,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )

                        // Secure with 2FA belongs to the FEDERATION IDENTITY (the
                        // hardware factor IS the fed-ID's custody), not the local
                        // login — so the toggle lives here.
                        SecureWith2FACard(state = state, viewModel = viewModel)
                        Spacer(modifier = Modifier.height(12.dp))

                        // Announce is NOT asked here. Screen 2 (Join the federation)
                        // asks it once, per device, from the substrate's own
                        // disclosure; asking it on screen 1 too was the same
                        // question twice with one answer (CSD-082 §1).
                        Button(
                            // Block minting until the name is valid: minting with a
                            // blank/generic name is exactly what produced the
                            // colliding `ciris-client-user` identity.
                            onClick = { viewModel.runFederationIdentitySetup() },
                            enabled = !fed.inProgress && !labelHasError,
                            modifier = Modifier.testableClickable("btn_federation_identity", enabled = !fed.inProgress && !labelHasError) {
                                if (!labelHasError) viewModel.runFederationIdentitySetup()
                            }
                        ) {
                            if (fed.inProgress) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                if (fed.inProgress) {
                                    localizedString("mobile.federation_create_minting")
                                } else {
                                    localizedString("mobile.federation_create_button")
                                }
                            )
                        }

                        // ASSOCIATE an EXISTING Fed ID instead of minting a new one
                        // (adopt prior crypto materials — same user, same auth). The
                        // choice is always offered; tapping reveals the key_id input.
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(
                            onClick = { viewModel.toggleAssociateExisting() },
                            enabled = !fed.inProgress,
                            modifier = Modifier.testableClickable("btn_federation_associate_existing", enabled = !fed.inProgress) {
                                viewModel.toggleAssociateExisting()
                            }
                        ) {
                            Text(localizedString("mobile.federation_create_associate"))
                        }
                        if (fed.associateExisting) {
                            OutlinedTextField(
                                value = fed.associateKeyId,
                                onValueChange = { viewModel.setAssociateKeyId(it) },
                                label = { Text(localizedString("mobile.federation_create_associate_hint")) },
                                singleLine = true,
                                enabled = !fed.inProgress,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                                    .testable("input_federation_associate_keyid")
                            )
                            Button(
                                onClick = { viewModel.associateExistingFederationId() },
                                enabled = !fed.inProgress && fed.associateKeyId.isNotBlank(),
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .testableClickable(
                                        "btn_federation_associate_submit",
                                        enabled = !fed.inProgress && fed.associateKeyId.isNotBlank(),
                                    ) {
                                        viewModel.associateExistingFederationId()
                                    }
                            ) {
                                Text(localizedString("mobile.federation_create_associate_button"))
                            }
                        }

                        // IMPORT an existing fed-ID from a USB / folder keyset — the
                        // "same person, new device" path. The node REPLACES this
                        // device's identity with the imported one and the self-claim
                        // re-owns the node under it (works at first-run). One device =
                        // one person; import replaces, it does not coexist.
                        Spacer(modifier = Modifier.height(6.dp))
                        var showImportPicker by remember { mutableStateOf(false) }
                        TextButton(
                            onClick = { showImportPicker = true },
                            enabled = !fed.inProgress,
                            modifier = Modifier.testableClickable("btn_federation_import_usb", enabled = !fed.inProgress) {
                                showImportPicker = true
                            }
                        ) {
                            Text(localizedString("mobile.federation_import_usb"))
                        }
                        DirectoryPickerDialog(
                            show = showImportPicker,
                            purpose = ai.ciris.mobile.shared.platform.DirectoryPickerPurpose.UsbCustody,
                            onDirectoryPicked = { dir ->
                                showImportPicker = false
                                // NODE VENDOR DRIFT #12 (restored after the 2.9.28
                                // re-vendor dropped it): LOOK first (CIRISServer#404).
                                // Importing on pick meant the operator learned whether
                                // the folder held their identity by watching the import
                                // succeed or fail — and this import REPLACES this
                                // device's identity.
                                if (dir.isNotBlank()) viewModel.inspectKeysetDir(dir)
                            },
                            onDismiss = { showImportPicker = false },
                        )

                        // ── The verdict on the picked folder (drift #12) ──────
                        val picked = fed.inspectDir
                        if (picked != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = picked,
                                    fontSize = 11.sp,
                                    color = SetupColors.TextSecondary,
                                    modifier = Modifier.testable("txt_keyset_inspect_dir"),
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                when {
                                    fed.inspecting ->
                                        Text(
                                            text = localizedString("mobile.keyset_inspect_checking"),
                                            fontSize = 12.sp,
                                            color = SetupColors.TextSecondary,
                                            modifier = Modifier.testable("txt_keyset_inspecting"),
                                        )
                                    // "Could not ask" is NOT "nothing there".
                                    // Saying the second when the first is true
                                    // tells the operator their good USB is bad.
                                    fed.inspectUnavailable ->
                                        Text(
                                            text =
                                                localizedString(
                                                    "mobile.keyset_inspect_unavailable"
                                                ),
                                            fontSize = 12.sp,
                                            color = SetupColors.ErrorText,
                                            modifier =
                                                Modifier.testable("txt_keyset_inspect_unavailable"),
                                        )
                                    else ->
                                        fed.inspection?.let { v ->
                                            Text(
                                                text = (if (v.importable) "\u2713  " else "\u2715  ") + v.detail,
                                                fontSize = 12.sp,
                                                color =
                                                    if (v.importable) SetupColors.SuccessText
                                                    else SetupColors.ErrorText,
                                                modifier =
                                                    Modifier.testable("txt_keyset_inspect_detail"),
                                            )
                                        }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row {
                                    // Enabled ONLY on a folder the importer
                                    // itself says it would accept — the button
                                    // and the outcome come from one answer, and
                                    // /click obeys the same one.
                                    val canImport = !fed.inProgress &&
                                        !fed.inspecting &&
                                        (fed.inspection?.importable == true ||
                                            fed.inspectUnavailable)
                                    TextButton(
                                        enabled = canImport,
                                        onClick = { viewModel.importPortableFromUsb(picked) },
                                        modifier =
                                            Modifier.testableClickable("btn_keyset_import_confirm", enabled = canImport) {
                                                viewModel.importPortableFromUsb(picked)
                                            },
                                    ) { Text(localizedString("mobile.keyset_import_confirm")) }
                                    TextButton(
                                        onClick = { viewModel.clearKeysetInspection() },
                                        modifier =
                                            Modifier.testableClickable("btn_keyset_import_cancel") {
                                                viewModel.clearKeysetInspection()
                                            },
                                    ) { Text(localizedString("mobile.keyset_import_cancel")) }
                                }
                            }
                        }
                    }
                }

                fed.error?.let { err ->
                    Text(
                        text = err,
                        color = SetupColors.ErrorText,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }

        Text(
            text = localizedString("mobile.setup_fedid_required_note"),
            color = SetupColors.TextSecondary,
            fontSize = 12.sp,
        )
    }
}

/**
 * **AGE_RANGE step — the foundational protective gate.** You have a federation
 * ID; now STATE YOUR AGE RANGE, then you're on the fabric. Safety is built in
 * FIRST, ahead of content.
 *
 * A clear age-range selector (Under 18 / 18+ — matching `age.rs::AgeBand`'s
 * `minor` / `adult`) with a child-safe explainer. On select, the local node
 * records the subject-signed self-declared assurance
 * (`POST /v1/safety/age-assurance`). The app does NO crypto. Declining/erroring
 * never traps the user — the protective default is `minor`.
 */
/**
 * "CIRIS can run with or without an AI assistant, which would you like?"
 *
 * ASKED FIRST, AND ASKED ONCE. This used to be a switch on the LLM screen,
 * which meant the only way to say "no AI" was to visit the screen that
 * configures one — and the wizard then walked you through choosing a provider
 * you had just said you did not want. Now the answer decides whether that
 * screen exists at all ([hasAiStep]).
 *
 * AGENT BUILDS ONLY. The caller gates on `hasAgent`: a node client has no brain
 * to switch on, so the question has no true answer there.
 *
 * NEITHER OPTION IS PRESELECTED AS A RECOMMENDATION. Running without an
 * assistant is a first-class way to use CIRIS — federation, consent and your own
 * data all work — and the copy says so rather than framing it as a downgrade.
 */
@Composable
private fun AiPreferenceSection(
    viewModel: SetupViewModel,
    state: SetupFormState,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = l10nOr(
                "setup.ai_preference_question",
                "CIRIS can run with or without an AI assistant. Which would you like?",
            ),
            color = SetupColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        val options = listOf(
            false to (
                l10nOr("setup.ai_preference_with", "With an AI assistant") to
                    l10nOr(
                        "setup.ai_preference_with_desc",
                        "You will choose a provider on the next screen. Free CIRIS models are " +
                            "included when you sign in with Google or Apple.",
                    )
                ),
            true to (
                l10nOr("setup.ai_preference_without", "Without an AI assistant") to
                    l10nOr(
                        "setup.ai_preference_without_desc",
                        "The node runs on its own — federation, consent and your own data all " +
                            "work. You can add a provider later from Settings.",
                    )
                ),
        )
        options.forEach { (without, copy) ->
            val selected = state.runWithoutAi == without
            val tag = if (without) "opt_run_without_ai" else "opt_run_with_ai"
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected) SetupColors.InfoLight else SetupColors.GrayLight,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .testableClickable(tag) { viewModel.setRunWithoutAi(without) },
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { viewModel.setRunWithoutAi(without) },
                    )
                    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            text = copy.first,
                            color = SetupColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = copy.second,
                            color = SetupColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgeRangeSection(
    viewModel: SetupViewModel,
    state: SetupFormState,
    modifier: Modifier = Modifier
) {
    val age = state.ageRange

    Column(modifier = modifier.fillMaxWidth()) {
        // COMPACT ON PURPOSE. This section is one of four required things on
        // screen 1, and it used a 20sp heading, a full paragraph, and two
        // full-width stacked cards — roughly a third of the viewport to ask a
        // two-option question. Heading matched to the other sections (16sp), and
        // the two bands sit SIDE BY SIDE: the labels are short, and a row costs
        // one line where a column costs two cards.
        Text(
            text = localizedString("mobile.age_range_title"),
            color = SetupColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Text(
            text = localizedString("mobile.age_range_explainer"),
            color = SetupColors.TextSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.padding(bottom = 10.dp)
        )

        // The two protective bands. The server models exactly two: minor / adult
        // (age.rs::AgeBand). "Under 18" maps to `minor`; "18 or older" to `adult`.
        val options = listOf(
            AgeBand.MINOR to ("minor" to localizedString("mobile.age_range_minor")),
            AgeBand.ADULT to ("adult" to localizedString("mobile.age_range_adult")),
        )
        // THE TWO BANDS SHARE ONE ROW, AND NOTHING ELSE MAY JOIN THEM.
        //
        // "Prefer not to say" used to sit inside this Row carrying
        // `fillMaxWidth()`. Row measures its UNWEIGHTED children first against
        // the full width, so that one child took all of it and the weighted
        // bands were measured with what was left: ZERO. Both age options
        // rendered at zero width -- invisible to a person, and reported by
        // /tree as composed-but-off-screen once 0.5.206 started telling the
        // truth about visibility (CIRISClient#42). The decline option is a
        // full-width row of its own, BELOW this one.
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            options.forEach { (band, meta) ->
                val (token, label) = meta
                val selected = age.selectedBandToken == token
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) SetupColors.Primary.copy(alpha = 0.18f) else SetupColors.InfoLight,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = if (token == "minor") 8.dp else 0.dp)
                        .testableClickable("age_band_$token") {
                            if (!age.inProgress) viewModel.setAgeRange(band)
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { if (!age.inProgress) viewModel.setAgeRange(band) },
                            enabled = !age.inProgress,
                        )
                        Text(
                            text = label,
                            color = SetupColors.InfoDark,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // PREFER NOT TO SAY — a real, selectable answer.
        //
        // The subject has the right not to state an age, and the question is
        // required, so declining has to be something they can actually choose.
        // It is NOT a band: nothing is recorded, because writing
        // `age_self_declared:band:minor:v1` for someone who never said it would put
        // a statement they did not make into their own assurance record.
        //
        // The consequence is stated on the option itself rather than discovered
        // afterwards: declining is treated as under-18, stewardship included.
        // A protection the subject only finds out about after choosing is not
        // an informed choice.
        val declineSelected = age.declined
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (declineSelected) SetupColors.Primary.copy(alpha = 0.18f) else SetupColors.InfoLight,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .testableClickable("age_band_declined") {
                    if (!age.inProgress) viewModel.declineAgeRange()
                }
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                RadioButton(
                    selected = declineSelected,
                    onClick = { if (!age.inProgress) viewModel.declineAgeRange() },
                    enabled = !age.inProgress,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = localizedString("mobile.age_range_decline"),
                        color = SetupColors.InfoDark,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = localizedString("mobile.age_range_decline_note"),
                        color = SetupColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
            }
        }

        // UNDER-18 STEWARDSHIP (CC 0.5.1 §2580). A founder treated as under-18
        // cannot self-claim ownership; a kind, plain-English panel explains that an
        // adult must accept responsibility (stewardship), and lets them generate a
        // stewardship request to hand over.
        //
        // Keys on isMinorBand(), NOT on the token: a subject who declined to state
        // an age is treated as a child, and that treatment has to include this or
        // declining would quietly buy adult privileges.
        if (state.isMinorBand()) {
            MinorStewardshipCard(viewModel, state)
        }

        // Child-safe explainer card — honest framing kept TRUE (matches the
        // age.rs honesty discipline: protective default; self-declared; the
        // subject controls their own band; misdeclaration is never punitive).
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SetupColors.InfoLight,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    Text(text = "🛡️", fontSize = 20.sp, modifier = Modifier.padding(end = 8.dp))
                    Text(
                        text = localizedString("mobile.age_range_card_title"),
                        color = SetupColors.InfoDark,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = localizedString("mobile.age_range_card_body"),
                    color = SetupColors.InfoText,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )

                when {
                    age.inProgress -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = SetupColors.Primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = localizedString("mobile.age_range_saving"),
                                color = SetupColors.InfoText,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    age.recorded -> {
                        Text(
                            text = localizedString("mobile.age_range_saved"),
                            color = SetupColors.InfoDark,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }

                age.error?.let { err ->
                    Text(
                        text = err,
                        color = SetupColors.ErrorText,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }
        }

        Text(
            text = localizedString("mobile.age_range_footnote"),
            color = SetupColors.TextSecondary,
            fontSize = 12.sp,
        )
    }
}

/**
 * UNDER-18 STEWARDSHIP panel (CIRIS Constitution 0.5.1 §2580 — minor-stewardship
 * rule). Shown inside [AgeRangeStep] when the founder selects the `minor` band.
 *
 * A minor MUST NOT self-claim ownership; instead an over-18 adult must accept
 * responsibility (stewardship) by signing a live `delegates_to(adult → minor)`.
 * This panel (a) explains that kindly and plainly, (b) lets the minor generate a
 * stewardship request — a code/URL + PIN they hand to their adult — and (c) makes
 * the fail-secure posture explicit: the account cannot operate until a live adult
 * steward accepts, and pauses again if the steward is ever removed.
 */
@Composable
private fun MinorStewardshipCard(
    viewModel: SetupViewModel,
    state: SetupFormState,
) {
    val steward = state.minorStewardship

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SetupColors.WarningLight,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .testable("minor_stewardship_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Text(text = "🧡", fontSize = 20.sp, modifier = Modifier.padding(end = 8.dp))
                Text(
                    text = localizedString("mobile.setup_minor_title"),
                    color = SetupColors.WarningDark,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Kind, plain-English explanation of WHY and WHAT stewardship is.
            Text(
                text = localizedString("mobile.setup_minor_explainer"),
                color = SetupColors.WarningText,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            // Fail-secure note — the account cannot operate until an adult accepts.
            Text(
                text = localizedString("mobile.setup_minor_failsecure"),
                color = SetupColors.WarningText,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 14.dp)
            )

            when {
                // A request was generated — show the hand-off code/URL + PIN.
                steward.requested -> {
                    Text(
                        text = localizedString("mobile.setup_minor_handoff_title"),
                        color = SetupColors.WarningDark,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    Text(
                        text = localizedString("mobile.setup_minor_handoff_body"),
                        color = SetupColors.WarningText,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    // The PIN the adult enters to accept stewardship.
                    steward.requestPin?.let { pin ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SetupColors.InfoLight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = localizedString("mobile.setup_minor_pin_label"),
                                    color = SetupColors.TextSecondary,
                                    fontSize = 11.sp,
                                )
                                Text(
                                    text = pin,
                                    color = SetupColors.InfoDark,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .testable("minor_steward_pin", pin)
                                )
                            }
                        }
                    }
                    // The claim URL the adult opens on their own device to accept.
                    steward.requestUrl?.let { url ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SetupColors.InfoLight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = localizedString("mobile.setup_minor_url_label"),
                                    color = SetupColors.TextSecondary,
                                    fontSize = 11.sp,
                                )
                                Text(
                                    text = url,
                                    color = SetupColors.InfoDark,
                                    fontSize = 13.sp,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .testable("minor_steward_url", url)
                                )
                            }
                        }
                    }
                    Text(
                        text = localizedString("mobile.setup_minor_pending"),
                        color = SetupColors.WarningDark,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                // This node cannot take a steward request yet: said plainly, nothing was sent,
                // and the account stays paused until one can be asked for.
                steward.notAvailableHere -> {
                    val line = localizedString("mobile.setup_minor_steward_unavailable")
                    Text(
                        text = line,
                        color = SetupColors.WarningDark,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.testable("txt_setup_minor_steward_unavailable", line)
                    )
                }

                // In flight.
                steward.inProgress -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = SetupColors.Primary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = localizedString("mobile.setup_minor_requesting"),
                            color = SetupColors.WarningText,
                            fontSize = 12.sp,
                        )
                    }
                }

                // Initial state — offer the "ask an adult" button (or "Try again" when
                // the edition could not be read and nothing was sent).
                else -> {
                    if (steward.editionUnread) {
                        val line = localizedString("mobile.setup_minor_edition_unread")
                        Text(
                            text = line,
                            color = SetupColors.WarningDark,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(bottom = 10.dp).testable("txt_setup_minor_edition_unread", line)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SetupColors.Primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testableClickable("btn_request_steward") {
                                viewModel.requestMinorSteward()
                            }
                    ) {
                        Text(
                            text = localizedString(if (steward.editionUnread) "mobile.add_device_retry" else "mobile.setup_minor_request_btn"),
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp)
                        )
                    }
                }
            }

            steward.error?.let { err ->
                Text(
                    text = err,
                    color = SetupColors.ErrorText,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }
    }
}


// ========== Account & Confirmation Step ==========
@Composable
private fun AccountSection(
    viewModel: SetupViewModel,
    state: SetupFormState,
    modifier: Modifier = Modifier
) {
    // No "Confirm Setup — review your configuration and complete setup" title:
    // this is screen 1 of 3 and nothing has been configured yet.
    Column(modifier = modifier.fillMaxWidth()) {

        // Google Connected card (for Google users)
        if (state.isGoogleAuth) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SetupColors.SuccessLight,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = getOAuthProviderName() + " " + localizedString("mobile.setup_account_title"),
                        color = SetupColors.SuccessDark,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    Text(
                        text = state.googleEmail ?: "",
                        color = SetupColors.SuccessText,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    Text(
                        text = localizedString("mobile.setup_oauth_desc").replace("{provider}", getOAuthProviderName()),
                        color = SetupColors.SuccessText,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        // Account creation (for non-Google users only)
        if (!state.isGoogleAuth) {
            Text(
                text = localizedString("mobile.setup_account_title"),
                color = SetupColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            Text(
                text = localizedString("mobile.setup_account_desc"),
                color = SetupColors.TextSecondary,
                fontSize = 14.sp,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            OutlinedTextField(
                value = state.username,
                onValueChange = { viewModel.setUsername(it) },
                // The value is exposed so a harness can read back what landed (CIRISClient#240).
                modifier = Modifier.fillMaxWidth().testable("input_username", state.username),
                label = { Text(localizedString("mobile.login_username"), color = SetupColors.TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = SetupColors.TextPrimary,
                    unfocusedTextColor = SetupColors.TextPrimary,
                    focusedBorderColor = SetupColors.Primary,
                    unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                    focusedLabelColor = SetupColors.Primary,
                    unfocusedLabelColor = SetupColors.TextSecondary,
                    cursorColor = SetupColors.Primary
                ),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(12.dp))

            var showPassword by remember { mutableStateOf(false) }

            OutlinedTextField(
                value = state.userPassword,
                onValueChange = { viewModel.setUserPassword(it) },
                modifier = Modifier.fillMaxWidth().testable("input_password"),
                label = { Text(localizedString("mobile.login_password_label"), color = SetupColors.TextSecondary) },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(
                        onClick = { showPassword = !showPassword },
                        modifier = Modifier.testableClickable("btn_toggle_password") { showPassword = !showPassword }
                    ) {
                        Text(if (showPassword) "Hide" else "Show", color = SetupColors.Primary)
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = SetupColors.TextPrimary,
                    unfocusedTextColor = SetupColors.TextPrimary,
                    focusedBorderColor = SetupColors.Primary,
                    unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                    focusedLabelColor = SetupColors.Primary,
                    unfocusedLabelColor = SetupColors.TextSecondary,
                    cursorColor = SetupColors.Primary
                ),
                singleLine = true
            )

            if (state.userPassword.isNotEmpty() && state.userPassword.length < 8) {
                Text(
                    text = localizedString("mobile.setup_password_hint"),
                    color = SetupColors.ErrorText,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.userPasswordConfirm,
                onValueChange = { viewModel.setUserPasswordConfirm(it) },
                modifier = Modifier.fillMaxWidth().testable("input_password_confirm"),
                label = { Text(localizedString("mobile.setup_password_confirm_label"), color = SetupColors.TextSecondary) },
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = SetupColors.TextPrimary,
                    unfocusedTextColor = SetupColors.TextPrimary,
                    focusedBorderColor = SetupColors.Primary,
                    unfocusedBorderColor = SetupColors.TextSecondary.copy(alpha = 0.5f),
                    focusedLabelColor = SetupColors.Primary,
                    unfocusedLabelColor = SetupColors.TextSecondary,
                    cursorColor = SetupColors.Primary
                ),
                singleLine = true
            )

            if (state.userPasswordConfirm.isNotEmpty() && state.userPassword != state.userPasswordConfirm) {
                Text(
                    text = localizedString("mobile.setup_password_mismatch_hint"),
                    color = SetupColors.ErrorText,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }
        }
    }
}

/**
 * The "Secure with 2FA" affordance — rendered on the FEDERATION-IDENTITY step
 * (the 2nd factor belongs to the federation identity, not the local login). The
 * factor is provided NATIVELY by CIRISVerify (the device's hardware authenticator:
 * YubiKey → TPM / Secure-Enclave) and enrolled as the `hardware_attestation` on
 * the self-login occurrence when the fed-ID is minted.
 */
@Composable
private fun SecureWith2FACard(
    state: SetupFormState,
    viewModel: SetupViewModel,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SetupColors.GrayLight,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = localizedString("mobile.setup_2fa_title"),
                    color = SetupColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = localizedString("mobile.setup_2fa_desc"),
                    color = SetupColors.TextSecondary,
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = state.secureWith2FA,
                onCheckedChange = { viewModel.setSecureWith2FA(it) },
                modifier = Modifier.testableClickable("toggle_secure_2fa") {
                    viewModel.setSecureWith2FA(!state.secureWith2FA)
                }
            )
        }
    }
}





// ========== Complete Step ==========
@Composable
private fun CompleteStep(
    onSetupComplete: () -> Unit,
    ownershipClaim: ai.ciris.mobile.shared.viewmodels.NodeOwnershipClaimState =
        ai.ciris.mobile.shared.viewmodels.NodeOwnershipClaimState(),
    /**
     * NODE VENDOR DRIFT #14 (restored after the 2.9.28 re-vendor dropped it):
     * retry the self-claim — offered only for a RECOVERABLE failure.
     */
    onRetryClaim: (() -> Unit)? = null,
    /** Complete setup with the node unclaimed — an explicit choice, never a silent default (#68). */
    onFinishUnclaimed: (() -> Unit)? = null,
    /** The agent build: COMPLETE also waits for POST /v1/setup/complete to answer (CSD-082). */
    needsSetupComplete: Boolean = false,
    /** An agent runs on this install (CIRISClient#366 c): a node-only or run-without-AI setup names no agent. */
    agentRuns: Boolean = false,
    /** Ask the agent to complete setup again. Offered only when that step failed or ran out of asks. */
    onRetryComplete: (() -> Unit)? = null,
    /**
     * The node already has an owner (CIRISClient#184 item 3): leave the wizard
     * for the owner's sign-in. A legacy-owned node is then re-rooted on a
     * fed-ID by the Add Federation ID catch-up (`POST /v1/self/identity` →
     * `POST /v1/self/upgrade-owner`), which login auto-presents.
     */
    onOwnerSignIn: (() -> Unit)? = null,
    /** Where the steward request stands, for the line shown over a claim that was not made on purpose. */
    minorStewardship: ai.ciris.mobile.shared.viewmodels.MinorStewardshipState =
        ai.ciris.mobile.shared.viewmodels.MinorStewardshipState(),
    /** The add-device path's state, or null on the new-ID path. */
    addDevice: ai.ciris.mobile.shared.viewmodels.AddDeviceSetupState? = null,
    isSubmitting: Boolean = false,
    /** Add-device path: apply the approval and collect the session again (after "not approved yet"). */
    onRetryAddDevice: () -> Unit = {},
    /** Add-device path: a new request after a denial, an expiry or a failure. */
    onNewAddDeviceRequest: () -> Unit = {},
    onAskCancelAddDevice: () -> Unit = {},
    onConfirmCancelAddDevice: () -> Unit = {},
    onDismissCancelAddDevice: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Hold here until the LOCAL-node ownership self-claim settles (success or
    // error), then auto-complete. Bounded so a hung claim never traps the user.
    // NOT while the add-device path waits for the other device: nothing is
    // claimed yet, and leaving would strand an unowned node.
    // And on the add-device path only once the claim APPLIED: a recoverable
    // `apply_failed` stays here for Retry (Codex, PR #189).
    // NOT on an owned node either (CIRISClient#184 item 3): completing would run
    // a first-run finish against a node that has an owner. The sign-in button
    // below is the way on.
    // HOLDS on a refused or failed claim, on a follow-up step that ended badly (its
    // line is drawn below and the person presses Continue) and, on the agent build,
    // until POST /v1/setup/complete answered. Keyed on the whole claim state so any
    // of those changing re-decides.
    LaunchedEffect(ownershipClaim, needsSetupComplete) {
        if (ai.ciris.mobile.shared.viewmodels.shouldAutoFinishSetup(
                ownershipClaim,
                addDevicePath = addDevice != null,
                needsSetupComplete = needsSetupComplete,
            ) &&
            !(ownershipClaim.ownerSignIn && onOwnerSignIn != null)
        ) {
            kotlinx.coroutines.delay(2000)
            onSetupComplete()
        }
    }
    // Add-device path: the approval arrived while COMPLETE waited. Finish by
    // itself: apply, collect the session, then the agent's setup-complete.
    LaunchedEffect(ownershipClaim.awaitingApproval, addDevice?.phase) {
        if (ownershipClaim.awaitingApproval &&
            // 0.6 has no held approval to apply: its `seated` is already APPLIED, and the
            // finish collects the session without calling `complete`.
            (addDevice?.phase == ai.ciris.mobile.shared.viewmodels.AddDevicePhase.APPROVED ||
                addDevice?.phase == ai.ciris.mobile.shared.viewmodels.AddDevicePhase.APPLIED)
        ) {
            onRetryAddDevice()
        }
    }
    if (ownershipClaim.awaitingApproval && addDevice != null) {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            AddDeviceWaiting(
                state = addDevice,
                onRetry = onRetryAddDevice,
                onNewRequest = onNewAddDeviceRequest,
                retryEnabled = !isSubmitting,
                onAskCancel = onAskCancelAddDevice,
                onConfirmCancel = onConfirmCancelAddDevice,
                onDismissCancel = onDismissCancelAddDevice,
            )
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // "Setup complete" is said only when nothing the person needs to act on is
        // pending: not over a refused claim, not over an agent that has not
        // finished or was stopped.
        val held = (ownershipClaim.error != null && !ownershipClaim.claimed) ||
            ownershipClaim.ownerSignIn ||
            ownershipClaim.skipped ||
            (needsSetupComplete &&
                ownershipClaim.setupComplete.phase != ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.DONE &&
                ownershipClaim.setupComplete.phase != ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.NOT_ASKED)
        if (!held) {
            Text(
                text = "✓",
                color = SetupColors.SuccessDark,
                fontSize = 64.sp
            )

            Spacer(modifier = Modifier.height(24.dp))
        }

        Text(
            text = localizedString(if (held) "mobile.setup_complete_held_title" else "mobile.setup_complete_title"),
            color = SetupColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        if (!held) {
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = localizedString(if (agentRuns) "mobile.setup_complete_desc" else "mobile.setup_complete_desc_no_agent"),
                color = SetupColors.TextSecondary,
                fontSize = 16.sp,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // LOCAL-node ownership self-claim status. Success → this node is now
        // OWNED by the just-created user. Failure → honest reason (e.g. the
        // node's claim_pin file never appeared); the node can still be claimed
        // later from the Network surface.
        when {
            ownershipClaim.inProgress -> {
                Text(
                    text = "Claiming ownership of this node…",
                    color = SetupColors.TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testable("setup_ownership_claiming"),
                )
            }
            ownershipClaim.claimed -> {
                Text(
                    text = "You now own this node (${ownershipClaim.role ?: "owner"}).",
                    color = SetupColors.SuccessDark,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testable("setup_ownership_claimed"),
                )
            }
            ownershipClaim.ownerSignIn && onOwnerSignIn != null -> {
                // A NAMED STATE, not a failure (CIRISClient#184 item 3): the
                // node has an owner, so there is no PIN to read and nothing
                // to retry. Rendered by its id, never from the wire.
                val bodyKey = ai.ciris.mobile.shared.models.OwnedNodeClaim.messageKey(ownershipClaim.errorId)
                Text(
                    text = localizedString("mobile.setup_claim_owned_title"),
                    color = SetupColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = bodyKey?.let { localizedString(it) } ?: (ownershipClaim.error ?: ""),
                    color = SetupColors.TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testable("setup_ownership_owned", text = ownershipClaim.errorId),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onOwnerSignIn,
                    modifier = Modifier.testableClickable("btn_setup_owner_sign_in") { onOwnerSignIn() },
                    colors = ButtonDefaults.buttonColors(containerColor = SetupColors.Primary),
                ) {
                    Text(localizedString("mobile.setup_owner_sign_in"))
                }
            }
            ownershipClaim.skipped -> {
                // The claim was NOT made, on purpose (a declined or under-18 answer):
                // said, never a check mark over it (CSD-082/083 review N1).
                // Each line says only what is true: a request was made, this node cannot take
                // one yet, or none was made.
                val (tag, key) = when {
                    minorStewardship.requested -> "state_setup_minor_pending" to "mobile.setup_minor_pending"
                    minorStewardship.notAvailableHere -> "txt_setup_minor_steward_unavailable" to "mobile.setup_minor_steward_unavailable"
                    else -> "txt_setup_minor_not_asked" to "mobile.setup_minor_not_asked"
                }
                Text(
                    text = localizedString(key),
                    color = SetupColors.TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testable(tag),
                )
            }
            ownershipClaim.error != null -> {
                // NODE VENDOR DRIFT #14 (restored after the 2.9.28 re-vendor
                // dropped it): a refused claim is UNRECOVERABLE by retrying — the
                // node said no, and pressing on repeats the same request. It used
                // to render as 13sp secondary text under a still-spinning progress
                // ring — the same weight as a hint — so a failed setup looked like
                // a slow one (CIRISServer#401).
                ai.ciris.mobile.shared.ui.components.FailurePanel(
                    title = "This node could not be claimed",
                    // A client-named outcome renders by its id (too old, or an
                    // owned node with no sign-in host). Otherwise by the node's
                    // id when it named one (`add_device.apply_failed`), with its
                    // English beneath; the English alone otherwise.
                    detail = ai.ciris.mobile.shared.models.OwnedNodeClaim.messageKey(ownershipClaim.errorId)
                        ?.let { localizedString(it) }
                        ?: ownershipClaim.errorReasonId
                            ?.let { id -> localizedString(id).takeIf { it != id && it.isNotBlank() } }
                            ?.let { localized -> listOfNotNull(localized, ownershipClaim.error).joinToString("\n") }
                        ?: ownershipClaim.error ?: "",
                    // The kind comes from where the failure HAPPENED, not from
                    // grepping its message here.
                    kind =
                        if (ownershipClaim.errorRecoverable) {
                            ai.ciris.mobile.shared.ui.components.FailureKind.Recoverable
                        } else {
                            ai.ciris.mobile.shared.ui.components.FailureKind.Unrecoverable
                        },
                    context = "first-run claim",
                    onRetry = if (!ownershipClaim.errorRecoverable) {
                        null
                    } else if (addDevice != null) {
                        onRetryAddDevice
                    } else {
                        onRetryClaim
                    },
                    modifier = Modifier.testable("setup_ownership_error", text = ownershipClaim.errorReasonId ?: ownershipClaim.error),
                )
                if (onFinishUnclaimed != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    TextButton(
                        onClick = onFinishUnclaimed,
                        modifier = Modifier.testableClickable("btn_setup_finish_unclaimed") { onFinishUnclaimed() },
                    ) {
                        Text(localizedString("mobile.setup_finish_unclaimed"))
                    }
                }
            }
        }

        // One line per follow-up step that did not end well, with the node's reason
        // id when it gave one. Said of the step only: "You now own this node" above
        // is about the claim.
        if (!ownershipClaim.inProgress) {
            if (!ownershipClaim.ownerSignIn) SetupStepNote("mint", ownershipClaim.mint, "txt_setup_note_mint")
            if (ownershipClaim.mint.kind == ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.DONE &&
                ownershipClaim.mint.reasonId == ai.ciris.mobile.shared.viewmodels.SetupViewModel.ALIAS_HELD
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = ownershipClaim.mintHeldKeyId
                        ?.let { localizedString("mobile.setup_step_mint_held").replace("{key}", ai.ciris.mobile.shared.ceg.keyLabel(it)) }
                        ?: localizedString("mobile.setup_step_mint_held_no_id").replace("{alias}", ownershipClaim.mintHeldAlias.orEmpty()),
                    color = SetupColors.TextPrimary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testable("txt_setup_note_mint_held", text = "held"),
                )
            }
            SetupStepNote("age", ownershipClaim.age, "txt_setup_note_age", agedBand = ownershipClaim.ageRecordedBand)
            SetupStepNote("announce", ownershipClaim.announce, "txt_setup_note_announce")
            SetupStepNote("trace", ownershipClaim.trace, "txt_setup_note_trace")
            SetupStepNote("capture", ownershipClaim.capture, "txt_setup_note_capture")
            SetupStepNote("anchor", ownershipClaim.anchor, "txt_setup_note_anchor", ownershipClaim.anchorTemplate)
            // The full digest the approval sent, one tap from the short form on the line above.
            ai.ciris.mobile.shared.ui.components.AnchorDigestReveal(ownershipClaim.anchorDigest, "txt_setup_anchor_digest_full")
            SetupStepNote("analysis", ownershipClaim.analysis, "txt_setup_note_analysis")
        }

        // The agent's own completion, apart from the claim.
        val acts = ai.ciris.mobile.shared.viewmodels.completeActions(ownershipClaim, needsSetupComplete)
        if (needsSetupComplete && !ownershipClaim.inProgress &&
            ownershipClaim.setupComplete.phase != ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.NOT_ASKED
        ) {
            SetupCompleteLine(
                ownershipClaim.setupComplete,
                onCheckAgain = if ("check_again" in acts) onRetryComplete else null,
                onRetryClaim = if ("retry_claim" in acts) onRetryClaim else null,
                retryEnabled = !isSubmitting,
            )
        }

        // Leaving is the person's whenever a line above needs reading or no step
        // is left to take: the terminal states (no retry), a stop, a hold, a wait
        // that ran out. `completeActions` is the one place that decides, and a
        // test asserts no such state is without it.
        if ("continue" in acts) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onSetupComplete,
                modifier = Modifier.testableClickable("btn_setup_continue") { onSetupComplete() },
                colors = ButtonDefaults.buttonColors(containerColor = SetupColors.Primary),
            ) {
                Text(localizedString("mobile.setup_continue_app"))
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // NODE VENDOR DRIFT #14: the spinner belongs to work still in flight.
        // Leaving it turning under a failure is what made a dead setup read as a
        // slow one. Only while a step is in flight (CSD-083 gap spinner-under-success).
        if (ownershipClaim.inProgress ||
            ownershipClaim.setupComplete.phase == ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.ASKING ||
            ownershipClaim.setupComplete.phase == ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.WAITING_FOR_OWNER_STANDING
        ) {
            CircularProgressIndicator(color = SetupColors.Primary)
        }
    }
}

/** The client's own reason ids, worded; every other id is drawn as the node sent it. */
private fun clientReasonKey(reasonId: String?): String? = when (reasonId) {
    ai.ciris.mobile.shared.viewmodels.SetupViewModel.NO_OWNER_SESSION -> "mobile.setup_step_reason_no_session"
    ai.ciris.mobile.shared.viewmodels.SetupViewModel.STEP_TIMED_OUT -> "mobile.setup_step_reason_timed_out"
    else -> null
}

/**
 * One follow-up step's line on COMPLETE: what was not done, then why. A refusal shows
 * the node's reason id (and its English when `en.json` has the id); a node that does
 * not take the write yet says so; nothing is drawn for a step that was done or never
 * asked.
 */
@Composable
private fun SetupStepNote(
    step: String,
    outcome: ai.ciris.mobile.shared.viewmodels.StepOutcome,
    tag: String,
    /** The template the anchor line names, when it is known. */
    template: String? = null,
    /** The band our own 200 recorded, for the age line. */
    agedBand: String? = null,
) {
    if (step == "anchor" && template != null && outcome.kind != ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.DONE) {
        // The approval was sent for this template: drawn before its outcome.
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = localizedString("mobile.setup_step_anchor_approving").replace("{template}", template),
            color = SetupColors.TextPrimary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.testable("txt_setup_note_anchor_approving", text = "approving"),
        )
    }
    if (step == "age" && outcome.kind == ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.DONE) {
        // Drawn from our own POST's 200, never from a read of the age.
        val key = if (agedBand == "adult") "mobile.setup_step_age_done_adult" else "mobile.setup_step_age_done_minor"
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = localizedString(key),
            color = SetupColors.TextPrimary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.testable(tag, text = "done"),
        )
        return
    }
    if ((step == "capture" || step == "anchor" || step == "analysis") && outcome.kind == ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.DONE) {
        // The node answered 200: the only way this wizard says sharing is on, or the identity is anchored.
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (step == "anchor") {
                if (template != null) localizedString("mobile.setup_step_anchor_done").replace("{template}", template)
                else localizedString("mobile.setup_step_anchor_done_plain")
            } else if (step == "analysis" && outcome.reasonId == ai.ciris.mobile.shared.viewmodels.ANALYSIS_NOT_ASKED) {
                localizedString("mobile.setup_step_analysis_not_asked")
            } else {
                localizedString("mobile.setup_step_${step}_done")
            },
            color = SetupColors.TextPrimary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.testable(tag, text = "done"),
        )
        return
    }
    if (!outcome.needsNote) return
    val kind = when {
        step == "analysis" && outcome.reasonId == ai.ciris.mobile.shared.viewmodels.ANALYSIS_NOT_GRANTED -> "not_granted"
        step == "analysis" && outcome.reasonId == ai.ciris.mobile.shared.viewmodels.ANALYSIS_EDITION_UNKNOWN -> "edition_unknown"
        step == "age" && outcome.reasonId == ai.ciris.mobile.shared.viewmodels.SetupViewModel.AGE_AWAITS_PERSIST -> "awaits_persist"
        outcome.kind == ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.REFUSED -> "refused"
        outcome.kind == ai.ciris.mobile.shared.viewmodels.StepOutcomeKind.NOT_SERVED -> "not_served"
        step == "anchor" && outcome.reasonId == ai.ciris.mobile.shared.viewmodels.ANCHOR_STILL_PENDING -> "still_pending"
        // Nothing was sent (no owner session): said as such, not as "no answer".
        outcome.reasonId == ai.ciris.mobile.shared.viewmodels.SetupViewModel.NO_OWNER_SESSION && step != "mint" -> "not_sent"
        else -> "failed"
    }
    val key = "mobile.setup_step_${step}_$kind"
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = localizedString(key),
        color = SetupColors.TextPrimary,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.testable(tag, text = outcome.reasonId ?: kind),
    )
    // The client's own markers for the analysis step are worded by the line above, not shown as ids.
    val id = outcome.reasonId?.takeUnless {
        it == ai.ciris.mobile.shared.viewmodels.ANALYSIS_NOT_GRANTED || it == ai.ciris.mobile.shared.viewmodels.ANALYSIS_EDITION_UNKNOWN
    }
    if (id != null) {
        val worded = clientReasonKey(id)?.let { localizedString(it) }
            ?: ai.ciris.mobile.shared.approvals.ClaimAnchor.reasonKey(id)?.let { localizedString(it) }
            ?: localizedString(id).takeIf { it != id && it.isNotBlank() }
        Text(
            text = listOfNotNull(worded, id.takeIf { clientReasonKey(it) == null }).joinToString(" "),
            color = SetupColors.TextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The agent's completion on COMPLETE: asking, waiting (asks again by itself), the
 * wait run out ("Check again"), held for good with the reason, the owner's stop or
 * another hold, a declined or under-18 setup the agent refuses, the node having no
 * owner (claim again), or failed. The ways out come from `completeActions`; the
 * only press that re-sends anything is "Check again", after a wait ran out.
 */
@Composable
private fun SetupCompleteLine(
    outcome: ai.ciris.mobile.shared.viewmodels.SetupCompleteOutcome,
    onCheckAgain: (() -> Unit)?,
    onRetryClaim: (() -> Unit)?,
    retryEnabled: Boolean,
) {
    val phase = outcome.phase
    val (tag, key) = when (phase) {
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.ASKING -> "state_setup_completing" to "mobile.setup_complete_asking"
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.WAITING_FOR_OWNER_STANDING -> "state_setup_complete_waiting" to "mobile.setup_complete_waiting"
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.WAITING_STOPPED -> "state_setup_complete_waiting_stopped" to "mobile.setup_complete_waiting_stopped"
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.UNAVAILABLE ->
            "state_setup_complete_terminal" to if (outcome.reasonId == ai.ciris.mobile.shared.viewmodels.SetupViewModel.NO_NODE) {
                "mobile.setup_complete_no_node"
            } else {
                "mobile.setup_complete_node_too_old"
            }
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.NODE_UNCLAIMED -> "state_setup_complete_needs_owner" to "mobile.setup_complete_needs_owner"
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.NEEDS_STEWARD -> "state_setup_complete_needs_steward" to "mobile.setup_complete_needs_steward"
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.STOPPED_BY_OWNER -> "state_setup_complete_stopped" to "mobile.setup_complete_stopped"
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.HELD -> "state_setup_complete_held" to "mobile.setup_complete_held"
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.FAILED -> "state_setup_complete_failed" to "mobile.setup_complete_failed"
        ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.NOT_KNOWN -> "state_setup_complete_not_known" to "mobile.setup_complete_not_known"
        else -> return
    }
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = localizedString(key),
        color = SetupColors.TextPrimary,
        fontSize = 14.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.testable(tag, text = outcome.reasonId),
    )
    // The reason, as an id: never the agent's `message`.
    val id = outcome.reasonId
    if (id != null && phase != ai.ciris.mobile.shared.viewmodels.SetupCompletePhase.ASKING) {
        Text(
            text = id,
            color = SetupColors.TextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
    }
    if (onCheckAgain != null) {
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onCheckAgain,
            enabled = retryEnabled,
            modifier = Modifier.testableClickable("btn_setup_complete_check_again", enabled = retryEnabled) { onCheckAgain() },
            colors = ButtonDefaults.buttonColors(containerColor = SetupColors.Primary),
        ) {
            Text(localizedString("mobile.setup_complete_check_again"))
        }
    }
    if (onRetryClaim != null) {
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = onRetryClaim,
            enabled = retryEnabled,
            modifier = Modifier.testableClickable("btn_setup_complete_retry", enabled = retryEnabled) { onRetryClaim() },
            colors = ButtonDefaults.buttonColors(containerColor = SetupColors.Primary),
        ) {
            Text(localizedString("mobile.setup_complete_retry"))
        }
    }
}

// ========== Navigation Buttons ==========
@Composable
private fun NavigationButtons(
    currentStep: SetupStep,
    /**
     * Whether an LLM screen exists at all — the probed mode (CIRISServer#479)
     * AND the person's own answer to "with or without an AI assistant?" on
     * screen 1. Decides which step is FINAL, so passing `hasAgent` alone would
     * put Next on a screen that is never rendered and leave no Complete button.
     */
    hasAiStep: Boolean,
    canProceed: Boolean,
    validationError: String?,
    isSubmitting: Boolean,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onBackToLogin: (() -> Unit)? = null,  // Optional callback to return to login screen
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        // Show validation error if present
        if (validationError != null && !canProceed) {
            Surface(
                color = SetupColors.ErrorLight,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Text(
                    text = validationError,
                    color = SetupColors.ErrorText,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // No back button on the first screen: this is first-run, there is
            // no prior login/account to return to (it is created right here).
            if (currentStep != SetupStep.YOU && currentStep != SetupStep.COMPLETE) {
                OutlinedButton(
                    onClick = onBack,
                    enabled = !isSubmitting,
                    modifier = Modifier.weight(1f).testableClickable("btn_back", enabled = !isSubmitting) { onBack() },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = SetupColors.TextSecondary
                    )
                ) {
                    Text(localizedString("setup.back"))
                }
            }

            // Next/Finish button
            if (currentStep != SetupStep.COMPLETE) {
                Button(
                    onClick = onNext,
                    enabled = canProceed && !isSubmitting,
                    // Equal weights when Back is visible; full width when it is not.
                    modifier = Modifier
                        .weight(if (currentStep == SetupStep.YOU) 2f else 1f)
                        .testableClickable("btn_next", enabled = canProceed && !isSubmitting) { onNext() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SetupColors.Primary,
                        contentColor = Color.White
                    )
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            if (isFinalSetupStep(currentStep, hasAiStep)) {
                                localizedString("setup.finish")
                            } else {
                                localizedString("setup.next")
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * **Optional features** — on the AI step, because they configure the agent this
 * step powers: which identity template it starts from, which optional
 * adapters it runs, and — before any of them is accepted — what each one lets
 * the agent do, including the tools no choice controls (CIRISAgent
 * `routes/setup/providers.py`: `/templates`, `/adapters`, `/tool-disclosure`).
 *
 * Wide tool access is intended; this restricts nothing. It is the disclosure
 * that makes accepting the enabled-by-default features an informed choice
 * (CC 1.x "procedures for informed consent"), so a read that FAILED says so and
 * is never drawn as an empty list.
 */
@Composable
private fun OptionalFeaturesSection(
    viewModel: SetupViewModel,
    state: SetupFormState,
    apiClient: CIRISApiClient,
) {
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        viewModel.loadAvailableTemplates { apiClient.getSetupTemplates() }
        viewModel.loadToolDisclosure { apiClient.getSetupToolDisclosure() }
    }
    // The adapter list is FILTERED by the service mode (a service-only adapter
    // is offered under CIRIS Proxy, not under BYOK), so it is keyed on the mode
    // too: switching re-filters, and loadAvailableAdapters reconciles the
    // selection against what the new list offers.
    val useCirisProxy = state.useCirisProxy()
    LaunchedEffect(attempt, useCirisProxy) {
        val platform = when (getPlatform()) {
            ai.ciris.mobile.shared.platform.Platform.ANDROID -> Platform.ANDROID
            ai.ciris.mobile.shared.platform.Platform.IOS -> Platform.IOS
            else -> Platform.DESKTOP
        }
        viewModel.loadAvailableAdapters {
            optionalFeatureAdapters(
                filterAdaptersForPlatform(apiClient.getSetupAdapters(), platform, useCirisProxy)
            )
        }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp).testable("setup_optional_features")) {
        PortalConnectSection(viewModel = viewModel, state = state, apiClient = apiClient)

        // ── Template ────────────────────────────────────────────────────────
        // Ally is the agent's `default` template and the strong default for a
        // personal install, so the choice is one line and the list sits behind
        // Advanced Settings. A Portal record sets the template (completeSetup
        // sends the provisioned one), so there is nothing to choose there.
        Text(
            text = localizedString("mobile.setup_template_title"),
            color = SetupColors.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
        )
        val templateLocked = state.deviceAuth.provisionedTemplate != null
        val templateName = viewModel.getSelectedTemplateName()
        Text(
            text = when {
                templateLocked -> localizedString("mobile.setup_template_provisioned", mapOf("name" to templateName))
                state.selectedTemplateId == DEFAULT_TEMPLATE_ID -> localizedString("mobile.setup_template_ally")
                else -> localizedString("mobile.setup_template_chosen", mapOf("name" to templateName))
            },
            color = SetupColors.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 4.dp).testable("setup_template_summary"),
        )
        if (!templateLocked) {
            val toggleAdvanced = { viewModel.setShowAdvancedSettings(!state.showAdvancedSettings) }
            TextButton(
                onClick = toggleAdvanced,
                modifier = Modifier.testableWithHandler("btn_setup_advanced") { toggleAdvanced() },
            ) {
                Text(localizedString("mobile.setup_advanced"))
            }
        }
        if (state.showAdvancedSettings && !templateLocked) {
            Text(
                text = localizedString("mobile.setup_template_desc"),
                color = SetupColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
                when {
                    state.templatesLoading -> Text(
                        text = l10nOr("mobile.status_loading", "Loading…"),
                        color = SetupColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                    state.templatesError -> Text(
                        text = localizedString("mobile.setup_templates_error"),
                        color = SetupColors.ErrorText,
                        fontSize = 13.sp,
                        modifier = Modifier.testable("setup_templates_error"),
                    )
                    state.availableTemplates.isEmpty() -> Text(
                        text = localizedString("mobile.setup_template_default"),
                        color = SetupColors.TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.testable("setup_templates_empty"),
                    )
                    else -> templatesDefaultFirst(state.availableTemplates).forEach { t ->
                        val selected = t.id == state.selectedTemplateId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testableClickable("opt_template_${t.id}") { viewModel.setSelectedTemplate(t.id) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = { viewModel.setSelectedTemplate(t.id) })
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = t.name,
                                    color = SetupColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                Text(text = t.description, color = SetupColors.TextSecondary, fontSize = 12.sp)
                                t.stewardship_tier?.let { tier ->
                                    // Book VI stewardship tier, 1-5: higher means more oversight.
                                    Text(
                                        text = localizedString("mobile.setup_template_stewardship_tier", mapOf("tier" to tier.toString())),
                                        color = SetupColors.TextSecondary,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }
                }
        }

        // ── Optional features (adapters), each with what it grants ─────────
        Text(
            text = localizedString("mobile.setup_adapters_title"),
            color = SetupColors.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            text = localizedString("mobile.setup_adapters_desc"),
            color = SetupColors.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
        )
        when {
            state.adaptersLoading -> Text(
                text = l10nOr("mobile.status_loading", "Loading…"),
                color = SetupColors.TextSecondary,
                fontSize = 13.sp,
            )
            state.adaptersError -> {
                Text(
                    text = localizedString("mobile.setup_adapters_error"),
                    color = SetupColors.ErrorText,
                    fontSize = 13.sp,
                    modifier = Modifier.testable("setup_adapters_error"),
                )
                TextButton(
                    onClick = { attempt++ },
                    modifier = Modifier.testableClickable("btn_setup_features_retry") { attempt++ },
                ) { Text(localizedString("mobile.setup_consent_retry"), color = SetupColors.Primary) }
            }
            state.availableAdapters.isEmpty() -> Text(
                text = localizedString("mobile.setup_adapters_empty"),
                color = SetupColors.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.testable("setup_adapters_empty"),
            )
            else -> state.availableAdapters.forEach { adapter ->
                val enabled = adapter.id in state.enabledAdapterIds
                val onChange: (Boolean) -> Unit = { on ->
                    // An adapter that needs configuring is enabled by finishing
                    // its wizard, not by the switch alone.
                    if (on && adapter.requires_config) viewModel.startAdapterWizard(adapter.id)
                    else viewModel.toggleAdapter(adapter.id, on)
                }
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    ConsentToggleRow(
                        label = adapter.name,
                        checked = enabled,
                        onCheckedChange = onChange,
                        testTag = "toggle_adapter_${adapter.id}",
                    )
                    Text(text = adapter.description, color = SetupColors.TextSecondary, fontSize = 12.sp)
                    if (adapter.missing_binaries.isNotEmpty()) {
                        Text(
                            text = localizedString(
                                "mobile.setup_adapter_missing_binaries",
                                mapOf("list" to adapter.missing_binaries.joinToString(", ")),
                            ),
                            color = SetupColors.ErrorText,
                            fontSize = 12.sp,
                        )
                    }
                    AdapterToolDisclosure(
                        adapterId = adapter.id,
                        disclosure = viewModel.toolDisclosureFor(adapter.id),
                        expanded = adapter.id in state.expandedToolDisclosureIds,
                        onToggle = { viewModel.toggleToolDisclosureExpanded(adapter.id) },
                        loading = state.toolDisclosureLoading,
                    )
                }
            }
        }

        // ── What no choice controls ─────────────────────────────────────────
        Spacer(modifier = Modifier.height(12.dp))
        if (state.toolDisclosureError) {
            Text(
                text = localizedString("mobile.setup_tool_disclosure_error"),
                color = SetupColors.ErrorText,
                fontSize = 13.sp,
                modifier = Modifier.testable("setup_tool_disclosure_error"),
            )
        }
        AlwaysOnToolDisclosure(
            groups = viewModel.alwaysOnToolDisclosures(),
            expanded = ALWAYS_ON_DISCLOSURE_ID in state.expandedToolDisclosureIds,
            onToggle = { viewModel.toggleToolDisclosureExpanded(ALWAYS_ON_DISCLOSURE_ID) },
        )
    }
}

/**
 * **Provisioned by an organisation?** The node's Portal device grant (RFC 8628
 * shape): `POST /v1/setup/connect-node` on this device's node returns a code
 * and a link, the person approves it in the Portal, and
 * `GET /v1/setup/connect-node/status` returns the template, adapters and
 * stewardship tier the organisation approved, which the completion request
 * then carries (`SetupViewModel.buildSetupRequest`, `nodeFlowData`). Backing
 * out calls `POST /v1/setup/reset-device-auth`, so the node's persisted
 * session file does not outlive the choice. CIRISServer
 * `src/auth/device_auth.rs:371-377`; the Portal host is allow-listed there, so
 * any other host comes back refused by name and is shown verbatim.
 *
 * Optional and collapsed: most installs are not provisioned by anyone.
 */
@Composable
private fun PortalConnectSection(
    viewModel: SetupViewModel,
    state: SetupFormState,
    apiClient: CIRISApiClient,
) {
    val auth = state.deviceAuth
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(auth.status != DeviceAuthStatus.IDLE) }

    // Poll while the Portal is waiting on the person, at the interval it asked for.
    LaunchedEffect(auth.status, auth.deviceCode) {
        while (viewModel.state.value.deviceAuth.status == DeviceAuthStatus.WAITING) {
            delay(auth.interval.coerceAtLeast(2) * 1000L)
            viewModel.pollNodeAuthStatus { code, portal -> apiClient.pollNodeAuthStatus(code, portal) }
        }
    }
    val cancel: () -> Unit = {
        viewModel.resetDeviceAuth()
        scope.launch { apiClient.resetDeviceAuthOnServer() }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        TextButton(
            onClick = { open = !open },
            modifier = Modifier.testableClickable("btn_portal_connect_open") { open = !open },
        ) {
            Text(
                text = (if (open) "▾ " else "▸ ") + localizedString("mobile.setup_portal_title"),
                color = SetupColors.Primary,
                fontSize = 14.sp,
            )
        }
        if (!open) return@Column
        Text(
            text = localizedString("mobile.setup_portal_desc"),
            color = SetupColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        when (auth.status) {
            DeviceAuthStatus.IDLE, DeviceAuthStatus.CONNECTING -> {
                // CirisTextField declares its own input sink; the tag is a val
                // so check_ui_drivable.py does not read this named argument
                // as a when-branch text dispatch.
                val portalUrlTag = "input_portal_url"
                ai.ciris.mobile.shared.ui.primitives.CirisTextField(
                    tag = portalUrlTag,
                    value = auth.nodeUrl,
                    onValueChange = { viewModel.updateNodeUrl(it) },
                    placeholder = "portal.ciris.ai",
                    enabled = auth.status == DeviceAuthStatus.IDLE,
                )
                val canConnect = auth.status == DeviceAuthStatus.IDLE && auth.nodeUrl.isNotBlank()
                val connect: () -> Unit = {
                    if (canConnect) scope.launch {
                        viewModel.startNodeConnection { url -> apiClient.connectToNode(url) }
                    }
                }
                Button(
                    onClick = connect,
                    enabled = canConnect,
                    modifier = Modifier.padding(top = 8.dp)
                        .testableClickable("btn_portal_connect", enabled = canConnect) { connect() },
                ) {
                    Text(
                        if (auth.status == DeviceAuthStatus.CONNECTING) l10nOr("mobile.status_loading", "Loading…")
                        else localizedString("mobile.setup_portal_connect")
                    )
                }
            }
            DeviceAuthStatus.WAITING -> {
                Text(
                    text = localizedString("mobile.setup_portal_waiting", mapOf("code" to auth.userCode)),
                    color = SetupColors.TextPrimary,
                    fontSize = 14.sp,
                    modifier = Modifier.testable("txt_portal_user_code", auth.userCode),
                )
                Row(modifier = Modifier.padding(top = 8.dp)) {
                    Button(
                        onClick = { openUrlInBrowser(auth.verificationUri) },
                        modifier = Modifier.testableClickable("btn_portal_open_link") { openUrlInBrowser(auth.verificationUri) },
                    ) { Text(localizedString("mobile.setup_portal_open_link")) }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = cancel,
                        modifier = Modifier.testableClickable("btn_portal_cancel") { cancel() },
                    ) { Text(localizedString("mobile.setup_portal_cancel"), color = SetupColors.Primary) }
                }
            }
            DeviceAuthStatus.COMPLETE -> {
                Text(
                    text = localizedString(
                        "mobile.setup_portal_complete",
                        mapOf(
                            "template" to (auth.provisionedTemplate ?: "default"),
                            "org" to (auth.orgId ?: "-"),
                            "tier" to (auth.stewardshipTier?.toString() ?: "-"),
                        ),
                    ),
                    color = SetupColors.TextPrimary,
                    fontSize = 13.sp,
                    modifier = Modifier.testable("setup_portal_complete", auth.provisionedTemplate ?: ""),
                )
                TextButton(
                    onClick = cancel,
                    modifier = Modifier.testableClickable("btn_portal_cancel") { cancel() },
                ) { Text(localizedString("mobile.setup_portal_undo"), color = SetupColors.Primary) }
            }
            DeviceAuthStatus.ERROR -> {
                Text(
                    text = localizedString("mobile.setup_portal_error", mapOf("reason" to (auth.error ?: ""))),
                    color = SetupColors.ErrorText,
                    fontSize = 13.sp,
                    modifier = Modifier.testable("setup_portal_error", auth.error ?: ""),
                )
                TextButton(
                    onClick = cancel,
                    modifier = Modifier.testableClickable("btn_portal_cancel") { cancel() },
                ) { Text(localizedString("mobile.setup_portal_try_again"), color = SetupColors.Primary) }
            }
        }
    }
}
