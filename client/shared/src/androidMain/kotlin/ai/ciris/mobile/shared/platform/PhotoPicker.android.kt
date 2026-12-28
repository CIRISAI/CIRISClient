package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.drive.PhotoData
import ai.ciris.mobile.shared.models.drive.RenderTier
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.sqrt

actual val photosCanBePicked: Boolean = true

/** The system's photo picker. It hands over what was picked and no more, and takes the place out of it itself. */
@Composable
actual fun PhotoPickerDialog(show: Boolean, atMost: Int, onPicked: (photos: List<PickedPhoto>, unread: Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picked by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(atMost.coerceAtLeast(2))) { uris: List<Uri> ->
        if (uris.isEmpty()) onDismiss()
        else scope.launch {
            val read = withContext(Dispatchers.IO) { uris.take(atMost).map { readPhoto(context, it) } }
            picked(read.filterNotNull(), read.count { it == null })
        }
    }
    LaunchedEffect(show) { if (show) launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

private fun readPhoto(context: Context, uri: Uri): PickedPhoto? = try {
    var name = "photo"
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0)?.let { name = it } }
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { PickedPhoto(name, it) }
} catch (e: Exception) {
    PlatformLogger.w("PhotoPicker", "a photo could not be read: ${errorForLog(e)}")
    null
}

/** The photo's pixels, no more than [pixels] of them, and as they lie in the file: which way up is in its notes. */
private fun decoded(photo: ByteArray, pixels: Long): Bitmap? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(photo, 0, photo.size, size)
    if (size.outWidth <= 0 || size.outHeight <= 0) return null
    val all = size.outWidth.toLong() * size.outHeight
    // Halved while it is read, as long as it is still larger than what is wanted: the whole of a huge one may not fit into memory.
    var step = 1
    while (all / (step.toLong() * step * 4) >= pixels) step *= 2
    val read = BitmapFactory.decodeByteArray(photo, 0, photo.size, BitmapFactory.Options().apply { inSampleSize = step }) ?: return null
    val now = read.width.toLong() * read.height
    if (now <= pixels) return read
    val s = sqrt(pixels.toDouble() / now)
    return Bitmap.createScaledBitmap(read, (read.width * s).toInt().coerceAtLeast(1), (read.height * s).toInt().coerceAtLeast(1), true)
}

actual suspend fun ownPhotoAsJpeg(photo: ByteArray, pixels: Long, quality: Int): ByteArray? = withContext(Dispatchers.Default) {
    try {
        val image = decoded(photo, pixels) ?: return@withContext null
        val made = ByteArrayOutputStream().also { if (!image.compress(Bitmap.CompressFormat.JPEG, quality, it)) return@withContext null }.toByteArray()
        if (RenderTier.typeToDeclare(photo) == "image/jpeg") PhotoData.withNotesOf(photo, made) else withNotesRead(photo, made)
    } catch (e: OutOfMemoryError) {
        PlatformLogger.w("PhotoPicker", "a photo is too large for this device's memory")
        null
    } catch (e: Throwable) {
        PlatformLogger.w("PhotoPicker", "a photo could not be made into a JPEG: ${errorForLog(e)}")
        null
    }
}

/** What the system reads out of a HEIC, written into the JPEG made of it. The system turns a HEIC upright itself, so that isn't carried over. */
private fun withNotesRead(photo: ByteArray, made: ByteArray): ByteArray {
    if (android.os.Build.VERSION.SDK_INT < 28) return made
    val from = ExifInterface(ByteArrayInputStream(photo))
    val told = NOTES.mapNotNull { tag -> from.getAttribute(tag)?.takeIf { it.isNotBlank() }?.let { tag to it } }
    if (told.isEmpty()) return made
    // The system writes notes into a file only. It is the app's own, and gone right after.
    val file = File.createTempFile("photo", ".jpg")
    return try {
        file.writeBytes(made)
        ExifInterface(file.path).apply { told.forEach { (tag, says) -> setAttribute(tag, says) }; saveAttributes() }
        file.readBytes()
    } finally {
        file.delete()
    }
}

private val NOTES = listOf(
    ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
    ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
    ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT,
)

actual suspend fun ownPhotoSmall(photo: ByteArray, edge: Int): ImageBitmap? = withContext(Dispatchers.Default) {
    orNone("PhotoPicker", "a small picture of an own photo") {
        val image = decoded(photo, edge.toLong() * edge * 2) ?: return@withContext null
        val turn = try {
            when (ExifInterface(ByteArrayInputStream(photo)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        } catch (e: Exception) { 0f }
        val upright = if (turn == 0f || RenderTier.typeToDeclare(photo) != "image/jpeg") image else Bitmap.createBitmap(image, 0, 0, image.width, image.height, Matrix().apply { postRotate(turn) }, true)
        upright.asImageBitmap()
    }
}
