package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.capability.NodeEdition
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Whether traces are being captured and shared: the NODE's `traces.capture`
 * config row on an edition 2 node (CSD-039 section 2.2). Never `consent_given`,
 * which is not the capture setting there.
 *
 * Three answers and no more. [NOT_KNOWN] is its own answer and is never drawn
 * as off or as on: a read that did not come back says it did not.
 */
enum class CaptureSetting { ON, OFF, NOT_KNOWN }

/** How a write of `traces.capture` to the node ended. Kept and drawn, never dropped. */
sealed interface CaptureWrite {
    /** 200: the node holds this value now. */
    data class Done(val value: Boolean) : CaptureWrite
    /** The node answered and said no. [reasonId] is its `reason_id` when the body carried one; the node's sentence is never kept. */
    data class Refused(val status: Int, val reasonId: String?) : CaptureWrite
    /** A bare 404 (no body): this node does not serve the route. Not a refusal. */
    data object NotServed : CaptureWrite
    /** No answer came (network, timeout). The write may or may not have happened. */
    data object NoAnswer : CaptureWrite
}

/**
 * The agent's 409 `capture_switch_is_node_config` (CaptureSwitchRefusalBody),
 * read as the answer it is: the setting is the node's, not a failed save.
 * [switch] is `on` | `off` | `unset` | `unreadable` (what the agent saw; `unset`
 * is off). The agent's `message` is not kept.
 */
@Serializable
data class CaptureSwitchRefusal(
    val requested: Boolean? = null,
    val switch: String? = null,
)

/**
 * The `trace_capture_not_applied` member of POST /v1/setup/complete's 200 data:
 * the person asked for traces and the switch is not on. Same shape as
 * [CaptureSwitchRefusal]. Its presence is the cue; nothing in it turns capture on.
 */
@Serializable
data class CaptureNotApplied(
    val switch: String? = null,
    val requested: Boolean? = null,
)

object TraceCaptureWire {
    const val KEY = "traces.capture"
    const val ON_NODE_ERROR = "capture_switch_is_node_config"

    private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun parseObject(raw: String?): JsonObject? {
        if (raw.isNullOrBlank()) return null
        return runCatching { lenient.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonElement?.bool(): Boolean? =
        (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull

    /**
     * `GET /v1/config/traces.capture`: 200 entry `{key, value, ...}` is its value;
     * 404 is OFF (unset is off, also after a delete); anything else (401, 403, 5xx,
     * an entry whose value is not a boolean, no answer) is NOT_KNOWN.
     */
    fun readNodeEntry(status: Int, body: String?): CaptureSetting = when (status) {
        404 -> CaptureSetting.OFF
        200 -> {
            val root = parseObject(body)
            val entry = (root?.get("data") as? JsonObject) ?: root
            when (entry?.get("value").bool()) {
                true -> CaptureSetting.ON
                false -> CaptureSetting.OFF
                null -> CaptureSetting.NOT_KNOWN
            }
        }
        else -> CaptureSetting.NOT_KNOWN
    }

    /** The agent's `federation_consents.capture` (true | false | null). Null is not known. */
    fun readAgentCapture(capture: Boolean?): CaptureSetting = when (capture) {
        true -> CaptureSetting.ON
        false -> CaptureSetting.OFF
        null -> CaptureSetting.NOT_KNOWN
    }

    /** A 409 body from `PUT /v1/my-data/accord-settings`, when it is the capture-switch refusal (under `detail`, bare tolerated). */
    fun readSwitchRefusal(status: Int, body: String?): CaptureSwitchRefusal? {
        if (status != 409) return null
        val root = parseObject(body) ?: return null
        val d = (root["detail"] as? JsonObject) ?: root
        if (d.str("error") != ON_NODE_ERROR) return null
        return CaptureSwitchRefusal(requested = d["requested"].bool(), switch = d.str("switch"))
    }

    /** `trace_capture_not_applied` out of a setup-complete 200 `data` object, or null when absent (edition 1 / switch already on). */
    fun readNotApplied(data: JsonObject?): CaptureNotApplied? {
        val m = data?.get("trace_capture_not_applied") as? JsonObject ?: return null
        return CaptureNotApplied(switch = m.str("switch"), requested = m["requested"].bool())
    }

    /**
     * What the Data screen draws. Edition 2: the node's row when it answered, else
     * the agent's `federation_consents.capture`, else NOT_KNOWN. An edition not read
     * follows the agent's `federation_consents` when it sends one. Otherwise (0.5.x):
     * the agent's `consent_given`, as before.
     */
    fun settingOf(
        edition: NodeEdition,
        node: CaptureSetting?,
        agentCapture: Boolean?,
        consentGiven: Boolean?,
        agentReportsCapture: Boolean = false,
    ): CaptureSetting {
        if (edition == NodeEdition.EDITION_2) {
            if (node != null && node != CaptureSetting.NOT_KNOWN) return node
            return readAgentCapture(agentCapture)
        }
        // An agent that sends `federation_consents` is a 0.6 agent: there `consent_given`
        // is not the capture setting, so it is read only when the member is absent (0.5.x).
        if (edition != NodeEdition.EDITION_1 && agentReportsCapture) {
            if (node != null && node != CaptureSetting.NOT_KNOWN) return node
            return readAgentCapture(agentCapture)
        }
        return when (consentGiven) {
            true -> CaptureSetting.ON
            false -> CaptureSetting.OFF
            null -> CaptureSetting.NOT_KNOWN
        }
    }
}

/** Marker: capture that could not be read is drawn as not known, never as off. */
fun captureIsUnknown(setting: CaptureSetting): Boolean = setting == CaptureSetting.NOT_KNOWN

/**
 * Whether the deletion answer's `local_consent_revoked` may be read. Only on
 * edition 1: on edition 2 it is always false and deleting traces no longer turns
 * capture off, so reading it would say "kept" about something it never touched.
 */
fun readsLocalRevoked(edition: NodeEdition): Boolean = edition == NodeEdition.EDITION_1

/**
 * The body of PUT /v1/my-data/accord-settings. On edition 2 `consent_given` is
 * never sent (the agent answers 409 to it); `trace_level` goes alone. Null when
 * there is nothing left to send.
 */
fun accordSettingsBody(edition: NodeEdition, consentGiven: Boolean?, traceLevel: String?): AccordSettingsUpdateRequest? {
    val consent = if (edition == NodeEdition.EDITION_2) null else consentGiven
    if (consent == null && traceLevel == null) return null
    return AccordSettingsUpdateRequest(consentGiven = consent, traceLevel = traceLevel)
}
