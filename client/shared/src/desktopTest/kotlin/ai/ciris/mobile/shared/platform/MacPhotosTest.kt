package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.drive.A_PHOTO_THAT_SAYS_ALL
import ai.ciris.mobile.shared.models.drive.PhotoData
import ai.ciris.mobile.shared.models.drive.PhotoNotes
import ai.ciris.mobile.shared.models.drive.RenderTier
import ai.ciris.mobile.shared.viewmodels.readyPhoto
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A Mac takes the HEIC of an iPhone, with what it says; a computer that can't read one doesn't offer it. */
class MacPhotosTest {
    private fun heic(): ByteArray {
        val dir = File.createTempFile("ciris-heic", "").also { it.delete(); it.mkdirs() }
        try {
            File(dir, "a.jpg").writeBytes(A_PHOTO_THAT_SAYS_ALL)
            val p = ProcessBuilder("/usr/bin/sips", "-s", "format", "heic", "$dir/a.jpg", "--out", "$dir/a.heic").redirectErrorStream(true).start()
            val said = p.inputStream.readBytes().decodeToString()
            assertEquals(0, p.waitFor(), said)
            return File(dir, "a.heic").readBytes()
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aHeicIsOfferedOnlyWhereTheSystemReadsIt() {
        assertTrue(photoKinds(heic = true).containsAll(listOf("heic", "heif", "jpg", "png", "webp")))
        assertFalse(photoKinds(heic = false).any { it.startsWith("hei") })
        assertEquals(SystemFileDialog.os() == SystemFileDialog.Os.MAC, MacPhotos.here)
        if (!MacPhotos.here) assertNull(MacPhotos.jpeg(A_PHOTO_THAT_SAYS_ALL, 1_000_000, 90))
    }

    /** From the file to what stands over the field: read, upright, and with its place, time and camera to be told. */
    @Test
    fun aHeicBecomesAJpegWithAllItSays() = runBlocking<Unit> {
        if (!MacPhotos.here) return@runBlocking
        val photo = heic()
        assertEquals("image/heic", RenderTier.typeToDeclare(photo))
        val ready = assertNotNull(readyPhoto(photo, ::ownPhotoAsJpeg), "this Mac can't read it")
        assertEquals("image/jpeg" to null, ready.type to ready.smallerTo)
        assertEquals(PhotoNotes(place = true, time = true, camera = true), PhotoData.notes(ready.bytes))
        val small = assertNotNull(ownPhotoSmall(ready.bytes, 360))
        assertTrue(small.height > small.width, "it stands upright: ${small.width} by ${small.height}")
        assertNull(MacPhotos.jpeg("not a photo".toByteArray(), 1_000_000, 90))
    }

    /** ImageIO drops what a photo says, without a word, when it makes it smaller in the same step. */
    @Test
    fun whatItSaysGoesAlongAlsoWhenItIsMadeSmaller() = runBlocking<Unit> {
        if (!MacPhotos.here) return@runBlocking
        val made = assertNotNull(ownPhotoAsJpeg(heic(), 5_000, 90))
        val (w, h) = assertNotNull(PhotoData.sides(made))
        assertTrue(w * h in 3_000..5_000, "$w by $h")
        assertEquals(PhotoNotes(place = true, time = true, camera = true), PhotoData.notes(made))
    }
}
