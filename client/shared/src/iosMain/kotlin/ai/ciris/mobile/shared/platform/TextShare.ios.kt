package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

/** UIActivityViewController over the top-most presented controller. */
@Composable
actual fun rememberTextShare(): TextShare? = remember { IosTextShare }

private object IosTextShare : TextShare {
    @OptIn(ExperimentalForeignApi::class)
    override fun share(text: String): Boolean = runCatching {
        var top: UIViewController = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return false
        while (true) top = top.presentedViewController ?: break
        val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
        // On iPad the sheet is a popover and must be anchored, or UIKit raises.
        sheet.popoverPresentationController?.let { pop ->
            pop.sourceView = top.view
            pop.sourceRect = top.view.bounds
        }
        top.presentViewController(sheet, animated = true, completion = null)
        true
    }.getOrElse {
        PlatformLogger.w("TextShare", "share failed: ${it::class.simpleName}")
        false
    }
}
