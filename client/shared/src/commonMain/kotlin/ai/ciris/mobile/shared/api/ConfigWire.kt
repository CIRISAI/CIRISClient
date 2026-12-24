package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.viewmodels.ConfigItemData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * `/v1/config` has TWO servers with two shapes (CSD-023 / CSD-031).
 *
 *  * **CIRISAgent** (`routes/config.py`, main): `{data: {configs: [{key, value:
 *    {string_value|int_value|float_value|bool_value|list_value|dict_value},
 *    updated_at, updated_by, is_sensitive}], total}}`; a PUT answers
 *    `{data: ConfigItemResponse}`.
 *  * **CIRISServer** (`src/config_api.rs`, origin/main): a BARE map
 *    `{key: {key, value, version, updated_by, scope}}` with a plain-JSON value,
 *    and a PUT answers a bare `ConfigEntry`.
 *
 * The generated client knew only the first, so against a node the list threw
 * "API returned null data" and a PUT that SUCCEEDED was reported as a failure —
 * which, in Transport's seven-key loop, stopped the write after the first key.
 *
 * The node also reads its values TYPED (`snap.bool()`, `snap.i64()` in
 * `graph_config.rs`, no coercion from strings), so a value is written with the
 * JSON type it has, not as a string.
 */

private val lenient = Json { ignoreUnknownKeys = true; isLenient = true }

/** Whose settings a config call means; [CIRISApiClient.configPath] turns it into a path (CSD-023). */
enum class ConfigScope {
    /** This device's own settings (the node's): Config, Transport, the capture switch. Always `/v1/config`. */
    DEVICE,

    /** The AI assistant's own: `/v1/agent/config`, passed on by the node (CIRISAgent 3.1); `/v1/config` without one. */
    ASSISTANT,
}

/**
 * Words in a key that say its value is a secret or a credential. Generous on purpose: masking a plain value costs a
 * press of Show; drawing a secret in clear cannot be undone.
 */
private val SENSITIVE_KEY_WORDS = listOf(
    "key", "secret", "token", "passw", "passphrase", "credential", "auth", "private", "seed", "mnemonic",
    "bearer", "cookie", "session", "salt", "signing", "cert", "recovery", "webhook", "dsn", "jwt", "oauth",
)

/** Short words matched only as a whole part of the key (`pin`, not `spinner`). */
private val SENSITIVE_KEY_PARTS = setOf("pin", "otp", "pw", "pwd", "pat", "sig", "psk", "hmac")

/** True when [key]'s name says its value is secret, whatever the server said. */
fun configKeyLooksSensitive(key: String): Boolean {
    val k = key.lowercase()
    if (SENSITIVE_KEY_WORDS.any { it in k }) return true
    return k.split('.', '_', '-', '/', ':', ' ').any { it in SENSITIVE_KEY_PARTS }
}

/**
 * Is [key]'s value drawn masked? The server's `is_sensitive` when it sent one; when it sent none (the node's
 * `ConfigEntry` has no such member: pending (CIRISServer)) the key's name decides ([configKeyLooksSensitive]).
 */
fun configMasked(key: String, isSensitive: Boolean?): Boolean = isSensitive ?: configKeyLooksSensitive(key)

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** The agent wraps values in `{string_value: …}` etc.; the node sends them plain. Unwrap either. */
fun unwrapConfigValue(value: JsonElement?): JsonElement {
    if (value == null) return JsonNull
    if (value is JsonObject) {
        val keys = listOf("string_value", "int_value", "float_value", "bool_value", "list_value", "dict_value")
        if (value.keys.isNotEmpty() && value.keys.all { it in keys }) {
            keys.forEach { k -> value[k]?.takeIf { it !is JsonNull }?.let { return it } }
            return JsonNull
        }
    }
    return value
}

/** How a config value reads on screen. One that is nothing is a dash. */
fun configDisplay(value: JsonElement): String = when (value) {
    is JsonNull -> "—"
    is JsonPrimitive -> value.content
    is JsonArray -> value.joinToString(", ") { configDisplay(it) }
    is JsonObject -> value.entries.joinToString(", ") { "${it.key}: ${configDisplay(it.value)}" }
}

/**
 * What the text editor opens with: a primitive as it displays, a list or a
 * dict as its JSON — the one form [configEdit] can write back as the same
 * type. (`a, b` reads well and cannot be parsed back into anything but a string.)
 */
fun configEditText(value: JsonElement): String = when (value) {
    is JsonNull -> ""
    is JsonArray, is JsonObject -> value.toString()
    else -> configDisplay(value)
}

private fun itemFrom(key: String, obj: JsonObject): ConfigItemData {
    val raw = unwrapConfigValue(obj["value"])
    return ConfigItemData(
        key = obj.str("key") ?: key,
        displayValue = configDisplay(raw),
        updatedAt = obj.str("updated_at"),
        updatedBy = obj.str("updated_by") ?: "",
        // Absent is not false: the node sends no `is_sensitive`, and [configMasked] then reads the key's name.
        isSensitive = (obj["is_sensitive"] as? JsonPrimitive)?.booleanOrNull,
        rawValue = raw,
        editValue = configEditText(raw),
    )
}

/** Parse a `GET /v1/config` body from either server. */
fun parseConfigListBody(raw: String): ConfigListData {
    val root = lenient.parseToJsonElement(raw) as? JsonObject
        ?: throw RuntimeException("config list: not a JSON object")
    val data = root["data"]
    if (data is JsonObject && data["configs"] is JsonArray) {
        val items = (data["configs"] as JsonArray).mapNotNull { el ->
            (el as? JsonObject)?.let { itemFrom(it.str("key") ?: "", it) }
        }
        val total = (data["total"] as? JsonPrimitive)?.longOrNull?.toInt() ?: items.size
        return ConfigListData(configs = items, total = total)
    }
    if (root.containsKey("data")) throw RuntimeException("API returned null data")
    // The node: a bare map of key → ConfigEntry.
    val items = root.entries.mapNotNull { (k, v) -> (v as? JsonObject)?.let { itemFrom(k, it) } }
        .sortedBy { it.key }
    return ConfigListData(configs = items, total = items.size)
}

/** Parse a `PUT /v1/config/{key}` body from either server. */
fun parseConfigItemBody(key: String, raw: String): ConfigItemData {
    val root = lenient.parseToJsonElement(raw) as? JsonObject
        ?: throw RuntimeException("config item: not a JSON object")
    val data = root["data"]
    return when {
        data is JsonObject -> itemFrom(key, data)
        root.containsKey("data") -> throw RuntimeException("API returned null data")
        else -> itemFrom(key, root)
    }
}

private val JSON_NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")

/** The parser takes an unquoted word for a value too. */
private fun JsonElement.isToTheLetter(): Boolean = when (this) {
    is JsonArray -> all { it.isToTheLetter() }
    is JsonObject -> values.all { it.isToTheLetter() }
    is JsonPrimitive -> isString || content in setOf("null", "true", "false") || JSON_NUMBER.matches(content)
}

/** The form a setting takes its value in, when it is no plain text: the JSON type it was read with. */
enum class ConfigForm { TRUE_OR_FALSE, WHOLE_NUMBER, NUMBER, LIST_OR_GROUP }

/** What a typed text comes to for a setting. */
sealed interface ConfigEdit {
    /** It is of the setting's type: [value] is what is sent. */
    data class Fits(val value: JsonElement) : ConfigEdit

    /** It is not, and is not sent: whoever reads the setting on the device would no longer find a value there. */
    data class Wants(val form: ConfigForm) : ConfigEdit
}

/**
 * What an edited text becomes on the wire: the JSON type the value HAD. A
 * boolean key stays a boolean and a number stays a number — the node does not
 * coerce, so a typo sent as a string would leave its reader without a value.
 *
 * A list or a dict is written back only as a list or a dict: the text must be
 * JSON of that type (the form [configEditText] opened it in), to the letter: an
 * unquoted word in it would go out as no JSON at all.
 */
fun configEdit(text: String, previous: JsonElement?): ConfigEdit {
    val t = text.trim()
    fun fits(value: JsonElement?, form: ConfigForm) = if (value != null) ConfigEdit.Fits(value) else ConfigEdit.Wants(form)
    val typed by lazy { runCatching { Json.parseToJsonElement(t) }.getOrNull()?.takeIf { it.isToTheLetter() } }
    return when {
        previous is JsonArray -> fits(typed as? JsonArray, ConfigForm.LIST_OR_GROUP)
        previous is JsonObject -> fits(typed as? JsonObject, ConfigForm.LIST_OR_GROUP)
        previous !is JsonPrimitive || previous is JsonNull || previous.isString -> ConfigEdit.Fits(JsonPrimitive(text))
        previous.booleanOrNull != null -> fits(t.lowercase().toBooleanStrictOrNull()?.let { JsonPrimitive(it) }, ConfigForm.TRUE_OR_FALSE)
        previous.longOrNull != null -> fits(t.toLongOrNull()?.let { JsonPrimitive(it) }, ConfigForm.WHOLE_NUMBER)
        else -> fits(t.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { JsonPrimitive(it) }, ConfigForm.NUMBER)
    }
}
