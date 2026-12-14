package ai.ciris.mobile.shared.models.drive

/**
 * Real image bytes, built here from their parts so a test can say exactly what
 * follows a picture's end marker (CIRISClient#474). Nothing is read from disk.
 *
 * The JPEG is a whole baseline picture: 8×8, one grey component, one DC code
 * and one end-of-block code. The PNG is a whole 1×1 grey picture with correct
 * CRCs. Both decode in an ordinary viewer.
 */
internal object ReceivedImageFixtures {

    fun bytes(vararg v: Int): ByteArray = ByteArray(v.size) { v[it].toByte() }
    fun ascii(s: String): ByteArray = ByteArray(s.length) { s[it].code.toByte() }
    fun le16(v: Int): ByteArray = bytes(v and 0xFF, (v shr 8) and 0xFF)
    fun le32(v: Int): ByteArray = bytes(v and 0xFF, (v shr 8) and 0xFF, (v shr 16) and 0xFF, (v ushr 24) and 0xFF)
    fun be32(v: Int): ByteArray = bytes((v ushr 24) and 0xFF, (v shr 16) and 0xFF, (v shr 8) and 0xFF, v and 0xFF)

    // ── JPEG ────────────────────────────────────────────────────────────────

    /** One JPEG segment: the marker, its two-byte length (which counts itself), and the payload. */
    fun segment(marker: Int, payload: ByteArray): ByteArray =
        bytes(0xFF, marker, (payload.size + 2) shr 8, (payload.size + 2) and 0xFF) + payload

    private val soi = bytes(0xFF, 0xD8)
    private val eoi = bytes(0xFF, 0xD9)
    private val jfif = segment(0xE0, ascii("JFIF") + bytes(0, 1, 1, 0, 0, 1, 0, 1, 0, 0))
    private val quantisation = segment(0xDB, bytes(0) + ByteArray(64) { 1 })
    private val frame = segment(0xC0, bytes(8, 0, 8, 0, 8, 1, 1, 0x11, 0))
    /** A Huffman table with one code, of one bit, for the symbol 0. [id] is 0x00 for DC, 0x10 for AC. */
    private fun huffman(id: Int) = segment(0xC4, bytes(id, 1) + ByteArray(15) + bytes(0))
    private val scan = segment(0xDA, bytes(1, 1, 0x00, 0, 63, 0)) + bytes(0x3F) // DC 0, end of block, padded with ones

    /** A whole baseline JPEG. [extra] segments go after the JFIF header, where a camera puts EXIF and MPF. */
    fun jpeg(extra: ByteArray = ByteArray(0)): ByteArray =
        soi + jfif + extra + quantisation + frame + huffman(0x00) + huffman(0x10) + scan + eoi

    /**
     * An `APP1` segment that holds an `FFD9` of its own, the way an EXIF
     * thumbnail does. The picture does not end there.
     */
    val exifWithAThumbnailEnd: ByteArray = segment(0xE1, ascii("Exif") + bytes(0, 0) + bytes(0xFF, 0xD8, 0xFF, 0xD9) + ByteArray(6))

    // ── Samsung SEF ─────────────────────────────────────────────────────────

    /** One SEF block: two zero bytes, its type, its name's length, its name, its data. */
    class SefBlock(val type: Int, val name: String, val data: ByteArray) {
        val bytes: ByteArray get() = le16(0) + le16(type) + le32(name.length) + ascii(name) + data
    }

    /** What a Samsung camera writes after the end marker: the time taken, and a motion photo's clip. */
    val samsungBlocks: List<SefBlock> = listOf(
        SefBlock(0x0A01, "Image_UTC_Data", ascii("1765670400000")),
        SefBlock(0x0A30, "MotionPhoto_Data", ascii("....ftypmp42") + ByteArray(40) { (it * 7).toByte() }),
    )

    /**
     * A Samsung SEF trailer: the blocks, then the `SEFH` directory that lists
     * each by how far before the directory it starts and its size, then the
     * directory's length and `SEFT`.
     */
    fun samsungTrailer(blocks: List<SefBlock> = samsungBlocks): ByteArray {
        val data = blocks.fold(ByteArray(0)) { acc, b -> acc + b.bytes }
        var directory = ascii("SEFH") + le32(106) + le32(blocks.size)
        var before = data.size // the first block starts this far before the directory
        for (b in blocks) {
            directory += le16(0) + le16(b.type) + le32(before) + le32(b.bytes.size)
            before -= b.bytes.size
        }
        return data + directory + le32(directory.size) + ascii("SEFT")
    }

    // ── MPF ─────────────────────────────────────────────────────────────────

    /**
     * A JPEG whose MPF index (CIPA DC-007) lists [second] as the picture that
     * follows it, and that picture after it: what a camera writes for a gain
     * map or a depth map. [declaredSize] is the size the index gives for the
     * second picture; the true one by default.
     */
    fun jpegWithASecondPicture(second: ByteArray = jpeg(), declaredSize: Int = second.size): ByteArray {
        fun index(firstSize: Int, secondOffset: Int): ByteArray {
            val ifd = le16(3) +
                le16(0xB000) + le16(7) + le32(4) + ascii("0100") +
                le16(0xB001) + le16(4) + le32(1) + le32(2) +
                le16(0xB002) + le16(7) + le32(32) + le32(8 + 2 + 36 + 4) +
                le32(0)
            val entries = le32(0x20030000) + le32(firstSize) + le32(0) + le16(0) + le16(0) +
                le32(0) + le32(declaredSize) + le32(secondOffset) + le16(0) + le16(0)
            return segment(0xE2, ascii("MPF") + bytes(0) + ascii("II*") + bytes(0) + le32(8) + ifd + entries)
        }
        // The index has a fixed size, so the first picture's size does not depend on the numbers in it.
        val firstSize = jpeg(index(0, 0)).size
        // Offsets count from the byte after "MPF\0": SOI, the JFIF segment, then the APP2 marker, length and "MPF\0".
        val base = soi.size + jfif.size + 4 + 4
        return jpeg(index(firstSize, firstSize - base)) + second
    }

    // ── PNG ─────────────────────────────────────────────────────────────────

    private fun crc32(data: ByteArray): Int {
        var crc = -1
        for (byte in data) {
            crc = crc xor (byte.toInt() and 0xFF)
            repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xEDB88320.toInt() else crc ushr 1 }
        }
        return crc.inv()
    }

    private fun chunk(type: String, data: ByteArray): ByteArray =
        be32(data.size) + ascii(type) + data + be32(crc32(ascii(type) + data))

    /** A whole 1×1 grey PNG: `IHDR`, one stored `IDAT`, `IEND`. */
    val png: ByteArray = bytes(0x89, 'P'.code, 'N'.code, 'G'.code, 0x0D, 0x0A, 0x1A, 0x0A) +
        chunk("IHDR", be32(1) + be32(1) + bytes(8, 0, 0, 0, 0)) +
        // zlib: a stored block of two bytes (the row's filter, one grey pixel) and its Adler-32.
        chunk("IDAT", bytes(0x78, 0x01, 0x01, 0x02, 0x00, 0xFD, 0xFF, 0x00, 0x00, 0x00, 0x02, 0x00, 0x01)) +
        chunk("IEND", ByteArray(0))

    // ── What can follow a picture ───────────────────────────────────────────

    /** A whole (empty) ZIP archive: its end-of-central-directory record, with a local header before it. */
    val zip: ByteArray = ascii("PK") + bytes(3, 4) + ByteArray(26) + ascii("PK") + bytes(5, 6) + ByteArray(18)

    val html: ByteArray = ascii("<!DOCTYPE html><script>alert(1)</script>")

    /** Bytes with no structure: a fixed sequence, so a failure reproduces. */
    val noise: ByteArray = ByteArray(512) { ((it * 197 + 13) xor (it shr 3)).toByte() }
}
