package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.calls.Layer
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.TestAutomation
import com.sun.jna.Callback
import com.sun.jna.CallbackThreadInitializer
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import com.sun.jna.ptr.PointerByReference
import org.bytedeco.ffmpeg.avcodec.AVCodecContext
import org.bytedeco.ffmpeg.avcodec.AVPacket
import org.bytedeco.ffmpeg.avutil.AVBufferRef
import org.bytedeco.ffmpeg.avutil.AVDictionary
import org.bytedeco.ffmpeg.avutil.AVFrame
import org.bytedeco.ffmpeg.global.avcodec.AV_CODEC_FLAG_LOW_DELAY
import org.bytedeco.ffmpeg.global.avcodec.AV_CODEC_ID_H264
import org.bytedeco.ffmpeg.global.avcodec.av_new_packet
import org.bytedeco.ffmpeg.global.avcodec.av_packet_alloc
import org.bytedeco.ffmpeg.global.avcodec.av_packet_free
import org.bytedeco.ffmpeg.global.avcodec.av_packet_unref
import org.bytedeco.ffmpeg.global.avcodec.avcodec_alloc_context3
import org.bytedeco.ffmpeg.global.avcodec.avcodec_find_decoder
import org.bytedeco.ffmpeg.global.avcodec.avcodec_free_context
import org.bytedeco.ffmpeg.global.avcodec.avcodec_open2
import org.bytedeco.ffmpeg.global.avcodec.avcodec_receive_frame
import org.bytedeco.ffmpeg.global.avcodec.avcodec_send_packet
import org.bytedeco.ffmpeg.global.avutil.AV_HWDEVICE_TYPE_VIDEOTOOLBOX
import org.bytedeco.ffmpeg.global.avutil.AV_PIX_FMT_NV12
import org.bytedeco.ffmpeg.global.avutil.AV_PIX_FMT_VIDEOTOOLBOX
import org.bytedeco.ffmpeg.global.avutil.av_buffer_unref
import org.bytedeco.ffmpeg.global.avutil.av_frame_alloc
import org.bytedeco.ffmpeg.global.avutil.av_frame_free
import org.bytedeco.ffmpeg.global.avutil.av_frame_unref
import org.bytedeco.ffmpeg.global.avutil.av_hwdevice_ctx_create
import org.bytedeco.ffmpeg.global.avutil.av_hwframe_transfer_data
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.IntPointer
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * H.264 by the Mac's own hardware, both ways (CSD-134 §2.9).
 *
 * OFF, and only a test turns it on: whether the app may send and show H.264 this way, beside
 * Cisco's library, is the owner's to decide (the licence). The switch is here and nowhere else:
 * test mode, on a Mac, with `CIRIS_TEST_APPLE_H264=1`.
 */
internal object AppleH264 {
    val on: Boolean by lazy {
        System.getenv("CIRIS_TEST_APPLE_H264") == "1" && TestAutomation.isEnabled() &&
            System.getProperty("os.name").orEmpty().startsWith("Mac")
    }.also {
        // On a node that does not say yet what everybody can show, the runner says it: `CIRIS_TEST_VIDEO_SHOWS=2160`,
        // and with `CIRIS_TEST_VIDEO_BUDGET=<bytes>` a whole `video_limits` for a node that sends none.
        val lines = System.getenv("CIRIS_TEST_VIDEO_SHOWS")?.toIntOrNull()
        val budget = System.getenv("CIRIS_TEST_VIDEO_BUDGET")?.toIntOrNull()
        // `CIRIS_TEST_VIDEO_PATH=local` where a node words the way wrongly (the first build with `video_limits` says `relayed` on one Mac).
        val way = System.getenv("CIRIS_TEST_VIDEO_PATH")?.takeIf { it.isNotBlank() }
        if ((lines != null || way != null) && System.getenv("CIRIS_TEST_APPLE_H264") == "1" && TestAutomation.isEnabled()) pretendLimits = { said ->
            (said ?: budget?.let { VideoLimits(true, it, null, "local") })
                ?.let { if (it.shows == null && lines != null) it.copy(shows = listOf(Shows(H264, lines))) else it }
                // Nobody linked stays nobody linked.
                ?.let { if (way != null && it.path != null) it.copy(path = way) else it }
        }
    }

    fun encoder(width: Int, height: Int, fps: Int, bitrate: Int): VideoEncoder? = if (!on) null else try {
        AppleVideoEncoder(width, height, fps, bitrate)
    } catch (t: Throwable) { // no such library, or no hardware encoder at this size
        PlatformLogger.w("CallVideo", "[video] Apple's H.264 encoder ${width}x$height did not open: ${errorForLog(t)}")
        null
    }

    fun decoder(): VideoDecoder? = if (!on || !Ffmpeg.loaded) null else try {
        AppleVideoDecoder()
    } catch (e: Throwable) { // a library or a class that isn't there, too: the next decoder is tried
        PlatformLogger.w("CallVideo", "[video] the hardware H.264 decoder did not open: ${errorForLog(e)}")
        null
    }
}

/** Apple's frameworks, as this file calls them. Every constant is read from the library, none is typed off a header. */
private object Apple {
    private const val AT = "/System/Library/Frameworks/"
    val toolbox: NativeLibrary = NativeLibrary.getInstance("${AT}VideoToolbox.framework/VideoToolbox")
    val media: NativeLibrary = NativeLibrary.getInstance("${AT}CoreMedia.framework/CoreMedia")
    val pictures: NativeLibrary = NativeLibrary.getInstance("${AT}CoreVideo.framework/CoreVideo")
    val core: NativeLibrary = NativeLibrary.getInstance("${AT}CoreFoundation.framework/CoreFoundation")

    fun NativeLibrary.constant(name: String): Pointer = getGlobalVariableAddress(name).getPointer(0)
    fun NativeLibrary.int(name: String, vararg a: Any?): Int = getFunction(name).invokeInt(a)
    fun NativeLibrary.long(name: String, vararg a: Any?): Long = getFunction(name).invokeLong(a)
    fun NativeLibrary.pointer(name: String, vararg a: Any?): Pointer? = getFunction(name).invokePointer(a)
    fun NativeLibrary.call(name: String, vararg a: Any?) = getFunction(name).invokeVoid(a)

    val yes = core.constant("kCFBooleanTrue")
    val no = core.constant("kCFBooleanFalse")

    fun release(p: Pointer?) { if (p != null) core.call("CFRelease", p) }
    private const val SINT32 = 3L
    fun number(x: Int): Pointer = checkNotNull(core.pointer("CFNumberCreate", null, NativeLong(SINT32), IntByReference(x)))

    fun dictionary(vararg entries: Pair<Pointer, Pointer>): Pointer {
        val k = Memory(8L * entries.size)
        val v = Memory(8L * entries.size)
        entries.forEachIndexed { i, (key, value) -> k.setPointer(8L * i, key); v.setPointer(8L * i, value) }
        return checkNotNull(
            core.pointer(
                "CFDictionaryCreate", null, k, v, NativeLong(entries.size.toLong()),
                core.getGlobalVariableAddress("kCFTypeDictionaryKeyCallBacks"), core.getGlobalVariableAddress("kCFTypeDictionaryValueCallBacks"),
            ),
        )
    }

    @Structure.FieldOrder("value", "timescale", "flags", "epoch")
    open class Time : Structure() {
        @JvmField var value = 0L
        @JvmField var timescale = 0
        @JvmField var flags = 0
        @JvmField var epoch = 0L
        class ByValue : Time(), Structure.ByValue
    }

    fun time(value: Long, scale: Int) = Time.ByValue().also { it.value = value; it.timescale = scale; it.flags = 1 }
    /** `kCMTimeInvalid`: no time at all, which to `CompleteFrames` means every frame. */
    fun never() = Time.ByValue()

    /** `VTCompressionOutputCallback`. */
    interface Output : Callback {
        fun invoke(refcon: Pointer?, frame: Pointer?, status: Int, info: Int, sample: Pointer?)
    }
}

/**
 * VideoToolbox's hardware encoder, called directly: the bundled FFmpeg's wrapper of the same
 * encoder keeps every picture for two frames (67 ms at 30 a second, against 18; `spike/video4k`).
 * The bytes come on a thread of Apple's.
 */
internal class AppleVideoEncoder(private val width: Int, private val height: Int, private val fps: Int, bitrate: Int) : VideoEncoder {
    override val codecId = CallVideoCodec.TEMPORAL_LAYERED
    override val codecName = H264

    private val session: Pointer
    private val packetizer = H264Packetizer()
    private val waiting = java.util.concurrent.ConcurrentHashMap<Long, (EncodedChunk) -> Unit>()
    private val lost = AtomicLong()
    private var n = 0L
    private var closed = false

    // Held as long as the session lives: a callback the collector took away is a crash.
    private val output = object : Apple.Output {
        override fun invoke(refcon: Pointer?, frame: Pointer?, status: Int, info: Int, sample: Pointer?) {
            val to = waiting.remove(Pointer.nativeValue(frame)) ?: return
            try {
                if (status != 0 || sample == null) { lost.incrementAndGet(); return }
                to(chunk(sample))
            } catch (t: Throwable) { // nothing may be thrown into Apple's thread
                lost.incrementAndGet()
            }
        }
    }

    init {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) { "I420 needs even dimensions" }
        with(Apple) {
            Native.setCallbackThreadInitializer(output, CallbackThreadInitializer(true, false, "call-video-encoder"))
            val planar = number(Y420)
            val w = number(width)
            val h = number(height)
            val spec = dictionary(toolbox.constant("kVTVideoEncoderSpecification_RequireHardwareAcceleratedVideoEncoder") to yes)
            val source = dictionary(
                pictures.constant("kCVPixelBufferPixelFormatTypeKey") to planar,
                pictures.constant("kCVPixelBufferWidthKey") to w,
                pictures.constant("kCVPixelBufferHeightKey") to h,
            )
            val ref = PointerByReference()
            val r = toolbox.int("VTCompressionSessionCreate", null, width, height, AVC1, spec, source, null, output, null, ref)
            listOf(spec, source, planar, w, h).forEach { release(it) }
            check(r == 0 && ref.value != null) { "VTCompressionSessionCreate $r" }
            session = ref.value
            set("RealTime", yes)
            set("AllowFrameReordering", no)
            set("ProfileLevel", toolbox.constant("kVTProfileLevel_H264_High_AutoLevel"))
            set("ExpectedFrameRate", fps)
            // Keyframes are the caller's.
            set("MaxKeyFrameInterval", fps * 3600)
            set("AverageBitRate", bitrate)
        }
    }

    private fun set(name: String, value: Pointer) = with(Apple) {
        val status = toolbox.int("VTSessionSetProperty", session, toolbox.constant("kVTCompressionPropertyKey_$name"), value)
        if (status != 0) PlatformLogger.w("CallVideo", "[video] the encoder refused $name: OSStatus $status")
    }

    private fun set(name: String, value: Int) {
        val x = Apple.number(value)
        set(name, x)
        Apple.release(x)
    }

    override val inside: Int get() = waiting.size

    @Synchronized
    override fun rate(bitsPerSecond: Int) { if (!closed) set("AverageBitRate", bitsPerSecond) }

    @Synchronized
    override fun encode(frame: VideoFrame, forceKeyframe: Boolean, onChunk: (EncodedChunk) -> Unit) {
        if (closed) return
        require(frame.width == width && frame.height == height) { "encoder is ${width}x$height, frame ${frame.width}x${frame.height}" }
        with(Apple) {
            val ref = PointerByReference()
            val pool = toolbox.pointer("VTCompressionSessionGetPixelBufferPool", session) ?: return
            if (pictures.int("CVPixelBufferPoolCreatePixelBuffer", null, pool, ref) != 0) return
            val picture = ref.value
            try {
                pictures.int("CVPixelBufferLockBaseAddress", picture, 0L)
                plane(picture, 0, frame.y, width, height)
                plane(picture, 1, frame.u, width / 2, height / 2)
                plane(picture, 2, frame.v, width / 2, height / 2)
                pictures.int("CVPixelBufferUnlockBaseAddress", picture, 0L)
                val options = if (forceKeyframe) dictionary(toolbox.constant("kVTEncodeFrameOptionKey_ForceKeyFrame") to yes) else null
                val id = ++n // never 0: it travels as a pointer
                waiting[id] = onChunk
                val r = toolbox.int("VTCompressionSessionEncodeFrame", session, picture, time(id, fps), time(1, fps), options, Pointer(id), null)
                if (r != 0) waiting -= id
                release(options)
            } finally {
                release(picture)
            }
        }
    }

    private fun plane(picture: Pointer, i: Int, from: ByteArray, w: Int, h: Int) = with(Apple) {
        val to = pictures.pointer("CVPixelBufferGetBaseAddressOfPlane", picture, NativeLong(i.toLong())) ?: return
        val line = pictures.long("CVPixelBufferGetBytesPerRowOfPlane", picture, NativeLong(i.toLong()))
        if (line == w.toLong()) to.write(0, from, 0, w * h) else for (y in 0 until h) to.write(y * line, from, y * w, w)
    }

    private fun chunk(sample: Pointer): EncodedChunk = with(Apple) {
        val data = checkNotNull(media.pointer("CMSampleBufferGetDataBuffer", sample)) { "no bytes" }
        val bytes = ByteArray(media.long("CMBlockBufferGetDataLength", data).toInt())
        check(media.int("CMBlockBufferCopyDataBytes", data, NativeLong(0), NativeLong(bytes.size.toLong()), bytes) == 0) { "copy" }
        // Four bytes of length before each unit, which become a start code of the same four.
        var at = 0
        var key = false
        while (at + 4 < bytes.size) {
            val size = (bytes[at].toInt() and 0xFF shl 24) or (bytes[at + 1].toInt() and 0xFF shl 16) or (bytes[at + 2].toInt() and 0xFF shl 8) or (bytes[at + 3].toInt() and 0xFF)
            check(size > 0 && size <= bytes.size - at - 4) { "a unit of $size" }
            if (bytes[at + 4].toInt() and 0x1F == IDR) key = true
            bytes[at] = 0; bytes[at + 1] = 0; bytes[at + 2] = 0; bytes[at + 3] = 1
            at += 4 + size
        }
        if (!key) return EncodedChunk(Layer.BASE, bytes, false)
        // The parameter sets stand beside the stream here, and go before every keyframe.
        val format = media.pointer("CMSampleBufferGetFormatDescription", sample)
        var head = ByteArray(0)
        for (i in 0L..1L) {
            val set = PointerByReference()
            val size = LongByReference()
            check(media.int("CMVideoFormatDescriptionGetH264ParameterSetAtIndex", format, NativeLong(i), set, size, null, null) == 0) { "parameter set $i" }
            head += byteArrayOf(0, 0, 0, 1) + set.value.getByteArray(0, size.value.toInt())
        }
        return EncodedChunk(Layer.BASE, packetizer.accessUnit(head + bytes, true), true)
    }

    @Synchronized
    override fun finish(onChunk: (EncodedChunk) -> Unit, onDrained: () -> Unit) {
        // Returns when every picture's bytes were handed over.
        if (!closed) Apple.toolbox.int0("VTCompressionSessionCompleteFrames", session, Apple.never())
        onDrained()
    }

    private fun NativeLibrary.int0(name: String, vararg a: Any?) = getFunction(name).invokeInt(a)

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        waiting.clear()
        // Invalidate waits for a callback that is running; none comes after it.
        Apple.toolbox.getFunction("VTCompressionSessionInvalidate").invokeVoid(arrayOf<Any?>(session))
        Apple.release(session)
        lost.get().let { if (it > 0) PlatformLogger.w("CallVideo", "[video] the encoder lost $it pictures") }
    }

    private companion object {
        const val Y420 = 0x79343230 // 'y420': three planes, as VideoFrame has them
        const val AVC1 = 0x61766331 // 'avc1'
        const val IDR = 5
    }
}

/** H.264 decoded by the Mac's hardware through the bundled FFmpeg: brightness, and U and V in turns, as the hardware gives them. */
internal class AppleVideoDecoder : VideoDecoder {
    private val ctx: AVCodecContext
    private val packet: AVPacket = av_packet_alloc()
    private val frame: AVFrame = av_frame_alloc()
    private val here: AVFrame = av_frame_alloc()
    private val i420 = ToI420()
    private var closed = false

    /** A picture's memory is used again [RING] pictures later: by then the stage has drawn newer ones. */
    private val ring = arrayOfNulls<Array<ByteArray>>(RING)
    private var turn = 0

    init {
        val codec = checkNotNull(avcodec_find_decoder(AV_CODEC_ID_H264)) { "no H.264 in this FFmpeg" }
        ctx = avcodec_alloc_context3(codec)
        val device = AVBufferRef(null)
        if (av_hwdevice_ctx_create(device, AV_HWDEVICE_TYPE_VIDEOTOOLBOX, null as String?, null, 0) < 0) {
            avcodec_free_context(ctx)
            error("no VideoToolbox device")
        }
        ctx.hw_device_ctx(device) // the context's from here on
        ctx.get_format(HARDWARE)
        ctx.thread_count(1)
        ctx.flags(ctx.flags() or AV_CODEC_FLAG_LOW_DELAY)
        if (avcodec_open2(ctx, codec, null as AVDictionary?) < 0) {
            avcodec_free_context(ctx)
            error("would not open")
        }
    }

    @Synchronized
    override fun decode(layer: Layer, bytes: ByteArray, onFrame: (VideoFrame) -> Unit) {
        if (closed || bytes.isEmpty() || av_new_packet(packet, bytes.size) < 0) return
        packet.data().position(0).put(bytes, 0, bytes.size)
        val sent = avcodec_send_packet(ctx, packet)
        av_packet_unref(packet)
        if (sent < 0) return // a damaged chunk: the next keyframe recovers
        while (avcodec_receive_frame(ctx, frame) == 0) {
            val now = System.nanoTime() / 1000
            val w = frame.width() and 1.inv()
            val h = frame.height() and 1.inv()
            if (w <= 0 || h <= 0) continue
            if (frame.format() != AV_PIX_FMT_VIDEOTOOLBOX) { // the hardware would not have this stream
                onFrame(i420.convert(frame, w, h, now))
                continue
            }
            av_frame_unref(here)
            if (av_hwframe_transfer_data(here, frame, 0) < 0) continue
            if (here.format() != AV_PIX_FMT_NV12) { onFrame(i420.convert(here, w, h, now)); continue }
            val (y, uv) = memory(w, h)
            plane(0, y, w, h)
            plane(1, uv, w, h / 2)
            onFrame(VideoFrame.nv12(w, h, y, uv, now))
        }
    }

    private fun memory(w: Int, h: Int): Array<ByteArray> {
        turn = (turn + 1) % RING
        ring[turn]?.let { if (it[0].size == w * h) return it }
        return arrayOf(ByteArray(w * h), ByteArray(w * h / 2)).also { ring[turn] = it }
    }

    private fun plane(i: Int, to: ByteArray, w: Int, h: Int) {
        val from = BytePointer(here.data(i))
        val line = here.linesize(i)
        if (line == w) from.get(to, 0, w * h) else for (row in 0 until h) from.position(row.toLong() * line).get(to, row * w, w)
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        i420.close()
        avcodec_free_context(ctx)
        av_frame_free(frame)
        av_frame_free(here)
        av_packet_free(packet)
        ring.fill(null)
    }

    private companion object {
        const val RING = 6

        /** Takes the hardware's pictures where they are offered. One for the process: it must outlive every context. */
        val HARDWARE = object : AVCodecContext.Get_format_AVCodecContext_IntPointer() {
            override fun call(s: AVCodecContext, formats: IntPointer): Int {
                var i = 0L
                while (formats.get(i) != -1) { if (formats.get(i) == AV_PIX_FMT_VIDEOTOOLBOX) return AV_PIX_FMT_VIDEOTOOLBOX; i++ }
                return formats.get(0)
            }
        }
    }
}

actual fun largeVideoCodecs(): List<String> = if (AppleH264.on) listOf(H264) else emptyList()

/**
 * Said only with the test switch: everybody's app says it once it is measured on the machine it runs on. The Mac's hardware
 * decodes 2160 lines in 7 ms (M4); AV1 is decoded in software here, which is known to keep up at 720.
 */
actual fun deviceShows(): List<Shows>? =
    // Drawn as bitmaps, 2160 lines come half as often and half a second late; 1080 take 5 ms each.
    if (AppleH264.on) listOf(Shows(H264, if (PictureWay.here.drawsLarge()) 2160 else 1080), Shows(AV1, 720)) else null

/** Asked of macOS itself, and only where large pictures may be sent. */
actual fun devicePower(): DevicePower = if (!AppleH264.on) DevicePower() else macPower() ?: DevicePower()

/** Null where macOS did not answer. */
internal fun macPower(): DevicePower? = try {
    val objc = NativeLibrary.getInstance("objc")
    val send = objc.getFunction("objc_msgSend")
    fun word(name: String) = objc.getFunction("sel_registerName").invokePointer(arrayOf(name))
    NativeLibrary.getInstance("/System/Library/Frameworks/Foundation.framework/Foundation")
    val info = send.invokePointer(arrayOf(objc.getFunction("objc_getClass").invokePointer(arrayOf("NSProcessInfo")), word("processInfo")))
    val heat = send.invokeLong(arrayOf(info, word("thermalState")))

    val kit = NativeLibrary.getInstance("/System/Library/Frameworks/IOKit.framework/IOKit")
    val core = NativeLibrary.getInstance("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation")
    val all: Pointer? = kit.getFunction("IOPSCopyPowerSourcesInfo").invokePointer(emptyArray())
    try {
        // The word belongs to `all` and goes with it: read before that is let go.
        val from = kit.getFunction("IOPSGetProvidingPowerSourceType").invokePointer(arrayOf<Any?>(all))
        val text = ByteArray(64)
        val utf8 = 0x08000100
        val said = from != null && core.getFunction("CFStringGetCString").invokeInt(arrayOf<Any?>(from, text, com.sun.jna.NativeLong(64), utf8)) and 0xFF != 0
        DevicePower(said && com.sun.jna.Native.toString(text) == "Battery Power", DevicePower.appleHeat(heat))
    } finally {
        if (all != null) core.getFunction("CFRelease").invokeVoid(arrayOf<Any?>(all))
    }
} catch (t: Throwable) { // no such library or word: another system, or another macOS
    PlatformLogger.w("CallVideo", "[video] macOS did not say how warm it is: ${t::class.simpleName}")
    null
}

actual fun createLargeVideoEncoder(codec: String, width: Int, height: Int, fps: Int, bitrate: Int): VideoEncoder? =
    if (codec == H264) AppleH264.encoder(width, height, fps, bitrate) else null
