package ai.ciris.mobile.shared.api

import ai.ciris.api.models.DocumentPayload
import ai.ciris.api.models.ImagePayload
import ai.ciris.mobile.shared.models.*
import ai.ciris.mobile.shared.viewmodels.SetupCompletionResult
import ai.ciris.mobile.shared.viewmodels.StateTransitionResult

/**
 * Protocol/interface for CIRIS API client operations.
 * Allows dependency injection and testability without subclassing final classes.
 *
 * Implementations:
 * - CIRISApiClient (actual HTTP client)
 * - Test fakes in commonTest
 */
interface CIRISApiClientProtocol {
    /**
     * Set the access token for authenticated requests
     */
    /** Signed in with [token]. [from] is the address of the device that issued it, where the client didn't read it from the answer itself. */
    fun setAccessToken(token: String, from: String? = null)

    /**
     * Wire the node-vs-agent gate ([ai.ciris.mobile.shared.models.ClientMode])
     * into the API client. Derived ONCE from the `/v1/system/health` capability
     * probe (see [ai.ciris.mobile.shared.models.clientModeFrom]) and pushed in
     * by `CIRISApp` right after it is computed. While the client runs against a
     * bare ciris-server NODE, the API client short-circuits AGENT-only cognitive
     * endpoints (history / billing / LLM config / WA status / adapters / capacity
     * / agent audit / verify-status) — the node doesn't serve them, so calling
     * them just floods 404/405. Default no-op so test fakes need not implement it.
     */
    fun setClientMode(mode: ai.ciris.mobile.shared.models.ClientMode) {
        // Default no-op for test fakes.
    }

    /**
     * True once the gate has been probed AND the server is a bare node. Pollers
     * may check this to skip an AGENT-only call entirely (belt-and-suspenders
     * with the API-client short-circuit). Defaults to false (un-probed / fake).
     */
    fun isNodeMode(): Boolean = false

    /**
     * Log current token state for debugging auth issues.
     * Call this when troubleshooting 401 errors.
     */
    fun logTokenState() {
        // Default no-op implementation for test fakes
    }

    /**
     * Send a chat message to the agent, optionally with image/document attachments
     */
    suspend fun sendMessage(
        message: String,
        channelId: String = "mobile_app",
        images: List<ImagePayload>? = null,
        documents: List<DocumentPayload>? = null
    ): InteractResponse

    /**
     * Get recent chat messages
     */
    suspend fun getMessages(limit: Int = 20): List<ChatMessage>

    /**
     * Get system health status
     */
    suspend fun getSystemStatus(): SystemStatus

    /**
     * Get telemetry data
     */
    suspend fun getTelemetry(): TelemetryResponse

    /**
     * Login with username/password
     */
    suspend fun login(username: String, password: String): AuthResponse

    /**
     * Fetch the masked owner-identity hint shown on the Login screen of
     * a personal-install client (2.9.2 — see GET /v1/auth/owner-hint).
     * Returns null when the device hasn't completed setup yet OR when
     * the endpoint is unavailable / the server isn't personal-install
     * (404). Never throws on a network blip — render an empty hint
     * instead so a slow / offline backend doesn't gate the Login UI.
     *
     * PRESENTATION ONLY. `/v1/auth/owner-hint` reads the WaCert auth store to
     * render a masked "welcome back" string; it GATES NOTHING. Ownership routing
     * uses `GET /v1/setup/owned-nodes` — see
     * [ai.ciris.mobile.shared.models.NodeOwnership].
     *
     * @param nodeUrl the NODE base URL (`/v1/auth` is a substrate prefix served
     *        natively by the node). Null uses the client's own base URL.
     */
    suspend fun getOwnerHint(nodeUrl: String? = null): OwnerHint?

    /**
     * Authenticate with Google ID token (Android)
     */
    suspend fun googleAuth(idToken: String, userId: String? = null): AuthResponse

    /**
     * Authenticate with Apple ID token (iOS)
     */
    suspend fun appleAuth(idToken: String, userId: String? = null): AuthResponse

    /**
     * Authenticate with native OAuth token (Google on Android, Apple on iOS)
     * @param provider OAuth provider ("google" or "apple")
     */
    suspend fun nativeAuth(idToken: String, userId: String? = null, provider: String): AuthResponse

    /**
     * Logout current session
     */
    suspend fun logout()

    /**
     * Initiate graceful shutdown
     */
    suspend fun initiateShutdown()

    /**
     * Emergency shutdown (immediate)
     */
    suspend fun emergencyShutdown()

    /**
     * Transition cognitive state (WORK, DREAM, PLAY, SOLITUDE)
     * @param targetState Target state to transition to
     * @param reason Optional reason for the transition
     * @return StateTransitionResult with success status and current state
     */
    suspend fun transitionCognitiveState(targetState: String, reason: String? = null): StateTransitionResult

    /**
     * Get setup wizard status
     */
    suspend fun getSetupStatus(): SetupStatusResponse

    /**
     * Complete first-run setup
     */
    suspend fun completeSetup(request: CompleteSetupRequest): SetupCompletionResult

    /**
     * Close the client and release resources
     */
    fun close()

    // ===== Location Search API =====

    /**
     * Search for cities by name (typeahead autocomplete)
     * @param query Search query (city name or partial)
     * @param countryCode Optional ISO 3166-1 alpha-2 country code to filter by
     * @param limit Maximum number of results (1-50, default 10)
     */
    suspend fun searchLocations(
        query: String,
        countryCode: String? = null,
        limit: Int = 10
    ): LocationSearchResponse

    /**
     * Get list of all countries
     */
    suspend fun getCountries(): CountriesResponse

    /**
     * Update user's location (city, country, coordinates)
     */
    suspend fun updateUserLocation(location: LocationResultData): UpdateLocationResult

    /**
     * Get current location from .env
     */
    suspend fun getCurrentLocation(): CurrentLocationData

    // ===== Config API =====

    /**
     * Get LLM configuration
     */
    suspend fun getLlmConfig(): LlmConfigData

    // ===== Billing API =====

    /**
     * Get credit balance and status
     */
    suspend fun getCredits(): CreditStatusData

    // ===== Adapters API =====

    /**
     * List all adapters
     */
    suspend fun listAdapters(): AdaptersListData

    /**
     * Reload an adapter
     */
    suspend fun reloadAdapter(adapterId: String): AdapterActionData

    /**
     * Remove/unload an adapter
     */
    suspend fun removeAdapter(adapterId: String): AdapterActionData

    // ===== Services API =====

    /**
     * Get registered services information
     */
    suspend fun getServices(): ServicesResponse

    // ===== Environment API =====

    /**
     * Get context enrichment cache data from adapters
     */
    suspend fun getContextEnrichment(): ContextEnrichmentResponse

    /**
     * Query environment graph nodes (items in ENVIRONMENT scope)
     */
    suspend fun queryEnvironmentItems(): EnvironmentItems

    /**
     * Create an environment item. Sends what the person gave and nothing else: a [quantity], [condition] or [notes]
     * they left out is not sent. Returns when the item was stored; throws [RuntimeActionDeclined] or [AnsweredError]
     * when the answer was no, and anything else when it is not known what became of it.
     */
    suspend fun createEnvironmentItem(
        name: String,
        category: String,
        quantity: Int?,
        condition: String?,
        notes: String?
    )

    /**
     * Delete an environment item by ID. Returns when it is gone, and throws as [createEnvironmentItem] does.
     */
    suspend fun deleteEnvironmentItem(nodeId: String)

    // ===== Runtime Control API =====

    /**
     * Get runtime state (processor state, queue depth, etc.)
     */
    suspend fun getRuntimeState(): RuntimeStateResponse

    /**
     * Pause runtime processing
     */
    suspend fun pauseRuntime(): RuntimeControlResponse

    /**
     * Resume runtime processing
     */
    suspend fun resumeRuntime(): RuntimeControlResponse

    /**
     * Execute a single processing step (when paused)
     */
    suspend fun singleStepProcessor(): SingleStepResponse
}

/**
 * Credit status data from billing API
 */
data class CreditStatusData(
    val hasCredit: Boolean,
    val creditsRemaining: Int,
    val freeUsesRemaining: Int,
    val dailyFreeUsesRemaining: Int?,
    val totalUses: Int,
    val planName: String?,
    val purchaseRequired: Boolean,
    /** Whether credits are counted at all; null from an assistant before 3.1.3, which names the plan "unlimited" instead. */
    val metered: Boolean? = null,
) {
    /** False: nothing is counted here, and the numbers beside it (999) are made up. */
    val counted: Boolean get() = metered ?: (planName != "unlimited")
}

/**
 * Google Play purchase verification result
 */
data class GooglePlayVerifyData(
    val success: Boolean,
    val creditsAdded: Int,
    val newBalance: Int,
    val alreadyProcessed: Boolean,
    val error: String?
)

/**
 * Adapters list data from system API
 */
data class AdaptersListData(
    val adapters: List<AdapterStatusData>,
    val totalCount: Int,
    val runningCount: Int
)

/**
 * Individual adapter status
 */
data class AdapterStatusData(
    val adapterId: String,
    val adapterType: String,
    val isRunning: Boolean,
    val servicesRegistered: List<String> = emptyList(),
    val needsReauth: Boolean = false,
    val reauthReason: String? = null,
    val hasAuthStep: Boolean = false,
    val authStepId: String? = null
)

/**
 * Result of adapter action (reload/remove)
 */
data class AdapterActionData(
    val adapterId: String,
    val success: Boolean,
    val message: String?
)

// ===== Services API Data Models =====

/**
 * Services response from /v1/system/services
 */
data class ServicesResponse(
    val globalServices: Map<String, List<ServiceProviderData>>,
    val handlers: Map<String, Map<String, List<ServiceProviderData>>>
)

// ===== Environment API Data Models =====

/**
 * Context enrichment response from /v1/system/adapters/context-enrichment
 */
data class ContextEnrichmentResponse(
    val entries: Map<String, Any>,
    val stats: EnrichmentCacheStatsData
)

/**
 * User location information from setup
 */
data class LocationInfoData(
    val location: String?,
    val latitude: Double?,
    val longitude: Double?,
    val timezone: String?,
    val country: String?,
    val region: String?,
    val city: String?,
    val iso6709: String?,
    val hasCoordinates: Boolean
)

/** The categories an item is filed under. A node of the environment scope with none of them is not an item (CSD-002). */
val ENVIRONMENT_CATEGORIES = listOf("want", "need", "have", "can_borrow", "can_barter")

/**
 * Environment graph node (persistent ENVIRONMENT scope).
 *
 * Every property is what the node sent, and null where it sent none: a condition, a quantity or a name filled in here
 * was drawn as something a person had said (CIRISClient#691).
 */
data class EnvironmentGraphNodeData(
    val id: String,
    val type: String,
    val attributes: Map<String, Any>,
    val createdAt: String?
) {
    val name: String? get() = said("name")
    val category: String? get() = said("category")?.takeIf { it in ENVIRONMENT_CATEGORIES }
    val quantity: Number? get() = attributes["quantity"].let { it as? Number ?: it?.toString()?.trim()?.let { text -> text.toIntOrNull() ?: text.toDoubleOrNull() } }
    val condition: String? get() = said("condition")
    val notes: String? get() = said("notes")

    private fun said(attribute: String): String? = attributes[attribute]?.toString()?.takeIf { it.isNotBlank() }
}

/** The items a device listed. [cut]: its answer held as many nodes as an answer can, so there may be items it left out. */
data class EnvironmentItems(val items: List<EnvironmentGraphNodeData>, val cut: Boolean = false)

/**
 * Item categories for environment items
 */
enum class ItemCategory(val displayName: String) {
    WANT("Want"),
    NEED("Need"),
    HAVE("Have"),
    CAN_BORROW("Can Borrow"),
    CAN_BARTER("Can Barter")
}

/**
 * Item conditions
 */
enum class ItemCondition(val displayName: String) {
    NEW("New"),
    GOOD("Good"),
    FAIR("Fair"),
    POOR("Poor"),
    BROKEN("Broken")
}

/**
 * Context enrichment cache statistics. Null is a count the answer did not carry.
 */
data class EnrichmentCacheStatsData(
    val entries: Int?,
    val hits: Int?,
    val misses: Int?,
    val hitRatePct: Double?,
    val startupPopulated: Boolean?
)

/**
 * Service provider data
 */
data class ServiceProviderData(
    val name: String,
    // Null = the wire did not carry it. `GET /v1/system/services` sends name,
    // type, healthy, available, uptime and metrics — none of the five below —
    // and a constant standing in for a read is worse than an absent field
    // (CSD-016).
    val priority: String? = null,
    val priorityGroup: Int? = null,
    val strategy: String? = null,
    val circuitBreakerState: String? = null,
    val capabilities: List<String>? = null,
    /** The one health fact the wire does carry (`ServiceStatus.healthy`). */
    val healthy: Boolean? = null,
)

// ===== Runtime API Data Models =====

/**
 * Runtime state response from /v1/system/runtime
 */
data class RuntimeStateResponse(
    val processorState: String,
    /** Null when the response did not carry it — never defaulted to "WORK" (CSD-024). */
    val cognitiveState: String?,
    /** Null when the response did not carry it — never defaulted to 0 (CSD-024). */
    val queueDepth: Int?,
    val activeTasks: List<RuntimeTaskData>
)

/**
 * Active task data in runtime state
 */
data class RuntimeTaskData(
    val taskId: String,
    val status: String,
    val thoughtCount: Int,
    val lastUpdated: String
)

/**
 * Response from pause/resume runtime operations
 */
data class RuntimeControlResponse(
    val processorState: String,
    val message: String?,
    /** The pipeline step a pause holds the agent at, in the agent's own word (`gather_context`); null when it names none. */
    val currentStep: String? = null,
)

/**
 * Response from single-step processor operation
 */
data class SingleStepResponse(
    val stepPoint: String?,
    val message: String?,
    val processingTimeMs: Long?,
    val tokensUsed: Int?,
    /** The action the next step carries out, when this step says it (`selected_action`, CSD-024). */
    val selectedAction: String? = null
)

// ===== Location Search API Data Models =====

/**
 * A single location search result
 */
data class LocationResultData(
    val city: String,
    val region: String?,
    val country: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
    val population: Int,
    val timezone: String?,
    val displayName: String
)

/**
 * Response from location search endpoint
 */
data class LocationSearchResponse(
    val results: List<LocationResultData>,
    val query: String,
    val count: Int
)

/**
 * Country information
 */
data class CountryInfoData(
    val code: String,
    val name: String,
    val currencyCode: String?,
    val currencyName: String?
)

/**
 * Response from countries list endpoint
 */
data class CountriesResponse(
    val countries: List<CountryInfoData>,
    val count: Int
)

/**
 * Result from updating user location
 */
data class UpdateLocationResult(
    val success: Boolean,
    val message: String,
    val locationDisplay: String
)

/**
 * Current location data from backend (.env)
 */
data class CurrentLocationData(
    val configured: Boolean,
    val city: String? = null,
    val region: String? = null,
    val country: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val timezone: String? = null,
    val displayName: String? = null
)
