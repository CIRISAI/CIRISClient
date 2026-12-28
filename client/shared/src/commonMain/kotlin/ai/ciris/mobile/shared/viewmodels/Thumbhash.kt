package ai.ciris.mobile.shared.viewmodels

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What a thumbhash is made into: [width] by [height] colours, a row after the other, each 0xAARRGGBB. */
class HashPicture(val width: Int, val height: Int, val colours: IntArray)

/**
 * A picture's thumbhash (https://evanw.github.io/thumbhash/) as colours, by arithmetic alone: about 25 bytes, no format
 * to parse and no decoder (`FSD/MEDIA_EDGE.md` §2). Null for bytes that are none. Drawn until the picture is there.
 */
fun thumbhashColours(hash: ByteArray): HashPicture? {
    fun byte(i: Int) = hash[i].toInt() and 0xff
    if (hash.size < 5) return null
    val head = byte(0) or (byte(1) shl 8) or (byte(2) shl 16)
    val more = byte(3) or (byte(4) shl 8)
    val l0 = (head and 63) / 63f
    val p0 = (head shr 6 and 63) / 31.5f - 1f
    val q0 = (head shr 12 and 63) / 31.5f - 1f
    val lScale = (head shr 18 and 31) / 31f
    val alpha = head shr 23 != 0
    val pScale = (more shr 3 and 63) / 63f
    val qScale = (more shr 9 and 63) / 63f
    val wide = more shr 15 != 0
    val lx = max(3, if (wide) { if (alpha) 5 else 7 } else more and 7)
    val ly = max(3, if (wide) more and 7 else if (alpha) 5 else 7)
    if (alpha && hash.size < 6) return null
    val a0 = if (alpha) (byte(5) and 15) / 15f else 1f
    val aScale = if (alpha) (byte(5) shr 4) / 15f else 0f
    val start = if (alpha) 6 else 5
    var at = 0
    var short = false
    fun channel(nx: Int, ny: Int, scale: Float): FloatArray {
        val out = ArrayList<Float>()
        for (cy in 0 until ny) {
            var cx = if (cy > 0) 0 else 1
            while (cx * ny < nx * (ny - cy)) {
                val i = start + (at shr 1)
                if (i >= hash.size) { short = true; return FloatArray(0) }
                out += ((byte(i) shr ((at and 1) shl 2) and 15) / 7.5f - 1f) * scale
                at++; cx++
            }
        }
        return out.toFloatArray()
    }
    val lAc = channel(lx, ly, lScale)
    val pAc = channel(3, 3, pScale * 1.25f)
    val qAc = channel(3, 3, qScale * 1.25f)
    val aAc = if (alpha) channel(5, 5, aScale) else FloatArray(0)
    if (short) return null
    val ratio = lx.toFloat() / ly
    val w = (if (ratio > 1f) 32f else 32f * ratio).roundToInt()
    val h = (if (ratio > 1f) 32f / ratio else 32f).roundToInt()
    val out = IntArray(w * h)
    val fx = FloatArray(max(lx, if (alpha) 5 else 3))
    val fy = FloatArray(max(ly, if (alpha) 5 else 3))
    fun sum(ac: FloatArray, nx: Int, ny: Int, from: Float, times: Float): Float {
        var s = from
        var j = 0
        for (cy in 0 until ny) {
            var cx = if (cy > 0) 0 else 1
            while (cx * ny < nx * (ny - cy)) { s += ac[j++] * fx[cx] * fy[cy] * times; cx++ }
        }
        return s
    }
    for (y in 0 until h) for (x in 0 until w) {
        for (c in fx.indices) fx[c] = cos(PI / w * (x + 0.5) * c).toFloat()
        for (c in fy.indices) fy[c] = cos(PI / h * (y + 0.5) * c).toFloat()
        val l = sum(lAc, lx, ly, l0, 2f)
        val p = sum(pAc, 3, 3, p0, 2f)
        val q = sum(qAc, 3, 3, q0, 2f)
        val a = if (alpha) sum(aAc, 5, 5, a0, 2f) else 1f
        val b = l - 2f / 3f * p
        val r = (3f * l - b + q) / 2f
        val g = r - q
        fun part(v: Float) = (max(0f, min(1f, v)) * 255f).roundToInt()
        out[y * w + x] = (part(a) shl 24) or (part(r) shl 16) or (part(g) shl 8) or part(b)
    }
    return HashPicture(w, h, out)
}

/** The same as a small image, to be drawn large and soft. */
fun HashPicture.toImage(): ImageBitmap = ImageBitmap(width, height).also { image ->
    val canvas = Canvas(image)
    val paint = Paint()
    for (y in 0 until height) for (x in 0 until width) {
        paint.color = Color(colours[y * width + x])
        canvas.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
    }
}
