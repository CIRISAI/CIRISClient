package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.stage.clockText
import ai.ciris.mobile.shared.ui.primitives.OverPicture
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.lerp

/**
 * A PRETEND CALL (CSD-134 §2.8), for looking at the stage with more people than any node carries today. Test mode only
 * ([PRETEND_ENV]); the people are drawn figures with invented names, no sound and no socket is opened, and the page
 * says PREVIEW, so a picture of it is never taken for a call that took place.
 */
object PretendCall {
    /** How many others: read by the desktop's host in its test-mode branch, beside the UX variants. */
    const val PRETEND_ENV = "CIRIS_TEST_PRETEND_CALL"

    /** As many as the stage's own test walks. */
    const val MOST = 200

    /** How many others are in the pretend call. Null, as in every app a person has, is no pretend call. */
    var others: Int? by mutableStateOf(null)
        private set

    /** Takes [PRETEND_ENV] from [source]: outside test mode nothing is taken, and anything but a number from 0 to [MOST] is no call. */
    fun load(source: Map<String, String>, testMode: Boolean) {
        others = if (testMode) source[PRETEND_ENV]?.trim()?.toIntOrNull()?.takeIf { it in 0..MOST } else null
    }

    /** Leave, or back: the app is there again. */
    fun over() { others = null }

    private val NAMES = listOf("Sam Rivera", "Maya Chen") + ('A'..'Z').map { "Guest $it" }

    fun name(i: Int): String = if (i < NAMES.size) NAMES[i] else "Guest ${i + 1}"

    /** A drawn figure on a plain ground: head and shoulders, no likeness of anybody. */
    fun figure(key: String, width: Int = 320, height: Int = 180): ImageBitmap {
        val image = ImageBitmap(width, height)
        val c = Canvas(image)
        val ground = lerp(OverPicture.colourOf(key), OverPicture.stage, 0.45f)
        val body = lerp(ground, OverPicture.ink, 0.45f)
        c.drawRect(Rect(0f, 0f, width.toFloat(), height.toFloat()), Paint().apply { color = ground })
        val p = Paint().apply { color = body; isAntiAlias = true }
        c.drawCircle(Offset(width / 2f, height * 0.38f), height * 0.17f, p)
        c.drawOval(Rect(Offset(width / 2f - height * 0.36f, height * 0.62f), Size(height * 0.72f, height * 0.9f)), p)
        return image
    }

    /** A page of a slide: lines and a picture, to see that a shared screen is whole. */
    fun slide(width: Int = 1280, height: Int = 720): ImageBitmap {
        val image = ImageBitmap(width, height)
        val c = Canvas(image)
        val ink = Paint().apply { color = OverPicture.stage }
        c.drawRect(Rect(0f, 0f, width.toFloat(), height.toFloat()), Paint().apply { color = OverPicture.ink })
        c.drawRect(Rect(80f, 80f, 700f, 140f), ink)
        for (i in 0..5) c.drawRect(Rect(80f, 220f + i * 70, 560f - i * 30, 244f + i * 70), Paint().apply { color = OverPicture.dim })
        c.drawRect(Rect(700f, 220f, 1200f, 620f), Paint().apply { color = OverPicture.colourOf("slide") })
        return image
    }

    /**
     * [n] others: the first [cameras] with a picture, the rest with their initials. Every member is a value, so a
     * picture of it is the same each time.
     */
    fun view(n: Int, cameras: Int = 3, compact: Boolean = false, voice: Boolean = false): StageView {
        val others = (0 until n).map { i ->
            StageFace(id = "pretend-" + i.toString().padStart(3, '0'), name = name(i), picture = if (!voice && i < cameras) BitmapPainter(figure("pretend-$i")) else null)
        }
        return StageView(
            title = if (n == 1) others[0].name else "Garden club",
            status = StageStatus("txt_call_clock", if (n > 1) "${clockText(760)} · ${n + 1} people" else clockText(134)),
            saved = "Not saved",
            self = StageFace(id = "pretend-self", name = "You", picture = if (voice) null else BitmapPainter(figure("pretend-self"))),
            others = others, compact = compact, preview = true, cameraOff = if (voice) null else false,
        )
    }
}

/** The pretend call in place of the app, where test mode asked for one ([PretendCall.load]); false, and nothing drawn, where not. */
@Composable
fun pretendCallDrawn(): Boolean {
    val n = PretendCall.others ?: return false
    PretendCallScreen(n, onLeave = PretendCall::over)
    return true
}

/**
 * The pretend call as a page one can use: a tile is picked, the pages turn, the arrangement, Mute and the camera change,
 * and Leave and back go to the app. People, Chat and More do nothing: what they open is a real call's.
 */
@Composable
fun PretendCallScreen(n: Int, onLeave: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val compact = callIsCompact(maxWidth.value, maxHeight.value)
    var now by remember(n) { mutableStateOf(PretendCall.view(n)) }
    CallStage(
        now.copy(compact = compact),
        StageActs(
            back = onLeave, leave = onLeave,
            mute = { now = now.copy(muted = !now.muted) },
            camera = { now = now.copy(cameraOff = now.cameraOff?.not()) },
            pin = { now = now.copy(pinned = it) },
            arrange = { now = now.copy(arrangement = it, pinned = null) },
        ),
    )
}
