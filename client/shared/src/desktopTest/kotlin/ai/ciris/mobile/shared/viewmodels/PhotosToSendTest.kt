package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.drive.PhotoData
import ai.ciris.mobile.shared.models.drive.PhotoNotes
import ai.ciris.mobile.shared.platform.PickedPhoto
import ai.ciris.mobile.shared.platform.ownPhotoAsJpeg
import ai.ciris.mobile.shared.platform.ownPhotoSmall
import ai.ciris.mobile.shared.viewmodels.ChosenPhoto.State
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** **Photos go as the person says, with what they say of themselves or without, one after another, and none is lost or sent twice** (CSD-091 §2.6). */
class PhotosToSendTest {
    private fun jpeg(w: Int = 40, h: Int = 24): ByteArray = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(w, h, BufferedImage.TYPE_INT_RGB), "jpg", it) }.toByteArray()

    /** The same with Exif that says a time, and that it lies on its side. */
    private fun told(b: ByteArray = jpeg()): ByteArray {
        val time = "2026:12:25 10:00:00\u0000".toByteArray()
        fun e(tag: Int, type: Int, count: Int, value: Int) = byteArrayOf((tag shr 8).toByte(), tag.toByte(), 0, type.toByte(), 0, 0, 0, count.toByte(), (value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
        val tiff = byteArrayOf(0x4d, 0x4d, 0, 42, 0, 0, 0, 8, 0, 2) + e(0x0112, 3, 1, 6 shl 16) + e(0x0132, 2, 20, 38) + ByteArray(4) + time
        val body = "Exif\u0000\u0000".toByteArray() + tiff
        return b.copyOf(2) + byteArrayOf(-1, 0xe1.toByte(), 0, (body.size + 2).toByte()) + body + b.copyOfRange(2, b.size)
    }

    private class Sent(val name: String, val type: String, val bytes: ByteArray)
    private val out = mutableListOf<Sent>()
    private var answer: suspend (Int) -> Unit = {}
    private var reads = 0
    private fun toSend(scope: CoroutineScope, asJpeg: suspend (ByteArray, Long, Int) -> ByteArray? = ::ownPhotoAsJpeg) =
        PhotosToSend(scope, write = { n, t, b -> answer(out.size); out += Sent(n, t, b) }, sent = { reads++ }, asJpeg = asJpeg)

    private suspend fun PhotosToSend.chosen(vararg p: PickedPhoto, unread: Int = 0): PhotosToSend = apply { choose(p.toList(), unread); while (reading.value > 0) kotlinx.coroutines.delay(2) }
    private suspend fun until(what: () -> Boolean) { repeat(1000) { if (what()) return; kotlinx.coroutines.delay(2) }; throw AssertionError("never happened") }

    @Test
    fun withoutItNothingOfItGoesAndNotTheDayInItsNameEither() = runBlocking<Unit> {
        val p = toSend(this).chosen(PickedPhoto("PXL_20261225_100000.jpg", told()), PickedPhoto("b.png", ByteArrayOutputStream().also { ImageIO.write(BufferedImage(3, 3, 1), "png", it) }.toByteArray()))
        assertEquals(listOf(PhotoNotes(time = true), PhotoNotes()), p.photos.value.map { it.notes })
        p.send(bare = true); until { p.photos.value.isEmpty() }
        assertEquals(listOf("photo.jpg" to "image/jpeg", "photo.png" to "image/png"), out.map { it.name to it.type })
        assertEquals(PhotoNotes(), PhotoData.notes(out[0].bytes))
        assertEquals(6, PhotoData.up(out[0].bytes), "it still stands upright")
        assertEquals(2, reads, "the room is read after each")
    }

    @Test
    fun withItItGoesAsItIs() = runBlocking<Unit> {
        val b = told()
        val p = toSend(this).chosen(PickedPhoto("a.JPG", b))
        p.send(bare = false); until { p.photos.value.isEmpty() }
        assertEquals("a.JPG", out.single().name)
        assertContentEquals(b, out.single().bytes)
    }

    /** One that isn't taken stays with its reason, the others go on, and one of which nobody knows is never sent again by itself. */
    @Test
    fun whatIsNotTakenStaysAndTheOthersGoOn() = runBlocking<Unit> {
        var n = 0
        answer = { when (n++) { 0 -> throw NodeRefusal("drive.too_large", null, 413); 1 -> throw java.io.IOException("gone"); 2 -> throw NodeRefusal(null, null, 502); else -> Unit } }
        val p = toSend(this).chosen(*Array(4) { PickedPhoto("$it.jpg", jpeg()) })
        p.send(bare = false); until { p.photos.value.size == 3 && p.photos.value.none { it.state == State.Sending || it.state == State.Chosen } }
        assertEquals(listOf(State.NotSent("drive.too_large"), State.NotKnown, State.NotKnown), p.photos.value.map { it.state })
        assertEquals("3.jpg", out.single().name)
        p.send(bare = false); kotlinx.coroutines.delay(30)
        assertEquals(4, n, "a second press sends none of them")
        val again = p.photos.value[1].key
        p.backToChosen(again); p.send(bare = false); until { p.photos.value.size == 2 }
        assertEquals(listOf("3.jpg", "1.jpg"), out.map { it.name })
    }

    /** While they go a second press sends nothing twice, and the one that is going can't be taken away. */
    @Test
    fun aSecondPressSendsNothingTwice() = runBlocking<Unit> {
        val gate = CompletableDeferred<Unit>()
        answer = { gate.await() }
        val p = toSend(this).chosen(PickedPhoto("a.jpg", jpeg()), PickedPhoto("b.jpg", jpeg()))
        p.send(bare = false); until { p.photos.value.any { it.state == State.Sending } }
        p.send(bare = false); p.remove(p.photos.value[0].key)
        assertEquals(2, p.photos.value.size)
        p.remove(p.photos.value[1].key)
        gate.complete(Unit); until { p.photos.value.isEmpty() }
        assertEquals(listOf("a.jpg"), out.map { it.name }, "the one that was taken out before its turn didn't go")
    }

    /** One of more pixels than a node takes is made smaller, says so, and still says what it said. */
    @Test
    fun aHugeOneIsMadeSmallerWithWhatItSays() = runBlocking<Unit> {
        val huge = told(jpeg(8000, 5000))
        val p = toSend(this).chosen(PickedPhoto("huge.jpg", huge)).photos.value.single()
        val pixels = assertNotNull(PhotoData.pixels(p.bytes))
        assertTrue(pixels in 23_000_000..SMALLER_PIXELS && p.bytes.size <= SMALLER_BYTES, "$pixels, ${p.bytes.size}")
        assertEquals(24, p.smallerTo)
        assertEquals(PhotoNotes(time = true), p.notes)
        assertEquals(6, PhotoData.up(p.bytes))
    }

    /** A panorama of few pixels, one side too long for the node: smaller by that side. */
    @Test
    fun aLongPanoramaIsMadeSmallerByItsSide() = runBlocking<Unit> {
        val p = toSend(this).chosen(PickedPhoto("wide.jpg", jpeg(20_000, 200))).photos.value.single()
        val (w, h) = assertNotNull(PhotoData.sides(p.bytes))
        assertTrue(w in 15_000..NODE_SIDE && h in 100..200, "$w x $h")
        assertNotNull(p.smallerTo)
    }

    /** A HEIC becomes a JPEG and is called one; where the system can't read it, that is said and nothing is chosen. */
    @Test
    fun aHeicBecomesAJpeg() = runBlocking<Unit> {
        val heic = "\u0000\u0000\u0000\u0018ftypheic".toByteArray() + ByteArray(40)
        val made = told()
        val p = toSend(this, asJpeg = { b, _, _ -> if (b.contentEquals(heic)) made else null }).chosen(PickedPhoto("IMG_1.HEIC", heic), PickedPhoto("x.jpg", "words".toByteArray()), unread = 1)
        val one = p.photos.value.single()
        assertEquals(Triple("IMG_1.jpg", "image/jpeg", null), Triple(one.name, one.type, one.smallerTo))
        assertEquals(PhotoNotes(time = true), one.notes)
        assertEquals(2, p.unread.value, "one the picker couldn't read, and one that is no photo")
    }

    @Test
    fun noMoreThanTenAreTaken() = runBlocking<Unit> {
        val p = toSend(this).chosen(*Array(12) { PickedPhoto("$it.jpg", jpeg()) })
        assertEquals(PHOTOS_AT_ONCE, p.photos.value.size)
        assertEquals((0 until 10).map { "$it.jpg" }, p.photos.value.map { it.name }, "in the order they were picked")
    }

    /** The small picture before sending stands upright. */
    @Test
    fun theSmallOneStandsUpright() = runBlocking<Unit> {
        val small = assertNotNull(ownPhotoSmall(told(jpeg(400, 200)), 100))
        assertTrue(small.height > small.width, "${small.width} x ${small.height}")
        assertNull(ownPhotoSmall("no photo".toByteArray(), 100))
    }

    /** A JPEG that says it is so large, without the pixels. */
    private fun saying(w: Int, h: Int): ByteArray = jpeg().also { b ->
        val sof = (2 until b.size - 9).first { b[it] == 0xff.toByte() && b[it + 1] == 0xc0.toByte() }
        b[sof + 5] = (h shr 8).toByte(); b[sof + 6] = h.toByte(); b[sof + 7] = (w shr 8).toByte(); b[sof + 8] = w.toByte()
    }
    private fun heic(w: Int, h: Int): ByteArray {
        fun be(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
        fun ispe(w: Int, h: Int) = be(20) + "ispe".toByteArray() + be(0) + be(w) + be(h)
        return be(24) + "ftypheic".toByteArray() + ByteArray(12) + ispe(512, 512) + ispe(w, h) + ByteArray(40)
    }

    /** An iPhone's ordinary photo of 24 megapixels keeps its size; one of 48 is made smaller, and that is said. */
    @Test
    fun aHeicKeepsItsSizeWhereTheNodeTakesItAndIsToldWhereNot() = runBlocking<Unit> {
        val asked = mutableListOf<Long>()
        val p = toSend(this, asJpeg = { b, most, _ -> asked += most; if (b.contentEquals(heic(5712, 4284))) saying(5712, 4284) else saying(5656, 4242) })
            .chosen(PickedPhoto("a.HEIC", heic(5712, 4284)), PickedPhoto("b.HEIC", heic(8064, 6048)))
        assertEquals(listOf(NODE_PIXELS, SMALLER_PIXELS), asked)
        assertEquals(listOf(null, 24), p.photos.value.map { it.smallerTo })
    }

    /** A photo that needs a library the app doesn't have, or memory there isn't, is one that couldn't be read. The others are chosen. */
    @Test
    fun aMissingLibraryCostsOnePhoto() = runBlocking<Unit> {
        val heic = byteArrayOf(0, 0, 0, 24) + "ftypheic".toByteArray() + ByteArray(40)
        val p = toSend(this, asJpeg = { _, _, _ -> throw NoClassDefFoundError("x") }).chosen(PickedPhoto("a.heic", heic), PickedPhoto("b.jpg", told()))
        assertEquals(1, p.unread.value); assertEquals(listOf("b.jpg"), p.photos.value.map { it.name })
    }
}
