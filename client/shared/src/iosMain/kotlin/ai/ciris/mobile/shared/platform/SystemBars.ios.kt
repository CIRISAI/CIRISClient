package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable

/**
 * Not applied on iOS yet. The status bar's style is the SwiftUI host's (`ContentView.swift`), which follows the
 * system's appearance; the Compose controller cannot set it from here. Overriding the window's interface style instead
 * would feed back into `isSystemInDarkTheme()`, which the ground follows under "System", and the navy startup screen
 * would then turn the person's ground dark. The fix belongs in the host (a status-bar style the hosting controller
 * reads from [SystemBars.darkGround]); until then iOS keeps the system's style.
 */
@Composable
actual fun PlatformSystemBarIcons(darkGround: Boolean) = Unit
