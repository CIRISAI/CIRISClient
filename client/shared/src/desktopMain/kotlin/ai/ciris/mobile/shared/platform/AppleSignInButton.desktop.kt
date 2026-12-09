package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** No platform-drawn Sign in with Apple control here; the shared provider button is used. */
actual val hasNativeAppleSignInButton: Boolean = false

/** Never composed on this platform ([hasNativeAppleSignInButton] is false). */
@Composable
actual fun NativeAppleSignInButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier,
) = Unit
