@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFMutableDataRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreGraphics.CGImageRelease
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.Foundation.NSNumber
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.ImageIO.CGImageDestinationAddImageFromSource
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImageDestinationImageMaxPixelSize
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerConfigurationAssetRepresentationModeCurrent
import platform.PhotosUI.PHPickerConfigurationSelectionOrdered
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy
import kotlin.math.sqrt

actual val photosCanBePicked: Boolean = true

/** The system's photo picker. It runs apart from the app and asks for no permission: the app has only what was picked. */
@Composable
actual fun PhotoPickerDialog(show: Boolean, atMost: Int, onPicked: (photos: List<PickedPhoto>, unread: Int) -> Unit, onDismiss: () -> Unit) {
    val picked by rememberUpdatedState(onPicked)
    val dismissed by rememberUpdatedState(onDismiss)
    // Held here: the picker itself doesn't keep who it answers.
    val delegate = remember { PhotosDelegate({ p, n -> picked(p, n) }, { dismissed() }) }
    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        val wanted = PHPickerConfiguration().apply {
            filter = PHPickerFilter.imagesFilter
            selectionLimit = atMost.toLong()
            selection = PHPickerConfigurationSelectionOrdered
            // As it lies in the library: a HEIC is made into a JPEG by this app, with what it says, and not by the picker.
            preferredAssetRepresentationMode = PHPickerConfigurationAssetRepresentationModeCurrent
        }
        val picker = PHPickerViewController(configuration = wanted)
        picker.delegate = delegate
        val root = UIApplication.sharedApplication.keyWindow?.rootViewController
        if (root == null) onDismiss() else root.presentViewController(picker, animated = true, completion = null)
    }
}

private class PhotosDelegate(
    private val onPicked: (List<PickedPhoto>, Int) -> Unit,
    private val onDismiss: () -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val all = didFinishPicking.filterIsInstance<PHPickerResult>()
        if (all.isEmpty()) return onDismiss()
        val read = arrayOfNulls<PickedPhoto>(all.size)
        var left = all.size
        all.forEachIndexed { n, r ->
            val from = r.itemProvider
            from.loadFileRepresentationForTypeIdentifier("public.image") { url, _ ->
                // The file is the picker's, and gone when this returns.
                val bytes = url?.let { NSData.dataWithContentsOfURL(it) }?.asBytes()
                val name = (from.suggestedName ?: "photo") + "." + (url?.pathExtension?.takeIf { it.isNotBlank() } ?: "jpg")
                dispatch_async(dispatch_get_main_queue()) {
                    if (bytes != null && bytes.isNotEmpty()) read[n] = PickedPhoto(name, bytes)
                    if (--left == 0) onPicked(read.filterNotNull(), read.count { it == null })
                }
            }
        }
    }
}

private fun NSData.asBytes(): ByteArray = ByteArray(length.toInt()).also { out -> if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) } }

private fun ByteArray.asData(): NSData = usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

/** One made by [make] and let go of after [use]: what Core Foundation hands out isn't collected by itself. */
private inline fun <T> heldAs(value: Any, use: (platform.CoreFoundation.CFTypeRef) -> T): T? {
    val ref = CFBridgingRetain(value) ?: return null
    return try { use(ref) } finally { CFRelease(ref) }
}

private fun key(k: CFStringRef?): Any? = CFBridgingRelease(platform.CoreFoundation.CFRetain(k))

/** Made by the system's own means, which carries over all a photo says of itself, its place and time too. */
@Suppress("UNCHECKED_CAST")
actual suspend fun ownPhotoAsJpeg(photo: ByteArray, pixels: Long, quality: Int): ByteArray? = withContext(Dispatchers.IO) {
    if (photo.isEmpty()) return@withContext null
    heldAs(photo.asData()) { data ->
        val source = CGImageSourceCreateWithData(data as CFDataRef, null) ?: return@heldAs null
        try {
            val said = CGImageSourceCopyPropertiesAtIndex(source, 0u, null)?.let { CFBridgingRelease(it) as? Map<Any?, *> } ?: return@heldAs null
            val w = (said[key(kCGImagePropertyPixelWidth)] as? NSNumber)?.doubleValue ?: return@heldAs null
            val h = (said[key(kCGImagePropertyPixelHeight)] as? NSNumber)?.doubleValue ?: return@heldAs null
            // What it says is handed over by name: of a photo that is made smaller too, ImageIO drops place, time and camera without a word.
            val how = mutableMapOf<Any?, Any?>().apply { putAll(said); put(key(kCGImageDestinationLossyCompressionQuality), quality / 100.0) }
            if (w * h > pixels) how[key(kCGImageDestinationImageMaxPixelSize)] = (maxOf(w, h) * sqrt(pixels / (w * h))).toInt()
            val out = NSMutableData()
            val made = heldAs(out) { to ->
                heldAs("public.jpeg") { kind ->
                    val writer = CGImageDestinationCreateWithData(to as CFMutableDataRef, kind as CFStringRef, 1u, null) ?: return@heldAs false
                    try {
                        heldAs(how) { CGImageDestinationAddImageFromSource(writer, source, 0u, it as CFDictionaryRef) }
                        CGImageDestinationFinalize(writer)
                    } finally {
                        CFRelease(writer)
                    }
                }
            }
            if (made == true) out.asBytes().takeIf { it.isNotEmpty() } else null
        } finally {
            CFRelease(source)
        }
    }
}

@Suppress("UNCHECKED_CAST")
actual suspend fun ownPhotoSmall(photo: ByteArray, edge: Int): ImageBitmap? = withContext(Dispatchers.IO) {
    if (photo.isEmpty()) return@withContext null
    heldAs(photo.asData()) { data ->
        val source = CGImageSourceCreateWithData(data as CFDataRef, null) ?: return@heldAs null
        try {
            val how = mapOf<Any?, Any?>(
                key(kCGImageSourceCreateThumbnailFromImageAlways) to true, key(kCGImageSourceCreateThumbnailWithTransform) to true, key(kCGImageSourceThumbnailMaxPixelSize) to edge,
            )
            val image = heldAs(how) { CGImageSourceCreateThumbnailAtIndex(source, 0u, it as CFDictionaryRef) } ?: return@heldAs null
            try {
                // Through a small PNG of the system's own: the shortest way to a picture this app draws.
                UIImagePNGRepresentation(UIImage.imageWithCGImage(image))?.asBytes()?.let { org.jetbrains.skia.Image.makeFromEncoded(it).toComposeImageBitmap() }
            } finally {
                CGImageRelease(image)
            }
        } finally {
            CFRelease(source)
        }
    }
}
