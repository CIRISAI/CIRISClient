package ai.ciris.mobile.shared.platform

import androidx.compose.ui.graphics.toPixelMap
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Apple's button is the one macOS draws, in the size that is asked for; no other system, and no missing one, brings a stand-in. */
class AppleButtonPictureTest {
    @Test
    fun itIsDrawnByTheMacOrNotAtAll() = runBlocking {
        val mac = SystemFileDialog.os() == SystemFileDialog.Os.MAC
        assertNull(appleButtonPicture(0, 48, 24, white = true))
        for (white in listOf(true, false)) {
            val picture = appleButtonPicture(560, 96, 48, white)
            if (!mac) { assertNull(picture); continue }
            // A Mac with no window server draws none; then Apple is left out.
            if (picture == null) { println("[measured] this Mac draws no Apple button here"); continue }
            assertEquals(560 to 96, picture.width to picture.height)
            val seen = picture.toPixelMap()
            fun light(x: Int, y: Int) = seen[x, y].let { it.red * it.alpha }
            val ground = light(60, 48)
            assertTrue(if (white) ground > 0.95f else ground < 0.05f, "the ground of the ${if (white) "white" else "black"} one is $ground")
            assertTrue((100 until 460).any { kotlin.math.abs(light(it, 48) - ground) > 0.5f }, "nothing is written on it")
        }
    }
}
