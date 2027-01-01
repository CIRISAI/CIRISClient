package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

/** iOS asks once, ever; after a no, Settings is the way back. It answers a moment later, so both are waited for. */
@Composable
actual fun rememberSystemNotices(): SystemNoticesAccess = remember { IosSystemNotices }

private object IosSystemNotices : SystemNoticesAccess {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    override suspend fun state(): SystemNotices = suspendCancellableCoroutine { cont ->
        center.getNotificationSettingsWithCompletionHandler { settings ->
            val says = when (settings?.authorizationStatus) {
                UNAuthorizationStatusAuthorized, UNAuthorizationStatusProvisional, UNAuthorizationStatusEphemeral -> SystemNotices.ALLOWED
                UNAuthorizationStatusNotDetermined -> SystemNotices.NOT_ASKED
                else -> SystemNotices.REFUSED
            }
            dispatch_async(dispatch_get_main_queue()) { if (cont.isActive) cont.resume(says) }
        }
    }

    override suspend fun ask(): SystemNotices {
        suspendCancellableCoroutine { cont ->
            center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge) { _, error ->
                if (error != null) PlatformLogger.w("SystemNotices", "asking failed: ${error.domain} ${error.code}")
                dispatch_async(dispatch_get_main_queue()) { if (cont.isActive) cont.resume(Unit) }
            }
        }
        return state()
    }

    override fun openSettings() {
        val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(url, emptyMap<Any?, Any>(), null)
    }
}
