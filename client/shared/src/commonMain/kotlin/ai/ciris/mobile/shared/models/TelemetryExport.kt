package ai.ciris.mobile.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Export format for telemetry destinations
 */
@Serializable
enum class ExportFormat {
    @SerialName("otlp")
    OTLP,
    @SerialName("prometheus")
    PROMETHEUS,
    @SerialName("graphite")
    GRAPHITE
}

/**
 * Telemetry signal types
 */
@Serializable
enum class SignalType {
    @SerialName("metrics")
    METRICS,
    @SerialName("traces")
    TRACES,
    @SerialName("logs")
    LOGS
}

/**
 * Authentication type for export destinations
 */
@Serializable
enum class AuthType {
    @SerialName("none")
    NONE,
    @SerialName("bearer")
    BEARER,
    @SerialName("basic")
    BASIC,
    @SerialName("header")
    HEADER
}

/**
 * Telemetry export destination
 */
@Serializable
data class ExportDestination(
    val id: String,
    val name: String,
    val endpoint: String,
    val format: ExportFormat,
    val signals: List<SignalType> = listOf(SignalType.METRICS),
    @SerialName("auth_type")
    val authType: AuthType = AuthType.NONE,
    @SerialName("auth_value")
    val authValue: String? = null,
    @SerialName("auth_header")
    val authHeader: String? = null,
    @SerialName("interval_seconds")
    val intervalSeconds: Int = 60,
    val enabled: Boolean = true,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null
)

/**
 * Request model for creating an export destination
 */
@Serializable
data class ExportDestinationCreate(
    val name: String,
    val endpoint: String,
    val format: ExportFormat,
    val signals: List<SignalType> = listOf(SignalType.METRICS),
    @SerialName("auth_type")
    val authType: AuthType = AuthType.NONE,
    @SerialName("auth_value")
    val authValue: String? = null,
    @SerialName("auth_header")
    val authHeader: String? = null,
    @SerialName("interval_seconds")
    val intervalSeconds: Int = 60,
    val enabled: Boolean = true
)

/**
 * Request model for updating an export destination
 */
@Serializable
data class ExportDestinationUpdate(
    val name: String? = null,
    val endpoint: String? = null,
    val format: ExportFormat? = null,
    val signals: List<SignalType>? = null,
    @SerialName("auth_type")
    val authType: AuthType? = null,
    @SerialName("auth_value")
    val authValue: String? = null,
    @SerialName("auth_header")
    val authHeader: String? = null,
    @SerialName("interval_seconds")
    val intervalSeconds: Int? = null,
    val enabled: Boolean? = null
)

/**
 * Result of testing connectivity to a destination
 */
@Serializable
data class TestResult(
    val success: Boolean,
    @SerialName("status_code")
    val statusCode: Int? = null,
    val message: String,
    @SerialName("latency_ms")
    val latencyMs: Float? = null
)

/**
 * Response wrapper for destinations list
 */
@Serializable
data class DestinationsListResponse(
    val destinations: List<ExportDestination>,
    val total: Int
)

/**
 * Delete operation response
 */
@Serializable
data class DeleteResponse(
    val message: String
)

/**
 * API response wrapper for export destination operations
 */
@Serializable
data class ExportDestinationResponse(
    val success: Boolean = true,
    val data: ExportDestination? = null,
    val error: String? = null
)

/**
 * API response wrapper for destinations list
 */
@Serializable
data class DestinationsListApiResponse(
    val success: Boolean = true,
    val data: DestinationsListResponse? = null,
    val error: String? = null
)

/**
 * API response wrapper for test result
 */
@Serializable
data class TestResultApiResponse(
    val success: Boolean = true,
    val data: TestResult? = null,
    val error: String? = null
)

/**
 * API response wrapper for delete operation
 */
@Serializable
data class DeleteApiResponse(
    val success: Boolean = true,
    val data: DeleteResponse? = null,
    val error: String? = null
)

/**
 * What the destination form may send for [type]: only what its own fields show.
 *
 * The form keeps the credential and the header name in memory when the person changes the type, and it
 * sent both whatever the type: after picking None, a credential typed for Bearer still went to the node,
 * unseen (found in the CSD-030 review). None sends neither; Bearer and Basic send the credential and no
 * header name; Header sends both. A blank is never sent. The header's name goes as the sheet shows it, without the spaces
 * around it: with them it is not a name a request can carry.
 *
 * A token goes without the blanks around it: one that was copied with a line break was refused as no header value, and the
 * answer repeated it whole. A password for Basic may end in a blank, so that one goes as it was typed.
 */
fun exportAuthFor(type: AuthType, value: String, header: String): Pair<String?, String?> {
    val v = value.takeIf { it.isNotBlank() }
    val h = header.trim().ifEmpty { null }
    return when (type) {
        AuthType.NONE -> null to null
        AuthType.BEARER -> v?.trim() to null
        AuthType.BASIC -> v to null
        AuthType.HEADER -> v?.trim() to h
    }
}

/**
 * The body of the update: only the members [update] names, so what is left out stays as it is stored.
 *
 * [clearCredential] names `auth_value` as null, which the AI assistant stores: an edit saved with the type None leaves no
 * credential behind. Without it a null is left out of the body (encodeDefaults is off), and the destination kept the one
 * it had, although the form showed none (CSD-030 none-on-edit-keeps-credential).
 */
fun updateBody(update: ExportDestinationUpdate, clearCredential: Boolean = false): JsonObject {
    val named = Json.encodeToJsonElement(ExportDestinationUpdate.serializer(), update).jsonObject
    return if (clearCredential) JsonObject(named + ("auth_value" to JsonNull)) else named
}
