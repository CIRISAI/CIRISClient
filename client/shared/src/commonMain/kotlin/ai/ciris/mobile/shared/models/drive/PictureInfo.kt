package ai.ciris.mobile.shared.models.drive

import kotlinx.serialization.Serializable

/**
 * How large a picture is, and its thumbhash: `size=info` of its safe copy, and `picture` on a file's row once this device
 * has looked at it. Enough to keep its room before it is there.
 */
@Serializable
data class PictureInfo(val width: Int = 0, val height: Int = 0, val placeholder: String? = null) {
    val ratio: Float? get() = if (width > 0 && height > 0) width.toFloat() / height else null
}
