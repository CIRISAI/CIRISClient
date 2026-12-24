package ai.ciris.mobile.shared.platform

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What a log line may hold of an answer: the reason it names, for a refused form which field was wrong and how, and its
 * length. Never the answer itself: a refused form comes back whole as `input`, whatever was typed into it, and nearly
 * every other answer holds what somebody wrote, reads or is called. The log is a file that people send to others (CSD-034).
 */
fun answerForLog(answer: String): String {
    val root = runCatching { Json.parseToJsonElement(answer) }.getOrNull() as? JsonObject
    val said = root?.let { it.saying("reason_id", "error", "code", "kind") + it["detail"].asDetail() }.orEmpty()
    return (said + "${answer.length} characters").joinToString(" ")
}

/** `detail` is a sentence, an object with a code and a sentence, or a list of the fields that were wrong. */
private fun JsonElement?.asDetail(): List<String> = when (this) {
    is JsonPrimitive -> text()?.let { listOf("detail=$it") }.orEmpty()
    is JsonObject -> saying("reason_id", "error", "code", "kind", "message")
    is JsonArray -> listOf("detail=" + mapNotNull { (it as? JsonObject)?.asWrongField() })
    null -> emptyList()
}

/** `body.admin_password: string_too_short`. Its `msg`, `input` and `ctx` can repeat what was typed, so they stay out. */
private fun JsonObject.asWrongField(): String {
    val where = (this["loc"] as? JsonArray)?.joinToString(".") { (it as? JsonPrimitive)?.content.orEmpty() }.orEmpty()
    return "$where: ${this["type"].text() ?: "?"}"
}

private fun JsonObject.saying(vararg keys: String): List<String> = keys.mapNotNull { key -> this[key].text()?.let { "$key=$it" } }

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.take(200)
