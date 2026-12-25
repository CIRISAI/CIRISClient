package ai.ciris.mobile.shared.calls.media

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
class VideoFrame(
    val width: Int,
    val height: Int,
    val y: ByteArray,
    val u: ByteArray,
    val v: ByteArray,
    val timestampUs: Long,
    /**
     * How far clockwise this picture must still be turned to stand upright: 0,
     * 90, 180 or 270. A source that knows how the device is held and has not
     * turned the pixels itself says so here; the call turns them before it
     * encodes ([sentWithin]), so nothing sideways is ever sent. Decoders give 0.
     */
    val rotation: Int = 0,
) {
    init {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) { "I420 needs even dimensions" }
        require(y.size == width * height && u.size == width * height / 4 && v.size == u.size) { "plane sizes" }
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
    fun start(onFrame: (VideoFrame) -> Unit)
    fun stop()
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
        if (frame.width == w && frame.height == h) {
            // No encoder at this size: the frame is not sent, and the next size change tries again.
            inner?.encode(frame, forceKeyframe, onChunk)
            return
        }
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
    private var keyframeDue = true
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

    fun start() {
        if (encoder != null && source != null) {
            // What a camera or a screen hands over is its own business; what is sent is one
            // rule's (VideoSize.kt): upright, inside the stream's box, even.
            val box = VideoBox.of(source.kind)
            source.start { captured ->
                if (cameraOff) return@start
                val frame = captured.sentWithin(box)
                sendStats.captured(captured, frame)
                preview?.invoke(frame)
                // Not sendable yet (the node has not said ready, or the call is over its size
                // for video): nothing is encoded, and the first frame that is sent is a keyframe.
                if (!canSend()) {
                    keyframeDue = true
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
                val force = keyframeDue || resized || cut || frame.timestampUs - lastKeyframeUs >= KEYFRAME_INTERVAL_US
                keyframeDue = false
                if (force) lastKeyframeUs = frame.timestampUs
                sendStats.encoding(force, changed, cut)
                // One frame that will not encode costs that frame, never the stream: thrown
                // here it ended the source's loop, so no frame was sent again.
                try {
                    encoder.encode(frame, force) { chunk ->
                        publish(OutgoingFrame(encoder.codecId, chunk.layer, chunk.bytes))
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
            val dec = newDecoder(codecId)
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
        listener?.cancel()
        listener = null
        encoder?.close()
        streams.values.forEach { it.decoder.close() }
        streams.clear()
    }

    companion object {
        /** Two seconds: how long a late joiner waits for a picture at most. */
        const val KEYFRAME_INTERVAL_US = 2_000_000L
    }

    private fun streamKey(id: ByteArray) = id.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}

/** A decoded picture as a Compose image, for a tile. */
expect fun VideoFrame.toImageBitmap(): androidx.compose.ui.graphics.ImageBitmap
