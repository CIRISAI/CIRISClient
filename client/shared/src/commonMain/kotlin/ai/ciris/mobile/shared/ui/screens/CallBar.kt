package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.CallSession
import ai.ciris.mobile.shared.calls.CallState
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * **The call bar** (CSD-134 §2.3, CIRISClient#500): while this device is in a call and the
 * person is anywhere else in the app, the call is this bar. It names the room and how many
 * are in the call, and has Mute, Camera and Leave in words. Pressing the room's name goes
 * back to the call. It has no close: the only way to be rid of it is Leave. So a call is
 * never out of sight, and never needs the whole screen.
 */
@Composable
fun CallBar(
    roomLabel: String,
    call: ai.ciris.mobile.shared.viewmodels.CallViewModel,
    onReturn: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by call.state.collectAsState()
    val muted by call.muted.collectAsState()
    val cameraOff by call.cameraOff.collectAsState()
    val videoUnavailable by call.videoUnavailable.collectAsState()
    val live = state as? CallState.InCall
    val room = roomLabel.ifBlank { localizedString("mobile.call_title") }
    // Everyone in the call, this device's person included: the others are its tiles.
    val count = live?.let { CallSession.tilesFor(it).size + 1 }
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        tonalElevation = 3.dp,
        modifier = modifier.fillMaxWidth().testable("card_call_bar", if (live != null) "in_call" else "joining"),
    ) {
        Column {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            TextButton(
                onClick = onReturn,
                modifier = Modifier.weight(1f).testableClickable("btn_call_bar_return") { onReturn() },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        localizedString("mobile.call_bar_room", "room", room),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        if (count != null) localizedString("mobile.call_bar_people", "count", count.toString())
                        else localizedString("mobile.call_joining"),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            if (live != null) {
                OutlinedButton(
                    onClick = { call.setMuted(!muted) },
                    modifier = Modifier.testableClickable("btn_call_bar_mute") { call.setMuted(!muted) },
                ) { Text(localizedString(if (muted) "mobile.call_unmute" else "mobile.call_mute")) }
                if (!videoUnavailable) {
                    OutlinedButton(
                        onClick = { call.setCameraOff(!cameraOff) },
                        modifier = Modifier.testableClickable("btn_call_bar_camera") { call.setCameraOff(!cameraOff) },
                    ) { Text(localizedString(if (cameraOff) "mobile.call_video_start" else "mobile.call_video_stop")) }
                }
            }
            Button(
                onClick = onLeave,
                modifier = Modifier.testableClickable("btn_call_bar_leave") { onLeave() },
            ) { Text(localizedString("mobile.call_leave")) }
        }
            // Someone who shares and walks away from the call shows others what they did not mean to (CSD-134 §2.8).
            val share by call.shareState.collectAsState()
            val stopUnconfirmed by call.shareStopUnconfirmed.collectAsState()
            if (share is ai.ciris.mobile.shared.calls.CallShare.State.Sharing) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 6.dp),
                ) {
                    Text(
                        localizedString("mobile.call_share_notification_text"),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f).testable("txt_call_bar_sharing"),
                    )
                    Button(
                        onClick = { call.stopShare() },
                        modifier = Modifier.testableClickable("btn_call_bar_share_stop") { call.stopShare() },
                    ) { Text(localizedString("mobile.call_share_stop")) }
                }
            } else if (stopUnconfirmed) {
                Text(
                    localizedString("mobile.call_share_stop_unconfirmed"),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 6.dp).testable("txt_call_bar_share_unconfirmed"),
                )
            }
        }
    }
}

