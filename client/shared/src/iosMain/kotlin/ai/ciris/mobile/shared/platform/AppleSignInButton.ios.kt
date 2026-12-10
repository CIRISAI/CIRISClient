package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import platform.AuthenticationServices.ASAuthorizationAppleIDButton
import platform.AuthenticationServices.ASAuthorizationAppleIDButtonStyle
import platform.AuthenticationServices.ASAuthorizationAppleIDButtonTypeSignIn
import platform.UIKit.UIControlEventTouchUpInside
import platform.darwin.NSObject
import platform.objc.sel_registerName

actual val hasNativeAppleSignInButton: Boolean = true

/**
 * `ASAuthorizationAppleIDButton`, type SignIn, style WHITE.
 *
 * WHITE because the Login screen sits on the brand-blue background: Apple
 * offers black, white and white-with-outline, and white is the one meant for
 * dark or saturated backgrounds. The logo, the title and its translation are
 * the system's. The corner radius matches the 24dp pill of the buttons beside
 * it, which the guidelines allow.
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun NativeAppleSignInButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    // The target must outlive the factory call: UIKit holds action targets
    // WEAKLY, so a target created inline would be collected and taps would
    // silently do nothing.
    val target = remember { AppleButtonTarget { currentOnClick() } }
    UIKitView(
        factory = {
            ASAuthorizationAppleIDButton(
                authorizationButtonType = ASAuthorizationAppleIDButtonTypeSignIn,
                authorizationButtonStyle = ASAuthorizationAppleIDButtonStyle.ASAuthorizationAppleIDButtonStyleWhite,
            ).apply {
                cornerRadius = 24.0
                layer.cornerRadius = 24.0
                layer.masksToBounds = true
                addTarget(target, sel_registerName("tapped"), UIControlEventTouchUpInside)
            }
        },
        update = { button -> button.enabled = enabled },
        modifier = modifier,
    )
}

private class AppleButtonTarget(private val onTap: () -> Unit) : NSObject() {
    @ObjCAction
    fun tapped() = onTap()
}
