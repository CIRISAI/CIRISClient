package ai.ciris.mobile.shared.calls.media

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.log10
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** CSD-134 §2.9 on a desktop: the shader's colours, and, where asked for, the Mac's hardware both ways. */
class LargeVideoTest {
    /** Slow ramps in brightness and colour, moved on by [n]: every colour, and nothing two pixels wide. */
    private fun ramps(w: Int, h: Int, n: Int = 0): VideoFrame = VideoFrame(
        w, h,
        ByteArray(w * h) { (16 + ((it % w + it / w + 8 * n) * 219 / (w + h)) % 219).toByte() },
        ByteArray(w * h / 4) { (20 + (it % (w / 2)) * 215 / (w / 2)).toByte() },
        ByteArray(w * h / 4) { (235 - (it / (w / 2)) * 215 / (h / 2)).toByte() },
        n * 33_333L,
    )

    private fun nv12(f: VideoFrame) = VideoFrame.nv12(f.width, f.height, f.y, ByteArray(f.u.size * 2) { if (it % 2 == 0) f.u[it / 2] else f.v[it / 2] }, 0)

    private fun Painter.drawn(w: Int, h: Int): ImageBitmap = ImageBitmap(w, h).also { image ->
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(w.toFloat(), h.toFloat())) { with(this@drawn) { draw(size) } }
    }

    @Test fun bothPlanesInTurnsComeApartAgain() {
        val f = ramps(16, 8)
        assertContentEquals(f.u, nv12(f).u)
        assertContentEquals(f.v, nv12(f).v)
        assertContentEquals(f.toArgb(), nv12(f).toArgb())
    }

    @Test fun theShaderMakesTheColoursTheBitmapHad() {
        val f = ramps(320, 180)
        val want = f.toArgb()
        for ((name, frame) in listOf("three planes" to f, "two planes" to nv12(f))) {
            assertEquals(Size(320f, 180f), PlanesPainter(frame).intrinsicSize)
            val got = PlanesPainter(frame).drawn(320, 180).toPixelMap()
            var off = 0L
            var worst = 0
            // The colour planes are smoothed between their samples, which the bitmap's are not: the edge rows differ by a ramp's step.
            for (y in 2 until 178) for (x in 2 until 318) {
                val a = want[y * 320 + x]
                val b = got[x, y]
                for ((s, c) in listOf(16 to b.red, 8 to b.green, 0 to b.blue)) {
                    val d = abs((a shr s and 0xFF) - (c * 255).toInt())
                    off += d
                    worst = maxOf(worst, d)
                }
            }
            val mean = off / (176.0 * 316 * 3)
            assertTrue(mean < 1.5 && worst <= 8, "$name: off by $mean in the mean, $worst at most")
        }
    }

    /** [made] pictures, of which one in [every] is drawn; what the last was made by. */
    private fun PictureWay.show(made: Int, every: (Boolean) -> Int): Boolean {
        var last = false
        repeat(made) { i -> last = next(counts = true); if (i % every(last) == 0) drawn(last) }
        return last
    }

    @Test fun theShaderStaysWhereItWorksAndIsFastEnough() {
        assertTrue(PlanesPainter.drawsRight(), "here")
        val said = mutableListOf<String>()
        assertTrue(PictureWay({ null }) { said += it }.show(400) { 1 })
        assertEquals(1, said.size, "said once: $said")
    }

    /** As one of two apps met it: at the opening its own pictures were made and not drawn, and it gave up the shader for the whole call. */
    @Test fun whatNobodySeesAtACallsOpeningIsNotHeldAgainstTheShader() {
        val said = mutableListOf<String>()
        val way = PictureWay({ null }) { said += it }
        repeat(500) { assertTrue(way.next(counts = false)) }
        assertEquals(emptyList(), said, "this device's own pictures decide nothing")
        repeat(PictureWay.WARM_UP) { assertTrue(way.next(counts = true)) } // the other's first ones, while the page still opens
        assertTrue(way.show(400) { 1 })
        assertTrue(said.single().contains("by the shader"), "$said")
    }

    @Test fun aShaderThatCannotIsNeverUsed() {
        val said = mutableListOf<String>()
        val way = PictureWay({ "no graphics hardware" }) { said += it }
        assertEquals(false, way.next(counts = false), "not even for the first picture")
        assertEquals(false, way.show(400) { 1 })
        assertTrue(said.single().contains("no graphics hardware"), "$said")
    }

    @Test fun aSlowShaderGivesWayToAFasterBitmapAndOnlyToAFaster() {
        assertEquals(false, PictureWay({ null }) {}.show(400) { shader -> if (shader) 4 else 2 })
        assertEquals(true, PictureWay({ null }) {}.show(400) { shader -> if (shader) 4 else 10 }, "the bitmap was slower still")
    }

    @Test fun aShaderThatFailsWhileItDrawsIsNotAskedAgain() {
        val way = PictureWay({ null }) {}
        assertTrue(way.show(100) { 1 })
        way.failed("test")
        assertEquals(false, way.show(400) { 1 })
    }

    @Test fun todaysPicturesAreDrawnAsBefore() {
        assertTrue(ramps(1280, 720).toPainter() is androidx.compose.ui.graphics.painter.BitmapPainter)
        assertTrue(ramps(640, 480).toPainter() is androidx.compose.ui.graphics.painter.BitmapPainter)
    }

    /** macOS answers, and the same as its own `pmset` says of the battery. */
    @Test fun aMacSaysWhetherItRunsOnItsBattery() {
        if (!System.getProperty("os.name").orEmpty().startsWith("Mac")) return
        val said = ProcessBuilder("pmset", "-g", "batt").start().inputStream.bufferedReader().readText()
        assertEquals("'Battery Power'" in said, macPower()?.onBattery, said)
    }

    @Test fun offUnlessATestTurnsItOn() {
        if (System.getenv("CIRIS_TEST_APPLE_H264") == "1") return
        assertEquals(emptyList(), largeVideoCodecs())
        assertEquals(null, createLargeVideoEncoder(H264, 1920, 1080, 30, 8_000_000))
        assertEquals(null, limitsInTest(null))
    }

    /** The Mac's own hardware, there and back, with the switch passed by: run with `CIRIS_APPLE_H264_TEST=1` on a Mac. */
    @Test fun theMacsHardwareThereAndBack() {
        if (System.getenv("CIRIS_APPLE_H264_TEST") != "1") return
        for ((w, h) in listOf(640 to 480, 1920 to 1080, 3840 to 2160)) {
            val enc = AppleVideoEncoder(w, h, 30, 20_000_000)
            val dec = AppleVideoDecoder()
            val chunks = java.util.Collections.synchronizedList(mutableListOf<EncodedChunk>())
            val frames = List(20) { ramps(w, h, it) }
            frames.forEachIndexed { i, f -> enc.encode(f, i == 0 || i == 10) { chunks += it }; Thread.sleep(33) }
            var drained = false
            enc.finish({ chunks += it }) { drained = true }
            assertTrue(drained)
            assertEquals(20, chunks.size)
            assertEquals(0, enc.inside)
            assertEquals(listOf(0, 10), chunks.indices.filter { chunks[it].keyframe })
            assertTrue(chunks.all { it.keyframe == Keyframes.isKeyframe(CallVideoCodec.TEMPORAL_LAYERED, it.bytes) })
            var n = 0
            for (c in chunks) dec.decode(c.layer, c.bytes) { got ->
                assertEquals("${w}x$h", "${got.width}x${got.height}")
                assertTrue(got.uv != null, "by hardware")
                val f = frames[n++]
                for ((name, a, b) in listOf(Triple("y", f.y, got.y), Triple("u", f.u, got.u), Triple("v", f.v, got.v))) {
                    var sum = 0.0
                    for (i in a.indices) { val d = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF); sum += d * d }
                    val psnr = 10 * log10(255.0 * 255.0 / (sum / a.size).coerceAtLeast(1e-6))
                    assertTrue(psnr > 34, "${w}x$h picture $n, $name: $psnr dB")
                }
            }
            assertEquals(20, n)
            enc.close()
            enc.close()
            enc.encode(frames[0], true) { error("closed") }
            dec.close()
        }
    }
}
