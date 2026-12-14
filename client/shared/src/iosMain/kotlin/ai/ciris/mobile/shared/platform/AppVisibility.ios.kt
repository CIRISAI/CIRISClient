package ai.ciris.mobile.shared.platform

import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification

/**
 * iOS: the library observes the app's own notifications, so every host (this
 * repo's and the agent's) gets the gate without calling anything.
 * `didEnterBackground` is the background (scene phase `.background`);
 * `willEnterForeground` and `didBecomeActive` are the return. `.inactive`
 * (Control Center, the app switcher) is still on screen and changes nothing.
 * Hosts that call `IosBackendBridge.reportBackgrounded`/`reportResumed` drive
 * the same two setters; calling both is harmless, they are idempotent.
 */
internal actual fun installVisibilityObserver() {
    val center = NSNotificationCenter.defaultCenter
    val main = NSOperationQueue.mainQueue
    center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, main) { _ -> AppVisibility.reportBackground() }
    center.addObserverForName(UIApplicationWillEnterForegroundNotification, null, main) { _ -> AppVisibility.reportForeground() }
    center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, main) { _ -> AppVisibility.reportForeground() }
}
