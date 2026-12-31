package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.models.notifications.PushAddress
import ai.ciris.mobile.shared.notifications.ApnsAddress
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSISOLatin1StringEncoding
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.UIKit.UIApplication
import platform.UIKit.registerForRemoteNotifications
import platform.UIKit.unregisterForRemoteNotifications
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Apple's service, where the app's shell is built for it (CSD-155, step 2). Apple gives the token to the app's
 * delegate, which is Swift: a shell that has the push entitlement says so once at its start ([IosPush.shellForwards])
 * and passes on what Apple tells it. A shell that does not has no push source: the page then says that a closed
 * iPhone is not told, and Apple is asked nothing.
 */
actual fun platformPushSource(): PushSource? = IosPush.source()

object IosPush {
    private const val TAG = "IosPush"
    private var forwards = false
    private var asked: CompletableDeferred<PushAddress?>? = null
    private var listener: ((PushAddress) -> Unit)? = null

    /** The shell forwards Apple's two answers ([deviceToken], [failed]). Called once, before the app's first screen. */
    fun shellForwards() { forwards = true }

    internal fun source(): PushSource? = if (forwards) Source else null

    /** From `application(_:didRegisterForRemoteNotificationsWithDeviceToken:)`. The token is logged nowhere. */
    @OptIn(ExperimentalForeignApi::class)
    fun deviceToken(token: NSData) {
        val bytes = token.bytes?.readBytes(token.length.toInt()) ?: ByteArray(0)
        val address = ApnsAddress.of(bytes, profile())
        val waiting = asked
        if (waiting != null && !waiting.isCompleted) waiting.complete(address)
        else if (address != null) {
            PlatformLogger.i(TAG, "[push] Apple gave a new address")
            listener?.invoke(address)
        }
    }

    /** From `application(_:didFailToRegisterForRemoteNotificationsWithError:)`: [why] is the error's domain and code. */
    fun failed(why: String) {
        PlatformLogger.w(TAG, "[push] Apple gave no address ($why)")
        asked?.complete(null)
    }

    /** The profile this app was signed with, as text; null in an app from the App Store or TestFlight. */
    @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
    private fun profile(): String? {
        val path = NSBundle.mainBundle.pathForResource("embedded", "mobileprovision") ?: return null
        val data = NSData.dataWithContentsOfFile(path) ?: return null
        return NSString.create(data, NSISOLatin1StringEncoding)?.toString()
    }

    private object Source : PushSource {
        // Asked only here, after the person turned the switch on. Apple answers through the delegate, on the main queue.
        override suspend fun address(): PushAddress? {
            val waiting = CompletableDeferred<PushAddress?>()
            asked = waiting
            dispatch_async(dispatch_get_main_queue()) { UIApplication.sharedApplication.registerForRemoteNotifications() }
            return withTimeoutOrNull(20_000) { waiting.await() }.also {
                if (asked === waiting) asked = null
                if (it == null) PlatformLogger.w(TAG, "[push] no address from Apple")
            }
        }

        override fun onNew(listener: (PushAddress) -> Unit) { IosPush.listener = listener }

        override suspend fun retire() {
            dispatch_async(dispatch_get_main_queue()) { UIApplication.sharedApplication.unregisterForRemoteNotifications() }
        }
    }
}
