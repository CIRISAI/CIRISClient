package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Sign in with Apple, drawn by APPLE where Apple provides the control.
 *
 * App Review rejected iOS 3.0.2 (399) under Guideline 4 because the Login
 * screen's Sign in with Apple was our generic provider button — a white pill
 * with brand-blue text and no Apple logo — which reviewers did not recognise
 * as a button. Apple's requirements for that button are specific (the Apple
 * logo, black or white text only, one of three sanctioned styles, system
 * metrics and its own localized title), and the only way to meet every one of
 * them by construction is `ASAuthorizationAppleIDButton`. So on iOS the button
 * IS that control, embedded through UIKit interop; nothing about its look is
 * ours to get wrong.
 *
 * Platforms without the native control return `false` from
 * [hasNativeAppleSignInButton] and keep the shared provider button.
 */
expect val hasNativeAppleSignInButton: Boolean

/**
 * Apple's own Sign in with Apple control. Only composed where
 * [hasNativeAppleSignInButton] is true.
 *
 * [onClick] runs on the main thread when the control is tapped; [enabled]
 * greys it exactly as the system does. The caller supplies size through
 * [modifier]; Apple's minimum height is 30pt, and the Login screen uses 48dp to
 * match the buttons around it.
 */
@Composable
expect fun NativeAppleSignInButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier,
)
