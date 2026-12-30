package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable

/** The browser's own question is not built: the page there says nothing of it (CSD-155). */
@Composable
actual fun rememberSystemNotices(): SystemNoticesAccess = SystemNoticesAccess.Allowed
