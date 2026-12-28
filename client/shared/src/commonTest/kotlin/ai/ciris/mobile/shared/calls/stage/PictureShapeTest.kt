package ai.ciris.mobile.shared.calls.stage

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** CSD-134 §2.8, "a picture keeps the way up it was sent": the shares that are seen, as numbers. */
class PictureShapeTest {
    private val upright = StagePage(393f, 852f, 72f, 128f)
    private val turned = StagePage(852f, 393f, 72f, 98f)
    private val window = StagePage(1280f, 800f, 72f, 128f)
    private val square = StagePage(700f, 700f, 72f, 128f)
    private val small = StagePage(320f, 568f, 96f, 190f) // a small phone with large text
    private val pages = mapOf("upright" to upright, "turned" to turned, "window" to window, "square" to square, "small" to small)
    private val shapes = listOf(16 / 9f, 4 / 3f, 3 / 4f, 9 / 16f)

    @Test fun nineTenthsOfEveryPictureAreSeenOnEveryPageAndNoneIsMadeTheOtherWayUp() {
        for ((name, page) in pages) for (other in shapes) for (own in shapes + null) {
            val p = pair(other, own, page)
            for ((shape, at) in listOf(other to p.other, own to p.own)) if (shape != null && at != null) {
                val seen = seenIn(shape, at.width, at.height)
                assertTrue(seen >= 0.899f, "$name $shape: $seen of it in $at")
                assertTrue((shape > 1f) == (at.width >= at.height), "$name $shape is made the other way up: $at")
                assertTrue(at.x >= -0.01f && at.y >= -0.01f && at.right <= page.width + 0.01f && at.bottom <= page.height + 0.01f, "$name $shape leaves the page: $at")
            }
        }
    }

    @Test fun aWidePictureOnAnUprightPhoneIsAsWideAsThePageWithOnesOwnUnderItInTheMiddle() {
        val p = pair(16 / 9f, 3 / 4f, upright)
        val own = assertNotNull(p.own)
        assertEquals(393f, p.other.width, 0.1f)
        assertEquals(1f, seenIn(16 / 9f, p.other.width, p.other.height), 0.001f, "all of it: ${p.other}")
        assertTrue(own.y >= p.other.bottom, "one's own stands under it: $own")
        assertTrue(abs((p.other.y - upright.top) - (upright.height - upright.foot - own.bottom)) < 1f, "in the middle of the free room: $p")
        assertEquals(393f / 2, own.x + own.width / 2, 0.1f)
    }

    @Test fun anUprightPictureInAWideWindowIsAnUprightTileWithOnesOwnBesideIt() {
        val p = pair(3 / 4f, 16 / 9f, window)
        val own = assertNotNull(p.own)
        assertTrue(p.other.y >= window.top && p.other.bottom <= window.height - window.foot, "clear of the bars: $p")
        assertTrue(own.x >= p.other.right, "$own")
        assertEquals(p.other.x, window.width - own.right, 1f)
    }

    @Test fun aPictureThatIsThePagesOwnWayUpFillsItWhereNineTenthsAreSeen() {
        assertEquals(Place(0f, 0f, 1280f, 800f), pair(16 / 9f, 16 / 9f, window).other)
        // Phone to phone: the large tile. PictureRule.SEEN_ON_ITS_PAGE is the one value for it.
        val phones = pair(3 / 4f, 3 / 4f, upright).other
        assertEquals(393f, phones.width, 0.1f)
        assertEquals(582f, phones.height, 1f)
    }

    @Test fun aPhoneOnItsSideGivesAPictureItsWholeHeight() {
        assertEquals(393f, pair(16 / 9f, 4 / 3f, turned).other.height, 0.1f)
        assertEquals(393f, pair(3 / 4f, 4 / 3f, turned).other.height, 0.1f)
    }

    @Test fun onesOwnPictureIsTheSmallerOneAndStandsOnNoControl() {
        for ((name, page) in pages) for (other in shapes) for (own in shapes) {
            val p = pair(other, own, page)
            val at = p.own ?: continue
            assertTrue(at.area <= p.other.area * 0.5f, "$name $other $own: $p")
            assertTrue(at.y >= page.top - 0.01f && at.bottom <= page.height - page.foot + 0.01f, "$name $other $own on the bars: $at")
        }
    }

    @Test fun aNoticeMakesOnesOwnPictureSmallerAndThenSendsItAwayAndMovesNothingElse() {
        val before = pair(16 / 9f, 3 / 4f, upright)
        val own = assertNotNull(before.own)
        val some = pair(16 / 9f, 3 / 4f, upright.copy(notice = own.y + 40f))
        assertEquals(before.other, some.other)
        assertEquals(own.y + 40f, assertNotNull(some.own).y, 0.1f)
        assertEquals(own.bottom, some.own!!.bottom, 0.1f)
        assertNull(pair(16 / 9f, 3 / 4f, upright.copy(notice = own.bottom - 30f)).own)
    }

    @Test fun aWindowThatIsDraggedPastSquareDoesNotFlicker() {
        var lies: Boolean? = null
        val turns = listOf(1.2f, 1.02f, 0.99f, 1.01f, 0.98f, 0.9f, 0.99f, 1.02f, 0.98f, 1.1f).map { pageLies(it * 700f, 700f, lies).also { l -> lies = l } }
        assertEquals(listOf(true, true, true, true, true, false, false, false, false, true), turns)
    }

    @Test fun aSizeThatIsRoundedIsNoNewShapeAndATurnedPhoneIs() {
        val first = shapeOf(640, 360, null)
        assertEquals(first, shapeOf(426, 240, first))
        assertEquals(0.75f, shapeOf(480, 640, first))
        assertEquals(first, shapeOf(0, 0, first))
    }

    @Test fun beforeTheFirstPictureItsPlaceIsThePageAndACameraThatIsOffKeepsItsShape() {
        for (page in pages.values) assertEquals(Place(0f, 0f, page.width, page.height), pair(null, 3 / 4f, page).other)
        val seen = ShapesSeen()
        assertNull(seen.of("sam", null, null))
        assertEquals(0.75f, seen.of("sam", 480, 640))
        assertEquals(0.75f, seen.of("sam", null, null))
        assertNull(seen.of("ada", null, null))
        assertEquals(4 / 3f, seen.of("sam", 640, 480))
    }

    @Test fun besideASharedScreenACameraKeepsItsShape() {
        for (side in listOf(StripSide.SIDE, StripSide.BOTTOM)) for (shape in shapes) {
            val (w, h) = besideShare(shape, side, 600f, 2)
            assertEquals(shape, w / h, 0.01f)
            if (side == StripSide.BOTTOM) assertTrue(2 * besideShare(shape, side, 292f, 2).first + StageRule.GAP <= 292.1f && h <= StageRule.STRIP_TILE_HEIGHT + 0.1f)
            else assertTrue(w <= StageRule.STRIP_WIDTH + 0.1f && 2 * h + StageRule.GAP <= 600.1f)
        }
    }
}
