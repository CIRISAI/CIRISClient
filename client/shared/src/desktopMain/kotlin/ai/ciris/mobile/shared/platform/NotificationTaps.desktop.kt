package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable

/** Java's tray tells of no press on a notice that has gone to the system's own list, so a computer's notice only says it. */
@Composable
actual fun NotificationTapsHost() = Unit
