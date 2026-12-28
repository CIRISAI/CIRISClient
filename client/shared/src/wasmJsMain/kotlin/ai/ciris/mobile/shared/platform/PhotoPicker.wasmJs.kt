package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** No picker in a browser yet: Photo isn't offered there. */
actual val photosCanBePicked: Boolean = false

@Composable
actual fun PhotoPickerDialog(show: Boolean, atMost: Int, onPicked: (photos: List<PickedPhoto>, unread: Int) -> Unit, onDismiss: () -> Unit) {
    if (show) onDismiss()
}

actual suspend fun ownPhotoAsJpeg(photo: ByteArray, pixels: Long, quality: Int): ByteArray? = null

actual suspend fun ownPhotoSmall(photo: ByteArray, edge: Int): ImageBitmap? = null
