package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.ui.screens.MemoryList
import ai.ciris.mobile.shared.ui.screens.MemoryNodeData
import kotlinx.datetime.Instant
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** How many memories a page draws of a longer list. A device sends at most so many of each scope. */
internal const val MEMORIES_DRAWN = 1000

/** What a page tells of a memory's attributes. The rest is the device's bookkeeping, and some of it is marked sensitive. */
private val TOLD = listOf("content", "description", "source", "confidence", "category")

/**
 * A memory as the device sent it (CSD-027), read from the answer itself: the generated model fills in what was not sent
 * (a confidence of 1.0), and the page would draw it as the memory's.
 */
internal fun memoryNodeOf(node: JsonObject): MemoryNodeData {
    val attributes = (node["attributes"] as? JsonObject).orEmpty()
    return MemoryNodeData(
        id = node.getValue("id").jsonPrimitive.content,
        type = node.getValue("type").jsonPrimitive.content,
        scope = node.getValue("scope").jsonPrimitive.content,
        contentPreview = attributes["content"]?.let { wordsOf(it) }.orEmpty().take(200),
        attributesJson = TOLD.mapNotNull { name -> attributes[name]?.takeIf { it !is JsonNull }?.let { "$name: ${wordsOf(it)}" } }.joinToString("\n"),
        createdAt = attributes["created_at"]?.let { timeOf(it) },
        updatedAt = node["updated_at"]?.let { timeOf(it) },
    )
}

/**
 * The memories of a range (CSD-027, CIRISClient#627). The device sends the newest of each scope, newest first, and says
 * `truncated` when it left some out: only the newest [MEMORIES_DRAWN] of them all are then a whole list down to its last row.
 */
internal fun memoryListOf(data: JsonObject): MemoryList {
    val memories = data.getValue("memories").jsonArray.map { memoryNodeOf(it.jsonObject) }
    val cut = isCut(data)
    return MemoryList(if (cut) memories.take(MEMORIES_DRAWN) else memories, cut)
}

/** The device says that it holds more than it sent. A device that does not say is not guessed for. */
internal fun isCut(data: JsonObject): Boolean = (data["truncated"] as? JsonPrimitive)?.booleanOrNull == true

private fun wordsOf(value: JsonElement): String = (value as? JsonPrimitive)?.contentOrNull ?: value.toString()

private fun timeOf(value: JsonElement): String? =
    (value as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { sent -> runCatching { Instant.parse(sent).toString() }.getOrDefault(sent) }
