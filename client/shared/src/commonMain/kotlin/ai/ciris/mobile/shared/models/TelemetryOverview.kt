package ai.ciris.mobile.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What `GET /v1/telemetry/overview` sent, member by member. A null was not sent, and a page draws no 0 for it.
 *
 * Read from the body itself: the generated model gives every missing member the value 0, so through it a figure nobody
 * sent and a figure that is 0 are the same (CSD-025 missing-drawn-as-a-value, CSD/5 L4).
 */
@Serializable
data class TelemetryOverview(
    @SerialName("uptime_seconds") val uptimeSeconds: Double? = null,
    @SerialName("cognitive_state") val cognitiveState: String? = null,
    @SerialName("healthy_services") val healthyServices: Int? = null,
    @SerialName("degraded_services") val degradedServices: Int? = null,
    @SerialName("cpu_percent") val cpuPercent: Double? = null,
    @SerialName("memory_mb") val memoryMb: Double? = null,
    @SerialName("disk_used_mb") val diskUsedMb: Double? = null,
    @SerialName("messages_processed_24h") val messagesProcessed24h: Int? = null,
    @SerialName("tasks_completed_24h") val tasksCompleted24h: Int? = null,
    @SerialName("errors_24h") val errors24h: Int? = null,
    @SerialName("tokens_24h") val tokens24h: Double? = null,
    @SerialName("tokens_last_hour") val tokensLastHour: Double? = null,
    @SerialName("cost_last_hour_cents") val costLastHourCents: Double? = null,
    @SerialName("carbon_last_hour_grams") val carbonLastHourGrams: Double? = null,
    @SerialName("energy_last_hour_kwh") val energyLastHourKwh: Double? = null,
) {
    /** The services counted, or null where a half of the count was not sent. */
    val totalServices: Int? get() = if (healthyServices != null && degradedServices != null) healthyServices + degradedServices else null

    /** The state, or null where the AI assistant sent none or its own word for "not read" (UNKNOWN). */
    val stateRead: String? get() = cognitiveState?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "UNKNOWN" }
}

@Serializable
private data class OverviewAnswer(val data: TelemetryOverview? = null)

private val overviewJson = Json { ignoreUnknownKeys = true }

/** The `data` of the overview's answer. Throws on a body that is not one: that is a read that failed, not a row of zeros. */
fun parseTelemetryOverview(raw: String): TelemetryOverview =
    overviewJson.decodeFromString<OverviewAnswer>(raw).data ?: throw IllegalStateException("the overview answered without data")
