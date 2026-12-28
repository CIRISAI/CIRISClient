package ai.ciris.mobile.shared.ui.primitives

import ai.ciris.mobile.shared.ui.screens.CallStage
import ai.ciris.mobile.shared.ui.screens.StageAct
import ai.ciris.mobile.shared.ui.screens.StageActs
import ai.ciris.mobile.shared.ui.screens.StageFace
import ai.ciris.mobile.shared.ui.screens.StageNotice
import ai.ciris.mobile.shared.ui.screens.StageStatus
import ai.ciris.mobile.shared.ui.screens.StageView
import ai.ciris.mobile.shared.ui.theme.PaperTokens
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import kotlin.math.pow
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** How bright a colour is, and how far two stand apart, as WCAG 2 counts it. */
internal fun lum(argb: Int): Double {
    fun ch(shift: Int): Double {
        val d = ((argb shr shift) and 0xFF) / 255.0
        return if (d <= 0.03928) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
}
internal fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }

/**
 * WHAT STANDS ON A PICTURE CAN BE READ ON ANY PICTURE (CSD-134 §2.8): 4.5 to 1 for words, on a white picture and on a
 * black one. Once from the colours, and once measured on the drawn page, since a shade that ends before the words do
 * passes the first and not the second.
 */
class OverPictureContrastTest {
    @BeforeTest fun arm() = FirstRunKit.arm()
    @AfterTest fun disarm() = FirstRunKit.disarm()

    private fun ratio(a: Color, b: Color): Double = contrast(a.toArgb(), b.toArgb())

    @Test
    fun wordsAndIconsReadOnTheirOwnGroundWhateverThePictureIs() {
        val shade = OverPicture.stage.copy(alpha = OverPicture.SHADE)
        val pairs = listOf(
            Triple("words on their plate", OverPicture.ink, OverPicture.plate),
            Triple("words on the page's shade", OverPicture.ink, shade),
            Triple("a control's icon, and an act's word", OverPicture.ink, OverPicture.control),
            Triple("a control that is on", OverPicture.stage, OverPicture.ink),
            Triple("Leave", OverPicture.ink, OverPicture.leave),
            Triple("a notice", OverPicture.ink, OverPicture.tile),
            Triple("the number on Chat", OverPicture.ink, PaperTokens.brand),
        )
        val low = pairs.flatMap { (what, ink, ground) ->
            listOf("white" to Color.White, "black" to Color.Black).mapNotNull { (name, picture) ->
                ratio(ink, ground.compositeOver(picture)).takeIf { it < 4.5 }?.let { "$what on a $name picture: $it" }
            }
        } + ('a'..'z').map { it.toString() }.mapNotNull { key ->
            ratio(OverPicture.ink, OverPicture.colourOf(key)).takeIf { it < 4.5 }?.let { "the two letters on ${OverPicture.colourOf(key)}: $it" }
        }.distinct()
        assertTrue(low.isEmpty(), low.joinToString("\n"))
    }

    /** One colour, as a camera pointed at a lamp gives it. */
    private fun plain(argb: Int, w: Int, h: Int) = Bitmap().apply { allocN32Pixels(w, h); erase(argb) }.asComposeImageBitmap().let { androidx.compose.ui.graphics.painter.BitmapPainter(it) }

    /**
     * In a call of two a picture keeps its shape, so it is the page only where it has the page's: any other leaves dark at a side or stands
     * between the words. The shade goes over the whole page either way, so what reads here reads on a smaller picture.
     */
    @Test
    fun theTopLineAndTheControlsReadOverAWhitePictureThatFillsThePage() {
        val wrong = mutableListOf<String>()
        for ((name, size) in listOf("window" to (992 to 716), "phone" to (390 to 760), "phone on its side" to (800 to 360))) for (font in listOf(1f, 2f)) {
            val (w, h) = size
            val phone = name != "window"
            val view = StageView(
                title = "Sam Rivera", status = StageStatus("txt_call_clock", "12:34", "12:34"), saved = "Not saved",
                self = StageFace("self", "You"), others = listOf(StageFace("sam", "Sam Rivera", picture = plain(-1, w, h), stream = "1")), compact = phone,
                sharing = StageNotice("txt_call_sharing", "You're sharing one window.", "window", StageAct("btn_call_share_stop", "Stop sharing") {}),
            )
            FirstRunKit.registered.clear()
            PageThread.run { FirstRunKit.Scene(w, h, 1f, font) { FirstRunKit.Themed { CallStage(view, StageActs()) } } }.use { scene ->
                val image = PageThread.run { scene.frames(8) }
                System.getenv("CIRIS_CALL_PREVIEW")?.let { FirstRunKit.writePng(image, java.io.File(it, "white-${name.replace(' ', '-')}-${(font * 100).toInt()}.png")) }
                val page = Bitmap.makeFromImage(image)
                // At the page's side, where no word and no control stands. On a phone on its side the two shades meet.
                fun box(tag: String) = FirstRunKit.registered.getValue(tag)
                assertEquals(listOf(0, 0, w, h), box("media_call_video_1").let { listOf(it.x, it.y, it.w, it.h) }, "$name: the picture is the page, so there is something to read over")
                // Drawn, and not only placed: white between the shades, and where the two lie on each other still what both leave of white.
                val shade = OverPicture.stage.copy(alpha = OverPicture.SHADE)
                val least = if (h < 400) lum(shade.compositeOver(shade.compositeOver(Color.White)).toArgb()) * 0.95 else 0.9
                val bright = (0 until h).maxOf { lum(page.getColor(2, it)) }
                assertTrue(bright > least, "$name, text at ${(font * 100).toInt()} %: the picture is seen: $bright")
                // The shade is as dark across the whole page, so its side is the ground of the words in the same row.
                fun ground(y: Int): Int = page.getColor(2, y)
                val ink = OverPicture.ink.toArgb()
                val words = box("txt_call_clock").let { 0 until it.y + it.h } +
                    // Under each round control stands its word: from under the circle to the control's foot.
                    listOf("btn_call_mute", "btn_call_people", "btn_call_leave").map(::box).flatMap { it.y + (if (phone) 48 else 52) until it.y + it.h }
                words.distinct().filter { it in 0 until h }.map { it to contrast(ground(it), ink) }.filter { it.second < 4.5 }.let { low ->
                    if (low.isNotEmpty()) wrong += "$name, text at ${(font * 100).toInt()} %: ${low.size} rows of words read less than 4.5 to 1, the worst ${low.minBy { it.second }}"
                }
            }
        }
        assertTrue(wrong.isEmpty(), wrong.joinToString("\n"))
    }
}
