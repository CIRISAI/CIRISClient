package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.DeclineReason
import ai.ciris.mobile.shared.calls.IncomingRing
import ai.ciris.mobile.shared.calls.QuietRingSound
import ai.ciris.mobile.shared.calls.RingAlerts
import ai.ciris.mobile.shared.calls.RingNotice
import ai.ciris.mobile.shared.calls.RingNotifier
import ai.ciris.mobile.shared.calls.RingWatcher
import ai.ciris.mobile.shared.calls.platformAppInFront
import ai.ciris.mobile.shared.calls.platformRingNotifier
import ai.ciris.mobile.shared.calls.platformRingSound
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.InitialsCircle
import ai.ciris.mobile.shared.ui.primitives.OverPicture
import ai.ciris.mobile.shared.ui.primitives.RoundControl
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableWithHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Someone in a room started a call and this device is ringing (CSD-134; CIRISServer
 * 0.5.255). A banner over whatever screen is open, never a dialog: a ring must not
 * put a modal on top of a modal (plan item 2.1).
 *
 * Answer opens the call and joins it, which stops the ring here and on the person's
 * other devices. Decline tells the caller; while this device is already in another
 * call it says "busy" instead, and answering leaves that call.
 *
 * The ring's sound and the system's notice go through [RingAlerts] (CIRISClient#510):
 * the sound plays while something rings and this device is not in a call, and a ring
 * that arrives while the app is not in front is also given to the system. The caller's
 * line reports it: `txt_call_incoming_<room>` is `sound` or `quiet`. In test mode the
 * sound is [QuietRingSound] and nothing is given to the system.
 */
@Composable
fun IncomingCallBanner(
    watcher: RingWatcher,
    /** The room of the call this device is in, if any. */
    inCallRoom: String?,
    /** The caller's name from the key the ring names and the room it rings in; null is "Someone" (CIRISClient#380). */
    nameOf: (person: String?, room: String) -> String?,
    onAnswer: (IncomingRing) -> Unit,
    modifier: Modifier = Modifier,
    /** The sound and the system's notice; a test passes its own. */
    alerts: RingAlerts? = null,
) {
    val ringing by watcher.ringing.collectAsState()
    // A ring for the call already open here is not a ring: the node does not send one,
    // and if two people joined at once it would only say the obvious.
    val shown = ringing.filter { it.room != inCallRoom }
    val notices by watcher.notices.collectAsState()
    // A room already ringing here says it once.
    val told = notices.filter { n -> n.room != inCallRoom && shown.none { it.room == n.room } }
    val scope = rememberCoroutineScope()

    // The sound and the system's notice: RingAlerts decides, the platform plays. The test
    // runner's sound is silent and it sends nothing to the system.
    val ringAlerts = alerts ?: remember {
        if (ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()) RingAlerts(QuietRingSound, RingNotifier.None)
        else RingAlerts(platformRingSound(scope), platformRingNotifier(), ::platformAppInFront)
    }
    val someone = localizedString("mobile.call_someone")
    val noticeText = localizedString("mobile.call_incoming_notification_text")
    val voiceLine = localizedString("mobile.call_incoming_voice")
    val videoLine = localizedString("mobile.call_incoming_video")
    val rings = shown.map { ring ->
        val who = nameOf(ring.byPerson, ring.room) ?: someone
        RingNotice(ring.room, (if (ring.video) videoLine else voiceLine).replace("{who}", who), noticeText)
    }
    LaunchedEffect(rings, inCallRoom) { ringAlerts.update(rings, inCall = inCallRoom != null) }
    DisposableEffect(ringAlerts) { onDispose { ringAlerts.stop() } }
    val sounding by ringAlerts.sounding.collectAsState()

    if (shown.isEmpty() && told.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.padding(12.dp).widthIn(max = 520.dp).testable("card_call_incoming", (shown.size + told.size).toString()),
    ) {
        shown.forEach { ring ->
            val who = nameOf(ring.byPerson, ring.room) ?: localizedString("mobile.call_someone")
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 6.dp,
                shape = MaterialTheme.shapes.large,
                color = OverPicture.stage,
                modifier = Modifier.fillMaxWidth().testable("row_call_incoming_${ring.room}", if (ring.video) "video" else "voice"),
            ) {
                val answer = {
                    watcher.answered(ring.room)
                    onAnswer(ring)
                }
                val decline: () -> Unit = {
                    val reason = if (inCallRoom != null) DeclineReason.BUSY else DeclineReason.DECLINED
                    scope.launch { watcher.decline(ring.room, reason) }
                }
                // The name, what kind of call, and two round buttons: the call's own language (CSD-134 §2.8). On a
                // narrow page or at large text the buttons go under the name.
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).widthIn(min = 180.dp).align(androidx.compose.ui.Alignment.CenterVertically),
                    ) {
                        InitialsCircle(ring.byPerson ?: ring.room, who, 48.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                who,
                                style = MaterialTheme.typography.titleMedium,
                                color = OverPicture.ink,
                                modifier = Modifier.testable("txt_call_incoming_${ring.room}", if (sounding) "sound" else "quiet"),
                            )
                            Text(
                                localizedString(if (ring.video) "mobile.call_video" else "mobile.call_voice"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = OverPicture.dim,
                            )
                            if (inCallRoom != null) {
                                Text(
                                    localizedString("mobile.call_incoming_leaves_current"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OverPicture.ink,
                                    modifier = Modifier.testable("txt_call_incoming_leaves_current"),
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        RoundControl(GlyphName.HANG_UP, localizedString("mobile.call_decline"), "btn_call_decline_${ring.room}", decline, danger = true, size = 48.dp)
                        RoundControl(
                            if (ring.video) GlyphName.CAMERA else GlyphName.ANSWER, localizedString("mobile.call_answer"), "btn_call_answer_${ring.room}", answer,
                            active = true, size = 48.dp,
                        )
                    }
                }
            }
        }
        told.forEach { ring ->
            val who = nameOf(ring.byPerson, ring.room) ?: localizedString("mobile.call_someone")
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 3.dp,
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth().testable("row_call_notice_${ring.room}", if (ring.video) "video" else "voice"),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        localizedString("mobile.call_notice", "who", who),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (inCallRoom != null) {
                        Text(
                            localizedString("mobile.call_incoming_leaves_current"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val join = {
                            watcher.answered(ring.room)
                            onAnswer(ring)
                        }
                        val dismiss = { watcher.dismissNotice(ring.room) }
                        Button(
                            onClick = join,
                            modifier = Modifier.testableWithHandler("btn_call_notice_join_${ring.room}") { join() },
                        ) { Text(localizedString("mobile.call_notice_join")) }
                        OutlinedButton(
                            onClick = dismiss,
                            modifier = Modifier.testableWithHandler("btn_call_notice_dismiss_${ring.room}") { dismiss() },
                        ) { Text(localizedString("mobile.call_notice_dismiss")) }
                    }
                }
            }
        }
    }
}
