package ai.ciris.mobile.shared.models.federation

/**
 * A holder's voice of a genesis, in the bytes a device serves and takes (`COSE_Sign1` under tag 18, over a CBOR map):
 * the members the real humanity-accord voice has, short, with a signature nobody checks here.
 */
internal object GenesisVoice {
    /** [typ] null is a row such a bundle names: a statement too, and no voice of a genesis. */
    fun of(root: String, typ: String? = "ceg-genesis-bundle/2"): ByteArray {
        val claims = map(int(1) to text("urn:holder-a"), int(2) to text(root), int(6) to int(1_795_302_284), int(-70003) to int(2))
        val header = map(
            *listOfNotNull(int(1) to int(-70100), int(4) to bytes(ByteArray(32)), int(15) to claims, typ?.let { int(16) to text(it) }).toTypedArray(),
        )
        val cited = list(int(2), list(int(-16), bytes(ByteArray(32))))
        val payload = map(
            text("refs") to map(text("also") to map(text("cites") to list(cited, cited))),
            text("holders") to list(text("urn:holder-a"), text("urn:holder-b")),
            text("version") to int(1),
            text("asserted_at") to int(1_795_302_284_535),
            text("family_key_id") to text(root),
        )
        return head(6, 18) + list(bytes(header), map(), bytes(payload), bytes(ByteArray(300)))
    }

    fun hex(statement: ByteArray): String = statement.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    fun head(major: Int, n: Long): ByteArray {
        val (low, size) = when {
            n < 24 -> n.toInt() to 0
            n < 0x100 -> 24 to 1
            n < 0x10000 -> 25 to 2
            n < 0x100000000 -> 26 to 4
            else -> 27 to 8
        }
        return byteArrayOf((major shl 5 or low).toByte()) + ByteArray(size) { (n shr (8 * (size - 1 - it))).toByte() }
    }

    private fun int(n: Long) = if (n >= 0) head(0, n) else head(1, -1 - n)
    private fun bytes(b: ByteArray) = head(2, b.size.toLong()) + b
    private fun text(s: String) = s.encodeToByteArray().let { head(3, it.size.toLong()) + it }
    private fun list(vararg items: ByteArray) = items.fold(head(4, items.size.toLong())) { all, item -> all + item }
    private fun map(vararg pairs: Pair<ByteArray, ByteArray>) = pairs.fold(head(5, pairs.size.toLong())) { all, (k, v) -> all + k + v }
}
