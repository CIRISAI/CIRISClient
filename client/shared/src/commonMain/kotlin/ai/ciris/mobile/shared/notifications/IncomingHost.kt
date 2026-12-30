package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.calls.platformAppInFront
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.AppVisibility
import ai.ciris.mobile.shared.platform.TestAutomation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.datetime.Clock

/**
 * **Hears what comes in and tells the person, for as long as somebody is signed in** (CSD-155): the watcher of the
 * device's stream and the alerts it feeds, for the device in use. Nothing where the device does not name
 * `self:notifications` ([served]) or nobody is signed in ([signedIn]). A test run sends nothing to the system and
 * makes no sound; what it can assert is what the lists then show.
 *
 * [openRoom]: the chat the person is looking at, by the id it has in the list. [busy]: this device is in a call, or
 * something rings here. [onMessage] and [onAsked] tell whoever keeps the list the event is about to read it again.
 */
@Composable
fun IncomingHost(
    apiClient: CIRISApiClient,
    nodeUrl: String,
    served: Boolean,
    signedIn: Boolean,
    openRoom: () -> String?,
    busy: () -> Boolean,
    onMessage: (room: String) -> Unit,
    onAsked: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val room by rememberUpdatedState(openRoom)
    val inCall by rememberUpdatedState(busy)
    val message by rememberUpdatedState(onMessage)
    val asked by rememberUpdatedState(onAsked)
    val alerts = remember {
        IncomingAlerts(
            sound = platformOnceSound(),
            notice = if (TestAutomation.isEnabled()) IncomingNotice.None else SystemIncomingNotice {
                // The app's name, and that there is something: never who or what (a locked screen is read by whoever holds the phone).
                "CIRIS" to LocalizationHelper.getString("mobile.notifications_something_new")
            },
            inFront = ::platformAppInFront,
            openRoom = { room() },
            busy = { inCall() },
            nowMs = { Clock.System.now().toEpochMilliseconds() },
        )
    }
    val watcher = remember(nodeUrl) {
        IncomingWatcher(
            apiClient.incomingTransport(nodeUrl), scope, alerts,
            onMessage = { message(it) },
            onAsked = { asked() },
            onResync = { message(""); asked() },
        )
    }
    DisposableEffect(watcher, served, signedIn) {
        if (served && signedIn) watcher.start()
        onDispose { watcher.stop() }
    }
    val visibility by AppVisibility.state.collectAsState()
    LaunchedEffect(visibility.visible) { if (visibility.visible) alerts.cameToFront() }
}
