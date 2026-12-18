package ai.ciris.mobile.shared.calls.media

import java.io.File
import kotlin.math.abs

/**
 * A picture that carries its own proof, for tests that must say what arrived
 * and not that something did: four corners of four brightnesses (a picture that
 * arrives turned or flipped is seen) and a dark band across the middle with one
 * bright slot of thirty, the frame's number (a picture that froze, or went back,
 * is seen).
 */
internal object MarkedPicture {
    const val TL = 235; const val TR = 20; const val BL = 70; const val BR = 180
    const val DARK = 30; const val BRIGHT = 220; const val COUNT_WRAP = 30
    val CORNERS = listOf(TL, TR, BL, BR)

    /** The upright picture number [i] at [w]x[h]. */
    fun frame(w: Int, h: Int, i: Int, timestampUs: Long = i * 66_666L): VideoFrame {
        val y = ByteArray(w * h)
        for (r in 0 until h) for (c in 0 until w) y[r * w + c] = (96 + 48 * c / w).toByte()
        fun block(c0: Int, r0: Int, cw: Int, rh: Int, v: Int) {
            for (r in r0 until r0 + rh) java.util.Arrays.fill(y, r * w + c0, r * w + c0 + cw, v.toByte())
        }
        val bw = w / 6; val bh = h / 6
        block(0, 0, bw, bh, TL); block(w - bw, 0, bw, bh, TR)
        block(0, h - bh, bw, bh, BL); block(w - bw, h - bh, bw, bh, BR)
        block(0, h * 3 / 8, w, h / 4, DARK)
        val n = i % COUNT_WRAP
        block(n * w / COUNT_WRAP, h * 3 / 8, (n + 1) * w / COUNT_WRAP - n * w / COUNT_WRAP, h / 4, BRIGHT)
        return VideoFrame(w, h, y, ByteArray(w * h / 4) { 128.toByte() }, ByteArray(w * h / 4) { 128.toByte() }, timestampUs)
    }

    fun mean(f: VideoFrame, c0: Int, r0: Int, cw: Int, rh: Int): Int {
        var s = 0L
        for (r in r0 until r0 + rh) for (c in c0 until c0 + cw) s += f.y[r * f.width + c].toInt() and 0xFF
        return (s / (cw * rh)).toInt()
    }

    /** The four corners as decoded (top-left, top-right, bottom-left, bottom-right), inset from each block's edge. */
    fun corners(f: VideoFrame): List<Int> {
        val bw = f.width / 12; val bh = f.height / 12
        return listOf(
            mean(f, bw / 2, bh / 2, bw, bh), mean(f, f.width - bw * 3 / 2, bh / 2, bw, bh),
            mean(f, bw / 2, f.height - bh * 3 / 2, bw, bh), mean(f, f.width - bw * 3 / 2, f.height - bh * 3 / 2, bw, bh),
        )
    }

    fun upright(f: VideoFrame): Boolean = corners(f).zip(CORNERS).all { (got, want) -> abs(got - want) < 25 }

    /** Which slot of the band is the bright one. */
    fun number(f: VideoFrame): Int = (0 until COUNT_WRAP).maxByOrNull { n ->
        val c0 = n * f.width / COUNT_WRAP
        val cw = ((n + 1) * f.width / COUNT_WRAP - c0).coerceAtLeast(1)
        mean(f, c0, f.height * 7 / 16, cw, f.height / 8)
    }!!

    /** [frames] of them as a Y4M file at [fps], the form `/inject-media` takes. */
    fun writeY4m(file: File, w: Int, h: Int, frames: Int, fps: Int) {
        file.outputStream().buffered().use { out ->
            out.write("YUV4MPEG2 W$w H$h F$fps:1 Ip A1:1 C420jpeg\n".toByteArray())
            for (i in 0 until frames) {
                val f = frame(w, h, i)
                out.write("FRAME\n".toByteArray())
                out.write(f.y); out.write(f.u); out.write(f.v)
            }
        }
    }
}
