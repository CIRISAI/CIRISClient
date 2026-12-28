package ai.ciris.mobile.shared.platform

import androidx.compose.ui.graphics.ImageBitmap

/** No sign-in with Apple is offered here. */
actual suspend fun appleButtonPicture(width: Int, height: Int, corner: Int, white: Boolean): ImageBitmap? = null
