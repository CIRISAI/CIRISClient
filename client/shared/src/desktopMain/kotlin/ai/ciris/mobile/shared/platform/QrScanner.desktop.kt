package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.calls.media.VideoSource
import ai.ciris.mobile.shared.calls.media.desktopCamera
import ai.ciris.mobile.shared.calls.media.Ffmpeg
import ai.ciris.mobile.shared.calls.media.toImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Desktop scanning with the webcam (CIRISClient#376): a laptop being added to a CIRIS ID can read the QR
 * code its phone shows instead of the person retyping a ~330-character code.
 *
 * The frames come from the call camera (`calls/media/DesktopCapture.kt`, FFmpeg's avdevice: v4l2, dshow,
 * avfoundation) and zxing-core reads their luminance plane, as on Android. Where FFmpeg's natives did not
 * load (they come from the ciris-holon package) or the OS has no capture device, access is Unavailable
 * and QrScanAction says "paste the code instead": no button that could do nothing. A camera that is
 * listed but will not open (busy, unplugged) is the CameraFailed sentence, with Try again.
 *
 * There is no permission prompt to drive from here: macOS asks on the first open (the app's camera usage
 * string, which calls already need) and the other two do not ask.
 */
@Composable
actual fun rememberQrScanPlatform(): QrScanPlatform = remember { DesktopQrScanPlatform }

private object DesktopQrScanPlatform : QrScanPlatform {
    override fun access(): QrCameraAccess = desktopQrAccess(
        libraryLoaded = Ffmpeg.loaded,
        hasCamera = desktopHasCameraDevice(),
    )

    override fun requestAccess(onResult: (granted: Boolean) -> Unit) = onResult(true)
}

/** Access from the two facts the desktop can know without opening the camera. Pure, so it is tested. */
internal fun desktopQrAccess(libraryLoaded: Boolean, hasCamera: Boolean): QrCameraAccess = when {
    !libraryLoaded -> QrCameraAccess.Unavailable(QrScanUnavailable.PLATFORM)
    !hasCamera -> QrCameraAccess.Unavailable(QrScanUnavailable.NO_CAMERA)
    else -> QrCameraAccess.Granted
}

/**
 * Is there a capture device at all? Linux: a `/dev/video*` node. macOS and Windows list devices only by
 * opening the input, so they answer yes and a missing camera is the camera failing to start.
 */
private fun desktopHasCameraDevice(): Boolean {
    val os = System.getProperty("os.name").lowercase()
    if (!os.startsWith("linux")) return os.startsWith("mac") || os.startsWith("windows")
    return java.io.File("/dev").listFiles { f -> f.name.matches(Regex("video\\d+")) }?.isNotEmpty() == true
}

@Composable
actual fun QrCameraPreview(
    onScanned: (String) -> Unit,
    onFailed: () -> Unit,
    modifier: Modifier,
) {
    val latestOnScanned by rememberUpdatedState(onScanned)
    val latestOnFailed by rememberUpdatedState(onFailed)
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    var source by remember { mutableStateOf<VideoSource?>(null) }
    var found by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        // Opening a camera can take a second (and asks on macOS): never on the UI thread.
        val cam = withContext(Dispatchers.IO) { runCatching { desktopCamera() }.getOrNull() }
        if (cam == null) {
            latestOnFailed()
            return@LaunchedEffect
        }
        source = cam
        val reader = QrFrameReader()
        val done = AtomicBoolean(false)
        val frames = AtomicInteger(0)
        cam.start { frame ->
            if (done.get()) return@start
            // Every frame is decoded on the capture thread; every third one is also drawn.
            if (frames.getAndIncrement() % 3 == 0) runCatching { frame.toImageBitmap() }.getOrNull()?.let { picture = it }
            val text = reader.read(frame.y, frame.width, frame.height)
            if (text != null && done.compareAndSet(false, true)) found = text
        }
    }
    // Hand the text over on the UI thread, once.
    found?.let { text ->
        LaunchedEffect(text) {
            withContext(Dispatchers.IO) { source?.stop() }
            source = null
            latestOnScanned(text)
        }
    }
    DisposableEffect(Unit) {
        onDispose { source?.let { s -> Thread({ s.stop() }, "qr-camera-stop").apply { isDaemon = true }.start() } }
    }
    picture?.let { p ->
        // Mirrored like a looking glass, so moving the phone left moves it left on screen. The decoder reads
        // the frame as captured.
        Image(
            bitmap = p,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.graphicsLayer(scaleX = -1f),
        )
    } ?: androidx.compose.foundation.layout.Box(modifier)
}

/**
 * Reads one QR code from a frame's luminance plane, as Android's analyzer does; every other frame also
 * tries the plane mirrored, for a capture device that delivers a mirrored picture.
 */
internal class QrFrameReader {
    private val reader = QRCodeReader()
    private val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
    )
    private var tick = 0

    /** The code's text, or null when this frame holds none that reads. */
    fun read(luma: ByteArray, width: Int, height: Int): String? {
        decode(luma, width, height)?.let { return it }
        if (tick++ % 2 == 1) return null
        val flipped = ByteArray(luma.size)
        for (row in 0 until height) {
            val o = row * width
            for (col in 0 until width) flipped[o + col] = luma[o + width - 1 - col]
        }
        return decode(flipped, width, height)
    }

    private fun decode(luma: ByteArray, width: Int, height: Int): String? {
        val source = PlanarYUVLuminanceSource(luma, width, height, 0, 0, width, height, false)
        // Light-on-dark codes too (a phone in dark mode may draw one). zxing's ALSO_INVERTED hint is read
        // only by MultiFormatReader, not by QRCodeReader, so the inverted picture is tried here.
        return decodeOne(source) ?: decodeOne(source.invert())
    }

    private fun decodeOne(source: com.google.zxing.LuminanceSource): String? {
        return try {
            reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text?.takeIf { it.isNotEmpty() }
        } catch (_: ReaderException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } finally {
            reader.reset()
        }
    }
}
