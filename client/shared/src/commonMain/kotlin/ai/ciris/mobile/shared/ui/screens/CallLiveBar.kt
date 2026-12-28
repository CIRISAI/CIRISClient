package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.LiveCallBar
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * **A call is in progress in the room on screen** (CSD-134 §2.3; CIRISClient#509): one
 * line that says so and Join, for a person who was not rung, came to the room late, or
 * is on another of their devices. It is in the layout, not over it, and stays for as
 * long as the node says the call is live.
 *
 * Join opens this room's call and joins it at once, voice or video as the call is: the
 * node puts a join in a room with a live call into that call. A call this person
 * started themselves says so, and offers Join only where [LiveCallBar.canJoin].
 */
@Composable
fun CallLiveBar(bar: LiveCallBar, onJoin: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 3.dp,
        modifier = modifier.fillMaxWidth().testable("card_call_live", if (bar.video) "video" else "voice"),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    localizedString(if (bar.video) "mobile.call_live_video" else "mobile.call_live_voice"),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.testable("txt_call_live", if (bar.mine) "mine" else "room"),
                )
                if (bar.mine) {
                    Text(
                        localizedString("mobile.call_live_yours"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.testable("txt_call_live_yours"),
                    )
                }
            }
            if (bar.canJoin) {
                Button(
                    onClick = onJoin,
                    modifier = Modifier.testableWithHandler("btn_call_live_join") { onJoin() },
                ) { Text(localizedString("mobile.call_notice_join")) }
            }
        }
    }
}
