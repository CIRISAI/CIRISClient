package ai.ciris.mobile.shared.calls.media

/*
 * The size a call sends a picture at: ONE rule, for every platform and every
 * source (CSD-134).
 *
 * Cameras hand over 640x480, 1280x720, 1920x1080, portrait 480x640 and
 * 720x1280, odd sizes like 1279x719 and sizes that are no multiple of 16; a
 * phone turns over in the middle of a call; a shared window is as large as its
 * owner drags it. Before this rule each platform did its own thing with them
 * (the table is in `VideoSizeTest`), and two of them sent a sideways picture
 * when the phone was turned.
 *
 * The rule, in the order it is applied:
 *
 *  1. Upright first. The picture is turned the way a person would hold it
 *     before anything else, so a receiver never has to: [VideoFrame.rotation].
 *  2. The largest size inside the stream's [VideoBox] that keeps the picture's
 *     shape. The box has a long side and a short side and no "width" or
 *     "height": a portrait picture gets the same room as a landscape one.
 *  3. Never larger than the source: a small picture is sent small.
 *  4. Even width and height (I420 has one chroma sample for two pixels each way).
 *     The nearest even number to the scaled size, never over the box or the source,
 *     so the shape is kept to within one pixel.
 *  5. A change of size is a keyframe: [CallVideo] forces one, because a receiver's
 *     decoder starts again at a new size and has nothing to build on.
 *
 * Every platform's capture asks [VideoSizing.sentSize] where it scales with its
 * own scaler (FFmpeg on desktop, the canvas in a browser), and [CallVideo]
 * passes every frame through [sentWithin] before the encoder whatever the
 * source did: a frame that already keeps the rule passes untouched.
 */

/** The room a stream's picture has: its long side at most [longSide], its short side at most [shortSide]. */
data class VideoBox(val longSide: Int, val shortSide: Int) {
    init {
        require(shortSide >= 2 && longSide >= shortSide) { "a box of $longSide by $shortSide" }
    }

    companion object {
        /** A camera: 640x480 or 480x640, the size every platform's encoder runs in real time. */
        val CAMERA = VideoBox(640, 480)

        /** A camera where the line has very little left for it: 320x240 or 240x320, before no picture at all. */
        val SMALL_CAMERA = VideoBox(320, 240)

        /**
         * A shared screen or window: neither side over 1280, so a 1920x1080 screen
         * is 1280x720, a 1920x1200 one 1280x800 and a phone's 1080x2400 is 576x1280.
         */
        val SHARE = VideoBox(1280, 1280)

        fun of(kind: VideoKind): VideoBox = when (kind) {
            VideoKind.CAMERA, VideoKind.TEST_PATTERN -> CAMERA
            VideoKind.SCREEN, VideoKind.WINDOW -> SHARE
        }
    }
}

/** A width and a height. */
data class VideoSize(val width: Int, val height: Int) {
    override fun toString() = "${width}x$height"
}

object VideoSizing {
    /** [degrees] as one of 0, 90, 180, 270 (clockwise); anything else is turned to the nearest of them. */
    fun quarterTurns(degrees: Int): Int {
        val d = ((degrees % 360) + 360) % 360
        return ((d + 45) / 90 % 4) * 90
    }

    /**
     * The size a [width]x[height] picture is sent at, once it has been turned
     * [rotationDegrees] clockwise to stand upright, inside [box].
     */
    fun sentSize(width: Int, height: Int, rotationDegrees: Int, box: VideoBox): VideoSize {
        require(width > 0 && height > 0) { "a picture of ${width}x$height" }
        val turned = quarterTurns(rotationDegrees) % 180 != 0
        val w = if (turned) height else width
        val h = if (turned) width else height
        val wide = w >= h
        val boxW = if (wide) box.longSide else box.shortSide
        val boxH = if (wide) box.shortSide else box.longSide
        val scale = minOf(1.0, boxW.toDouble() / w, boxH.toDouble() / h)
        return VideoSize(even(w * scale, minOf(w, boxW)), even(h * scale, minOf(h, boxH)))
    }

    /**
     * How far clockwise a phone camera's frame must be turned to stand upright:
     * the sensor's mounting ([sensorOrientation], which the camera reports; 270 for
     * most front cameras, 90 for most back ones) and how far the display is turned
     * from the device's natural way up now ([displayDegrees]). Android's own sum
     * for a picture that is NOT mirrored, kept here so it has a table under test.
     */
    fun cameraTurn(sensorOrientation: Int, displayDegrees: Int, front: Boolean): Int =
        if (front) quarterTurns(sensorOrientation + displayDegrees) else quarterTurns(sensorOrientation - displayDegrees)

    /** The even number nearest [v], not over [limit], at least 2. */
    private fun even(v: Double, limit: Int): Int {
        val nearest = ((v / 2.0) + 0.5).toInt() * 2
        val cap = limit and 1.inv()
        return maxOf(2, minOf(nearest, cap))
    }
}

/**
 * This picture as the call sends it: upright, inside [box], even ([VideoSizing]).
 * The same object when it already is.
 */
fun VideoFrame.sentWithin(box: VideoBox): VideoFrame {
    val upright = turned(rotation)
    val size = VideoSizing.sentSize(upright.width, upright.height, 0, box)
    return upright.resampled(size.width, size.height)
}

/** This picture turned [degrees] clockwise (a multiple of 90), with [VideoFrame.rotation] 0. */
fun VideoFrame.turned(degrees: Int): VideoFrame {
    val d = VideoSizing.quarterTurns(degrees)
    if (d == 0) return if (rotation == 0) this else VideoFrame(width, height, y, u, v, timestampUs)
    val (nw, nh) = if (d == 180) width to height else height to width
    return VideoFrame(
        nw, nh,
        turnPlane(y, width, height, d),
        turnPlane(u, width / 2, height / 2, d),
        turnPlane(v, width / 2, height / 2, d),
        timestampUs,
    )
}

private fun turnPlane(src: ByteArray, w: Int, h: Int, d: Int): ByteArray {
    val out = ByteArray(w * h)
    when (d) {
        // The top row becomes the right-hand column.
        90 -> for (r in 0 until h) for (c in 0 until w) out[c * h + (h - 1 - r)] = src[r * w + c]
        180 -> for (i in src.indices) out[src.size - 1 - i] = src[i]
        // The top row becomes the left-hand column, read upwards.
        270 -> for (r in 0 until h) for (c in 0 until w) out[(w - 1 - c) * h + r] = src[r * w + c]
    }
    return out
}

/**
 * This picture at [w]x[h], each new pixel the mean of the old ones it covers:
 * what a smaller picture should be, and text on a shared screen stays readable
 * where taking every third pixel would break it. The same object at its own size.
 * For making pictures smaller; made larger, pixels repeat.
 */
fun VideoFrame.resampled(w: Int, h: Int): VideoFrame {
    if (w == width && h == height) return this
    require(w > 0 && h > 0 && w % 2 == 0 && h % 2 == 0) { "I420 needs even dimensions" }
    return VideoFrame(
        w, h,
        meanPlane(y, width, height, w, h),
        meanPlane(u, width / 2, height / 2, w / 2, h / 2),
        meanPlane(v, width / 2, height / 2, w / 2, h / 2),
        timestampUs,
    )
}

private fun meanPlane(src: ByteArray, sw: Int, sh: Int, dw: Int, dh: Int): ByteArray {
    val out = ByteArray(dw * dh)
    // Each new column's span of old columns, at least one wide.
    val c0 = IntArray(dw) { (it.toLong() * sw / dw).toInt() }
    val c1 = IntArray(dw) { maxOf(c0[it] + 1, ((it + 1).toLong() * sw / dw).toInt()).coerceAtMost(sw) }
    for (r in 0 until dh) {
        val r0 = (r.toLong() * sh / dh).toInt()
        val r1 = maxOf(r0 + 1, ((r + 1).toLong() * sh / dh).toInt()).coerceAtMost(sh)
        for (c in 0 until dw) {
            var sum = 0
            for (rr in r0 until r1) {
                val row = rr * sw
                for (cc in c0[c] until c1[c]) sum += src[row + cc].toInt() and 0xFF
            }
            val count = (r1 - r0) * (c1[c] - c0[c])
            out[r * dw + c] = ((sum + count / 2) / count).toByte()
        }
    }
    return out
}

/**
 * Tells a cut from movement: the picture as a coarse grid of mean brightness
 * and colour, compared with the frame before. A cut is [cutPercent] of the cells
 * changed at once.
 *
 * Why the call needs to know (CIRISClient#399): the desktop's AV1 encoder at its
 * real-time preset does not code a change of flat colour. After one, the decoded
 * picture shows the old picture and the new in turns, or the old one only, until
 * the next keyframe. So a cut is made a keyframe.
 *
 * A camera ([CAMERA]) cuts at 40 of 100: something crossing the picture, however
 * fast, changes the cells it left and the ones it reached, a fifth of them for a
 * thing a tenth of the picture, and a camera's picture is never flat enough to
 * show the fault in less. A share ([SHARE]) cuts at 10 of 100, because a screen
 * IS flat: a window that opens, a slide, a pane that changes colour.
 *
 * At most one cut a second is reported, so a film playing in a shared window
 * costs one keyframe a second and no more; a cut inside that second is not
 * forgotten but reported when the second is up, since the frames after it are
 * as stale as any.
 */
class SceneCut(private val cutPercent: Int = CAMERA) {
    private var before: IntArray? = null
    private var beforeWidth = 0
    private var beforeHeight = 0
    private var lastCutUs = Long.MIN_VALUE
    private var owed = false

    fun isCut(frame: VideoFrame): Boolean {
        val now = signature(frame)
        val was = before
        val sameSize = frame.width == beforeWidth && frame.height == beforeHeight
        before = now
        beforeWidth = frame.width
        beforeHeight = frame.height
        // A new size is a keyframe for its own reason, and its grid is not comparable.
        if (was == null || !sameSize) {
            owed = false
            return false
        }
        // Cells that are another picture now: brightness or either colour moved a lot.
        val cells = GRID * GRID
        var changed = 0
        for (i in 0 until cells) {
            if (kotlin.math.abs(now[i] - was[i]) >= LUMA_CUT ||
                kotlin.math.abs(now[cells + i] - was[cells + i]) >= CHROMA_CUT ||
                kotlin.math.abs(now[2 * cells + i] - was[2 * cells + i]) >= CHROMA_CUT
            ) changed++
        }
        val cut = changed * 100 >= cutPercent * cells
        val tooSoon = lastCutUs != Long.MIN_VALUE && frame.timestampUs - lastCutUs in 0 until MIN_GAP_US
        if (tooSoon) {
            if (cut) owed = true
            return false
        }
        if (!cut && !owed) return false
        owed = false
        lastCutUs = frame.timestampUs
        return true
    }

    /** [GRID]x[GRID] mean luma, then the same of U and of V, each from every fourth sample. */
    private fun signature(f: VideoFrame): IntArray {
        val out = IntArray(3 * GRID * GRID)
        mean(f.y, f.width, f.height, out, 0)
        mean(f.u, f.width / 2, f.height / 2, out, GRID * GRID)
        mean(f.v, f.width / 2, f.height / 2, out, 2 * GRID * GRID)
        return out
    }

    private fun mean(p: ByteArray, w: Int, h: Int, out: IntArray, at: Int) {
        for (gy in 0 until GRID) {
            val r0 = gy * h / GRID
            val r1 = maxOf(r0 + 1, (gy + 1) * h / GRID)
            for (gx in 0 until GRID) {
                val c0 = gx * w / GRID
                val c1 = maxOf(c0 + 1, (gx + 1) * w / GRID)
                var sum = 0
                var count = 0
                var r = r0
                while (r < r1) {
                    var c = c0
                    while (c < c1) { sum += p[r * w + c].toInt() and 0xFF; count++; c += STEP }
                    r += STEP
                }
                out[at + gy * GRID + gx] = sum / count
            }
        }
    }

    companion object {
        private const val GRID = 8
        private const val STEP = 4
        /** How far a cell's mean must move, of 255, to count as changed. */
        private const val LUMA_CUT = 12
        private const val CHROMA_CUT = 10
        private const val MIN_GAP_US = 1_000_000L

        /** The share of cells, of 100, that is a cut in a camera's picture. */
        const val CAMERA = 40
        /** And in a shared screen or window. */
        const val SHARE = 10

        fun of(kind: VideoKind): SceneCut = when (kind) {
            VideoKind.CAMERA, VideoKind.TEST_PATTERN -> SceneCut(CAMERA)
            VideoKind.SCREEN, VideoKind.WINDOW -> SceneCut(SHARE)
        }
    }
}

/**
 * What a sending [CallVideo] has done, in numbers: for a runner that must say
 * what was sent, not that something was. Sizes and counts only, never a pixel.
 */
class VideoSendStats {
    // One writer (the capture thread), any reader: each figure is whole, a set of them may be a frame apart.
    /** Frames the source handed over, and the size of the last one before and after the rule. */
    @kotlin.concurrent.Volatile var capturedFrames = 0L; private set
    @kotlin.concurrent.Volatile var capturedWidth = 0; private set
    @kotlin.concurrent.Volatile var capturedHeight = 0; private set
    @kotlin.concurrent.Volatile var capturedRotation = 0; private set
    @kotlin.concurrent.Volatile var sentWidth = 0; private set
    @kotlin.concurrent.Volatile var sentHeight = 0; private set
    /** Frames given to the encoder, how many were keyframes, and how often the size changed or the picture cut. */
    @kotlin.concurrent.Volatile var encodedFrames = 0L; private set
    @kotlin.concurrent.Volatile var keyframes = 0L; private set
    @kotlin.concurrent.Volatile var sizeChanges = 0L; private set
    @kotlin.concurrent.Volatile var cuts = 0L; private set

    internal fun captured(raw: VideoFrame, sent: VideoFrame) {
        capturedFrames++
        capturedWidth = raw.width; capturedHeight = raw.height; capturedRotation = raw.rotation
        sentWidth = sent.width; sentHeight = sent.height
    }

    internal fun encoding(keyframe: Boolean, resized: Boolean, cut: Boolean) {
        encodedFrames++
        if (keyframe) keyframes++
        if (resized) sizeChanges++
        if (cut) cuts++
    }
}

/**
 * WHAT A CALL'S PICTURES ARE SENT WITH AT TODAY'S SIZE, in bits per second: the one place. Two values for each stream ([Bits]).
 *
 * UNASKED, while the node has said nothing about the line in this call (`video_limits`; no server before 0.7.10 does), and while an
 * older device is linked: nothing follows the line then, so the picture has to go through the lines people have, and the voice comes first. Measured on server
 * 0.7.9 with both sides sending at 0.6 Mbit/s: a sum of 150 kbit/s from a device stays whole, 200 silences the call for both, and a
 * computer that sends too much silences the phone it talks to (2026-12-26). There a picture costs 2.4 to 3.6 times its size on the
 * line. A phone and a computer have values of their own.
 *
 * FOLLOWED, from the first `video_limits` on: the most that is asked for. The node's word takes it down from there ([StreamSizing]).
 */
object CallBitrate {
    /** The camera of an iPhone, an iPad or an Android phone. About 450 kbit/s on that line with the voice; at 100 it was 520 to 540, with no room left. */
    const val PHONE_CAMERA = 80_000
    /** The camera of a desktop or in the browser. A desktop's encoder looks better at 70 than a phone's at 80, and sends up to twice what it is asked for when the picture is all grain. */
    const val COMPUTER_CAMERA = 70_000
    /**
     * A phone's shared screen. A page of text cannot be sent in that: the encoder is at its coarsest long before, and really sends
     * 240 to 330 kbit/s. It is what phones sent up to 0.8.0 by a mistake (ciris_aom.h), no better and no worse.
     */
    const val PHONE_SHARE = 50_000
    /** A computer's: text needs it, and it is a thing one person chooses. */
    const val COMPUTER_SHARE = 800_000
    const val FOLLOWED_CAMERA = 400_000
    /** The small picture ([VideoBox.SMALL_CAMERA]). At that size an encoder keeps to this in a busy film too, where 480x640 sends a fifth more. */
    const val SMALL_CAMERA = 50_000
    const val FOLLOWED_SHARE = 800_000

    /** One stream's: [unasked] before the node has said its limits, [followed] at most once it has. */
    data class Bits(val unasked: Int, val followed: Int)

    private fun isPhone(platform: ai.ciris.mobile.shared.platform.Platform) =
        platform == ai.ciris.mobile.shared.platform.Platform.IOS || platform == ai.ciris.mobile.shared.platform.Platform.ANDROID

    fun camera(platform: ai.ciris.mobile.shared.platform.Platform): Int = if (isPhone(platform)) PHONE_CAMERA else COMPUTER_CAMERA
    fun share(platform: ai.ciris.mobile.shared.platform.Platform): Int = if (isPhone(platform)) PHONE_SHARE else COMPUTER_SHARE
    fun of(kind: VideoKind, platform: ai.ciris.mobile.shared.platform.Platform): Bits =
        if (kind.isShare) Bits(share(platform), FOLLOWED_SHARE) else Bits(camera(platform), FOLLOWED_CAMERA)
}
