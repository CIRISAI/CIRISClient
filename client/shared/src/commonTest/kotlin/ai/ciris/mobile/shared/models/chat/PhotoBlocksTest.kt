package ai.ciris.mobile.shared.models.chat

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import ai.ciris.mobile.shared.ui.screens.about
import ai.ciris.mobile.shared.ui.screens.fitted
import ai.ciris.mobile.shared.ui.screens.within
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which photos are one block, and how far a photo can be moved (CSD-091 section 2.6). */
class PhotoBlocksTest {
    private fun p(by: String, second: Long, day: Int = 1) = BlockPhoto(by, Instant.fromEpochSeconds(1_700_000_000 + second), day)

    @Test
    fun whatOnePersonSentTogetherIsOneBlock() {
        assertEquals(listOf(0..1), photoBlocks(listOf(p("a", 0), p("a", 10))))
        assertEquals(emptyList(), photoBlocks(listOf(p("a", 0), p("a", 11))), "too long after")
        assertEquals(emptyList(), photoBlocks(listOf(p("a", 0), p("b", 1))), "somebody else's")
        assertEquals(emptyList(), photoBlocks(listOf(p("a", 0), null, p("a", 1))), "something stands between them")
        assertEquals(emptyList(), photoBlocks(listOf(p("a", 0), p("a", 1, day = 2))), "a new day's line does")
        assertEquals(emptyList(), photoBlocks(listOf(BlockPhoto("a", null, null), BlockPhoto("a", null, null))), "no time, no neighbour")
        assertEquals(listOf(1..3), photoBlocks(listOf(null, p("a", 0), p("a", 8), p("a", 16))), "from one to the next")
    }

    @Test
    fun aFifthBeginsTheNext() {
        assertEquals(listOf(0..3, 4..5), photoBlocks(List(6) { p("a", it.toLong()) }))
        assertEquals(listOf(0..3), photoBlocks(List(5) { p("a", it.toLong()) }), "the fifth stands alone")
    }

    @Test
    fun aPhotoIsMovedNoFurtherThanItsEdges() {
        val box = Size(400f, 800f)
        val fit = fitted(Size(2000f, 1000f), box)
        assertEquals(Size(400f, 200f), fit)
        assertEquals(Offset.Zero, within(Offset(50f, 50f), 1f, fit, box), "at its own size it stands still")
        assertEquals(Offset(200f, 0f), within(Offset(900f, 90f), 2f, fit, box), "400 high in 800: nothing to move up or down")
        assertEquals(Offset(-600f, 0f), within(Offset(-900f, 0f), 4f, fit, box))
        assertEquals(Size.Zero, fitted(Size(0f, 3f), box))
    }

    /** What lies under the fingers stays there while it grows. */
    @Test
    fun itGrowsAboutTheFingers() {
        val finger = Offset(100f, -50f)
        val at = about(finger, Offset(10f, 20f), 1f, 2.5f)
        // The spot of the photo under the finger, before and after.
        assertEquals((finger - Offset(10f, 20f)) / 1f, (finger - at) / 2.5f)
    }
}
