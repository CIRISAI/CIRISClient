package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** A photo as the system handed it over: its own bytes, with everything it says of itself. */
class PickedPhoto(val name: String, val bytes: ByteArray)

/** Whether this system has a picker for photos ([PhotoPickerDialog]). Not in a browser. */
expect val photosCanBePicked: Boolean

/**
 * The system's own picker for photos, several at once (CSD-091 section 2.6). It asks for no permission: the app is given what the
 * person picked and never the library. [onPicked] has them in the order they were picked, and how many couldn't be read.
 */
@Composable
expect fun PhotoPickerDialog(show: Boolean, atMost: Int, onPicked: (photos: List<PickedPhoto>, unread: Int) -> Unit, onDismiss: () -> Unit)

/**
 * The person's own [photo] as a JPEG of no more than [pixels], with what it says of itself, by the system's own means; null where
 * the system can't read it. For a HEIC, which no node makes a copy of, and for a photo larger than a node takes. Only for a photo
 * picked on this device: what somebody sent is never given to a decoder here (CC 5.3.2.12).
 */
expect suspend fun ownPhotoAsJpeg(photo: ByteArray, pixels: Long, quality: Int): ByteArray?

/** A small picture of the person's own [photo], upright, before it is sent; null where the system can't read it. */
expect suspend fun ownPhotoSmall(photo: ByteArray, edge: Int): ImageBitmap?
