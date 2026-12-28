package ai.ciris.mobile.shared.platform

import androidx.compose.ui.graphics.ImageBitmap

/** An iPhone has the control itself ([NativeAppleSignInButton]). */
actual suspend fun appleButtonPicture(width: Int, height: Int, corner: Int, white: Boolean): ImageBitmap? = null
