package ai.ciris.mobile.shared.models.drive

/**
 * What a photo says of itself, beside what can be seen in it (CSD-091 §2.6, CIRISClient#486): where it was taken, when,
 * with which camera, and a name written in it.
 */
data class PhotoNotes(val place: Boolean = false, val time: Boolean = false, val camera: Boolean = false, val name: Boolean = false) {
    val any: Boolean get() = place || time || camera || name
    operator fun plus(o: PhotoNotes) = PhotoNotes(place || o.place, time || o.time, camera || o.camera, name || o.name)
}

/**
 * Reads a photo's notes, and makes the same photo without them. By bytes alone: the picture in it is never decoded, and
 * its own data stays as it is, byte for byte. JPEG, PNG and WebP, which is what the node makes copies of besides GIF.
 */
object PhotoData {
    /** What it says of itself; null for bytes that are no photo this reads, so that nothing is ever promised of them. */
    fun notes(b: ByteArray): PhotoNotes? = parts(b)?.let { all -> all.fold(PhotoNotes()) { n, p -> n + notesOf(p) } }

    /**
     * The photo without its notes: which way up it is and its colours stay. Null where that isn't certain, and then nothing
     * is sent in its place. What was made is read again before it is handed out.
     */
    fun without(b: ByteArray): ByteArray? {
        val all = parts(b) ?: return null
        val up = all.firstNotNullOfOrNull { p -> p.tiff(b)?.let { Tiff.of(b, it)?.orientation } }?.takeIf { it in 2..8 }
        val made = when (all.first().of) {
            Kind.JPEG -> jpegWithout(b, all, up)
            Kind.PNG -> pngWithout(b, all, up)
            Kind.WEBP -> webpWithout(b, all, up)
        } ?: return null
        val again = parts(made) ?: return null
        val clean = again.all { p -> p.stays || p.isOnlyUp(made, up) } && again.none { notesOf(it, made).any }
        return made.takeIf { clean }
    }

    /** Which way up it is (1 to 8, as Exif counts), or null where it doesn't say. */
    fun up(b: ByteArray): Int? = parts(b)?.firstNotNullOfOrNull { p -> p.tiff(b)?.let { Tiff.of(b, it)?.orientation } }?.takeIf { it in 1..8 }

    /** How many pixels it has, by its header alone. Null where the header isn't one this reads. GIF too. */
    fun pixels(b: ByteArray): Long? = sides(b)?.let { (w, h) -> w * h }

    /**
     * A HEIC names the size of the whole and of each of its tiles (`ispe`), all in its head: the largest is the whole. Read as far
     * as such a head goes; a photo without one is of no known size.
     */
    private fun heicSides(b: ByteArray): Pair<Long, Long>? =
        (0 until minOf(b.size - 16, HEIC_HEAD)).filter { b.u8(it) == 0x69 && b.has(it, "ispe") }
            .map { (b.be32(it + 8).toLong() and 0xffffffffL) to (b.be32(it + 12).toLong() and 0xffffffffL) }
            .filter { (w, h) -> w in 1..100_000 && h in 1..100_000 }.maxByOrNull { (w, h) -> w * h }

    private const val HEIC_HEAD = 262_144

    /** Its two sides, in pixels, as they lie in the file. */
    fun sides(b: ByteArray): Pair<Long, Long>? = try {
        when {
            b.has(0, "GIF8") && b.size > 10 -> (b.u8(6) or (b.u8(7) shl 8)).toLong() to (b.u8(8) or (b.u8(9) shl 8)).toLong()
            b.size > 24 && b.u8(0) == 0x89 && b.has(12, "IHDR") -> (b.be32(16).toLong() and 0xffffffffL) to (b.be32(20).toLong() and 0xffffffffL)
            b.size > 30 && b.has(0, "RIFF") && b.has(8, "WEBP") -> when {
                b.has(12, "VP8X") -> (1L + (b.le32(24) and 0xffffff)) to (1L + (b.le32(26) ushr 8 and 0xffffff))
                b.has(12, "VP8L") -> b.le32(21).let { v -> (1L + (v and 0x3fff)) to (1L + (v ushr 14 and 0x3fff)) }
                b.has(12, "VP8 ") -> (b.le32(26) and 0x3fff).toLong() to (b.le32(26) ushr 16 and 0x3fff).toLong()
                else -> null
            }
            b.size > 4 && b.u8(0) == 0xff && b.u8(1) == 0xd8 -> jpegSides(b)
            b.size > 16 && b.has(4, "ftyp") -> heicSides(b)
            else -> null
        }?.takeIf { it.first > 0 && it.second > 0 }
    } catch (e: IndexOutOfBoundsException) {
        null
    }

    private fun jpegSides(b: ByteArray): Pair<Long, Long>? {
        var i = 2
        while (i + 9 < b.size) {
            if (b.u8(i) != 0xff) return null
            val m = b.u8(i + 1)
            if (m == 0xff) { i++; continue }
            if (m in 0xc0..0xcf && m != 0xc4 && m != 0xc8 && m != 0xcc) return b.be16(i + 7).toLong() to b.be16(i + 5).toLong()
            if (m == 0xda || m == 0xd9) return null
            i += 2 + b.be16(i + 2)
        }
        return null
    }

    /**
     * [made], a JPEG of the same photo, with everything [from] says of itself and its colours: for one that was made smaller by a
     * means that leaves the notes behind. [colours]: its profile too, where the pixels are still in it. Itself where [from] is no JPEG.
     */
    fun withNotesOf(from: ByteArray, made: ByteArray, colours: Boolean = true): ByteArray {
        val told = parts(from)?.filter { it.of == Kind.JPEG && (it.name in listOf("Exif", "XMP", "IPTC") || colours && it.name == "ICC") } ?: return made
        val rest = parts(made)?.takeIf { it.first().of == Kind.JPEG } ?: return made
        return joined(listOf(rest.first().raw(made)) + told.map { it.raw(from) } + rest.drop(1).filter { it.name != "Exif" && (it.name != "ICC" || told.none { t -> t.name == "ICC" }) }.map { it.raw(made) })
    }

    // ── the parts of a file ──

    internal enum class Kind { JPEG, PNG, WEBP }

    /**
     * One part of a file: its bytes [from] until [end], what it holds from [data] on, and its [name]. [stays]: the picture
     * needs it. Everything that isn't known to be needed goes.
     */
    internal class Part(val of: Kind, val name: String, val from: Int, val data: Int, val end: Int, val stays: Boolean, private val file: ByteArray) {
        /** Where its TIFF part begins, if it holds Exif. */
        fun tiff(b: ByteArray): IntRange? = when {
            of == Kind.JPEG && name == "Exif" -> data + 6 until end
            of == Kind.PNG && name == "eXIf" -> data until end - 4
            of == Kind.WEBP && name == "EXIF" -> (if (b.has(data, "Exif\u0000\u0000")) data + 6 else data) until minOf(end, data + b.le32(from + 4))
            else -> null
        }
        val bytes: ByteArray get() = file
        /** It holds nothing but which way up the photo is, as this writes it. */
        fun isOnlyUp(b: ByteArray, up: Int?): Boolean = up != null && tiff(b)?.let { r -> b.copyOfRange(r.first, r.last + 1).contentEquals(onlyUp(up)) } == true
    }

    private fun parts(b: ByteArray): List<Part>? = when {
        b.size > 4 && b.u8(0) == 0xff && b.u8(1) == 0xd8 -> jpeg(b)
        b.size > 8 && b.u8(0) == 0x89 && b.has(1, "PNG\r\n\u001a\n") -> png(b)
        b.size > 12 && b.has(0, "RIFF") && b.has(8, "WEBP") -> webp(b)
        else -> null
    }

    /** The markers of a JPEG up to its end marker. What follows that (a clip, a second picture) is a part of its own and doesn't stay. */
    private fun jpeg(b: ByteArray): List<Part>? {
        val out = mutableListOf(Part(Kind.JPEG, "SOI", 0, 2, 2, true, b))
        var i = 2
        while (true) {
            if (i >= b.size || b.u8(i) != 0xff) return null
            val from = i
            while (i < b.size && b.u8(i) == 0xff) i++
            if (i >= b.size) return null
            val m = b.u8(i++)
            if (m == 0xd9) {
                out += Part(Kind.JPEG, "EOI", from, i, i, true, b)
                if (i < b.size) out += Part(Kind.JPEG, "after", i, i, b.size, false, b)
                return out
            }
            if (m == 0x01 || m in 0xd0..0xd8 || m == 0) return null
            if (i + 2 > b.size) return null
            val end = i + b.be16(i)
            if (b.be16(i) < 2 || end > b.size) return null
            val data = i + 2
            val name = when {
                m == 0xfe -> "comment"
                m == 0xe0 -> if (b.has(data, "JFIF\u0000")) "JFIF" else "APP0"
                m == 0xe1 -> if (b.has(data, "Exif\u0000")) "Exif" else if (b.has(data, "http://ns.adobe.com/x")) "XMP" else "APP1"
                m == 0xe2 -> if (b.has(data, "ICC_PROFILE\u0000")) "ICC" else "APP2"
                m == 0xed -> "IPTC"
                m == 0xee -> if (b.has(data, "Adobe")) "Adobe" else "APP14"
                m in 0xe0..0xef -> "APP"
                else -> "picture"
            }
            // A JFIF header with a small preview in it: the preview would show what the photo once was.
            val plainJfif = name == "JFIF" && end - data == 14
            out += Part(Kind.JPEG, name, from, data, end, name == "picture" || name == "ICC" || name == "Adobe" || plainJfif, b)
            i = end
            if (m == 0xda) {
                // The picture's own data, to the next marker that isn't one of its restarts.
                val start = i
                while (i + 1 < b.size && !(b.u8(i) == 0xff && b.u8(i + 1) != 0 && b.u8(i + 1) !in 0xd0..0xd7)) i++
                if (i + 1 >= b.size) return null
                out += Part(Kind.JPEG, "data", start, start, i, true, b)
            }
        }
    }

    private val PNG_STAYS = setOf("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "sBIT", "bKGD", "pHYs", "cICP", "mDCV", "cLLI", "acTL", "fcTL", "fdAT")

    private fun png(b: ByteArray): List<Part>? {
        val out = mutableListOf(Part(Kind.PNG, "head", 0, 8, 8, true, b))
        var i = 8
        while (i + 12 <= b.size) {
            val long = b.be32(i)
            if (long < 0 || long > b.size - i - 12) return null
            val name = b.text(i + 4, 4)
            val end = i + 12 + long
            out += Part(Kind.PNG, name, i, i + 8, end, name in PNG_STAYS, b)
            i = end
            if (name == "IEND") {
                if (i < b.size) out += Part(Kind.PNG, "after", i, i, b.size, false, b)
                return out
            }
        }
        return null
    }

    private val WEBP_STAYS = setOf("VP8 ", "VP8L", "VP8X", "ALPH", "ANIM", "ANMF", "ICCP")

    private fun webp(b: ByteArray): List<Part>? {
        val out = mutableListOf(Part(Kind.WEBP, "head", 0, 12, 12, true, b))
        val whole = b.le32(4) + 8
        if (whole < 12 || whole > b.size) return null
        var i = 12
        while (i + 8 <= whole) {
            val long = b.le32(i + 4)
            if (long < 0 || long > whole - i - 8) return null
            val end = minOf(i + 8 + long + (long and 1), b.size)
            val name = b.text(i, 4)
            out += Part(Kind.WEBP, name, i, i + 8, end, name in WEBP_STAYS, b)
            i = end
        }
        if (i < whole) return null
        if (whole < b.size && i < b.size) out += Part(Kind.WEBP, "after", i, i, b.size, false, b)
        return out
    }

    // ── what they say ──

    private fun notesOf(p: Part, b: ByteArray = p.bytes): PhotoNotes {
        p.tiff(b)?.let { return Tiff.of(b, it)?.notes ?: PhotoNotes(place = true, time = true, camera = true, name = true) }
        return when (p.name) {
            "XMP", "iTXt", "tEXt", "zTXt", "XMP ", "comment", "APP1" -> inWords(b.text(p.data, p.end - p.data))
            "IPTC" -> iptc(b, p)
            "tIME" -> PhotoNotes(time = true)
            else -> PhotoNotes()
        }
    }

    private fun inWords(t: String): PhotoNotes = PhotoNotes(
        place = Regex("GPSLatitude|GPSLongitude|GPSPosition|photoshop:(City|State|Country)|Iptc4xmpCore:Location|LocationCreated").containsMatchIn(t),
        time = Regex("DateTimeOriginal|xmp:CreateDate|photoshop:DateCreated|DateTimeDigitized|Creation Time").containsMatchIn(t),
        camera = Regex("tiff:(Make|Model)|SerialNumber|aux:Lens").containsMatchIn(t),
        name = Regex("dc:creator|OwnerName|tiff:Artist|xmpRights:Owner|^Author|^Copyright").containsMatchIn(t),
    )

    /** The records of IPTC that name a place (90, 92, 95, 101), a time (55, 60) or a person (80, 85, 116, 122). */
    private fun iptc(b: ByteArray, p: Part): PhotoNotes {
        var n = PhotoNotes()
        var i = p.data
        while (i + 5 <= p.end) {
            if (b.u8(i) != 0x1c || b.u8(i + 1) != 2) { i++; continue }
            val long = b.be16(i + 3)
            if (long > 0 && i + 5 + long <= p.end) n += when (b.u8(i + 2)) {
                90, 92, 95, 101 -> PhotoNotes(place = true)
                55, 60 -> PhotoNotes(time = true)
                80, 85, 116, 122 -> PhotoNotes(name = true)
                else -> PhotoNotes()
            }
            i += 5
        }
        return n
    }

    /** The first directories of Exif: enough to say what is in them. */
    private class Tiff(val orientation: Int?, val notes: PhotoNotes) {
        companion object {
            fun of(b: ByteArray, r: IntRange): Tiff? {
                val start = r.first
                val end = r.last + 1
                if (end - start < 8 || end > b.size) return null
                val little = when (b.text(start, 2)) { "II" -> true; "MM" -> false; else -> return null }
                fun u16(i: Int) = if (little) b.u8(i) or (b.u8(i + 1) shl 8) else b.be16(i)
                fun u32(i: Int): Long = if (little) u16(i).toLong() or (u16(i + 2).toLong() shl 16) else (u16(i).toLong() shl 16) or u16(i + 2).toLong()
                if (u16(start + 2) != 42) return null
                var orientation: Int? = null
                var n = PhotoNotes()
                /** Whether an entry holds anything but blanks and zeros: a camera without a fix writes a place of nothing. */
                fun says(e: Int): Boolean {
                    val size = when (u16(e + 2)) { 1, 2, 6, 7 -> 1; 3, 8 -> 2; 4, 9, 11 -> 4; 5, 10, 12 -> 8; else -> return true }
                    val long = u32(e + 4) * size
                    if (long <= 0) return false
                    val at = if (long <= 4) (e + 8).toLong() else start + u32(e + 8)
                    if (long > end - start || at < start || at + long > end) return true
                    return (at until at + long).any { b.u8(it.toInt()) !in listOf(0, 0x20, 0x3a) }
                }
                fun dir(offset: Long, gps: Boolean, depth: Int) {
                    val at = start + offset
                    if (depth > 3 || at < start || at + 2 > end) return
                    val count = u16(at.toInt())
                    for (k in 0 until count) {
                        val e = at.toInt() + 2 + k * 12
                        if (e + 12 > end) return
                        val tag = u16(e)
                        when {
                            gps -> if (tag in listOf(2, 4, 20, 22) && says(e)) n += PhotoNotes(place = true) else if (tag == 29 && says(e)) n += PhotoNotes(time = true)
                            tag == 0x0112 -> if (u16(e + 2) == 3) orientation = u16(e + 8)
                            tag == 0x8769 -> dir(u32(e + 8), gps = false, depth + 1)
                            tag == 0x8825 -> dir(u32(e + 8), gps = true, depth + 1)
                            tag in listOf(0x0132, 0x9003, 0x9004) -> if (says(e)) n += PhotoNotes(time = true)
                            tag in listOf(0x010f, 0x0110, 0xa431, 0xa433, 0xa434, 0xa435, 0xc62f) -> if (says(e)) n += PhotoNotes(camera = true)
                            tag in listOf(0x013b, 0x8298, 0xa430, 0x9c9d) -> if (says(e)) n += PhotoNotes(name = true)
                        }
                    }
                }
                dir(u32(start + 4), gps = false, 0)
                return Tiff(orientation, n)
            }
        }
    }

    // ── the photo without them ──

    /** Exif with one entry: which way up. */
    private fun onlyUp(up: Int): ByteArray = byteArrayOf(0x4d, 0x4d, 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, up.toByte(), 0, 0, 0, 0, 0, 0)

    private fun Part.raw(b: ByteArray) = b.copyOfRange(from, end)

    private fun jpegWithout(b: ByteArray, all: List<Part>, up: Int?): ByteArray? = joined(buildList {
        all.filter { it.stays }.forEachIndexed { n, p ->
            add(p.raw(b))
            // Before everything but the first marker, as cameras write it.
            if (n == 0 && up != null) onlyUp(up).let { t -> add(byteArrayOf(-1, 0xe1.toByte(), 0, (2 + 6 + t.size).toByte()) + "Exif\u0000\u0000".encodeToByteArray() + t) }
        }
    })

    private fun pngWithout(b: ByteArray, all: List<Part>, up: Int?): ByteArray? = joined(buildList {
        all.filter { it.stays }.forEach { p ->
            add(p.raw(b))
            if (p.name == "IHDR" && up != null) onlyUp(up).let { t ->
                val body = "eXIf".encodeToByteArray() + t
                add(be32(t.size) + body + be32(crc32(body)))
            }
        }
    })

    private fun webpWithout(b: ByteArray, all: List<Part>, up: Int?): ByteArray? {
        val kept = all.filter { it.stays && it.name != "head" }
        val body = kept.map { p ->
            val raw = p.raw(b)
            // The first of its parts says which others there are: Exif only where one is put back, and no XMP.
            if (p.name == "VP8X" && raw.size > 8) raw[8] = ((raw[8].toInt() and 0x0c.inv()) or (if (up != null) 0x08 else 0)).toByte()
            raw
        }.toMutableList()
        // A plain one has no place to say which way up: it would lie on its side.
        if (up != null) { if (kept.none { it.name == "VP8X" }) return null else onlyUp(up).let { t -> body += "EXIF".encodeToByteArray() + le32(t.size) + t } }
        val all4 = joined(body)
        return "RIFF".encodeToByteArray() + le32(all4.size + 4) + "WEBP".encodeToByteArray() + all4
    }

    private fun joined(parts: List<ByteArray>): ByteArray {
        val out = ByteArray(parts.sumOf { it.size })
        var i = 0
        for (p in parts) { p.copyInto(out, i); i += p.size }
        return out
    }

    private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xff
    private fun ByteArray.be16(i: Int) = (u8(i) shl 8) or u8(i + 1)
    private fun ByteArray.be32(i: Int) = (be16(i) shl 16) or be16(i + 2)
    private fun ByteArray.le32(i: Int) = u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16) or (u8(i + 3) shl 24)
    private fun ByteArray.has(i: Int, t: String) = i + t.length <= size && t.indices.all { u8(i + it) == t[it].code }
    /** Each byte as a letter of its own: names and words in it can be looked for, whatever they are written in. */
    private fun ByteArray.text(i: Int, long: Int) = buildString { for (k in i until minOf(i + long, size)) append(u8(k).toChar()) }
    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun le32(v: Int) = be32(v).reversedArray()

    private fun crc32(b: ByteArray): Int {
        var c = -1
        for (x in b) { c = c xor (x.toInt() and 0xff); repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 } }
        return c.inv()
    }
}
