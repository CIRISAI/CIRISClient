package ai.ciris.mobile.shared.models.drive

import ai.ciris.mobile.shared.models.drive.ImageTrailer.After
import ai.ciris.mobile.shared.models.drive.RenderTier.Decision
import ai.ciris.mobile.shared.models.drive.RenderTier.Save
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import ai.ciris.mobile.shared.models.drive.ReceivedImageFixtures as F

/**
 * What a received picture shows and what "Save a copy" writes, by what follows
 * its end marker (CSD-007 §2, "Data after a picture's end marker";
 * CIRISClient#474). Every fixture is real image bytes built in
 * [ReceivedImageFixtures].
 *
 * The rule: the data after the end marker never decides the tier. A camera's
 * own trailer is saved with the picture; anything else is not; and a file
 * whose leading bytes are not what it claims stays refused.
 */
class ReceivedImageSaveTest {

    private val jpeg = F.jpeg(F.exifWithAThumbnailEnd)
    private val awaitingJpeg = Decision.AwaitingNodeRendition("image/jpeg")
    private val awaitingPng = Decision.AwaitingNodeRendition("image/png")

    private fun inspect(declared: String, bytes: ByteArray, name: String = "picture") = RenderTier.inspect(declared, name, bytes)

    // ── The cases the rule names ────────────────────────────────────────────

    @Test
    fun aJpegWithNothingAfterItIsSavedAsReceived() {
        val seen = inspect("image/jpeg", jpeg)
        assertEquals(awaitingJpeg, seen.decision)
        assertEquals(Save.AsReceived, seen.save)
        assertContentEquals(jpeg, RenderTier.bytesToSave(seen.save, jpeg))
        assertEquals(ImageTrailer.Extent(jpeg.size, After.None), ImageTrailer.of("image/jpeg", jpeg))
    }

    @Test
    fun aJpegWithASamsungTrailerIsSavedAsReceived() {
        val photo = jpeg + F.samsungTrailer()
        val seen = inspect("image/jpeg", photo)
        assertEquals(awaitingJpeg, seen.decision)
        assertEquals(Save.AsReceived, seen.save)
        assertContentEquals(photo, RenderTier.bytesToSave(seen.save, photo), "the camera's own data goes with the photo")
        assertEquals(ImageTrailer.Extent(jpeg.size, After.Camera(pictures = 1, samsung = true)), ImageTrailer.of("image/jpeg", photo))
    }

    @Test
    fun aJpegWithAZipAfterItShowsAndIsSavedAsThePictureAlone() {
        val file = jpeg + F.zip
        val seen = inspect("image/jpeg", file)
        assertEquals(awaitingJpeg, seen.decision, "the archive is after the end marker: it is no part of the picture")
        assertEquals(Save.PictureOnly(jpeg.size), seen.save)
        assertContentEquals(jpeg, RenderTier.bytesToSave(seen.save, file), "the archive is never written to disk")
    }

    @Test
    fun aJpegWithAScriptAfterItShowsAndIsSavedAsThePictureAlone() {
        val file = jpeg + F.html
        val seen = inspect("image/jpeg", file)
        assertEquals(awaitingJpeg, seen.decision)
        assertEquals(Save.PictureOnly(jpeg.size), seen.save)
        assertContentEquals(jpeg, RenderTier.bytesToSave(seen.save, file))
    }

    @Test
    fun aJpegWithLooseBytesAfterItShowsAndIsSavedAsThePictureAlone() {
        val file = jpeg + F.noise
        val seen = inspect("image/jpeg", file)
        assertEquals(awaitingJpeg, seen.decision)
        assertEquals(Save.PictureOnly(jpeg.size), seen.save)
        assertContentEquals(jpeg, RenderTier.bytesToSave(seen.save, file))
    }

    @Test
    fun aPngWithNothingAfterIendIsSavedAsReceived() {
        val seen = inspect("image/png", F.png)
        assertEquals(awaitingPng, seen.decision)
        assertEquals(Save.AsReceived, seen.save)
    }

    @Test
    fun aPngWithDataAfterIendShowsAndIsSavedAsThePictureAlone() {
        for (tail in listOf(F.noise, F.zip, F.html, F.samsungTrailer())) {
            val file = F.png + tail
            val seen = inspect("image/png", file)
            assertEquals(awaitingPng, seen.decision)
            assertEquals(Save.PictureOnly(F.png.size), seen.save, "no camera writes a trailer after a PNG")
            assertContentEquals(F.png, RenderTier.bytesToSave(seen.save, file))
        }
    }

    // ── A camera trailer is its structure, not its magic string ─────────────

    @Test
    fun theLettersSeftAloneAreNotACameraTrailer() {
        val file = jpeg + F.noise + F.le32(24) + F.ascii("SEFT")
        assertEquals(Save.PictureOnly(jpeg.size), inspect("image/jpeg", file).save)
    }

    @Test
    fun aSamsungTrailerWithBytesItDoesNotAccountForIsNotACameraTrailer() {
        // Loose bytes between the picture and the first block: the directory does not list them.
        val file = jpeg + F.noise + F.samsungTrailer()
        assertEquals(Save.PictureOnly(jpeg.size), inspect("image/jpeg", file).save)
    }

    @Test
    fun aSamsungTrailerWhoseDirectoryDoesNotMatchItsBlocksIsNotACameraTrailer() {
        val trailer = F.samsungTrailer()
        // The first block's own type bytes no longer equal its directory entry's.
        val wrongHead = trailer.copyOf().also { it[2] = 0x7F }
        assertEquals(Save.PictureOnly(jpeg.size), inspect("image/jpeg", jpeg + wrongHead).save)
        // The directory's stated length is one byte off.
        val wrongLength = trailer.copyOf().also { it[it.size - 8] = (it[it.size - 8] + 1).toByte() }
        assertEquals(Save.PictureOnly(jpeg.size), inspect("image/jpeg", jpeg + wrongLength).save)
        // A block whose name is not a name.
        val badName = F.samsungTrailer(listOf(F.SefBlock(0x0A01, "<script>", F.ascii("x"))))
        assertEquals(Save.PictureOnly(jpeg.size), inspect("image/jpeg", jpeg + badName).save)
        // A directory that lists no block at all.
        val empty = F.ascii("SEFH") + F.le32(106) + F.le32(0) + F.le32(12) + F.ascii("SEFT")
        assertEquals(Save.PictureOnly(jpeg.size), inspect("image/jpeg", jpeg + empty).save)
    }

    @Test
    fun anArchiveInsideASamsungBlockIsNotSavedWithThePicture() {
        // The layout is whole, but the file would also open as an archive: never a camera's trailer.
        val trailer = F.samsungTrailer(listOf(F.SefBlock(0x0A30, "MotionPhoto_Data", F.zip)))
        val file = jpeg + trailer
        val seen = inspect("image/jpeg", file)
        assertEquals(awaitingJpeg, seen.decision)
        assertEquals(Save.PictureOnly(jpeg.size), seen.save)
    }

    @Test
    fun aSecondPictureTheIndexListsGoesWithTheFirst() {
        val photo = F.jpegWithASecondPicture()
        assertEquals(Save.AsReceived, inspect("image/jpeg", photo).save)
        assertEquals(After.Camera(pictures = 2, samsung = false), ImageTrailer.of("image/jpeg", photo)?.after)
        val both = photo + F.samsungTrailer()
        assertEquals(Save.AsReceived, inspect("image/jpeg", both).save)
        assertEquals(After.Camera(pictures = 2, samsung = true), ImageTrailer.of("image/jpeg", both)?.after)
    }

    @Test
    fun aSecondPictureTheIndexDoesNotDescribeIsNotSavedWithTheFirst() {
        // A second JPEG after the first, which the first does not list.
        assertIs<Save.PictureOnly>(inspect("image/jpeg", jpeg + F.jpeg()).save)
        // Listed, but one byte longer than the index says.
        assertIs<Save.PictureOnly>(inspect("image/jpeg", F.jpegWithASecondPicture(declaredSize = F.jpeg().size - 1)).save)
        // Listed and whole, then loose bytes the index does not cover.
        assertIs<Save.PictureOnly>(inspect("image/jpeg", F.jpegWithASecondPicture() + F.noise).save)
        // Listed, but not a picture.
        assertIs<Save.PictureOnly>(inspect("image/jpeg", F.jpegWithASecondPicture(second = F.noise)).save)
    }

    // ── What stays refused ──────────────────────────────────────────────────

    @Test
    fun aFileWhoseLeadingBytesAreNotWhatItClaimsStaysRefused() {
        for (bytes in listOf(jpeg, jpeg + F.samsungTrailer(), jpeg + F.zip)) {
            val seen = inspect("image/png", bytes)
            assertEquals(Decision.Mismatch("image/png", "image/jpeg"), seen.decision)
            assertEquals(Save.Disguised, seen.save)
            assertNull(RenderTier.bytesToSave(seen.save, bytes))
        }
        val page = inspect("image/jpeg", F.html)
        assertEquals(Decision.Mismatch("image/jpeg", "text/html"), page.decision)
        assertEquals(Save.Disguised, page.save)
    }

    @Test
    fun anArchiveDirectoryInsideThePictureItselfIsStillAPolyglot() {
        // The directory sits in a segment of the picture, so there is nothing to cut away.
        val file = F.jpeg(F.segment(0xFE, F.zip))
        val seen = inspect("image/jpeg", file)
        assertEquals(Decision.Polyglot("image/jpeg"), seen.decision)
        assertEquals(Save.Disguised, seen.save)
    }

    @Test
    fun anArchiveBehindAFileWhoseEndIsNotKnownIsStillAPolyglot() {
        val gif = F.ascii("GIF89a") + ByteArray(20) + F.zip
        val seen = inspect("image/gif", gif)
        assertEquals(Decision.Polyglot("image/gif"), seen.decision)
        assertEquals(Save.Disguised, seen.save)
    }

    @Test
    fun aNameThatRunsCodeIsNotSavedWhateverFollowsThePicture() {
        assertEquals(Save.RunsCode, inspect("image/jpeg", jpeg + F.samsungTrailer(), name = "photo.jpg.exe").save)
        assertEquals(Save.RunsCode, inspect("image/jpeg", jpeg + F.html, name = "photo.html").save)
    }

    @Test
    fun aDamagedJpegIsCutAtItsLastEndMarker() {
        // A segment that runs past the end: the structure cannot be walked, so the last FFD9 is the end.
        val damaged = F.bytes(0xFF, 0xD8, 0xFF, 0xE0, 0x7F, 0xFF) + F.noise + F.bytes(0xFF, 0xD9)
        assertEquals(Save.AsReceived, inspect("image/jpeg", damaged).save)
        // Even a whole Samsung trailer is not taken for a camera's when the picture before it cannot be walked.
        for (tail in listOf(F.html, F.samsungTrailer())) {
            val seen = inspect("image/jpeg", damaged + tail)
            assertEquals(awaitingJpeg, seen.decision)
            assertIs<Save.PictureOnly>(seen.save)
        }
        assertEquals(Save.PictureOnly(damaged.size), inspect("image/jpeg", damaged + F.html).save)
        // No end marker at all: a cut-off file, saved as it arrived.
        assertEquals(Save.AsReceived, inspect("image/jpeg", F.bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 0x10)).save)
    }

    @Test
    fun aCameraPhotoOverTheCapIsStillSavedWhole() {
        val photo = jpeg + F.samsungTrailer()
        val small = MediaPolicy(tierA = mapOf("image/jpeg" to 64L))
        val seen = RenderTier.inspect("image/jpeg", "big.jpg", photo, small)
        assertEquals(Decision.DownloadOnly("image/jpeg"), seen.decision)
        assertEquals(Save.AsReceived, seen.save)
    }
}
