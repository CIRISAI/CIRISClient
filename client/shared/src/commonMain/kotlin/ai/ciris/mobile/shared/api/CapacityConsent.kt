package ai.ciris.mobile.shared.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * THE OWNER'S CONSENT TO ANALYSIS OF THEIR AGENT'S TRACES, ON A 0.6 NODE (edition 2).
 * CIRISServer `src/capacity_consent.rs`, the owner's contract of 2026-12-05 (wheel 5e85048f):
 * `POST` grant (body `{}`, no recipient: the owner grants it to their own node, which scores
 * the traces), `DELETE` withdraw, `GET` read, all on the node URL with the owner session.
 * The answer is `{scope: "analyze:capacity", for_key, stance, row}`.
 *
 * Whether traces are captured at all is the node's `traces.capture` config, not this.
 */
const val CAPACITY_ANALYSIS_PATH = "/v1/self/consent/capacity-analysis"

/** How a call to the capacity-analysis route ended. Kept and drawn, never dropped. */
sealed interface CapacityAnswer {
    /** 2xx. [stance] is `granted`, `revoked`, `expired` or `unspecified`; [row] is the row a write put (null on a read). */
    data class Done(val stance: String?, val row: String?) : CapacityAnswer
    /** The node answered and said no. [reasonId] is its `reason_id` when the body carried one. 5xx with no id is [NoAnswer]. */
    data class Refused(val status: Int, val reasonId: String?) : CapacityAnswer
    /** A bare 404 (no body): this node does not serve the route. */
    data object NotServed : CapacityAnswer
    /** No answer (network, timeout, a 5xx with no id). The write may or may not have happened. */
    data object NoAnswer : CapacityAnswer
}

private val capacityJson = Json { ignoreUnknownKeys = true; isLenient = true }

/** Read `{scope, for_key, stance, row}`; a body that is not that object is a [CapacityAnswer.Done] with no stance. */
internal fun readCapacityAnswer(raw: String): CapacityAnswer.Done {
    val o = runCatching { capacityJson.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    val data = (o?.get("data") as? JsonObject) ?: o
    fun JsonObject?.s(k: String) = (this?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    return CapacityAnswer.Done(data.s("stance"), data.s("row"))
}

/** The ways a call to the route ends, from its status and body. */
internal fun capacityAnswerOf(status: Int, raw: String): CapacityAnswer = when {
    status in 200..299 -> readCapacityAnswer(raw)
    status == 404 && raw.isBlank() -> CapacityAnswer.NotServed
    else -> {
        val r = NodeRefusal.fromBody(status, raw)
        // A 5xx that names nothing is no answer: not known whether the write landed.
        if (status >= 500 && r.reasonId == null) CapacityAnswer.NoAnswer else CapacityAnswer.Refused(status, r.reasonId)
    }
}

/** The stance word that means the grant stands. */
const val CAPACITY_STANCE_GRANTED = "granted"
