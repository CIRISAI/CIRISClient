package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.models.AgentMode
import ai.ciris.mobile.shared.models.AgentModeChangeResult
import ai.ciris.mobile.shared.models.AgentModeStatus
import ai.ciris.mobile.shared.ui.components.AgentModeSelector
import ai.ciris.mobile.shared.ui.components.NotAnsweredBlock
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.theme.BrightnessPreference
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.viewmodels.DiscoveredLlmServer
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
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
    /** "Require sign-in every time" (CIRISClient#387), drawn in the sign-in section; CIRISApp binds it. */
    securityRow: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Core state
    val isLoading by viewModel.isLoading.collectAsState()
    val isCirisProxy by viewModel.isCirisProxy.collectAsState()
    val llmConfig by viewModel.llmConfig.collectAsState()
    val configFailure by viewModel.configFailure.collectAsState()

    // Operation state
    val saveSuccess by viewModel.saveSuccess.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()

    // Reset setup state
    val isResetting by viewModel.isResetting.collectAsState()
    val resetSuccess by viewModel.resetSuccess.collectAsState()

    var showResetConfirmDialog by remember { mutableStateOf(false) }

    // Show snackbar for success/error
    val snackbarHostState = remember { SnackbarHostState() }

    // Load config when screen is first shown
    LaunchedEffect(Unit) {
        viewModel.refresh()
        viewModel.loadCurrentLocation()
    }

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
            title = { Text(localizedString("mobile.settings_ai_setup_again_confirm")) },
            text = {
                Text(
                    localizedString("mobile.settings_ai_setup_again_body")
                )
            },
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
        modifier = if (hasAgent) Modifier.testable("state_agent_settings_ai_config", aiConfigState(isLoading, llmConfig)) else Modifier,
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
                    IconButton(
                        onClick = { viewModel.refresh() },
                        modifier = Modifier.testableClickable("btn_refresh") { viewModel.refresh() }
                    ) {
                        Icon(
                            imageVector = CIRISIcons.refresh,
                            contentDescription = localizedString("mobile.settings_refresh")
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->

        if (isLoading) {
            // Loading state
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .testable("settings_loading"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator()
                    Text(localizedString("mobile.settings_loading_config"))
                }
            }
        } else {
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
                if (brainUnconfigured) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetUpAgent() }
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
                AgentModeSection(apiClient = apiClient)

                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

                // LLM Configuration - Navigate to LLM Settings screen
                Text(
                    text = localizedString("mobile.settings_ai_config"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToLLMSettings() }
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
                                        text = if (isCirisProxy) "PROXY" else "BYOK",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isCirisProxy)
                                            MaterialTheme.colorScheme.onPrimary
                                        else
                                            MaterialTheme.colorScheme.onTertiary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (llmConfig != null) Spacer(modifier = Modifier.height(4.dp))
                            val aiRoute = aiRouteLine(isCirisProxy, llmConfig)
                            if (llmConfig != null) Text(
                                text = aiRoute,
                                modifier = Modifier.testable("txt_agent_settings_ai_route", aiRoute),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        Icon(
                            imageVector = CIRISIcons.arrowForward,
                            contentDescription = localizedString("mobile.settings_llm_goto"),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                // Not answered is said as that, in its own section, and no value stands in for it (CSD-022).
                configFailure?.let { NotAnsweredBlock(it, tag = "state_agent_settings_ai_config__error") }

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
                        .clickable { onNavigateToVizSettings() }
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
                                text = "Visualization",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Rotation, breathing, openings, ports, motes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = CIRISIcons.arrowForward,
                            contentDescription = "Open visualization settings",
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
                if (hasAgent) {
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
                            onClick = { showResetConfirmDialog = true },
                            enabled = !isResetting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.fillMaxWidth().testableClickable("btn_rerun_setup", enabled = !isResetting) {
                                showResetConfirmDialog = true
                            }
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
                    }
                }
                }

                Spacer(Modifier.height(8.dp))

                // Data Management - Navigate to DSAR self-service screen
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToDataManagement() }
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
                        .clickable { onNavigateToConsent() }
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

                // App Info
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
                        InfoRow(localizedString("mobile.settings_version"), "2.1.0 (KMP)", tag = "txt_agent_settings_app_version")
                        InfoRow(localizedString("mobile.settings_platform"), "Kotlin Multiplatform")
                        InfoRow(localizedString("mobile.settings_ui"), "Compose Multiplatform")
                        InfoRow(localizedString("mobile.settings_mode"), if (isCirisProxy) localizedString("mobile.settings_mode_proxy") else localizedString("mobile.settings_mode_byok"), tag = "txt_agent_settings_app_mode")
                    }
                }
            }
        }
    }
}

/** What the AI configuration's own tag says: how its read stands, by CSD-022's names. */
private fun aiConfigState(isLoading: Boolean, config: ai.ciris.mobile.shared.api.LlmConfigData?): String = when {
    isLoading -> "loading"
    config == null -> "error"
    else -> "populated"
}

/** The line under LLM settings: CIRIS's proxy, or the provider and the model. */
@Composable
private fun aiRouteLine(isCirisProxy: Boolean, config: ai.ciris.mobile.shared.api.LlmConfigData?): String =
    if (isCirisProxy)
        localizedString("mobile.settings_using_proxy")
    else
        "${config?.provider?.replaceFirstChar { it.uppercase() } ?: "-"} / ${config?.model?.take(20) ?: "-"}"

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
@Composable
private fun DisplaySettingsSection(viewModel: SettingsViewModel) {
    val liveBackgroundEnabled by viewModel.liveBackgroundEnabled.collectAsState()
    val colorTheme by viewModel.colorTheme.collectAsState()
    val brightnessPreference by viewModel.brightnessPreference.collectAsState()
    val forceClassicViz by viewModel.forceClassicViz.collectAsState()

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
                        text = "Use classic visualization",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Render the cylinder view instead of the newer cell view",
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { theme ->
                        ColorThemeChip(
                            theme = theme,
                            isSelected = colorTheme == theme,
                            onClick = { viewModel.setColorTheme(theme) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // Fill remaining space if row is incomplete
                    repeat(3 - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BrightnessPreference.entries.forEach { pref ->
                    FilterChip(
                        selected = brightnessPreference == pref,
                        onClick = { viewModel.setBrightnessPreference(pref) },
                        label = { Text(pref.displayName) },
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
        }
    }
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
            modifier = Modifier.padding(8.dp),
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
                text = theme.displayName,
                fontSize = 10.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) MaterialTheme.colorScheme.primary
                       else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}

/**
 * Location section - City/location selection with typeahead search.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocationSection(viewModel: SettingsViewModel) {
    val locationSearchQuery by viewModel.locationSearchQuery.collectAsState()
    val locationSearchResults by viewModel.locationSearchResults.collectAsState()
    val locationSearchLoading by viewModel.locationSearchLoading.collectAsState()
    val selectedLocation by viewModel.selectedLocation.collectAsState()
    val currentLocationDisplay by viewModel.currentLocationDisplay.collectAsState()

    Text(
        text = localizedString("mobile.settings_location"),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary
    )

    // The view model holds a place or none, so a read that is out or failed says `empty` too, as the section draws it;
    // a failed search, likewise (CSD-022's gap `ground-has-no-states`).
    Card(
        modifier = Modifier.fillMaxWidth()
            .testable("state_agent_settings_place_state", if (currentLocationDisplay != null) "populated" else "empty"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = localizedString("mobile.settings_location_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

            // Show current location if set
            currentLocationDisplay?.let { location ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                            shape = RoundedCornerShape(8.dp)
                        )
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
                        text = location,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Typeahead search field
            rememberTextInputDriver("input_agent_settings_search", locationSearchQuery) { viewModel.searchLocations(it) }
            // Two letters start a search; the text a pick leaves in the field is not one.
            val searching = locationSearchLoading || locationSearchResults.isNotEmpty() ||
                (locationSearchQuery.length >= 2 && locationSearchQuery != selectedLocation?.displayName)
            ExposedDropdownMenuBox(
                expanded = locationSearchResults.isNotEmpty(),
                onExpandedChange = { /* Controlled by search results */ },
                modifier = if (searching) Modifier.testable(
                    "state_agent_settings_places_state", placesState(locationSearchLoading, locationSearchResults)
                ) else Modifier
            ) {
                OutlinedTextField(
                    value = locationSearchQuery,
                    onValueChange = { viewModel.searchLocations(it) },
                    label = { Text(localizedString("mobile.settings_search_city")) },
                    placeholder = { Text(localizedString("mobile.settings_search_city_hint")) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                        .testable("input_agent_settings_search", locationSearchQuery),
                    singleLine = true,
                    trailingIcon = {
                        if (locationSearchLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else if (locationSearchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.clearLocationSearch() },
                                modifier = Modifier.testableWithHandler("btn_agent_settings_clear_search") { viewModel.clearLocationSearch() }
                            ) {
                                Icon(
                                    imageVector = CIRISIcons.arrowBack,
                                    contentDescription = "Clear"
                                )
                            }
                        }
                    }
                )

                ExposedDropdownMenu(
                    expanded = locationSearchResults.isNotEmpty(),
                    onDismissRequest = { viewModel.clearLocationSearch() }
                ) {
                    locationSearchResults.forEach { result ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = result.displayName,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (result.population > 0) {
                                        Text(
                                            text = "Pop: ${formatPopulation(result.population)}",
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
        }
    }
}

/** What the place search's own tag says: how it stands, by CSD-022's names. */
private fun placesState(isLoading: Boolean, places: List<LocationResultData>): String = when {
    isLoading -> "loading"
    places.isEmpty() -> "empty"
    else -> "populated"
}

/**
 * Format population number for display.
 */
private fun formatPopulation(population: Int): String {
    return when {
        population >= 1_000_000 -> {
            val v = (population / 100_000) / 10.0
            "${v}M"
        }
        population >= 1_000 -> {
            val v = (population / 100) / 10.0
            "${v}K"
        }
        else -> population.toString()
    }
}

/**
 * Preferences section - Language selection.
 * Changes apply immediately to the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreferencesSection() {
    val localization = LocalLocalization.current

    // Get current selections
    val currentLanguage by localization?.currentLanguageInfo?.collectAsState()
        ?: remember { mutableStateOf(SUPPORTED_LANGUAGES.first { it.code == "en" }) }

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
}

/**
 * Agent Mode section — mirror surface of NetworkScreen's mode selector card.
 * Same component, same dialog flow, same INSUFFICIENT_DISK error rendering.
 *
 * Self-contained: holds its own GET/PUT state instead of leaning on
 * NetworkViewModel so SettingsScreen's existing constructor stays stable.
 */
@Composable
private fun AgentModeSection(apiClient: CIRISApiClient) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<AgentModeStatus?>(null) }
    var mode by remember { mutableStateOf(AgentMode.PROXY) }
    var loading by remember { mutableStateOf(false) }
    var pendingMode: AgentMode? by remember { mutableStateOf(null) }
    var insufficientDisk: AgentModeChangeResult.InsufficientDisk? by remember { mutableStateOf(null) }
    var errorMsg: String? by remember { mutableStateOf(null) }

    LaunchedEffect(Unit) {
        loading = true
        try {
            val s = apiClient.getAgentMode()
            status = s
            mode = s.mode
        } catch (e: Exception) {
            errorMsg = e.message
        } finally {
            loading = false
        }
    }

    pendingMode?.let { target ->
        val applyMode: () -> Unit = {
            val toApply = target
            pendingMode = null
            scope.launch {
                loading = true
                insufficientDisk = null
                errorMsg = null
                try {
                    when (val r = apiClient.setAgentMode(toApply)) {
                        is AgentModeChangeResult.Success -> {
                            status = r.status
                            mode = r.status.mode
                        }
                        is AgentModeChangeResult.InsufficientDisk -> insufficientDisk = r
                        is AgentModeChangeResult.Failure -> errorMsg = r.message
                    }
                } finally {
                    loading = false
                }
            }
        }
        AlertDialog(
            onDismissRequest = { pendingMode = null },
            modifier = Modifier.testable("dialog_mode_confirm"),
            title = { Text(localizedString("network.mode_card.confirm_change_title")) },
            text = { Text(localizedString("network.mode_card.confirm_change_body")) },
            confirmButton = {
                TextButton(
                    onClick = applyMode,
                    modifier = Modifier.testableClickable("btn_mode_confirm") { applyMode() },
                ) { Text(localizedString("network.mode_card.confirm_change_button")) }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingMode = null },
                    modifier = Modifier.testableClickable("btn_mode_cancel") { pendingMode = null },
                ) {
                    Text(localizedString("network.mode_card.cancel_button"))
                }
            },
        )
    }

    // The mode is read once, as the section opens: with a status held nothing is out but a switch.
    val modeState = when {
        status != null -> "populated"
        loading -> "loading"
        errorMsg != null -> "error"
        else -> "idle"
    }
    Column(modifier = Modifier.fillMaxWidth().testable("state_agent_settings_mode_state", modeState)) {
        Text(
            text = localizedString("settings.agent_mode_section.title"),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = localizedString("settings.agent_mode_section.subtitle"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        AgentModeSelector(
            mode = mode,
            serverEligible = status?.serverEligible ?: false,
            availableDiskBytes = status?.availableDiskBytes ?: 0L,
            requiredDiskBytes = status?.serverMinimumDiskBytes ?: (256L * 1024 * 1024 * 1024),
            loading = loading,
            onModeChange = { target -> if (target != mode) pendingMode = target },
        )
        val disk = insufficientDisk
        if (disk != null) {
            Spacer(modifier = Modifier.height(8.dp))
            val declined = localizedString(
                "network.mode_card.insufficient_disk_error",
                mapOf(
                    "available" to settingsHumanGiB(disk.availableBytes),
                    "required" to settingsHumanGiB(disk.requiredBytes),
                ),
            )
            Text(
                text = declined,
                modifier = Modifier.testable("txt_agent_settings_mode_declined", declined),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        errorMsg?.let { msg ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private fun settingsHumanGiB(bytes: Long): String {
    if (bytes <= 0) return "0 GB"
    val gib = bytes / (1024.0 * 1024.0 * 1024.0)
    return when {
        gib >= 100 -> "${gib.toInt()} GB"
        gib >= 10 -> "${(gib * 10).toInt() / 10.0} GB"
        else -> "${(gib * 100).toInt() / 100.0} GB"
    }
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
