package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.PollPace
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.ServiceProvider
import ai.ciris.mobile.shared.ui.screens.ServicesData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Shared ViewModel for services screen
 * Based on ~/CIRISGUI-Standalone/apps/agui/app/services/page.tsx
 *
 * Features:
 * - Service registry polling
 * - Service health monitoring
 * - Circuit breaker management
 * - Service diagnostics
 * - Auto-refresh with configurable interval
 */
class ServicesViewModel(
    private val apiClient: CIRISApiClient
) : ViewModel() {

    companion object {
        private const val TAG = "ServicesViewModel"
        private const val POLL_INTERVAL_MS = 10000L // 10 seconds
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

    // Services data state
    private val _servicesData = MutableStateFlow(ServicesData())
    val servicesData: StateFlow<ServicesData> = _servicesData.asStateFlow()

    // Loading state: the read the screen's opening or a press of Refresh asked for is out. A timed read keeps the last
    // answer and is not one.
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // Error state
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // Status message for user feedback
    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Expansion state - tracks which services are expanded (persists during session)
    private val _expandedServiceIds = MutableStateFlow<Set<String>>(emptySet())
    val expandedServiceIds: StateFlow<Set<String>> = _expandedServiceIds.asStateFlow()

    /**
     * Toggle service expansion state.
     */
    fun toggleServiceExpanded(serviceId: String) {
        val current = _expandedServiceIds.value
        _expandedServiceIds.value = if (serviceId in current) {
            current - serviceId
        } else {
            current + serviceId
        }
    }

    /**
     * Check if a service is expanded.
     */
    fun isServiceExpanded(serviceId: String): Boolean = serviceId in _expandedServiceIds.value

    // The reads: the one the opening or a press of Refresh asked, and the timed ones after it
    private var pollingJob: Job? = null
    private var pollingStarted = false

    init {
        logInfo("init", "ServicesViewModel initialized (polling deferred until startPolling() called)")
        // NOTE: Don't auto-start polling here - wait for startPolling() to be called
        // when the screen becomes visible and has a valid auth token
    }

    /**
     * Start automatic services polling.
     * Must be called explicitly when the screen becomes visible.
     */
    fun startPolling() {
        val method = "startPolling"
        if (pollingStarted) {
            logDebug(method, "Polling already started, skipping")
            return
        }
        pollingStarted = true

        logInfo(method, "Starting services polling (interval=${POLL_INTERVAL_MS}ms)")
        ask()
    }

    /**
     * The opening's read and a press of Refresh: the list is loading until the answer lands, and no answer of the last
     * visit or the last round stands as this one's (CIRISClient#701, #704). While the screen is open it is read again
     * every [POLL_INTERVAL_MS], with the last answer kept.
     */
    private fun ask() {
        pollingJob?.cancel()
        _servicesData.value = ServicesData()
        _isLoading.value = true
        pollingJob = viewModelScope.launch {
            readServices()
            _isLoading.value = false
            val pace = PollPace()
            while (isActive && pollingStarted) {
                pace.pause(POLL_INTERVAL_MS)
                readServices()
            }
        }
    }

    /**
     * Stop automatic polling
     */
    fun stopPolling() {
        val method = "stopPolling"
        logInfo(method, "Stopping services polling")
        pollingJob?.cancel()
        pollingJob = null
        pollingStarted = false // Allow restart
    }

    /**
     * Manual refresh triggered by user
     */
    fun refresh() {
        val method = "refresh"
        logInfo(method, "Manual refresh triggered")
        ask()
    }

    /**
     * Kept for its caller; there is no diagnostics route.
     *
     * This used to re-count the list already on screen and present the count
     * as a diagnosis — its "open breakers" number was the unhealthy count
     * restated, and the breaker state itself was derived from `healthy`
     * (CSD-016). The screen no longer offers it. It now does the one honest
     * thing a "check again" can do: read again.
     */
    fun runDiagnostics() {
        logInfo("runDiagnostics", "No diagnostics route — re-reading instead")
        refresh()
    }

    /**
     * Kept for its caller; there is no circuit-breaker reset route.
     *
     * This used to set a status reading "Circuit breakers ... reset (API not yet
     * implemented)" and report success. It resets nothing, so it says so: the
     * refusal goes to [error], and nothing claims a reset happened. The screen
     * no longer offers the control (CSD-016).
     */
    fun resetCircuitBreakers(serviceType: String?) {
        val method = "resetCircuitBreakers"
        logWarn(method, "No circuit-breaker reset route; nothing was reset (serviceType=$serviceType)")
        _error.value = "Circuit breakers cannot be reset from here: no reset route exists"
    }

    /** One read of the list: its answer, or why there is none. */
    private suspend fun readServices() {
        val method = "readServices"
        logDebug(method, "Fetching services data from API")

        try {
            val response = apiClient.getServices()
            logDebug(method, "API response received")

            // Parse global services
            val globalServices = mutableMapOf<String, List<ServiceProvider>>()
            response.globalServices.forEach { (serviceType, providers) ->
                globalServices[serviceType] = providers.map { provider ->
                    provider.toServiceProvider()
                }
            }

            // Parse handler services
            val handlerServices = mutableMapOf<String, Map<String, List<ServiceProvider>>>()
            response.handlers.forEach { (handler, serviceTypes) ->
                val handlerMap = mutableMapOf<String, List<ServiceProvider>>()
                serviceTypes.forEach { (serviceType, providers) ->
                    handlerMap[serviceType] = providers.map { provider ->
                        provider.toServiceProvider()
                    }
                }
                handlerServices[handler] = handlerMap
            }

            // Count from the one health fact the wire carries (`healthy`). A
            // provider whose health was not reported counts as neither.
            val allProviders = globalServices.values.flatten() +
                handlerServices.values.flatMap { it.values.flatten() }
            val healthyCount = allProviders.count { it.healthy == true }
            val unhealthyCount = allProviders.count { it.healthy == false }

            val totalServices = allProviders.size
            val servicesData = ServicesData(
                totalServices = totalServices,
                healthyServices = healthyCount,
                unhealthyServices = unhealthyCount,
                globalServices = globalServices,
                handlerServices = handlerServices,
                hasReading = true,
            )

            logInfo(method, "Services updated: total=$totalServices, healthy=$healthyCount, unhealthy=$unhealthyCount")
            _servicesData.value = servicesData

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logError(method, "Failed to fetch services: ${errorForLog(e)}")
            // No reading: say why, and drop the list rather than let "No
            // Services Found" (or the last success) stand for a failed read.
            _servicesData.value = ServicesData(readFailure = ReadFailure.of(e))
        }
    }

    /**
     * Clear status message
     */
    fun clearStatus() {
        _statusMessage.value = null
    }

    /**
     * Clear error state
     */
    fun clearError() {
        _error.value = null
    }

    private fun ai.ciris.mobile.shared.api.ServiceProviderData.toServiceProvider() = ServiceProvider(
        name = name,
        healthy = healthy,
    )

    override fun onCleared() {
        logInfo("onCleared", "ViewModel cleared, cancelling polling job")
        super.onCleared()
        pollingJob?.cancel()
    }
}
