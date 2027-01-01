package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable

/** A computer asks nothing before an app may show a notice. */
@Composable
actual fun rememberSystemNotices(): SystemNoticesAccess = SystemNoticesAccess.Allowed
