package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * A seed since the 0.6 server: the signed statements of a genesis, as text (`src/trust_root_api.rs` `import_root`).
 * [lists] holds them under the name the device reads them by: `statements` in hex, which is what
 * `GET /v1/trust-root/statements` serves, or `statements_base64`. They are sent as they came and never changed.
 */
data class SeedStatements(val lists: Map<String, List<String>>) {
    /**
     * The one root these statements are a genesis of, by its name in them, or null when none can be read here or they
     * name two. For the confirm alone: the device reads the statements itself, and decides by what it reads.
     */
    val root: String? by lazy {
        lists.flatMap { (form, texts) -> texts.mapNotNull { decoded(form, it)?.let(::genesisRootOf) } }.distinct().singleOrNull()
    }
}

private const val HEX = "statements"
private const val BASE64 = "statements_base64"

/** The statements [seed] lists, or null when it lists none: a seed from before the final genesis, or no seed at all. */
fun seedStatements(seed: JsonObject): SeedStatements? {
    val lists = listOf(HEX, BASE64).mapNotNull { form ->
        val texts = (seed[form] as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: return null }
        texts?.takeIf { it.isNotEmpty() }?.let { form to it }
    }
    return lists.takeIf { it.isNotEmpty() }?.let { SeedStatements(it.toMap()) }
}

/** What `POST /v1/trust-root/import` is sent: the statements alone, or the whole bundle a 0.5 node reads. */
fun trustRootImportBody(seed: JsonElement, allegianceFrom: String?): JsonObject = buildJsonObject {
    val statements = (seed as? JsonObject)?.let(::seedStatements)
    if (statements != null && seed !is JsonObject) statements.lists.forEach { (form, texts) -> put(form, JsonArray(texts.map(::JsonPrimitive))) }
    else put("bundle", seed)
    allegianceFrom?.trim()?.takeIf { it.isNotEmpty() }?.let { put("allegiance_from", it) }
}

@OptIn(ExperimentalEncodingApi::class)
private fun decoded(form: String, text: String): ByteArray? = runCatching {
    if (form == BASE64) return Base64.decode(text)
    require(text.length % 2 == 0)
    ByteArray(text.length / 2) { (text[2 * it].digitToInt(16) * 16 + text[2 * it + 1].digitToInt(16)).toByte() }
}.getOrNull()

private const val TYP = 16L

/**
 * `family_key_id` of a statement that is a voice of a genesis bundle (`COSE_Sign1` over a CBOR map, its `typ`
 * `ceg-genesis-bundle/2`); null for a row such a bundle names, and for bytes that are neither.
 */
private fun genesisRootOf(statement: ByteArray): String? = runCatching {
    val parts = Cbor(statement).item() as List<*>
    val header = Cbor(parts[0] as ByteArray).item() as Map<*, *>
    if ((header[TYP] as? String)?.startsWith("ceg-genesis-bundle/") != true) return null
    ((Cbor(parts[2] as ByteArray).item() as Map<*, *>)["family_key_id"] as? String)?.takeIf { it.isNotBlank() }
}.getOrNull()

/** As much of CBOR as a signed statement is written in: every length is definite, and no number matters here. */
private class Cbor(private val bytes: ByteArray) {
    private var at = 0

    fun item(depth: Int = 0): Any? {
        require(depth < 32) { "nested too deep" }
        val head = byte()
        val size = when (val low = head and 31) {
            in 0..23 -> low.toLong()
            in 24..27 -> (1..(1 shl (low - 24))).fold(0L) { n, _ -> (n shl 8) or byte().toLong() }
            else -> error("no definite length")
        }
        return when (head shr 5) {
            0 -> size
            1 -> -1 - size
            2 -> take(size)
            3 -> take(size).decodeToString()
            4 -> List(left(size)) { item(depth + 1) }
            5 -> buildMap<Any?, Any?> { repeat(left(size)) { put(item(depth + 1), item(depth + 1)) } }
            6 -> item(depth + 1) // a tag says what the item is, and the item is what is read
            else -> null
        }
    }

    private fun byte(): Int {
        require(at < bytes.size) { "cut short" }
        return bytes[at++].toInt() and 0xFF
    }

    /** No item is shorter than a byte: a count beyond what is left is a broken file, not a long list. */
    private fun left(n: Long): Int = n.also { require(it in 0..(bytes.size - at).toLong()) { "cut short" } }.toInt()

    private fun take(n: Long): ByteArray = left(n).let { len -> bytes.copyOfRange(at, at + len).also { at += len } }
}
