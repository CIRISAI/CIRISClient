package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.drive.A_PHOTO_THAT_SAYS_ALL
import ai.ciris.mobile.shared.models.drive.PhotoData
import ai.ciris.mobile.shared.models.drive.PhotoNotes
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** What a photo says goes along when the phone makes a JPEG of it. ImageIO drops it, without a word, of one that is made smaller too. */
class OwnPhotoIosTest {
    @Test
    fun placeTimeAndCameraGoAlongAlsoOfAPhotoThatIsMadeSmaller() = runBlocking {
        for (pixels in listOf(1_000_000L, 5_000L)) {
            val made = assertNotNull(ownPhotoAsJpeg(A_PHOTO_THAT_SAYS_ALL, pixels, 90), "$pixels")
            assertEquals(PhotoNotes(place = true, time = true, camera = true), PhotoData.notes(made), "of at most $pixels pixels")
            assertEquals(6, PhotoData.up(made), "its way up")
            val (w, h) = assertNotNull(PhotoData.sides(made))
            assertTrue(w * h <= pixels && w > h, "$w by $h")
        }
    }
}
