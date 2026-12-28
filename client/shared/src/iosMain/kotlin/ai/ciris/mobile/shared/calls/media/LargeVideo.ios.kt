package ai.ciris.mobile.shared.calls.media

import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.TestAutomation
import platform.Foundation.NSProcessInfo
import platform.Foundation.thermalState
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceBatteryState
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Shader
import org.jetbrains.skia.impl.Managed

/**
 * A picture from the phone's hardware decoder drawn from its two planes, its colours made by the shader where it is
 * drawn (CSD-134 §2.9; the computer's is PlanesPainter). A phone always draws with its graphics chip, so there is no
 * trial here: a shader that does not compile, or fails once, is given up for the bitmap every version drew.
 *
 * Every Skia object made here is closed here: each holds the picture's pixels where the collector does not see them.
 */
private class PairsPainter(private val frame: VideoFrame, private val uv: ByteArray) : Painter() {
    override val intrinsicSize = Size(frame.width.toFloat(), frame.height.toFloat())

    override fun DrawScope.onDraw() {
        if (size.width <= 0f || size.height <= 0f) return
        val effect = pairs ?: return
        val held = ArrayList<Managed>(8)
        fun <T : Managed> T.hold(): T = also { held += it }
        try {
            fun plane(bytes: ByteArray, w: Int, h: Int, type: ColorType, alpha: ColorAlphaType, line: Int): Shader =
                Image.makeRaster(ImageInfo(w, h, type, alpha), bytes, line).hold().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, null).hold()
            val y = plane(frame.y, frame.width, frame.height, ColorType.ALPHA_8, ColorAlphaType.PREMUL, frame.width)
            val both = plane(uv, frame.width / 2, frame.height / 2, ColorType.R8G8_UNORM, ColorAlphaType.OPAQUE, frame.width)
            val scale = Data.makeFromBytes(PlaneShaders.scale(frame.width / size.width, frame.height / size.height)).hold()
            val paint = Paint().hold()
            paint.shader = effect.makeShader(scale, arrayOf<Shader?>(y, both), null).hold()
            drawIntoCanvas { it.nativeCanvas.drawRect(Rect.makeWH(size.width, size.height), paint) }
        } catch (e: Exception) {
            failed("${e::class.simpleName} while drawing")
        } finally {
            held.asReversed().forEach { it.close() }
        }
    }
}

@kotlin.concurrent.Volatile
private var given = false

private fun failed(why: String) {
    if (given) return
    given = true
    PlatformLogger.w("CallVideo", "[video] large pictures are drawn as bitmaps: $why")
}

private val pairs: RuntimeEffect? by lazy {
    try {
        RuntimeEffect.makeForShader(PlaneShaders.PAIRS)
    } catch (e: Exception) {
        failed("the shader does not compile (${e::class.simpleName})")
        null
    }
}

private val TODAY_PIXELS = VideoBox.SHARE.longSide * VideoBox.SHARE.shortSide

/** Pictures up to today's sizes are drawn as they always were. */
actual fun VideoFrame.toPainter(): Painter {
    val both = uv
    return if (both == null || width * height <= TODAY_PIXELS || given || pairs == null) BitmapPainter(toImageBitmap()) else PairsPainter(this, both)
}

/**
 * OFF, and only a test turns it on, as on a Mac (AppleH264): whether the app sends and asks for H.264 as its usual video
 * is the owner's to decide (the licence). Test mode, with `CIRIS_TEST_APPLE_H264=1`.
 */
private val large: Boolean by lazy {
    TestAutomation.isEnabled() && NSProcessInfo.processInfo.environment["CIRIS_TEST_APPLE_H264"] == "1"
}

actual fun largeVideoCodecs(): List<String> = if (large) listOf(H264) else emptyList()

/** Every iPhone this app runs on decodes H.264 in hardware; AV1 of any size only where the system says so. Not yet seen on a real phone at 2160 lines. */
actual fun deviceShows(): List<Shows>? = if (large) listOf(Shows(H264, 2160), Shows(AV1, if (av1HardwareDecode) 2160 else 720)) else null

/** The battery is only told once it is asked for, which is on the main thread; until then, and on a simulator, it counts as plugged in. */
actual fun devicePower(): DevicePower {
    val device = UIDevice.currentDevice
    if (!device.batteryMonitoringEnabled) dispatch_async(dispatch_get_main_queue()) { device.batteryMonitoringEnabled = true }
    val heat = DevicePower.appleHeat(NSProcessInfo.processInfo.thermalState.value)
    return DevicePower(device.batteryState == UIDeviceBatteryState.UIDeviceBatteryStateUnplugged, heat)
}

actual fun createLargeVideoEncoder(codec: String, width: Int, height: Int, fps: Int, bitrate: Int): VideoEncoder? =
    if (large && codec == H264) openLargeH264(width, height, fps, bitrate) else null
