package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable

/** A window drawn by the desktop or the browser has no system bars over the app: nothing to colour. */
@Composable
actual fun PlatformSystemBarIcons(darkGround: Boolean) = Unit
