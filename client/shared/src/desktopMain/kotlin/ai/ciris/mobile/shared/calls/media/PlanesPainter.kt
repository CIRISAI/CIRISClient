package ai.ciris.mobile.shared.calls.media

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader

/**
 * A call's picture drawn from its planes, with the colours made by a shader where the picture is
 * drawn (CSD-134 §2.9): 0.8 ms at 3840x2160, where the bitmap [toImageBitmap] builds takes 27.
 * The colours are [VideoFrame.toArgb]'s, BT.601 limited range, to within a step or two.
 *
 * EVERY Skia object made here is closed here. Each holds the picture's pixels outside the heap,
 * where the collector does not see them: left to it, a 4K call went to 8.6 GB in 30 s.
 */
internal class PlanesPainter(private val frame: VideoFrame) : Painter() {
    override val intrinsicSize = Size(frame.width.toFloat(), frame.height.toFloat())

    override fun DrawScope.onDraw() {
        if (size.width <= 0f || size.height <= 0f) return
        try {
            planes()
            // The hardware's decoder gives U and V in turns, so this is another person's picture.
            if (!counted && frame.uv != null) { counted = true; PictureWay.here.drawn(byShader = true); PictureTimes.note("drawn", frame) }
        } catch (e: Exception) {
            // This one picture is missing; the next is drawn the old way.
            PictureWay.here.failed("${e::class.simpleName} while drawing")
        }
    }

    private var counted = false

    private fun DrawScope.planes() {
        val held = ArrayList<AutoCloseable>(12)
        fun <T : AutoCloseable> T.hold(): T = also { held += it }
        try {
            fun plane(bytes: ByteArray, w: Int, h: Int, pairs: Boolean = false) = Image.makeRaster(
                ImageInfo(w, h, if (pairs) ColorType.R8G8_UNORM else ColorType.ALPHA_8, if (pairs) ColorAlphaType.OPAQUE else ColorAlphaType.PREMUL),
                bytes, if (pairs) 2 * w else w,
            ).hold().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, null).hold()

            val scale = PlaneShaders.scale(frame.width / size.width, frame.height / size.height)
            val y = plane(frame.y, frame.width, frame.height)
            val both = frame.uv
            val children: Array<Shader?> = if (both != null) arrayOf(y,plane(both, frame.width / 2, frame.height / 2, pairs = true))
            else arrayOf(y, plane(frame.u, frame.width / 2, frame.height / 2), plane(frame.v, frame.width / 2, frame.height / 2))
            val shader = (if (both != null) PAIRS else PLANES).makeShader(Data.makeFromBytes(scale).hold(), children, null).hold()
            val paint = Paint().hold()
            paint.shader = shader
            drawIntoCanvas { it.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), paint) }
        } finally {
            held.asReversed().forEach { it.close() }
        }
    }

    companion object {
        /**
         * One small picture of every colour, drawn in memory both ways and compared. It finds a shader that does
         * not compile or is wrong; that pictures reach the screen is counted while they do ([PictureWay]).
         */
        fun drawsRight(): Boolean = try {
            val w = 64
            val h = 32
            val f = VideoFrame(w, h, ByteArray(w * h) { (16 + (it % w + it / w) * 2).toByte() }, ByteArray(w * h / 4) { (40 + it % 32 * 5).toByte() }, ByteArray(w * h / 4) { (220 - it / 32 * 11).toByte() }, 0)
            val image = androidx.compose.ui.graphics.ImageBitmap(w, h)
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
                androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), Size(w.toFloat(), h.toFloat()),
            ) { with(PlanesPainter(f)) { planes() } }
            val got = IntArray(w * h).also { image.readPixels(it) }
            val want = f.toArgb()
            fun off(a: Int, b: Int) = listOf(16, 8, 0).maxOf { kotlin.math.abs((a shr it and 0xFF) - (b shr it and 0xFF)) }
            // Inside only: at the edges the colour planes are smoothed, which the bitmap's are not.
            (4 until h - 4).all { y -> (4 until w - 4).all { x -> off(got[y * w + x], want[y * w + x]) <= 24 } }
        } catch (e: Throwable) { // no shader, or no native library for one
            false
        }

        val PLANES = RuntimeEffect.makeForShader(PlaneShaders.PLANES)
        val PAIRS = RuntimeEffect.makeForShader(PlaneShaders.PAIRS)
    }
}

/** As every version drew it, and counted while it is being compared ([PictureWay]). */
private class CountedBitmap(image: androidx.compose.ui.graphics.ImageBitmap, private val counts: Boolean) : Painter() {
    private val inner = androidx.compose.ui.graphics.painter.BitmapPainter(image)
    private var counted = false
    override val intrinsicSize get() = inner.intrinsicSize
    override fun DrawScope.onDraw() {
        if (!counted && counts) { counted = true; PictureWay.here.drawn(byShader = false) }
        with(inner) { draw(size) }
    }
}

/** Today's largest picture, a share's: up to it nothing is drawn another way than before. */
private val TODAY_PIXELS = VideoBox.SHARE.longSide * VideoBox.SHARE.shortSide

actual fun VideoFrame.toPainter(): Painter {
    // The hardware's decoder gives U and V in turns; what this device takes itself never has them so.
    PictureTimes.note(if (uv != null) "decoded" else "taken", this)
    return when {
        width * height <= TODAY_PIXELS -> androidx.compose.ui.graphics.painter.BitmapPainter(toImageBitmap())
        PictureWay.here.next(counts = uv != null) -> PlanesPainter(this)
        else -> CountedBitmap(toImageBitmap(), counts = uv != null)
    }
}
