package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.stage.Arrangement
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.BitmapPainter
import kotlin.math.min
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** CSD-134 §2.8, "a picture keeps the way up it was sent", as the page really draws it. */
class CallShapesDrawnTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    private val pages = listOf(390 to 844, 320 to 568, 844 to 390, 1280 to 800, 700 to 700)
    private val sizes = listOf(640 to 360, 640 to 480, 480 to 640, 360 to 640)
    private val theirs = "media_call_video_sam"
    private val mine = "media_call_self"

    private fun picture(size: Pair<Int, Int>?) = size?.let { BitmapPainter(PretendCall.figure("a", it.first, it.second)) }
    private fun view(other: Pair<Int, Int>?, own: Pair<Int, Int>?) = StageView(
        "Sam Rivera", StageStatus("txt_call_clock", "1:05"), saved = "Not saved",
        self = StageFace("self", "You", picture = picture(own)), others = listOf(StageFace("sam", "Sam Rivera", picture = picture(other), stream = "sam")), cameraOff = own == null,
    )

    private class Drawn(val scene: FirstRunKit.Scene, val show: (StageView) -> Unit) {
        fun box(tag: String) = FirstRunKit.registered[tag]?.let { listOf(it.x, it.y, it.w, it.h) }
        fun frames(n: Int) = PageThread.run { scene.frames(n); Unit }
    }

    private fun on(page: Pair<Int, Int>, first: StageView, test: Drawn.() -> Unit) {
        FirstRunKit.registered.clear()
        var now by mutableStateOf(first)
        PageThread.run {
            FirstRunKit.Scene(page.first, page.second, 1f) { FirstRunKit.Themed { CallStage(now.copy(compact = page.first < 600 || page.second < 480), StageActs()) } }
        }.use { scene -> Drawn(scene) { v -> PageThread.run { now = v } }.apply { frames(8); test() } }
    }

    private fun seen(size: Pair<Int, Int>, box: List<Int>): Float {
        val shape = size.first.toFloat() / size.second; val tile = box[2].toFloat() / box[3]
        return min(shape / tile, tile / shape)
    }

    @Test fun nineTenthsOfBothPicturesAreSeenOnEveryPage() {
        val wrong = mutableListOf<String>()
        for (page in pages) for (other in sizes) for (own in sizes) on(page, view(other, own)) {
            for ((tag, size) in listOf(theirs to other, mine to own)) {
                val b = box(tag) ?: continue
                if (seen(size, b) < 0.89f) wrong += "$page: ${size.first}x${size.second} in $b: ${(seen(size, b) * 100).toInt()} % is seen ($tag)"
                if (b[0] < 0 || b[1] < 0 || b[0] + b[2] > page.first || b[1] + b[3] > page.second) wrong += "$page: $tag leaves the page: $b"
            }
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }

    @Test fun aWidePictureOnAnUprightPhoneIsAsWideAsThePageWithOnesOwnUnderIt() = on(390 to 844, view(640 to 360, 480 to 640)) {
        val other = box(theirs)!!; val own = box(mine)!!
        assertEquals(390, other[2])
        assertTrue(other[3] in 218..221, "$other")
        assertTrue(own[1] >= other[1] + other[3], "$other, $own")
        assertTrue(other[2] * other[3] > own[2] * own[3], "theirs is the larger: $other, $own")
    }

    @Test fun beforeTheFirstPictureThePlaceIsThePageAndItChangesOnce() = on(390 to 844, view(null, 480 to 640)) {
        val places = mutableListOf(box(mine))
        fun note() { box(mine).let { if (it != places.last()) places += it } }
        repeat(5) { frames(1); note() }
        assertEquals(1, places.size, "nothing moves while there is no picture: $places")
        show(view(640 to 360, 480 to 640))
        repeat(8) { frames(1); note() }
        assertEquals(2, places.size, "one change: $places")
        // A picture of the same shape in another size moves nothing, and neither does a camera that goes off.
        show(view(320 to 180, 480 to 640)); frames(4); note()
        show(view(null, 480 to 640)); frames(4); note()
        assertEquals(2, places.size, "$places")
    }

    @Test fun somebodyTurnsTheirPhoneInTheMiddleOfTheCall() = on(390 to 844, view(480 to 640, 480 to 640)) {
        val upright = box(theirs)!!
        show(view(640 to 480, 480 to 640)); frames(4)
        val lying = box(theirs)!!
        assertNotEquals(upright, lying)
        assertTrue(seen(640 to 480, lying) >= 0.89f, "$lying")
        show(view(640 to 480, 640 to 480)); frames(4)
        assertTrue(seen(640 to 480, box(mine)!!) >= 0.89f, "one's own turns too: ${box(mine)}")
        show(view(480 to 640, 480 to 640)); frames(4)
        assertEquals(upright, box(theirs))
    }

    @Test fun besideASharedScreenAndInEveryoneTheShapesAreKeptAsWell() {
        val slide = listOf(StageShare("s", "Sam Rivera", BitmapPainter(PretendCall.slide())))
        for (page in listOf(390 to 844, 320 to 568, 1280 to 800)) for (other in sizes) for (own in sizes) for (v in listOf(view(other, own).copy(shares = slide), view(other, own).copy(arrangement = Arrangement.EVERYONE), view(other, own).copy(pinned = "self"))) on(page, v) {
            assertTrue(seen(other, box(theirs)!!) >= 0.89f, "$page ${v.arrangement} ${v.shares.size} ${v.pinned}: $other in ${box(theirs)}")
            assertTrue(seen(own, box(mine)!!) >= 0.89f, "$page ${v.arrangement} ${v.shares.size} ${v.pinned}: $own in ${box(mine)}")
        }
    }
}
