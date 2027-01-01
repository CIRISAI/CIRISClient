package ai.ciris.mobile.shared.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionNone
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNPushNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/**
 * iOS shows a notification of the app in front, and says that one was pressed, only to a delegate; the app had none. It is set when
 * the app is first drawn. A press that starts the app comes before that: the app then opens on its first page, where what waits is said.
 */
@Composable
actual fun NotificationTapsHost() {
    LaunchedEffect(Unit) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        if (center.delegate == null) center.delegate = presses
        ScheduledTaskNotifications.hasNotificationPermission()
    }
}

/** Held here: the centre keeps its delegate weakly. A class with one of it, since the release link fails on an Apple class that is an `object`. */
private val presses = Presses()

private class Presses : NSObject(), UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(center: UNUserNotificationCenter, willPresentNotification: UNNotification, withCompletionHandler: (UNNotificationPresentationOptions) -> Unit) {
        // A wake from Apple's service while the app is in front: the app tells what came in by itself, as on Android (WakeNotice.shows).
        if (willPresentNotification.request.trigger is UNPushNotificationTrigger) return withCompletionHandler(UNNotificationPresentationOptionNone)
        withCompletionHandler(UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList)
    }

    override fun userNotificationCenter(center: UNUserNotificationCenter, didReceiveNotificationResponse: UNNotificationResponse, withCompletionHandler: () -> Unit) {
        NotificationTaps.press(didReceiveNotificationResponse.notification.request.content.userInfo[NotificationTarget.KEY] as? String)
        withCompletionHandler()
    }
}
