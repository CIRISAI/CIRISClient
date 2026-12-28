package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.CheckState
import ai.ciris.mobile.shared.api.LlmConfigCheck
import ai.ciris.mobile.shared.api.LlmConfigData
import ai.ciris.mobile.shared.api.checkLlmConfig
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.CircuitBreakerState
import ai.ciris.mobile.shared.models.DistributionStrategy
import ai.ciris.mobile.shared.models.LlmBusStatus
import ai.ciris.mobile.shared.models.LlmProviderStatus
import ai.ciris.mobile.shared.models.ProviderPriority
import ai.ciris.mobile.shared.platform.LocalInferenceCapability
import ai.ciris.mobile.shared.platform.probeLocalInferenceCapability
import ai.ciris.mobile.shared.platform.rememberInputSinks
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.LlmCheckRow
import ai.ciris.mobile.shared.ui.components.LocalLlmServerDiscovery
import ai.ciris.mobile.shared.ui.components.NotAnsweredBlock
import ai.ciris.mobile.shared.ui.components.askFailedText
import ai.ciris.mobile.shared.ui.components.assistantSaidText
import ai.ciris.mobile.shared.ui.components.modelTagKey
import ai.ciris.mobile.shared.ui.components.rememberLocalLlmDiscoveryState
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.rememberTextInputDriver
import ai.ciris.mobile.shared.ui.theme.SemanticColors
import ai.ciris.mobile.shared.viewmodels.AssistantSaid
import ai.ciris.mobile.shared.viewmodels.CLOUD_PROVIDERS
import ai.ciris.mobile.shared.viewmodels.CloudProviderForm
import ai.ciris.mobile.shared.viewmodels.CloudProviderToAdd
import ai.ciris.mobile.shared.viewmodels.DiscoveredLlmServer
import ai.ciris.mobile.shared.viewmodels.HostedAiOffer
import ai.ciris.mobile.shared.viewmodels.LLMSettingsViewModel
import ai.ciris.mobile.shared.viewmodels.LlmAdapterItem
import ai.ciris.mobile.shared.viewmodels.LlmPart
import ai.ciris.mobile.shared.viewmodels.LlmRead
import ai.ciris.mobile.shared.viewmodels.ModelInfo
import ai.ciris.mobile.shared.viewmodels.SettingsViewModel
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.onDeviceNotYet
import ai.ciris.mobile.shared.viewmodels.stateWord
import ai.ciris.mobile.shared.ui.components.LLM_ON_DEVICE_NOT_YET_TAG
import ai.ciris.mobile.shared.ui.components.OnDeviceNotYetNote
import ai.ciris.mobile.shared.ui.components.llmProviderRows
import ai.ciris.mobile.shared.ui.components.showsOnDeviceNote
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import ai.ciris.mobile.shared.ui.icons.*
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.nav.LocalIsCompactWindow
import ai.ciris.mobile.shared.ui.primitives.saysChosen
import ai.ciris.mobile.shared.ui.primitives.OutlinedTextField
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar

/**
 * LLM Settings screen for comprehensive LLMBus configuration (CSD-021).
 *
 * Card-based collapsible sections following the FSD pattern:
 * 1. Status Overview - Always visible real-time metrics
 * 2. Adapters - the ones that bring a model
 * 3. Providers - Multi-provider management with priority
 * 4. Add Provider - on this device, a server on the network, a cloud provider
 * 5. Advanced Settings - Distribution strategy, circuit breakers, hosted AI
 * 6. Authentication - CIRIS JWT token info
 *
 * Every section is drawn whatever was answered, and each says itself how its own read stands: a value is drawn only from
 * an answer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LLMSettingsScreen(
    viewModel: SettingsViewModel,
    llmViewModel: LLMSettingsViewModel,
    apiClient: CIRISApiClient,
    secureStorage: ai.ciris.mobile.shared.platform.SecureStorage,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The AI configuration, from SettingsViewModel
    val configLoading by viewModel.isLoading.collectAsState()
    val config by viewModel.llmConfig.collectAsState()
    val configFailure by viewModel.configFailure.collectAsState()

    // The bus, the adapters, the providers and hosted AI, from LLMSettingsViewModel
    val bus by llmViewModel.busRead.collectAsState()
    val adapters by llmViewModel.adaptersRead.collectAsState()
    val providers by llmViewModel.providersRead.collectAsState()
    val hosted by llmViewModel.hostedRead.collectAsState()
    val offer by llmViewModel.hostedAiOffer.collectAsState()
    val busy by llmViewModel.operationInProgress.collectAsState()

    // Section expansion state from LLMSettingsViewModel
    val adaptersExpanded by llmViewModel.adaptersExpanded.collectAsState()
    val providersExpanded by llmViewModel.providersExpanded.collectAsState()
    val addProviderExpanded by llmViewModel.addProviderExpanded.collectAsState()
    val advancedExpanded by llmViewModel.advancedExpanded.collectAsState()
    var authExpanded by remember { mutableStateOf(false) }

    // On-device local inference capability
    val localInferenceCapability: LocalInferenceCapability = remember { probeLocalInferenceCapability() }
    // The page's own, so a search that is out goes on while the section it was asked in is closed.
    val discoveryState = rememberLocalLlmDiscoveryState()

    // The page is opened: nothing is read yet, and all of it is asked
    LaunchedEffect(Unit) {
        viewModel.refresh()
        llmViewModel.enter()
    }

    // Who serves the requests, once the configuration was read
    val proxy = config?.isCirisProxy

    Scaffold(
        modifier = Modifier
            .testable("card_llm_settings_page")
            .testable("state_llm_settings_config_state", configStateName(configLoading, config, configFailure)),
        topBar = {
            LlmSettingsTopBar(
                busy = busy,
                onNavigateBack = onNavigateBack,
                onRefresh = {
                    viewModel.refresh()
                    llmViewModel.loadStatus()
                },
            )
        },
        snackbarHost = { SaidLines(llmViewModel) }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .testableVerticalScroll()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ConfigStateBlock(loading = configLoading, failure = configFailure)

            // Section 1: Status Overview (Always Visible). Hosted AI may have been turned off since the configuration was
            // read: then the proxy it names serves nothing.
            StatusOverviewCard(proxy = if (proxy == true) hosted.answer() else proxy, bus = bus)

            // Section 2: Adapters (Collapsible)
            CollapsibleSection(
                title = localizedString("mobile.nav_adapters"),
                subtitle = adapters.answer()?.let { localizedString("mobile.adapter_loaded_count", "count", it.size.toString()) },
                icon = CIRISMaterialIcons.Filled.Extension,
                expanded = adaptersExpanded,
                onToggle = { llmViewModel.toggleAdaptersExpanded() },
                cardTag = "card_llm_settings_adapters_section",
                toggleTag = "btn_llm_settings_toggle_adapters"
            ) {
                AdaptersContent(read = adapters, busy = busy, llmViewModel = llmViewModel)
            }

            // Section 3: Providers (Collapsible)
            CollapsibleSection(
                title = localizedString("mobile.llm_settings_providers"),
                subtitle = providers.answer()?.let { list -> healthyOf(list.count { it.healthy }, list.size) },
                icon = CIRISIcons.settings,
                expanded = providersExpanded,
                onToggle = { llmViewModel.toggleProvidersExpanded() },
                cardTag = "card_llm_settings_providers_section",
                toggleTag = "btn_llm_settings_toggle_providers"
            ) {
                // Show registered providers with full CRUD
                RegisteredProvidersContent(
                    read = providers,
                    proxy = proxy,
                    hosted = hosted,
                    offer = offer,
                    busy = busy,
                    llmViewModel = llmViewModel
                )
            }

            // Section 4: Add Provider (Collapsible)
            val found = discoveryState.discoveredServers.size
            CollapsibleSection(
                title = localizedString("mobile.llm_add_provider"),
                subtitle = if (found > 0) localizedString("mobile.llm_settings_local_detected", "count", found.toString())
                    else localizedString("mobile.setup_agent_own_cost"),
                icon = CIRISIcons.add,
                expanded = addProviderExpanded,
                onToggle = { llmViewModel.toggleAddProviderExpanded() },
                cardTag = "card_llm_settings_add_section",
                toggleTag = "btn_llm_settings_toggle_add"
            ) {
                AddProviderContent(
                    llmViewModel = llmViewModel,
                    apiClient = apiClient,
                    localInferenceCapability = localInferenceCapability,
                    discoveryState = discoveryState,
                    busy = busy
                )
            }

            // Section 5: Advanced Settings (Collapsible)
            CollapsibleSection(
                title = localizedString("mobile.llm_settings_advanced"),
                subtitle = bus.answer()?.let { localizedString(strategyKey(it.distributionStrategy)) },
                icon = CIRISMaterialIcons.Filled.Tune,
                expanded = advancedExpanded,
                onToggle = { llmViewModel.toggleAdvancedExpanded() },
                cardTag = "card_llm_settings_advanced_section",
                toggleTag = "btn_llm_settings_toggle_advanced"
            ) {
                AdvancedSettingsContent(
                    bus = bus,
                    providers = providers,
                    proxy = proxy,
                    hosted = hosted,
                    offer = offer,
                    busy = busy,
                    llmViewModel = llmViewModel
                )
            }

            // Section 6: Authentication (Collapsible)
            CollapsibleSection(
                title = localizedString("mobile.llm_settings_auth"),
                // SAY WHICH TOKEN THIS ACTUALLY IS.
                //
                // This asserted "CIRIS Access Token" unconditionally. On a
                // BYOK agent signed in with a username and password there is
                // no CIRIS access token anywhere — the value is a local
                // session bearer (`sess:wa-…`) and the LLM is reached with
                // the user's own provider key. A user reading this screen
                // reasonably concluded he was on CIRIS Services and had
                // never agreed to it.
                subtitle = when (proxy) {
                    true -> localizedString("mobile.settings_ciris_access_token")
                    false -> localizedString("mobile.settings_auth_local_session")
                    // The configuration was not read: which of the two it is isn't known.
                    null -> localizedString("mobile.settings_authentication_unknown")
                },
                icon = CIRISIcons.person,
                expanded = authExpanded,
                onToggle = { authExpanded = !authExpanded },
                cardTag = "card_llm_settings_auth"
            ) {
                AuthenticationContent(
                    secureStorage = secureStorage,
                    proxy = proxy,
                )
            }
        }
    }

    RemoveQuestions(llmViewModel)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LlmSettingsTopBar(busy: Boolean, onNavigateBack: () -> Unit, onRefresh: () -> Unit) {
    ScreenTopBar(
        title = { Text(localizedString("mobile.llm_settings_title")) },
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
            // A write is out. The page takes one at a time, and this says why its buttons are off meanwhile.
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                    text = localizedString("mobile.files_act_working"),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
            // On at any time (CSD-021 `refresh`): what is still being read is let go, and asked again.
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testableWithHandler("btn_llm_settings_refresh") { onRefresh() }
            ) {
                Icon(
                    imageVector = CIRISIcons.refresh,
                    contentDescription = localizedString("mobile.settings_refresh")
                )
            }
        }
    )
}

/** What the last write of each part came to, for as long as its line stays (LLMSettingsViewModel.SAID_FOR_MS). */
@Composable
private fun SaidLines(llmViewModel: LLMSettingsViewModel) {
    val said by llmViewModel.said.collectAsState()
    Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        SaidLine(said[LlmPart.SECTIONS], tag = "txt_llm_settings_said_line")
        SaidLine(said[LlmPart.ADD], tag = "txt_llm_settings_add_said_line")
        SaidLine(said[LlmPart.ADVANCED], tag = "txt_llm_settings_adv_said_line")
    }
}

@Composable
private fun SaidLine(said: AssistantSaid?, tag: String) {
    if (said == null) return
    val line = assistantSaidText(said)
    Snackbar(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).testable(tag, line)) { Text(line) }
}

/** How the AI configuration's read stands, by CSD-021's words. */
private fun configStateName(loading: Boolean, config: LlmConfigData?, failure: ReadFailure?): String = when {
    loading -> "loading"
    failure != null -> "error"
    config != null -> "populated"
    else -> "idle"
}

/** The AI configuration's own read, while it is out and when it gave nothing. What it answered is drawn where it belongs. */
@Composable
private fun ConfigStateBlock(loading: Boolean, failure: ReadFailure?) {
    if (loading) {
        StateBlock(ListState.Loading, tag = "state_llm_settings_config_state__loading", inline = true)
    } else if (failure != null) {
        NotAnsweredBlock(failure, tag = "state_llm_settings_config_state__error")
    }
}

/** The adapter or the provider whose removal is being asked about: neither goes at a tap (CSD-021, CIRISClient#690). */
@Composable
private fun RemoveQuestions(llmViewModel: LLMSettingsViewModel) {
    val adapter by llmViewModel.adapterPendingRemoval.collectAsState()
    val provider by llmViewModel.providerPendingDelete.collectAsState()

    adapter?.let { asked ->
        ConfirmSheet(
            title = localizedString("mobile.adapter_remove_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.adapter_remove_fact_adapter"), "${asked.adapterType} · ${asked.adapterId}"),
                ConfirmFact(localizedString("mobile.adapter_remove_fact_what"), localizedString("mobile.adapter_remove_what", mapOf("name" to asked.adapterId))),
                ConfirmFact(localizedString("mobile.adapter_remove_fact_who"), localizedString("mobile.adapter_remove_who_signs")),
            ),
            confirmLabel = localizedString("mobile.common_remove"),
            onConfirm = { llmViewModel.confirmRemoveAdapter() },
            onDismiss = { llmViewModel.cancelRemoveAdapter() },
            destructive = true,
            tagPrefix = "llm_settings_remove_adapter_sheet",
        )
    }
    provider?.let { name ->
        ConfirmSheet(
            title = localizedString("mobile.llm_remove_provider"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.common_provider"), name),
                ConfirmFact(localizedString("mobile.skill_remove_fact_effect"), localizedString(removalEffectKey(name), mapOf("name" to name))),
                ConfirmFact(localizedString("mobile.skill_remove_fact_actor"), localizedString("mobile.skill_remove_actor")),
            ),
            confirmLabel = localizedString("mobile.common_remove"),
            onConfirm = { llmViewModel.confirmDeleteProvider() },
            onDismiss = { llmViewModel.cancelDeleteProvider() },
            destructive = true,
            tagPrefix = "llm_settings_remove_provider_sheet",
        )
    }
}

/**
 * What removing the provider [name] does, by what the AI assistant does with it (persistence/llm_providers.py). The one
 * that setup made is `<provider>_primary`, and it is built from the AI assistant's settings file at every start. For
 * `local_primary` the file loses the model and the stand-in for a key, but keeps a key that a person typed; for any other
 * it loses nothing.
 */
private fun removalEffectKey(name: String): String = when {
    name == "local_primary" -> "mobile.llm_remove_provider_effect_local"
    name.endsWith("_primary") -> "mobile.llm_remove_provider_effect_kept"
    else -> "mobile.llm_remove_provider_effect"
}

// ============================================================================
// Section 1: Status Overview
// ============================================================================

@Composable
private fun StatusOverviewCard(
    /** Whether the AI assistant is set to CIRIS's proxy and may use it; null until both were read. */
    proxy: Boolean?,
    bus: LlmRead<LlmBusStatus>
) {
    Card(
        modifier = Modifier.fillMaxWidth().testable("card_llm_settings_overview"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .testable("state_llm_settings_status", bus.stateWord())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = CIRISMaterialIcons.Filled.Analytics,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = localizedString("mobile.llm_settings_status"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f)
            )

            if (proxy != null) {
                val mode = localizedString(if (proxy) "mobile.settings_mode_proxy" else "mobile.settings_mode_byok")
                StatusItem(
                    label = localizedString("mobile.settings_mode"),
                    value = mode,
                    modifier = Modifier.testable("txt_llm_settings_mode_line", mode)
                )
            }
            when (bus) {
                LlmRead.Idle -> {}
                LlmRead.Loading -> StateBlock(ListState.Loading, tag = "state_llm_settings_status__loading", inline = true)
                is LlmRead.Failed -> NotAnsweredBlock(bus.failure, tag = "state_llm_settings_status__error")
                is LlmRead.Ok -> BusFigures(bus.value)
            }
        }
    }
}

/** What the bus answered about itself. An average, or a rate, of no requests at all is no reading; nor is a number left out. */
@Composable
private fun BusFigures(bus: LlmBusStatus) {
    val noneAsked = bus.totalRequests == 0
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatusItem(
            label = localizedString("mobile.llm_settings_providers"),
            value = if (bus.providersAvailable == null || bus.providersTotal == null) NOT_READ else healthyOf(bus.providersAvailable, bus.providersTotal),
            modifier = Modifier.weight(1f)
        )
        StatusItem(
            label = localizedString("mobile.llm_pick_how"),
            value = localizedString(strategyKey(bus.distributionStrategy)),
            modifier = Modifier.weight(1f)
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatusItem(
            label = localizedString("mobile.llm_average_time"),
            value = if (noneAsked || bus.averageLatencyMs == null) NOT_READ else "${bus.averageLatencyMs.toInt()} ms",
            modifier = Modifier.weight(1f)
        )
        StatusItem(
            label = localizedString("mobile.llm_error_rate"),
            value = if (noneAsked || bus.errorRate == null) NOT_READ else "${((bus.errorRate * 1000).toInt() / 10.0)}%",
            modifier = Modifier.weight(1f)
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatusItem(
            label = localizedString("mobile.system_uptime"),
            value = if (bus.uptimeSeconds == null) NOT_READ else shortTime(bus.uptimeSeconds.toLong()),
            modifier = Modifier.weight(1f)
        )
        Box(modifier = Modifier.weight(1f)) {
            val allHealthy = bus.allCircuitBreakersHealthy
            if (allHealthy != null && (bus.providersTotal ?: 0) > 0) BreakersChip(bus, allHealthy)
        }
    }
}

/** Whether the bus holds any provider back: how many are paused, or that one is being tried again. */
@Composable
private fun BreakersChip(bus: LlmBusStatus, allHealthy: Boolean) {
    val semantic = SemanticColors.Default
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (allHealthy) semantic.surfaceSuccess else semantic.surfaceWarning
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (allHealthy) CIRISIcons.checkCircle else CIRISIcons.warning,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (allHealthy) semantic.onSuccess else semantic.onWarning
            )
            Text(
                text = when {
                    allHealthy -> localizedString("mobile.llm_circuit_closed")
                    (bus.circuitBreakersOpen ?: 0) > 0 -> localizedString("mobile.llm_paused_count", "count", bus.circuitBreakersOpen.toString())
                    else -> localizedString("mobile.llm_circuit_half_open")
                },
                fontSize = 11.sp,
                color = if (allHealthy) semantic.onSuccess else semantic.onWarning
            )
        }
    }
}

@Composable
private fun StatusItem(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun healthyOf(healthy: Int, all: Int): String =
    localizedString("mobile.llm_healthy_of", mapOf("count" to healthy.toString(), "total" to all.toString()))

/** The bundle's name for how the bus picks a provider. */
private fun strategyKey(strategy: DistributionStrategy): String = when (strategy) {
    DistributionStrategy.LATENCY_BASED -> "mobile.llm_distribution_latency"
    DistributionStrategy.ROUND_ROBIN -> "mobile.llm_distribution_round_robin"
    DistributionStrategy.RANDOM -> "mobile.llm_distribution_random"
    DistributionStrategy.LEAST_LOADED -> "mobile.llm_distribution_least_loaded"
}

/** The bundle's word for a provider's priority: what the AI assistant keeps of it, and doesn't follow (CSD-021 §2.2). */
private fun priorityKey(priority: ProviderPriority): String = when (priority) {
    ProviderPriority.CRITICAL -> "mobile.llm_priority_critical"
    ProviderPriority.HIGH -> "mobile.llm_order_primary"
    ProviderPriority.NORMAL -> "mobile.llm_order_standard"
    ProviderPriority.LOW -> "mobile.llm_order_backup"
    ProviderPriority.FALLBACK -> "mobile.llm_order_last"
}

/** The bundle's word for how a provider is, as the AI assistant answered it. */
private fun providerStateKey(provider: LlmProviderStatus): String = when {
    !provider.enabled -> "mobile.common_disabled"
    provider.circuitBreaker.state == CircuitBreakerState.OPEN -> "mobile.llm_paused_after_errors"
    provider.circuitBreaker.state == CircuitBreakerState.HALF_OPEN -> "mobile.llm_circuit_half_open"
    provider.metrics.isRateLimited -> "mobile.llm_request_limit"
    provider.healthy -> "mobile.llm_circuit_closed"
    else -> "mobile.services_unhealthy"
}

// ============================================================================
// Section 2: Adapters Content
// ============================================================================

/**
 * Shows LLM-capable adapters with reload/remove CRUD operations.
 */
@Composable
private fun AdaptersContent(
    read: LlmRead<List<LlmAdapterItem>>,
    busy: Boolean,
    llmViewModel: LLMSettingsViewModel
) {
    Column(
        modifier = Modifier.fillMaxWidth().testable("state_llm_settings_adapters_state", read.stateWord()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (read) {
            LlmRead.Idle -> {}
            LlmRead.Loading -> StateBlock(ListState.Loading, tag = "state_llm_settings_adapters_state__loading", inline = true)
            is LlmRead.Failed -> NotAnsweredBlock(read.failure, tag = "state_llm_settings_adapters_state__error")
            is LlmRead.Ok -> {
                if (read.value.isEmpty()) {
                    StateBlock(ListState.Empty(localizedString("mobile.llm_adapters_none")), tag = "state_llm_settings_adapters_state__empty", inline = true)
                }
                read.value.forEach { adapter -> AdapterRow(adapter, busy, llmViewModel) }
            }
        }
    }
}

@Composable
private fun AdapterRow(adapter: LlmAdapterItem, busy: Boolean, llmViewModel: LLMSettingsViewModel) {
    val semantic = SemanticColors.Default
    Card(
        modifier = Modifier.fillMaxWidth().testable("row_llm_settings_adapter.${adapter.adapterId}", adapter.adapterId),
        colors = CardDefaults.cardColors(
            containerColor = if (adapter.isRunning)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else
                semantic.surfaceError.copy(alpha = 0.3f)
        ),
        border = BorderStroke(
            1.dp,
            if (adapter.isRunning)
                MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            else
                semantic.error.copy(alpha = 0.3f)
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (adapter.isRunning) CIRISIcons.checkCircle else CIRISMaterialIcons.Filled.Error,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (adapter.isRunning) semantic.success else semantic.error
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = adapter.adapterId,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = adapter.adapterType,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }

                // Status badge
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (adapter.isRunning)
                        semantic.surfaceSuccess
                    else
                        semantic.surfaceError
                ) {
                    Text(
                        text = localizedString(if (adapter.isRunning) "mobile.users_active" else "mobile.users_inactive"),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (adapter.isRunning) semantic.onSuccess else semantic.onError,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // Action buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { llmViewModel.reloadAdapter(adapter.adapterId) },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                        .testableWithHandler("btn_llm_settings_reload.${adapter.adapterId}", enabled = !busy) {
                            llmViewModel.reloadAdapter(adapter.adapterId)
                        },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = CIRISIcons.refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(localizedString("mobile.adapter_reload"), fontSize = 12.sp)
                }

                // Only show Remove for non-essential adapters
                if (adapter.adapterType !in listOf("api")) {
                    OutlinedButton(
                        onClick = { llmViewModel.requestRemoveAdapter(adapter) },
                        enabled = !busy,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = semantic.error
                        ),
                        modifier = Modifier.weight(1f)
                            .testableWithHandler("btn_llm_settings_remove_adapter.${adapter.adapterId}", enabled = !busy) {
                                llmViewModel.requestRemoveAdapter(adapter)
                            },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = CIRISIcons.delete,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(localizedString("mobile.common_remove"), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

// ============================================================================
// Collapsible Section Component
// ============================================================================

@Composable
private fun CollapsibleSection(
    title: String,
    /** What the section holds, in a few words; null while it was not answered. */
    subtitle: String?,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    cardTag: String,
    toggleTag: String? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testable(cardTag, title),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column {
            // Header (always visible, clickable to expand)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .then(if (toggleTag != null) Modifier.testableWithHandler(toggleTag) { onToggle() } else Modifier)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium
                        )
                        if (subtitle != null) Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) CIRISIcons.arrowUp else CIRISIcons.arrowDown,
                    contentDescription = localizedString(if (expanded) "mobile.common_collapse" else "mobile.common_expand"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Expandable content
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                ) {
                    HorizontalDivider(
                        modifier = Modifier.padding(bottom = 12.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                    )
                    content()
                }
            }
        }
    }
}

// ============================================================================
// Section 2: Providers Content
// ============================================================================

/**
 * Shows all registered LLM providers from the LLMBus.
 * This is shown in both CIRIS Proxy mode and BYOK mode.
 */
@Composable
private fun RegisteredProvidersContent(
    read: LlmRead<List<LlmProviderStatus>>,
    proxy: Boolean?,
    hosted: LlmRead<Boolean>,
    offer: HostedAiOffer,
    busy: Boolean,
    llmViewModel: LLMSettingsViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Every request goes through CIRIS only while no other provider is there: the bus picks among all of them
        val all = read.answer().orEmpty()
        if (proxy == true && all.isNotEmpty() && all.all { it.isHosted() }) UsingProxyLine()

        // Show all registered providers
        Column(
            modifier = Modifier.fillMaxWidth().testable("state_llm_settings_providers_state", read.stateWord()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (read) {
                LlmRead.Idle -> {}
                LlmRead.Loading -> StateBlock(ListState.Loading, tag = "state_llm_settings_providers_state__loading", inline = true)
                is LlmRead.Failed -> NotAnsweredBlock(read.failure, tag = "state_llm_settings_providers_state__error")
                is LlmRead.Ok -> {
                    if (read.value.isEmpty()) {
                        StateBlock(ListState.Empty(localizedString("mobile.llm_providers_none")), tag = "state_llm_settings_providers_state__empty", inline = true)
                    }
                    read.value.forEach { provider -> ProviderRow(provider, busy, llmViewModel) }
                }
            }
        }

        // CIRIS hosted AI, while it serves the requests
        if (proxy == true) {
            HostedAiCard(
                hosted = hosted,
                providers = read.answer(),
                offer = offer,
                busy = busy,
                onDisable = { llmViewModel.disableCirisServices(LlmPart.SECTIONS) },
                onEnable = { llmViewModel.enableCirisServices(LlmPart.SECTIONS) }
            )
        }
    }
}

@Composable
private fun UsingProxyLine() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = CIRISIcons.check,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Column {
            Text(
                text = localizedString("mobile.settings_using_proxy"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            val proxyLine = localizedString("mobile.settings_proxy_desc")
            Text(
                text = proxyLine,
                modifier = Modifier.testable("txt_llm_settings_proxy_line", proxyLine),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
private fun ProviderRow(provider: LlmProviderStatus, busy: Boolean, llmViewModel: LLMSettingsViewModel) {
    val semantic = SemanticColors.Default
    Card(
        modifier = Modifier.fillMaxWidth().testable("row_llm_settings_provider.${provider.name}", provider.name),
        colors = CardDefaults.cardColors(
            containerColor = if (provider.healthy)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else
                semantic.surfaceError.copy(alpha = 0.3f)
        ),
        border = if (provider.healthy)
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
        else
            BorderStroke(1.dp, semantic.error.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                // Health indicator
                Icon(
                    imageVector = if (provider.healthy) CIRISIcons.checkCircle else CIRISMaterialIcons.Filled.Error,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (provider.healthy) semantic.success else semantic.error
                )
                Column {
                    Text(
                        text = provider.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = localizedString(providerStateKey(provider)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                    // Show metrics summary
                    val metrics = provider.metrics
                    if (metrics.totalRequests > 0) {
                        Text(
                            text = localizedString(
                                "mobile.llm_requests_average",
                                mapOf("count" to metrics.totalRequests.toString(), "ms" to metrics.averageLatencyMs.toInt().toString()),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }

            // Every provider is asked about first: its key is not kept here (CSD-021 `remove_provider`)
            IconButton(
                onClick = { llmViewModel.requestDeleteProvider(provider.name) },
                enabled = !busy,
                modifier = Modifier
                    .testableWithHandler("btn_llm_settings_remove_provider.${provider.name}", enabled = !busy) {
                        llmViewModel.requestDeleteProvider(provider.name)
                    }
            ) {
                Icon(
                    imageVector = CIRISIcons.delete,
                    contentDescription = localizedString("mobile.llm_remove_provider"),
                    tint = semantic.error,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Card for turning CIRIS hosted AI off and on: what it says and what it offers is from an answer of its own status, and
 * from nothing else.
 */
@Composable
private fun HostedAiCard(
    hosted: LlmRead<Boolean>,
    providers: List<LlmProviderStatus>?,
    offer: HostedAiOffer,
    busy: Boolean,
    onDisable: () -> Unit,
    onEnable: () -> Unit
) {
    val semantic = SemanticColors.Default
    val allowed = hosted.answer()

    Card(
        modifier = Modifier.fillMaxWidth().testable("card_llm_settings_hosted_card"),
        colors = CardDefaults.cardColors(
            containerColor = if (allowed == true)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        border = BorderStroke(
            1.dp,
            if (allowed == true) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (allowed != null) {
                    Icon(
                        imageVector = if (allowed) CIRISIcons.checkCircle else CIRISMaterialIcons.Filled.Cancel,
                        contentDescription = null,
                        tint = if (allowed) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = localizedString("mobile.setup_agent_hosted"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
            }
            if (allowed == null) HostedNotAnswered(hosted)
            else HostedAiAnswer(allowed, hostedStateKey(allowed, proxy = true, providers), offer, busy, onDisable, onEnable)
        }
    }
}

/** What the hosted card says and offers once its status was answered. */
@Composable
private fun HostedAiAnswer(
    allowed: Boolean,
    stateKey: String,
    offer: HostedAiOffer,
    busy: Boolean,
    onDisable: () -> Unit,
    onEnable: () -> Unit
) {
    val hostedLine = localizedString(stateKey)
    Text(
        text = hostedLine,
        modifier = Modifier.testable("txt_llm_settings_hosted_card_state", hostedLine),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    HostedOffLine()

    if (allowed) {
        OutlinedButton(
            onClick = onDisable,
            enabled = !busy,
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            ),
            modifier = Modifier.fillMaxWidth().testableWithHandler("btn_llm_settings_hosted_off_card", enabled = !busy) { onDisable() }
        ) {
            Icon(
                imageVector = CIRISMaterialIcons.Filled.PowerOff,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(localizedString("mobile.llm_disable"))
        }
    } else if (offer == HostedAiOffer.LOCAL_OWNER) {
        HostedAiNeedsProviderLine(tag = "txt_llm_settings_needs_provider_card")
    } else if (offer == HostedAiOffer.OFFERED) {
        // The agent serves enable as well as disable; there is no
        // reason to send anyone through a factory reset (CSD-021 §6.4).
        OutlinedButton(
            onClick = onEnable,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().testableWithHandler("btn_llm_settings_hosted_on_card", enabled = !busy) { onEnable() }
        ) {
            Icon(
                imageVector = CIRISIcons.checkCircle,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(localizedString("mobile.llm_settings_enable_ciris_services"))
        }
    }
}

/** Whether hosted AI is on was not answered yet, or not at all: said in place of a word for it. */
@Composable
private fun HostedNotAnswered(hosted: LlmRead<Boolean>) {
    when (hosted) {
        LlmRead.Loading -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        is LlmRead.Failed -> Text(
            text = localizedString("mobile.state_read_failed"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
        else -> {}
    }
}

/** What hosted AI being off means for the person's AI assistant. */
@Composable
private fun HostedOffLine() {
    Text(
        text = localizedString("mobile.llm_hosted_off_means"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    )
}

/**
 * Hosted AI is absent for an owner who signs in locally, and this one sentence says why
 * (CIRISClient#389). The wizard's agent step says the same words.
 */
@Composable
private fun HostedAiNeedsProviderLine(tag: String) {
    val line = localizedString("mobile.setup_agent_hosted_absent")
    Text(
        text = line,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testable(tag, line),
    )
}

/**
 * Card for adding a cloud provider: which one, the person's key for it, and a model off the list that the check of the
 * key brings. What it holds is [CloudProviderForm]'s.
 */
@Composable
private fun AddProviderCardCloud(form: CloudProviderForm, busy: Boolean, onAdd: (CloudProviderToAdd) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().testable("card_llm_settings_cloud_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testableClickable("btn_llm_settings_cloud_toggle") { form.toggle() }
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = CIRISIcons.add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = localizedString("mobile.setup_agent_other_provider"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (form.isOpen) CIRISMaterialIcons.Filled.ExpandLess else CIRISMaterialIcons.Filled.ExpandMore,
                contentDescription = localizedString(if (form.isOpen) "mobile.common_collapse" else "mobile.common_expand"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (form.isOpen) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CloudProviderMenu(form)
                CloudKeyField(form)
                CloudCheckPart(form)
                if (form.models.isNotEmpty()) CloudModelMenu(form)
                if (form.key.isNotBlank()) AddCloudButton(form, busy, onAdd)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloudProviderMenu(form: CloudProviderForm) {
    var expanded by remember { mutableStateOf(false) }
    // A flow opens the list with a press, or writes the id of a provider on it.
    rememberTextInputDriver("opt_llm_settings_cloud_type", form.provider.id) { typed -> form.pickProvider(typed) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value = form.provider.name,
            onValueChange = {},
            readOnly = true,
            label = { Text(localizedString("mobile.common_provider")) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
                .testableWithHandler("opt_llm_settings_cloud_type") { expanded = !expanded }
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            CLOUD_PROVIDERS.forEach { provider ->
                val id = provider.id
                val pick = {
                    form.pickProvider(id)
                    expanded = false
                }
                DropdownMenuItem(
                    text = { Text(provider.name) },
                    onClick = pick,
                    modifier = Modifier.testableWithHandler("opt_llm_settings_cloud_type.$id") { pick() }
                )
            }
        }
    }
}

/** The person's key. A secret: typed into, never read back. */
@Composable
private fun CloudKeyField(form: CloudProviderForm) {
    var shown by remember { mutableStateOf(false) }
    rememberInputSinks("input_llm_settings_cloud_key", sensitive = true)
    rememberTextInputDriver("input_llm_settings_cloud_key", form.key, onValueChange = { form.typeKey(it) })
    OutlinedTextField(
        value = form.key,
        onValueChange = { form.typeKey(it) },
        label = { Text(localizedString("mobile.settings_api_key")) },
        placeholder = { Text("sk-...") },
        supportingText = if (form.key.isBlank()) {
            { Text(localizedString("mobile.llm_check_key_needed")) }
        } else null,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    imageVector = if (shown) CIRISMaterialIcons.Filled.VisibilityOff else CIRISMaterialIcons.Filled.Visibility,
                    contentDescription = localizedString(if (shown) "mobile.settings_hide" else "mobile.settings_show")
                )
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .testable("input_llm_settings_cloud_key")
    )
}

/** Check Key & Fetch Models, that it is out, and what came of it: its own failure, or what the provider said. */
@Composable
private fun CloudCheckPart(form: CloudProviderForm) {
    if (form.canCheck) {
        OutlinedButton(
            onClick = { form.runCheck() },
            modifier = Modifier
                .fillMaxWidth()
                .testableWithHandler("btn_llm_settings_check") { form.runCheck() }
        ) {
            Icon(
                imageVector = CIRISIcons.search,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            // It checks the key as well as listing models now, and
            // the label should not undersell that: a user who reads
            // "fetch models" does not expect a credential verdict.
            Text(localizedString("mobile.llm_check_button"))
        }
    }
    when (val check = form.check) {
        LlmRead.Idle -> {}
        LlmRead.Loading -> {
            val waiting = localizedString("mobile.setup_agent_models_loading")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testable("txt_llm_settings_check_wait", waiting)
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Text(waiting, style = MaterialTheme.typography.bodySmall)
            }
        }
        is LlmRead.Failed -> {
            val line = askFailedText(check.failure)
            Text(
                text = line,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testable("txt_llm_settings_check_failed", line).padding(vertical = 4.dp)
            )
        }
        // The key and the models apart: a key that is good with a provider that lists nothing is a real case.
        is LlmRead.Ok -> Column(
            modifier = Modifier.fillMaxWidth().testable("txt_llm_settings_check_result", check.value.modelsWord()),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LlmCheckRow(state = check.value.key, messageKey = check.value.keyMessage)
            LlmCheckRow(state = check.value.models, messageKey = check.value.modelsMessage)
        }
    }
}

/** What the check says of the models, by CSD-021's words (`check.models`). */
private fun LlmConfigCheck.modelsWord(): String = when (models) {
    CheckState.OK -> "live"
    CheckState.DEGRADED -> "cached"
    else -> "none"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloudModelMenu(form: CloudProviderForm) {
    var expanded by remember { mutableStateOf(false) }
    rememberTextInputDriver("opt_llm_settings_cloud_model", form.model.orEmpty()) { typed -> form.pickModel(typed) }
    val picked = form.models.find { it.id == form.model }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value = picked?.displayName ?: localizedString("mobile.settings_select_model"),
            onValueChange = {},
            readOnly = true,
            label = { Text(localizedString("mobile.settings_model")) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (picked?.cirisRecommended == true) {
                        Icon(CIRISIcons.star, contentDescription = localizedString("mobile.choice_recommended"), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    }
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
                .testableWithHandler("opt_llm_settings_cloud_model") { expanded = !expanded }
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            // Sort: recommended first, then compatible, then others
            val sortedModels = form.models.sortedByDescending {
                when {
                    it.cirisRecommended -> 2
                    it.cirisCompatible -> 1
                    else -> 0
                }
            }
            sortedModels.forEach { model ->
                val key = modelTagKey(model.id)
                val pick = {
                    form.pickModel(model.id)
                    expanded = false
                }
                DropdownMenuItem(
                    text = { CloudModelRow(model) },
                    onClick = pick,
                    modifier = Modifier.testableWithHandler("opt_llm_settings_cloud_model.$key") { pick() }
                )
            }
        }
    }
}

@Composable
private fun CloudModelRow(model: ModelInfo) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = model.displayName,
            fontWeight = if (model.cirisRecommended) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (model.cirisRecommended) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    localizedString("mobile.choice_recommended"),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/** Add, on only with a model picked: the AI assistant refuses a provider that names none (CSD-021 `add_cloud`). */
@Composable
private fun AddCloudButton(form: CloudProviderForm, busy: Boolean, onAdd: (CloudProviderToAdd) -> Unit) {
    val ready = form.model != null && !busy
    val add: () -> Unit = { form.take()?.let(onAdd) }
    Button(
        onClick = add,
        enabled = ready,
        modifier = Modifier
            .fillMaxWidth()
            .testableWithHandler("btn_llm_settings_add_cloud", enabled = ready) { add() }
    ) {
        Icon(
            imageVector = CIRISIcons.add,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(localizedString("mobile.llm_add_provider"))
    }
    if (!ready) {
        val reason = localizedString(if (form.model == null) "mobile.settings_select_model" else "mobile.files_act_working")
        Text(
            text = reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("btn_llm_settings_add_cloud__reason", reason)
        )
    }
}

@Composable
private fun CirisProxyContent() {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Proxy benefits
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = CIRISIcons.check,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Column {
                Text(
                    text = localizedString("mobile.settings_using_proxy"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = localizedString("mobile.settings_proxy_desc"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
        }

        // Benefits list
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BenefitItem(localizedString("mobile.settings_benefit_signin_is_key"))
            BenefitItem(localizedString("mobile.settings_benefit_model_routing"))
            BenefitItem(localizedString("mobile.settings_benefit_rate_limiting"))
            BenefitItem(localizedString("mobile.settings_benefit_failover"))
        }
    }
}

@Composable
private fun BenefitItem(text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "•",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProvidersContent(
    viewModel: SettingsViewModel,
    llmProvider: String,
    llmModel: String,
    llmBaseUrl: String,
    apiKey: String,
    apiKeyMasked: String,
    availableModels: List<String>,
    discoveredServers: List<DiscoveredLlmServer>,
    selectedServer: DiscoveredLlmServer?,
    isDiscovering: Boolean,
    showApiKey: Boolean,
    isEditing: Boolean,
    isSaving: Boolean,
    llmConfig: ai.ciris.mobile.shared.api.LlmConfigData?,
    onShowApiKeyChange: (Boolean) -> Unit,
    onEditingChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Primary Provider Card
        ProviderCard(
            title = localizedString("mobile.settings_primary_provider"),
            priority = localizedString("mobile.llm_priority_high"),
            provider = viewModel.getProviderDisplayName(llmProvider),
            model = llmModel,
            isActive = true
        )

        // Backup Provider (if configured)
        llmConfig?.let { config ->
            if (config.backupBaseUrl != null || config.backupModel != null) {
                ProviderCard(
                    title = localizedString("mobile.settings_backup_llm"),
                    priority = localizedString("mobile.llm_priority_fallback"),
                    provider = when {
                        config.backupBaseUrl?.contains("groq") == true -> "Groq"
                        config.backupBaseUrl?.contains("together") == true -> "Together"
                        else -> "Backup"
                    },
                    model = config.backupModel ?: "-",
                    isActive = false
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
        )

        // Edit Primary Provider
        Text(
            text = localizedString("mobile.llm_edit_provider"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium
        )

        // Provider selection
        var providerExpanded by remember { mutableStateOf(false) }
        // The on-device provider stays listed, disabled with its reason, while it is closed (the owner's
        // ruling of 2026-12-13, ON_DEVICE_INFERENCE_ENABLED); the agent already on it may keep it.
        val providerRows = llmProviderRows(viewModel.availableProviders, running = llmConfig?.provider)
        val pickProvider = { key: String ->
            viewModel.onProviderChanged(key)
            providerExpanded = false
            onEditingChange(true)
        }
        rememberTextInputDriver("input_llm_provider", llmProvider) { typed ->
            if (providerRows.any { it.id == typed && it.enabled }) pickProvider(typed)
        }

        ExposedDropdownMenuBox(
            expanded = providerExpanded,
            onExpandedChange = { providerExpanded = it }
        ) {
            OutlinedTextField(
                value = viewModel.getProviderDisplayName(llmProvider),
                onValueChange = {},
                readOnly = true,
                label = { Text(localizedString("mobile.settings_llm_provider")) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = providerExpanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor()
                    .testableWithHandler("input_llm_provider") { providerExpanded = !providerExpanded }
            )

            ExposedDropdownMenu(
                expanded = providerExpanded,
                onDismissRequest = { providerExpanded = false }
            ) {
                providerRows.forEach { row ->
                    val key = row.id
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(row.label)
                                if (row.reason != null) OnDeviceNotYetNote(tag = "${LLM_ON_DEVICE_NOT_YET_TAG}.$key")
                            }
                        },
                        enabled = row.enabled,
                        onClick = { pickProvider(key) },
                        modifier = Modifier.testableClickable("menu_provider_$key", enabled = row.enabled) { pickProvider(key) }
                    )
                }
            }
        }

        // Already on the model on this device: it keeps running, and the screen says it is closed to new choices.
        if (showsOnDeviceNote(llmProvider)) OnDeviceNotYetNote()

        // Model selection (only show if not local_inference OR if a server is selected)
        if (llmProvider != "local_inference" || selectedServer != null) {
            var modelExpanded by remember { mutableStateOf(false) }
            val pickModel = { model: String ->
                viewModel.onModelChanged(model)
                modelExpanded = false
                onEditingChange(true)
            }
            rememberTextInputDriver("input_llm_model", llmModel) { typed -> if (typed in availableModels) pickModel(typed) }

            ExposedDropdownMenuBox(
                expanded = modelExpanded,
                onExpandedChange = { modelExpanded = it }
            ) {
                OutlinedTextField(
                    value = llmModel.ifEmpty { localizedString("mobile.settings_select_model") },
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(localizedString("mobile.settings_model")) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = modelExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                        .testableWithHandler("input_llm_model") { modelExpanded = !modelExpanded }
                )

                ExposedDropdownMenu(
                    expanded = modelExpanded,
                    onDismissRequest = { modelExpanded = false }
                ) {
                    availableModels.forEach { model ->
                        DropdownMenuItem(
                            text = { Text(model) },
                            onClick = { pickModel(model) }
                        )
                    }
                }
            }
        }

        // Base URL (for local/custom providers)
        if (llmProvider == "other" || llmProvider == "local" || llmProvider == "openai_compatible") {
            val onBaseUrl: (String) -> Unit = {
                viewModel.onBaseUrlChanged(it)
                onEditingChange(true)
            }
            rememberTextInputDriver("input_base_url", llmBaseUrl, onValueChange = onBaseUrl)
            OutlinedTextField(
                value = llmBaseUrl,
                onValueChange = onBaseUrl,
                label = { Text(localizedString("mobile.settings_base_url")) },
                placeholder = {
                    Text(
                        if (llmProvider == "local") "http://localhost:11434/v1"
                        else "https://api.example.com/v1"
                    )
                },
                modifier = Modifier.fillMaxWidth().testable("input_base_url", llmBaseUrl),
                singleLine = true
            )
        }

        // API Key (not for local providers)
        if (llmProvider != "local" && llmProvider != "mobile_local") {
            val shownKey = if (isEditing || showApiKey) apiKey else apiKeyMasked
            val onKey: (String) -> Unit = {
                onEditingChange(true)
                viewModel.onApiKeyChanged(it)
            }
            // A secret: typed into, never read back.
            rememberInputSinks("input_api_key", sensitive = true)
            rememberTextInputDriver("input_api_key", shownKey, onValueChange = onKey)
            OutlinedTextField(
                value = shownKey,
                onValueChange = onKey,
                label = { Text(localizedString("mobile.settings_api_key")) },
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    TextButton(
                        onClick = { onShowApiKeyChange(!showApiKey) }
                    ) {
                        Text(if (showApiKey) localizedString("mobile.settings_hide") else localizedString("mobile.settings_show"))
                    }
                },
                modifier = Modifier.fillMaxWidth().testable("input_api_key")
            )
        }

        // Save button
        Button(
            onClick = { viewModel.saveSettings() },
            enabled = !isSaving && isEditing,
            modifier = Modifier.fillMaxWidth().testableClickable("btn_save_settings", enabled = !isSaving && isEditing) { viewModel.saveSettings() }
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(if (isSaving) localizedString("mobile.settings_saving") else localizedString("mobile.settings_save"))
        }
    }
}

@Composable
private fun ProviderCard(
    title: String,
    priority: String,
    provider: String,
    model: String,
    isActive: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            else
                MaterialTheme.colorScheme.surface
        ),
        border = if (isActive)
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        else
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isActive) CIRISMaterialIcons.Filled.Circle else CIRISMaterialIcons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = if (isActive)
                        SemanticColors.Default.success
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
                Column {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = provider,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = when {
                                priority.contains("High", ignoreCase = true) -> MaterialTheme.colorScheme.primaryContainer
                                priority.contains("Fallback", ignoreCase = true) -> MaterialTheme.colorScheme.tertiaryContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer
                            }
                        ) {
                            Text(
                                text = priority.uppercase(),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = model,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
            if (isActive) {
                Icon(
                    imageVector = CIRISMaterialIcons.Filled.Speed,
                    contentDescription = "Active",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

// ============================================================================
// Section 4: Add Provider Content (3 Cards)
// ============================================================================

/**
 * Combined Add Provider section with 3 cards:
 * 1. Server (Network Discovery) - Find LLM servers on LAN
 * 2. Cloud (API Key) - Add cloud provider with API key
 * 3. Local (On-Device) - the last, as in setup: closed for now (CSD-083 section 2.3.1)
 */
@Composable
private fun AddProviderContent(
    llmViewModel: LLMSettingsViewModel,
    apiClient: CIRISApiClient,
    localInferenceCapability: LocalInferenceCapability,
    discoveryState: ai.ciris.mobile.shared.ui.components.LocalLlmDiscoveryState,
    busy: Boolean
) {
    // The section's own, so closing it lets the typed key go, and a check that is still out with it (CSD-021 `toggle_add`).
    val scope = rememberCoroutineScope()
    val cloudForm = remember(apiClient) {
        CloudProviderForm(scope) { provider, key ->
            apiClient.checkLlmConfig(provider = provider.id, apiKey = key, baseUrl = provider.baseUrl)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Card 1: Server (Network Discovery)
        AddProviderCardServer(
            llmViewModel = llmViewModel,
            apiClient = apiClient,
            localInferenceCapability = localInferenceCapability,
            discoveryState = discoveryState,
            busy = busy
        )

        // Card 2: Cloud (API Key)
        AddProviderCardCloud(form = cloudForm, busy = busy) { add ->
            llmViewModel.addCloudProvider(add.provider, add.key, add.model)
        }

        // Card 3: Local (On-Device)
        AddProviderCardLocal(localInferenceCapability = localInferenceCapability)
    }
}

/**
 * Card for adding on-device local inference.
 */
@Composable
private fun AddProviderCardLocal(localInferenceCapability: LocalInferenceCapability) {
    // Closed on a device that could: only why, and not "available" above it.
    val closed = localInferenceCapability.isReady && onDeviceNotYet() != null
    Card(
        modifier = Modifier.fillMaxWidth().testable("card_llm_settings_local_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AddCardTitle(icon = CIRISMaterialIcons.Filled.PhoneAndroid, title = localizedString("mobile.setup_agent_on_device"))
            if (!closed) Text(
                text = localizedString(
                    when {
                        localInferenceCapability.isReady -> "mobile.llm_on_device_available"
                        localInferenceCapability.isComingSoon -> "mobile.llm_on_device_coming_soon"
                        else -> "mobile.llm_on_device_not_capable"
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // On-device server start is handled by LocalLlmServerDiscovery below, and is closed while
            // ON_DEVICE_INFERENCE_ENABLED is false: the reason is drawn here.
            if (closed) {
                OnDeviceNotYetNote(tag = "txt_llm_settings_on_device_card")
            }
        }
    }
}

@Composable
private fun AddCardTitle(icon: ImageVector, title: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Card for discovering LLM servers on the network.
 */
@Composable
private fun AddProviderCardServer(
    llmViewModel: LLMSettingsViewModel,
    apiClient: CIRISApiClient,
    localInferenceCapability: LocalInferenceCapability,
    discoveryState: ai.ciris.mobile.shared.ui.components.LocalLlmDiscoveryState,
    busy: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth().testable("card_llm_settings_server_card"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AddCardTitle(icon = CIRISMaterialIcons.Filled.Wifi, title = localizedString("setup.local_llm_title"))

            // Use LocalLlmServerDiscovery for network servers. Pressing one only marks it: nothing is asked of a server
            // that was found, and no key the person gave another provider is sent to it.
            LocalLlmServerDiscovery(
                state = discoveryState,
                apiClient = apiClient,
                localInferenceCapability = localInferenceCapability,
                onAddAsProvider = { server, selectedModel ->
                    llmViewModel.addDiscoveredServerAsProvider(server, selectedModel = selectedModel)
                },
                addEnabled = !busy,
                primaryColor = MaterialTheme.colorScheme.primary,
                surfaceColor = MaterialTheme.colorScheme.surfaceVariant,
                textColor = MaterialTheme.colorScheme.onSurface,
                secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ============================================================================
// Local Servers Content (Legacy - kept for reference)
// ============================================================================

@Composable
private fun LocalServersContent(
    viewModel: SettingsViewModel,
    llmViewModel: LLMSettingsViewModel,
    apiClient: CIRISApiClient,
    discoveredServers: List<DiscoveredLlmServer>,
    selectedServer: DiscoveredLlmServer?,
    isDiscovering: Boolean,
    localInferenceCapability: LocalInferenceCapability,
    discoveryState: ai.ciris.mobile.shared.ui.components.LocalLlmDiscoveryState,
    onEditingChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // On-device capability info
        if (localInferenceCapability.isReady) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = SemanticColors.Default.surfaceSuccess.copy(alpha = 0.3f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = CIRISIcons.checkCircle,
                        contentDescription = null,
                        tint = SemanticColors.Default.success,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localizedString("mobile.llm_on_device_capable"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = SemanticColors.Default.success
                        )
                        Text(
                            text = localInferenceCapability.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = localizedString("mobile.llm_local_inference_performance_warning"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            fontSize = 11.sp,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                        )
                    }
                }
            }
        } else if (localInferenceCapability.isComingSoon) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = CIRISMaterialIcons.Filled.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = localizedString("mobile.llm_on_device_coming_soon"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = localInferenceCapability.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }

        // Use the unified LocalLlmServerDiscovery component
        // This handles both network discovery AND on-device "Start Local Server" option
        LocalLlmServerDiscovery(
            state = discoveryState,
            apiClient = apiClient,
            localInferenceCapability = localInferenceCapability,
            onServerSelected = { server ->
                viewModel.selectServer(server)
                onEditingChange(true)
            },
            onAddAsProvider = { server, selectedModel ->
                // Add the discovered server as a provider to the LLM Bus
                llmViewModel.addDiscoveredServerAsProvider(server, selectedModel = selectedModel)
            },
            primaryColor = MaterialTheme.colorScheme.primary,
            surfaceColor = MaterialTheme.colorScheme.surfaceVariant,
            textColor = MaterialTheme.colorScheme.onSurface,
            secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ============================================================================
// Section 4: Advanced Settings Content
// ============================================================================

@Composable
private fun AdvancedSettingsContent(
    bus: LlmRead<LlmBusStatus>,
    providers: LlmRead<List<LlmProviderStatus>>,
    // Who is ACTUALLY serving requests, as distinct from whether the CIRIS
    // proxy is permitted (CIRISAgent#1064). Null until the configuration was read.
    proxy: Boolean?,
    hosted: LlmRead<Boolean>,
    offer: HostedAiOffer,
    busy: Boolean,
    llmViewModel: LLMSettingsViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Distribution Strategy, once the bus said which one it uses
        bus.answer()?.let { answered ->
            StrategyPicker(
                current = answered.distributionStrategy,
                busy = busy,
                onPick = { llmViewModel.updateDistributionStrategy(it) }
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
            )
        }

        // Per-Provider Circuit Breaker Status
        providers.answer()?.takeIf { it.isNotEmpty() }?.let { list ->
            Text(
                text = localizedString("mobile.llm_settings_providers"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium
            )
            PriorityNotFollowedLine()
            list.forEach { provider ->
                ProviderCircuitBreakerRow(
                    provider = provider,
                    busy = busy,
                    onReset = { llmViewModel.resetCircuitBreaker(provider.name) },
                    onPriorityChange = { priority -> llmViewModel.updateProviderPriority(provider.name, priority) }
                )
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
            )
        }

        // CIRIS Services Toggle (Danger Zone)
        CirisServicesToggle(
            llmViewModel = llmViewModel,
            proxy = proxy,
            hosted = hosted,
            providers = providers.answer(),
            offer = offer,
            busy = busy
        )
    }
}

/** How the bus picks a provider, with the one it answered marked. */
@Composable
private fun StrategyPicker(current: DistributionStrategy, busy: Boolean, onPick: (DistributionStrategy) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = localizedString("mobile.llm_pick_how"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium
        )
        listOf(
            DistributionStrategy.LATENCY_BASED to "mobile.llm_pick_fastest",
            DistributionStrategy.ROUND_ROBIN to "mobile.llm_pick_in_turn",
            DistributionStrategy.RANDOM to "mobile.llm_pick_random",
            DistributionStrategy.LEAST_LOADED to "mobile.llm_pick_least_busy",
        ).forEach { (strategy, descriptionKey) ->
            StrategyOption(
                strategy = strategy,
                name = localizedString(strategyKey(strategy)),
                description = localizedString(descriptionKey),
                selected = current == strategy,
                enabled = !busy,
                onClick = { onPick(strategy) }
            )
        }
    }
}

/**
 * Hosted AI off, and on again. The switch follows the answer of its own status: before one, and after a read that failed,
 * no switch is drawn. Off, it is drawn once the owner is read: on for one who signs in with Google or Apple, and
 * otherwise with the reason it is not (CSD-021 `switch_off`, `switch_on`).
 */
@Composable
private fun CirisServicesToggle(
    llmViewModel: LLMSettingsViewModel,
    proxy: Boolean?,
    hosted: LlmRead<Boolean>,
    providers: List<LlmProviderStatus>?,
    offer: HostedAiOffer,
    busy: Boolean
) {
    val semantic = SemanticColors.Default
    val allowed = hosted.answer()
    var showDisableDialog by remember { mutableStateOf(false) }
    LaunchedEffect(allowed) { if (allowed != true) showDisableDialog = false }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testable("card_llm_settings_switch_card"),
        colors = CardDefaults.cardColors(
            containerColor = semantic.surfaceError.copy(alpha = 0.1f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = localizedString("mobile.setup_agent_hosted"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                    if (allowed == null) HostedNotAnswered(hosted) else HostedStateLine(hostedStateKey(allowed, proxy, providers))
                }
                if (allowed == true) {
                    val turnOff = { showDisableDialog = true }
                    Switch(
                        checked = true,
                        // Off stays reachable for everyone; on is for a Google or Apple owner only (#389).
                        enabled = !busy,
                        onCheckedChange = { turnOff() },
                        modifier = Modifier.testableWithHandler("btn_llm_settings_switch_off", enabled = !busy) { turnOff() }
                    )
                } else if (allowed == false && offer != HostedAiOffer.UNKNOWN) {
                    val mayTurnOn = offer == HostedAiOffer.OFFERED && !busy
                    // The agent serves enable (CSD-021 §6.4); no wizard needed.
                    Switch(
                        checked = false,
                        enabled = mayTurnOn,
                        onCheckedChange = { llmViewModel.enableCirisServices() },
                        modifier = Modifier.testableWithHandler("btn_llm_settings_switch_on", enabled = mayTurnOn) { llmViewModel.enableCirisServices() }
                    )
                }
            }

            if (allowed == false && offer == HostedAiOffer.LOCAL_OWNER) HostedAiNeedsProviderLine(tag = "btn_llm_settings_switch_on__reason")
            if (allowed == false && offer == HostedAiOffer.OFFERED) RestartLine()
        }
    }

    // Confirmation dialog for disabling
    if (showDisableDialog && allowed == true) {
        DisableHostedDialog(
            offer = offer,
            onDisable = {
                llmViewModel.disableCirisServices()
                showDisableDialog = false
            },
            onDismiss = { showDisableDialog = false }
        )
    }
}

/**
 * One of CIRIS's own providers, by the AI assistant's own rule: turning hosted AI off takes away those with "ciris" in
 * their name (routes/system/llm_routes.py), the one beside a person's own provider among them (`ciris_proxy_fallback`).
 */
private fun LlmProviderStatus.isHosted(): Boolean = name.contains("ciris", ignoreCase = true)

/**
 * The sentence for hosted AI: off, used, or allowed and not used. The last two are said only as the providers that were
 * read bear them out, and otherwise only that it is allowed.
 *
 * TWO DIFFERENT QUESTIONS (CIRISAgent#1064). [allowed] is the KILL SWITCH: whether hosted AI is permitted, by its own
 * status. It does NOT mean that CIRIS serves requests: a person with their own provider and the switch on was told
 * "Using CIRIS proxy for LLM requests" while every call went to their provider on their key. [proxy] is what the AI
 * assistant is set to, and that isn't who serves either: beside a person's own provider it registers hosted AI too, and
 * picks among both; and hosted AI that was turned back on is registered at its next start.
 */
private fun hostedStateKey(allowed: Boolean, proxy: Boolean?, providers: List<LlmProviderStatus>?): String {
    val all = providers.orEmpty()
    return when {
        !allowed -> "mobile.common_disabled"
        proxy == true && all.any { it.isHosted() } -> "mobile.settings_using_proxy"
        proxy == false && all.isNotEmpty() && all.none { it.isHosted() } -> "mobile.llm_hosted_unused"
        else -> "mobile.common_enabled"
    }
}

@Composable
private fun HostedStateLine(stateKey: String) {
    val switchLine = localizedString(stateKey)
    Text(
        text = switchLine,
        modifier = Modifier.testable("txt_llm_settings_switch_state", switchLine),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    )
}

@Composable
private fun RestartLine() {
    val semantic = SemanticColors.Default
    val restartLine = localizedString("mobile.llm_settings_reenable_after_restart")
    Row(
        modifier = Modifier.testable("txt_llm_settings_restart_line", restartLine),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = CIRISIcons.warning,
            contentDescription = null,
            tint = semantic.warning,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = restartLine,
            style = MaterialTheme.typography.labelSmall,
            color = semantic.warning
        )
    }
}

/** What the turn-off dialog says of turning hosted AI on again: that it can be, only to an owner who can (#389). */
internal fun hostedOffAfterwards(offer: HostedAiOffer): String? = when (offer) {
    HostedAiOffer.OFFERED -> "mobile.llm_settings_disable_ciris_reversible"
    HostedAiOffer.LOCAL_OWNER -> "mobile.setup_agent_hosted_absent"
    HostedAiOffer.UNKNOWN -> null
}

/** What turning hosted AI off means, asked before it is done. */
@Composable
private fun DisableHostedDialog(offer: HostedAiOffer, onDisable: () -> Unit, onDismiss: () -> Unit) {
    val semantic = SemanticColors.Default
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = CIRISIcons.warning,
                contentDescription = null,
                tint = semantic.warning,
                modifier = Modifier.size(32.dp)
            )
        },
        title = { Text(localizedString("mobile.setup_agent_hosted")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(localizedString("mobile.llm_hosted_off_means"))
                hostedOffAfterwards(offer)?.let { Text(localizedString(it), fontWeight = FontWeight.Medium) }
            }
        },
        confirmButton = {
            Button(
                onClick = onDisable,
                colors = ButtonDefaults.buttonColors(
                    containerColor = semantic.error
                ),
                modifier = Modifier.testableWithHandler("btn_confirm_disable_ciris") { onDisable() }
            ) {
                Text(localizedString("mobile.llm_disable"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testableWithHandler("btn_cancel_disable_ciris") { onDismiss() }
            ) {
                Text(localizedString("mobile.common_cancel"))
            }
        }
    )
}

@Composable
private fun ProviderCircuitBreakerRow(
    provider: LlmProviderStatus,
    busy: Boolean,
    onReset: () -> Unit,
    onPriorityChange: (ProviderPriority) -> Unit
) {
    val cb = provider.circuitBreaker
    val semantic = SemanticColors.Default

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Status indicator
            Icon(
                imageVector = when (cb.state) {
                    CircuitBreakerState.CLOSED -> CIRISIcons.checkCircle
                    CircuitBreakerState.OPEN -> CIRISMaterialIcons.Filled.Error
                    CircuitBreakerState.HALF_OPEN -> CIRISMaterialIcons.Filled.Schedule
                },
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = when (cb.state) {
                    CircuitBreakerState.CLOSED -> semantic.success
                    CircuitBreakerState.OPEN -> semantic.error
                    CircuitBreakerState.HALF_OPEN -> semantic.warning
                }
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = provider.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                val breakerLine = localizedString(
                    when (cb.state) {
                        CircuitBreakerState.CLOSED -> "mobile.llm_circuit_closed"
                        CircuitBreakerState.OPEN -> "mobile.llm_paused_after_errors"
                        CircuitBreakerState.HALF_OPEN -> "mobile.llm_circuit_half_open"
                    }
                )
                Text(
                    text = breakerLine,
                    modifier = Modifier.testable("txt_llm_settings_breaker.${provider.name}", breakerLine),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }

            // Reset button (only show when circuit is open or half-open)
            if (cb.state != CircuitBreakerState.CLOSED) {
                TextButton(
                    onClick = onReset,
                    enabled = !busy,
                    modifier = Modifier.testableWithHandler("btn_llm_settings_reset.${provider.name}", enabled = !busy) { onReset() }
                ) {
                    Text(localizedString("mobile.services_reset"))
                }
            }
        }

        PriorityMenu(provider, busy, onPriorityChange)
    }
}

/** That a priority is kept and not followed (CSD-021 §2.2 `priority-not-followed`). It goes once the AI assistant follows it. */
@Composable
private fun PriorityNotFollowedLine() {
    val line = localizedString("mobile.llm_order_not_followed")
    Text(
        text = line,
        modifier = Modifier.testable("txt_llm_settings_order_line", line),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    )
}

/** The priority the AI assistant keeps for the provider; a pick sends another. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PriorityMenu(provider: LlmProviderStatus, busy: Boolean, onPriorityChange: (ProviderPriority) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (!busy) expanded = it }
    ) {
        OutlinedTextField(
            value = localizedString(priorityKey(provider.priority)),
            onValueChange = {},
            readOnly = true,
            enabled = !busy,
            singleLine = true,
            label = { Text(localizedString("mobile.tickets_priority")) },
            textStyle = MaterialTheme.typography.bodySmall,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
                .testableWithHandler("btn_llm_settings_priority_menu.${provider.name}", enabled = !busy) { expanded = !expanded },
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            )
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            ProviderPriority.entries.forEach { priority ->
                val pick = {
                    expanded = false
                    onPriorityChange(priority)
                }
                DropdownMenuItem(
                    text = { Text(localizedString(priorityKey(priority))) },
                    onClick = pick,
                    modifier = Modifier.testableWithHandler("mi_llm_settings_set_priority.${priority.name.lowercase()}") { pick() }
                )
            }
        }
    }
}

@Composable
private fun StrategyOption(
    strategy: DistributionStrategy,
    name: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .saysChosen(selected)
            .clickable(enabled = enabled) { onClick() }
            // Keyed by the strategy's name on the wire, which is its own in small letters.
            .testableWithHandler("btn_llm_settings_pick_strategy.${strategy.name.lowercase()}", enabled = enabled) { onClick() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RadioButton(
            selected = selected,
            enabled = enabled,
            onClick = null, // The row is the button.
            modifier = Modifier.minimumInteractiveComponentSize()
        )
        Column {
            Text(
                text = name,
                modifier = if (selected) Modifier.testable("txt_llm_settings_strategy_now", name) else Modifier,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

// ============================================================================
// Section 5: Authentication Content
// ============================================================================

@Composable
private fun AuthenticationContent(
    secureStorage: ai.ciris.mobile.shared.platform.SecureStorage,
    /** Whether the CIRIS proxy is actually serving requests — NOT whether it is permitted. Null: not read. */
    proxy: Boolean?,
) {
    var tokenInfo by remember { mutableStateOf<TokenDisplayInfo?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    // Load token info
    LaunchedEffect(Unit) {
        try {
            val result = secureStorage.getAccessToken()
            result.onSuccess { token ->
                if (token != null) {
                    tokenInfo = parseTokenForDisplay(token)
                }
            }
        } catch (e: Exception) {
            // Ignore
        } finally {
            isLoading = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Explanation
        if (proxy != null) Text(
            // The old copy read "…automatically managed when you sign in with
            // Google" for every user, including one who had never used OAuth.
            text = if (proxy) {
                localizedString("mobile.settings_token_info_desc_oauth")
            } else {
                localizedString("mobile.settings_token_info_desc_local")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )

        if (isLoading) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Text(
                    text = localizedString("mobile.settings_loading_token"),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        } else if (tokenInfo != null) {
            val info = tokenInfo!!
            val semantic = SemanticColors.Default

            // Token type badge
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (info.isJwt) semantic.surfaceSuccess else semantic.surfaceWarning
            ) {
                Text(
                    text = if (info.isJwt) localizedString("mobile.settings_jwt_token") else localizedString("mobile.settings_opaque_token"),
                    fontSize = 10.sp,
                    color = if (info.isJwt) semantic.onSuccess else semantic.onWarning,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            // Token details
            InfoRow(localizedString("mobile.settings_token_id"), info.tokenIdShort)

            if (info.secondsLeft != null) {
                val expiryColor = if (info.isExpired) semantic.error else semantic.success
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = localizedString("mobile.settings_expires"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                    Text(
                        text = if (info.isExpired) localizedString("mobile.settings_token_expired") else shortTime(info.secondsLeft),
                        style = MaterialTheme.typography.bodySmall,
                        color = expiryColor,
                        fontWeight = if (info.isExpired) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }

            info.issuer?.let { issuer ->
                InfoRow(localizedString("mobile.settings_issuer"), issuer)
            }

            // Warning for expired tokens
            if (info.isExpired || info.hasSigningKeyIssue) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = semantic.surfaceError,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (info.hasSigningKeyIssue)
                                localizedString("mobile.settings_token_key_rotated")
                            else
                                localizedString("mobile.settings_token_expired"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = semantic.error
                        )
                        Text(
                            text = if (info.hasSigningKeyIssue)
                                localizedString("mobile.settings_token_key_rotated_desc")
                            else
                                localizedString("mobile.settings_token_expired_desc"),
                            fontSize = 11.sp,
                            color = semantic.onError
                        )
                    }
                }
            }
        } else {
            Text(
                text = localizedString("mobile.settings_no_token"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

// ============================================================================
// Helper Types and Functions
// ============================================================================

/** A time in its largest whole unit, in the bundle's words. */
@Composable
private fun shortTime(seconds: Long): String = when {
    seconds < 60 -> localizedString("surfaces.common.duration_seconds", "n", seconds.toString())
    seconds < 3600 -> localizedString("surfaces.common.duration_minutes", "n", (seconds / 60).toString())
    seconds < 86400 -> localizedString("surfaces.common.duration_hours", "n", (seconds / 3600).toString())
    else -> localizedString("surfaces.common.duration_days", "n", (seconds / 86400).toString())
}

private data class TokenDisplayInfo(
    val tokenIdShort: String,
    val isJwt: Boolean,
    /** How long the session still goes on, by its token; null when that doesn't say. */
    val secondsLeft: Long?,
    val isExpired: Boolean,
    val issuer: String?,
    val hasSigningKeyIssue: Boolean
)

private fun parseTokenForDisplay(token: String): TokenDisplayInfo {
    val parts = token.split(".")
    val isJwt = parts.size == 3

    if (!isJwt) {
        return TokenDisplayInfo(
            tokenIdShort = "${token.take(10)}...${token.takeLast(4)}",
            isJwt = false,
            secondsLeft = null,
            isExpired = false,
            issuer = "CIRIS",
            hasSigningKeyIssue = false
        )
    }

    try {
        val payloadBase64 = parts[1]
        val paddedPayload = when (payloadBase64.length % 4) {
            2 -> payloadBase64 + "=="
            3 -> payloadBase64 + "="
            else -> payloadBase64
        }

        @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
        val payloadJson = try {
            val bytes = kotlin.io.encoding.Base64.UrlSafe.decode(paddedPayload)
            bytes.decodeToString()
        } catch (e: Exception) {
            "{}"
        }

        val expMatch = Regex(""""exp"\s*:\s*(\d+)""").find(payloadJson)
        val issMatch = Regex(""""iss"\s*:\s*"([^"]+)"""").find(payloadJson)

        val expTimestamp = expMatch?.groupValues?.get(1)?.toLongOrNull()
        val issuer = issMatch?.groupValues?.get(1)

        val now = kotlinx.datetime.Clock.System.now().epochSeconds
        val isExpired = expTimestamp != null && expTimestamp < now

        return TokenDisplayInfo(
            tokenIdShort = "${token.take(20)}...${token.takeLast(10)}",
            isJwt = true,
            secondsLeft = expTimestamp?.let { it - now },
            isExpired = isExpired,
            issuer = issuer?.let {
                when {
                    it.contains("google") -> "Google"
                    it.contains("ciris") -> "CIRIS"
                    else -> it.take(20)
                }
            },
            hasSigningKeyIssue = false
        )
    } catch (e: Exception) {
        return TokenDisplayInfo(
            tokenIdShort = "${token.take(20)}...",
            isJwt = true,
            secondsLeft = null,
            isExpired = false,
            issuer = null,
            hasSigningKeyIssue = false
        )
    }
}
