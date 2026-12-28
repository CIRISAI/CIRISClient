package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.calls.ActiveCalls
import ai.ciris.mobile.shared.calls.CallState
import androidx.compose.runtime.Composable

/**
 * Whether the call's page keeps the screen from turning itself off (CSD-134 §2). [pictures]: this person's camera, or somebody's
 * picture or screen, is there now. On Android a screen that turns off ends the call, so voice counts too. An iPhone's call goes on
 * with its sound, so there only pictures do, unless it is one that ends when the app is away ([leavesAway]). A computer and a browser are left as the person set them.
 */
fun keepsScreenOn(on: Platform, call: CallState?, pictures: Boolean, leavesAway: Boolean): Boolean = call != null && ActiveCalls.goesOn(call) && when (on) {
    Platform.ANDROID -> true
    Platform.IOS -> pictures || leavesAway
    Platform.DESKTOP, Platform.WEB -> false
}

/** The screen does not turn itself off while this is composed. What was asked for is given back when it goes. */
@Composable
expect fun KeepScreenOn()
