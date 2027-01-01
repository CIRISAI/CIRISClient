package ai.ciris.mobile.shared.viewmodels

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** What a question sends to a tool's services. [UNKNOWN] is a word this app doesn't know: it makes no claim about it. */
enum class ToolSends(val wire: String?) {
    PLACE_ROUGH("place_rough"), PLACE_EXACT("place_exact"), QUESTION("question"), NOTHING("nothing"), UNKNOWN(null);

    companion object { fun of(word: String?): ToolSends = entries.firstOrNull { it.wire != null && it.wire == word } ?: UNKNOWN }
}

/** A free tool of the AI assistant: an adapter it may start with, and which services it [asks]. */
data class FreeTool(val id: String, val defaultOn: Boolean, val asks: List<String>, val sends: ToolSends)

/**
 * The free tools setup asks about (CSD-083 §2.7): [tools] is what is drawn, and nothing else is ever sent. [unnamed] are ids
 * the assistant listed that this app has no name for. [readable] false: the list couldn't be read, so nothing in it is on.
 */
data class FreeToolList(val tools: List<FreeTool>, val readable: Boolean = true, val unnamed: Set<String> = emptySet())

/** The tools that use the person's place and are on by themselves: what giving a place gets them (CSD-083 §2.7). */
val FreeToolList.forAPlace: List<FreeTool>
    get() = tools.filter { it.defaultOn && (it.sends == ToolSends.PLACE_ROUGH || it.sends == ToolSends.PLACE_EXACT) }

const val WEB_SEARCH = "web_search"

/** The tools this app has a name for, by the key of its title. An id that isn't here is not shown and not sent. */
val FREE_TOOL_TITLES: Map<String, String> = mapOf(
    "weather" to "mobile.setup_agent_weather",
    "navigation" to "mobile.setup_agent_directions",
    WEB_SEARCH to "mobile.setup_agent_web_search",
)

/**
 * What an assistant that names none has: every released one up to today. Directions is off because it can only ask
 * OpenStreetMap's public server, whose limit all its users share (CIRISAgent#1523).
 */
fun toolsOfAnAssistantThatNamesNone(): FreeToolList = FreeToolList(
    listOf(
        FreeTool("weather", defaultOn = true, asks = listOf("NOAA", "Open-Meteo"), sends = ToolSends.PLACE_ROUGH),
        FreeTool("navigation", defaultOn = false, asks = listOf("OpenStreetMap"), sends = ToolSends.PLACE_EXACT),
    )
)

/** No answer, or one that can't be read: the same tools, all off. "On" is never guessed from it. */
fun toolsThatCouldNotBeRead(): FreeToolList =
    toolsOfAnAssistantThatNamesNone().let { l -> FreeToolList(l.tools.map { it.copy(defaultOn = false) }, readable = false) }

/** `GET /v1/setup/free-tools` as answered: 404 is an assistant from before the route, anything else but a readable 200 is no list. */
fun freeToolsAnswered(status: Int, body: String): FreeToolList {
    if (status == 404) return toolsOfAnAssistantThatNamesNone()
    if (status != 200) return toolsThatCouldNotBeRead()
    val listed = try {
        ((Json.parseToJsonElement(body) as? JsonObject)?.get("data") as? JsonObject)?.get("free_tools") as? JsonArray
    } catch (_: IllegalArgumentException) {
        null
    } ?: return toolsThatCouldNotBeRead()
    val read = listed.map { freeTool(it as? JsonObject) ?: return toolsThatCouldNotBeRead() }.distinctBy { it.id }
    val (named, unnamed) = read.partition { it.id in FREE_TOOL_TITLES }
    return FreeToolList(named, unnamed = unnamed.map { it.id }.toSet())
}

private fun freeTool(o: JsonObject?): FreeTool? {
    val id = o?.text("id")?.takeIf { it.isNotBlank() } ?: return null
    val on = (o["default_on"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: return null
    val asks = (o["asks"] as? JsonArray ?: return null).mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.let(::serviceName) }
    val sends = ToolSends.of(o.text("sends"))
    // What it would send can't be said, so it is the person who turns it on.
    return FreeTool(id, defaultOn = on && sends != ToolSends.UNKNOWN, asks = asks.take(MAX_SERVICES), sends = sends)
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** A service's name as the assistant gives it, on one line and no longer than a name is. */
private fun serviceName(raw: String): String? = raw
    .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
    .trim().take(MAX_SERVICE_NAME).trim().ifEmpty { null }

private const val MAX_SERVICES = 6
private const val MAX_SERVICE_NAME = 40
