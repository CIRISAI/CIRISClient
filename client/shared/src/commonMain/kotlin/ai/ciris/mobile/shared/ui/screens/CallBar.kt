package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.CallSession
import ai.ciris.mobile.shared.calls.CallState
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Where the call bar stands (CSD-134 §2.3): above the navigation where that is at the bottom, and across the top where it
 * is the rail. Across the top in a chat too, whose composer has the bottom edge (CSD-149 §6.3): the keyboard would cover it.
 */
internal fun callBarOnTop(band: ai.ciris.mobile.shared.ui.theme.LayoutBand, screen: ai.ciris.mobile.shared.Screen): Boolean =
    band.rail || ai.ciris.mobile.shared.screenHostsComposer(screen)

/**
 * **The call bar** (CSD-134 §2.3, CIRISClient#500): while this device is in a call and the
 * person is anywhere else in the app, the call is this bar. It names the room and how many
 * are in the call, and has Mute, Camera and Leave in words. Pressing the room's name goes
 * back to the call. It has no close: the only way to be rid of it is Leave. So a call is
 * never out of sight, and never needs the whole screen.
 */
@OptIn(ExperimentalLayoutApi::class)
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
        // The room's name beside the buttons where they leave it room, else over them: on a phone their words fill the line.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            TextButton(
                onClick = onReturn,
                modifier = Modifier.weight(1f).widthIn(min = 160.dp).align(Alignment.CenterVertically).testableWithHandler("btn_call_bar_return") { onReturn() },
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
            // In the bar's own ink: the brand's red is too faint on this ground.
            val ink = MaterialTheme.colorScheme.onPrimaryContainer
            val quiet = ButtonDefaults.outlinedButtonColors(contentColor = ink)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.align(Alignment.CenterVertically),
            ) {
            if (live != null) {
                OutlinedButton(
                    onClick = { call.setMuted(!muted) }, colors = quiet, border = BorderStroke(1.dp, ink),
                    modifier = Modifier.testableWithHandler("btn_call_bar_mute") { call.setMuted(!muted) },
                ) { Text(localizedString(if (muted) "mobile.call_unmute" else "mobile.call_mute")) }
                // As on the call's own page: a camera to turn on or off, in a video call the node carries video for.
                if (call.videoCall && (live.videoAllowed || live.videoAskable) && !videoUnavailable) {
                    val off = cameraOff || live.videoAskable
                    val press = { if (live.videoAskable) { call.askForVideo(); call.setCameraOff(false) } else call.setCameraOff(!cameraOff) }
                    OutlinedButton(
                        onClick = press, colors = quiet, border = BorderStroke(1.dp, ink),
                        modifier = Modifier.testableWithHandler("btn_call_bar_camera") { press() },
                    ) { Text(localizedString(if (off) "mobile.call_video_start" else "mobile.call_video_stop")) }
                }
            }
            Button(
                onClick = onLeave,
                modifier = Modifier.testableWithHandler("btn_call_bar_leave") { onLeave() },
            ) { Text(localizedString("mobile.call_leave")) }
            }
        }
            // Someone who shares and walks away from the call shows others what they did not mean to (CSD-134 §2.8).
            val share by call.shareState.collectAsState()
            val shareKind by call.shareKind.collectAsState()
            val stopUnconfirmed by call.shareStopUnconfirmed.collectAsState()
            if (share is ai.ciris.mobile.shared.calls.CallShare.State.Sharing) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 6.dp),
                ) {
                    Text(
                        localizedString(sharingKey(shareKind)),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f).testable("txt_call_bar_sharing", shareKind?.name?.lowercase() ?: "screen"),
                    )
                    Button(
                        onClick = { call.stopShare() },
                        modifier = Modifier.testableWithHandler("btn_call_bar_share_stop") { call.stopShare() },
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


/**
 * Where the bar was, after a Leave the node did not confirm (CSD-134 §2.3): this device is out of the call, and whether
 * the node recorded it is not known. The person is on another page by then, so it is said there, until they put it away.
 */
@Composable
fun CallLeftUnconfirmed(call: ai.ciris.mobile.shared.viewmodels.CallViewModel, onClose: () -> Unit) {
    val unconfirmed by call.leaveUnconfirmed.collectAsState()
    if (!unconfirmed) return
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 4.dp)) {
            Text(
                localizedString("mobile.call_left_unconfirmed"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp).testable("txt_call_left_unconfirmed"),
            )
            IconButton(onClick = onClose, modifier = Modifier.testableWithHandler("btn_call_left_close") { onClose() }) {
                Icon(CIRISIcons.close, contentDescription = localizedString("mobile.common_close"))
            }
        }
    }
}
