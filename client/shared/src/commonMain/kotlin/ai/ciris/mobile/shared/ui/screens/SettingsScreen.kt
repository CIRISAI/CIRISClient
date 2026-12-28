package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.backend.Ownership
import ai.ciris.mobile.shared.backend.ownershipOf
import ai.ciris.mobile.shared.models.AgentMode
import ai.ciris.mobile.shared.models.CLIENT_VERSION
import ai.ciris.mobile.shared.ui.components.AgentModeSelector
import ai.ciris.mobile.shared.ui.components.NotAnsweredBlock
import ai.ciris.mobile.shared.ui.components.agentModeName
import ai.ciris.mobile.shared.ui.components.assistantSaidText
import ai.ciris.mobile.shared.ui.components.humanGiB
import ai.ciris.mobile.shared.ui.components.reasonKey
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.theme.BrightnessPreference
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.viewmodels.AssistantSaid
import ai.ciris.mobile.shared.viewmodels.DiscoveredLlmServer
import ai.ciris.mobile.shared.viewmodels.KeptPlace
import ai.ciris.mobile.shared.viewmodels.LlmRead
import ai.ciris.mobile.shared.viewmodels.ModeOutcome
import ai.ciris.mobile.shared.viewmodels.LookChoice
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.stateWord
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.isDesktop
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.RefreshAction
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.primitives.wholeWords
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * Settings screen
 * Context-aware based on LLM configuration mode:
 * - CIRIS Proxy: Shows read-only info about CIRIS AI service
 * - BYOK (Bring Your Own Key): Shows editable LLM configuration
 *
 * Features:
 * - Mode detection from backend config
 * - LLM provider/model selection (BYOK only)
 * - API key management (BYOK only)
 * - Logout
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    apiClient: CIRISApiClient,
    secureStorage: ai.ciris.mobile.shared.platform.SecureStorage,
    onNavigateBack: () -> Unit,
    onLogout: () -> Unit,
    onResetSetup: () -> Unit,  // Callback to restart app after reset
    onNavigateToDataManagement: () -> Unit = {},  // Navigate to Data Management screen
    onNavigateToLLMSettings: () -> Unit = {},  // Navigate to LLM Settings screen
    onNavigateToVizSettings: () -> Unit = {},  // Navigate to Visualization Settings screen
    onNavigateToConsent: () -> Unit = {},  // Navigate to Consent management screen
    // The brain has no config, so the app is running in ClientMode.NODE. Offers the
    // ONE way out: enter the setup wizard directly (CIRISAgent#1075).
    brainUnconfigured: Boolean = false,
    onSetUpAgent: () -> Unit = {},
    // The probed ClientMode (CIRISServer#479: there is no build flavor). Gates
    // the agent's plane so a node build is not offered doors the rail closed.
    hasAgent: Boolean = true,
    /** The person's own session is open, so the assistant's steps open for them ([SettingsPlanes.offersSetUp]). */
    signedIn: Boolean = false,
    /** "Require sign-in every time" (CIRISClient#387), drawn in the sign-in section; CIRISApp binds it. */
    securityRow: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Operation state
    val saveSuccess by viewModel.saveSuccess.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()

    // Reset setup state
    val resetSuccess by viewModel.resetSuccess.collectAsState()

    var showResetConfirmDialog by remember { mutableStateOf(false) }

    // Show snackbar for success/error
    val snackbarHostState = remember { SnackbarHostState() }

    // The page opens with nothing of the last visit (CIRISClient#701), and asks the AI assistant for what it draws from it.
    // Without one nothing is asked: its configuration, its mode and the place are its own to answer (CSD-022).
    LaunchedEffect(Unit) { viewModel.enter() }
    LaunchedEffect(hasAgent) { if (hasAgent) viewModel.readAssistant() }

    val savedSuccessMessage = localizedString("mobile.settings_saved_successfully")
    LaunchedEffect(saveSuccess) {
        if (saveSuccess) {
            snackbarHostState.showSnackbar(savedSuccessMessage)
            viewModel.clearSuccess()
        }
    }

    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }

    // Handle reset success - trigger app restart
    LaunchedEffect(resetSuccess) {
        if (resetSuccess) {
            viewModel.clearResetSuccess()
            onResetSetup()
        }
    }

    // Confirmation dialog for re-running setup wizard (keeps data)
    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            modifier = Modifier.testable("sheet_agent_settings_rerun_confirm"),
            title = { Text(localizedString("mobile.settings_ai_setup_again_confirm")) },
            text = { RerunQuestion() },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmDialog = false
                        viewModel.rerunSetupWizard { onResetSetup() }
                    },
                    modifier = Modifier.testableClickable("btn_reset_confirm") {
                        showResetConfirmDialog = false
                        viewModel.rerunSetupWizard { onResetSetup() }
                    }
                ) {
                    Text(localizedString("mobile.settings_ai_setup_again"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetConfirmDialog = false },
                    modifier = Modifier.testableClickable("btn_reset_cancel") { showResetConfirmDialog = false }
                ) {
                    Text(localizedString("mobile.settings_cancel"))
                }
            }
        )
    }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.settings_title")) },
                navigationIcon = {
                    // Suppressed on compact viewports — the global 3-state
                    // overlay button in CIRISApp handles back navigation
                    // there to avoid the prior "back arrow + signet stacked"
                    // bug. Wider viewports (tablet/desktop) keep this arrow.
                    if (!LocalIsCompactWindow.current) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.testableClickable("btn_back") { onNavigateBack() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.settings_back")
                            )
                        }
                    } else {
                        // Reserve the global signet/back overlay's footprint so the
                        // TopAppBar title doesn't slide underneath it on compact.
                        Spacer(Modifier.width(56.dp))
                    }
                },
                actions = {
                    // It reads the AI configuration again, so there is one only with an AI assistant.
                    if (hasAgent) {
                        val reading by viewModel.isLoading.collectAsState()
                        RefreshAction("btn_refresh", reading = reading, onRefresh = viewModel::refresh)
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->

        // Every section is drawn whatever the AI assistant's reads say: each read has its state in its own section, and the
        // language and signing out wait for none of them (CSD-022).
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testable("settings_loaded")
                .testableVerticalScroll()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // THE WAY OUT OF NODE MODE (CIRISAgent#1075).
            //
            // The node is claimed but the brain was never configured, so the app
            // is in ClientMode.NODE and the agent surfaces are absent. This is a
            // legitimate state, not a fault — but without an entry point it is a
            // one-way door: nothing else in the UI can create an agent.
            //
            // Goes STRAIGHT to the wizard. Not the rerun-setup path below it,
            // which deletes .env and restarts — with no .env to delete that
            // restarts into this same state, a loop.
            if (brainUnconfigured && SettingsPlanes.offersSetUp(apiClient.baseUrl, signedIn)) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testableClickable("btn_set_up_agent") { onSetUpAgent() },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = localizedString("mobile.settings_set_up_agent_title"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = localizedString("mobile.settings_set_up_agent_desc"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
            }

            // THE AGENT'S PLANE (CSD-022 §2.0.1). Agent mode lives HERE: it
            // is the agent's configuration (`PUT /v1/system/agent-mode`,
            // CIRISAgent-only), so it belongs with the rest of the agent's
            // plane and is absent on a node build. The Network hub's copy
            // (LayerGlobalCommons, CSD-051) is the duplicate.
            if (SettingsPlanes.showsAgentPlane(hasAgent)) {
            AgentModeSection(viewModel = viewModel)

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            AiConfigSection(viewModel = viewModel, onNavigateToLLMSettings = onNavigateToLLMSettings)

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
            } // end of the agent's plane

            // Preferences Section (Language)
            PreferencesSection()

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Location Section: its three routes are CIRISAgent's
            // (`/v1/setup/location*`); a node serves none of them, so a
            // node build is told so instead of offered a search that
            // cannot succeed. Ask: CIRISServer to serve the person's ground.
            if (SettingsPlanes.showsGroundSearch(hasAgent)) {
                LocationSection(viewModel = viewModel)
            } else {
                Text(
                    text = localizedString("mobile.settings_location_needs_agent"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testable("txt_settings_location_needs_agent"),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Local communities: an answer kept on this device only (asked on first run, changed here).
            LocalCommunitiesSection(secureStorage = secureStorage)

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Display Settings Section
            DisplaySettingsSection(viewModel = viewModel)

            // Visualization tuning entry — opens a dedicated screen for
            // every tunable on CellVizConfig (FSD/CELL_VIZ_REDESIGN.md §5
            // step 11). Kept as a simple navigation row rather than
            // embedded sliders — the viz surface is large enough that
            // inlining would bury the rest of the settings.
            // Interface is agent-only (ShellEntry.ME_PREFERENCES) — the renderer it tunes
            // is composed only from Interact (CSD-026 §6.2).
            if (SettingsPlanes.showsAgentPlane(hasAgent)) {
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("btn_viz_settings") { onNavigateToVizSettings() },
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localizedString("mobile.viz_settings_title"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = localizedString("mobile.settings_viz_desc"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = CIRISIcons.arrowForward,
                        contentDescription = localizedString("mobile.viz_settings_title"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Sign-in section. Sign-out's home is My Identity (every build,
            // CIRISClient#51); this copy stays only because CIRISAgent's gate
            // falls back to the Settings row to find `btn_logout`
            // (qa_runner/modules/web_ui/__main__.py). It goes once
            // CIRISAgent#1181's gate routes to identity-management.
            Text(
                text = localizedString("mobile.settings_sign_in"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )

            // How this device signed in, as recorded by the login flow — not
            // the platform's guess (a password sign-in is never "Google").
            // "Your OAuth login IS the API key" only for an OAuth sign-in.
            val signInMethod by viewModel.signInMethod.collectAsState()
            val signInLine = ai.ciris.mobile.shared.models.settingsSignInLine(signInMethod)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = localizedString("mobile.settings_authentication"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = localizedString(signInLine.key, signInLine.params),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            securityRow()
            Spacer(Modifier.height(4.dp))

            // Logout button. onLogout() IS the logout (CIRISApp runs
            // SettingsViewModel.logout inside it); calling viewModel.logout
            // here as well revoked the token twice per click.
            OutlinedButton(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth().testableClickable("btn_logout") { onLogout() }
            ) {
                Text(localizedString("mobile.settings_logout"))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Setup Section
            Text(
                text = localizedString("mobile.settings_setup"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )

            // Set up the AI assistant again: clears its settings and keeps all data. Not Start over and not Erase
            // everything (CSD-039 section 1.1). With no AI assistant there is nothing to set up again (CSD-022).
            if (hasAgent && SettingsPlanes.offersSetUp(apiClient.baseUrl, signedIn)) {
                SetUpAgainCard(viewModel = viewModel, onAsk = {
                    viewModel.forgetResetFailure()
                    showResetConfirmDialog = true
                })
            }

            Spacer(Modifier.height(8.dp))

            // Data Management - Navigate to DSAR self-service screen
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("btn_data_management") { onNavigateToDataManagement() },
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localizedString("mobile.settings_data_management"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = localizedString("mobile.settings_data_management_desc"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = CIRISIcons.arrowForward,
                        contentDescription = localizedString("mobile.settings_data_management_goto"),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Consent - Navigate to consent management surface. Consent objects
            // belong under Settings, not the Interact surface.
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testableClickable("btn_consent") { onNavigateToConsent() },
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Row(
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localizedString("mobile.manage_consent_title"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = localizedString("mobile.manage_consent_subtitle"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = CIRISIcons.arrowForward,
                        contentDescription = localizedString("mobile.manage_consent_title"),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            AppInfoSection(viewModel = viewModel, hasAgent = hasAgent)
        }
    }
}

/** What the AI configuration's own tag says: how its read stands, by CSD-022's names. */
private fun aiConfigState(isLoading: Boolean, config: ai.ciris.mobile.shared.api.LlmConfigData?): String = when {
    isLoading -> "loading"
    config == null -> "error"
    else -> "populated"
}

/** What setting up the AI assistant again clears and keeps; on a computer also that the app closes: nothing starts it again there. */
@Composable
private fun RerunQuestion() = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(localizedString("mobile.settings_ai_setup_again_body"))
    if (isDesktop()) {
        val closes = localizedString("mobile.settings_ai_setup_again_closes")
        Text(closes, modifier = Modifier.testable("sheet_agent_settings_rerun_confirm__note", closes))
    }
}

/** The line under LLM settings: CIRIS's proxy, or the provider and the model. */
@Composable
private fun aiRouteLine(isCirisProxy: Boolean, config: ai.ciris.mobile.shared.api.LlmConfigData): String =
    if (isCirisProxy)
        localizedString("mobile.settings_using_proxy")
    // What assistant 3.1.3 says once the provider was removed: there is none, or only CIRIS's hosted AI is left.
    else if (config.provider == "none")
        localizedString("mobile.settings_not_set")
    else if (config.provider == "ciris")
        localizedString("mobile.setup_agent_hosted")
    else
        listOf(config.provider.replaceFirstChar { it.uppercase() }, config.model).filter { it.isNotBlank() }.joinToString(" / ")

/** A read of this page that is still out, said in its own section. */
@Composable
private fun ReadingLine(text: String, tag: String) {
    Row(
        modifier = Modifier.testable(tag, text),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A read that gave nothing, offered again (CSD-022): what is [missing], the reason when there is one, and Retry. Refresh
 * reads the AI configuration only, so this read has a button of its own.
 */
@Composable
private fun AskAgainBlock(failure: ReadFailure, missing: String, tag: String, retryTag: String, onRetry: () -> Unit) {
    StateBlock(
        state = ListState.Error(title = missing, body = failure.reasonKey()?.let { localizedString(it) }),
        tag = tag,
        inline = true,
        action = {
            TextButton(onClick = onRetry, modifier = Modifier.testableWithHandler(retryTag) { onRetry() }) {
                Text(localizedString("mobile.common_retry"))
            }
        },
    )
}

/**
 * How the AI assistant reaches its model: the read's state, the door to the AI model settings, and what was answered. The
 * badge and the line under it are the answer's; with none they are absent (CSD-022).
 */
@Composable
private fun AiConfigSection(viewModel: SettingsViewModel, onNavigateToLLMSettings: () -> Unit) {
    val isLoading by viewModel.isLoading.collectAsState()
    val isCirisProxy by viewModel.isCirisProxy.collectAsState()
    val llmConfig by viewModel.llmConfig.collectAsState()
    val configFailure by viewModel.configFailure.collectAsState()

    Column(
        modifier = Modifier.fillMaxWidth().testable("state_agent_settings_ai_config", aiConfigState(isLoading, llmConfig)),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = localizedString("mobile.settings_ai_config"),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )

        // LLM Configuration - Navigate to LLM Settings screen
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testableClickable("btn_llm_settings") { onNavigateToLLMSettings() },
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
            )
        ) {
            Row(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = localizedString("mobile.llm_settings_title"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        // Mode badge, once the AI assistant said which
                        if (llmConfig != null) Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (isCirisProxy)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.tertiary
                        ) {
                            Text(
                                text = aiModeName(isCirisProxy),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCirisProxy)
                                    MaterialTheme.colorScheme.onPrimary
                                else
                                    MaterialTheme.colorScheme.onTertiary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    llmConfig?.let { config ->
                        val aiRoute = aiRouteLine(isCirisProxy, config)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = aiRoute,
                            modifier = Modifier.testable("txt_agent_settings_ai_route", aiRoute),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
                Icon(
                    imageVector = CIRISIcons.arrowForward,
                    contentDescription = localizedString("mobile.settings_llm_goto"),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        if (isLoading) ReadingLine(localizedString("mobile.settings_loading_config"), tag = "settings_loading")
        // Not answered is said as that, in its own section, and no value stands in for it (CSD-022).
        configFailure?.let { NotAnsweredBlock(it, tag = "state_agent_settings_ai_config__error") }
    }
}

/** CIRIS's proxy or the person's own key, by the bundle's two names. */
@Composable
private fun aiModeName(isCirisProxy: Boolean): String =
    if (isCirisProxy) localizedString("mobile.settings_mode_proxy") else localizedString("mobile.settings_mode_byok")

/**
 * Set up the AI assistant again, and what the last press came to when its settings couldn't be cleared: it stands under the
 * button until the next press (CSD-022).
 */
@Composable
private fun SetUpAgainCard(viewModel: SettingsViewModel, onAsk: () -> Unit) {
    val isResetting by viewModel.isResetting.collectAsState()
    val resetFailed by viewModel.resetFailed.collectAsState()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = localizedString("mobile.settings_ai_setup_again"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = localizedString("mobile.settings_ai_setup_again_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onAsk,
                enabled = !isResetting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth().testableWithHandler("btn_rerun_setup", enabled = !isResetting) { onAsk() }
            ) {
                if (isResetting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (isResetting) localizedString("mobile.settings_ai_setup_restarting") else localizedString("mobile.settings_ai_setup_again"))
            }
            if (resetFailed) {
                val notDone = localizedString("mobile.settings_ai_setup_not_done")
                Text(
                    text = notDone,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testable("txt_agent_settings_reset_not_done", notDone)
                )
            }
        }
    }
}

/** The app itself: this build's version, and how the AI assistant reaches its model once that was answered. */
@Composable
private fun AppInfoSection(viewModel: SettingsViewModel, hasAgent: Boolean) {
    val isCirisProxy by viewModel.isCirisProxy.collectAsState()
    val llmConfig by viewModel.llmConfig.collectAsState()

    Text(
        text = localizedString("mobile.settings_app_info"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )

    Card(
        modifier = Modifier.fillMaxWidth().testable("card_agent_settings_app_info")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InfoRow(localizedString("mobile.settings_version"), CLIENT_VERSION, tag = "txt_agent_settings_app_version")
            InfoRow(localizedString("mobile.settings_platform"), "Kotlin Multiplatform")
            InfoRow(localizedString("mobile.settings_ui"), "Compose Multiplatform")
            if (hasAgent && llmConfig != null) {
                InfoRow(localizedString("mobile.settings_mode"), aiModeName(isCirisProxy), tag = "txt_agent_settings_app_mode")
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, tag: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().then(if (tag != null) Modifier.testable(tag, value) else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

/**
 * Theme settings section - all appearance options in one card.
 * Changes apply immediately to the app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DisplaySettingsSection(viewModel: SettingsViewModel) {
    val liveBackgroundEnabled by viewModel.liveBackgroundEnabled.collectAsState()
    val colorTheme by viewModel.colorTheme.collectAsState()
    val brightnessPreference by viewModel.brightnessPreference.collectAsState()
    val forceClassicViz by viewModel.forceClassicViz.collectAsState()
    val notKept by viewModel.lookNotKept.collectAsState()

    Text(
        text = localizedString("mobile.settings_theme"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )

    // Theme Card - all appearance settings together
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Live background toggle at top (most impactful setting)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = localizedString("mobile.settings_live_memory_bg"),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = localizedString("mobile.settings_live_memory_bg_desc"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = liveBackgroundEnabled,
                    onCheckedChange = { viewModel.toggleLiveBackground(it) },
                    modifier = Modifier.testableWithHandler("switch_live_background") { viewModel.toggleLiveBackground(!liveBackgroundEnabled) }
                )
            }
            LookNotKept(LookChoice.LIVE_BACKGROUND, notKept, "txt_agent_settings_live_background_unsaved")

            Spacer(modifier = Modifier.height(12.dp))

            // Force-classic-viz override. Only matters when live background
            // is enabled and the device is otherwise capable of the new viz.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = localizedString("mobile.settings_classic_viz"),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = localizedString("mobile.settings_classic_viz_desc"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = forceClassicViz,
                    enabled = liveBackgroundEnabled,
                    onCheckedChange = { viewModel.toggleForceClassicViz(it) },
                    modifier = Modifier.testableWithHandler("switch_force_classic_viz", enabled = liveBackgroundEnabled) { viewModel.toggleForceClassicViz(!forceClassicViz) }
                )
            }
            LookNotKept(LookChoice.CLASSIC_VIZ, notKept, "txt_agent_settings_classic_viz_unsaved")

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(16.dp))

            // Color theme selection
            Text(
                text = localizedString("mobile.settings_color_palette"),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = localizedString("mobile.settings_color_palette_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Color theme grid - 3 columns
            val themes = ColorTheme.entries.toList()
            val chunkedThemes = themes.chunked(3)

            chunkedThemes.forEach { row ->
                Row(
                    // One height for the three of a row: a name on two lines makes its neighbours as high.
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { theme ->
                        ColorThemeChip(
                            theme = theme,
                            isSelected = colorTheme == theme,
                            onClick = { viewModel.setColorTheme(theme) },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                    // Fill remaining space if row is incomplete
                    repeat(3 - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            LookNotKept(LookChoice.THEME, notKept, "txt_agent_settings_theme_unsaved")

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(16.dp))

            // Brightness preference
            Text(
                text = localizedString("mobile.settings_brightness"),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Not a row: the third chip was cut on a phone where the words are longer than in English.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BrightnessPreference.entries.forEach { pref ->
                    FilterChip(
                        selected = brightnessPreference == pref,
                        onClick = { viewModel.setBrightnessPreference(pref) },
                        label = { Text(localizedString(pref.nameKey), modifier = Modifier.wholeWords()) },
                        // testableClickable so /click can toggle the chip
                        // programmatically from QA / automation. testable()
                        // alone only registers position and doesn't invoke
                        // the chip's onClick — caught during step-3 dark-mode
                        // verification when the click succeeded but the theme
                        // didn't flip.
                        modifier = Modifier.testableClickable(
                            tag = "chip_brightness_${pref.name.lowercase()}",
                        ) { viewModel.setBrightnessPreference(pref) }
                    )
                }
            }
            LookNotKept(LookChoice.BRIGHTNESS, notKept, "txt_agent_settings_brightness_unsaved")
        }
    }
}

/** Under a choice about the look that this device did not keep: it is drawn now, and gone at the next start of the app. */
@Composable
private fun LookNotKept(choice: LookChoice, notKept: Set<LookChoice>, tag: String) {
    if (choice !in notKept) return
    val said = localizedString("mobile.viz_settings_save_error", mapOf("what" to localizedString(choice.nameKey)))
    Text(
        text = said,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp).testable(tag, said)
    )
}

/**
 * Color theme chip with color swatch preview.
 */
@Composable
private fun ColorThemeChip(
    theme: ColorTheme,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
               else MaterialTheme.colorScheme.surface,
        modifier = modifier
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary
                       else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                shape = RoundedCornerShape(8.dp)
            )
            .testableClickable("chip_color_${theme.name.lowercase()}") { onClick() }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Color swatches (3 circles showing primary, secondary, tertiary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // Primary color circle
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(
                            color = theme.primary,
                            shape = androidx.compose.foundation.shape.CircleShape
                        )
                        .border(
                            width = 1.dp,
                            color = Color.Black.copy(alpha = 0.2f),
                            shape = androidx.compose.foundation.shape.CircleShape
                        )
                )
                // Secondary color circle
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(
                            color = theme.secondary,
                            shape = androidx.compose.foundation.shape.CircleShape
                        )
                        .border(
                            width = 1.dp,
                            color = Color.Black.copy(alpha = 0.2f),
                            shape = androidx.compose.foundation.shape.CircleShape
                        )
                )
                // Tertiary color circle
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(
                            color = theme.tertiary,
                            shape = androidx.compose.foundation.shape.CircleShape
                        )
                        .border(
                            width = 1.dp,
                            color = Color.Black.copy(alpha = 0.2f),
                            shape = androidx.compose.foundation.shape.CircleShape
                        )
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Theme name
            Text(
                text = localizedString(theme.nameKey),
                fontSize = 10.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                       else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.wholeWords()
            )
        }
    }
}

/** What the place's own tag says: how its read stands, by CSD-022's names. An answer that holds no place is `empty`. */
private fun placeState(read: LlmRead<KeptPlace>): String =
    if (read.answer()?.let { it.name == null } == true) "empty" else read.stateWord()

/**
 * Location section - where the AI assistant holds that the person is, a search for another place, and what the last pick
 * came to. A read that is out, one that failed and a place that was never set are three things to see (CSD-022).
 */
@Composable
private fun LocationSection(viewModel: SettingsViewModel) {
    val place by viewModel.place.collectAsState()
    val notSaved by viewModel.placeNotSaved.collectAsState()

    Text(
        text = localizedString("mobile.settings_location"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )

    Card(
        modifier = Modifier.fillMaxWidth().testable("state_agent_settings_place_state", placeState(place)),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = localizedString("mobile.settings_location_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            when (val read = place) {
                LlmRead.Idle -> Unit
                LlmRead.Loading -> ReadingLine(localizedString("mobile.state_loading"), tag = "state_agent_settings_place_state__loading")
                is LlmRead.Failed -> AskAgainBlock(
                    read.failure,
                    missing = localizedString("mobile.settings_place_unread"),
                    tag = "state_agent_settings_place_state__error",
                    retryTag = "btn_agent_settings_place_retry",
                    onRetry = viewModel::readPlace
                )
                is LlmRead.Ok -> HeldPlace(read.value.name)
            }

            PlaceSearch(viewModel = viewModel)

            notSaved?.let { pick ->
                val line = localizedString(
                    if (pick.known) "mobile.settings_place_not_saved" else "mobile.settings_place_unknown",
                    mapOf("place" to pick.place)
                )
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testable(
                        if (pick.known) "txt_agent_settings_place_not_saved" else "txt_agent_settings_place_unknown", line
                    )
                )
            }
        }
    }
}

/** The place that was answered, or that none is set. */
@Composable
private fun HeldPlace(name: String?) {
    if (name == null) {
        val none = localizedString("mobile.settings_place_none")
        Text(
            text = none,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testable("state_agent_settings_place_state__empty", none)
        )
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                shape = RoundedCornerShape(8.dp)
            )
            .testable("state_agent_settings_place_state__populated", name)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = CIRISIcons.check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * The place search: the field, how the search stands (out, failed, nothing found), and the places it found, in a menu. The
 * menu waits while a pick is being saved, so a second one can't be sent beside it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaceSearch(viewModel: SettingsViewModel) {
    val query by viewModel.locationSearchQuery.collectAsState()
    val read by viewModel.places.collectAsState()
    val open by viewModel.placesOpen.collectAsState()
    val saving by viewModel.savingPlace.collectAsState()
    val found = read.answer().orEmpty().takeIf { open && !saving }.orEmpty()

    rememberTextInputDriver("input_agent_settings_search", query) { viewModel.searchLocations(it) }
    Column(
        modifier = if (open && read != LlmRead.Idle) {
            Modifier.fillMaxWidth().testable("state_agent_settings_places_state", read.stateWord())
        } else Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ExposedDropdownMenuBox(
            expanded = found.isNotEmpty(),
            onExpandedChange = { /* Controlled by search results */ }
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.searchLocations(it) },
                label = { Text(localizedString("mobile.settings_search_city")) },
                placeholder = { Text(localizedString("mobile.settings_search_city_hint")) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor()
                    .testable("input_agent_settings_search", query),
                singleLine = true,
                trailingIcon = {
                    if (open && read == LlmRead.Loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp).testable("state_agent_settings_places_state__loading"),
                            strokeWidth = 2.dp
                        )
                    } else if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.clearLocationSearch() },
                            modifier = Modifier.testableWithHandler("btn_agent_settings_clear_search") { viewModel.clearLocationSearch() }
                        ) {
                            Icon(
                                imageVector = CIRISIcons.arrowBack,
                                contentDescription = localizedString("mobile.interact_clear")
                            )
                        }
                    }
                }
            )

            ExposedDropdownMenu(
                expanded = found.isNotEmpty(),
                onDismissRequest = { viewModel.clearLocationSearch() }
            ) {
                found.forEach { result ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = result.displayName,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (result.population > 0) {
                                    Text(
                                        text = localizedString("mobile.settings_place_population", mapOf("count" to grouped(result.population))),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        onClick = { viewModel.selectLocation(result) },
                        // A found place has no id, and two can share a name: where it is names it.
                        modifier = Modifier.testableWithHandler(
                            "mi_agent_settings_pick_place.${result.latitude}_${result.longitude}"
                        ) { viewModel.selectLocation(result) }
                    )
                }
            }
        }
        if (saving) {
            Text(
                text = localizedString("mobile.settings_saving"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (open) PlaceSearchLine(read)
    }
}

/** Why the search has no place to offer: it failed, or it found none. */
@Composable
private fun PlaceSearchLine(read: LlmRead<List<LocationResultData>>) {
    val failed = read as? LlmRead.Failed
    if (failed == null && read.answer()?.isEmpty() != true) return
    val line = if (failed == null) {
        localizedString("mobile.settings_places_none")
    } else {
        val why = failed.failure.reasonKey()?.let { localizedString(it) }
        listOfNotNull(why, localizedString("mobile.settings_places_failed")).joinToString("\n")
    }
    Text(
        text = line,
        style = MaterialTheme.typography.bodySmall,
        color = if (failed != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testable(
            if (failed != null) "state_agent_settings_places_state__error" else "state_agent_settings_places_state__empty", line
        )
    )
}

/** A whole number in groups of three with a space between them: read the same way in every language. */
internal fun grouped(number: Int): String =
    number.toString().reversed().chunked(3).joinToString("\u00A0").reversed()

/**
 * Preferences section - Language selection.
 * Changes apply immediately to the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreferencesSection() {
    val localization = LocalLocalization.current

    // Get current selections
    val currentLanguage = localization?.currentLanguageInfo.readOr(SUPPORTED_LANGUAGES.first { it.code == "en" })

    // Dropdown expanded state
    var languageExpanded by remember { mutableStateOf(false) }

    Text(
        text = localizedString("mobile.settings_preferences"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Language selection
            Text(
                text = localizedString("mobile.settings_language"),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = localizedString("mobile.settings_language_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Language dropdown
            ExposedDropdownMenuBox(
                expanded = languageExpanded,
                onExpandedChange = { languageExpanded = it },
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = "${currentLanguage.nativeName} (${currentLanguage.englishName})",
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = languageExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                        .testableWithHandler("dropdown_language") { languageExpanded = !languageExpanded }
                )
                ExposedDropdownMenu(
                    expanded = languageExpanded,
                    onDismissRequest = { languageExpanded = false }
                ) {
                    SUPPORTED_LANGUAGES.forEach { language ->
                        val onSelectLanguage = {
                            localization?.setLanguage(language.code)
                            languageExpanded = false
                        }
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(language.nativeName, fontWeight = FontWeight.Medium)
                                    Text(
                                        language.englishName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            onClick = onSelectLanguage,
                            leadingIcon = {
                                if (currentLanguage.code == language.code) {
                                    Icon(
                                        imageVector = CIRISIcons.check,
                                        contentDescription = localizedString("mobile.settings_selected"),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            modifier = Modifier.testableWithHandler("language_${language.code}", onClick = onSelectLanguage)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Which planes of Settings a build offers (CSD-022 §2.0.1). The person's
 * device plane (language, theme, sign out) is every build's; the agent's plane
 * (AI configuration, agent mode, the Interface entry) and the ground search,
 * whose `/v1/setup/location*` routes only CIRISAgent serves, are the agent
 * build's. `internal` so SettingsPlanesTest pins it.
 */
internal object SettingsPlanes {
    fun showsAgentPlane(hasAgent: Boolean): Boolean = hasAgent
    fun showsGroundSearch(hasAgent: Boolean): Boolean = hasAgent

    /**
     * Whether the AI assistant can be set up from here, for the first time or again. Its settings are a file in this
     * device's own home: so for this device's own AI assistant only ([deviceUrl]: the device this page reads), not in a
     * browser, which has no such file, and with the person's session open, which the assistant's steps are for.
     */
    fun offersSetUp(deviceUrl: String, signedIn: Boolean, platform: Platform = getPlatform()): Boolean =
        signedIn && platform != Platform.WEB && ownershipOf(deviceUrl) == Ownership.OURS
}

/**
 * The AI assistant's network mode (CSD-022): how its read stands, the mode it is set to, a button for each other one, and
 * what the last switch came to, which stands until the next. A switch is confirmed first (CIRISClient#728).
 */
@Composable
private fun AgentModeSection(viewModel: SettingsViewModel) {
    val mode by viewModel.agentMode.collectAsState()
    val switchingTo by viewModel.switchingTo.collectAsState()
    val outcome by viewModel.modeOutcome.collectAsState()
    var pendingMode: AgentMode? by remember { mutableStateOf(null) }

    pendingMode?.let { target ->
        val applyMode: () -> Unit = {
            pendingMode = null
            viewModel.switchMode(target)
        }
        AlertDialog(
            onDismissRequest = { pendingMode = null },
            modifier = Modifier.testable("dialog_mode_confirm"),
            title = { Text(localizedString("settings.agent_mode_section.title")) },
            // Which mode, and when it is in effect. The press saves the mode and restarts nothing, so it says no more than that.
            text = { Text(localizedString("mobile.settings_agent_mode_confirm", mapOf("mode" to agentModeName(target)))) },
            confirmButton = {
                TextButton(
                    onClick = applyMode,
                    modifier = Modifier.testableWithHandler("btn_mode_confirm") { applyMode() },
                ) { Text(localizedString("mobile.common_save")) }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingMode = null },
                    modifier = Modifier.testableWithHandler("btn_mode_cancel") { pendingMode = null },
                ) {
                    Text(localizedString("network.mode_card.cancel_button"))
                }
            },
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth().testable("state_agent_settings_mode_state", mode.stateWord()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = localizedString("settings.agent_mode_section.title"),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = localizedString("mobile.settings_agent_mode_about"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (val read = mode) {
            LlmRead.Idle -> Unit
            LlmRead.Loading -> ReadingLine(localizedString("mobile.state_loading"), tag = "state_agent_settings_mode_state__loading")
            is LlmRead.Failed -> AskAgainBlock(
                read.failure,
                missing = localizedString("mobile.settings_agent_mode_unread"),
                tag = "state_agent_settings_mode_state__error",
                retryTag = "btn_agent_settings_mode_retry",
                onRetry = viewModel::readMode,
            )
            is LlmRead.Ok -> AgentModeSelector(status = read.value, switchingTo = switchingTo, onSwitch = { pendingMode = it })
        }
        outcome?.let { ModeOutcomeLine(it) }
    }
}

/** What the last switch came to: saved for the next start, the AI assistant's no, or no answer. */
@Composable
private fun ModeOutcomeLine(outcome: ModeOutcome) {
    val line = when (outcome) {
        is ModeOutcome.Saved -> localizedString("mobile.settings_agent_mode_saved", mapOf("mode" to agentModeName(outcome.mode)))
        is ModeOutcome.NoRoom -> localizedString(
            "network.mode_card.insufficient_disk_error",
            mapOf("available" to humanGiB(outcome.availableBytes), "required" to humanGiB(outcome.requiredBytes)),
        )
        is ModeOutcome.NotDone -> assistantSaidText(outcome.said)
    }
    val tag = when {
        outcome is ModeOutcome.Saved -> "txt_agent_settings_mode_restart"
        (outcome as? ModeOutcome.NotDone)?.said == AssistantSaid.Unknown -> "txt_agent_settings_mode_unknown"
        else -> "txt_agent_settings_mode_declined"
    }
    Text(
        text = line,
        modifier = Modifier.testable(tag, line),
        style = MaterialTheme.typography.bodySmall,
        color = if (outcome is ModeOutcome.Saved) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
    )
}


/**
 * "Local communities": whether the person wants them when they arrive. Shows and changes the answer the first
 * run asked (`mobile.setup_place_*`). It is kept on this device only and sent nowhere; it is not an answer to any
 * location grant, and the person is asked again before anything about where they are is shared.
 * Tags: `opt_settings_local_communities.yes`, `opt_settings_local_communities.no`.
 */
@Composable
private fun LocalCommunitiesSection(secureStorage: ai.ciris.mobile.shared.platform.SecureStorage) {
    val store = remember(secureStorage) { ai.ciris.mobile.shared.viewmodels.LocalCommunityIntentStore.stored(secureStorage) }
    LaunchedEffect(store) { store.load() }
    val answer by store.intent.collectAsState()
    val scope = rememberCoroutineScope()
    Column(modifier = Modifier.fillMaxWidth().testable("card_agent_settings_communities_card")) {
        Text(
            text = localizedString("mobile.settings_local_communities_title"),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testable("txt_settings_local_communities_title"),
        )
        Text(
            text = localizedString("mobile.settings_local_communities_body"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(
                ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent.YES to ("yes" to "mobile.setup_place_yes"),
                ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent.NO to ("no" to "mobile.setup_place_no"),
            ).forEach { (value, tagKey) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testableClickable("opt_settings_local_communities.${tagKey.first}") {
                        scope.launch { store.set(value) }
                    },
                ) {
                    RadioButton(selected = answer == value, onClick = null)
                    Text(localizedString(tagKey.second), modifier = Modifier.padding(start = 4.dp))
                }
            }
        }
        if (answer == ai.ciris.mobile.shared.viewmodels.LocalCommunityIntent.UNANSWERED) {
            Text(
                text = localizedString("mobile.setup_place_unanswered"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testable("txt_settings_local_communities_unanswered"),
            )
        }
    }
}
