package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.OutgoingFrame
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Every size a camera or a share hands over, through a sending [CallVideo], this
 * desktop's real encoder (SVT-AV1) and decoder (dav1d), into a receiving
 * [CallVideo]: what the receiver decoded is the rule's size, upright, every
 * picture in order with none repeated, from the first frame.
 *
 * The picture carries its own proof: four corners of four brightnesses (so a
 * picture that arrives turned or flipped is seen) and a band across the middle
 * with one bright slot of thirty, the frame's number (so a picture that froze,
 * or went back, is seen).
 *
 * This is the path short of the node, which carries encoded frames and does not
 * look inside them. Two desktops on two nodes are `testing/gate/call_matrix.py`'s.
 */
class VideoSizesThroughTheCallTest {
    private val stream = ByteArray(32) { 7 }

    /** The upright picture number [i] at [w]x[h]. */
    private fun marked(w: Int, h: Int, i: Int): VideoFrame {
        val y = ByteArray(w * h)
        for (r in 0 until h) for (c in 0 until w) y[r * w + c] = (96 + 48 * c / w).toByte()
        fun block(c0: Int, r0: Int, cw: Int, rh: Int, v: Int) {
            for (r in r0 until r0 + rh) for (c in c0 until c0 + cw) y[r * w + c] = v.toByte()
        }
        val bw = w / 6; val bh = h / 6
        block(0, 0, bw, bh, TL); block(w - bw, 0, bw, bh, TR)
        block(0, h - bh, bw, bh, BL); block(w - bw, h - bh, bw, bh, BR)
        // The frame's number: a dark band across the middle with one bright slot of thirty.
        block(0, h * 3 / 8, w, h / 4, DARK)
        val n = i % COUNT_WRAP
        block(n * w / COUNT_WRAP, h * 3 / 8, (n + 1) * w / COUNT_WRAP - n * w / COUNT_WRAP, h / 4, BRIGHT)
        return VideoFrame(w, h, y, ByteArray(w * h / 4) { 128.toByte() }, ByteArray(w * h / 4) { 128.toByte() }, i * 66_666L)
    }

    /** What a source whose pictures need turning [rotation] hands over: the upright picture turned back, and saying so. */
    private fun captured(w: Int, h: Int, rotation: Int, i: Int): VideoFrame {
        val (uw, uh) = if (rotation % 180 != 0) h to w else w to h
        val f = marked(uw, uh, i).turned((360 - rotation) % 360)
        check(f.width == w && f.height == h)
        return VideoFrame(f.width, f.height, f.y, f.u, f.v, f.timestampUs, rotation)
    }

    private fun mean(f: VideoFrame, c0: Int, r0: Int, cw: Int, rh: Int): Int {
        var s = 0L
        for (r in r0 until r0 + rh) for (c in c0 until c0 + cw) s += f.y[r * f.width + c].toInt() and 0xFF
        return (s / (cw * rh)).toInt()
    }

    /** The four corners as decoded, inset so the block's edge is not in it. */
    private fun corners(f: VideoFrame): List<Int> {
        val bw = f.width / 12; val bh = f.height / 12
        return listOf(
            mean(f, bw / 2, bh / 2, bw, bh), mean(f, f.width - bw * 3 / 2, bh / 2, bw, bh),
            mean(f, bw / 2, f.height - bh * 3 / 2, bw, bh), mean(f, f.width - bw * 3 / 2, f.height - bh * 3 / 2, bw, bh),
        )
    }

    /** Which slot of the band is the bright one. */
    private fun number(f: VideoFrame): Int = (0 until COUNT_WRAP).maxByOrNull { n ->
        val c0 = n * f.width / COUNT_WRAP
        val cw = ((n + 1) * f.width / COUNT_WRAP - c0).coerceAtLeast(1)
        mean(f, c0, f.height * 7 / 16, cw, f.height / 8)
    }!!

    private class Handed(override val kind: VideoKind) : VideoSource {
        var deliver: (VideoFrame) -> Unit = {}
        override fun start(onFrame: (VideoFrame) -> Unit) { deliver = onFrame }
        override fun stop() {}
    }

    private object NoTransport : ai.ciris.mobile.shared.calls.CallTransport {
        override suspend fun join(room: String, video: Boolean) = error("not used")
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String) = error("not used")
    }

    private fun session() = ai.ciris.mobile.shared.calls.CallSession("r", NoTransport, kotlinx.coroutines.GlobalScope)

    /** A sender and a receiver joined by a list instead of a node. */
    private inner class Call(kind: VideoKind, private val fps: Int, private val bitrate: Int, keyframeOnCut: Boolean = true, first: Pair<Int, Int> = 640 to 480) {
        val source = Handed(kind)
        val sent = mutableListOf<OutgoingFrame>()
        val decoded = mutableListOf<VideoFrame>()
        val decoders = mutableListOf<VideoDecoder>()
        val encoders = mutableListOf<VideoEncoder>()
        private fun open(w: Int, h: Int) = createDesktopVideoEncoder(DesktopVideoCodec.AV1, w, h, fps, bitrate)?.also { encoders += it }
        val encoder = ResizingVideoEncoder(first.first, first.second, assertNotNull(open(first.first, first.second), "libsvtav1")) { w, h -> open(w, h) }
        val receiver = CallVideo(
            session = session(), source = null, encoder = null, scope = kotlinx.coroutines.GlobalScope,
            render = { _, _, f -> decoded += f },
            newDecoder = { c -> createVideoDecoder(c)?.also { decoders += it } },
        )
        private var seq = 0u
        val sender = CallVideo(
            session = session(), source = source, encoder = encoder, scope = kotlinx.coroutines.GlobalScope,
            render = { _, _, _ -> }, receive = false, keyframeOnCut = keyframeOnCut,
            publish = { f -> sent += f; receiver.receive("ada", stream, f.codecId, f.layer, f.payload, seq++); true },
        ).also { it.start() }

        /** What the encoder still holds comes out, as it would with the next frames of a call. */
        fun drain() {
            (encoders.last() as? FfmpegVideoEncoder)?.flush { c -> receiver.receive("ada", stream, encoder.codecId, c.layer, c.bytes, seq++) }
        }
        fun refused() = decoders.sumOf { (it as FfmpegVideoDecoder).refused }
        fun close() { encoder.close(); receiver.stop() }
    }

    private data class Case(val w: Int, val h: Int, val rotation: Int, val kind: VideoKind)

    @Test fun everySizeArrivesAtTheRulesSizeUprightAndInOrder() {
        if (!Ffmpeg.loaded) return println("[sizes] skipped: ${Ffmpeg.error}")
        val cases = listOf(
            Case(640, 480, 0, VideoKind.CAMERA), Case(1280, 720, 0, VideoKind.CAMERA), Case(1920, 1080, 0, VideoKind.CAMERA),
            Case(480, 640, 0, VideoKind.CAMERA), Case(720, 1280, 0, VideoKind.CAMERA),
            Case(854, 480, 0, VideoKind.CAMERA), Case(322, 182, 0, VideoKind.CAMERA),
            Case(640, 480, 90, VideoKind.CAMERA), Case(1280, 720, 270, VideoKind.CAMERA), Case(640, 480, 180, VideoKind.CAMERA),
            Case(1920, 1080, 0, VideoKind.SCREEN), Case(2560, 1600, 0, VideoKind.SCREEN), Case(1080, 2400, 0, VideoKind.SCREEN),
            Case(1366, 768, 0, VideoKind.WINDOW), Case(802, 602, 0, VideoKind.WINDOW),
        )
        for (case in cases) {
            val camera = case.kind == VideoKind.CAMERA
            val want = VideoSizing.sentSize(case.w, case.h, case.rotation, VideoBox.of(case.kind))
            val call = Call(case.kind, if (camera) 15 else 5, if (camera) 400_000 else 800_000)
            val n = 24
            var firstAfter = -1
            var firstMs = -1.0
            val t0 = System.nanoTime()
            for (i in 0 until n) {
                call.source.deliver(captured(case.w, case.h, case.rotation, i))
                if (firstAfter < 0 && call.decoded.isNotEmpty()) { firstAfter = i + 1; firstMs = (System.nanoTime() - t0) / 1e6 }
            }
            call.drain()
            val what = "${case.kind.name.lowercase()} ${case.w}x${case.h} turned ${case.rotation}"
            val sizes = call.decoded.map { "${it.width}x${it.height}" }.distinct()
            val numbers = call.decoded.map { number(it) }
            val c = corners(call.decoded.last())
            println(
                "[sizes] $what -> decoded $sizes (rule $want), ${call.decoded.size} of $n pictures, first after $firstAfter frame(s) " +
                    "and ${"%.0f".format(firstMs)} ms, corners $c, numbers ${numbers.first()}..${numbers.last()}, refused ${call.refused()}",
            )
            assertEquals(listOf(want.toString()), sizes, "$what: the decoded size is the rule's")
            assertEquals(0L, call.refused(), "$what: no chunk refused")
            assertEquals(n, call.decoded.size, "$what: a picture for every frame")
            assertEquals(List(n) { it }, numbers, "$what: every picture once, in order (none frozen, none out of turn)")
            for (f in call.decoded) {
                val k = corners(f)
                assertTrue(
                    abs(k[0] - TL) < 25 && abs(k[1] - TR) < 25 && abs(k[2] - BL) < 25 && abs(k[3] - BR) < 25,
                    "$what: upright, corners top-left, top-right, bottom-left, bottom-right are $k, sent ${listOf(TL, TR, BL, BR)}",
                )
            }
            // The encoder holds two frames at camera sizes and three at 1280 wide (FFmpeg's
            // wrapper asks SVT-AV1 for output only when it hands it a frame): at a share's five
            // frames a second that is 600 ms before the first picture, and behind every one after.
            assertTrue(firstAfter in 1..4, "$what: the first picture is decoded within four frames of the first sent: $firstAfter")
            call.close()
        }
    }

    /**
     * The size changes while the call runs: a phone turned over, a camera that
     * renegotiates, a window dragged larger. The receiver's picture follows at the
     * next frame, starts on a keyframe, and never shows the old size again.
     */
    @Test fun aSizeChangeMidCallIsFollowedAtOnce() {
        if (!Ffmpeg.loaded) return println("[sizes] skipped: ${Ffmpeg.error}")
        val steps = listOf(Triple(640, 480, 0), Triple(640, 480, 90), Triple(1280, 720, 0), Triple(1280, 720, 270), Triple(480, 640, 0), Triple(320, 180, 0))
        val per = 12
        val call = Call(VideoKind.CAMERA, 15, 400_000)
        val keyAt = mutableListOf<Int>()
        var i = 0
        for ((w, h, r) in steps) repeat(per) {
            val before = call.sent.size
            call.source.deliver(captured(w, h, r, i))
            if (call.sent.size > before && Keyframes.isKeyframe(call.sent.last().codecId, call.sent.last().payload)) keyAt += call.sent.size - 1
            i++
        }
        call.drain()
        val want = steps.map { (w, h, r) -> VideoSizing.sentSize(w, h, r, VideoBox.CAMERA).toString() }
        val runs = mutableListOf<Pair<String, MutableList<Int>>>()
        for (f in call.decoded) {
            val s = "${f.width}x${f.height}"
            if (runs.isEmpty() || runs.last().first != s) runs += s to mutableListOf()
            runs.last().second += number(f)
        }
        println("[sizes] mid-call: sent ${steps.size * per} frames in ${steps.size} sizes; decoded " + runs.joinToString { "${it.first} x${it.second.size}" } +
            "; refused ${call.refused()}; size changes ${call.sender.sendStats.sizeChanges}")
        assertEquals(want, runs.map { it.first }, "each size once, in the order sent: no picture of an old size after a new one")
        assertEquals(0L, call.refused(), "no chunk refused")
        val lost = mutableListOf<Int>()
        runs.forEachIndexed { k, (size, numbers) ->
            // In order within a size and all of them that size's own frames.
            val own = (k * per until (k + 1) * per).map { it % COUNT_WRAP }
            val from = own.indexOf(numbers.first())
            assertTrue(from >= 0, "$size starts on one of its own frames: ${numbers.first()} of $own")
            assertEquals(own.drop(from).take(numbers.size), numbers, "$size: every picture once, in order")
            lost += per - numbers.size
        }
        println("[sizes] mid-call: frames not shown at each change: $lost")
        assertTrue(lost.all { it == 0 }, "no frame is lost at a change (the old encoder's held frames are sent first): $lost")
        for (f in call.decoded) {
            val k = corners(f)
            assertTrue(abs(k[0] - TL) < 25 && abs(k[1] - TR) < 25 && abs(k[2] - BL) < 25 && abs(k[3] - BR) < 25, "upright at ${f.width}x${f.height}: $k")
        }
        assertEquals((steps.size - 1).toLong(), call.sender.sendStats.sizeChanges - 1, "the sender counted each change")
        call.close()
    }

    /**
     * CIRISClient#399. A hard cut, red to blue, with no keyframe at it: this
     * encoder's stream decodes to the old picture and the new one in turns until
     * the next keyframe. With the cut made a keyframe, every picture after it is
     * the new one. Both are run; the first is printed and the second asserted.
     */
    @Test fun afterAHardCutEveryPictureIsTheNewOne() {
        if (!Ffmpeg.loaded) return println("[sizes] skipped: ${Ffmpeg.error}")
        fun flat(y: Int, u: Int, v: Int, i: Int) =
            VideoFrame(320, 180, ByteArray(320 * 180) { y.toByte() }, ByteArray(160 * 90) { u.toByte() }, ByteArray(160 * 90) { v.toByte() }, i * 66_666L)
        fun run(keyframeOnCut: Boolean): String {
            val call = Call(VideoKind.CAMERA, 15, 400_000, keyframeOnCut, first = 320 to 180)
            repeat(30) { i -> call.source.deliver(if (i < 15) flat(81, 90, 240, i) else flat(41, 240, 110, i)) }
            call.drain()
            assertEquals(0L, call.refused())
            return call.decoded.joinToString("") { f ->
                val v = f.v[(f.height / 4) * (f.width / 2) + f.width / 4].toInt() and 0xFF
                val u = f.u[(f.height / 4) * (f.width / 2) + f.width / 4].toInt() and 0xFF
                if (v > 200 && u < 130) "R" else if (u > 200 && v < 150) "B" else "?"
            }.also { call.close() }
        }
        val without = run(keyframeOnCut = false)
        val with = run(keyframeOnCut = true)
        println("[sizes] hard cut, sent ${"R".repeat(15)}${"B".repeat(15)}")
        println("[sizes]   no keyframe at the cut: $without")
        println("[sizes]   keyframe at the cut:    $with")
        assertEquals("R".repeat(15) + "B".repeat(15), with, "with a keyframe at the cut, every picture after it is the new one")
    }

    /**
     * The desktop's real capture path (an FFmpeg input, its decoder, swscale) on
     * sizes no camera here has: a BMP file read in a loop stands in for the device,
     * BMP being what Windows screen capture delivers. Odd sizes too, which a
     * [VideoFrame] cannot even hold.
     */
    @Test fun theCapturePathScalesByTheRule() {
        if (!Ffmpeg.loaded) return println("[sizes] skipped: ${Ffmpeg.error}")
        val dir = java.nio.file.Files.createTempDirectory("ciris-capture-sizes").toFile()
        try {
            val rows = listOf(
                Triple(1920, 1080, VideoKind.CAMERA), Triple(1279, 719, VideoKind.CAMERA), Triple(720, 1280, VideoKind.CAMERA),
                Triple(641, 481, VideoKind.CAMERA),
                Triple(1279, 719, VideoKind.SCREEN), Triple(2560, 1600, VideoKind.SCREEN), Triple(1081, 1921, VideoKind.WINDOW),
                Triple(801, 601, VideoKind.WINDOW),
            )
            for ((w, h, kind) in rows) {
                // Left half white, right half black, a red bar along the top: enough to see it was not turned or cropped.
                val img = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_3BYTE_BGR)
                for (r in 0 until h) for (c in 0 until w) img.setRGB(c, r, if (r < h / 8) 0xFF0000 else if (c < w / 2) 0xFFFFFF else 0x000000)
                val file = java.io.File(dir, "${kind.name}-${w}x$h.bmp")
                javax.imageio.ImageIO.write(img, "bmp", file)
                val src = FfmpegCaptureSource(kind, "image2", file.absolutePath, listOf(mapOf("loop" to "1", "framerate" to "30")), 15)
                assertTrue(src.open(), "a ${w}x$h BMP opens as a capture device: ${src.failure}")
                val got = CopyOnWriteArrayList<VideoFrame>()
                val three = CountDownLatch(3)
                src.start { got += it; three.countDown() }
                assertTrue(three.await(10, TimeUnit.SECONDS), "three frames from a ${w}x$h source within ten seconds: ${got.size}")
                src.stop()
                val want = VideoSizing.sentSize(w, h, 0, VideoBox.of(kind))
                val sizes = got.map { "${it.width}x${it.height}" }.distinct()
                val f = got.first()
                val left = mean(f, f.width / 8, f.height / 2, f.width / 8, f.height / 8)
                val right = mean(f, f.width * 6 / 8, f.height / 2, f.width / 8, f.height / 8)
                val bar = f.v[(f.height / 32) * (f.width / 2) + f.width / 4].toInt() and 0xFF
                println("[sizes] capture ${kind.name.lowercase()} ${w}x$h -> $sizes (rule $want); left $left, right $right, top bar V $bar")
                assertEquals(listOf(want.toString()), sizes, "capture ${w}x$h")
                assertTrue(left > 200 && right < 40 && bar > 200, "the picture as it was: white left, black right, red on top")
                // A frame the capture made is one the call leaves alone.
                assertTrue(got.all { it.sentWithin(VideoBox.of(kind)) === it })
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    /**
     * The other face of CIRISClient#399, and the commoner one on a shared screen:
     * part of the picture changes flat colour (a window opens, a pane changes) and
     * the rest stays. Without a keyframe the change is never shown at all, until
     * the next keyframe two seconds on. Both are run; the first is printed.
     */
    @Test fun aFlatChangeInPartOfASharedScreenArrives() {
        if (!Ffmpeg.loaded) return println("[sizes] skipped: ${Ffmpeg.error}")
        val w = 640; val h = 360
        // The left [percent] of the picture is one flat colour, then another; the rest is a still pattern.
        fun pic(percent: Int, second: Boolean, i: Int): VideoFrame {
            val y = ByteArray(w * h); val u = ByteArray(w * h / 4) { 128.toByte() }; val v = ByteArray(w * h / 4) { 128.toByte() }
            val edge = w * percent / 100
            for (r in 0 until h) for (c in 0 until w) y[r * w + c] = if (c >= edge) (100 + ((c / 8 + r / 8) % 2) * 40).toByte() else (if (second) 41 else 81).toByte()
            for (r in 0 until h / 2) for (c in 0 until edge / 2) {
                u[r * (w / 2) + c] = (if (second) 240 else 90).toByte(); v[r * (w / 2) + c] = (if (second) 110 else 240).toByte()
            }
            return VideoFrame(w, h, y, u, v, i * 66_666L)
        }
        fun run(percent: Int, keyframeOnCut: Boolean): String {
            val call = Call(VideoKind.SCREEN, 5, 800_000, keyframeOnCut, first = w to h)
            repeat(30) { i -> call.source.deliver(pic(percent, i >= 15, i)) }
            call.drain()
            assertEquals(0L, call.refused())
            val at = (h / 4) * (w / 2) + w * percent / 400
            return call.decoded.joinToString("") { f -> if ((f.v[at].toInt() and 0xFF) > 175) "A" else "B" }.also { call.close() }
        }
        for (percent in listOf(60, 25, 12)) {
            val without = run(percent, keyframeOnCut = false)
            val with = run(percent, keyframeOnCut = true)
            println("[sizes] $percent% of a shared screen changes flat colour at frame 15: no keyframe $without, keyframe $with")
            assertEquals("A".repeat(15) + "B".repeat(15), with, "$percent% of the screen: the change is shown from the frame it happened")
        }
    }

    private companion object {
        const val TL = 235; const val TR = 20; const val BL = 70; const val BR = 180
        const val DARK = 30; const val BRIGHT = 220; const val COUNT_WRAP = 30
    }
}
