package ai.ciris.mobile.shared.calls.media

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.concurrent.AtomicInt
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/**
 * Large pictures on an iPhone (CSD-134 §2.9), as far as a simulator goes: the system's H.264 encoder and decoder at 1080
 * and 2160 lines, and the picture drawn from its two planes. The simulator uses the Mac's chip: the times printed here
 * say nothing about a phone.
 */
class LargeH264IosTest {
    /** Slanted grey, one colour on the left and another on the right, moving with [n]. */
    private fun picture(w: Int, h: Int, n: Int): VideoFrame {
        val y = ByteArray(w * h)
        for (r in 0 until h) for (c in 0 until w) y[r * w + c] = (40 + (c + r + n * 8) / 16 % 160).toByte()
        val uv = ByteArray(w * h / 2)
        for (r in 0 until h / 2) for (c in 0 until w / 2) { val left = c < w / 4; uv[r * w + 2 * c] = if (left) 90 else 170.toByte(); uv[r * w + 2 * c + 1] = if (left) 200.toByte() else 100 }
        return VideoFrame.nv12(w, h, y, uv, n * 33_333L)
    }

    private fun roundTrip(w: Int, h: Int, bps: Int) {
        val pictures = List(4) { picture(w, h, it) }
        val enc = assertNotNull(openLargeH264(w, h, 30, bps), "no encoder at ${w}x$h")
        val dec = assertNotNull(createVideoDecoder(CallVideoCodec.TEMPORAL_LAYERED))
        val lock = platform.Foundation.NSLock()
        val chunks = ArrayList<EncodedChunk>()
        val drained = AtomicInt(0)
        val began = TimeSource.Monotonic.markNow()
        repeat(30) { i ->
            val p = pictures[i % 4]
            enc.encode(VideoFrame.nv12(w, h, p.y, p.uv!!, i * 33_333L), i == 0 || i == 20) { lock.lock(); chunks += it; lock.unlock() }
        }
        enc.finish({}) { drained.value = 1 }
        val encoded = began.elapsedNow()
        assertEquals(1, drained.value)
        assertEquals(0, enc.inside, "nothing is left inside")
        assertEquals(30, chunks.size)
        assertEquals(listOf(0, 20), chunks.indices.filter { chunks[it].keyframe }, "keyframes only where asked for")
        enc.close()
        val then = TimeSource.Monotonic.markNow()
        var seen = 0
        for ((i, c) in chunks.withIndex()) dec.decode(c.layer, c.bytes) { f ->
            assertEquals(w to h, f.width to f.height)
            val uv = assertNotNull(f.uv, "in the hardware's own form")
            val want = pictures[i % 4]
            for (at in listOf(w * (h / 3) + w / 3, w * (h / 2) + w - 40)) assertTrue(abs((f.y[at].toInt() and 0xFF) - (want.y[at].toInt() and 0xFF)) < 24, "picture $i at $at")
            for (at in listOf(w * (h / 4) + 40, w * (h / 4) + w - 40)) assertTrue(abs((uv[at].toInt() and 0xFF) - (want.uv!![at].toInt() and 0xFF)) < 16, "colour of picture $i at $at")
            seen++
        }
        assertEquals(30, seen)
        println("[large h264] ${w}x$h: 30 pictures encoded in $encoded, decoded in ${then.elapsedNow()}, ${chunks.sumOf { it.bytes.size } / 1024} KB")
        dec.close()
    }

    @Test fun picturesOf1080LinesGoOutAndComeBack() = roundTrip(1920, 1080, 8_000_000)

    @Test fun aPhoneHeldUprightToo() = roundTrip(1080, 1920, 8_000_000)

    @Test fun picturesOf2160LinesGoOutAndComeBack() = roundTrip(3840, 2160, 20_000_000)

    /** The two ways of drawing give the same colours; a small picture is drawn as ever. */
    @Test fun aLargePictureIsDrawnFromItsPlanesInTheRightColours() {
        val f = picture(1920, 1080, 0)
        val painter = f.toPainter()
        assertTrue(painter !is androidx.compose.ui.graphics.painter.BitmapPainter, "the shader compiles")
        val image = ImageBitmap(1920, 1080)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(1920f, 1080f)) { with(painter) { draw(Size(1920f, 1080f)) } }
        val got = IntArray(1920 * 1080).also { image.readPixels(it) }
        val want = f.toArgb()
        for ((x, y) in listOf(100 to 100, 400 to 700, 1500 to 300, 1800 to 1000)) {
            val i = y * 1920 + x
            for (shift in listOf(16, 8, 0)) assertTrue(abs((got[i] shr shift and 0xFF) - (want[i] shr shift and 0xFF)) <= 12, "at $x,$y: ${got[i].toUInt().toString(16)} for ${want[i].toUInt().toString(16)}")
        }
        assertTrue(picture(640, 480, 0).toPainter() is androidx.compose.ui.graphics.painter.BitmapPainter)
    }

    /** Whether this app sends H.264 as its usual video is the owner's to decide: until then nothing of it shows outside a test. */
    @Test fun nothingIsPromisedWithoutTheSwitch() {
        assertNull(deviceShows())
        assertEquals(emptyList(), largeVideoCodecs())
        assertNull(createLargeVideoEncoder(H264, 1920, 1080, 30, 8_000_000))
    }
}
