package ai.ciris.mobile.shared.models.drive

/**
 * Where a PNG or a JPEG ends, and what follows it (CSD-007 §2, "Data after a
 * picture's end marker"; CIRISClient#474).
 *
 * A picture is drawn from its own bytes, which stop at its end marker. Data
 * after that marker is no part of what is drawn, so it never decides whether
 * the picture shows. It decides what "Save a copy" writes:
 *
 * - nothing after the end marker, or a camera's own trailer: the file as it
 *   arrived;
 * - anything else: the picture alone, the bytes through its end marker.
 *
 * The end is found by WALKING the format's own structure from the first byte
 * (JPEG segments and scans, PNG chunks), not by searching for the last `FFD9`
 * or `IEND`: a camera JPEG holds a second `FFD9` inside its EXIF thumbnail,
 * and its trailer can hold any bytes at all. Nothing here decodes a pixel: it
 * reads lengths and markers, in bounds, and allocates nothing that grows with
 * the file.
 *
 * **A camera trailer is recognised by its layout, never by a magic string.**
 * Two are known:
 *
 * - **Samsung SEF.** The file ends `<length> "SEFT"`; `length` bytes before
 *   that is a directory that opens `"SEFH"` and lists every block by its
 *   distance back from the directory and its size. Each block must open with
 *   the same four bytes as its directory entry and then a short name, and the
 *   blocks must fill the space up to the directory with no gap and no overlap
 *   (the layout ExifTool's `ProcessSamsung` reads).
 * - **MPF** (CIPA DC-007, Multi-Picture Format). The first picture's `APP2`
 *   `"MPF\0"` index lists the pictures that follow by offset and size (a gain
 *   map, a depth map, a large preview). Each must be a whole JPEG that ends
 *   exactly where the index says, and together they must fill the space with
 *   no gap.
 *
 * A file may carry both: the MPF pictures, then the SEF blocks. Every byte
 * after the first picture has to be accounted for by one of the two, or the
 * trailer is [After.Extra].
 *
 * **What recognising a trailer does not prove.** The layout is public, so
 * anyone can write it, and a block's contents are not read. What it rules out
 * is the cheap disguise: a file that also opens as an archive (a ZIP directory
 * anywhere after the picture is never a camera trailer), or loose bytes after
 * the end marker. The name the copy is saved under is still held to the
 * dangerous-extension block.
 */
internal object ImageTrailer {

    /** What follows the picture's own end marker. */
    sealed interface After {
        /** Nothing: the file ends where the picture does. */
        data object None : After

        /**
         * A camera's own trailer, whole: [pictures] JPEGs in all (the first and
         * those its MPF index lists), and a Samsung SEF trailer when [samsung].
         */
        data class Camera(val pictures: Int, val samsung: Boolean) : After

        /** Anything else. Not saved with the picture. */
        data object Extra : After
    }

    /** The picture is the first [end] bytes; [after] is what the rest is. */
    data class Extent(val end: Int, val after: After)

    /**
     * The extent of the picture in [bytes], which sniff as [sniffed]. Null when
     * that is not a PNG or a JPEG, or when the bytes hold no end marker at all
     * (a cut-off file): then there is no point to cut at and nothing is known
     * to follow.
     *
     * Where the structure cannot be walked (a damaged file, or one built not to
     * be), the end is taken to be the LAST end marker in the file, and whatever
     * follows it is [After.Extra], never a camera's. So nothing that follows a
     * final end marker is saved with a picture unless it is a camera trailer
     * that was verified from a picture that was walked.
     */
    fun of(sniffed: String, bytes: ByteArray): Extent? {
        val jpeg: Jpeg?
        val end: Int
        when (sniffed) {
            "image/png" -> {
                jpeg = null
                end = pngEnd(bytes)
                    ?: lastIndexOf(bytes, "IEND")?.let { minOf(it + 4 + PNG_CRC, bytes.size) }
                    ?: return null
            }
            "image/jpeg" -> {
                jpeg = walkJpeg(bytes, 0, bytes.size)
                end = jpeg?.end ?: lastIndexOf(bytes, "\u00FF\u00D9")?.let { it + 2 } ?: return null
            }
            else -> return null
        }
        if (end == bytes.size) return Extent(end, After.None)
        // An archive directory after the picture is an archive, whatever else the trailer looks like.
        val camera = if (jpeg != null && !hasZipDirectory(bytes, from = end)) cameraTrailer(bytes, jpeg) else null
        return Extent(end, camera ?: After.Extra)
    }

    /**
     * A ZIP end-of-central-directory record that starts at or after [from] and
     * before [until], looked for in the last 64 KB of the file: where an
     * archive reader looks for it.
     */
    fun hasZipDirectory(bytes: ByteArray, from: Int = 0, until: Int = bytes.size): Boolean {
        val first = maxOf(from, bytes.size - ZIP_EOCD_WINDOW, 0)
        for (i in minOf(bytes.size - ZIP_EOCD_MIN, until - 1) downTo first) {
            if (bytes[i].toInt() == 'P'.code && bytes[i + 1].toInt() == 'K'.code &&
                bytes[i + 2].toInt() == 5 && bytes[i + 3].toInt() == 6
            ) return true
        }
        return false
    }

    // ── JPEG ────────────────────────────────────────────────────────────────

    /** One JPEG: where it ends, and where its MPF index is (the byte after `"MPF\0"`, and the segment's end), if it has one. */
    private class Jpeg(val end: Int, val mpfBase: Int, val mpfEnd: Int)

    /**
     * Walk one JPEG from its `SOI` at [start] to its `EOI`, never reading at or
     * past [limit]. Segments are skipped by their length; after a start-of-scan
     * the coded data is passed over to the next real marker (`FF00` is a stuffed
     * byte and `FFD0`–`FFD7` are restart markers, both part of the scan). Null
     * when the bytes do not follow that structure.
     */
    private fun walkJpeg(b: ByteArray, start: Int, limit: Int): Jpeg? {
        fun u8(i: Int) = b[i].toInt() and 0xFF
        if (start < 0 || start + 4 > limit || u8(start) != 0xFF || u8(start + 1) != 0xD8) return null
        var i = start + 2
        var mpfBase = -1
        var mpfEnd = -1
        while (true) {
            if (i >= limit || u8(i) != 0xFF) return null
            while (i < limit && u8(i) == 0xFF) i++ // fill bytes before a marker
            if (i >= limit) return null
            val marker = u8(i)
            i++
            when {
                marker == 0xD9 -> return Jpeg(i, mpfBase, mpfEnd)
                // A second SOI, or a stuffed byte outside a scan: not this structure.
                marker == 0xD8 || marker == 0x00 -> return null
                // Markers with no length: TEM, and a restart marker.
                marker == 0x01 || marker in 0xD0..0xD7 -> Unit
                else -> {
                    if (i + 2 > limit) return null
                    val length = (u8(i) shl 8) or u8(i + 1)
                    if (length < 2 || i + length > limit) return null
                    if (marker == 0xE2 && mpfBase < 0 && length >= 2 + 4 + 8 && ascii(b, i + 2, "MPF\u0000")) {
                        mpfBase = i + 6
                        mpfEnd = i + length
                    }
                    i += length
                    if (marker == 0xDA) {
                        while (true) {
                            while (i < limit && u8(i) != 0xFF) i++
                            if (i + 1 >= limit) return null
                            val next = u8(i + 1)
                            if (next == 0x00 || next in 0xD0..0xD7) i += 2 else if (next == 0xFF) i += 1 else break
                        }
                    }
                }
            }
        }
    }

    /**
     * The camera trailer after [first], when every byte after it is accounted
     * for: by the pictures its MPF index lists, by a Samsung SEF trailer, or by
     * the one followed by the other.
     */
    private fun cameraTrailer(b: ByteArray, first: Jpeg): After.Camera? {
        val sefStart = samsungStart(b, first.end)
        val picturesEnd = sefStart ?: b.size
        var pictures = 1
        if (picturesEnd > first.end) {
            if (first.mpfBase < 0) return null
            val listed = mpfPictures(b, first.mpfBase, first.mpfEnd)?.sortedBy { it.first } ?: return null
            var at = first.end
            for ((from, to) in listed) {
                if (from != at.toLong() || to > picturesEnd) return null
                val picture = walkJpeg(b, from.toInt(), to.toInt()) ?: return null
                if (picture.end != to.toInt()) return null
                at = picture.end
            }
            if (at != picturesEnd) return null
            pictures += listed.size
        }
        return After.Camera(pictures, samsung = sefStart != null)
    }

    /**
     * The pictures after the first that an MPF index lists, as `start to end`
     * offsets in the file. [base] is the byte after `"MPF\0"`, which every
     * offset in the index counts from; [segmentEnd] is where the `APP2` segment
     * stops. Null when the index is not whole.
     */
    private fun mpfPictures(b: ByteArray, base: Int, segmentEnd: Int): List<Pair<Long, Long>>? {
        fun u8(i: Int) = (b[i].toInt() and 0xFF).toLong()
        if (base + 8 > segmentEnd) return null
        val little = when {
            ascii(b, base, "II*\u0000") -> true
            ascii(b, base, "MM\u0000*") -> false
            else -> return null
        }
        fun u16(i: Int) = if (little) u8(i) or (u8(i + 1) shl 8) else (u8(i) shl 8) or u8(i + 1)
        fun u32(i: Int) = if (little) u16(i) or (u16(i + 2) shl 16) else (u16(i) shl 16) or u16(i + 2)

        val ifd = base + u32(base + 4)
        if (ifd + 2 > segmentEnd) return null
        val fields = u16(ifd.toInt())
        if (fields < 1 || ifd + 2 + 12 * fields > segmentEnd) return null
        var images = -1L
        var entryBytes = -1L
        var entryOffset = -1L
        for (k in 0 until fields.toInt()) {
            val e = (ifd + 2 + 12 * k).toInt()
            when (u16(e)) {
                MPF_NUMBER_OF_IMAGES -> images = u32(e + 8)
                MPF_ENTRY -> { entryBytes = u32(e + 4); entryOffset = u32(e + 8) }
            }
        }
        if (images !in 2..MPF_MAX_PICTURES || entryBytes != MPF_ENTRY_BYTES * images) return null
        val entries = base + entryOffset
        if (entryOffset < 8 || entries + entryBytes > segmentEnd) return null
        val out = ArrayList<Pair<Long, Long>>()
        var firsts = 0
        for (k in 0 until images.toInt()) {
            val e = (entries + MPF_ENTRY_BYTES * k).toInt()
            val size = u32(e + 4)
            val offset = u32(e + 8)
            // The first picture is the one at offset 0: the file's own start.
            if (offset == 0L) { firsts++; continue }
            val start = base + offset
            if (size < 4 || start + size > b.size) return null
            out += start to start + size
        }
        return if (firsts == 1) out else null
    }

    // ── Samsung SEF ─────────────────────────────────────────────────────────

    /**
     * Where a Samsung SEF trailer's first block starts, when [b] ends in one
     * that is whole and lies entirely at or after [floor]. Null otherwise.
     */
    private fun samsungStart(b: ByteArray, floor: Int): Int? {
        fun u8(i: Int) = (b[i].toInt() and 0xFF).toLong()
        fun u32(i: Int) = u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16) or (u8(i + 3) shl 24)
        val n = b.size
        if (n - floor < 8 + SEF_HEADER + SEF_ENTRY + SEF_BLOCK_MIN || !ascii(b, n - 4, "SEFT")) return null
        val directoryBytes = u32(n - 8)
        if (directoryBytes < SEF_HEADER + SEF_ENTRY || directoryBytes > SEF_DIRECTORY_MAX) return null
        val directory = n - 8 - directoryBytes.toInt()
        if (directory < floor || !ascii(b, directory, "SEFH")) return null
        val count = u32(directory + 8)
        if (count < 1 || SEF_HEADER + SEF_ENTRY * count != directoryBytes) return null

        val blocks = ArrayList<Pair<Int, Int>>(count.toInt())
        for (k in 0 until count.toInt()) {
            val e = directory + SEF_HEADER + SEF_ENTRY * k
            val back = u32(e + 4) // how far before the directory the block starts
            val size = u32(e + 8)
            if (size < SEF_BLOCK_MIN || size > back || back > directory - floor) return null
            val start = directory - back.toInt()
            // A block opens with its directory entry's own first four bytes, then its name.
            if ((0 until 4).any { b[start + it] != b[e + it] }) return null
            val nameBytes = u32(start + 4)
            if (nameBytes < 1 || nameBytes > SEF_NAME_MAX || 8 + nameBytes > size) return null
            if ((0 until nameBytes.toInt()).any { !isNameChar(b[start + 8 + it].toInt()) }) return null
            blocks += start to start + size.toInt()
        }
        blocks.sortBy { it.first }
        var at = blocks.first().first
        for ((from, to) in blocks) {
            if (from != at) return null
            at = to
        }
        return if (at == directory) blocks.first().first else null
    }

    private fun isNameChar(c: Int) =
        c in 'A'.code..'Z'.code || c in 'a'.code..'z'.code || c in '0'.code..'9'.code || c == '_'.code

    // ── PNG ─────────────────────────────────────────────────────────────────

    /** The byte after a PNG's `IEND` chunk and its CRC, reached chunk by chunk from `IHDR`. */
    private fun pngEnd(b: ByteArray): Int? {
        fun u8(i: Int) = (b[i].toInt() and 0xFF).toLong()
        var i = PNG_SIGNATURE
        var first = true
        while (true) {
            if (i + PNG_CHUNK_OVERHEAD > b.size) return null
            val length = (u8(i) shl 24) or (u8(i + 1) shl 16) or (u8(i + 2) shl 8) or u8(i + 3)
            val next = i + PNG_CHUNK_OVERHEAD + length
            if (next > b.size) return null
            if (first && !ascii(b, i + 4, "IHDR")) return null
            first = false
            val last = ascii(b, i + 4, "IEND")
            i = next.toInt()
            if (last) return i
        }
    }

    private fun ascii(b: ByteArray, from: Int, s: String): Boolean =
        from >= 0 && from + s.length <= b.size && s.indices.all { b[from + it].toInt() and 0xFF == s[it].code }

    /** Where the bytes of [s] (one byte per character) last occur in [b]. */
    private fun lastIndexOf(b: ByteArray, s: String): Int? {
        val last = s[s.length - 1].code.toByte()
        for (i in b.size - s.length downTo 0) {
            if (b[i + s.length - 1] == last && ascii(b, i, s)) return i
        }
        return null
    }

    private const val ZIP_EOCD_MIN = 22
    private const val ZIP_EOCD_WINDOW = 65_536 + ZIP_EOCD_MIN

    private const val MPF_NUMBER_OF_IMAGES = 0xB001L
    private const val MPF_ENTRY = 0xB002L
    private const val MPF_ENTRY_BYTES = 16L
    /** More pictures than any camera writes into one file; a bound on the walk, not a format limit. */
    private const val MPF_MAX_PICTURES = 32L

    /** `"SEFH"`, a version and a count. */
    private const val SEF_HEADER = 12
    private const val SEF_ENTRY = 12
    /** A block is at least its four type bytes and its name's length. */
    private const val SEF_BLOCK_MIN = 8
    /** ExifTool reads no SEF directory of 64 KB or more. */
    private const val SEF_DIRECTORY_MAX = 0xFFFFL
    private const val SEF_NAME_MAX = 64L

    private const val PNG_SIGNATURE = 8
    /** Length, type and CRC. */
    private const val PNG_CHUNK_OVERHEAD = 12
    private const val PNG_CRC = 4
}
