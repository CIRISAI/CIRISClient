package ai.ciris.mobile.shared.calls.media

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The size a call sends a picture at ([VideoSizing]): the rule as a table, its
 * properties over every size, and [CallVideo] keeping it whatever a source
 * hands over.
 *
 * What each platform did BEFORE the rule, for the same inputs (read from the
 * code at d8d2dc84, not run):
 *
 *   input                desktop    Android         iOS            browser    supplied clip
 *   camera 1280x720      640x360    1280x720 (1)    480x640 (2)    640x360    640x360
 *   camera 1920x1080     640x360    as delivered    480x640 (2)    640x360    640x360
 *   camera 480x640       360x480    as delivered    480x640        360x480    360x480
 *   camera 720x1280      270x480    as delivered    480x640        270x480    270x480
 *   camera 1279x719      640x358    (never odd)     (never odd)    640x358    refused
 *   phone turned over    n/a        sideways (3)    sideways (3)   by browser n/a
 *   share 1920x1080      1280x720   n/a             960x540        1280x720   1280x720
 *   share 2560x1600      1280x800   n/a             n/a            1152x720   1152x720
 *   share 1080x2400      n/a        1072x2400 (4)   n/a            324x720    324x720
 *   share 1170x2532      n/a        n/a             390x844        332x720    332x720
 *   share 1279x719       1278x718   n/a             n/a            1278x718   refused
 *
 *   (1) no limit at all: whatever size the camera's stream configuration gave.
 *   (2) the capture connection was fixed to portrait at the 640x480 preset.
 *   (3) the turn was worked out once, when the camera started.
 *   (4) only the width was limited, and each side rounded down to 16 by itself.
 */
class VideoSizeTest {
    private fun sent(w: Int, h: Int, rotation: Int, box: VideoBox) = VideoSizing.sentSize(w, h, rotation, box).toString()

    @Test fun theCameraTable() {
        val rows = listOf(
            // width, height, rotation -> sent
            Triple(640, 480, 0) to "640x480",
            Triple(1280, 720, 0) to "640x360",
            Triple(1920, 1080, 0) to "640x360",
            Triple(480, 640, 0) to "480x640",
            Triple(720, 1280, 0) to "360x640",
            Triple(1080, 1920, 0) to "360x640",
            Triple(1279, 719, 0) to "640x360",
            Triple(854, 480, 0) to "640x360", // no multiple of 16
            Triple(1366, 768, 0) to "640x360",
            Triple(1000, 1000, 0) to "480x480",
            Triple(320, 180, 0) to "320x180", // never made larger
            Triple(176, 144, 0) to "176x144",
            Triple(2, 2, 0) to "2x2",
            Triple(4000, 100, 0) to "640x16",
            Triple(100, 4000, 0) to "16x640",
            Triple(3000, 2, 0) to "640x2",
            // A phone's sensor is landscape; held upright its picture is turned first.
            Triple(640, 480, 90) to "480x640",
            Triple(640, 480, 270) to "480x640",
            Triple(640, 480, 180) to "640x480",
            Triple(1920, 1080, 90) to "360x640",
            Triple(1280, 720, 270) to "360x640",
            Triple(480, 640, 90) to "640x480",
        )
        for ((input, want) in rows) {
            val (w, h, r) = input
            assertEquals(want, sent(w, h, r, VideoBox.CAMERA), "camera ${w}x$h turned $r")
        }
    }

    @Test fun theShareTable() {
        val rows = listOf(
            Triple(1920, 1080, 0) to "1280x720",
            Triple(2560, 1440, 0) to "1280x720",
            Triple(3840, 2160, 0) to "1280x720",
            Triple(2560, 1600, 0) to "1280x800",
            Triple(1920, 1200, 0) to "1280x800",
            Triple(1366, 768, 0) to "1280x720",
            Triple(1280, 720, 0) to "1280x720",
            Triple(1279, 719, 0) to "1278x718", // the odd pixel only
            Triple(801, 601, 0) to "800x600",
            Triple(800, 600, 0) to "800x600", // a small window is sent small
            Triple(1080, 2400, 0) to "576x1280", // a phone's screen
            Triple(1440, 3200, 0) to "576x1280",
            Triple(1170, 2532, 0) to "592x1280",
            Triple(1024, 1366, 0) to "960x1280", // a tablet held upright
            Triple(1081, 1921, 0) to "720x1280",
            Triple(2400, 1080, 90) to "576x1280",
            Triple(3440, 1440, 0) to "1280x536", // an ultrawide monitor
        )
        for ((input, want) in rows) {
            val (w, h, r) = input
            assertEquals(want, sent(w, h, r, VideoBox.SHARE), "share ${w}x$h turned $r")
        }
    }

    /** Over every size up to 2600 in steps that hit odd and even: the rule's five promises. */
    @Test fun everySizeKeepsTheRule() {
        var checked = 0
        for (box in listOf(VideoBox.CAMERA, VideoBox.SHARE, VideoBox(320, 240))) {
            for (w in (1..2600 step 7) + listOf(640, 1280, 1920, 1279)) for (h in (1..2600 step 11) + listOf(480, 720, 1080, 719)) {
                for (r in listOf(0, 90)) {
                    val s = VideoSizing.sentSize(w, h, r, box)
                    val (uw, uh) = if (r == 90) h to w else w to h
                    val what = "${w}x$h turned $r in $box gives $s"
                    assertTrue(s.width % 2 == 0 && s.height % 2 == 0 && s.width >= 2 && s.height >= 2, "even: $what")
                    assertTrue(maxOf(s.width, s.height) <= box.longSide && minOf(s.width, s.height) <= box.shortSide, "inside the box: $what")
                    // Never larger than it came (a side of 1 cannot be even and is sent as 2).
                    assertTrue(s.width <= maxOf(2, uw) && s.height <= maxOf(2, uh), "never larger: $what")
                    // The picture keeps the way it lies.
                    if (uw > uh + 1) assertTrue(s.width >= s.height, "orientation: $what")
                    if (uh > uw + 1) assertTrue(s.height >= s.width, "orientation: $what")
                    // The shape, to the pixel: each side within one of the exact scaled size.
                    val wide = uw >= uh
                    val scale = minOf(1.0, (if (wide) box.longSide else box.shortSide).toDouble() / uw, (if (wide) box.shortSide else box.longSide).toDouble() / uh)
                    assertTrue(abs(s.width - uw * scale) <= 1.0 || s.width == 2, "shape, width: $what")
                    assertTrue(abs(s.height - uh * scale) <= 1.0 || s.height == 2, "shape, height: $what")
                    // The largest: one side is at its limit, the box's or the picture's own.
                    val full = s.width >= minOf(uw, if (wide) box.longSide else box.shortSide) - 1 ||
                        s.height >= minOf(uh, if (wide) box.shortSide else box.longSide) - 1
                    assertTrue(full, "the largest that fits: $what")
                    checked++
                }
            }
        }
        assertTrue(checked > 500_000, "sizes checked: $checked")
    }

    @Test fun aSizeTheRuleGaveIsLeftAlone() {
        for (box in listOf(VideoBox.CAMERA, VideoBox.SHARE)) for (w in 1..2000 step 13) for (h in 1..2000 step 17) {
            val once = VideoSizing.sentSize(w, h, 0, box)
            assertEquals(once, VideoSizing.sentSize(once.width, once.height, 0, box), "${w}x$h")
        }
    }

    @Test fun anyAngleIsAQuarterTurn() {
        assertEquals(listOf(0, 90, 180, 270, 0, 270, 90, 0, 90), listOf(0, 90, 180, 270, 360, -90, 450, 44, 46).map { VideoSizing.quarterTurns(it) })
    }

    /** A phone turned through all four ways of holding it, front camera and back. */
    @Test fun aPhoneCameraIsTurnedForTheWayItIsHeldNow() {
        // sensor, display, front -> turn
        val rows = listOf(
            Triple(270, 0, true) to 270, Triple(270, 90, true) to 0, Triple(270, 180, true) to 90, Triple(270, 270, true) to 180,
            Triple(90, 0, false) to 90, Triple(90, 90, false) to 0, Triple(90, 180, false) to 270, Triple(90, 270, false) to 180,
            Triple(0, 0, false) to 0, Triple(0, 90, false) to 270, // a tablet whose sensor is the natural way up
        )
        for ((input, want) in rows) assertEquals(want, VideoSizing.cameraTurn(input.first, input.second, input.third), "$input")
        // Held upright the 640x480 sensor picture is sent 480x640; on its side, 640x480: the size changes, so a keyframe.
        assertEquals("480x640", sent(640, 480, VideoSizing.cameraTurn(270, 0, true), VideoBox.CAMERA))
        assertEquals("640x480", sent(640, 480, VideoSizing.cameraTurn(270, 90, true), VideoBox.CAMERA))
    }

    /** A 4x2 picture whose every pixel is its own number, chroma too. */
    private fun numbered(rotation: Int = 0) = VideoFrame(
        4, 2, ByteArray(8) { (10 + it).toByte() }, byteArrayOf(50, 51), byteArrayOf(60, 61), 7, rotation,
    )

    @Test fun turningMovesEveryPixelClockwise() {
        val f = numbered()
        // 10 11 12 13      14 10
        // 14 15 16 17  ->  15 11
        //                  16 12
        //                  17 13
        val q = f.turned(90)
        assertEquals(2 to 4, q.width to q.height)
        assertEquals(listOf(14, 10, 15, 11, 16, 12, 17, 13), q.y.map { it.toInt() })
        assertEquals(listOf(50, 51), q.u.map { it.toInt() })
        assertEquals(listOf(17, 16, 15, 14, 13, 12, 11, 10), f.turned(180).y.map { it.toInt() })
        assertEquals(listOf(51, 50), f.turned(180).u.map { it.toInt() })
        assertEquals(listOf(13, 17, 12, 16, 11, 15, 10, 14), f.turned(270).y.map { it.toInt() })
        assertEquals(listOf(51, 50), f.turned(270).v.map { it - 10 })
        // Four quarter turns, or one each way, is the picture again.
        assertEquals(f.y.toList(), f.turned(90).turned(90).turned(90).turned(90).y.toList())
        assertEquals(f.y.toList(), f.turned(90).turned(270).y.toList())
        assertEquals(f.u.toList(), f.turned(270).turned(90).u.toList())
        assertEquals(7, q.timestampUs)
        assertSame(f, f.turned(0))
    }

    @Test fun whatIsSentIsUprightAndSaysSo() {
        val sideways = numbered(rotation = 90)
        val sent = sideways.sentWithin(VideoBox.CAMERA)
        assertEquals(0, sent.rotation, "nothing is left for a receiver to turn")
        assertEquals(2 to 4, sent.width to sent.height)
        assertEquals(numbered().turned(90).y.toList(), sent.y.toList())
        // A picture that already keeps the rule is the same object: no copy per frame.
        val fine = VideoFrame(640, 480, ByteArray(640 * 480), ByteArray(320 * 240), ByteArray(320 * 240), 0)
        assertSame(fine, fine.sentWithin(VideoBox.CAMERA))
        val large = VideoFrame(1920, 1080, ByteArray(1920 * 1080) { 90 }, ByteArray(960 * 540) { 100 }, ByteArray(960 * 540) { 110 }, 5)
        val small = large.sentWithin(VideoBox.CAMERA)
        assertEquals(640 to 360, small.width to small.height)
        assertTrue(small.y.all { it.toInt() == 90 } && small.u.all { it.toInt() == 100 } && small.v.all { it.toInt() == 110 }, "a flat colour stays that colour")
        assertEquals(5, small.timestampUs)
    }

    @Test fun aSmallerPictureIsTheMeanOfTheLargerOne() {
        // Columns of 0 and 200: every other pixel would give 0 or 200, the mean gives 100.
        val stripes = VideoFrame(8, 4, ByteArray(32) { if (it % 2 == 0) 0 else 200.toByte() }, ByteArray(8) { 128.toByte() }, ByteArray(8) { 128.toByte() }, 0)
        val half = stripes.resampled(4, 2)
        assertTrue(half.y.all { (it.toInt() and 0xFF) == 100 }, half.y.joinToString())
        // Not a whole-number step: 6 columns from 8 still covers every old pixel's neighbourhood.
        val odd = stripes.resampled(6, 2)
        assertTrue(odd.y.all { (it.toInt() and 0xFF) in 0..200 })
        assertSame(stripes, stripes.resampled(8, 4))
    }

    // ---- hard cuts

    private fun flat(w: Int, h: Int, y: Int, u: Int, v: Int, t: Long) =
        VideoFrame(w, h, ByteArray(w * h) { y.toByte() }, ByteArray(w * h / 4) { u.toByte() }, ByteArray(w * h / 4) { v.toByte() }, t)

    @Test fun movementIsNotACutAndANewPictureIs() {
        val cuts = SceneCut()
        val pattern = TestPatternSource(kotlinx.coroutines.GlobalScope)
        assertEquals(0, List(90) { pattern.nextFrame() }.count { cuts.isCut(it) }, "the moving test pattern, six seconds of it")
        // A person: a bright shape a sixth of the picture wide, moving a quarter of its width a
        // frame, and jumping back to the other side when it gets there (nobody moves faster).
        val person = SceneCut()
        val moving = List(60) { i ->
            val w = 320; val h = 240
            val y = ByteArray(w * h) { 60 }
            val x0 = (20 + i * 13) % (w - 54)
            for (r in 60 until 200) for (c in x0 until x0 + 54) y[r * w + c] = 180.toByte()
            VideoFrame(w, h, y, ByteArray(w * h / 4) { 128.toByte() }, ByteArray(w * h / 4) { 128.toByte() }, i * 66_666L)
        }
        assertEquals(0, moving.count { person.isCut(it) }, "a person moving fast")
        // A slide changes: red to blue (the same brightness, near enough: colour alone is a cut).
        val slides = SceneCut()
        val seen = List(30) { i -> slides.isCut(if (i < 15) flat(320, 180, 81, 90, 240, i * 66_666L) else flat(320, 180, 41, 240, 110, i * 66_666L)) }
        assertEquals(listOf(15), seen.indices.filter { seen[it] }, "one cut, at the change")
        // White text page to a dark one.
        val pages = SceneCut()
        assertEquals(listOf(false, true), listOf(flat(64, 36, 235, 128, 128, 0), flat(64, 36, 30, 128, 128, 66_666)).map { pages.isCut(it) })
    }

    /** A screen is flat, so less of it changing is a cut; what does not change its cells' means is not. */
    @Test fun aShareCutsOnATenthOfThePicture() {
        fun screen(i: Int, paneLuma: Int, small: Boolean = false, scroll: Int = 0): VideoFrame {
            val w = 640; val h = 360
            // Lines of text on white, scrolled by [scroll] rows; a pane a quarter of the picture
            // wide on the left; and, when [small], a dark box a fiftieth of the picture.
            val y = ByteArray(w * h) { k -> val r = k / w + scroll; val c = k % w; if (r % 12 < 3 && (c / 7) % 5 != 0) 40 else 235.toByte() }
            if (paneLuma >= 0) for (r in 0 until h) for (c in 0 until w / 4) y[r * w + c] = paneLuma.toByte()
            if (small) for (r in 100 until 150) for (c in 400 until 490) y[r * w + c] = 20
            return VideoFrame(w, h, y, ByteArray(w * h / 4) { 128.toByte() }, ByteArray(w * h / 4) { 128.toByte() }, i * 200_000L)
        }
        val share = SceneCut.of(VideoKind.WINDOW)
        val seen = listOf(
            screen(0, 200), screen(1, 200), // a still screen
            screen(2, 200, small = true), // a small thing appears
            screen(3, 60, small = true), // the pane changes colour
        ).map { share.isCut(it) }
        assertEquals(listOf(false, false, false, true), seen)
        // Scrolling text may or may not move a cell's mean; when it does, it is one keyframe a second.
        val scrolling = SceneCut.of(VideoKind.WINDOW)
        assertTrue(List(25) { scrolling.isCut(screen(it, -1, scroll = it * 5)) }.count { it } <= 5, "five seconds of scrolling")
        // The same pane in a camera's picture is movement.
        val camera = SceneCut.of(VideoKind.CAMERA)
        assertEquals(listOf(false, false), listOf(screen(0, 200), screen(1, 60)).map { camera.isCut(it) })
    }

    /** A second cut inside the second is not dropped: its keyframe comes when the second is up. */
    @Test fun aCutInsideTheSecondIsOwed() {
        val cuts = SceneCut()
        val lumas = listOf(30, 220, 220, 30, 30, 30, 30, 30) // cuts at 200 ms and at 600 ms
        val seen = lumas.mapIndexed { i, l -> cuts.isCut(flat(64, 36, l, 128, 128, i * 200_000L)) }
        assertEquals(listOf(false, true, false, false, false, false, true, false), seen, "the second cut's keyframe at 1.2 s")
    }

    @Test fun aFlickeringPictureCostsOneKeyframeASecond() {
        val cuts = SceneCut()
        val n = List(75) { i -> cuts.isCut(flat(64, 36, if (i % 2 == 0) 30 else 220, 128, 128, i * 66_666L)) }.count { it }
        assertTrue(n in 4..5, "cuts in five seconds of flicker: $n")
    }

    @Test fun aNewSizeIsNotComparedWithTheOld() {
        val cuts = SceneCut()
        assertEquals(listOf(false, false, false), listOf(flat(64, 36, 30, 128, 128, 0), flat(36, 64, 220, 128, 128, 1), flat(36, 64, 220, 128, 128, 2)).map { cuts.isCut(it) })
    }

    // ---- the call keeps the rule whatever the source hands over

    private object NoTransport : ai.ciris.mobile.shared.calls.CallTransport {
        override suspend fun join(room: String, video: Boolean) = error("not used")
        override suspend fun leave(room: String) = Unit
        override suspend fun openFrames(room: String) = error("not used")
    }

    private class Handed(override val kind: VideoKind) : VideoSource {
        var deliver: (VideoFrame) -> Unit = {}
        override fun start(onFrame: (VideoFrame) -> Unit) { deliver = onFrame }
        override fun stop() {}
    }

    private class Recording(val log: MutableList<String>) : VideoEncoder {
        override val codecId = CallVideoCodec.AV1_SVC
        override val codecName = "av1"
        override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) {
            log += "${frame.width}x${frame.height} r${frame.rotation} ${if (forceKeyframe) "key" else "inter"}"
        }
        override fun close() {}
    }

    private fun sender(kind: VideoKind, log: MutableList<String>, seen: MutableList<String> = mutableListOf()): Pair<Handed, CallVideo> {
        val source = Handed(kind)
        val v = CallVideo(
            session = ai.ciris.mobile.shared.calls.CallSession("r", NoTransport, kotlinx.coroutines.GlobalScope),
            source = source, encoder = Recording(log), scope = kotlinx.coroutines.GlobalScope,
            render = { _, _, _ -> }, publish = { true }, receive = false,
            preview = { seen += "${it.width}x${it.height} r${it.rotation}" },
        )
        v.start()
        return source to v
    }

    private var clock = 0L
    private fun grey(w: Int, h: Int, rotation: Int = 0) =
        VideoFrame(w, h, ByteArray(w * h) { 100 }, ByteArray(w * h / 4) { 128.toByte() }, ByteArray(w * h / 4) { 128.toByte() }, clock.also { clock += 10_000 }, rotation)

    /** csd-case: none (media lane; the card's cases are the screen's). */
    @Test fun theCallSendsEveryCameraSizeByTheRuleUprightWithAKeyframeAtEachChange() {
        val log = mutableListOf<String>(); val seen = mutableListOf<String>()
        val (cam, video) = sender(VideoKind.CAMERA, log, seen)
        cam.deliver(grey(640, 480)); cam.deliver(grey(640, 480))
        cam.deliver(grey(1280, 720)); cam.deliver(grey(1280, 720))
        // The phone is turned upright mid-call: the sensor's picture now needs a quarter turn.
        cam.deliver(grey(1280, 720, rotation = 90)); cam.deliver(grey(1280, 720, rotation = 90))
        cam.deliver(grey(1920, 1080, rotation = 270))
        cam.deliver(grey(320, 180))
        assertEquals(
            listOf(
                "640x480 r0 key", "640x480 r0 inter",
                "640x360 r0 key", "640x360 r0 inter",
                "360x640 r0 key", "360x640 r0 inter",
                "360x640 r0 inter", // the same size from another sensor size: no keyframe needed
                "320x180 r0 key",
            ),
            log,
        )
        assertEquals(log.map { it.substringBeforeLast(' ') }, seen, "the person's own picture is the one that is sent")
        val s = video.sendStats
        assertEquals(listOf(8L, 8L, 4L, 4L, 0L), listOf(s.capturedFrames, s.encodedFrames, s.keyframes, s.sizeChanges, s.cuts))
        assertEquals("320x180 from 320x180", "${s.sentWidth}x${s.sentHeight} from ${s.capturedWidth}x${s.capturedHeight}")
    }

    @Test fun theCallSendsAShareByItsOwnBox() {
        val log = mutableListOf<String>()
        val (share, _) = sender(VideoKind.WINDOW, log)
        share.deliver(grey(1920, 1080)); share.deliver(grey(1920, 1080))
        // The window is dragged larger, then taller than it is wide.
        share.deliver(grey(2560, 1600))
        share.deliver(grey(1080, 2400))
        share.deliver(grey(800, 600))
        assertEquals(listOf("1280x720 r0 key", "1280x720 r0 inter", "1280x800 r0 key", "576x1280 r0 key", "800x600 r0 key"), log)
    }

    @Test fun aHardCutIsAKeyframe() {
        val log = mutableListOf<String>()
        val (cam, video) = sender(VideoKind.SCREEN, log)
        repeat(3) { cam.deliver(flat(320, 180, 81, 90, 240, it * 66_666L)) }
        repeat(3) { cam.deliver(flat(320, 180, 41, 240, 110, (3 + it) * 66_666L)) }
        assertEquals(listOf("key", "inter", "inter", "key", "inter", "inter"), log.map { it.substringAfterLast(' ') })
        assertEquals(1L, video.sendStats.cuts)
    }
}
