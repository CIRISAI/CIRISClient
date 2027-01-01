package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RuntimeActionDeclined
import ai.ciris.mobile.shared.models.DistributionStrategy
import ai.ciris.mobile.shared.models.LlmBusStatus
import ai.ciris.mobile.shared.models.LlmProviderStatus
import ai.ciris.mobile.shared.models.ProviderPriority
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Adapter item for display in the LLM Settings screen.
 * Shows adapters that provide LLM services.
 */
data class LlmAdapterItem(
    val adapterId: String,
    val adapterType: String,
    val isRunning: Boolean,
    val servicesRegistered: List<String>,
)

/** Whether an adapter brings a model: a service of it is the LLM one (`LLM`, or `global:llm:<class>` for all handlers). */
internal fun bringsModel(servicesRegistered: List<String>): Boolean =
    servicesRegistered.any { service -> service.split(':').any { it.equals("LLM", ignoreCase = true) } }

/**
 * One read of this screen, as far as it has come (CSD-021 §2.1). Asking again drops the old answer first, so nothing is
 * drawn from an answer that is not there: not a figure, not "none", not a switch.
 */
sealed interface LlmRead<out T> {
    data object Idle : LlmRead<Nothing>
    data object Loading : LlmRead<Nothing>
    data class Ok<T>(val value: T) : LlmRead<T>
    data class Failed(val failure: ReadFailure) : LlmRead<Nothing>
}

/** What was answered; null before it, while the read is out, and after it failed. */
fun <T> LlmRead<T>.answer(): T? = (this as? LlmRead.Ok)?.value

/**
 * What [read] was answered, or why there is no answer. Let go by the next question it ends without a word; a time limit
 * inside the call is a cancellation too, and is no answer. [failed] is told the error's kind and never its message: a
 * place search's names the place.
 */
internal suspend fun <T> llmAnswerOf(failed: (String?) -> Unit, read: suspend () -> T): LlmRead<T> = try {
    LlmRead.Ok(read())
} catch (e: kotlinx.coroutines.CancellationException) {
    if (!currentCoroutineContext().isActive) throw e
    LlmRead.Failed(ReadFailure.Failed(null))
} catch (e: Exception) {
    failed(e::class.simpleName)
    LlmRead.Failed(ReadFailure.of(e).servedEverywhere())
}

/** The word of the block's state tag. A list that ANSWERED with nothing is `empty`, and no other. */
fun LlmRead<*>.stateWord(): String = when (this) {
    LlmRead.Idle -> "idle"
    LlmRead.Loading -> "loading"
    is LlmRead.Failed -> "error"
    is LlmRead.Ok<*> -> if ((value as? List<*>)?.isEmpty() == true) "empty" else "populated"
}

/** The parts of the page that each say what their last write came to, in a line of their own. */
enum class LlmPart { SECTIONS, ADD, ADVANCED }

/**
 * LLM Settings ViewModel
 *
 * Manages LLM Bus runtime configuration:
 * - Bus status and provider list
 * - LLM-capable adapters: reload and remove
 * - Distribution strategy
 * - Circuit breaker management
 * - Provider priority management
 * - CIRIS hosted AI, off and on again
 *
 * One write at a time. A write that is not done says so in the part of the page it was made in.
 */
class LLMSettingsViewModel(
    private val apiClient: CIRISApiClient,
    /** `GET /v1/auth/owner-hint`: how this node's owner signs in. Null is a failed read or no owner. */
    private val ownerHint: suspend () -> ai.ciris.mobile.shared.models.OwnerHint? = { apiClient.getOwnerHint() },
    /** `POST /v1/system/llm/ciris-services/enable`, as the agent answers it. */
    private val enableHosted: suspend () -> ai.ciris.mobile.shared.models.SimpleResponse = { apiClient.enableCirisServices() },
) : ViewModel() {

    companion object {
        private const val TAG = "LLMSettingsViewModel"

        /** How long a line on a write stays: it is a sentence or two, and names a reason. */
        const val SAID_FOR_MS = 10_000L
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

    private fun logInfo(method: String, message: String) = log("INFO", method, message)
    private fun logWarn(method: String, message: String) = log("WARN", method, message)

    // ========== State Flows ==========

    // The page's reads. Hosted AI's own is whether it is allowed (`disabled: false`).
    private val _busRead = MutableStateFlow<LlmRead<LlmBusStatus>>(LlmRead.Idle)
    val busRead: StateFlow<LlmRead<LlmBusStatus>> = _busRead.asStateFlow()
    private val _adaptersRead = MutableStateFlow<LlmRead<List<LlmAdapterItem>>>(LlmRead.Idle)
    val adaptersRead: StateFlow<LlmRead<List<LlmAdapterItem>>> = _adaptersRead.asStateFlow()
    private val _providersRead = MutableStateFlow<LlmRead<List<LlmProviderStatus>>>(LlmRead.Idle)
    val providersRead: StateFlow<LlmRead<List<LlmProviderStatus>>> = _providersRead.asStateFlow()
    private val _hostedRead = MutableStateFlow<LlmRead<Boolean>>(LlmRead.Idle)
    val hostedRead: StateFlow<LlmRead<Boolean>> = _hostedRead.asStateFlow()

    // Operation in progress (prevents concurrent operations)
    private val _operationInProgress = MutableStateFlow(false)
    val operationInProgress: StateFlow<Boolean> = _operationInProgress.asStateFlow()

    /** What the last write of each part came to, while its line stays: declined, or not known. A done one says nothing. */
    private val _said = MutableStateFlow<Map<LlmPart, AssistantSaid>>(emptyMap())
    val said: StateFlow<Map<LlmPart, AssistantSaid>> = _said.asStateFlow()

    // Section expansion states
    private val _statusExpanded = MutableStateFlow(true)
    val statusExpanded: StateFlow<Boolean> = _statusExpanded.asStateFlow()

    private val _adaptersExpanded = MutableStateFlow(false)
    val adaptersExpanded: StateFlow<Boolean> = _adaptersExpanded.asStateFlow()

    private val _providersExpanded = MutableStateFlow(false)
    val providersExpanded: StateFlow<Boolean> = _providersExpanded.asStateFlow()

    private val _addProviderExpanded = MutableStateFlow(false)
    val addProviderExpanded: StateFlow<Boolean> = _addProviderExpanded.asStateFlow()

    private val _localServersExpanded = MutableStateFlow(false)
    val localServersExpanded: StateFlow<Boolean> = _localServersExpanded.asStateFlow()

    private val _advancedExpanded = MutableStateFlow(false)
    val advancedExpanded: StateFlow<Boolean> = _advancedExpanded.asStateFlow()

    /**
     * Whether hosted AI may be turned on here (CIRISClient#389): only for an owner who signed in with
     * Google or Apple. UNKNOWN until the node says how its owner signs in.
     */
    private val _hostedAiOffer = MutableStateFlow(HostedAiOffer.UNKNOWN)
    val hostedAiOffer: StateFlow<HostedAiOffer> = _hostedAiOffer.asStateFlow()

    /** Ask the node how its owner signs in. A failed read leaves UNKNOWN: nothing offered, nothing claimed. */
    suspend fun readHostedAiOffer() {
        _hostedAiOffer.value = HostedAiOffer.UNKNOWN
        _hostedAiOffer.value = try {
            hostedAiOfferFor(ownerHint())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            HostedAiOffer.UNKNOWN
        }
    }

    // The adapter, and the provider, whose removal is being asked about
    private val _adapterPendingRemoval = MutableStateFlow<LlmAdapterItem?>(null)
    val adapterPendingRemoval: StateFlow<LlmAdapterItem?> = _adapterPendingRemoval.asStateFlow()
    private val _providerPendingDelete = MutableStateFlow<String?>(null)
    val providerPendingDelete: StateFlow<String?> = _providerPendingDelete.asStateFlow()

    // ========== Initialization ==========

    /**
     * The page is opened (CIRISClient#701): nothing is read yet, nothing half asked about, no outcome of the last visit.
     * What was opened stays open (CSD-021), and a write that is still out goes on.
     */
    fun enter() {
        LlmPart.entries.forEach { say(it, null) }
        loadStatus()
    }

    /** Ask everything this view model reads: how the owner signs in, hosted AI, the adapters, the bus and the providers. */
    fun loadStatus() {
        askOwner()
        askHosted()
        askAdapters()
        askBus()
        askProviders()
    }

    /**
     * Refresh status (alias for loadStatus).
     */
    fun refresh() = loadStatus()

    // The question that is out for each read; asking again lets the older one go, its answer included.
    private val asking = mutableMapOf<String, Job>()

    private fun <T> ask(what: String, into: MutableStateFlow<LlmRead<T>>, read: suspend () -> T) {
        asking.remove(what)?.cancel()
        into.value = LlmRead.Loading
        asking[what] = viewModelScope.launch {
            into.value = try {
                LlmRead.Ok(read())
            } catch (e: CancellationException) {
                failedUnlessLetGo(e)
            } catch (e: Exception) {
                logWarn("ask", "$what was not answered: ${errorForLog(e)}")
                LlmRead.Failed(ReadFailure.of(e).servedEverywhere())
            }
        }
    }

    /** A time limit inside a call looks like a cancellation too, and is a call that got no answer. */
    private suspend fun failedUnlessLetGo(e: CancellationException): LlmRead.Failed {
        if (!currentCoroutineContext().isActive) throw e
        return LlmRead.Failed(ReadFailure.Failed(null))
    }

    private fun askOwner() {
        asking.remove("owner")?.cancel()
        asking["owner"] = viewModelScope.launch { readHostedAiOffer() }
    }

    private fun askHosted() = ask("hosted", _hostedRead) { apiClient.getCirisServicesStatus() }

    // A row goes with the answer it came from, and what was being asked about it goes with the row.
    private fun askAdapters() {
        _adapterPendingRemoval.value = null
        ask("adapters", _adaptersRead) {
            apiClient.listAdapters().adapters
                .filter { bringsModel(it.servicesRegistered) }
                .map { LlmAdapterItem(it.adapterId, it.adapterType, it.isRunning, it.servicesRegistered) }
        }
    }

    private fun askBus() = ask("bus", _busRead) { apiClient.getLlmBusStatus() }

    private fun askProviders() {
        _providerPendingDelete.value = null
        ask("providers", _providersRead) { apiClient.getLlmProviders() }
    }

    // ========== Writes ==========

    private val linesUp = mutableMapOf<LlmPart, Job>()

    /** Put up the line of [part], for as long as it stays; null takes it down. */
    private fun say(part: LlmPart, what: AssistantSaid?) {
        linesUp.remove(part)?.cancel()
        _said.update { if (what == null) it - part else it + (part to what) }
        if (what != null) linesUp[part] = viewModelScope.launch {
            delay(SAID_FOR_MS)
            _said.update { it - part }
        }
    }

    /**
     * One write, sent once. [send] returns when the AI assistant said that it is done, and everything is read again;
     * otherwise [part] says that it was declined, or that this isn't known, and what it may have changed is read again
     * ([observe]). While one write is out no other starts.
     */
    private fun write(method: String, part: LlmPart, observe: () -> Unit, send: suspend () -> Unit) {
        if (_operationInProgress.value) {
            logWarn(method, "Operation already in progress")
            return
        }
        _operationInProgress.value = true
        say(part, null)
        viewModelScope.launch {
            try {
                send()
                logInfo(method, "Done")
                loadStatus()
            } catch (e: Exception) {
                if (e is CancellationException && !currentCoroutineContext().isActive) throw e
                val came = AssistantSaid.of(e)
                logWarn(method, "Not done: ${came::class.simpleName}")
                say(part, came)
                observe()
            } finally {
                _operationInProgress.value = false
            }
        }
    }

    /** An answer that says it was not done is a no, with its own reason. */
    private fun doneOrDeclined(success: Boolean, message: String?) {
        if (!success) throw RuntimeActionDeclined(message.orEmpty())
    }

    // ========== Adapter CRUD ==========

    /**
     * Reload an adapter with its current configuration.
     */
    fun reloadAdapter(adapterId: String) = write("reloadAdapter", LlmPart.SECTIONS, ::askAdapters) {
        apiClient.reloadAdapter(adapterId).let { doneOrDeclined(it.success, it.message) }
    }

    /** Remove was pressed: it is asked about first, because nothing on this page puts an adapter back. */
    fun requestRemoveAdapter(adapter: LlmAdapterItem) {
        say(LlmPart.SECTIONS, null)
        _adapterPendingRemoval.value = adapter
    }

    fun cancelRemoveAdapter() {
        _adapterPendingRemoval.value = null
    }

    fun confirmRemoveAdapter() {
        val adapter = _adapterPendingRemoval.value ?: return
        _adapterPendingRemoval.value = null
        write("removeAdapter", LlmPart.SECTIONS, ::askAdapters) {
            apiClient.removeAdapter(adapter.adapterId).let { doneOrDeclined(it.success, it.message) }
        }
    }

    // ========== Distribution Strategy ==========

    /**
     * Update the distribution strategy for the LLM Bus.
     */
    fun updateDistributionStrategy(strategy: DistributionStrategy) = write("updateDistributionStrategy", LlmPart.ADVANCED, ::askBus) {
        apiClient.updateLlmDistributionStrategy(strategy).let { doneOrDeclined(it.success, it.message) }
    }

    // ========== Circuit Breaker Management ==========

    /**
     * Reset a circuit breaker for a specific provider.
     */
    fun resetCircuitBreaker(providerName: String, force: Boolean = false) = write("resetCircuitBreaker", LlmPart.ADVANCED, ::askProviders) {
        apiClient.resetLlmCircuitBreaker(providerName, force).let { doneOrDeclined(it.success, it.message) }
    }

    /**
     * Update circuit breaker configuration for a provider.
     */
    fun updateCircuitBreakerConfig(
        providerName: String,
        failureThreshold: Int? = null,
        recoveryTimeoutSeconds: Float? = null,
        successThreshold: Int? = null,
        timeoutDurationSeconds: Float? = null
    ) = write("updateCircuitBreakerConfig", LlmPart.ADVANCED, ::askProviders) {
        apiClient.updateLlmCircuitBreakerConfig(
            providerName = providerName,
            failureThreshold = failureThreshold,
            recoveryTimeoutSeconds = recoveryTimeoutSeconds,
            successThreshold = successThreshold,
            timeoutDurationSeconds = timeoutDurationSeconds
        ).let { doneOrDeclined(it.success, it.message) }
    }

    // ========== Provider Priority Management ==========

    /**
     * Update a provider's priority level.
     *
     * @param providerName Name of the provider to update
     * @param priority New priority level
     */
    fun updateProviderPriority(providerName: String, priority: ProviderPriority) = write("updateProviderPriority", LlmPart.ADVANCED, ::askProviders) {
        apiClient.updateLlmProviderPriority(providerName, priority).let { doneOrDeclined(it.success, it.message) }
    }

    /**
     * Remove was pressed on a provider. Every one is asked about first (CIRISClient#690): what goes and what stays depends
     * on where the AI assistant has it from (the page's `removalEffectKey`), and no key is kept here.
     */
    fun requestDeleteProvider(providerName: String) {
        say(LlmPart.SECTIONS, null)
        _providerPendingDelete.value = providerName
    }

    /**
     * Cancel the pending provider deletion.
     */
    fun cancelDeleteProvider() {
        _providerPendingDelete.value = null
    }

    /**
     * Confirm deletion of the provider that was asked about.
     */
    fun confirmDeleteProvider() {
        val providerName = _providerPendingDelete.value ?: return
        _providerPendingDelete.value = null
        write("deleteProvider", LlmPart.SECTIONS, ::askProviders) {
            apiClient.deleteLlmProvider(providerName).let { doneOrDeclined(it.success, it.message) }
        }
    }

    // ========== Add Provider ==========

    /**
     * Add a discovered local server as an LLM provider: its address, its label as the name, and [selectedModel] (or its
     * only one). Every server speaks the OpenAI-compatible API (`local`), and none needs a key.
     */
    fun addDiscoveredServerAsProvider(
        server: DiscoveredLlmServer,
        priority: ProviderPriority = ProviderPriority.FALLBACK,
        selectedModel: String? = null
    ) = write("addDiscoveredServerAsProvider", LlmPart.ADD, ::askProviders) {
        apiClient.addLlmProvider(
            providerId = "local",
            providerBaseUrl = server.url,
            name = server.label.replace(":", "_").replace(" ", "_"),
            model = selectedModel ?: server.models.firstOrNull(),
            apiKey = null,  // Local servers don't need API keys
            priority = priority
        ).let { doneOrDeclined(it.success, it.message) }
    }

    /**
     * Add a cloud provider with the person's key and the model they chose, at the provider's own address. The key is sent
     * once and kept nowhere here.
     */
    fun addCloudProvider(
        provider: CloudProvider,
        apiKey: String,
        model: String,
        priority: ProviderPriority = ProviderPriority.FALLBACK
    ) = write("addCloudProvider", LlmPart.ADD, ::askProviders) {
        apiClient.addLlmProvider(
            providerId = provider.id,
            providerBaseUrl = provider.baseUrl,
            name = "${provider.id}_byok",
            model = model,
            apiKey = apiKey,
            priority = priority
        ).let { doneOrDeclined(it.success, it.message) }
    }

    // ========== Section Toggle Methods ==========

    fun toggleStatusExpanded() {
        _statusExpanded.value = !_statusExpanded.value
    }

    fun toggleAdaptersExpanded() {
        _adaptersExpanded.value = !_adaptersExpanded.value
        _adapterPendingRemoval.value = null
    }

    fun toggleProvidersExpanded() {
        _providersExpanded.value = !_providersExpanded.value
        _providerPendingDelete.value = null
    }

    fun toggleAddProviderExpanded() {
        _addProviderExpanded.value = !_addProviderExpanded.value
    }

    fun toggleLocalServersExpanded() {
        _localServersExpanded.value = !_localServersExpanded.value
    }

    fun toggleAdvancedExpanded() {
        _advancedExpanded.value = !_advancedExpanded.value
    }

    // ========== CIRIS Services ==========

    /**
     * Turn CIRIS hosted services off: the one route for it, which unregisters CIRIS's own providers and sets the flag. No
     * provider is removed one by one here: `local_primary` is the person's own server (CIRISClient#690).
     */
    fun disableCirisServices(part: LlmPart = LlmPart.ADVANCED) = write("disableCirisServices", part, ::askHosted) {
        doneOrDeclined(apiClient.disableCirisServices().success, null)
    }

    /**
     * Turn CIRIS hosted services back on (CSD-021 §6.4). The flag is cleared at once, so the status read again says that
     * they are allowed; the providers themselves come back at the AI assistant's next restart.
     */
    fun enableCirisServices(part: LlmPart = LlmPart.ADVANCED) {
        val method = "enableCirisServices"
        if (_hostedAiOffer.value != HostedAiOffer.OFFERED) {
            // Hosted AI needs a Google or Apple owner (CIRISClient#389); nothing is sent for anyone else.
            logWarn(method, "Not sent: hosted AI is ${_hostedAiOffer.value} for this owner")
            return
        }
        write(method, part, ::askHosted) { doneOrDeclined(enableHosted().success, null) }
    }
}
