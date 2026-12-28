package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.calls.CallFrames
import ai.ciris.mobile.shared.calls.CallSession
import ai.ciris.mobile.shared.calls.Layer
import ai.ciris.mobile.shared.calls.OutgoingFrame
import ai.ciris.mobile.shared.platform.errorForLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Call video (CSD-134). A device that encodes AV1 in real time publishes `0x01`
 * (AV1 SVC); one that cannot publishes `0x04` (H.264, temporal layers at spatial
 * 0; the stream's binding names the codec). Every client MUST decode `0x01` and
 * SHOULD decode `0x04` (CC, 2026-11-10). From Edge 45.0.0 a whole encoded frame
 * goes to the node and Edge fragments it (at most 4,096 fragments and 1 MiB a
 * frame); before it a frame over the budget is refused, so video is not usable
 * on v44 budgets.
 */
/**
 * What a video payload IS, the same on every platform's encoder and decoder:
 *
 * - `0x04` H.264: one access unit in Annex B form (start codes), with SPS and PPS
 *   prepended to every keyframe, so a receiver that joins late starts at any keyframe.
 * - `0x01` AV1: one temporal unit's OBUs for that layer, in the low-overhead form
 *   (`obu_has_size_field = 1`), with the sequence header OBU before every keyframe.
 */
object CallVideoCodec {
    const val AV1_SVC = CallFrames.CODEC_AV1_SVC
    /** CC 5.3.3.2.1: temporal-layered, one spatial layer (H.264, VP8, VP9). */
    const val TEMPORAL_LAYERED = 0x04
}

/**
 * One picture, as planar I420 (Y full size, U and V at half size each way): what
 * encoders take and decoders give. [toArgb] is for the screen.
 */
class VideoFrame private constructor(
    val width: Int,
    val height: Int,
    val y: ByteArray,
    uPlane: ByteArray?,
    vPlane: ByteArray?,
    /**
     * U and V in turns, where the picture came so (a hardware decoder's NV12): it is drawn as it
     * is, and [u] and [v] are taken apart only if somebody asks for them. Null for I420.
     */
    val uv: ByteArray?,
    val timestampUs: Long,
    /**
     * How far clockwise this picture must still be turned to stand upright: 0,
     * 90, 180 or 270. A source that knows how the device is held and has not
     * turned the pixels itself says so here; the call turns them before it
     * encodes ([sentWithin]), so nothing sideways is ever sent. Decoders give 0.
     */
    val rotation: Int,
) {
    constructor(width: Int, height: Int, y: ByteArray, u: ByteArray, v: ByteArray, timestampUs: Long, rotation: Int = 0) :
        this(width, height, y, u, v, null, timestampUs, rotation)

    init {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) { "I420 needs even dimensions" }
        val chroma = width * height / 4
        require(y.size == width * height && (uv?.size == 2 * chroma || uPlane?.size == chroma && vPlane?.size == chroma)) { "plane sizes" }
    }

    val u: ByteArray by lazy { uPlane ?: every2nd(0) }
    val v: ByteArray by lazy { vPlane ?: every2nd(1) }

    private fun every2nd(first: Int): ByteArray = uv!!.let { both -> ByteArray(both.size / 2) { both[2 * it + first] } }

    companion object {
        /** A picture whose U and V stand in turns (NV12). The arrays are the caller's, who may use them again once a newer picture is shown. */
        fun nv12(width: Int, height: Int, y: ByteArray, uv: ByteArray, timestampUs: Long) = VideoFrame(width, height, y, null, null, uv, timestampUs, 0)
    }

    /** BT.601 limited range to ARGB, for a tile. */
    fun toArgb(): IntArray {
        val out = IntArray(width * height)
        for (row in 0 until height) {
            for (col in 0 until width) {
                val yy = (y[row * width + col].toInt() and 0xFF) - 16
                val ci = (row / 2) * (width / 2) + col / 2
                val uu = (u[ci].toInt() and 0xFF) - 128
                val vv = (v[ci].toInt() and 0xFF) - 128
                val c = 298 * yy
                val r = ((c + 409 * vv + 128) shr 8).coerceIn(0, 255)
                val g = ((c - 100 * uu - 208 * vv + 128) shr 8).coerceIn(0, 255)
                val b = ((c + 516 * uu + 128) shr 8).coerceIn(0, 255)
                out[row * width + col] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }
}

/**
 * Is this payload a keyframe, read from the bytes themselves (the payload format
 * above), so a late joiner knows where it can start. Edge treats payloads as
 * opaque, so this is the client's witness (CC, 2026-11-10).
 *
 * H.264: an IDR slice (NAL type 5) in the access unit. AV1: a sequence header OBU
 * (type 1), which the format puts before every keyframe.
 */
object Keyframes {
    fun isKeyframe(codecId: Int, payload: ByteArray): Boolean = when (codecId) {
        CallVideoCodec.TEMPORAL_LAYERED -> h264NalTypes(payload).contains(5)
        CallVideoCodec.AV1_SVC -> av1ObuTypes(payload).contains(1)
        else -> false
    }

    /** NAL unit types in an Annex B access unit (3- or 4-byte start codes). */
    fun h264NalTypes(au: ByteArray): List<Int> {
        val types = mutableListOf<Int>()
        var i = 0
        while (i + 3 < au.size) {
            if (au[i].toInt() == 0 && au[i + 1].toInt() == 0 && au[i + 2].toInt() == 1) {
                types += au[i + 3].toInt() and 0x1F
                i += 3
            } else i++
        }
        return types
    }

    /** OBU types in a low-overhead AV1 stream (every OBU carries its size). */
    fun av1ObuTypes(tu: ByteArray): List<Int> {
        val types = mutableListOf<Int>()
        var i = 0
        while (i < tu.size) {
            val header = tu[i].toInt() and 0xFF
            val type = (header shr 3) and 0x0F
            val hasExtension = header and 0x04 != 0
            val hasSize = header and 0x02 != 0
            i += if (hasExtension) 2 else 1
            if (!hasSize) { types += type; break }
            var size = 0L
            var shift = 0
            while (i < tu.size) { // leb128
                val b = tu[i++].toInt() and 0xFF
                size = size or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            types += type
            i += size.toInt()
        }
        return types
    }
}

/** What a video stream shows: the camera, a whole screen, one window, or a test pattern in the runner. */
enum class VideoKind { CAMERA, SCREEN, WINDOW, TEST_PATTERN }

interface VideoSource {
    val kind: VideoKind

    /** The largest picture it can give, where that is more than it gives now ([wish]); null: what it gives is all it has. */
    val largest: VideoSize? get() = null

    /** The call can use pictures up to [box] from now on: a source with several sizes may change to a better one, or back. Asked again only when it changes. */
    fun wish(box: VideoBox) {}

    fun start(onFrame: (VideoFrame) -> Unit)
    fun stop()
    /**
     * [ended] is told, from any thread and once, when a started source stops giving pictures by itself: the device went away, or
     * gives nothing any more. Not after [stop]. A source that can't tell never calls it.
     */
    fun whenEnded(ended: () -> Unit) = Unit
}

/** One encoded chunk: one layer's data for one frame (CSD-134 §6). */
class EncodedChunk(val layer: Layer, val bytes: ByteArray, val keyframe: Boolean)

/** Push-style, like [OpusEncoder]: hardware encoders hand output back asynchronously. */
interface VideoEncoder {
    /** [CallVideoCodec.AV1_SVC] or [CallVideoCodec.TEMPORAL_LAYERED]. */
    val codecId: Int
    /** The binding's codec token for this stream: `av1`, `h264`, `vp8` or `vp9`. */
    val codecName: String
    /** Each chunk for this frame arrives on [onChunk], in order, possibly later. */
    fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit)

    /**
     * End of this encoder's stream: it takes no more, every frame it still holds comes
     * out (through the callback its own [encode] was given, or [onChunk]), and then
     * [onDrained] is called, once. An encoder that holds none has only that to do.
     *
     * [onDrained] may be called before this returns (desktop's SVT-AV1 hands its held
     * frame over at once) or later: the web's encoder answers through a Promise, and
     * nothing can be waited for on a page's one thread. A late [onDrained] comes on
     * the thread that calls [encode]. [close] is the caller's, after [onDrained]:
     * closed before it, the held frames are lost.
     */
    fun finish(onChunk: (EncodedChunk) -> Unit, onDrained: () -> Unit) = onDrained()

    /** Pictures given to it whose bytes are not out yet; 0 for an encoder that answers inside [encode]. */
    val inside: Int get() = 0

    /** Ask for another rate from the next picture on. An encoder that cannot keeps the one it has. */
    fun rate(bitsPerSecond: Int) {}

    fun close()
}

interface VideoDecoder {
    /** One chunk in; each completed picture arrives on [onFrame], possibly later. */
    fun decode(layer: Layer, bytes: ByteArray, onFrame: (VideoFrame) -> Unit)
    fun close()
}

/**
 * An encoder that follows the frames it is given. A source says its size only by
 * its frames: a camera may deliver another size than the one asked for, and the
 * runner's test pattern is 320x180. An encoder opened at one size refuses or
 * corrupts frames of another (desktop refused every frame, and the whole stream
 * stopped: five-platform run 45810495792, every desktop leg). So on a frame of a
 * new size this finishes the encoder, closes it, opens one at that size through
 * [open], and makes that frame a keyframe, which the receivers need to start again.
 *
 * The frames the old encoder still holds are the last of the old size, and they go
 * out BEFORE the new size's keyframe: a chunk of the old size after it is one the
 * receiver's decoder, started again at the keyframe, cannot use. Where the old
 * encoder says it is drained at once, all of that happens inside the one call. Where
 * it says so later (the web), the frame of the new size waits for it: nothing is
 * opened or encoded until the old one is drained, and of the frames that arrive
 * meanwhile only the newest is kept (a window dragged to a new size passes through
 * many sizes, and none of those in between gets an encoder). An encoder that has not
 * said so after [DRAIN_LIMIT_US] of the source's own clock is closed as it is, so a
 * drain that never ends costs the old size's last frames and not the stream.
 */
class ResizingVideoEncoder(
    width: Int,
    height: Int,
    first: VideoEncoder,
    private val open: (width: Int, height: Int) -> VideoEncoder?,
) : VideoEncoder {
    private class Waiting(val frame: VideoFrame, val onChunk: (EncodedChunk) -> Unit)

    private var inner: VideoEncoder? = first
    private var w = width
    private var h = height

    /** The encoder whose last frames are still coming out; it is [inner] until they have. */
    private var draining: VideoEncoder? = null
    private var drainingSinceUs = 0L
    /** The newest frame that arrived while [draining]: the next encoder's first. */
    private var waiting: Waiting? = null

    override val codecId: Int get() = inner?.codecId ?: lastCodec
    override val codecName: String get() = inner?.codecName ?: lastName
    private var lastCodec = first.codecId
    private var lastName = first.codecName

    override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) {
        val old = draining
        if (old != null) {
            waiting = Waiting(frame, onChunk)
            // A source that started again counts from zero: that is not a wait that can be measured.
            if (frame.timestampUs - drainingSinceUs in 0 until DRAIN_LIMIT_US) return
            ai.ciris.mobile.shared.platform.PlatformLogger.w(
                "CallVideo", "[video] the ${w}x$h encoder did not finish within ${DRAIN_LIMIT_US / 1000} ms: its last frames are not sent",
            )
            drained(old)
            return
        }
        if (frame.width == w && frame.height == h && !another) {
            // No encoder at this size: the frame is not sent, and the next size change tries again.
            inner?.encode(frame, forceKeyframe, onChunk)
            return
        }
        another = false
        val last = inner
        waiting = Waiting(frame, onChunk)
        if (last == null) {
            startWaiting()
            return
        }
        draining = last
        drainingSinceUs = frame.timestampUs
        try {
            last.finish(onChunk) { drained(last) }
        } catch (e: Exception) {
            // Drained, and it is the next encoder that would not take its frame: the caller's, as any frame's.
            if (draining !== last) throw e
            // What it held is lost; the new size still starts, at its keyframe.
            ai.ciris.mobile.shared.platform.PlatformLogger.w(
                "CallVideo", "[video] the ${w}x$h encoder did not finish (${e::class.simpleName}): its last frames are not sent",
            )
            drained(last)
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
    }

    /** [old] has handed over everything it held (or is given up on): it is closed, and the waiting frame starts the next. */
    private fun drained(old: VideoEncoder) {
        if (draining !== old) return // said twice, or after it was given up on
        draining = null
        old.close()
        inner = null
        startWaiting()
    }

    private fun startWaiting() {
        val next = waiting ?: return
        waiting = null
        w = next.frame.width
        h = next.frame.height
        inner = open(w, h)?.also { lastCodec = it.codecId; lastName = it.codecName }
        // No encoder at this size: the frame is not sent, and the next size change tries again.
        inner?.encode(next.frame, true, next.onChunk)
    }

    /** The next picture gets a new encoder from [open] even at the same size: the codec changes. */
    fun startAnother() { another = true }
    @kotlin.concurrent.Volatile
    private var another = false

    override val inside: Int get() = inner?.inside ?: 0
    override fun rate(bitsPerSecond: Int) { inner?.rate(bitsPerSecond) }

    override fun close() {
        draining = null
        waiting = null
        inner?.close()
        inner = null
    }

    companion object {
        /** How long, by the frames' own timestamps, a new size waits for the old encoder's last frames. */
        const val DRAIN_LIMIT_US = 500_000L
    }
}

/**
 * The platform's video codecs. [createVideoEncoder] returns AV1 where the device
 * encodes it in real time, else H.264; null where neither is built yet.
 * [createVideoDecoder] returns null for a codec this platform cannot decode.
 */
expect fun createVideoEncoder(width: Int, height: Int, fps: Int, bitrate: Int): VideoEncoder?
expect fun createVideoDecoder(codecId: Int): VideoDecoder?

/**
 * A moving test pattern, for the five-platform runner where there is no camera:
 * colour bars with a bright square that sweeps across, so a receiver can check
 * the picture both arrived and moved. Pure Kotlin, the same on every platform.
 */
class TestPatternSource(
    private val scope: CoroutineScope,
    val width: Int = 320,
    val height: Int = 180,
    val fps: Int = 15,
) : VideoSource {
    override val kind = VideoKind.TEST_PATTERN
    private var job: Job? = null
    private var n = 0L

    override fun start(onFrame: (VideoFrame) -> Unit) {
        if (job != null) return
        job = scope.launch {
            while (isActive) {
                onFrame(nextFrame())
                delay(1000L / fps)
            }
        }
    }

    internal fun nextFrame(): VideoFrame {
        val y = ByteArray(width * height)
        val u = ByteArray(width * height / 4)
        val v = ByteArray(width * height / 4)
        val bars = intArrayOf(235, 210, 170, 145, 106, 81, 41, 16) // luma of the eight bars
        val barW = width / bars.size
        for (row in 0 until height) for (col in 0 until width) {
            y[row * width + col] = bars[(col / barW).coerceAtMost(bars.size - 1)].toByte()
        }
        for (i in u.indices) { u[i] = 128.toByte(); v[i] = 128.toByte() }
        // The sweeping square: position is a function of the frame number.
        val side = height / 4
        val x0 = ((n * 4) % (width - side)).toInt()
        val y0 = (height - side) / 2
        for (row in y0 until y0 + side) for (col in x0 until x0 + side) y[row * width + col] = 255.toByte()
        n++
        return VideoFrame(width, height, y, u, v, n * 1_000_000L / fps)
    }

    override fun stop() {
        job?.cancel()
        job = null
    }
}

/**
 * Wires a call's video: [source] → [encoder] → [CallSession.publish], and every
 * video frame from other members → that stream's own decoder → [render].
 *
 * Decoders are kept per stream, not per member: a member's camera and their
 * screen share are two streams and two tiles (CSD-134). A keyframe is forced at
 * the start, and when [requestKeyframe] is called after a receiver joins.
 */
class CallVideo(
    private val session: CallSession,
    private val source: VideoSource?,
    private val encoder: VideoEncoder?,
    private val scope: CoroutineScope,
    private val render: (publisher: String, streamId: ByteArray, frame: VideoFrame) -> Unit,
    private val newDecoder: (codecId: Int) -> VideoDecoder? = ::createVideoDecoder,
    /** Says, per stream, that this device cannot decode its codec (the tile shows audio only). */
    private val undecodable: (publisher: String, codecId: Int) -> Unit = { _, _ -> },
    /** Where encoded frames go: the call's own stream, or a share's socket. */
    private val publish: (OutgoingFrame) -> Boolean = session::publish,
    /** False for a share: it only sends; other members' video is the call's to render. */
    private val receive: Boolean = true,
    /** Each captured frame, as this device's own picture: the person sees themselves. */
    private val preview: ((VideoFrame) -> Unit)? = null,
    /** Whether a frame may go out now; captured frames that may not are only previewed. */
    private val canSend: () -> Boolean = { true },
    /**
     * A hard cut in the picture is a keyframe ([SceneCut], CIRISClient#399). Off only
     * for the test that shows what the picture did without it.
     */
    private val keyframeOnCut: Boolean = true,
    /** What size and codec each picture has now (CSD-134 §2.9); null: today's size, always. */
    private val sizing: StreamSizing? = null,
    /** How far the way to the node is behind, and how many frames it left out ([ai.ciris.mobile.shared.calls.CallSocket]). */
    private val behindMs: () -> Long = { 0 },
    private val leftOut: () -> Int = { 0 },
) {
    private var listener: Job? = null
    private val streams = mutableMapOf<String, Inbound>()

    /** One stream being received: its decoder, and what has arrived on each of its layers. */
    private class Inbound(val codecId: Int, val decoder: VideoDecoder) {
        /** True once the decoder has had a keyframe; before it, chunks are skipped. */
        var started = false
        /** The last `frame_seq` seen on each layer, where the node sends one. */
        val lastSeq = mutableMapOf<Layer, UInt>()
        /** Layers that lost a frame since the last keyframe. */
        val broken = mutableSetOf<Layer>()
    }
    // Written by an encoder's own thread too, where it answers later.
    @kotlin.concurrent.Volatile
    private var keyframeDue = true
    @kotlin.concurrent.Volatile
    private var tooLarge = false
    /** A picture was left out after it was encoded: those built on it are too, and the receiver, who sees no gap, never smears. */
    @kotlin.concurrent.Volatile
    private var untilKeyframe = false
    private var leftOutSeen = 0
    /** When the last picture of a share was let through, and the last one that was sent. */
    private var thinnedUs = Long.MIN_VALUE / 2
    private var stillPage: VideoFrame? = null
    private var wished: VideoBox? = null
    /** Said once in the log, not once a frame. */
    private var encodeFailed = false
    private var lastKeyframeUs = Long.MIN_VALUE
    /** The size of the last frame handed to the encoder; a frame of another size is a keyframe. */
    private var sentWidth = 0
    private var sentHeight = 0
    private val cuts = source?.let { SceneCut.of(it.kind) } ?: SceneCut()

    /** What this sender has done so far, for a runner to read ([VideoSendStats]). */
    val sendStats = VideoSendStats()

    /**
     * The person turned the camera off: from this moment no frame is encoded. The
     * camera itself is released by whoever owns this sender, by stopping it
     * ([CallViewModel] does), so the device's camera light goes out too.
     */
    @kotlin.concurrent.Volatile
    var cameraOff: Boolean = false

    fun requestKeyframe() { keyframeDue = true }

    /** The node asks for a keyframe because pictures of this stream did not arrive: the next is one, and the size takes note. */
    fun keyframeAfterLoss() { keyframeDue = true; sizing?.lost() }

    /** The link to somebody in the call had closed and is up again ([StreamSizing.linkBack]). */
    fun linkBack() { sizing?.linkBack() }

    fun start() {
        if (encoder != null && source != null) {
            // What a camera or a screen hands over is its own business; what is sent is one
            // rule's (VideoSize.kt): upright, inside the stream's box, even.
            val today = VideoBox.of(source.kind)
            var rate = 0
            source.start { captured ->
                if (cameraOff) return@start
                val size = sizing?.now(source.largest ?: VideoSize(captured.width, captured.height))
                // Said once, so it is taken before anything below leaves this picture out: the node's word can be there before the
                // call is ready, and the encoder then stayed at the rate from before it.
                if (size?.codecChanged == true) {
                    (encoder as? ResizingVideoEncoder)?.startAnother()
                    keyframeDue = true
                }
                if (size != null && size.box != wished) {
                    wished = size.box
                    source.wish(size.box)
                }
                // A share under a complaint comes less often before it comes smaller. A little early is in time: sources don't tick evenly.
                size?.perSecond?.let { most ->
                    val since = captured.timestampUs - thinnedUs
                    if (since in 0 until 800_000L / most) return@start
                    thinnedUs = captured.timestampUs
                }
                val frame = captured.sentWithin(size?.box ?: today)
                sendStats.captured(captured, frame)
                preview?.invoke(frame)
                // Not sendable yet (the node has not said ready, or the call is over its size
                // for video): nothing is encoded, and the first frame that is sent is a keyframe.
                if (!canSend() || (sizing != null && size == null)) {
                    keyframeDue = true
                    return@start
                }
                // A frame found no room on the way to the node. The node counts what it gets, so nobody sees the gap: the
                // next picture is one that needs nothing before it.
                val out = leftOut()
                if (out > leftOutSeen) {
                    keyframeDue = true
                    sizing?.lost()
                }
                leftOutSeen = out
                // The encoder is this far behind, or the way to the node: another picture would only wait, and the sound
                // behind it, which goes the same way. It is left out.
                val behind = behindMs()
                if (encoder.inside >= MOST_INSIDE || behind >= LEAVE_OUT_MS) {
                    sizing?.encoded(keptUp = false)
                    return@start
                }
                // Edge has no keyframe request yet, so a late joiner waits for the next
                // one: a keyframe at least every KEYFRAME_INTERVAL_US (CIRISEdge, 2026-11-10).
                // A new size is a keyframe: the receiver's decoder starts again there and has
                // nothing to build on. So is a cut (a slide changed, a window came to the
                // front): encoded as a change to the old picture, the decoded picture showed
                // old and new in turns, or the old only, until the next keyframe (CIRISClient#399).
                val resized = frame.width != sentWidth || frame.height != sentHeight
                val cut = keyframeOnCut && cuts.isCut(frame)
                val changed = resized && sentWidth != 0
                if (changed) {
                    ai.ciris.mobile.shared.platform.PlatformLogger.i(
                        "CallVideo", "[video] ${source.kind.name.lowercase()} now sent at ${frame.width}x${frame.height} (was ${sentWidth}x$sentHeight)",
                    )
                }
                sentWidth = frame.width
                sentHeight = frame.height
                val every = if ((size?.step ?: VideoStep.TODAY) >= VideoStep.P1080) LARGE_KEYFRAME_INTERVAL_US else KEYFRAME_INTERVAL_US
                val force = keyframeDue || resized || cut || frame.timestampUs - lastKeyframeUs >= every
                // A page that stands still costs next to nothing: the same picture again goes out once a second, and not 30 times.
                // Not never: whoever sees it takes a picture away when none has come for three seconds (StreamPictures).
                if (size?.perSecond != null) {
                    val before = stillPage
                    if (!force && before != null && frame.timestampUs - before.timestampUs in 0 until STILL_EVERY_US &&
                        frame.y.contentEquals(before.y) && frame.u.contentEquals(before.u) && frame.v.contentEquals(before.v)
                    ) return@start
                    stillPage = frame
                }
                keyframeDue = false
                if (force) lastKeyframeUs = frame.timestampUs
                sendStats.encoding(force, changed, cut)
                // One frame that will not encode costs that frame, never the stream: thrown
                // here it ended the source's loop, so no frame was sent again.
                try {
                    if (size != null && sizing.codec != null && size.rate != rate) {
                        rate = size.rate
                        encoder.rate(rate)
                    }
                    val began = kotlin.time.TimeSource.Monotonic.markNow()
                    val budget = size?.frameBudget
                    encoder.encode(frame, force) { chunk ->
                        // Too large to reach everybody: what builds on it is no use either, so the next is a keyframe.
                        if (budget != null && chunk.bytes.size > budget) {
                            tooLarge = true
                            untilKeyframe = true
                            keyframeDue = true
                        } else if (!untilKeyframe || chunk.keyframe) {
                            untilKeyframe = false
                            publish(OutgoingFrame(encoder.codecId, chunk.layer, chunk.bytes))
                        }
                    }
                    if (tooLarge) {
                        tooLarge = false
                        sizing?.overBudget()
                    } else {
                        sizing?.encoded(keptUp = began.elapsedNow().inWholeMilliseconds <= A_PICTURE_MS && encoder.inside <= BEHIND && behind <= A_PICTURE_MS)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    keyframeDue = true
                    if (!encodeFailed) {
                        encodeFailed = true
                        ai.ciris.mobile.shared.platform.PlatformLogger.w("CallVideo", "[video] a frame did not encode: ${errorForLog(e)}")
                    }
                }
            }
        }
        if (!receive) return
        listener = scope.launch {
            session.frames.collect { f ->
                if (f.codecId == CallFrames.CODEC_OPAQUE) return@collect
                receive(f.publisher, f.streamId, f.codecId, f.layer, f.payload, f.frameSeq)
            }
        }
    }

    /** The codecs no decoder could be made for, so that the log says it once and not at every frame. */
    private val noDecoder = mutableSetOf<Int>()

    /** A decoder, or null: also where the app was packed without its library, or there is no memory for one. It costs the picture, not the call. */
    private fun decoderFor(codecId: Int): VideoDecoder? = try {
        newDecoder(codecId)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Throwable) {
        if (noDecoder.add(codecId)) PlatformLogger.w("CallVideo", "[video] no decoder for codec $codecId: ${errorForLog(e)}")
        null
    }

    /**
     * [frameSeq] is the publisher's frame counter for this stream AND this [layer]
     * (null from a node that does not send one). Each layer counts its own frames:
     * the base layer once per picture, a higher layer only on the pictures that
     * carry it. So it is compared within a layer and never across layers.
     *
     * A count that skips is a frame that never arrived, and later frames are built
     * on it: decoding them smears the tile. A frame may be built on its own layer
     * and on any layer below it, so the layer that lost a frame is left out, and
     * every layer above it, until the next keyframe, which needs nothing before it.
     * When the base layer is the one, that is every layer: the tile holds its last
     * picture. When a higher layer is, the picture carries on from the layers below.
     *
     * A layer this device is not sent (its cap, or the node shedding) has no gap to
     * find. When it comes back its count has jumped, and it waits for the keyframe
     * like any other layer that lost frames.
     */
    internal fun receive(publisher: String, streamId: ByteArray, codecId: Int, layer: Layer, bytes: ByteArray, frameSeq: UInt? = null) {
        val key = streamKey(streamId)
        // Not on screen: not decoded (CSD-134 §2.8). Its decoder goes too, so what comes back into view starts at a
        // keyframe, as a late joiner does.
        if (!drawn(publisher, key)) {
            streams.remove(key)?.decoder?.close()
            return
        }
        var s = streams[key]
        if (s == null || s.codecId != codecId) {
            s?.decoder?.close()
            streams -= key
            val dec = decoderFor(codecId)
            if (dec == null) {
                undecodable(publisher, codecId)
                return
            }
            s = Inbound(codecId, dec)
            streams[key] = s
        }
        // A picture restarts at a keyframe on the base layer. A late joiner, or a
        // codec change, starts there too: anything before it references pictures
        // this decoder never had.
        val keyframe = layer == Layer.BASE && Keyframes.isKeyframe(codecId, bytes)
        val last = s.lastSeq[layer]
        // Unsigned, so the counter wrapping from its largest value to 0 is still "the
        // next". The same count again is a repeat, not a loss.
        if (frameSeq != null && last != null && frameSeq - last > 1u) s.broken += layer
        if (frameSeq != null) s.lastSeq[layer] = frameSeq else s.lastSeq -= layer
        if (keyframe) {
            s.broken.clear()
            s.started = true
        }
        if (!s.started) return
        if (s.broken.any { it.isAtOrBelow(layer) }) return
        s.decoder.decode(layer, bytes) { render(publisher, streamId, it) }
    }

    /** True when a frame on [other] may be built on this layer: no part of this one is higher. */
    private fun Layer.isAtOrBelow(other: Layer) =
        spatial <= other.spatial && temporal <= other.temporal && quality <= other.quality

    @kotlin.concurrent.Volatile
    private var drawn: (publisher: String, stream: String) -> Boolean = { _, _ -> true }

    /** Which streams are on screen now: asked for each frame, so a change needs nothing else. */
    fun setDrawn(which: (publisher: String, stream: String) -> Boolean) { drawn = which }

    fun stop() {
        source?.stop()
        val listening = listener
        listener = null
        encoder?.close()
        // The listener may be in the middle of a picture on a thread of its own, and [streams] is only its. It is
        // told to end, and the decoders go once it has: walked through here beside it, the map threw, and the app
        // went down as somebody left a call of four; and a stream it added after the walk kept its decoder for good.
        if (listening == null) {
            closeStreams()
        } else {
            listening.cancel()
            listening.invokeOnCompletion { closeStreams() }
        }
    }

    private fun closeStreams() {
        streams.values.forEach { it.decoder.close() }
        streams.clear()
    }

    companion object {
        /** Two seconds: how long a late joiner waits for a picture at most. */
        const val KEYFRAME_INTERVAL_US = 2_000_000L
        /** From 1080 lines on, where a keyframe is several hundred KB and the node asks for one when somebody needs it. */
        const val LARGE_KEYFRAME_INTERVAL_US = 5_000_000L
        /** How often a shared page that stands still is sent all the same. */
        private const val STILL_EVERY_US = 950_000L
        /** The time one picture has at 30 a second. */
        private const val A_PICTURE_MS = 33L
        /** Pictures in the encoder: more than [BEHIND] is falling behind, at [MOST_INSIDE] the next is left out. */
        private const val BEHIND = 2
        private const val MOST_INSIDE = 4
        /** Three pictures' time on the way to the node, which is this machine or one beside it. */
        private const val LEAVE_OUT_MS = 100L
    }

    private fun streamKey(id: ByteArray) = id.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}

/** A decoded picture as a Compose image, for a tile. */
expect fun VideoFrame.toImageBitmap(): androidx.compose.ui.graphics.ImageBitmap

/**
 * A picture as the stage draws it. A desktop draws the planes as they are, and a shader makes
 * the colours (CSD-134 §2.9); elsewhere it is [toImageBitmap]'s bitmap.
 */
expect fun VideoFrame.toPainter(): androidx.compose.ui.graphics.painter.Painter

/** The codecs this device can send larger than today's sizes, best first; empty where none is built or its switch is off. */
expect fun largeVideoCodecs(): List<String>

/** Whether this device runs on its battery, and how warm its system says it is; cool and plugged in where it doesn't say. */
expect fun devicePower(): DevicePower

/** What this device says it can show, in the calls it joins; null where it does not say it yet, and counts as an older one. */
expect fun deviceShows(): List<Shows>?

/** The list as the join and `POST …/call/shows` carry it. */
fun showsJson(shows: List<Shows>) = kotlinx.serialization.json.JsonArray(
    shows.map { s ->
        kotlinx.serialization.json.JsonObject(
            buildMap {
                put("codec", kotlinx.serialization.json.JsonPrimitive(s.codec))
                s.maxHeight?.let { put("max_height", kotlinx.serialization.json.JsonPrimitive(it)) }
            },
        )
    },
)

/** An encoder for large pictures in [codec], one of [largeVideoCodecs]; null where it does not open. */
expect fun createLargeVideoEncoder(codec: String, width: Int, height: Int, fps: Int, bitrate: Int): VideoEncoder?
