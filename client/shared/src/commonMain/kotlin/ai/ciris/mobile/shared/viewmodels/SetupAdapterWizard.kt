package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.ConfigCompleteData
import ai.ciris.mobile.shared.models.ConfigSessionData
import ai.ciris.mobile.shared.models.ConfigStepResultData
import ai.ciris.mobile.shared.models.DiscoveredItemData
import ai.ciris.mobile.shared.models.LoadableAdaptersData
import ai.ciris.mobile.shared.models.SelectOptionData
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "SetupAdapterWizard"

/** The agent's adapter-configuration calls, supplied by the host (the agent's own setup routes). */
interface AdapterWizardApi {
    suspend fun getLoadableAdapters(): LoadableAdaptersData
    suspend fun startAdapterConfiguration(adapterType: String): ConfigSessionData
    suspend fun executeConfigurationStep(sessionId: String, stepData: Map<String, String>): ConfigStepResultData
    suspend fun getConfigurationSessionStatus(sessionId: String): ConfigSessionData
    suspend fun completeAdapterConfiguration(sessionId: String): ConfigCompleteData
}

data class AdapterWizardState(
    val open: Boolean = false,
    val adapterType: String? = null,
    val session: ConfigSessionData? = null,
    val loading: Boolean = false,
    /** The step's failure as the agent gave it (English); null when none. */
    val error: String? = null,
    val discoveredItems: List<DiscoveredItemData> = emptyList(),
    val discoveryExecuted: Boolean = false,
    val selectOptions: List<SelectOptionData> = emptyList(),
    val oauthUrl: String? = null,
    val awaitingOAuthCallback: Boolean = false,
)

/**
 * **An adapter's own setup wizard, from the agent step's Advanced** (tools and adapters).
 *
 * The steps are data the agent serves (discovery, select, input, OAuth, confirm), driven one at a time. This is
 * the one part of first run that talks to the AGENT before Apply: an adapter's OAuth step needs its session live
 * while the person signs in elsewhere, so it cannot be held for Apply. The configuration it collects is handed
 * back through [onConfigured] into the change set and sent with the agent's setup at Apply.
 */
class AdapterSetupWizard(
    private val scope: CoroutineScope,
    private val onConfigured: (adapterType: String, config: Map<String, String>) -> Unit,
) {
    private val _state = MutableStateFlow(AdapterWizardState())
    val state: StateFlow<AdapterWizardState> = _state.asStateFlow()

    private var api: AdapterWizardApi? = null
    private var oauthPoll: Job? = null

    fun setApi(api: AdapterWizardApi) {
        this.api = api
    }

    private fun update(f: (AdapterWizardState) -> AdapterWizardState) {
        _state.value = f(_state.value)
    }

    fun start(adapterType: String) {
        val api = api ?: run {
            update { it.copy(error = "Configuration not available") }
            return
        }
        scope.launch {
            update { AdapterWizardState(open = true, adapterType = adapterType, loading = true) }
            try {
                val session = api.startAdapterConfiguration(adapterType)
                update { it.copy(session = session, loading = false) }
                prepare(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "start: ${errorForLog(e)}")
                update { it.copy(error = "Failed to start wizard: ${e.message}", loading = false) }
            }
        }
    }

    /** Discovery runs by itself; a select step fetches its options. */
    private suspend fun prepare(session: ConfigSessionData) {
        when (session.currentStep?.stepType) {
            "discovery" -> discover(session)
            "select" -> fetchOptions(session)
        }
    }

    fun executeDiscovery() {
        val session = _state.value.session ?: return
        scope.launch {
            update { it.copy(loading = true, error = null) }
            try {
                discover(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update { it.copy(error = "Discovery failed: ${e.message}", loading = false) }
            }
        }
    }

    private suspend fun discover(session: ConfigSessionData) {
        val api = api ?: return
        val result = api.executeConfigurationStep(session.sessionId, emptyMap())
        update {
            it.copy(
                discoveryExecuted = true,
                discoveredItems = result.discoveredItems,
                loading = false,
                session = result.nextStepIndex?.let { n -> session.copy(currentStepIndex = n) } ?: it.session,
            )
        }
    }

    private suspend fun fetchOptions(session: ConfigSessionData) {
        val api = api ?: return
        try {
            val result = api.executeConfigurationStep(session.sessionId, emptyMap())
            if (result.selectOptions.isNotEmpty()) update { it.copy(selectOptions = result.selectOptions) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlatformLogger.e(TAG, "fetchOptions: ${errorForLog(e)}")
        }
    }

    fun selectDiscovered(item: DiscoveredItemData) = submit(mapOf("selected_url" to item.value, "selected_id" to item.id), "Failed to select item")

    fun submitManualUrl(url: String) = submit(mapOf("manual_url" to url), "Failed to submit URL")

    fun submitStep(stepData: Map<String, String>) = submit(stepData, "Failed to submit step")

    private fun submit(stepData: Map<String, String>, failure: String) {
        val session = _state.value.session ?: return
        val api = api ?: return
        scope.launch {
            update { it.copy(loading = true, error = null) }
            try {
                advanced(session, api.executeConfigurationStep(session.sessionId, stepData))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update { it.copy(error = "$failure: ${e.message}", loading = false) }
            }
        }
    }

    fun startOAuth() {
        val session = _state.value.session ?: return
        val api = api ?: return
        scope.launch {
            update { it.copy(loading = true, error = null) }
            try {
                val result = api.executeConfigurationStep(session.sessionId, mapOf("callback_base_url" to "http://127.0.0.1:8080"))
                val url = result.oauthUrl
                if (url != null) {
                    update { it.copy(oauthUrl = url, awaitingOAuthCallback = true, loading = false) }
                    pollOAuth(session.sessionId)
                } else {
                    update { it.copy(error = "Failed to get OAuth URL", loading = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                update { it.copy(error = "OAuth initiation failed: ${e.message}", loading = false) }
            }
        }
    }

    private fun pollOAuth(sessionId: String) {
        val api = api ?: return
        oauthPoll?.cancel()
        oauthPoll = scope.launch {
            var attempts = 0
            while (isActive && attempts < 120 && _state.value.awaitingOAuthCallback) {
                delay(1000)
                attempts++
                try {
                    val updated = api.getConfigurationSessionStatus(sessionId)
                    val current = _state.value.session
                    if (current != null && updated.currentStepIndex > current.currentStepIndex) {
                        update { it.copy(awaitingOAuthCallback = false, oauthUrl = null) }
                        moved(updated)
                        return@launch
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (attempts % 10 == 0) PlatformLogger.e(TAG, "OAuth poll #$attempts failed: ${errorForLog(e)}")
                }
            }
            if (_state.value.awaitingOAuthCallback) {
                update { it.copy(awaitingOAuthCallback = false, error = "OAuth authentication timed out. Please try again.") }
            }
        }
    }

    /** On resume: the OAuth may have finished while the app was in the background. */
    fun checkOAuthOnResume() {
        if (!_state.value.awaitingOAuthCallback) return
        val session = _state.value.session ?: return
        val api = api ?: return
        scope.launch {
            try {
                val updated = api.getConfigurationSessionStatus(session.sessionId)
                if (updated.currentStepIndex > session.currentStepIndex) {
                    update { it.copy(awaitingOAuthCallback = false, oauthUrl = null) }
                    oauthPoll?.cancel()
                    moved(updated)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.e(TAG, "checkOAuthOnResume: ${errorForLog(e)}")
            }
        }
    }

    private suspend fun moved(session: ConfigSessionData) {
        update { it.copy(session = session, discoveredItems = emptyList(), discoveryExecuted = false, selectOptions = emptyList()) }
        if (session.currentStepIndex >= session.totalSteps) return complete(session)
        prepare(session)
    }

    private suspend fun advanced(session: ConfigSessionData, result: ConfigStepResultData) {
        val api = api ?: return
        try {
            val updated = api.getConfigurationSessionStatus(session.sessionId)
            if (updated.currentStepIndex >= updated.totalSteps) return complete(updated)
            update { it.copy(session = updated, discoveredItems = emptyList(), discoveryExecuted = false, selectOptions = emptyList(), loading = false) }
            prepare(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            update { it.copy(loading = false) }
            if (result.nextStepIndex != null && result.nextStepIndex >= session.totalSteps) complete(session)
        }
    }

    private suspend fun complete(session: ConfigSessionData) {
        val api = api ?: return
        val type = _state.value.adapterType
        try {
            api.completeAdapterConfiguration(session.sessionId)
            if (type != null) onConfigured(type, session.collectedConfig)
            close()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            update { it.copy(error = "Failed to apply configuration: ${e.message}", loading = false) }
        }
    }

    fun back() = update { it.copy(session = null, error = null) }

    fun close() {
        oauthPoll?.cancel()
        _state.value = AdapterWizardState()
    }
}
