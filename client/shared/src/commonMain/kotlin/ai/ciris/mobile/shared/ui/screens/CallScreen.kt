package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.calls.media.withSuppliedMedia
import ai.ciris.mobile.shared.calls.personKeyOf
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.platform.CallKind
import ai.ciris.mobile.shared.platform.CallPermissionState
import ai.ciris.mobile.shared.platform.MediaSource
import ai.ciris.mobile.shared.platform.MediaUnavailable
import ai.ciris.mobile.shared.platform.callPermissionStep
import ai.ciris.mobile.shared.platform.rememberCallMediaPlatform
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.components.CIRISIcons
import ai.ciris.mobile.shared.ui.primitives.OverPicture
import ai.ciris.mobile.shared.ui.primitives.PanelFrame
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.unit.dp

/**
 * A call in one room (CSD-134): before it, on the way into it, in it, and after it.
 *
 * Voice or Video is the whole choice. Then the devices that call needs are asked for, at that moment and never before,
 * and the call is joined. In the call the page is the stage ([CallStage]); what the call says is put on it here. On a
 * node without the call routes there is no call to join, and the page says so.
 *
 * Two of its boxes draw nothing: `state_call_devices` and `state_call_join` say in one word each, for a runner, how the
 * devices and the call stand.
 */
@Composable
fun CallScreen(
    roomLabel: String,
    /** Set when the person answered a ring: the screen joins at once, as voice or video. */
    answer: CallKind? = null,
    /** How many people the room has, for how the room hears of the call by default; null for a pair. */
    roomPeople: Int? = null,
    /** The node declares `chat:call:ring`: only then is there a choice of how the room hears of the call. */
    alertOffered: Boolean = false,
    /** To the room's chat. A call that goes on is kept, as the call bar. */
    onBack: () -> Unit,
    /** Leave, pressed in the call or on the way into it: out of it at once, and to the room's chat. */
    onLeave: () -> Unit = onBack,
    /** The call itself. Null on a node without the call routes: the screen then says it cannot connect. */
    call: ai.ciris.mobile.shared.viewmodels.CallViewModel? = null,
    /** Names a person key from this device's contacts; null when they are not a contact. */
    nameOf: (String) -> String? = { null },
    /** Someone in the call has no name here: the contacts are read again, once per person (CSD-134 §2.8). */
    onUnnamed: () -> Unit = {},
    /** The room's messages as they arrive: each one's id, and whether it is this person's own. For the count on Chat; null until they were read. */
    messages: List<Pair<String, Boolean>>? = null,
    /**
     * The room's own chat, messages and files, shown with the call (CSD-091 in
     * CSD-134); `onClose` hides it. Null leaves the call without one.
     */
    chat: (@Composable (onClose: () -> Unit) -> Unit)? = null,
    /** This device's microphone and camera, and the person's word on each; a test passes its own. */
    media: ai.ciris.mobile.shared.platform.CallMediaPlatform = rememberCallMediaPlatform(),
    /** The call ends when the app leaves the screen: a phone and the browser, never a computer, whatever the width of its window (CIRISClient#584). */
    endsAway: Boolean = ai.ciris.mobile.shared.calls.ActiveCalls.backgroundLeavesCall(),
    /** How this platform picks what to share, asked for in the call only; a test passes its own. */
    picker: @Composable () -> ai.ciris.mobile.shared.calls.media.SharePicker = { ai.ciris.mobile.shared.calls.media.rememberSharePicker() },
) {
    // A call held while the person was elsewhere in the app opens on the call again (CSD-134 §2.3).
    var state by remember(call) {
        mutableStateOf<CallPermissionState?>(call?.ready?.takeIf { ai.ciris.mobile.shared.calls.ActiveCalls.goesOn(call.state.value) })
    }
    // How the room hears of the call, the opener's choice; the node's own default
    // until the person picks (CIRISServer 0.5.255). Answering alerts nobody.
    var alert by remember(roomPeople) { mutableStateOf(ai.ciris.mobile.shared.calls.CallAlert.defaultFor(roomPeople)) }

    // One attempt: ask what is due, then step again with what was asked.
    fun advance(kind: CallKind, asked: Set<MediaSource>) {
        val next = callPermissionStep(
            kind,
            microphone = media.access(MediaSource.MICROPHONE),
            camera = media.access(MediaSource.CAMERA),
            asked = asked,
        )
        state = next
        if (next is CallPermissionState.Ready) call?.ready = next
        if (next is CallPermissionState.Asking) {
            media.requestAccess(next.source) { advance(kind, asked + next.source) }
        }
    }

    // Answering is the choice already made: go straight to asking for the devices.
    androidx.compose.runtime.LaunchedEffect(answer) {
        if (answer != null && state == null) advance(answer, emptySet())
    }

    val devices = when (val s = state) {
        null -> "idle"
        is CallPermissionState.Asking -> "loading"
        is CallPermissionState.MicrophoneDenied -> "refused"
        // No such device, or a build that cannot ask for one.
        is CallPermissionState.Unavailable -> if (s.reason == MediaUnavailable.NO_DEVICE) "not_on_this_node" else "error"
        is CallPermissionState.Ready -> "populated"
    }
    val ready = state as? CallPermissionState.Ready
    if (ready != null) {
        // Joined once; a call already going (the person came back to it) is not joined again.
        if (call != null) androidx.compose.runtime.LaunchedEffect(call) {
            if (call.state.value is ai.ciris.mobile.shared.calls.CallState.Idle) {
                call.join(ready.sendsVideo, if (answer != null || !alertOffered) null else alert)
            }
        }
        val live = call?.state?.collectAsState()?.value
        // What Call again and Rejoin send: the kind as before, and how the room hears of it where the node offers that.
        val hears = if (alertOffered) call?.rejoinAlert(roomPeople) else null
        Box(Modifier.fillMaxSize().testable("state_call_devices", devices)) {
            Box(Modifier.fillMaxSize().testable("state_call_join", joinWord(live))) {
                when {
                    // No call to join: this node serves none.
                    call == null || live == null -> CallPage(roomLabel) {
                        Text(
                            localizedString("mobile.call_not_connecting"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.testable("call_not_connecting"),
                        )
                        ToChat(onBack)
                    }
                    live is ai.ciris.mobile.shared.calls.CallState.InCall -> androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                        LiveCall(
                            call, live, ready, roomLabel, nameOf, onUnnamed, messages, onBack, onLeave, hears, picker(), chat,
                            compact = callIsCompact(maxWidth.value, maxHeight.value),
                        )
                    }
                    live is ai.ciris.mobile.shared.calls.CallState.Left -> CallPage(roomLabel) { EndedCall(call, live, ready, hears, onBack) }
                    live is ai.ciris.mobile.shared.calls.CallState.Refused -> CallPage(roomLabel) {
                        Text(
                            if (live.reasonId == ai.ciris.mobile.shared.calls.CallSession.CALL_FULL) fullText(live.maxPeople) else localizedString(live.reasonId),
                            color = MaterialTheme.colorScheme.error,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.testable("state_call_refused", live.reasonId),
                        )
                        ToChat(onBack)
                    }
                    // Asked, and no answer that can be read. The node gave no reason, so none is said; trying again may help.
                    live is ai.ciris.mobile.shared.calls.CallState.NotConnected -> CallPage(roomLabel) {
                        Text(
                            localizedString("call.end.not_started"),
                            color = MaterialTheme.colorScheme.error,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.testable("txt_call_not_started"),
                        )
                        CallAgain(ready, hears) { call.rejoin(hears) }
                        ToChat(onBack)
                    }
                    else -> {
                        val shell = ai.ciris.mobile.shared.ui.shell.LocalShellStage.current
                        androidx.compose.runtime.DisposableEffect(shell) { shell?.up?.value = true; onDispose { shell?.up?.value = false } }
                        CallStageWaiting(roomLabel.ifBlank { localizedString("mobile.call_title") }, onBack, onLeave, stop = shell?.stop ?: {})
                    }
                }
            }
        }
        return
    }
    Box(Modifier.fillMaxSize().testable("state_call_devices", devices)) { CallPage(roomLabel) {
        when (val s = state) {
            null -> {
                call?.let { ReachLines(it) { k -> ai.ciris.mobile.shared.calls.callName(k, emptyMap(), nameOf) } }
                CallChoice(onChoose = { advance(it, emptySet()) })
                if (alertOffered) AlertRow(alert, onChoose = { alert = it })
                if (endsAway) {
                    Text(
                        localizedString("mobile.call_ends_away"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.testable("txt_call_ends_away"),
                    )
                }
            }
            is CallPermissionState.Asking -> Text(
                localizedString(
                    if (s.source == MediaSource.MICROPHONE) "mobile.call_asking_microphone"
                    else "mobile.call_asking_camera"
                ),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.testable("call_asking", s.source.name.lowercase()),
            )
            is CallPermissionState.MicrophoneDenied -> {
                Text(
                    localizedString("mobile.call_microphone_denied"),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.testable("call_microphone_denied"),
                )
                OutlinedButton(
                    onClick = { state = null },
                    modifier = Modifier.testableWithHandler("btn_call_try_again") { state = null },
                ) { Text(localizedString("mobile.call_try_again")) }
            }
            is CallPermissionState.Unavailable -> {
                Text(
                    localizedString(
                        if (s.reason == MediaUnavailable.NO_DEVICE) "mobile.call_unavailable_no_device"
                        else "mobile.call_unavailable_platform"
                    ),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.testable("call_unavailable", s.reason.name.lowercase()),
                )
                ToChat(onBack)
            }
            is CallPermissionState.Ready -> Unit // Above: the call itself.
        }
    } }
}

/** What this device sends when it joins: a video call whose camera was refused goes on as a voice call. */
private val CallPermissionState.Ready.sendsVideo: Boolean get() = kind == CallKind.VIDEO && !audioOnly

/** How the call stands, in the card's words for a block that waits for an answer. */
private fun joinWord(s: ai.ciris.mobile.shared.calls.CallState?): String = when (s) {
    null, ai.ciris.mobile.shared.calls.CallState.NotConnected -> "error"
    ai.ciris.mobile.shared.calls.CallState.Idle, ai.ciris.mobile.shared.calls.CallState.Joining -> "loading"
    is ai.ciris.mobile.shared.calls.CallState.Refused -> "refused"
    is ai.ciris.mobile.shared.calls.CallState.Left -> "ended"
    is ai.ciris.mobile.shared.calls.CallState.InCall ->
        if (ai.ciris.mobile.shared.calls.CallSession.tilesFor(s).isEmpty()) "empty" else "populated"
}

/**
 * The page before a call and after it: the name, and what there is to do, in the middle and never wider than a hand.
 * It has no back of its own: the shell's arrow leaves it, as every page (CSD-149 §2.1).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CallPage(roomLabel: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val name = roomLabel.ifBlank { localizedString("mobile.call_title") }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = { Text(name) })
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
            Column(
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().testableVerticalScroll(name = "call_screen")
                    .testable("call_screen").padding(horizontal = 24.dp, vertical = 40.dp),
            ) {
                ai.ciris.mobile.shared.ui.primitives.InitialsCircle(name, name, 96.dp)
                Text(name, style = MaterialTheme.typography.headlineSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                content()
            }
        }
    }
}

@Composable
private fun ToChat(onBack: () -> Unit) = OutlinedButton(
    onClick = onBack,
    modifier = Modifier.testableWithHandler("btn_call_to_chat") { onBack() },
) { Text(localizedString("mobile.call_to_chat")) }

/** Call again, and under it what the press sends: the kind, and how the others hear of it (CSD-134 §2.8). */
@Composable
private fun CallAgain(ready: CallPermissionState.Ready, hears: ai.ciris.mobile.shared.calls.CallAlert?, onAgain: () -> Unit) {
    Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = onAgain, modifier = Modifier.testableWithHandler("btn_call_rejoin") { onAgain() }) { Text(localizedString("mobile.call_again")) }
        val sends = sendsAgain(ready, hears)
        Text(
            sends,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.testable("txt_call_rejoin_sends", sends),
        )
    }
}

/** "Video call · Ring them": the same words as the two buttons and the row under them. Without the second where the node offers no choice. */
@Composable
private fun sendsAgain(ready: CallPermissionState.Ready, hears: ai.ciris.mobile.shared.calls.CallAlert?): String = listOfNotNull(
    localizedString(if (ready.sendsVideo) "mobile.call_video" else "mobile.call_voice"), hears?.let { localizedString(alertKey(it)) },
).joinToString(" · ")

private fun alertKey(a: ai.ciris.mobile.shared.calls.CallAlert): String = when (a) {
    ai.ciris.mobile.shared.calls.CallAlert.RING -> "mobile.call_alert_ring"
    ai.ciris.mobile.shared.calls.CallAlert.NOTIFY -> "mobile.call_alert_notify"
    ai.ciris.mobile.shared.calls.CallAlert.OPEN -> "mobile.call_alert_open"
}

/** After a call that this person did not end: that it ended, how long it was, why where that is not simply that somebody left. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.EndedCall(
    call: ai.ciris.mobile.shared.viewmodels.CallViewModel,
    s: ai.ciris.mobile.shared.calls.CallState.Left,
    ready: CallPermissionState.Ready,
    hears: ai.ciris.mobile.shared.calls.CallAlert?,
    onBack: () -> Unit,
) {
    val from by call.startedMs.collectAsState()
    val to by call.endedMs.collectAsState()
    Text(localizedString("mobile.call_ended"), style = MaterialTheme.typography.titleMedium)
    val lasted = from?.let { a -> to?.let { b -> ai.ciris.mobile.shared.calls.stage.clockText((b - a) / 1000) } }
    if (lasted != null) Text(lasted, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testable("txt_call_lasted", lasted))
    if (s.reason != ai.ciris.mobile.shared.calls.LeaveReason.NO_ANSWER) s.noAnswer?.let { NoAnswerLine(it) }
    // The node's own reason for the end, where it has a sentence (CSD-134 §2.7); else the
    // end as `ended` words it. The tag's value is the reason's last word either way.
    val endId = s.endId
    val plain = s.reason == ai.ciris.mobile.shared.calls.LeaveReason.LEFT && endId == null
    Text(
        when {
            plain -> ""
            s.reason == ai.ciris.mobile.shared.calls.LeaveReason.FULL -> fullText(s.maxPeople)
            endId != null -> localizedString(endId)
            else -> localizedString(youLeftKey(s.reason))
        },
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testable("state_call_left", endId?.substringAfterLast('.') ?: s.reason.wire),
    )
    // This device is out of the call (its socket is closed); only the node's record may lag.
    val unconfirmed by call.leaveUnconfirmed.collectAsState()
    if (unconfirmed) {
        Text(
            localizedString("mobile.call_left_unconfirmed"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.testable("txt_call_left_unconfirmed"),
        )
    }
    // Removed from the room, a setting that refuses calls, or an expired room: not
    // something a tap undoes.
    if (s.reason !in NO_REJOIN) CallAgain(ready, hears) { call.rejoin(hears) }
    ToChat(onBack)
}

/** How the others hear of the call: one quiet row that names the choice and opens the three (CSD-134 §2.8). */
@Composable
private fun AlertRow(
    chosen: ai.ciris.mobile.shared.calls.CallAlert,
    onChoose: (ai.ciris.mobile.shared.calls.CallAlert) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    if (!open) {
        // A bare row, so that the choice is the tag's value and the press is one.
        Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.heightIn(min = 48.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                .testableClickable("btn_call_alerts", chosen.wire) { open = true }
                .semantics { role = androidx.compose.ui.semantics.Role.Button }
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(localizedString(alertKey(chosen)), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Icon(CIRISIcons.arrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    } else AlertChoice(chosen, onChoose)
}

/**
 * The person's switch for H.264 video, on a platform where H.264 is a separate
 * download (desktop; phones and the browser use the system's own). It is off
 * until they turn it on: turning it on fetches Cisco's OpenH264 library onto
 * this computer, and turning it off deletes it.
 *
 * Cisco's licence for that library asks for three things of this screen, and
 * they are why it reads as it does: the person can turn the codec on and off
 * here; Cisco's sentence is shown here, word for word and in English in every
 * language; and the licence can be read in full.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun H264Control(
    h264: ai.ciris.mobile.shared.calls.media.H264Download,
) {
    val state by h264.state.collectAsState()
    var showLicence by remember { mutableStateOf(false) }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().testable(
            "state_call_h264",
            when (state) {
                ai.ciris.mobile.shared.calls.media.H264Download.State.OFF -> "idle"
                ai.ciris.mobile.shared.calls.media.H264Download.State.DOWNLOADING -> "loading"
                ai.ciris.mobile.shared.calls.media.H264Download.State.ON -> "populated"
                ai.ciris.mobile.shared.calls.media.H264Download.State.FAILED_DOWNLOAD -> "error"
                ai.ciris.mobile.shared.calls.media.H264Download.State.FAILED_CHECK,
                ai.ciris.mobile.shared.calls.media.H264Download.State.FAILED_LOAD -> "refused"
            },
        ),
    ) {
        Text(
            localizedString(
                when (state) {
                    ai.ciris.mobile.shared.calls.media.H264Download.State.OFF -> "mobile.call_h264_off"
                    ai.ciris.mobile.shared.calls.media.H264Download.State.DOWNLOADING -> "mobile.call_h264_downloading"
                    ai.ciris.mobile.shared.calls.media.H264Download.State.ON -> "mobile.call_h264_on"
                    ai.ciris.mobile.shared.calls.media.H264Download.State.FAILED_DOWNLOAD -> "mobile.call_h264_failed_download"
                    ai.ciris.mobile.shared.calls.media.H264Download.State.FAILED_CHECK -> "mobile.call_h264_failed_check"
                    ai.ciris.mobile.shared.calls.media.H264Download.State.FAILED_LOAD -> "mobile.call_h264_failed_load"
                }
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("txt_call_h264_state"),
        )
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when (state) {
                ai.ciris.mobile.shared.calls.media.H264Download.State.DOWNLOADING -> Unit
                ai.ciris.mobile.shared.calls.media.H264Download.State.ON -> OutlinedButton(
                    onClick = { h264.turnOff() },
                    modifier = Modifier.testableWithHandler("btn_call_h264_off") { h264.turnOff() },
                ) { Text(localizedString("mobile.call_h264_turn_off")) }
                else -> {
                    val failed = state != ai.ciris.mobile.shared.calls.media.H264Download.State.OFF
                    OutlinedButton(
                        onClick = { h264.turnOn() },
                        modifier = Modifier.testableWithHandler("btn_call_h264_on") { h264.turnOn() },
                    ) { Text(localizedString(if (failed) "mobile.call_try_again" else "mobile.call_h264_turn_on")) }
                    // Downloaded and unusable: the way to delete it is here too.
                    if (state == ai.ciris.mobile.shared.calls.media.H264Download.State.FAILED_LOAD) {
                        OutlinedButton(
                            onClick = { h264.turnOff() },
                            modifier = Modifier.testableWithHandler("btn_call_h264_off") { h264.turnOff() },
                        ) { Text(localizedString("mobile.call_h264_turn_off")) }
                    }
                }
            }
            OutlinedButton(
                onClick = { showLicence = !showLicence },
                modifier = Modifier.testableWithHandler("btn_call_h264_licence") { showLicence = !showLicence },
            ) { Text(localizedString(if (showLicence) "mobile.call_h264_licence_hide" else "mobile.call_h264_licence")) }
        }
        // Cisco's sentence, exactly: its licence requires these words where the switch is.
        Text(
            ai.ciris.mobile.shared.calls.media.H264Download.ATTRIBUTION,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("txt_call_h264_attribution"),
        )
        if (showLicence) {
            Text(
                h264.licence,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testable("txt_call_h264_licence"),
            )
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CallChoice(onChoose: (CallKind) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth(),
    ) {
        for ((kind, tag, words) in listOf(
            Triple(CallKind.VOICE, "btn_call_voice", "mobile.call_voice"), Triple(CallKind.VIDEO, "btn_call_video", "mobile.call_video"),
        )) {
            Button(
                onClick = { onChoose(kind) },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                modifier = Modifier.weight(1f).widthIn(min = 150.dp).testableWithHandler(tag) { onChoose(kind) },
            ) {
                ai.ciris.mobile.shared.ui.glyphs.Glyph(
                    if (kind == CallKind.VOICE) ai.ciris.mobile.shared.ui.glyphs.GlyphName.ANSWER else ai.ciris.mobile.shared.ui.glyphs.GlyphName.CAMERA,
                    tint = LocalContentColor.current, size = 20.dp,
                )
                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                Text(localizedString(words))
            }
        }
    }
}

/**
 * How the room's other people hear of this call, if it starts one (CIRISServer 0.5.255,
 * Eric: the opener's choice). The node's default is picked to begin with: a room of at
 * most four rings, a bigger one is told. Joining a call already going alerts nobody.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AlertChoice(
    chosen: ai.ciris.mobile.shared.calls.CallAlert,
    onChoose: (ai.ciris.mobile.shared.calls.CallAlert) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.testable("opt_call_alert", chosen.wire)) {
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                ai.ciris.mobile.shared.calls.CallAlert.RING, ai.ciris.mobile.shared.calls.CallAlert.NOTIFY, ai.ciris.mobile.shared.calls.CallAlert.OPEN,
            ).forEach { a ->
                androidx.compose.material3.FilterChip(
                    selected = a == chosen,
                    onClick = { onChoose(a) },
                    label = { Text(localizedString(alertKey(a))) },
                    modifier = Modifier.testableWithHandler("btn_call_alert_${a.wire}") { onChoose(a) },
                )
            }
        }
        // A ring reaches a device only while the app is open on it (CIRISClient#510, #458):
        // the caller is told, so "nobody answered" is not read as "nobody wanted to".
        val ringLimit = localizedString("mobile.call_alert_ring_limit")
        Text(
            localizedString(
                when (chosen) {
                    ai.ciris.mobile.shared.calls.CallAlert.RING -> "mobile.call_alert_ring_says"
                    ai.ciris.mobile.shared.calls.CallAlert.NOTIFY -> "mobile.call_alert_notify_says"
                    ai.ciris.mobile.shared.calls.CallAlert.OPEN -> "mobile.call_alert_open_says"
                }
            ) + if (chosen == ai.ciris.mobile.shared.calls.CallAlert.RING) " $ringLimit" else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("txt_call_alert_says"),
        )
    }
}

/** Everyone and everything of a live call, put on the stage (CSD-134 §2.8). What is drawn how is [CallStage]'s. */
@Composable
private fun LiveCall(
    call: ai.ciris.mobile.shared.viewmodels.CallViewModel,
    s: ai.ciris.mobile.shared.calls.CallState.InCall,
    ready: CallPermissionState.Ready,
    roomLabel: String,
    contactName: (String) -> String?,
    onUnnamed: () -> Unit,
    messages: List<Pair<String, Boolean>>?,
    onBack: () -> Unit,
    onLeave: () -> Unit,
    hears: ai.ciris.mobile.shared.calls.CallAlert?,
    platformPicker: ai.ciris.mobile.shared.calls.media.SharePicker,
    chat: (@Composable (onClose: () -> Unit) -> Unit)?,
    compact: Boolean,
) {
    // F7: everything in the call is keyed by the room key on 0.6; a name comes from the fed-ID the node sent for it.
    val known: (String) -> String? = { k -> ai.ciris.mobile.shared.calls.callNameKnown(k, s.names) { contactName(it) ?: ai.ciris.mobile.shared.ceg.PersonNames.known(it) } }
    val someone = localizedString("mobile.call_someone")
    // The contact's name, else the short key, as the chat names a sender.
    fun name(key: String?): String = key?.let { known(it) ?: ai.ciris.mobile.shared.calls.callName(it, s.names, contactName) } ?: someone
    fun named(member: String): String = name(s.personKeyOf(member) ?: s.attendees[member]?.person ?: member)

    val tiles = ai.ciris.mobile.shared.calls.CallSession.tilesFor(s)
    // A contact added after the app read its contacts is a piece of their key until they are read again: once for each.
    var asked by remember(s.callId) { mutableStateOf(emptySet<String>()) }
    val unnamed = (tiles.mapNotNull { it.person } + s.rung.keys).filter { known(it) == null }.toSet() - asked
    androidx.compose.runtime.LaunchedEffect(unnamed) { if (unnamed.isNotEmpty()) { asked = asked + unnamed; onUnnamed() } }

    val look by call.look.collectAsState()
    val pictures by call.pictures.collectAsState()
    val self by call.selfPicture.collectAsState()
    val muted by call.muted.collectAsState()
    val cameraOff by call.cameraOff.collectAsState()
    val videoUnavailable by call.videoUnavailable.collectAsState()
    val arrangement by call.arrangement.collectAsState()
    val pinned by call.pinned.collectAsState()
    val started by call.startedMs.collectAsState()
    var panel by remember(s.callId) { mutableStateOf(CallPanel.NONE) }
    // The runner reads what was heard; a person sees who speaks. Twice a second, with the running time.
    var tick by remember { mutableStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(500); tick++ } }

    // ── who ──
    val reconnecting = ai.ciris.mobile.shared.calls.CallSession.reconnectingPeople(s)
    val again = localizedString("mobile.call_tile_reconnecting")
    fun isBack(a: ai.ciris.mobile.shared.calls.Attendee) = (a.person ?: a.member) in reconnecting || a.member in reconnecting
    val streams = pictures.filterKeys { it !in s.shares }
    fun nodes(a: ai.ciris.mobile.shared.calls.Attendee) = s.people?.firstOrNull { it.person == a.person }?.nodes.orEmpty() + a.member
    val faces = tiles.associate { a ->
        val id = a.person ?: a.member
        val picture = streams.entries.firstOrNull { it.value.publisher in nodes(a) }
        val heard = call.heard(a.member).also { tick }
        id to StageFace(
            id = id, name = name(a.person ?: s.personKeyOf(a.member)), picture = picture?.value?.image, stream = picture?.key,
            speaking = id in look.speaking, says = again.takeIf { isBack(a) && tiles.size > 1 },
            value = "frames=${heard?.frames ?: 0} hz=${heard?.hz?.let { kotlin.math.round(it).toInt() } ?: 0} " +
                "audio=${a.sendingAudio} video=${a.sendingVideo} paused=${a.videoPaused ?: ""}",
        )
    }
    val order = ai.ciris.mobile.shared.calls.stage.StageOrder.settle(look.order, faces.keys)
    val shares = s.shares.map { (stream, share) -> StageShare(stream, name(share.person), pictures[stream]?.image) }

    // ── the line under the name ──
    var slow by remember(s.callId) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(s.callId, s.ready) {
        slow = false
        if (!s.ready) { kotlinx.coroutines.delay(CONNECT_PATIENCE_MS); slow = true }
    }
    val lasts = started?.let { (call.nowMs() - it) / 1000 }.also { tick } ?: 0
    val status = statusOf(s, tiles.size, tiles.filter(::isBack), slow, lasts, ::name)

    // ── the notices ──
    val audioUnavailable by call.audioUnavailable.collectAsState()
    val h264Needed by call.h264Needed.collectAsState()
    val shareState by call.shareState.collectAsState()
    val shareStopUnconfirmed by call.shareStopUnconfirmed.collectAsState()
    val facts = ai.ciris.mobile.shared.calls.stage.NoticeFacts(
        // A call too big for video needs no camera: that it carries none is the line then, and asking for the camera again would do nothing.
        microphoneMissing = audioUnavailable, cameraMissing = videoUnavailable && s.videoAllowed, audioOnly = ready.audioOnly, talkingMuted = look.talkingMuted,
        h264Needed = tiles.filter { a -> nodes(a).any { it in h264Needed } }.map { it.person ?: it.member }.toSet(),
        shareRefused = (shareState as? ai.ciris.mobile.shared.calls.CallShare.State.Refused)?.reasonId,
        shareNotKnown = shareState is ai.ciris.mobile.shared.calls.CallShare.State.NotKnown,
        shareStopUnconfirmed = shareStopUnconfirmed && shareState is ai.ciris.mobile.shared.calls.CallShare.State.Stopped,
    )
    val sends = sendsAgain(ready, hears)
    // An act that opens More is not offered while More is open: it would do nothing.
    val more = { panel = CallPanel.MORE }.takeIf { panel != CallPanel.MORE }
    val notices = ai.ciris.mobile.shared.calls.stage.rank(s, facts).map { noticeOf(it, s, call, ::named, sends, { call.rejoinInCall(it, hears) }, more) }

    // ── the messages that came while the chat was closed: none is new until the room was read once ──
    val seen by call.seen.collectAsState()
    androidx.compose.runtime.LaunchedEffect(messages, panel) {
        if (messages != null && (call.seen.value == null || panel == CallPanel.CHAT)) call.saw(messages.map { it.first })
    }
    val unread = seen?.let { ai.ciris.mobile.shared.calls.stage.unread(messages.orEmpty(), it) } ?: 0

    // ── sharing ──
    val sharing = rememberShare(call, platformPicker)
    val shareKind by call.shareKind.collectAsState()
    val mark = if (shareState is ai.ciris.mobile.shared.calls.CallShare.State.Sharing) StageNotice(
        tag = "txt_call_sharing", localizedString(sharingKey(shareKind)), shareKind?.name?.lowercase() ?: "screen",
        StageAct(tag = "btn_call_share_stop", localizedString("mobile.call_share_stop")) { call.stopShare() },
    ) else null

    val view = StageView(
        title = roomLabel.ifBlank { localizedString("mobile.call_title") },
        status = status, saved = localizedString("mobile.call_not_saved"),
        self = StageFace("self", localizedString("mobile.call_you"), self),
        others = order.mapNotNull { faces[it] }, shares = shares, pinned = pinned, speaker = look.speaker, arrangement = arrangement,
        notices = notices, sharing = mark, muted = muted, cameraOff = if (!call.videoCall || videoUnavailable || !s.videoAllowed) null else cameraOff,
        canShare = s.videoAllowed && sharing.offered, panel = panel, unread = unread, compact = compact,
    )
    val acts = StageActs(
        back = onBack, mute = { call.setMuted(!muted) }, camera = { call.setCameraOff(!cameraOff) },
        leave = onLeave,
        share = { if (sharing.choices().isEmpty()) sharing.start(null) else panel = CallPanel.SHARE },
        panel = { panel = it }, pin = call::pin, arrange = call::arrange,
        drawn = { items, first -> call.drawn(items.map { it.id }.toSet(), first) },
    )
    // The stage is the page: the shell's bar gives way, and its stop stands on the stage's own top line.
    val shell = ai.ciris.mobile.shared.ui.shell.LocalShellStage.current
    androidx.compose.runtime.DisposableEffect(shell) { shell?.up?.value = true; onDispose { shell?.up?.value = false } }
    // Another page of the app draws no stage: nothing is decoded for it, and the sound goes on.
    androidx.compose.runtime.DisposableEffect(call) { onDispose { call.drawn(emptySet()) } }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(OverPicture.stage).testable("call_ready", if (ready.sendsVideo) "video" else "voice")) {
        val shown = panel != CallPanel.NONE && !(panel == CallPanel.CHAT && chat == null)
        val place = callChatPlace(shown, compact, maxWidth.value)
        val stageSize = when (place) {
            CallChatPlace.BESIDE -> Modifier.width(maxWidth - CALL_CHAT_WIDTH).fillMaxHeight()
            CallChatPlace.BELOW -> Modifier.fillMaxWidth().height(maxHeight * 0.45f)
            CallChatPlace.NONE -> Modifier.fillMaxSize()
        }
        // The stage is always the first child and only its size changes, so opening a panel never starts it anew.
        Box(stageSize.align(androidx.compose.ui.Alignment.TopStart).testable("call_screen")) { CallStage(view, acts, stop = shell?.stop ?: {}) }
        if (shown) {
            val frame = if (place == CallChatPlace.BESIDE) Modifier.align(androidx.compose.ui.Alignment.TopEnd).width(CALL_CHAT_WIDTH).fillMaxHeight()
            else Modifier.align(androidx.compose.ui.Alignment.BottomStart).fillMaxWidth().height(maxHeight * 0.55f)
            val beside = if (place == CallChatPlace.BESIDE) "beside" else "below"
            val edges = if (place == CallChatPlace.BESIDE) WindowInsetsSides.Vertical + WindowInsetsSides.End else WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
            val close = { panel = CallPanel.NONE }
            when (panel) {
                // The room's own chat, in the frame every panel has: inside the shell the chat's page draws no back of its own.
                CallPanel.CHAT -> PanelFrame(localizedString("mobile.call_chat"), "card_call_chat", "btn_call_panel_close", close, frame, beside, scrolls = false, edges = edges) {
                    chat?.invoke(close)
                }
                CallPanel.PEOPLE -> PanelFrame(localizedString("mobile.people_title"), "card_call_people_sheet", "btn_call_panel_close", close, frame, beside, scrolls = false, edges = edges) {
                    PeopleList(view, tiles.associate { (it.person ?: it.member) to it }, s, ::name, acts)
                }
                CallPanel.SHARE -> PanelFrame(localizedString("mobile.call_share"), "card_call_share_sheet", "btn_call_panel_close", close, frame, beside, edges = edges) {
                    sharing.choices().forEach { c ->
                        // The panel goes with the press, so one press is one share.
                        val pick = { panel = CallPanel.NONE; sharing.start(c) }
                        OutlinedButton(onClick = pick, modifier = Modifier.fillMaxWidth().testableWithHandler("btn_call_share_pick_${c.id}") { pick() }) { Text(c.title) }
                    }
                }
                else -> PanelFrame(localizedString("nav.destination.more"), "card_call_more_sheet", "btn_call_panel_close", close, frame, beside, edges = edges) {
                    MorePanel(call, s, view, acts, sharing, ::named)
                }
            }
        }
    }
}

/** The one line under the name. */
@Composable
private fun statusOf(
    s: ai.ciris.mobile.shared.calls.CallState.InCall,
    others: Int,
    back: List<ai.ciris.mobile.shared.calls.Attendee>,
    slow: Boolean,
    /** Seconds since this device and somebody else were both in the call. */
    lasts: Long,
    name: (String?) -> String,
): StageStatus {
    val rung = s.rung.toList().sortedBy { it.first }
    return when (ai.ciris.mobile.shared.calls.stage.statusLine(s, others, back.size, slow)) {
        ai.ciris.mobile.shared.calls.stage.StatusLine.WAITING -> StageStatus(tag = "txt_call_waiting", localizedString("mobile.call_waiting"))
        ai.ciris.mobile.shared.calls.stage.StatusLine.NOT_REACHED -> StageStatus(tag = "txt_call_not_reached", localizedString("mobile.call_not_reached"))
        ai.ciris.mobile.shared.calls.stage.StatusLine.CONNECTING -> StageStatus(tag = "txt_call_connecting", localizedString("mobile.claim_node_connecting"))
        ai.ciris.mobile.shared.calls.stage.StatusLine.RECONNECTING -> {
            val member = back.first().let { it.person ?: it.member }
            StageStatus(tag = "txt_call_tile_reconnecting.$member", localizedString("mobile.call_tile_reconnecting"), "link_closed")
        }
        ai.ciris.mobile.shared.calls.stage.StatusLine.RINGING -> {
            val (person, how) = rung.first { it.second == ai.ciris.mobile.shared.calls.RungState.RINGING }
            StageStatus(tag = "row_call_rung.$person", localizedString("mobile.call_rung_ringing", "who", name(person)), how.wire ?: "other")
        }
        ai.ciris.mobile.shared.calls.stage.StatusLine.RUNG -> {
            // The first of them whose answer has words: someone "in the call" with no tile yet has none.
            val said = rung.firstOrNull { rungKey(it.second) != null }
            if (said == null) StageStatus(tag = "state_call_alone", localizedString("mobile.call_alone"))
            else {
                val (person, how) = said
                StageStatus(tag = "row_call_rung.$person", localizedString(rungKey(how).orEmpty(), "who", name(person)), how.wire ?: "other")
            }
        }
        ai.ciris.mobile.shared.calls.stage.StatusLine.NO_ANSWER -> {
            val why = s.noAnswer ?: ai.ciris.mobile.shared.calls.NoAnswer.TIMEOUT
            StageStatus(tag = "txt_call_no_answer", localizedString(noAnswerKey(why)), why.name.lowercase())
        }
        ai.ciris.mobile.shared.calls.stage.StatusLine.ALONE -> StageStatus(tag = "state_call_alone", localizedString("mobile.call_alone"))
        ai.ciris.mobile.shared.calls.stage.StatusLine.CLOCK -> {
            val time = ai.ciris.mobile.shared.calls.stage.clockText(lasts)
            StageStatus(tag = "txt_call_clock", if (others < 2) time else time + " · " + localizedString("mobile.community_chat_room", "count", (others + 1).toString()), time)
        }
    }
}

/** A notice in words, with its act. Every person in it is named. */
@Composable
private fun noticeOf(
    n: ai.ciris.mobile.shared.calls.stage.Notice,
    s: ai.ciris.mobile.shared.calls.CallState.InCall,
    call: ai.ciris.mobile.shared.viewmodels.CallViewModel,
    named: (String) -> String,
    /** What a Rejoin sends, in words. */
    sends: String,
    rejoin: (from: String) -> Unit,
    /** Opens More; null while it is open. */
    more: (() -> Unit)?,
): StageNotice {
    val member = n.who
    val who = member?.let(named) ?: localizedString("mobile.call_someone")
    val again = localizedString("mobile.call_try_again")
    val refusals by ai.ciris.mobile.shared.calls.media.SuppliedMedia.shared.refusals.collectAsState()
    return when (n.kind) {
        ai.ciris.mobile.shared.calls.stage.NoticeKind.STRANDED -> StageNotice(
            tag = "txt_call_stranded", localizedString("mobile.call_cannot_reach_others"),
            act = StageAct(tag = "btn_call_rejoin_stranded", localizedString("mobile.call_rejoin"), note = sends) { rejoin("stranded") },
        )
        ai.ciris.mobile.shared.calls.stage.NoticeKind.PATH_FAILED -> {
            val f = s.pathFailures.getValue(member.orEmpty())
            val t = ai.ciris.mobile.shared.calls.MediaPathText
            val head = t.headline(f, f.person?.let(named) ?: who)
            StageNotice(
                tag = "row_call_path.$member", localizedString(head.key, head.params), f.cause,
                act = if (t.offersRetry(f)) StageAct(tag = "row_call_path__act.$member", localizedString("mobile.call_path_try_again"), note = sends) { rejoin("path") }
                else more?.let { StageAct(tag = "btn_call_path_details", localizedString("mobile.call_path_details"), run = it) },
            )
        }
        ai.ciris.mobile.shared.calls.stage.NoticeKind.MICROPHONE -> {
            // A microphone that is there and did not start is said as that (CIRISClient#633). Why it did not is never guessed.
            val failed by call.microphoneFailed.collectAsState()
            StageNotice(
                tag = "txt_call_audio_unavailable",
                localizedString(if (failed) "mobile.call_microphone_not_started" else "mobile.call_audio_unavailable_here"),
                refusals[ai.ciris.mobile.shared.calls.media.SuppliedKind.MICROPHONE] ?: if (failed) "not_started" else null,
                act = if (call.audioRetryable) StageAct(tag = "btn_call_microphone_retry", again) { call.retryMicrophone() } else null,
            )
        }
        ai.ciris.mobile.shared.calls.stage.NoticeKind.CAMERA -> {
            val why by call.cameraFailure.collectAsState()
            StageNotice(
                tag = "txt_call_video_unavailable",
                localizedString(
                    when (why) {
                        ai.ciris.mobile.shared.calls.media.MediaOpenFailure.IN_USE -> "mobile.call_camera_in_use"
                        ai.ciris.mobile.shared.calls.media.MediaOpenFailure.NOT_STARTED -> "mobile.call_camera_not_started"
                        null -> "mobile.call_video_unavailable_here"
                    }
                ),
                refusals[ai.ciris.mobile.shared.calls.media.SuppliedKind.CAMERA] ?: why?.wire,
                act = StageAct(tag = "btn_call_camera_retry", again) { call.retryCamera() },
            )
        }
        ai.ciris.mobile.shared.calls.stage.NoticeKind.NEW_CALL_WANTED -> StageNotice(tag = "txt_call_new_call_wanted", localizedString("mobile.call_new_call_wanted"))
        ai.ciris.mobile.shared.calls.stage.NoticeKind.TALKING_MUTED -> StageNotice(
            tag = "txt_call_talking_muted", localizedString("mobile.call_talking_muted"),
            act = StageAct(tag = "btn_call_unmute", localizedString("mobile.call_unmute")) { call.setMuted(false) },
        )
        ai.ciris.mobile.shared.calls.stage.NoticeKind.SHARE_REFUSED -> StageNotice(tag = "txt_call_share_refused", localizedString(n.detail.orEmpty()), n.detail)
        ai.ciris.mobile.shared.calls.stage.NoticeKind.SHARE_NOT_KNOWN -> StageNotice(tag = "txt_call_share_not_known", localizedString("mobile.call_share_not_known"))
        ai.ciris.mobile.shared.calls.stage.NoticeKind.SHARE_STOP_UNCONFIRMED -> StageNotice(tag = "txt_call_share_stop_unconfirmed", localizedString("mobile.call_share_stop_unconfirmed"))
        ai.ciris.mobile.shared.calls.stage.NoticeKind.H264_NEEDED -> StageNotice(
            tag = "txt_call_h264_needed.$member", localizedString("mobile.call_h264_needed_who", "who", who),
            act = more?.let { StageAct(tag = "btn_call_h264_show", localizedString("nav.destination.more"), run = it) },
        )
        ai.ciris.mobile.shared.calls.stage.NoticeKind.AUDIO_ONLY -> StageNotice(tag = "txt_call_audio_only", localizedString("mobile.call_audio_only"))
        ai.ciris.mobile.shared.calls.stage.NoticeKind.VIDEO_LIMITED ->
            StageNotice(tag = "txt_call_video_limited", localizedString(ai.ciris.mobile.shared.calls.CallSession.VIDEO_TWO_PEOPLE_ONLY), n.detail ?: "")
        ai.ciris.mobile.shared.calls.stage.NoticeKind.OWN_WITHHELD -> StageNotice(tag = "txt_call_own_withheld", localizedString("mobile.call_own_withheld"))
        ai.ciris.mobile.shared.calls.stage.NoticeKind.MUST_UPDATE -> StageNotice(tag = "txt_call_must_update.$member", localizedString("mobile.call_member_must_update", "name", who))
        ai.ciris.mobile.shared.calls.stage.NoticeKind.IN_OTHER_CALL -> StageNotice(tag = "txt_call_in_other_call.$member", localizedString("mobile.call_rung_busy", "who", who))
        ai.ciris.mobile.shared.calls.stage.NoticeKind.MEMBER_WAITS -> StageNotice(tag = "txt_call_member_waits.$member", localizedString("mobile.call_member_waits", "name", who))
        ai.ciris.mobile.shared.calls.stage.NoticeKind.MEMBERS_WAIT -> StageNotice(tag = "txt_call_members_wait", localizedString("mobile.call_members_wait"))
        ai.ciris.mobile.shared.calls.stage.NoticeKind.PAUSED -> StageNotice(tag = "txt_call_tile_paused.$member", who + " · " + localizedString(n.detail.orEmpty()), n.detail)
        ai.ciris.mobile.shared.calls.stage.NoticeKind.PATH_RESTORED -> {
            val r = s.pathRestored.getValue(member.orEmpty())
            val line = ai.ciris.mobile.shared.calls.MediaPathText.restored(
                r, r.person?.let(named) ?: who, r.through?.let { r.throughPerson?.let(named) ?: named(it) } ?: localizedString("mobile.call_path_relayer_unnamed"),
            )
            StageNotice(tag = "row_call_path_restored.$member", localizedString(line.key, line.params), r.via ?: "")
        }
        ai.ciris.mobile.shared.calls.stage.NoticeKind.DEPARTED -> {
            val why = s.departed.getValue(member.orEmpty())
            StageNotice(tag = "row_call_departed.$member", localizedString(memberLeftKey(why), "who", who), why.wire)
        }
    }
}

/** Everyone in the call: who they are, what they send, and a tap that gives them the large place. A search from ten on. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.PeopleList(
    view: StageView,
    tiles: Map<String, ai.ciris.mobile.shared.calls.Attendee>,
    s: ai.ciris.mobile.shared.calls.CallState.InCall,
    name: (String?) -> String,
    acts: StageActs,
) {
    var find by remember { mutableStateOf("") }
    if (view.others.size >= 10) {
        ai.ciris.mobile.shared.ui.primitives.CirisTextField(
            tag = "input_call_find", value = find, onValueChange = { find = it }, placeholder = localizedString("mobile.call_people_find"),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    val shown = view.others.filter { find.isBlank() || it.name.contains(find.trim(), ignoreCase = true) }
    androidx.compose.foundation.lazy.LazyColumn(
        state = ai.ciris.mobile.shared.platform.rememberTestableLazyListState("call_people"),
        modifier = Modifier.fillMaxWidth().weight(1f),
    ) {
        items(shown.size, key = { shown[it].id }) { i ->
            val f = shown[i]
            val person = f.id
            val a = tiles[person]
            val says = when {
                f.says != null -> f.says
                a?.sendingVideo == true -> localizedString("mobile.call_tile_video")
                f.speaking -> localizedString("mobile.call_tile_audio")
                else -> localizedString("mobile.call_tile_quiet")
            }
            val on = view.pinned == person
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().testableClickable("btn_call_pin_person.$person", if (on) "on" else "") { acts.pin(if (on) null else person) }
                    .semantics { role = androidx.compose.ui.semantics.Role.Button; selected = on }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                ai.ciris.mobile.shared.ui.primitives.InitialsCircle(person, f.name, 36.dp)
                Column(Modifier.weight(1f).testable("row_call_person.$person", says)) {
                    Text(f.name)
                    Text(says, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (on) Text(localizedString("mobile.call_pinned"), style = MaterialTheme.typography.labelMedium)
            }
        }
        // Who was rung and is not here, and what came of it.
        val absent = s.rung.filterKeys { it !in tiles }.toList().sortedBy { it.first }.filter { rungKey(it.second) != null }
        items(absent.size, key = { "rung-" + absent[it].first }) { i ->
            val (person, how) = absent[i]
            Text(
                localizedString(rungKey(how).orEmpty(), "who", name(person)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp).testable("row_call_rung.$person", how.wire ?: "other"),
            )
        }
    }
}

/** What is an option or a detail and not the state of the call now: the other notices, how the stage is arranged, relaying, the codec, saving. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MorePanel(
    call: ai.ciris.mobile.shared.viewmodels.CallViewModel,
    s: ai.ciris.mobile.shared.calls.CallState.InCall,
    view: StageView,
    acts: StageActs,
    share: ShareActs,
    named: (String) -> String,
) {
    view.notices.drop(1).forEach { n ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(n.text, modifier = Modifier.testable(n.tag, n.value))
            n.act?.let { a ->
                OutlinedButton(onClick = a.run, modifier = Modifier.testableWithHandler(a.tag) { a.run() }) { Text(a.label) }
                a.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
    // On a phone Share and how the stage is arranged are here; on a wide window they are on the stage.
    if (view.compact && view.others.isNotEmpty()) {
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testable("opt_call_layout", view.arrangement.name.lowercase())) {
            @Composable
            fun one(a: ai.ciris.mobile.shared.calls.stage.Arrangement, tag: String, says: String) = androidx.compose.material3.FilterChip(
                selected = view.arrangement == a, onClick = { acts.arrange(a) }, label = { Text(says) }, modifier = Modifier.testableWithHandler(tag) { acts.arrange(a) },
            )
            one(ai.ciris.mobile.shared.calls.stage.Arrangement.EVERYONE, tag = "opt_call_layout.everyone", localizedString("mobile.call_layout_everyone"))
            one(ai.ciris.mobile.shared.calls.stage.Arrangement.FOCUS, tag = "opt_call_layout.focus", localizedString("mobile.call_layout_focus"))
        }
    }
    if (view.compact && view.sharing == null && view.canShare) {
        OutlinedButton(onClick = acts.share, modifier = Modifier.testableWithHandler("btn_call_share") { acts.share() }) { Text(localizedString("mobile.call_share")) }
    }
    if (s.videoAllowed && !share.offered) {
        Text(
            localizedString("mobile.call_share_unavailable_here"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("txt_call_share_unavailable_here", share.refusal),
        )
    }
    if (!s.relaySeat) RelayRow(call, s)
    call.h264?.let { H264Control(it) }
    // Saving is the person's own stream only, and it waits on CIRISPersist#1067: said, with no button that cannot act.
    Text(
        localizedString("mobile.call_save_unavailable"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testable("txt_call_save_unavailable"),
    )
    s.pathFailures.values.sortedBy { it.member }.forEach { f -> MediaPathDetails(f, f.person?.let(named) ?: named(f.member)) }
}

/** How long "Connecting…" may last before the screen says the call has reached no one. */
private const val CONNECT_PATIENCE_MS = 20_000L

private val NO_REJOIN = setOf(
    ai.ciris.mobile.shared.calls.LeaveReason.REMOVED,
    ai.ciris.mobile.shared.calls.LeaveReason.EXPIRED,
    ai.ciris.mobile.shared.calls.LeaveReason.SHAPED_ONLY,
    ai.ciris.mobile.shared.calls.LeaveReason.ANONYMOUS,
)

/**
 * Why this device left, as a literal key each, so every one is checked and
 * translated. A setting that ends a call says what its join refusal says (edge 45.2.0).
 */
private fun youLeftKey(r: ai.ciris.mobile.shared.calls.LeaveReason) = when (r) {
    ai.ciris.mobile.shared.calls.LeaveReason.LEFT -> "mobile.call_you_left"
    ai.ciris.mobile.shared.calls.LeaveReason.BACKGROUNDED -> "mobile.call_you_backgrounded"
    ai.ciris.mobile.shared.calls.LeaveReason.REMOVED -> "mobile.call_you_removed"
    ai.ciris.mobile.shared.calls.LeaveReason.LOST -> "mobile.call_you_lost"
    ai.ciris.mobile.shared.calls.LeaveReason.EXPIRED -> "call.end.expired"
    ai.ciris.mobile.shared.calls.LeaveReason.SHAPED_ONLY -> "call.shaped_only"
    ai.ciris.mobile.shared.calls.LeaveReason.ANONYMOUS -> "call.anonymous_mode"
    ai.ciris.mobile.shared.calls.LeaveReason.FULL -> ai.ciris.mobile.shared.calls.CallSession.CALL_FULL
    ai.ciris.mobile.shared.calls.LeaveReason.NO_ANSWER -> "call.no_answer"
}

/**
 * `call.full` is the server's own sentence, number included ("This call already has 4
 * people…"): a server id's English must equal what the server sends, so the cap is in
 * the text, and a new cap is a new sentence from the server. `max_people` is passed in
 * case a later text carries the placeholder. Without the number, the sentence that needs none.
 */
@Composable
private fun fullText(maxPeople: Int?): String =
    if (maxPeople != null) localizedString(ai.ciris.mobile.shared.calls.CallSession.CALL_FULL, mapOf("max_people" to maxPeople.toString()))
    else localizedString("mobile.call_full_no_count")

/** Why someone else left. The node sends only the first four about others; the rest read as "left". */
private fun memberLeftKey(r: ai.ciris.mobile.shared.calls.LeaveReason) = when (r) {
    ai.ciris.mobile.shared.calls.LeaveReason.LEFT -> "mobile.call_member_left"
    ai.ciris.mobile.shared.calls.LeaveReason.BACKGROUNDED -> "mobile.call_member_backgrounded"
    ai.ciris.mobile.shared.calls.LeaveReason.REMOVED -> "mobile.call_member_removed"
    ai.ciris.mobile.shared.calls.LeaveReason.LOST -> "mobile.call_member_lost"
    ai.ciris.mobile.shared.calls.LeaveReason.EXPIRED,
    ai.ciris.mobile.shared.calls.LeaveReason.SHAPED_ONLY,
    ai.ciris.mobile.shared.calls.LeaveReason.ANONYMOUS,
    ai.ciris.mobile.shared.calls.LeaveReason.FULL,
    ai.ciris.mobile.shared.calls.LeaveReason.NO_ANSWER -> "mobile.call_member_left"
}

/**
 * The relay switch (CSD-134 §2.1): let others in the call connect through the
 * node that carries it, which is this device or, where the person switched node,
 * another. Remembered for that node. A phone on a metered or mobile connection
 * has it off unless the person turns it on, and says why. Not shown on a CIRIS
 * public server, which never relays calls.
 */
@Composable
private fun RelayRow(call: ai.ciris.mobile.shared.viewmodels.CallViewModel, s: ai.ciris.mobile.shared.calls.CallState.InCall) {
    val choice by call.relayChoice.collectAsState()
    val metered by call.meteredNetwork.collectAsState()
    val on = s.relaying ?: (choice.on == true)
    val here = call.relayNode.onThisDevice
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth().testable("row_call_relay.self", s.relayingFor.toString())) {
        // The whole line turns it, and it is one control to a screen reader and to the keyboard: the switch only shows how it stands.
        Row(
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testableClickable("row_call_relay__act.self", if (on) "on" else "off") { call.setRelay(!on) }
                .semantics(mergeDescendants = true) {
                    role = androidx.compose.ui.semantics.Role.Switch
                    toggleableState = if (on) androidx.compose.ui.state.ToggleableState.On else androidx.compose.ui.state.ToggleableState.Off
                },
        ) {
            Text(
                localizedString(if (here) "mobile.call_relay_switch" else "mobile.call_relay_switch_node"),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.Switch(checked = on, onCheckedChange = null)
        }
        if (metered == true && choice.on != true) {
            Text(
                localizedString("mobile.call_relay_metered_note"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (on && s.relayingFor > 0) {
            Text(
                localizedString(
                    if (here) "mobile.call_relaying_for" else "mobile.call_relaying_for_node",
                    mapOf("count" to s.relayingFor.toString()),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Sharing a screen or a window (CSD-134): a desktop lists its own choices; phones and the browser show the system's picker. */
private class ShareActs(
    val offered: Boolean,
    /** Test mode: the supplied screen clip was refused, and why. */
    val refusal: String?,
    val choices: () -> List<ai.ciris.mobile.shared.calls.media.ShareChoice>,
    val start: (ai.ciris.mobile.shared.calls.media.ShareChoice?) -> Unit,
)

@Composable
private fun rememberShare(call: ai.ciris.mobile.shared.viewmodels.CallViewModel, platformPicker: ai.ciris.mobile.shared.calls.media.SharePicker): ShareActs {
    // Test mode only: a supplied screen clip is one more choice, so a runner shares without the OS picker.
    val picker = remember(platformPicker) { platformPicker.withSuppliedMedia() }
    val refusals by ai.ciris.mobile.shared.calls.media.SuppliedMedia.shared.refusals.collectAsState()
    val refused = refusals[ai.ciris.mobile.shared.calls.media.SuppliedKind.SCREEN]
    return ShareActs(picker.unavailable == null && refused == null, refused, { picker.choices() }) { choice ->
        picker.pick(choice) { source -> if (source != null) call.startShare(source) }
    }
}

/** What others see of this device, said the same on the call's page and on the call bar (CSD-134 §2.8). */
internal fun sharingKey(kind: ai.ciris.mobile.shared.calls.media.VideoKind?): String =
    if (kind == ai.ciris.mobile.shared.calls.media.VideoKind.WINDOW) "mobile.call_sharing_window" else "mobile.call_sharing_screen"

/**
 * CSD-134 §2.1: why the media path to one member could not be set up, as sentences
 * built from translated parts ([ai.ciris.mobile.shared.calls.MediaPathText]); the
 * node's raw tokens sit under Details. "Try again" rejoins, and is offered only
 * where edge says trying again could help.
 */
@Composable
private fun MediaPathDetails(failure: ai.ciris.mobile.shared.calls.MediaPathFailure, person: String) {
    val t = ai.ciris.mobile.shared.calls.MediaPathText
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        val head = t.headline(failure, person)
        Text(localizedString(head.key, head.params), color = MaterialTheme.colorScheme.error)
        val mine = localizedString(t.natKey(failure.localNat?.legacyClass))
        val theirs = failure.peerNat?.let { localizedString(t.natKey(it.legacyClass)) }
        listOfNotNull(t.relay(failure), t.networks(failure, person, mine, theirs), t.portOpen(failure), t.advice(failure, person))
            .forEach { line -> Text(localizedString(line.key, line.params), style = MaterialTheme.typography.bodySmall) }
        t.details(failure).forEach { d ->
            Text(
                d,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** What came of ringing someone, as a sentence with {who}; null where their own tile says it. */
private fun rungKey(state: ai.ciris.mobile.shared.calls.RungState): String? = when (state) {
    ai.ciris.mobile.shared.calls.RungState.RINGING -> "mobile.call_rung_ringing"
    ai.ciris.mobile.shared.calls.RungState.NOTIFIED -> "mobile.call_rung_notified"
    ai.ciris.mobile.shared.calls.RungState.BUSY -> "mobile.call_rung_busy"
    ai.ciris.mobile.shared.calls.RungState.DECLINED -> "mobile.call_rung_declined"
    ai.ciris.mobile.shared.calls.RungState.UNREACHABLE -> "mobile.call_rung_unreachable"
    ai.ciris.mobile.shared.calls.RungState.REFUSED -> "mobile.call_rung_refused"
    ai.ciris.mobile.shared.calls.RungState.IN_CALL,
    ai.ciris.mobile.shared.calls.RungState.OTHER -> null
}

private fun noAnswerKey(why: ai.ciris.mobile.shared.calls.NoAnswer): String = when (why) {
    ai.ciris.mobile.shared.calls.NoAnswer.TIMEOUT -> "mobile.call_no_answer_timeout"
    ai.ciris.mobile.shared.calls.NoAnswer.UNREACHABLE -> "mobile.call_no_answer_unreachable"
    ai.ciris.mobile.shared.calls.NoAnswer.DECLINED -> "mobile.call_no_answer_declined"
}

@Composable
private fun NoAnswerLine(why: ai.ciris.mobile.shared.calls.NoAnswer) {
    Text(
        localizedString(noAnswerKey(why)),
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.testable("txt_call_no_answer", why.name.lowercase()),
    )
}

/**
 * Before calling: whether each other person in the room can be reached now, and when
 * they were last heard from (CIRISServer 0.5.255 `reach`, plan item 2.3). A call to
 * someone whose node has been off the network for days should say so before it rings,
 * not after it has looked open for a minute.
 */
@Composable
private fun ReachLines(call: ai.ciris.mobile.shared.viewmodels.CallViewModel, nameOf: (String) -> String?) {
    androidx.compose.runtime.LaunchedEffect(call) { call.loadReach() }
    val reach by call.reach.collectAsState()
    reach?.sortedBy { it.person }?.forEach { m ->
        val who = nameOf(m.person) ?: localizedString("mobile.call_someone")
        val (key, n) = reachLine(m)
        Text(
            if (n != null) localizedString(key, mapOf("who" to who, "n" to n.toString())) else localizedString(key, "who", who),
            color = if (m.reachableNow == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testable("row_call_reach_${m.person}", m.reachState ?: (m.reachableNow?.toString() ?: "unknown")),
        )
    }
}

/** The one sentence for a person's reach, and its number if it has one. Every key is a literal, so each is checked. */
internal fun reachLine(m: ai.ciris.mobile.shared.calls.ReachMember): Pair<String, Long?> {
    if (m.inCall) return "mobile.call_reach_in_call" to null
    if (m.reachableNow == true) return "mobile.call_reach_now" to null
    val ago = m.lastHeardMsAgo
    val notNow = m.reachableNow == false
    return when {
        ago == null -> (if (notNow) "mobile.call_reach_not_now" else "mobile.call_reach_unknown") to null
        ago < 60_000 -> (if (notNow) "mobile.call_reach_not_now_heard_just_now" else "mobile.call_reach_heard_just_now") to null
        ago < 3_600_000 -> (if (notNow) "mobile.call_reach_not_now_heard_min" else "mobile.call_reach_heard_min") to ago / 60_000
        // Hours up to two days, so "days" is never one.
        ago < 172_800_000 -> (if (notNow) "mobile.call_reach_not_now_heard_hours" else "mobile.call_reach_heard_hours") to ago / 3_600_000
        else -> (if (notNow) "mobile.call_reach_not_now_heard_days" else "mobile.call_reach_heard_days") to ago / 86_400_000
    }
}

/** The chat's width beside a call. */
private val CALL_CHAT_WIDTH = 420.dp

/** Beside only when the call keeps at least the chat's width plus room for a picture; narrower, the chat goes below. */
private val CALL_BESIDE_MIN_WIDTH = 900.dp

/** Where the room's chat sits on the call screen. There is no answer in which it covers the call. */
internal enum class CallChatPlace { NONE, BESIDE, BELOW }

/**
 * A phone, upright or on its side, or a window as small: Share, and Everyone or Focus, are in More there. The call's page
 * measures its own room, since the shell's flag for it, `LocalIsCompactWindow`, is set nowhere since the destinations shell.
 */
internal fun callIsCompact(widthDp: Float, heightDp: Float): Boolean = widthDp < 600f || heightDp < 480f

/**
 * Where the chat goes for a window of [widthDp] (CIRISClient#370). Beside the call only on a
 * window that is not compact and is wide enough for both; on a phone, and on any narrower window,
 * below it, each taking half the height. The video tiles and the call's controls stay in view
 * with the chat open on every platform.
 */
internal fun callChatPlace(chatShown: Boolean, compact: Boolean, widthDp: Float): CallChatPlace = when {
    !chatShown -> CallChatPlace.NONE
    !compact && widthDp >= CALL_BESIDE_MIN_WIDTH.value -> CallChatPlace.BESIDE
    else -> CallChatPlace.BELOW
}

/**
 * The room's messages while its call is on screen, for the count on the Chat control (CSD-134 §2.8). The chat starts
 * closed, and a closed chat reads nothing, so the room is entered and read here on the chat's own pace; opening the
 * chat enters the same room again and changes nothing.
 */
@Composable
internal fun messagesWhileInCall(
    chat: ai.ciris.mobile.shared.viewmodels.UserChatViewModel,
    communityId: String, label: String, memberCount: Int?,
): List<Pair<String, Boolean>>? {
    androidx.compose.runtime.LaunchedEffect(communityId) {
        val open = chat.community.value?.communityId
        if (open != communityId) chat.enterRoom(communityId, label, memberCount)
        val pace = ai.ciris.mobile.shared.platform.PollPace()
        while (true) {
            pace.pause(5_000)
            chat.poll()?.join()
        }
    }
    return messagesOf(chat, communityId)
}

/** The room's messages as the chat holds them now; null while it shows another room, or has not read this one yet. */
@Composable
private fun messagesOf(chat: ai.ciris.mobile.shared.viewmodels.UserChatViewModel, communityId: String): List<Pair<String, Boolean>>? {
    val community by chat.community.collectAsState()
    val messages by chat.messages.collectAsState()
    val read by chat.transcriptLoaded.collectAsState()
    if (community?.communityId != communityId || !read) return null
    return messages.map { it.attestationId to it.mine }
}

/** The call is the bar, and the page under it is [openRoom]'s own chat: what stands there was seen, and is not counted as new in the call. */
@Composable
internal fun SeenInTheChat(call: ai.ciris.mobile.shared.viewmodels.CallViewModel, room: String, openRoom: String?, chat: ai.ciris.mobile.shared.viewmodels.UserChatViewModel) {
    if (openRoom != room) return
    val messages = messagesOf(chat, room)
    androidx.compose.runtime.LaunchedEffect(messages) { messages?.let { all -> call.saw(all.map { it.first }) } }
}
