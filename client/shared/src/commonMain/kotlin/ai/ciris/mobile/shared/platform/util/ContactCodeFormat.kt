package ai.ciris.mobile.shared.platform.util

/**
 * WHICH FORMAT A PASTED CONTACT CODE IS IN (CIRISClient#409): only enough of
 * the code to tell "from a newer CIRIS" from "did not come through whole".
 *
 * The version travels twice in an edition-2 code (CIRISVerify
 * `edition2::fedcode`): the text prefix `CIRIS-V4-` and the payload's first
 * byte, `0x04`, followed by a kind byte 1..=5. Everything after the prefix is
 * base32 of the payload and a CRC-16-CCITT over it, so a code that lost or
 * changed characters on the way fails the CRC. That makes the split clean:
 *
 * - [NEWER]: the prefix names a version above 4, or the CRC holds and the
 *   payload names a version or a kind this client does not know. The code
 *   arrived whole; it is a format from a newer CIRIS.
 * - [DAMAGED]: a V4 code whose base32 or CRC is broken, or which ends before
 *   its version and kind. Copied short, or changed on the way.
 * - [CURRENT]: a whole V4 code in the format this client knows (whatever the
 *   node then says about it stands), and [NOT_A_CODE] for anything with no
 *   `CIRIS-V` prefix (a fed-ID, or text).
 *
 * The client never mints and never adds from this: the node still decides.
 * This only chooses which sentence a refusal is said with.
 */
object ContactCodeFormat {
    enum class Kind { NOT_A_CODE, NEWER, DAMAGED, CURRENT }

    /** The edition-2 version this client reads (`FEDCODE_E2_VERSION`). */
    const val KNOWN_VERSION = 4

    /** The kind bytes edition 2 assigns (user, agent, node, family, community). */
    private val KNOWN_KINDS = 1..5

    private const val B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun classify(text: String): Kind {
        val norm = text.filterNot { it.isWhitespace() || it == '-' }.uppercase()
        val m = Regex("^CIRISV([0-9]+)").find(norm) ?: return Kind.NOT_A_CODE
        val prefixVersion = m.groupValues[1].toIntOrNull() ?: return Kind.DAMAGED
        if (prefixVersion > KNOWN_VERSION) return Kind.NEWER
        // V1-V3 is the earlier form: the node names it (`code_without_pqc_commitment`).
        if (prefixVersion < KNOWN_VERSION) return Kind.CURRENT
        val raw = base32(norm.substring(m.range.last + 1)) ?: return Kind.DAMAGED
        if (raw.size < 4) return Kind.DAMAGED
        val payload = raw.copyOfRange(0, raw.size - 2)
        val declared = ((raw[raw.size - 2].toInt() and 0xFF) shl 8) or (raw[raw.size - 1].toInt() and 0xFF)
        if (crc16(payload) != declared) return Kind.DAMAGED
        val version = payload[0].toInt() and 0xFF
        val kind = payload[1].toInt() and 0xFF
        if (version > KNOWN_VERSION || kind !in KNOWN_KINDS) return Kind.NEWER
        return Kind.CURRENT
    }

    /**
     * The node refused a pasted code. The id it gives a newer format today is
     * `contacts.malformed_code` (detail `fedcode_version` or `fedcode_kind`),
     * or `contacts.unknown_fed_id` for a prefix it does not read; neither
     * says "newer". True when the refusal is one of those and the code itself
     * shows it arrived whole in a newer format.
     */
    fun refusalMeansNewer(reasonId: String?, token: String?, pasted: String): Boolean {
        if (reasonId != MALFORMED && reasonId != UNKNOWN_FED_ID) return false
        if (classify(pasted) == Kind.NEWER) return true
        // The node's own token, when the code is a V4 whose payload it read past the CRC.
        return reasonId == MALFORMED && token?.trim() in NEWER_TOKENS && classify(pasted) != Kind.DAMAGED
    }

    /**
     * The node's refusal token (`fedcode_version`, ...): the body's `detail`
     * member beside the English `error` (`refuse_detail`), which
     * [ai.ciris.mobile.shared.api.NodeRefusal.detail] does not keep.
     */
    fun tokenOf(body: String?): String? = try {
        val o = body?.let { kotlinx.serialization.json.Json.parseToJsonElement(it) } as? kotlinx.serialization.json.JsonObject
        (o?.get("detail") as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
    } catch (_: Exception) {
        null
    }

    const val MALFORMED = "contacts.malformed_code"
    const val UNKNOWN_FED_ID = "contacts.unknown_fed_id"

    /** The bundle key for "from a newer version of CIRIS". */
    const val NEWER_LINE = "mobile.contacts_code_newer"

    private val NEWER_TOKENS = setOf("fedcode_version", "fedcode_kind")

    private fun base32(text: String): ByteArray? {
        val out = ArrayList<Byte>(text.length * 5 / 8)
        var buffer = 0
        var bits = 0
        for (c in text) {
            val v = B32.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out += ((buffer shr bits) and 0xFF).toByte()
            }
        }
        return out.toByteArray()
    }

    internal fun crc16(data: ByteArray): Int {
        var crc = 0xFFFF
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x1021) and 0xFFFF else (crc shl 1) and 0xFFFF }
        }
        return crc
    }

    /** Base32 without padding, for tests that build a code. */
    internal fun base32Encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                sb.append(B32[(buffer shr bits) and 0x1F])
            }
        }
        if (bits > 0) sb.append(B32[(buffer shl (5 - bits)) and 0x1F])
        return sb.toString()
    }
}
