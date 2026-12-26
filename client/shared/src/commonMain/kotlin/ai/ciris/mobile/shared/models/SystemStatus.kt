package ai.ciris.mobile.shared.models

import kotlinx.serialization.Serializable

/**
 * Response metadata from Python SuccessResponse wrapper
 */
@Serializable
data class ApiResponseMetadata(
    val timestamp: String? = null,
    val request_id: String? = null,
    val duration_ms: Int? = null
)

/**
 * System health data from /v1/system/health
 */
@Serializable
data class SystemStatus(
    val status: String,
    /** What the runtime says it IS — "agent" from a brain, "fabric-node" from a bare node. */
    val role: String? = null,
    val cognitive_state: String? = null,
    val services_online: Int = 0,
    val services_total: Int = 22,
    val services: Map<String, ServiceHealth> = emptyMap()
)

/**
 * Wrapped system health response
 * Python returns: {"data": {...}, "metadata": {...}}
 */
@Serializable
data class SystemStatusResponse(
    val data: SystemStatus,
    val metadata: ApiResponseMetadata = ApiResponseMetadata()
)

@Serializable
data class ServiceHealth(
    val healthy: Boolean,
    val status: String,
    val last_check: String? = null
)

/**
 * Telemetry data from /v1/telemetry/overview
 * Matches SystemOverview from the backend API. A null was not sent: never a 0, and never a state.
 */
@Serializable
data class TelemetryData(
    val agent_id: String = "",
    val uptime_seconds: Double? = null,
    val cognitive_state: String? = null,
    val services_online: Int? = null,
    val services_total: Int? = null,
    val services: Map<String, ServiceHealth> = emptyMap(),
    // Resource usage
    val cpu_percent: Double? = null,
    val memory_mb: Double? = null,
    val disk_used_mb: Double? = null,
    // Activity metrics (24h)
    val messages_processed_24h: Int? = null,
    val tasks_completed_24h: Int? = null,
    val errors_24h: Int? = null,
    val tokens_24h: Double? = null
)

/**
 * Wrapped telemetry response
 * Python returns: {"data": {...}, "metadata": {...}}
 */
@Serializable
data class TelemetryResponse(
    val data: TelemetryData,
    val metadata: ApiResponseMetadata = ApiResponseMetadata()
) {
    // Convenience accessors
    val agent_id: String get() = data.agent_id
    val uptime_seconds: Double? get() = data.uptime_seconds
    val cognitive_state: String? get() = data.cognitive_state
    val services_online: Int? get() = data.services_online
    val services_total: Int? get() = data.services_total
    val services: Map<String, ServiceHealth> get() = data.services
    val cpu_percent: Double? get() = data.cpu_percent
    val memory_mb: Double? get() = data.memory_mb
    val messages_processed_24h: Int? get() = data.messages_processed_24h
    val tasks_completed_24h: Int? get() = data.tasks_completed_24h
    val errors_24h: Int? get() = data.errors_24h
}
