package ai.ciris.mobile.shared.calls.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.TimeSource

/**
 * Supplied media for test mode (CSD-134): a runner's own clip stands in for the
 * camera or a shared screen, and its own recording for the microphone, so a
 * scripted run records the real call pipeline (capture → encoder → node →
 * decoder → tile) with known pictures and sound in it. Only the SOURCE differs
 * from a real call: nothing here draws into the UI.
 *
 * Formats are the uncompressed ones, so no platform needs a decoder:
 *  - video: Y4M (YUV4MPEG2), 4:2:0, which is [VideoFrame]'s own I420;
 *    `ffmpeg -i in.mp4 -vf scale=640:360,fps=15 -pix_fmt yuv420p out.y4m`
 *  - audio: s16le mono PCM at [CallAudioFormat.SAMPLE_RATE], raw or in a WAV;
 *    `ffmpeg -i in.wav -ac 1 -ar 48000 -f s16le out.pcm`
 *
 * A file that cannot be used is REFUSED with a named [SuppliedMediaReason], never
 * replaced by the test pattern or the tone: a run that asked for its own clip and
 * silently got the pattern would record the wrong thing and call it right.
 *
 * Parsing is here, in common code, the same on every platform; a platform only
 * reads bytes ([MediaBytes]).
 */
interface MediaBytes {
    /** Bytes in the file. */
    val size: Long

    /** Exactly [length] bytes from [offset], or fewer only at the end of the file. */
    fun read(offset: Long, length: Int): ByteArray

    fun close()
}

/** A file already in memory: what the tests use, and what a platform may hand back for a small file. */
class ByteArrayMediaBytes(private val bytes: ByteArray) : MediaBytes {
    override val size: Long get() = bytes.size.toLong()

    override fun read(offset: Long, length: Int): ByteArray {
        if (offset >= bytes.size) return ByteArray(0)
        val from = offset.toInt()
        return bytes.copyOfRange(from, minOf(bytes.size, from + length))
    }

    override fun close() {}
}

/** Why a supplied file was refused. The wire token is what the runner and the screen's test tag carry. */
enum class SuppliedMediaReason(val token: String) {
    /** Supplied media exists only in test mode. */
    NOT_TEST_MODE("not_test_mode"),
    /** This platform has no place to read a file from (the browser). */
    NO_FILES_HERE("no_files_here"),
    NOT_FOUND("not_found"),
    UNREADABLE("unreadable"),
    /** More than one file in the media directory could be this device's (microphone.wav and microphone.pcm). */
    AMBIGUOUS("ambiguous"),
    EMPTY("empty"),
    TOO_LARGE("too_large"),
    /** The video file does not start with `YUV4MPEG2 `. */
    NOT_Y4M("not_y4m"),
    /** A Y4M header that is missing W, H or F, or carries one that does not parse. */
    BAD_HEADER("bad_header"),
    /** Y4M in another chroma layout than 4:2:0, or more than 8 bits a sample. */
    NOT_420("not_420"),
    /** Zero, odd or absurd dimensions: I420 needs even ones. */
    BAD_DIMENSIONS("bad_dimensions"),
    NO_FRAMES("no_frames"),
    /** Where a frame should start there is no `FRAME` marker. */
    BAD_FRAME("bad_frame"),
    /** The last frame stops before its planes end. */
    TRUNCATED("truncated"),
    /** A WAV that is not 16-bit integer PCM. */
    NOT_S16("not_s16"),
    NOT_MONO("not_mono"),
    /** A WAV at another sample rate than the call's. */
    WRONG_RATE("wrong_rate"),
    /** A RIFF file with no `fmt ` or no `data` chunk, or not a WAVE. */
    BAD_WAV("bad_wav"),
    /** Raw PCM that is plainly another format (a Y4M, an MP3, an MP4, Ogg or FLAC). */
    NOT_PCM("not_pcm"),
    /** Raw PCM of an odd number of bytes: not whole 16-bit samples. */
    ODD_LENGTH("odd_length"),
    /** The kind is not camera, microphone or screen. */
    UNKNOWN_KIND("unknown_kind"),
}

class SuppliedMediaException(val reason: SuppliedMediaReason, detail: String) :
    Exception("${reason.token}: $detail")

private fun refuse(reason: SuppliedMediaReason, detail: String): Nothing = throw SuppliedMediaException(reason, detail)

/**
 * A Y4M clip, indexed once on open: every frame's offset is found and checked, so
 * a truncated or garbled file is refused before the call starts, not halfway in.
 */
class Y4mClip private constructor(
    private val bytes: MediaBytes,
    val width: Int,
    val height: Int,
    val fpsNum: Int,
    val fpsDen: Int,
    private val frameOffsets: LongArray,
) {
    val frameCount: Int get() = frameOffsets.size

    /** Microseconds between frames, as the file says. */
    val frameIntervalUs: Long get() = 1_000_000L * fpsDen / fpsNum

    val description: String
        get() = "y4m ${width}x$height at $fpsNum/$fpsDen fps, $frameCount frames"

    /** Frame [index] (taken modulo [frameCount], so a run loops), stamped [timestampUs]. */
    fun frame(index: Int, timestampUs: Long): VideoFrame {
        val i = ((index % frameCount) + frameCount) % frameCount
        val ySize = width * height
        val cSize = ySize / 4
        val planes = bytes.read(frameOffsets[i], ySize + 2 * cSize)
        if (planes.size < ySize + 2 * cSize) refuse(SuppliedMediaReason.TRUNCATED, "frame $i ended early on reading")
        return VideoFrame(
            width, height,
            planes.copyOfRange(0, ySize),
            planes.copyOfRange(ySize, ySize + cSize),
            planes.copyOfRange(ySize + cSize, ySize + 2 * cSize),
            timestampUs,
        )
    }

    fun close() = bytes.close()

    companion object {
        private const val MAGIC = "YUV4MPEG2 "
        private const val MAX_HEADER = 1024
        private const val MAX_SIDE = 4096
        /** 4:2:0 at 8 bits, under each name the format gives it. No `C` at all means 420jpeg. */
        private val CHROMA_420 = setOf("420", "420jpeg", "420paldv", "420mpeg2")

        /** Parse the header and index the frames; throws [SuppliedMediaException] with the reason. */
        fun open(bytes: MediaBytes): Y4mClip {
            if (bytes.size == 0L) refuse(SuppliedMediaReason.EMPTY, "the file has no bytes")
            val head = bytes.read(0, MAX_HEADER)
            val magic = MAGIC.encodeToByteArray()
            if (head.size < magic.size || !head.copyOfRange(0, magic.size).contentEquals(magic)) {
                refuse(SuppliedMediaReason.NOT_Y4M, "does not start with '${MAGIC.trim()}'")
            }
            val nl = head.indexOf('\n'.code.toByte())
            if (nl < 0) refuse(SuppliedMediaReason.BAD_HEADER, "no end to the header line in its first $MAX_HEADER bytes")
            val tokens = head.decodeToString(magic.size, nl).split(' ').filter { it.isNotEmpty() }
            var w: Int? = null
            var h: Int? = null
            var fps: Pair<Int, Int>? = null
            var chroma = "420jpeg"
            for (t in tokens) {
                val v = t.substring(1)
                when (t[0]) {
                    'W' -> w = v.toIntOrNull() ?: refuse(SuppliedMediaReason.BAD_HEADER, "width '$v'")
                    'H' -> h = v.toIntOrNull() ?: refuse(SuppliedMediaReason.BAD_HEADER, "height '$v'")
                    'F' -> fps = ratio(v) ?: refuse(SuppliedMediaReason.BAD_HEADER, "frame rate '$v'")
                    'C' -> chroma = v
                    else -> {} // I (interlacing), A (aspect), X (comments): a picture is a picture
                }
            }
            val width = w ?: refuse(SuppliedMediaReason.BAD_HEADER, "no W (width)")
            val height = h ?: refuse(SuppliedMediaReason.BAD_HEADER, "no H (height)")
            val rate = fps ?: refuse(SuppliedMediaReason.BAD_HEADER, "no F (frame rate)")
            if (chroma !in CHROMA_420) refuse(SuppliedMediaReason.NOT_420, "colour space C$chroma; convert with -pix_fmt yuv420p")
            if (width <= 0 || height <= 0 || width % 2 != 0 || height % 2 != 0 || width > MAX_SIDE || height > MAX_SIDE) {
                refuse(SuppliedMediaReason.BAD_DIMENSIONS, "${width}x$height (I420 needs even sides, at most $MAX_SIDE)")
            }
            val frameBytes = width.toLong() * height * 3 / 2
            val offsets = ArrayList<Long>()
            var at = nl + 1L
            val marker = "FRAME".encodeToByteArray()
            while (at < bytes.size) {
                val fh = bytes.read(at, 256)
                if (fh.size < marker.size || !fh.copyOfRange(0, marker.size).contentEquals(marker)) {
                    refuse(SuppliedMediaReason.BAD_FRAME, "no FRAME marker at byte $at (frame ${offsets.size})")
                }
                val end = fh.indexOf('\n'.code.toByte())
                if (end < 0) refuse(SuppliedMediaReason.BAD_FRAME, "frame ${offsets.size}'s header does not end")
                val planes = at + end + 1
                if (planes + frameBytes > bytes.size) {
                    refuse(SuppliedMediaReason.TRUNCATED, "frame ${offsets.size} needs $frameBytes bytes, ${bytes.size - planes} remain")
                }
                offsets += planes
                at = planes + frameBytes
            }
            if (offsets.isEmpty()) refuse(SuppliedMediaReason.NO_FRAMES, "a header and no frames")
            return Y4mClip(bytes, width, height, rate.first, rate.second, offsets.toLongArray())
        }

        private fun ratio(v: String): Pair<Int, Int>? {
            val parts = v.split(':')
            if (parts.size != 2) return null
            val n = parts[0].toIntOrNull() ?: return null
            val d = parts[1].toIntOrNull() ?: return null
            return if (n > 0 && d > 0) n to d else null
        }
    }
}

/**
 * s16le mono PCM at the call's rate: a WAV (`RIFF`…`WAVE`) is read from its
 * header, anything else is taken as raw samples. Raw has no header to say its
 * rate, so 48 kHz is the runner's promise; plainly-other formats are refused.
 */
class PcmClip private constructor(
    private val bytes: MediaBytes,
    private val dataOffset: Long,
    val samples: Long,
    val container: String,
) {
    val description: String
        get() = "$container s16le mono ${CallAudioFormat.SAMPLE_RATE} Hz, $samples samples " +
            "(${samples * 1000 / CallAudioFormat.SAMPLE_RATE} ms)"

    /** [count] samples from sample [start], wrapping to the beginning at the end: a loop with no gap. */
    fun samples(start: Long, count: Int): ShortArray {
        val out = ShortArray(count)
        var filled = 0
        var pos = ((start % samples) + samples) % samples
        while (filled < count) {
            val n = minOf((count - filled).toLong(), samples - pos).toInt()
            val raw = bytes.read(dataOffset + pos * 2, n * 2)
            if (raw.size < n * 2) refuse(SuppliedMediaReason.TRUNCATED, "samples at $pos ended early on reading")
            for (i in 0 until n) {
                out[filled + i] = ((raw[2 * i].toInt() and 0xFF) or (raw[2 * i + 1].toInt() shl 8)).toShort()
            }
            filled += n
            pos = (pos + n) % samples
        }
        return out
    }

    fun close() = bytes.close()

    companion object {
        fun open(bytes: MediaBytes): PcmClip {
            if (bytes.size == 0L) refuse(SuppliedMediaReason.EMPTY, "the file has no bytes")
            val head = bytes.read(0, 12)
            if (head.size >= 4 && head.decodeToString(0, 4) == "RIFF") return wav(bytes, head)
            sniff(head)?.let { refuse(SuppliedMediaReason.NOT_PCM, "this looks like $it; convert with -ac 1 -ar 48000 -f s16le") }
            if (bytes.size % 2 != 0L) refuse(SuppliedMediaReason.ODD_LENGTH, "${bytes.size} bytes is not whole 16-bit samples")
            return PcmClip(bytes, 0, bytes.size / 2, "pcm")
        }

        private fun sniff(head: ByteArray): String? {
            fun starts(s: String) = head.size >= s.length && head.decodeToString(0, s.length) == s
            return when {
                starts("YUV4MPEG2") -> "a Y4M video"
                starts("ID3") -> "an MP3"
                starts("OggS") -> "an Ogg file"
                starts("fLaC") -> "a FLAC file"
                head.size >= 8 && head.decodeToString(4, 8) == "ftyp" -> "an MP4"
                else -> null
            }
        }

        private fun wav(bytes: MediaBytes, head: ByteArray): PcmClip {
            if (head.size < 12 || head.decodeToString(8, 12) != "WAVE") refuse(SuppliedMediaReason.BAD_WAV, "a RIFF file that is not a WAVE")
            var at = 12L
            var fmtSeen = false
            while (at + 8 <= bytes.size) {
                val ch = bytes.read(at, 8)
                val id = ch.decodeToString(0, 4)
                val size = le32(ch, 4)
                val body = at + 8
                when (id) {
                    "fmt " -> {
                        val f = bytes.read(body, minOf(size, 40L).toInt())
                        if (f.size < 16) refuse(SuppliedMediaReason.BAD_WAV, "a fmt chunk of ${f.size} bytes")
                        var format = le16(f, 0)
                        // WAVE_FORMAT_EXTENSIBLE: the real format is the subformat GUID's first two bytes.
                        if (format == 0xFFFE && f.size >= 26) format = le16(f, 24)
                        val channels = le16(f, 2)
                        val rate = le32(f, 4)
                        val bits = le16(f, 14)
                        if (format != 1 || bits != 16) refuse(SuppliedMediaReason.NOT_S16, "format $format at $bits bits; convert with -c:a pcm_s16le")
                        if (channels != 1) refuse(SuppliedMediaReason.NOT_MONO, "$channels channels; convert with -ac 1")
                        if (rate != CallAudioFormat.SAMPLE_RATE.toLong()) {
                            refuse(SuppliedMediaReason.WRONG_RATE, "$rate Hz, the call is ${CallAudioFormat.SAMPLE_RATE}; convert with -ar ${CallAudioFormat.SAMPLE_RATE}")
                        }
                        fmtSeen = true
                    }
                    "data" -> {
                        if (!fmtSeen) refuse(SuppliedMediaReason.BAD_WAV, "a data chunk before any fmt chunk")
                        // A streamed WAV may say 0 or 0xFFFFFFFF: the data then runs to the end of the file.
                        val avail = bytes.size - body
                        val len = if (size == 0L || size > avail) avail else size
                        val samples = len / 2
                        if (samples == 0L) refuse(SuppliedMediaReason.EMPTY, "a WAV with no samples")
                        return PcmClip(bytes, body, samples, "wav")
                    }
                }
                at = body + size + (size and 1) // chunks are padded to an even length
            }
            refuse(SuppliedMediaReason.BAD_WAV, if (fmtSeen) "no data chunk" else "no fmt chunk")
        }

        private fun le16(b: ByteArray, i: Int) = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)
        private fun le32(b: ByteArray, i: Int): Long =
            (le16(b, i).toLong()) or (le16(b, i + 2).toLong() shl 16)
    }
}

/**
 * The size a [width]x[height] picture is sent at with [maxW] and [maxH] as the
 * box's two sides: the call's one rule ([VideoSizing.sentSize]), so a portrait
 * clip gets the same room as a landscape one.
 */
fun fitWithin(width: Int, height: Int, maxW: Int, maxH: Int): Pair<Int, Int> =
    VideoSizing.sentSize(width, height, 0, VideoBox(maxOf(maxW, maxH), minOf(maxW, maxH))).let { it.width to it.height }

/** Nearest-neighbour I420 scaling: a test clip needs the right size, not a filter. */
fun VideoFrame.scaledTo(w: Int, h: Int): VideoFrame {
    if (w == width && h == height) return this
    fun plane(src: ByteArray, sw: Int, sh: Int, dw: Int, dh: Int): ByteArray {
        val out = ByteArray(dw * dh)
        for (r in 0 until dh) {
            val sr = (r.toLong() * sh / dh).toInt() * sw
            for (c in 0 until dw) out[r * dw + c] = src[sr + (c.toLong() * sw / dw).toInt()]
        }
        return out
    }
    return VideoFrame(
        w, h,
        plane(y, width, height, w, h),
        plane(u, width / 2, height / 2, w / 2, h / 2),
        plane(v, width / 2, height / 2, w / 2, h / 2),
        timestampUs,
    )
}

/**
 * A [VideoSource] that plays a [Y4mClip] in a loop at the clip's own frame rate,
 * at the size the call sends it ([fitWithin] of [maxW] and [maxH], the call's rule). Timestamps keep rising
 * across loops, so the encoder's keyframe clock never runs backwards.
 *
 * A read that fails mid-call (the file deleted under it) stops the source and
 * calls [onFailure]: the picture stops, as a camera unplugged would.
 */
class FileVideoSource(
    private val scope: CoroutineScope,
    private val clip: Y4mClip,
    override val kind: VideoKind,
    maxW: Int,
    maxH: Int,
    private val onFailure: (SuppliedMediaException) -> Unit = {},
) : VideoSource {
    val sendWidth: Int
    val sendHeight: Int

    init {
        val (w, h) = fitWithin(clip.width, clip.height, maxW, maxH)
        sendWidth = w
        sendHeight = h
    }

    private var job: Job? = null
    private var n = 0L

    override fun start(onFrame: (VideoFrame) -> Unit) {
        if (job != null) return
        job = scope.launch {
            val t0 = TimeSource.Monotonic.markNow()
            while (isActive) {
                val frame = try {
                    nextFrame()
                } catch (e: SuppliedMediaException) {
                    onFailure(e)
                    break
                }
                onFrame(frame)
                // Paced against the start, so the rate is the file's, not the file's plus the work.
                val due = (n * clip.frameIntervalUs).microseconds - t0.elapsedNow()
                if (due.isPositive()) delay(due)
            }
        }
    }

    internal fun nextFrame(): VideoFrame {
        val f = clip.frame((n % clip.frameCount).toInt(), n * clip.frameIntervalUs).resampled(sendWidth, sendHeight)
        n++
        return f
    }

    override fun stop() {
        job?.cancel()
        job = null
        clip.close()
    }
}

/**
 * An [AudioSource] that plays a [PcmClip] in a loop, one 20 ms frame of
 * [CallAudioFormat.FRAME_SAMPLES] at a time, paced as the tone is ([FramePace]).
 */
class FileAudioSource internal constructor(
    private val scope: CoroutineScope,
    private val clip: PcmClip,
    private val pace: () -> FramePace,
    private val onFailure: (SuppliedMediaException) -> Unit,
) : AudioSource {
    constructor(scope: CoroutineScope, clip: PcmClip, onFailure: (SuppliedMediaException) -> Unit = {}) : this(scope, clip, { FramePace() }, onFailure)

    private var job: Job? = null
    private var position = 0L

    override fun start(onFrame: (ShortArray) -> Unit) {
        if (job != null) return
        job = scope.launch {
            val pace = pace()
            while (isActive) {
                pace.next()
                val frame = try {
                    nextFrame()
                } catch (e: SuppliedMediaException) {
                    onFailure(e)
                    break
                }
                onFrame(frame)
            }
        }
    }

    internal fun nextFrame(): ShortArray {
        val f = clip.samples(position, CallAudioFormat.FRAME_SAMPLES)
        position = (position + CallAudioFormat.FRAME_SAMPLES) % clip.samples
        return f
    }

    override fun stop() {
        job?.cancel()
        job = null
        clip.close()
    }
}
