package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.auth.asSessionStore
import ai.ciris.mobile.shared.auth.clearSession
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LocationResultData
import ai.ciris.mobile.shared.ui.theme.BrightnessPreference
import ai.ciris.mobile.shared.ui.theme.ColorTheme
import ai.ciris.mobile.shared.models.AgentMode
import ai.ciris.mobile.shared.models.AgentModeChangeResult
import ai.ciris.mobile.shared.models.AgentModeStatus
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.api.LlmConfigData
import ai.ciris.mobile.shared.platform.AppRestarter
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import ai.ciris.mobile.shared.ui.screens.graph.CellVizConfig
import ai.ciris.mobile.shared.ui.screens.graph.CellVizConfigStore
import ai.ciris.mobile.shared.ui.screens.graph.CellVizKeeper
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Settings ViewModel
 * Manages app settings with context-awareness for CIRIS Proxy vs BYOK mode.
 *
 * Mode detection is the AI assistant's answer (its configuration and its hosted AI status), never the .env file: an
 * assistant that didn't answer has no mode to show ([configFailure]).
 *
 * - CIRIS Proxy: llmBaseUrl contains CIRIS proxy hostnames
 * - BYOK: User's own API key with custom provider
 */
class SettingsViewModel(
    private val secureStorage: SecureStorage,
    private val apiClient: CIRISApiClient,
    private val envFileUpdater: EnvFileUpdater
) : ViewModel() {

    companion object {
        private const val TAG = "SettingsViewModel"

        /**
         * Canonical backend provider id for on-device Gemma 4 inference.
         * Kept in sync with [SetupViewModel.LOCAL_ON_DEVICE_PROVIDER_ID]
         * so that a selection made in either flow maps to the same
         * `.env` value on the agent.
         */
        const val LOCAL_ON_DEVICE_PROVIDER_ID = "mobile_local"

        /** The AI assistant's place search takes 2 to 100 characters (`routes/setup/location.py`). */
        private const val MIN_PLACE_QUERY = 2
        private const val MAX_PLACE_QUERY = 100
    }

    private fun log(level: String, method: String, message: String) {
        val fullMessage = "[$method] $message"
        when (level) {
            "DEBUG" -> PlatformLogger.d(TAG, fullMessage)
            "INFO" -> PlatformLogger.i(TAG, fullMessage)
            "WARN" -> PlatformLogger.w(TAG, fullMessage)
            "ERROR" -> PlatformLogger.e(TAG, fullMessage)
            else -> PlatformLogger.i(TAG, fullMessage)
        }
    }

    private fun logDebug(method: String, message: String) = log("DEBUG", method, message)
    private fun logInfo(method: String, message: String) = log("INFO", method, message)
    private fun logWarn(method: String, message: String) = log("WARN", method, message)
    private fun logError(method: String, message: String) = log("ERROR", method, message)

    // ========== State Flows ==========

    // Loading state
    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // LLM configuration from backend
    private val _llmConfig = MutableStateFlow<LlmConfigData?>(null)
    val llmConfig: StateFlow<LlmConfigData?> = _llmConfig.asStateFlow()

    /** Why the last read of the AI configuration gave none; null while it is out, and once it answered. */
    private val _configFailure = MutableStateFlow<ReadFailure?>(null)
    val configFailure: StateFlow<ReadFailure?> = _configFailure.asStateFlow()
    private var askingConfig: Job? = null

    // Is using CIRIS Proxy (vs BYOK)
    private val _isCirisProxy = MutableStateFlow(false)
    val isCirisProxy: StateFlow<Boolean> = _isCirisProxy.asStateFlow()

    // BYOK fields (only used in BYOK mode)
    private val _llmProvider = MutableStateFlow("openai")
    val llmProvider: StateFlow<String> = _llmProvider.asStateFlow()

    private val _llmModel = MutableStateFlow("")
    val llmModel: StateFlow<String> = _llmModel.asStateFlow()

    private val _llmBaseUrl = MutableStateFlow("")
    val llmBaseUrl: StateFlow<String> = _llmBaseUrl.asStateFlow()

    private val _apiKey = MutableStateFlow("")
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _apiKeyMasked = MutableStateFlow("")
    val apiKeyMasked: StateFlow<String> = _apiKeyMasked.asStateFlow()

    // Operation states
    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _saveSuccess = MutableStateFlow(false)
    val saveSuccess: StateFlow<Boolean> = _saveSuccess.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // Writes the four choices about the look, one at a time, and knows which of them this device did not keep (CSD-022).
    private val lookKeeper = LookKeeper(viewModelScope) { choice, value ->
        runCatching { secureStorage.save(choice.storedAs, value).getOrThrow() }
            .onFailure { logWarn("lookKeeper", "Not kept on this device: $choice (${it::class.simpleName})") }
            .isSuccess
    }

    /** The choices about the look that are gone at the next start of the app; Settings says so under each. */
    val lookNotKept: StateFlow<Set<LookChoice>> = lookKeeper.notKept

    // Live background setting (persisted)
    private val _liveBackgroundEnabled = MutableStateFlow(true)  // Default enabled
    val liveBackgroundEnabled: StateFlow<Boolean> = _liveBackgroundEnabled.asStateFlow()

    // User override for the cell-viz capability gate. When true, render the
    // legacy cylinder visualization even if the device is capable of the
    // newer cell viz. Default false — let the capability probe decide.
    // Useful for users who prefer the classic look, have motion sensitivity,
    // or want to isolate a visual regression.
    private val _forceClassicViz = MutableStateFlow(false)
    val forceClassicViz: StateFlow<Boolean> = _forceClassicViz.asStateFlow()

    // Cell-visualization tuning config — every field on [CellVizConfig] is
    // user-tunable via the Visualization Settings screen (FSD §5 step 11).
    // Starts from DEFAULT at init; hydrated asynchronously from secure
    // storage in [loadDisplaySettings]. InteractScreen reads this as the
    // single source of truth for the cell viz's runtime bounds — so slider
    // ranges and renderer ranges cannot disagree.
    private val _cellVizConfig = MutableStateFlow(CellVizConfig.DEFAULT)
    val cellVizConfig: StateFlow<CellVizConfig> = _cellVizConfig.asStateFlow()

    // Writes them one position at a time, the last one last (CSD-026).
    private val vizKeeper = CellVizKeeper(
        viewModelScope,
        save = { config ->
            CellVizConfigStore.save(secureStorage, config).also { if (it.isNotEmpty()) logWarn("updateCellVizConfig", "Not kept on this device: $it") }
        },
        clear = {
            CellVizConfigStore.clear(secureStorage).also { if (it.isNotEmpty()) logWarn("resetCellVizConfig", "Not removed from this device: $it") }
        },
    )

    /**
     * How many of the settings the page offers did NOT stick at the last write or reset. A slider that
     * failed to persist otherwise looks saved until the next launch (CSD-026 §6.3).
     */
    val cellVizNotKept: StateFlow<Int> = vizKeeper.notKept

    // Color theme setting (persisted) - Vapor (pink/cyan/plum) is default
    private val _colorTheme = MutableStateFlow(ColorTheme.DEFAULT)
    val colorTheme: StateFlow<ColorTheme> = _colorTheme.asStateFlow()

    // Brightness preference (persisted) - System is default
    private val _brightnessPreference = MutableStateFlow(BrightnessPreference.SYSTEM)
    val brightnessPreference: StateFlow<BrightnessPreference> = _brightnessPreference.asStateFlow()

    // How this device's session was established — recorded by the login flow
    // that made it, cleared on sign-out; null = not recorded (see SignInMethod).
    private val _signInMethod = MutableStateFlow<ai.ciris.mobile.shared.models.SignInMethod?>(null)
    val signInMethod: StateFlow<ai.ciris.mobile.shared.models.SignInMethod?> = _signInMethod.asStateFlow()

    /** Record the method a login flow just used. Null forgets it (an unknown provider stays unknown). */
    fun recordSignIn(method: ai.ciris.mobile.shared.models.SignInMethod?) {
        _signInMethod.value = method
        viewModelScope.launch {
            val key = ai.ciris.mobile.shared.models.SignInMethod.STORAGE_KEY
            if (method == null) secureStorage.delete(key) else secureStorage.save(key, method.stored)
        }
    }

    // ========== The AI assistant's network mode (CSD-022) ==========

    /** The mode it is set to, with the free space Server needs, as it last answered. */
    private val _agentMode = MutableStateFlow<LlmRead<AgentModeStatus>>(LlmRead.Idle)
    val agentMode: StateFlow<LlmRead<AgentModeStatus>> = _agentMode.asStateFlow()

    /** The mode a switch is out for. One at a time. */
    private val _switchingTo = MutableStateFlow<AgentMode?>(null)
    val switchingTo: StateFlow<AgentMode?> = _switchingTo.asStateFlow()

    private val _modeOutcome = MutableStateFlow<ModeOutcome?>(null)
    val modeOutcome: StateFlow<ModeOutcome?> = _modeOutcome.asStateFlow()

    private var askingMode: Job? = null

    // ========== Location Settings ==========

    /** Where the person is, as the AI assistant last answered. */
    private val _place = MutableStateFlow<LlmRead<KeptPlace>>(LlmRead.Idle)
    val place: StateFlow<LlmRead<KeptPlace>> = _place.asStateFlow()
    private var askingPlace: Job? = null

    // Location search state
    private val _locationSearchQuery = MutableStateFlow("")
    val locationSearchQuery: StateFlow<String> = _locationSearchQuery.asStateFlow()

    /** What the search found for the text as it stands; an edit lets the old answer go. */
    private val _places = MutableStateFlow<LlmRead<List<LocationResultData>>>(LlmRead.Idle)
    val places: StateFlow<LlmRead<List<LocationResultData>>> = _places.asStateFlow()

    /** Whether the search's answer is drawn under the field: an edit opens it, a pick and Clear close it. */
    private val _placesOpen = MutableStateFlow(false)
    val placesOpen: StateFlow<Boolean> = _placesOpen.asStateFlow()

    /** A pick is on its way. One at a time. */
    private val _savingPlace = MutableStateFlow(false)
    val savingPlace: StateFlow<Boolean> = _savingPlace.asStateFlow()

    private val _placeNotSaved = MutableStateFlow<PlaceNotSaved?>(null)
    val placeNotSaved: StateFlow<PlaceNotSaved?> = _placeNotSaved.asStateFlow()

    private var locationSearchJob: Job? = null

    // Available LLM providers for BYOK mode.
    //
    // The "mobile_local" entry is the on-device Gemma 4 provider backed by
    // the `mobile_local_llm` Python adapter. The first-start wizard only
    // surfaces it when `probeLocalInferenceCapability()` returns a capable
    // or stub tier — this list exposes it for settings too so a user who
    // sideloads a model on iOS can flip to on-device inference later.
    val availableProviders = listOf(
        "openai" to "OpenAI",
        "anthropic" to "Anthropic",
        "google" to "Google AI",
        "openrouter" to "OpenRouter",
        "groq" to "Groq",
        "together" to "Together AI",
        "mistral" to "Mistral",
        "cohere" to "Cohere",
        "deepseek" to "DeepSeek",
        "deepinfra" to "DeepInfra",
        "xai" to "xAI (Grok)",
        "azure" to "Azure OpenAI",
        "local_inference" to "Local Inference Server",
        "local" to "Local (Ollama)",
        "openai_compatible" to "OpenAI Compatible",
        "other" to "Other",
        // The last, as in setup (CSD-083 section 2.3.1): it is closed, and no answer to begin with.
        "mobile_local" to "On-Device (Local Gemma 4)",
    )

    // Available models per provider (static fallbacks for cloud providers only)
    // Local providers should ALWAYS query - no hardcoded defaults
    private val modelsByProvider = mapOf(
        "openai" to listOf("gpt-4o", "gpt-4o-mini", "gpt-4-turbo", "gpt-4", "gpt-3.5-turbo"),
        "anthropic" to listOf("claude-sonnet-4-20250514", "claude-3-5-sonnet-20241022", "claude-3-5-haiku-20241022"),
        "other" to listOf("default")
        // NOTE: "local" and "openai_compatible" intentionally omitted - always query the endpoint
    )

    /** Why the model list is not the provider's own, if it is not (#1062). */
    private val _modelListWarning = MutableStateFlow<String?>(null)
    val modelListWarning: StateFlow<String?> = _modelListWarning.asStateFlow()

    private val _availableModels = MutableStateFlow<List<String>>(emptyList())
    val availableModels: StateFlow<List<String>> = _availableModels.asStateFlow()

    // ========== Local Inference Server Selection ==========

    // Currently selected server (for local_inference provider)
    private val _selectedServer = MutableStateFlow<DiscoveredLlmServer?>(null)
    val selectedServer: StateFlow<DiscoveredLlmServer?> = _selectedServer.asStateFlow()

    private val setupDue = AssistantSetupDue.stored(secureStorage)

    // Track if we've loaded config
    private var hasLoadedConfig = false

    init {
        // Don't auto-load here - wait for refresh() to be called when screen is shown
        // This avoids making API calls before authentication is complete
        logDebug("init", "SettingsViewModel created, waiting for refresh() call")

        // Load persisted display settings immediately (no auth needed)
        loadDisplaySettings()
    }

    /**
     * Load display-related settings that don't require authentication.
     */
    private fun loadDisplaySettings() {
        viewModelScope.launch {
            try {
                logInfo("loadDisplaySettings", ">>> Loading live_background_enabled from secure storage...")
                secureStorage.get("live_background_enabled").onSuccess { value ->
                    // Default to true if not set
                    val newValue = value?.toBooleanStrictOrNull() ?: true
                    logInfo("loadDisplaySettings", ">>> Raw value='$value', parsed=$newValue")
                    _liveBackgroundEnabled.value = newValue
                    lookKeeper.found(LookChoice.LIVE_BACKGROUND, newValue.toString())
                    logInfo("loadDisplaySettings", ">>> Live background state set to: ${_liveBackgroundEnabled.value}")
                }.onFailure { error ->
                    logWarn("loadDisplaySettings", ">>> Storage get failed: ${errorForLog(error)}, defaulting to true")
                    _liveBackgroundEnabled.value = true
                }

                // Load color theme
                secureStorage.get("color_theme").onSuccess { value ->
                    _colorTheme.value = ColorTheme.fromString(value)
                    lookKeeper.found(LookChoice.THEME, _colorTheme.value.name)
                    logInfo("loadDisplaySettings", ">>> Color theme loaded: ${_colorTheme.value}")
                }.onFailure {
                    _colorTheme.value = ColorTheme.DEFAULT
                }

                secureStorage.get(ai.ciris.mobile.shared.models.SignInMethod.STORAGE_KEY).onSuccess { value ->
                    _signInMethod.value = ai.ciris.mobile.shared.models.SignInMethod.fromStored(value)
                }

                // Load brightness preference
                secureStorage.get("brightness_preference").onSuccess { value ->
                    _brightnessPreference.value = BrightnessPreference.fromString(value)
                    lookKeeper.found(LookChoice.BRIGHTNESS, _brightnessPreference.value.name)
                    logInfo("loadDisplaySettings", ">>> Brightness preference loaded: ${_brightnessPreference.value}")
                }.onFailure {
                    _brightnessPreference.value = BrightnessPreference.SYSTEM
                }

                // Load force-classic-viz override. Missing key → default false
                // (let the capability probe decide).
                secureStorage.get("force_classic_viz").onSuccess { value ->
                    _forceClassicViz.value = value?.toBooleanStrictOrNull() == true
                    lookKeeper.found(LookChoice.CLASSIC_VIZ, _forceClassicViz.value.toString())
                    logInfo("loadDisplaySettings", ">>> Force classic viz: ${_forceClassicViz.value}")
                }.onFailure {
                    _forceClassicViz.value = false
                }

                // Load cell-viz config. Missing / malformed keys fall back
                // to [CellVizConfig] defaults; the returned value is always
                // sanitized, so the renderer can trust every field.
                try {
                    val loaded = CellVizConfigStore.load(secureStorage)
                    _cellVizConfig.value = loaded
                    logInfo("loadDisplaySettings", ">>> Cell viz config loaded (rotationDegPerSec=${loaded.rotationDegPerSec}, maxMemoryMotes=${loaded.maxMemoryMotes})")
                } catch (e: Exception) {
                    logWarn("loadDisplaySettings", ">>> Cell viz config load failed: ${errorForLog(e)}, using DEFAULT")
                    _cellVizConfig.value = CellVizConfig.DEFAULT
                }
            } catch (e: Exception) {
                logWarn("loadDisplaySettings", ">>> Exception loading display settings: ${errorForLog(e)}, defaulting to true")
                _liveBackgroundEnabled.value = true
            }
        }
    }

    /**
     * Load LLM configuration from the API (same endpoint as InteractScreen badge).
     *
     * Uses apiClient.getLlmConfig() to ensure the badge and settings page
     * always show the same provider, model, and proxy status.
     *
     * Asking starts with nothing read, and no answer stays no answer ([configFailure]): the values of the .env file, or of
     * what was stored here once, are not what the AI assistant uses now (CSD-021, CSD-022).
     */
    private fun loadLlmConfig() {
        val method = "loadLlmConfig"
        logInfo(method, "Loading LLM configuration")

        askingConfig?.cancel()
        _isLoading.value = true
        _errorMessage.value = null
        _configFailure.value = null
        _llmConfig.value = null
        _isCirisProxy.value = false
        askingConfig = viewModelScope.launch {
            _configFailure.value = try {
                val config = apiClient.getLlmConfig()
                if (config.proxyKnown) {
                    applyConfig(config, method)
                    null
                } else {
                    // The address is CIRIS's own, and whether its AI is in use was not answered: no mode to show.
                    ReadFailure.Failed(null)
                }
            } catch (e: CancellationException) {
                // Let go by the next question. A time limit inside the call is a cancellation too, and is no answer.
                if (!currentCoroutineContext().isActive) throw e
                ReadFailure.Failed(null)
            } catch (e: Exception) {
                logWarn(method, "The configuration was not answered: ${errorForLog(e)}")
                ReadFailure.of(e)
            }
            _isLoading.value = false
        }
    }

    /**
     * Apply a loaded LlmConfigData to the view model state.
     */
    private suspend fun applyConfig(config: LlmConfigData, method: String) {
        _llmConfig.value = config
        _isCirisProxy.value = config.isCirisProxy
        hasLoadedConfig = true

        logInfo(method, "LLM config loaded: provider=${config.provider}, " +
                "isCirisProxy=${config.isCirisProxy}, model=${config.model}")

        if (!config.isCirisProxy) {
            // BYOK mode - populate form fields
            changingProvider?.cancel()
            _llmProvider.value = config.provider
            _llmModel.value = config.model
            _llmBaseUrl.value = config.baseUrl ?: ""
            _availableModels.value = if (config.model.isNotEmpty()) listOf(config.model) else emptyList()

            // The key stored here is read and goes nowhere: opening a page sends no key. The assistant that answered may
            // run on another device, and no page draws the list of models it would have been sent for (CSD-021, CSD-022).
            forgetKey()
            loadApiKeyFromStorage(config.provider)
        }

        logInfo(method, "Configuration loaded successfully")
    }

    /** The key in the field came from this device's store, and nobody typed it for the address beside it. */
    private var keyIsStored = false

    /** The key in the field goes with the provider it is for (CIRISClient#744). */
    private fun forgetKey() {
        _apiKey.value = ""
        _apiKeyMasked.value = ""
        keyIsStored = false
    }

    /**
     * Put the key that is stored here for [provider] into the field. One that isn't there leaves the field empty; one that
     * comes when another provider is picked, or a key is typed, is not taken.
     */
    private suspend fun loadApiKeyFromStorage(provider: String) {
        val method = "loadApiKeyFromStorage"
        val key = secureStorage.getApiKey(provider).getOrElse {
            logWarn(method, "The key for $provider could not be read: ${it::class.simpleName}")
            null
        }
        currentCoroutineContext().ensureActive()
        if (key.isNullOrEmpty() || _llmProvider.value != provider || _apiKey.value.isNotEmpty()) return
        _apiKeyMasked.value = maskApiKey(key)
        _apiKey.value = key
        keyIsStored = true
    }

    /**
     * Whether the key stored for [provider] is stored for another one too. Until 0.7.2 the field kept the key of the
     * provider before, and Save stored it under the new one's name: such a key is nobody's to send.
     */
    private suspend fun storedForAnotherToo(provider: String): Boolean {
        val key = secureStorage.getApiKey(provider).getOrNull()
        if (key.isNullOrEmpty()) return false
        return availableProviders.any { (other, _) -> other != provider && secureStorage.getApiKey(other).getOrNull() == key }
    }

    /**
     * Refresh configuration from backend.
     * Loads LLM configuration. LLM Bus status is managed by LLMSettingsViewModel.
     */
    fun refresh() {
        loadLlmConfig()
    }

    // ========== One visit of the settings page (CSD-022) ==========

    /**
     * The settings page opens (CIRISClient#701): nothing typed, nothing found and no outcome of the last visit. A switch, a
     * pick or a clearing that is still out goes on, and says what it came to when it ends.
     */
    fun enter() {
        clearLocationSearch()
        _modeOutcome.value = null
        _placeNotSaved.value = null
        _resetFailed.value = false
    }

    /** Ask what this page draws from the AI assistant. Without one nobody is asked: this device keeps none of it. */
    fun readAssistant() {
        refresh()
        readMode()
        readPlace()
    }

    /**
     * What [read] was answered, or why there is no answer. Let go by the next question it ends without a word; a time limit
     * inside the call is a cancellation too, and is no answer. No log carries the message: a place search's names the place.
     */
    private suspend fun <T> answerOf(what: String, read: suspend () -> T): LlmRead<T> = try {
        LlmRead.Ok(read())
    } catch (e: CancellationException) {
        if (!currentCoroutineContext().isActive) throw e
        LlmRead.Failed(ReadFailure.Failed(null))
    } catch (e: Exception) {
        logWarn("answerOf", "$what was not answered: ${e::class.simpleName}")
        LlmRead.Failed(ReadFailure.of(e).servedEverywhere())
    }

    /** Ask which network mode the AI assistant is set to. */
    fun readMode() {
        askingMode?.cancel()
        _agentMode.value = LlmRead.Loading
        askingMode = viewModelScope.launch { _agentMode.value = answerOf("the network mode") { apiClient.getAgentMode() } }
    }

    /** Ask where the person is, as the AI assistant holds it. */
    fun readPlace() {
        askingPlace?.cancel()
        _place.value = LlmRead.Loading
        askingPlace = viewModelScope.launch {
            _place.value = answerOf("the place") {
                val held = apiClient.getCurrentLocation()
                KeptPlace((held.displayName ?: held.city)?.takeIf { held.configured && it.isNotBlank() })
            }
        }
    }

    /**
     * Set the AI assistant's network mode, once for one press. It is stored and comes into effect when the AI assistant has
     * started again; what it is set to is read again whatever came back.
     */
    fun switchMode(target: AgentMode) {
        if (_switchingTo.value != null) return
        _switchingTo.value = target
        _modeOutcome.value = null
        viewModelScope.launch {
            _modeOutcome.value = try {
                when (val answer = apiClient.setAgentMode(target)) {
                    is AgentModeChangeResult.Success -> if (answer.requiresRestart) ModeOutcome.Saved(answer.status.mode) else null
                    is AgentModeChangeResult.InsufficientDisk -> ModeOutcome.NoRoom(answer.availableBytes, answer.requiredBytes)
                }
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
                ModeOutcome.NotDone(AssistantSaid.Unknown)
            } catch (e: Exception) {
                ModeOutcome.NotDone(AssistantSaid.of(e))
            }
            _switchingTo.value = null
            readMode()
        }
    }

    // ========== BYOK Mode: Form Updates ==========

    // Default base URLs for providers that need them
    private val defaultBaseUrlsByProvider = mapOf(
        "local" to "http://127.0.0.1:11434/v1",  // Ollama default with OpenAI-compatible endpoint
        "openai_compatible" to "http://127.0.0.1:8080/v1"  // Generic local server
    )

    /** What picking a provider started: its stored key, and its models. The next pick lets it go. */
    private var changingProvider: Job? = null

    /**
     * Pick another provider (BYOK mode only). It starts with its own address and model, and with the key that is stored here
     * for it, or none (CIRISClient#744). Its models are asked for with that key; with none, only where none is needed.
     */
    fun onProviderChanged(provider: String) {
        if (_isCirisProxy.value) {
            logWarn("onProviderChanged", "Cannot change provider in CIRIS Proxy mode")
            return
        }

        val method = "onProviderChanged"
        // Closed to new choices while ON_DEVICE_INFERENCE_ENABLED is false (the owner's ruling of 2026-12-13); the
        // provider the agent already runs is never refused, so an install already on it keeps it.
        if (refusesOnDevicePick(provider, running = _llmConfig.value?.provider)) {
            logWarn(method, "On-device inference is not open yet; $provider not picked")
            return
        }
        if (provider == _llmProvider.value) return
        logInfo(method, "Provider changed to: $provider")

        changingProvider?.cancel()
        _llmProvider.value = provider
        forgetKey()
        _modelListWarning.value = null
        _selectedServer.value = null

        // Reset base URL to provider's default (clear for cloud providers, set localhost for local)
        val defaultBaseUrl = defaultBaseUrlsByProvider[provider] ?: ""
        _llmBaseUrl.value = defaultBaseUrl
        logInfo(method, "Reset base URL to: ${defaultBaseUrl.ifEmpty { "(empty - use provider default)" }}")

        // For local_inference, reset model selection - discovery is triggered by LLMSettingsViewModel
        if (provider == "local_inference") {
            _availableModels.value = emptyList()
            _llmModel.value = ""
            return
        }

        // Use static fallback first while fetching
        _availableModels.value = modelsByProvider[provider] ?: emptyList()

        // Reset model to first available
        _llmModel.value = modelsByProvider[provider]?.firstOrNull() ?: ""

        // Load API key for cloud providers and fetch live models
        changingProvider = viewModelScope.launch {
            // A key stored for a provider without an address of its own was given for an address that is no longer there.
            if (ownAddressOf(provider) != null && !storedForAnotherToo(provider)) loadApiKeyFromStorage(provider)
            fetchModelsForProvider(provider)
        }
    }

    // ========== Local Inference Server Selection ==========

    /**
     * Select a discovered server as the LLM endpoint.
     * Sets the base URL and fetches available models from the server.
     */
    fun selectServer(server: DiscoveredLlmServer) {
        val method = "selectServer"
        logInfo(method, "Selected a found server: type=${server.serverType}, models=${server.models.size}")

        _selectedServer.value = server

        // Set base URL to server's URL with /v1 suffix for OpenAI-compatible endpoint
        val baseUrl = when (server.serverType) {
            "ollama" -> "${server.url}/v1"  // Ollama needs /v1 for OpenAI-compat
            else -> "${server.url}/v1"      // Most servers use /v1
        }
        _llmBaseUrl.value = baseUrl
        logInfo(method, "Set the base URL to the found server")

        // If server reported models, use them directly
        if (server.models.isNotEmpty()) {
            _availableModels.value = server.models
            _llmModel.value = server.models.first()
            logInfo(method, "Using ${server.models.size} models from discovery")
        } else {
            // Otherwise fetch from the server's API
            changingProvider?.cancel()
            changingProvider = viewModelScope.launch {
                fetchModelsForProvider("local")
            }
        }
    }

    // Note: LLM Bus management methods (status, circuit breakers, distribution strategy,
    // provider priority, provider deletion) have been moved to LLMSettingsViewModel.

    /**
     * Fetch available models from API for a provider.
     * Falls back to static list if API call fails.
     */
    private suspend fun fetchModelsForProvider(provider: String) {
        val method = "fetchModelsForProvider"
        logInfo(method, "Fetching models for provider: $provider")

        try {
            // Map display name to provider ID for API
            val providerId = when (provider.lowercase()) {
                "openai" -> "openai"
                "openrouter" -> "openrouter"
                "anthropic" -> "anthropic"
                "google ai", "google" -> "google"
                "groq" -> "groq"
                "together ai", "together" -> "together"
                "local", "localai" -> "local"
                else -> provider.lowercase()
            }

            // Only fetch if we have an API key. The on-device
            // `mobile_local` provider is keyless by design — it talks to
            // a loopback server spawned by the Python adapter — so treat
            // it the same way as the `local` (Ollama) provider here.
            val keyless = runsWithoutKey(provider)
            val apiKey = if (keyless) "" else _apiKey.value
            if (apiKey.isEmpty() && !keyless) {
                logWarn(method, "No API key available, using static model list")
                return
            }

            val askedFor = Triple(_llmProvider.value, _apiKey.value, _llmBaseUrl.value)
            val result = apiClient.listModels(
                provider = providerId,
                apiKey = apiKey,
                baseUrl = providerAddress(provider, askedFor.third)
            )
            // An answer about a provider, a key or an address that is no longer in the form is not taken.
            if (askedFor != Triple(_llmProvider.value, _apiKey.value, _llmBaseUrl.value)) return
            val models = result.models

            // A static fallback is CACHED DATA, not this provider's catalogue
            // (CIRISAgent#1062). Auto-selecting from it is how a Groq user ends
            // up on an OpenAI model name that fails every request.
            if (!result.isLive) {
                logWarn(method, "Model list is ${result.source}, not live")
                _modelListWarning.value = result.error
            } else {
                _modelListWarning.value = null
            }

            if (models.isNotEmpty()) {
                _availableModels.value = models.map { it.id }
                logInfo(method, "Fetched ${models.size} models from API")

                // If current model is not in list, select first available
                if (_llmModel.value !in _availableModels.value && _availableModels.value.isNotEmpty()) {
                    _llmModel.value = _availableModels.value.first()
                }
            } else {
                logWarn(method, "API returned no models, keeping static list")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(method, "Failed to fetch models: ${errorForLog(e)}")
            // Keep static fallback
        }
    }

    /**
     * Update LLM model (BYOK mode only).
     */
    fun onModelChanged(model: String) {
        if (_isCirisProxy.value) {
            logWarn("onModelChanged", "Cannot change model in CIRIS Proxy mode")
            return
        }
        _llmModel.value = model
    }

    /**
     * Update base URL (BYOK mode only).
     */
    fun onBaseUrlChanged(url: String) {
        if (_isCirisProxy.value) {
            logWarn("onBaseUrlChanged", "Cannot change base URL in CIRIS Proxy mode")
            return
        }
        if (url == _llmBaseUrl.value) return
        _llmBaseUrl.value = url
        // A stored key was given for the address it was stored with. One that was typed is the person's to send.
        if (keyIsStored) forgetKey()
    }

    /**
     * Update API key (BYOK mode only).
     */
    fun onApiKeyChanged(key: String) {
        if (_isCirisProxy.value) {
            logWarn("onApiKeyChanged", "Cannot change API key in CIRIS Proxy mode")
            return
        }
        _apiKey.value = key
        keyIsStored = false
        if (key.isNotEmpty()) {
            _apiKeyMasked.value = key // Don't mask while typing
        }
    }

    /**
     * Save settings (BYOK mode only).
     * Saves to both secure storage and backend .env file.
     */
    fun saveSettings() {
        val method = "saveSettings"

        if (_isCirisProxy.value) {
            logWarn(method, "Cannot save settings in CIRIS Proxy mode")
            _errorMessage.value = ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.settings_managed_by_ciris")
            return
        }

        // As they are at the press: the form can change while the assistant answers.
        val provider = _llmProvider.value
        val key = _apiKey.value
        val address = _llmBaseUrl.value
        val model = _llmModel.value
        val running = _llmConfig.value
        logInfo(method, "Saving BYOK settings: provider=${_llmProvider.value}, model=${_llmModel.value}, own address=${_llmBaseUrl.value.isNotBlank()}")

        viewModelScope.launch {
            _isSaving.value = true
            _saveSuccess.value = false
            _errorMessage.value = null

            try {
                // Validate — the on-device `mobile_local` provider has no
                // external key. Everything else still requires one unless
                // the user is using the Ollama-style "local" provider.
                val providerLower = provider.lowercase()
                val isKeylessProvider = runsWithoutKey(provider) || providerLower == "on-device (local gemma 4)"
                if (key.isEmpty() && !isKeylessProvider) {
                    logWarn(method, "Validation failed: API key is required")
                    throw Exception("API key is required")
                }

                // Map provider display name to ID for API
                val providerId = when (providerLower) {
                    "openai" -> "openai"
                    "openrouter" -> "openrouter"
                    "anthropic" -> "anthropic"
                    "google ai", "google" -> "google"
                    "groq" -> "groq"
                    "together ai", "together" -> "together"
                    "local", "localai" -> "local"
                    LOCAL_ON_DEVICE_PROVIDER_ID, "on-device (local gemma 4)" -> LOCAL_ON_DEVICE_PROVIDER_ID
                    else -> providerLower
                }

                // Save to backend .env file first - this is the source of truth
                logInfo(method, "Calling API to update .env: provider=$providerId")
                val result = apiClient.updateLlmConfig(
                    provider = providerId,
                    // No key at all means "keep the one there is". For another provider, or at another address, that one is
                    // somebody else's: the word that stands for "no key" takes its place.
                    apiKey = when {
                        !isKeylessProvider -> key
                        running?.provider == provider && running.baseUrl.orEmpty() == address -> null
                        else -> "local"
                    },
                    baseUrl = address.ifEmpty { null },
                    model = model.takeIf { it.isNotEmpty() }
                )

                // Fail the save if backend update fails - the agent reads from .env, not local storage
                result.onFailure { e ->
                    logError(method, "API update failed: ${errorForLog(e)}")
                    throw Exception("Failed to update agent configuration: ${e.message}")
                }

                logInfo(method, "API update successful")

                // Only save to local storage AFTER backend succeeds (for quick UI access)
                secureStorage.save("llm_provider", provider).getOrThrow()
                secureStorage.save("llm_model", model).getOrThrow()
                secureStorage.save("llm_base_url", address).getOrThrow()
                if (key.isNotEmpty() && !isKeylessProvider) {
                    secureStorage.saveApiKey(provider, key).getOrThrow()
                    if (_llmProvider.value == provider && _apiKey.value == key) _apiKeyMasked.value = maskApiKey(key)
                }

                _saveSuccess.value = true
                logInfo(method, "Settings saved successfully")

            } catch (e: Exception) {
                logError(method, "Failed to save settings: ${errorForLog(e)}")
                _errorMessage.value = ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.settings_not_saved")
            } finally {
                _isSaving.value = false
            }
        }
    }

    // ========== Logout ==========

    /**
     * Logout - clears all tokens and notifies for navigation. The job ends with it, also where it failed and [onComplete] was
     * not called.
     */
    fun logout(onComplete: () -> Unit = {}): kotlinx.coroutines.Job {
        val method = "logout"
        logInfo(method, "Starting logout process")

        return viewModelScope.launch {
            try {
                // The session leaves secure storage: the access token (a
                // failure throws), then the refresh token, user info and the
                // recorded sign-in method (CIRISClient#51 — one list, in
                // auth/SignOut.kt, that a test reads).
                logDebug(method, "Clearing the session from secure storage")
                clearSession(secureStorage.asSessionStore())
                logInfo(method, "Session cleared")
                _signInMethod.value = null

                // Call logout API (revokes token server-side)
                logDebug(method, "Calling API logout")
                try {
                    apiClient.logout()
                    logInfo(method, "API logout successful")
                } catch (e: Exception) {
                    logWarn(method, "API logout failed (may already be logged out): ${errorForLog(e)}")
                }

                // Clear in-memory token to stop background polling with revoked token
                logDebug(method, "Clearing in-memory access token")
                (apiClient as? ai.ciris.mobile.shared.api.CIRISApiClient)?.clearAccessToken()

                logInfo(method, "Logout complete - invoking navigation callback")
                onComplete()

            } catch (e: Exception) {
                logError(method, "Logout failed: ${errorForLog(e)}")
                _errorMessage.value = ai.ciris.mobile.shared.localization.LocalizationHelper.getString("mobile.sign_out_failed")
            }
        }
    }

    // ========== Reset Setup ==========

    // State for reset operation
    private val _isResetting = MutableStateFlow(false)
    val isResetting: StateFlow<Boolean> = _isResetting.asStateFlow()

    private val _resetSuccess = MutableStateFlow(false)
    val resetSuccess: StateFlow<Boolean> = _resetSuccess.asStateFlow()

    /** Set up the AI assistant again couldn't clear its settings. It is said until the next press (CSD-022). */
    private val _resetFailed = MutableStateFlow(false)
    val resetFailed: StateFlow<Boolean> = _resetFailed.asStateFlow()

    /** Set up again is pressed anew: what the last press came to is no longer said. */
    fun forgetResetFailure() {
        _resetFailed.value = false
    }

    /**
     * Re-run setup wizard without wiping data.
     * Only deletes .env file - keeps databases, audit logs, signing keys, etc.
     * Use this to reconfigure LLM settings or fix auth issues.
     *
     * @param onSuccess Callback before app restart (for any cleanup)
     */
    fun rerunSetupWizard(onSuccess: () -> Unit = {}) {
        val method = "rerunSetupWizard"
        logInfo(method, "Re-running setup wizard - deleting .env only, keeping data")

        viewModelScope.launch {
            _isResetting.value = true
            _errorMessage.value = null
            _resetFailed.value = false

            try {
                // First what opens setup afterwards, then the clearing: without it the assistant would only be gone.
                setupDue.ask()
                // Only delete the .env file - keep everything else
                envFileUpdater.deleteEnvFile().getOrThrow()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logError(method, "Failed to re-run setup: ${errorForLog(e)}")
                runCatching { setupDue.done() }
                _resetFailed.value = true
                _isResetting.value = false
                return@launch
            }

            logInfo(method, ".env deleted successfully - restarting for setup")
            // The restart first: [onSuccess] ends this app session, and this view model with it (AppSessions).
            // Android ends the process here and a desktop closes; an iPhone signals the runtime and goes on.
            ai.ciris.mobile.shared.backend.BackendHold.hold()
            AppRestarter.restartApp()
            _resetSuccess.value = true
            onSuccess()
        }
    }

    /**
     * Factory reset - wipe ALL data and start fresh.
     * Deletes .env file, signing keys, databases, audit logs, etc.
     * Use this to completely reset the agent to first-run state.
     *
     * @param onSuccess Callback before app restart (for any cleanup)
     */
    fun factoryReset(onSuccess: () -> Unit = {}) {
        val method = "factoryReset"
        logInfo(method, "Factory reset - wiping ALL data including databases and signing keys")

        viewModelScope.launch {
            _isResetting.value = true
            _errorMessage.value = null

            try {
                // Clear the signing key and data directory (databases, audit logs, etc.)
                logInfo(method, "Clearing signing key and data directory...")
                envFileUpdater.clearSigningKey().getOrThrow()
                logInfo(method, "Signing key and data cleared")

                // Delete the .env file
                envFileUpdater.deleteEnvFile().getOrThrow()

                logInfo(method, "Factory reset complete - restarting app for setup wizard")
                _resetSuccess.value = true

                // Invoke callback for any cleanup before restart
                onSuccess()

                // Small delay to let UI update
                kotlinx.coroutines.delay(100)

                // Restart the app completely
                logInfo(method, "Triggering app restart...")
                AppRestarter.restartApp()

            } catch (e: Exception) {
                logError(method, "Failed to factory reset: ${errorForLog(e)}")
                _errorMessage.value = "Failed to factory reset: ${e.message}"
                _isResetting.value = false
            }
        }
    }

    /**
     * Legacy method for backwards compatibility.
     * Now calls factoryReset() for full wipe behavior.
     */
    @Deprecated("Use rerunSetupWizard() or factoryReset() instead", ReplaceWith("factoryReset(onSuccess)"))
    fun resetSetup(onSuccess: () -> Unit = {}) {
        factoryReset(onSuccess)
    }

    /**
     * Clear reset success state.
     */
    fun clearResetSuccess() {
        _resetSuccess.value = false
    }

    // ========== Utilities ==========

    /**
     * Mask API key for display.
     */
    private fun maskApiKey(key: String): String {
        return when {
            key.length <= 8 -> "****"
            else -> "${key.take(4)}${"*".repeat(key.length - 8)}${key.takeLast(4)}"
        }
    }

    /**
     * Clear error message.
     */
    fun clearError() {
        _errorMessage.value = null
    }

    /**
     * Clear success message.
     */
    fun clearSuccess() {
        _saveSuccess.value = false
    }

    /**
     * Switch from CIRIS Proxy to BYOK mode.
     * This allows users to configure their own LLM provider.
     */
    fun switchToByokMode() {
        val method = "switchToByokMode"
        logInfo(method, "Switching from CIRIS Proxy to BYOK mode")

        _isCirisProxy.value = false
        // Set default provider for BYOK
        _llmProvider.value = "openai"
        _llmModel.value = ""
        _llmBaseUrl.value = ""
        _apiKey.value = ""
        _apiKeyMasked.value = ""

        // Clear available models since provider changed
        _availableModels.value = emptyList()

        logInfo(method, "Switched to BYOK mode, user can now configure their provider")
    }

    /**
     * Get display name for provider.
     */
    fun getProviderDisplayName(provider: String): String {
        return availableProviders.find { it.first == provider }?.second ?: provider
    }

    // ========== Display Settings ==========

    /**
     * Toggle live background on/off.
     * Persists to secure storage immediately.
     */
    fun toggleLiveBackground(enabled: Boolean) {
        val method = "toggleLiveBackground"
        logInfo(method, "Setting live background to: $enabled")

        _liveBackgroundEnabled.value = enabled
        lookKeeper.keep(LookChoice.LIVE_BACKGROUND, enabled.toString())
    }

    /**
     * User override for the cell-viz capability gate.
     *
     * When enabled, the Interact screen renders the legacy cylinder
     * visualization regardless of what [probeCellVizCapability] reports.
     * Useful for users who prefer the classic look or have motion sensitivity.
     * Persists to secure storage immediately.
     */
    fun toggleForceClassicViz(enabled: Boolean) {
        val method = "toggleForceClassicViz"
        logInfo(method, "Setting force-classic-viz to: $enabled")

        _forceClassicViz.value = enabled
        lookKeeper.keep(LookChoice.CLASSIC_VIZ, enabled.toString())
    }

    /**
     * Update the cell-viz tuning config. The caller passes a partially
     * edited [CellVizConfig]; [CellVizConfig.sanitized] forces every
     * numeric field back into bounds before both the StateFlow and the
     * secure-storage layer see it — so the renderer and the persisted
     * surface always agree on what's safe.
     */
    fun updateCellVizConfig(config: CellVizConfig) {
        val sanitized = config.sanitized()
        _cellVizConfig.value = sanitized
        vizKeeper.keep(sanitized)
    }

    /**
     * Reset every cell-viz tunable to its [CellVizConfig] default and
     * wipe the persisted `viz_config_*` keys from secure storage. What was set
     * is kept nowhere, so the Visualization Settings screen asks first.
     */
    fun resetCellVizConfig() {
        logInfo("resetCellVizConfig", "Resetting cell viz config to DEFAULT")
        _cellVizConfig.value = CellVizConfig.DEFAULT
        vizKeeper.forget()
    }

    /**
     * Set color theme.
     * Persists to secure storage immediately.
     */
    fun setColorTheme(theme: ColorTheme) {
        val method = "setColorTheme"
        logInfo(method, "Setting color theme to: $theme")

        _colorTheme.value = theme
        lookKeeper.keep(LookChoice.THEME, theme.name)
    }

    /**
     * Set brightness preference (Dark, Light, or System).
     * Persists to secure storage immediately.
     */
    fun setBrightnessPreference(brightness: BrightnessPreference) {
        val method = "setBrightnessPreference"
        logInfo(method, "Setting brightness preference to: $brightness")

        _brightnessPreference.value = brightness
        lookKeeper.keep(LookChoice.BRIGHTNESS, brightness.name)
    }

    // ========== Location Settings ==========

    /**
     * Search for locations matching the query.
     * Debounces input with 300ms delay.
     */
    fun searchLocations(query: String) {
        _locationSearchQuery.value = query

        // An edit lets the old answer go. Fewer than two characters are never asked.
        locationSearchJob?.cancel()
        _places.value = LlmRead.Idle
        _placesOpen.value = query.length >= MIN_PLACE_QUERY
        if (query.length < MIN_PLACE_QUERY) return

        locationSearchJob = viewModelScope.launch {
            delay(300) // Debounce
            _places.value = LlmRead.Loading
            // The AI assistant takes no longer search, and no city has a longer name.
            _places.value = answerOf("the place search") {
                apiClient.searchLocations(query = query.take(MAX_PLACE_QUERY), limit = 10).results
            }
        }
    }

    /**
     * Save the place that was picked, once for one press. What the AI assistant holds then is read again whatever came back:
     * no answer is not its no, and its yes is not drawn as a reading.
     */
    fun selectLocation(location: LocationResultData) {
        if (_savingPlace.value) return
        locationSearchJob?.cancel()
        _savingPlace.value = true
        _placeNotSaved.value = null
        _placesOpen.value = false
        _locationSearchQuery.value = location.displayName

        viewModelScope.launch {
            _placeNotSaved.value = try {
                if (apiClient.updateUserLocation(location).success) null else PlaceNotSaved(location.displayName, known = true)
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
                PlaceNotSaved(location.displayName, known = false)
            } catch (e: Exception) {
                PlaceNotSaved(location.displayName, known = AssistantSaid.of(e) is AssistantSaid.Declined)
            }
            _savingPlace.value = false
            readPlace()
        }
    }

    /**
     * Clear the location search: the text and what it found.
     */
    fun clearLocationSearch() {
        locationSearchJob?.cancel()
        _locationSearchQuery.value = ""
        _places.value = LlmRead.Idle
        _placesOpen.value = false
    }
}
