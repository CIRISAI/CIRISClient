package ai.ciris.mobile.shared.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * The runtime-control wire, read by hand where the generated model reads it
 * wrong (CSD-024).
 *
 * `POST /v1/system/runtime/step` is served by `system_extensions.py:292` on
 * CIRISAgent main, and it answers a `SingleStepResponse` — `step_point`,
 * `processing_time_ms`, `tokens_used`, `step_result`, `pipeline_state` — not
 * the `RuntimeControlResponse` the generated client decodes it as. Decoded
 * that way the step point (`current_step`, which the step route never sends)
 * was always null, and the processing time was thrown away and set to null in
 * code: the one screen that walks the H3ERE pipeline never showed where it was.
 */

/**
 * A runtime action the agent answered with `success: false` — said, not drawn as done. [because] is the bundle's sentence
 * for the reason, where this app knows it.
 */
class RuntimeActionDeclined(message: String, val because: String? = null) : RuntimeException(message)

/**
 * A 423: the agent is held (`detail.kind`, e.g. `stopped_by_owner`). Its own answer, so a refusal, never "no answer".
 * [heldTaskId]: the message was taken just before an accord halt and waits for the halt to end. It was not refused, and
 * sending it again would have it answered twice.
 */
class AgentHeldException(val kind: String?, val heldTaskId: String? = null) : RuntimeException("API error: HTTP 423")

private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** The AI assistant's own words before the reason of a step it did not take; the page says that part itself. */
private const val STEP_FAILED = "Single step failed: "

/**
 * Parse a `POST /v1/system/runtime/step` body (`SuccessResponse[SingleStepResponse]`).
 * Step points are normalised to the upper-case keys the pipeline card uses.
 *
 * The AI assistant's 0.0 ms stands for a step it did not measure, so it is no time. `selected_action` is on the step's
 * result, or on the step inside it, whichever this AI assistant sends.
 *
 * @throws RuntimeActionDeclined when the agent says `success: false`, with its reason, blank when it gave none.
 */
fun parseRuntimeStepBody(raw: String): SingleStepResponse {
    val root = lenient.parseToJsonElement(raw).jsonObject
    val data = root["data"] as? JsonObject ?: throw RuntimeException("API returned null data")
    val success = (data["success"] as? JsonPrimitive)?.booleanOrNull
    val message = data.str("message")
    if (success == false) throw RuntimeActionDeclined(message.orEmpty().removePrefix(STEP_FAILED))
    val result = data["step_result"] as? JsonObject
    val summary = result?.get("summary") as? JsonObject
    val stepPoint = data.str("step_point") ?: result?.str("step_point") ?: summary?.str("step_point")
    val action = listOf(result, result?.get("step_data"), summary, summary?.get("step_data"))
        .firstNotNullOfOrNull { (it as? JsonObject)?.str("selected_action") }
    val ms = (data["processing_time_ms"] as? JsonPrimitive)?.doubleOrNull
    return SingleStepResponse(
        stepPoint = stepPoint?.trim()?.uppercase()?.takeIf { it.isNotEmpty() },
        message = message,
        processingTimeMs = ms?.takeIf { it > 0 }?.toLong(),
        tokensUsed = (data["tokens_used"] as? JsonPrimitive)?.intOrNull,
        selectedAction = action?.trim()?.lowercase()?.takeIf { it.isNotEmpty() },
    )
}

/**
 * Parse a `GET /v1/system/tools` body (CSD-014). What the AI assistant did not send stays unsaid: a missing number is null
 * and no zero, and parameters that are null are none (one such tool failed the whole read). A body without a list is no
 * answer, which is not an answer that lists no tool.
 */
fun parseToolsBody(raw: String): ToolsResult {
    val root = lenient.parseToJsonElement(raw).jsonObject
    val data = root["data"] as? JsonArray ?: throw RuntimeException("API returned no tool list")
    val tools = data.mapNotNull { element ->
        val tool = element as? JsonObject ?: return@mapNotNull null
        val schema = tool["parameters"] as? JsonObject
        val required = (schema?.get("required") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        ToolInfoData(
            name = tool.str("name") ?: return@mapNotNull null,
            description = tool.str("description").orEmpty(),
            provider = tool.str("provider").orEmpty(),
            category = tool.str("category").orEmpty(),
            cost = (tool["cost"] as? JsonPrimitive)?.doubleOrNull,
            whenToUse = tool.str("when_to_use"),
            parameters = (schema?.get("properties") as? JsonObject).orEmpty().keys.map { ToolParameterData(it, it in required) },
        )
    }
    val metadata = root["metadata"] as? JsonObject
    return ToolsResult(
        tools = tools,
        providers = (metadata?.get("providers") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
        providerCount = (metadata?.get("provider_count") as? JsonPrimitive)?.intOrNull,
        totalTools = (metadata?.get("total_tools") as? JsonPrimitive)?.intOrNull,
    )
}

/**
 * The `POST /v1/scheduler/tasks` body, built by the serializer.
 *
 * It was hand-concatenated and escaped only `"`, so a newline or a backslash
 * in a trigger prompt — an ordinary multi-line prompt — produced invalid JSON
 * and a 422 the person could not read (CSD-012).
 */
fun schedulerCreateBody(
    name: String,
    goalDescription: String,
    triggerPrompt: String,
    deferUntil: String?,
    scheduleCron: String?,
): String = buildJsonObject {
    put("name", JsonPrimitive(name))
    put("goal_description", JsonPrimitive(goalDescription))
    put("trigger_prompt", JsonPrimitive(triggerPrompt))
    deferUntil?.let { put("defer_until", JsonPrimitive(it)) }
    scheduleCron?.let { put("schedule_cron", JsonPrimitive(it)) }
}.toString()
