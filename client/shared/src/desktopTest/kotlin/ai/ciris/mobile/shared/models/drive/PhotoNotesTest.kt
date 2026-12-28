package ai.ciris.mobile.shared.models.drive

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** **What a photo says of itself is found, and taken out without touching the picture** (CSD-091 §2.6, CIRISClient#486). */
class PhotoNotesTest {
    private val image = BufferedImage(40, 24, BufferedImage.TYPE_INT_RGB).apply { for (x in 0 until 40) for (y in 0 until 24) setRGB(x, y, (x * 6 shl 16) or (y * 10 shl 8) or 90) }
    private fun written(type: String) = ByteArrayOutputStream().also { ImageIO.write(image, type, it) }.toByteArray()
    private val jpeg = written("jpg")
    private val png = written("png")

    private fun pixels(b: ByteArray): List<Int> = ImageIO.read(ByteArrayInputStream(b)).let { i -> (0 until i.height).flatMap { y -> (0 until i.width).map { x -> i.getRGB(x, y) } } }

    /** Exif as a camera writes it: [up], a maker, a time, an owner and a place; [little] for either order of bytes. */
    private fun exif(up: Int? = 6, maker: String? = "Ada Cam", time: String? = "2026:12:25 10:00:00", owner: String? = null, place: Boolean = false, little: Boolean = true): ByteArray {
        class E(val tag: Int, val type: Int, val count: Int, val value: ByteArray)
        val order = if (little) java.nio.ByteOrder.LITTLE_ENDIAN else java.nio.ByteOrder.BIG_ENDIAN
        fun b(n: Int) = ByteBuffer.allocate(n).order(order)
        fun words(tag: Int, s: String) = E(tag, 2, s.length + 1, s.toByteArray() + 0)
        val out = ByteArrayOutputStream()
        val main = mutableListOf<E>()
        maker?.let { main += words(0x010f, it) }
        up?.let { main += E(0x0112, 3, 1, b(4).putShort(it.toShort()).array()) }
        val sub = listOfNotNull(time?.let { words(0x9003, it) }, owner?.let { words(0xa430, it) })
        val gps = if (place) listOf(E(2, 5, 3, b(24).putInt(48).putInt(1).putInt(51).putInt(1).putInt(29).putInt(1).array())) else listOf(E(2, 5, 3, ByteArray(24)))
        fun size(d: List<E>, more: Int = 0) = 2 + (d.size + more) * 12 + 4 + d.sumOf { if (it.value.size > 4) it.value.size else 0 }
        val subAt = 8 + size(main, 2); val gpsAt = subAt + size(sub)
        fun dir(d: List<E>, at: Int, links: List<Pair<Int, Int>> = emptyList()) {
            val n = d.size + links.size
            var free = at + 2 + n * 12 + 4
            val head = b(2 + n * 12 + 4).putShort(n.toShort()); val tail = ByteArrayOutputStream()
            for (e in d) {
                head.putShort(e.tag.toShort()).putShort(e.type.toShort()).putInt(e.count)
                if (e.value.size > 4) { head.putInt(free); tail.write(e.value); free += e.value.size } else head.put(e.value.copyOf(4))
            }
            for ((t, v) in links) head.putShort(t.toShort()).putShort(4).putInt(1).putInt(v)
            out.write(head.putInt(0).array()); out.write(tail.toByteArray())
        }
        out.write((if (little) "II" else "MM").toByteArray()); out.write(b(6).putShort(42).putInt(8).array())
        dir(main, 8, listOf(0x8769 to subAt, 0x8825 to gpsAt)); dir(sub, subAt); dir(gps, gpsAt)
        return out.toByteArray()
    }

    private fun segment(marker: Int, body: ByteArray) = byteArrayOf(-1, marker.toByte(), ((body.size + 2) shr 8).toByte(), (body.size + 2).toByte()) + body
    private fun jpegWith(vararg parts: ByteArray, after: ByteArray = ByteArray(0)) = jpeg.copyOf(2) + parts.fold(ByteArray(0)) { a, b -> a + b } + jpeg.copyOfRange(2, jpeg.size) + after
    private fun exifPart(e: ByteArray) = segment(0xe1, "Exif\u0000\u0000".toByteArray() + e)
    private fun chunk(name: String, body: ByteArray): ByteArray {
        val all = name.toByteArray() + body
        return ByteBuffer.allocate(4).putInt(body.size).array() + all + ByteBuffer.allocate(4).putInt(CRC32().apply { update(all) }.value.toInt()).array()
    }
    private fun pngWith(vararg parts: ByteArray) = png.copyOf(33) + parts.fold(ByteArray(0)) { a, b -> a + b } + png.copyOfRange(33, png.size)

    @Test
    fun eachKindOfNoteIsFound() {
        assertEquals(PhotoNotes(), PhotoData.notes(jpeg))
        assertEquals(PhotoNotes(), PhotoData.notes(png))
        for (little in listOf(true, false)) {
            assertEquals(PhotoNotes(time = true, camera = true), PhotoData.notes(jpegWith(exifPart(exif(little = little)))), "$little")
            assertEquals(PhotoNotes(place = true, name = true), PhotoData.notes(jpegWith(exifPart(exif(maker = null, time = null, owner = "Ada L.", place = true, little = little)))), "$little")
            assertEquals(PhotoNotes(), PhotoData.notes(jpegWith(exifPart(exif(maker = null, time = null, little = little)))), "which way up is no note, and a place of zeros is none")
        }
        val xmp = """<x:xmpmeta><rdf:Description exif:GPSLatitude="48,51N" xmp:CreateDate="2026" tiff:Model="X"><dc:creator>A</dc:creator></x:xmpmeta>"""
        assertEquals(PhotoNotes(true, true, true, true), PhotoData.notes(jpegWith(segment(0xe1, "http://ns.adobe.com/xap/1.0/\u0000$xmp".toByteArray()))))
        val iptc = "Photoshop 3.0\u0000".toByteArray() + byteArrayOf(0x1c, 2, 90, 0, 5) + "Paris".toByteArray() + byteArrayOf(0x1c, 2, 80, 0, 3) + "Ada".toByteArray()
        assertEquals(PhotoNotes(place = true, name = true), PhotoData.notes(jpegWith(segment(0xed, iptc))))
        assertEquals(PhotoNotes(true, true, true), PhotoData.notes(pngWith(chunk("eXIf", exif(place = true)))))
        assertEquals(PhotoNotes(time = true), PhotoData.notes(pngWith(chunk("tIME", ByteArray(7) { 1 }))))
    }

    @Test
    fun withoutThemThePictureIsTheSameAndNothingOfThemIsLeft() {
        val told = "Ada Cam"
        val profile = segment(0xe2, "ICC_PROFILE\u0000".toByteArray() + byteArrayOf(1, 1) + java.awt.color.ICC_Profile.getInstance(java.awt.color.ColorSpace.CS_sRGB).data)
        val full = jpegWith(
            exifPart(exif(owner = "Ada L.", place = true)), segment(0xe1, "http://ns.adobe.com/xap/1.0/\u0000<a exif:GPSLatitude='1'/>".toByteArray()),
            profile, segment(0xe2, "MPF\u0000$told".toByteArray()), segment(0xed, "Photoshop 3.0\u0000$told".toByteArray()), segment(0xfe, told.toByteArray()), segment(0xe5, told.toByteArray()),
            after = jpegWith(exifPart(exif(place = true))),
        )
        val pngFull = pngWith(chunk("eXIf", exif(place = true)), chunk("tEXt", "Author\u0000$told".toByteArray()), chunk("tIME", ByteArray(7) { 1 }), chunk("zzZz", told.toByteArray())) + told.toByteArray()
        for ((what, from) in listOf("jpeg" to full, "png" to pngFull)) {
            val made = assertNotNull(PhotoData.without(from), what)
            assertEquals(PhotoNotes(), PhotoData.notes(made), what)
            val text = String(made, Charsets.ISO_8859_1)
            for (w in listOf(told, "Ada L.", "2026:12:25", "GPSLatitude", "Photoshop", "MPF")) assertTrue(w !in text, "$what still says $w")
            assertEquals(pixels(from), pixels(made), what)
            assertTrue(byteArrayOf(0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6).let { up -> made.toList().windowed(up.size).any { it == up.toList() } }, "$what: which way up is kept")
        }
        val text = String(PhotoData.without(full)!!, Charsets.ISO_8859_1)
        assertTrue("ICC_PROFILE" in text, "its colours are kept")
    }

    /** One that says nothing comes out as it went in. */
    @Test
    fun aPhotoWithNothingToSayIsNotChanged() {
        assertContentEquals(png, PhotoData.without(png))
        assertContentEquals(jpeg, PhotoData.without(jpeg))
        assertContentEquals(jpeg, PhotoData.without(jpegWith(exifPart(exif(up = 1)))), "the usual way up needs no note")
    }

    private fun riff(vararg parts: Pair<String, ByteArray>): ByteArray {
        fun le(n: Int) = ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(n).array()
        val body = parts.fold("WEBP".toByteArray()) { a, (n, b) -> a + n.toByteArray() + le(b.size) + b + ByteArray(b.size and 1) }
        return "RIFF".toByteArray() + le(body.size) + body
    }

    @Test
    fun aWebpLosesItsNotesAndSaysThatItHasNone() {
        fun head(flags: Int) = byteArrayOf(flags.toByte(), 0, 0, 0, 9, 0, 0, 9, 0, 0)
        val data = ByteArray(7) { 5 }
        val full = riff("VP8X" to head(0x2c), "ICCP" to ByteArray(4), "VP8L" to data, "EXIF" to exif(place = true), "XMP " to "exif:GPSLatitude".toByteArray())
        assertEquals(PhotoNotes(true, true, true), PhotoData.notes(full))
        val made = assertNotNull(PhotoData.without(full))
        assertEquals(PhotoNotes(), PhotoData.notes(made))
        assertEquals(0x28, made[20].toInt(), "its colours, and which way up")
        assertContentEquals(riff("VP8X" to head(0x20), "ICCP" to ByteArray(4), "VP8L" to data), PhotoData.without(riff("VP8X" to head(0x2c), "ICCP" to ByteArray(4), "VP8L" to data, "EXIF" to exif(up = null))))
    }

    /** Where it can't be certain it promises nothing: another kind of file, one that is cut, or Exif it can't read. */
    @Test
    fun whatItCannotReadItDoesNotPromise() {
        for (b in listOf(ByteArray(0), "GIF89a".toByteArray(), "\u0000\u0000\u0000\u0018ftypheic".toByteArray(), jpeg.copyOf(jpeg.size - 2), jpeg.copyOf(30), png.copyOf(png.size - 8), riff("VP8L" to ByteArray(3)).copyOf(18))) {
            assertNull(PhotoData.notes(b)); assertNull(PhotoData.without(b))
        }
        assertEquals(PhotoNotes(true, true, true, true), PhotoData.notes(jpegWith(exifPart("no tiff".toByteArray()))), "unread, it is told as if it said everything")
        // No bytes, cut or turned about anywhere, make it fail, or hand out something that still says a thing.
        val full = jpegWith(exifPart(exif(owner = "Ada L.", place = true)))
        val r = kotlin.random.Random(7)
        repeat(3000) {
            val b = full.copyOf(if (it % 3 == 0) r.nextInt(full.size) else full.size)
            repeat(3) { if (b.isNotEmpty()) b[r.nextInt(minOf(b.size, 400))] = r.nextInt().toByte() }
            PhotoData.notes(b)
            PhotoData.without(b)?.let { m -> assertEquals(false, PhotoData.notes(m)?.any) }
        }
    }
}
