package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.drive.PhotoData
import ai.ciris.mobile.shared.models.drive.RenderTier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.swing.SwingUtilities
import kotlin.math.sqrt

actual val photosCanBePicked: Boolean = true

/**
 * What this computer can pick: what the node makes copies of, and on a Mac the HEIC of an iPhone, which macOS reads
 * ([MacPhotos]). The JVM can't, so elsewhere none is offered.
 */
internal fun photoKinds(heic: Boolean = MacPhotos.here): List<String> = listOf("jpg", "jpeg", "png", "webp", "gif") + if (heic) listOf("heic", "heif") else emptyList()

@Composable
actual fun PhotoPickerDialog(show: Boolean, atMost: Int, onPicked: (photos: List<PickedPhoto>, unread: Int) -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        // The dialog on the event thread, as every one of them (FilePicker.desktop.kt); the files elsewhere.
        var chosen = emptyList<File>()
        val ask = Runnable { chosen = try { SystemFileDialog.chooseFiles("Photos", photoKinds()) } catch (t: Throwable) { PlatformLogger.w("PhotoPicker", "treated as cancelled: ${errorForLog(t)}"); emptyList() } }
        try { if (SwingUtilities.isEventDispatchThread()) ask.run() else SwingUtilities.invokeAndWait(ask) } catch (e: Exception) { PlatformLogger.w("PhotoPicker", errorForLog(e)) }
        if (chosen.isEmpty()) return@LaunchedEffect onDismiss()
        val read = withContext(Dispatchers.IO) { chosen.take(atMost).map { f -> runCatching { PickedPhoto(f.name, f.readBytes()) }.getOrNull() } }
        onPicked(read.filterNotNull(), read.count { it == null })
    }
}

/** The photo's pixels as they lie in the file, no more than [pixels] of them. */
private fun decoded(photo: ByteArray, pixels: Long): BufferedImage? = ImageIO.createImageInputStream(ByteArrayInputStream(photo)).use { input ->
    val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null
    try {
        reader.input = input
        val w = reader.getWidth(0); val h = reader.getHeight(0)
        var step = 1
        while (w.toLong() * h / (step.toLong() * step * 4) >= pixels) step *= 2
        val read = reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) })
        val s = minOf(1.0, sqrt(pixels.toDouble() / (read.width.toLong() * read.height)))
        BufferedImage((read.width * s).toInt().coerceAtLeast(1), (read.height * s).toInt().coerceAtLeast(1), BufferedImage.TYPE_INT_RGB).also { out ->
            out.createGraphics().apply { setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC); drawImage(read, 0, 0, out.width, out.height, null); dispose() }
        }
    } finally {
        reader.dispose()
    }
}

actual suspend fun ownPhotoAsJpeg(photo: ByteArray, pixels: Long, quality: Int): ByteArray? = withContext(Dispatchers.Default) {
    try {
        if (RenderTier.typeToDeclare(photo) == "image/heic") return@withContext MacPhotos.jpeg(photo, pixels, quality)
        val image = decoded(photo, pixels) ?: return@withContext null
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val made = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(made).use { out ->
            writer.output = out
            writer.write(null, IIOImage(image, null, null), writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = quality / 100f })
        }
        writer.dispose()
        // The JVM drew it in sRGB, so the photo's own colour profile would be a wrong one now.
        PhotoData.withNotesOf(photo, made.toByteArray(), colours = false)
    } catch (e: OutOfMemoryError) {
        PlatformLogger.w("PhotoPicker", "a photo is too large for this device's memory")
        null
    } catch (e: Throwable) {
        PlatformLogger.w("PhotoPicker", "a photo could not be made into a JPEG: ${errorForLog(e)}")
        null
    }
}

actual suspend fun ownPhotoSmall(photo: ByteArray, edge: Int): ImageBitmap? = withContext(Dispatchers.Default) {
    orNone("PhotoPicker", "a small picture of an own photo") {
        // WebP is the one of these the JVM can't read.
        if (RenderTier.typeToDeclare(photo) == "image/webp") org.jetbrains.skia.Image.makeFromEncoded(photo).use { it.toComposeImageBitmap() }
        else decoded(photo, edge.toLong() * edge * 2)?.let { turned(it, PhotoData.up(photo) ?: 1).toComposeImageBitmap() }
    }
}

private fun turned(i: BufferedImage, up: Int): BufferedImage {
    val turns = when (up) { 3 -> 2; 6 -> 1; 8 -> 3; else -> return i }
    val side = turns % 2 == 1
    return BufferedImage(if (side) i.height else i.width, if (side) i.width else i.height, BufferedImage.TYPE_INT_RGB).also { out ->
        out.createGraphics().apply { translate(out.width / 2.0, out.height / 2.0); rotate(Math.PI / 2 * turns); drawImage(i, -i.width / 2, -i.height / 2, null); dispose() }
    }
}
