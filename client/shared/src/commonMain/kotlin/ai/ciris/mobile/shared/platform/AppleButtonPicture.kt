package ai.ciris.mobile.shared.platform

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Apple's own "Sign in with Apple", drawn by the system into a picture of [width] by [height] pixels: its logo, its words in
 * the system's language, its proportions. Only on a Mac, where the control can't stand in the page itself; null elsewhere
 * and where the system doesn't draw it.
 *
 * Why not a logo of our own: Apple asks for its own artwork and nothing drawn after it (Human Interface Guidelines, Sign in
 * with Apple), and its licence keeps that artwork out of a public repository and out of apps for other systems.
 */
expect suspend fun appleButtonPicture(width: Int, height: Int, corner: Int, white: Boolean): ImageBitmap?

/**
 * Whether this system draws it. Where it doesn't (macOS before 10.15, or with no window server), Sign in with Apple is left out: a
 * button without Apple's logo isn't one Apple allows, and a logo of our own isn't either.
 */
suspend fun appleButtonIsDrawn(): Boolean = appleButtonPicture(140, 30, 6, white = true) != null
