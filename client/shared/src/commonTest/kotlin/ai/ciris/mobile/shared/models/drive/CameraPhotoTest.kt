package ai.ciris.mobile.shared.models.drive

import ai.ciris.mobile.shared.models.drive.RenderTier.Decision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import ai.ciris.mobile.shared.models.drive.ReceivedImageFixtures as F

/**
 * CIRISClient#474: a photo from a camera is a photo. What the camera wrote
 * after the JPEG's end marker does not refuse it and does not stop it being
 * saved as it arrived.
 *
 * These tests call only `decide` and `saveAllowed`, so they run unchanged
 * against the rule this replaced ("any byte after the last FFD9 is a second
 * file"), where the two Samsung cases are red.
 */
class CameraPhotoTest {

    private val awaiting = Decision.AwaitingNodeRendition("image/jpeg")

    @Test
    fun aSamsungCameraPhotoIsNotASecondFileAndMayBeSaved() {
        // EXIF with a thumbnail, then the picture, then Samsung's own trailer: the time taken and a motion clip.
        val photo = F.jpeg(F.exifWithAThumbnailEnd) + F.samsungTrailer()
        val decision = RenderTier.decide("image/jpeg", photo)
        assertEquals(awaiting, decision, "a camera's trailer is no part of the tier")
        assertTrue(RenderTier.saveAllowed(decision, "20261213_101500.jpg", photo), "a person can save a photo from their own camera")
    }

    @Test
    fun aPhotoWithASecondPictureItsIndexListsIsNotASecondFile() {
        // MPF: a gain map or a depth map, appended whole and listed by the first picture.
        val photo = F.jpegWithASecondPicture()
        val decision = RenderTier.decide("image/jpeg", photo)
        assertEquals(awaiting, decision)
        assertTrue(RenderTier.saveAllowed(decision, "IMG_0001.jpg", photo))
    }

    @Test
    fun aPhotoWithBothASecondPictureAndASamsungTrailerIsNotASecondFile() {
        val photo = F.jpegWithASecondPicture() + F.samsungTrailer()
        val decision = RenderTier.decide("image/jpeg", photo)
        assertEquals(awaiting, decision)
        assertTrue(RenderTier.saveAllowed(decision, "20261213_101501.jpg", photo))
    }

    @Test
    fun aPlainJpegWaitsForItsPreviewAndMayBeSaved() {
        val photo = F.jpeg(F.exifWithAThumbnailEnd)
        val decision = RenderTier.decide("image/jpeg", photo)
        assertEquals(awaiting, decision)
        assertTrue(RenderTier.saveAllowed(decision, "photo.jpg", photo))
    }
}
