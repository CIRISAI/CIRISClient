package ai.ciris.mobile.shared.models

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * What `GET /v1/setup/options` serves (CSD-088 §3.1; CIRISServer e06b8e71,
 * `FSD/SERVER_0_6_SETUP_API.md` §1). The node serves numbers and tokens, never
 * prose, so every member here is a raw value and the client's sentences are its
 * own strings keyed on them.
 *
 * Parsed by hand over a [JsonObject] and tolerant on purpose: a member that is
 * absent, of another type, or a token this client has no words for becomes null
 * or an unknown string, never an exception. The screen draws what it can read
 * and draws nothing for what it cannot (CSD-088 §3.1: "a word it does not know
 * renders as the option's disabled state").
 */
data class SetupOptions(
    /** `announce.default`. */
    val announceDefault: Boolean?,
    val shaping: ShapingOptions?,
    val relay: RelayOptions?,
    val anonymous: AnonymousOptions?,
) {
    companion object {
        /** From a body that is flat or inside `{"data": …}`. Null when it is not an object at all. */
        fun fromBody(body: JsonElement?): SetupOptions? {
            val top = body as? JsonObject ?: return null
            val root = (top["data"] as? JsonObject) ?: top
            return SetupOptions(
                announceDefault = (root["announce"] as? JsonObject).bool("default"),
                shaping = (root["shaping"] as? JsonObject)?.let(ShapingOptions::from),
                relay = (root["relay"] as? JsonObject)?.let(RelayOptions::from),
                anonymous = (root["anonymous"] as? JsonObject)?.let(AnonymousOptions::from),
            )
        }
    }
}

/** One row of `shaping.classes`: the figures for one device class (edge's table, plus the server's `file_1mb_ms`). */
data class ShapeClass(
    val cls: String,
    val bytesPerSecond: Long?,
    val file1MbMs: Long?,
    val meanLatencyMs: Long?,
    /** Bytes a month each way on the wire: cell bytes plus seal, header and proof overhead (the server's doc). */
    val monthlyCoverBytes: Long?,
    val monthlyCellBytes: Long?,
    val onByDefault: Boolean?,
)

data class ShapingOptions(
    /** `server`, `home`, `phone_wifi` or `phone_cellular`; another word is kept as sent. */
    val nodeClass: String?,
    /** The positions the node serves, in its order: `off`, `offering`, `shaped_only`. */
    val positions: List<String>,
    /** The single default position; null when the node served none, or two networks that differ. */
    val defaultPosition: String?,
    /** `default_position` was an object whose two networks differ: nothing is preselected. */
    val defaultSplit: Boolean,
    val linkCount: Long?,
    /**
     * `files_max_bytes` by position. A key with a null value is "no shaped-link bound";
     * 0 is "no files at this position yet"; a key that is absent is unknown.
     */
    val filesMaxBytes: Map<String, Long?>,
    val classes: List<ShapeClass>,
) {
    val isPhone: Boolean get() = nodeClass?.startsWith("phone") == true

    /** This device's own row of the table. */
    val thisDevice: ShapeClass? get() = classes.firstOrNull { it.cls == nodeClass }

    /** The mobile-data row, drawn beside the position on a phone. */
    val mobileData: ShapeClass? get() = classes.firstOrNull { it.cls == "phone_cellular" }

    companion object {
        fun from(o: JsonObject): ShapingOptions {
            val def = o["default_position"]
            var single: String? = null
            var split = false
            when (def) {
                is JsonPrimitive -> single = def.contentOrNull?.takeIf { def.isString }
                is JsonObject -> {
                    val wifi = (def["wifi"] as? JsonPrimitive)?.contentOrNull
                    val cell = (def["cellular"] as? JsonPrimitive)?.contentOrNull
                    if (wifi != null && wifi == cell) single = wifi else split = true
                }
                else -> {}
            }
            val files = LinkedHashMap<String, Long?>()
            (o["files_max_bytes"] as? JsonObject)?.forEach { (k, v) ->
                files[k] = (v as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
            }
            return ShapingOptions(
                nodeClass = o.str("node_class"),
                positions = (o["positions"] as? JsonArray).arrOrEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
                defaultPosition = single,
                defaultSplit = split,
                linkCount = o.long("link_count"),
                filesMaxBytes = files,
                classes = (o["classes"] as? JsonArray).arrOrEmpty().mapNotNull { e ->
                    val c = e as? JsonObject ?: return@mapNotNull null
                    val name = c.str("class") ?: return@mapNotNull null
                    ShapeClass(
                        cls = name,
                        bytesPerSecond = c.long("bytes_per_s"),
                        file1MbMs = c.long("file_1mb_ms"),
                        meanLatencyMs = c.long("mean_latency_ms"),
                        monthlyCoverBytes = c.long("monthly_cover_bytes_each_way"),
                        monthlyCellBytes = c.long("monthly_cell_bytes_each_way"),
                        onByDefault = c.bool("on_by_default"),
                    )
                },
            )
        }
    }
}

data class RelayOptions(
    /** `relay.default` by position (all true on 0.6, by CC's ruling that relay is independent of shaping). */
    val defaultByPosition: Map<String, Boolean>,
    /** `relay.carries` by position; `shaped_only` is `rows_and_tier_packets`. */
    val carries: Map<String, String>,
    /** `relay.reach`: `announced` is `all`, `unannounced` is `contacts_only`. Both are always served. */
    val reach: Map<String, String>,
    /** False on a serve seat. */
    val canOptOut: Boolean,
    /** True on a serve seat: helping is a fact, not a choice. */
    val isFact: Boolean,
    val phoneWifiChargingOnly: Boolean,
) {
    companion object {
        fun from(o: JsonObject): RelayOptions {
            fun bools(k: String) = (o[k] as? JsonObject).objOrEmpty().mapNotNull { (n, v) ->
                (v as? JsonPrimitive)?.booleanOrNull?.let { n to it }
            }.toMap()
            fun strs(k: String) = (o[k] as? JsonObject).objOrEmpty().mapNotNull { (n, v) ->
                (v as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.let { n to it }
            }.toMap()
            // An absent `can_opt_out` is read as "not offered": the control is drawn only when the node says so.
            return RelayOptions(
                defaultByPosition = bools("default"),
                carries = strs("carries"),
                reach = strs("reach"),
                canOptOut = o.bool("can_opt_out") ?: false,
                isFact = o.bool("is_fact") ?: false,
                phoneWifiChargingOnly = o.bool("phone_wifi_charging_only") ?: false,
            )
        }
    }
}

data class AnonymousOptions(
    val available: Boolean,
    /** `onion_tier_unavailable_floor`, `onion_tier_unavailable_liveness`, or a token this client has no words for. */
    val refusalToken: String?,
    /** The node's English text (CC's fixed string): a fallback, never the primary. */
    val text: String?,
    /** Three numbers when a mesh runs; empty when none does (the server's doc) — drawn only when there are three. */
    val relaysPerLayer: List<Long>,
    val minRelaysPerLayer: Long?,
) {
    companion object {
        fun from(o: JsonObject) = AnonymousOptions(
            // Absent means not available: nothing is offered on a guess.
            available = o.bool("available") ?: false,
            refusalToken = o.str("refusal_token"),
            text = o.str("text"),
            relaysPerLayer = (o["relays_per_layer"] as? JsonArray).arrOrEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.longOrNull },
            minRelaysPerLayer = o.long("min_relays_per_layer"),
        )
    }
}

/**
 * The body of `POST /v1/setup/options`: all four members, and no others.
 * [shaping] is one position; the node accepts a single position on a phone and
 * uses it for both networks (§3.1).
 */
data class SetupOptionsBody(
    val announce: Boolean,
    val shaping: String,
    val relay: Boolean,
    val anonymous: Boolean,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("announce", announce)
        put("shaping", shaping)
        put("relay", relay)
        put("anonymous", anonymous)
    }
}

/** How a `POST /v1/setup/options` ended. A refusal is an answer with a reason id; no answer is not a refusal. */
sealed class SetupOptionsWrite {
    /** 200 `{applied, effective}`. [effective] is `next_start` at edge 000e2739, kept as sent. */
    data class Kept(val effective: String?) : SetupOptionsWrite()

    /** A non-2xx the node explained: `{reason_id, field, text, relays_per_layer}`. [reasonId] null = a body with no id. */
    data class Refused(
        val status: Int,
        val reasonId: String?,
        val field: String?,
        val text: String?,
        val relaysPerLayer: List<Long>,
    ) : SetupOptionsWrite()

    /** A timeout, a 5xx, a plain-text 403 or a body that is not the node's: unknown, never drawn as a refusal. */
    data object NoAnswer : SetupOptionsWrite()
}

private fun JsonObject?.str(k: String): String? =
    (this?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private fun JsonObject?.bool(k: String): Boolean? = (this?.get(k) as? JsonPrimitive)?.booleanOrNull

private fun JsonObject?.long(k: String): Long? =
    (this?.get(k) as? JsonPrimitive)?.takeIf { !it.isString && it !is JsonNull }?.longOrNull

private fun JsonObject?.objOrEmpty(): JsonObject = this ?: JsonObject(emptyMap())
private fun JsonArray?.arrOrEmpty(): JsonArray = this ?: JsonArray(emptyList())
