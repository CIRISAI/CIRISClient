package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.RingSound
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import ai.ciris.mobile.shared.models.notifications.NotifyMode
import ai.ciris.mobile.shared.models.notifications.Quiet
import ai.ciris.mobile.shared.models.notifications.Told
import ai.ciris.mobile.shared.platform.AppVisibility
import ai.ciris.mobile.shared.platform.Platform
import ai.ciris.mobile.shared.platform.SystemNotices
import ai.ciris.mobile.shared.platform.SystemNoticesAccess
import ai.ciris.mobile.shared.platform.getPlatform
import ai.ciris.mobile.shared.platform.rememberSystemNotices
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.sounds.Sound
import ai.ciris.mobile.shared.sounds.Sounds
import ai.ciris.mobile.shared.ui.components.refusalSentence
import ai.ciris.mobile.shared.ui.primitives.ChoiceOption
import ai.ciris.mobile.shared.ui.primitives.HeldChoice
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.NotificationSettingsViewModel
import ai.ciris.mobile.shared.viewmodels.NotificationsRead
import ai.ciris.mobile.shared.viewmodels.NotificationsWrite
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** CSD-155's tags. Pure, so a test can build them. */
object NotificationsTags {
    const val SCREEN = "screen_notifications"
    /** What the read of the settings came to: its value is the state's name (`idle` ... `populated`). */
    const val STATE = "state_notifications_settings"
    const val LOADING = "state_notifications_settings__loading"
    const val ERROR = "state_notifications_settings__error"
    const val REFUSED = "state_notifications_settings__refused"
    const val NOT_HERE = "state_notifications_settings__not_on_this_node"
    /** The rows, once the device has answered with its settings. */
    const val ROWS = "state_notifications_settings__populated"
    const val RETRY = "btn_notifications_retry"
    const val TURN_ON = "btn_notifications_turn_on"
    const val TURN_OFF = "btn_notifications_turn_off"
    const val NOTHING_SHOWN = "txt_notifications_nothing_shown"
    /** What this device's own system allows, while that is not everything: the sentence, and the question or the way to the system's settings. */
    const val SYSTEM = "txt_notifications_system"
    const val SYSTEM_ASK = "btn_notifications_system_ask"
    const val SYSTEM_SETTINGS = "btn_notifications_system_settings"
    // What the device holds for each question: the answer that is marked. Its text is the answer's label.
    const val MESSAGES = "txt_notifications_messages"
    const val MESSAGE_SOUND = "txt_notifications_message_sound"
    const val CALLS = "txt_notifications_calls"
    const val RING = "txt_notifications_ring"
    const val REQUESTS = "txt_notifications_requests"
    // Each other answer, keyed by the mode (`sound`, `silent`, `off`) or by the sound's name: a press saves it.
    fun setMessages(mode: String) = "btn_notifications_set_messages.$mode"
    fun setMessageSound(sound: String) = "btn_notifications_set_message_sound.$sound"
    fun setCalls(mode: String) = "btn_notifications_set_calls.$mode"
    fun setRing(sound: String) = "btn_notifications_set_ring.$sound"
    fun setRequests(mode: String) = "btn_notifications_set_requests.$mode"
    const val QUIET_NOW = "txt_notifications_quiet_now"
    const val QUIET_END = "btn_notifications_quiet_end"
    const val QUIET_HOUR = "btn_notifications_quiet_hour"
    const val QUIET_MORNING = "btn_notifications_quiet_morning"
    const val QUIET_ON = "btn_notifications_quiet_on"
    const val REPEAT_ON = "btn_notifications_repeat_calls_turn_on"
    const val REPEAT_OFF = "btn_notifications_repeat_calls_turn_off"
    /** A closed phone is not woken (until the device can wake it). */
    /** People and chats with settings of their own: a row each, and the press that opens its page. */
    fun own(entry: String) = "row_notifications_own.$entry"
    fun openPerson(entry: String) = "btn_notifications_open_person.$entry"
    fun openRoom(entry: String) = "btn_notifications_open_room.$entry"
    const val CLOSED = "txt_notifications_closed"
    /** "Also when CIRIS is closed", on a device that has a push service: the switch, and how it stands. */
    const val PUSH_ON = "btn_notifications_push_turn_on"
    const val PUSH_OFF = "btn_notifications_push_turn_off"
    const val PUSH_STATE = "txt_notifications_push_state"
    const val SAVING = "txt_notifications_saving"
    const val NOT_SAVED = "txt_notifications_not_saved"
    const val NOT_KNOWN = "txt_notifications_not_known"
}

/** The hour do not disturb ends at when it is begun "until tomorrow morning", on this device's clock. */
internal const val QUIET_MORNING_HOUR = 7

/** Tomorrow at [QUIET_MORNING_HOUR] on this device's clock, as the device counts time. */
internal fun tomorrowMorningMs(now: Instant, zone: TimeZone): Long {
    val tomorrow = now.toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY)
    return LocalDateTime(tomorrow.year, tomorrow.monthNumber, tomorrow.dayOfMonth, QUIET_MORNING_HOUR, 0).toInstant(zone).toEpochMilliseconds()
}

/** A moment as this device's clock shows it: `07:00`, and with the date where it is not today. */
internal fun clockOf(ms: Long, now: Instant, zone: TimeZone): String {
    val at = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone)
    val time = "${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}"
    val nextDay = now.toLocalDateTime(zone).date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone).toEpochMilliseconds()
    return if (ms < nextDay + 24 * 3_600_000L) time else "${at.date} $time"
}

/** Do not disturb was begun by hand and has not run out: the page offers to end it. The times of day are the device's. */
internal fun quietByHand(settings: NotificationSettings, nowMs: Long): Quiet? =
    settings.quietNow?.takeIf { it.untilMs == null || it.untilMs > nowMs }

/**
 * **Notifications on this device** (CSD-155), under Me: what the device holds, and every change saved to it at once.
 *
 * The page draws what the device answered and never a value of its own: while a change is out every control waits,
 * and a change that was not saved is said, with the settings as the device has them.
 *
 * [preview] plays a sound when it is chosen, on a device that can play the named ones; null draws the choice without.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationsScreen(
    viewModel: NotificationSettingsViewModel,
    modifier: Modifier = Modifier,
    preview: RingSound? = null,
    now: () -> Instant = { Clock.System.now() },
    zone: TimeZone = TimeZone.currentSystemDefault(),
    /** An iPhone stops an app that is not in front, so there the page says more than "while CIRIS is closed". */
    iPhone: Boolean = getPlatform() == Platform.IOS,
    /** What the system of this device lets the app show: a phone's own question and its own settings. */
    system: SystemNoticesAccess = rememberSystemNotices(),
    /** What this person calls a person or a chat that has settings of its own; null where the lists no longer have it. */
    nameOf: (OwnSubject) -> String? = { null },
    /** Opens that person's or that chat's page. */
    onOwn: ((OwnSubject) -> Unit)? = null,
) {
    LaunchedEffect(viewModel) { viewModel.open() }
    val read by viewModel.read.collectAsState()
    val saving by viewModel.saving.collectAsState()
    val result by viewModel.result.collectAsState()
    val refusal by viewModel.refusal.collectAsState()
    val push by viewModel.push.collectAsState()
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val scope = rememberCoroutineScope()
    val hearing = remember { arrayOfNulls<Job>(1) }
    // Asked when the page opens and each time the app is in front again: the person may come back from the system's settings.
    var allows by remember(system) { mutableStateOf<SystemNotices?>(null) }
    val visibility by AppVisibility.state.collectAsState()
    LaunchedEffect(system, visibility.visible) { if (visibility.visible) allows = runCatching { system.state() }.getOrNull() }
    DisposableEffect(preview) { onDispose { hearing[0]?.cancel(); runCatching { preview?.stop() } } }
    /** The chosen sound, once: a ring for as long as one round of it, a message sound to its end. */
    fun hear(sound: Sound?) {
        if (preview == null || sound == null) return
        hearing[0]?.cancel()
        hearing[0] = scope.launch {
            runCatching { preview.stop(); preview.start(sound) }
            try { delay(minOf(sound.lengthMs.toLong(), 3_000L)) } finally { runCatching { preview.stop() } }
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(16.dp).testable(NotificationsTags.SCREEN)) {
      Column(
        modifier = Modifier.weight(1f).fillMaxWidth().testableVerticalScroll(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Spacer(Modifier.height(36.dp))
        Text(localizedString("nav.surface.notifications"), style = type.title, color = t.ink)
        val state = when (val r = read) {
            NotificationsRead.NotAsked -> "idle"
            NotificationsRead.Loading -> "loading"
            NotificationsRead.NotOnThisDevice -> "not_on_this_node"
            is NotificationsRead.Failed -> if (r.refusal != null) "refused" else "error"
            is NotificationsRead.Loaded -> "populated"
        }
        Column(modifier = Modifier.fillMaxWidth().testable(NotificationsTags.STATE, state)) {
        when (val r = read) {
            NotificationsRead.NotAsked, NotificationsRead.Loading -> StateBlock(ListState.Loading, tag = NotificationsTags.LOADING)
            NotificationsRead.NotOnThisDevice -> StateBlock(ListState.Empty(localizedString("mobile.chat_op_no_route")), tag = NotificationsTags.NOT_HERE)
            is NotificationsRead.Failed -> if (r.refusal != null) {
                StateBlock(ListState.Error(refusalSentence(r.refusal.reasonId, r.refusal.detail)), tag = NotificationsTags.REFUSED)
            } else {
                StateBlock(ListState.Error(localizedString("mobile.notifications_read_failed")), tag = NotificationsTags.ERROR) {
                    CirisTextButton(localizedString("mobile.common_retry"), tag = NotificationsTags.RETRY, onClick = viewModel::retry)
                }
            }
            is NotificationsRead.Loaded -> Column(
                modifier = Modifier.fillMaxWidth().testable(NotificationsTags.ROWS),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                val s = r.settings
                val can = !saving
                NotificationsSwitchRow(
                    label = localizedString("mobile.notifications_on"), on = s.on, enabled = can,
                    tag = if (s.on) NotificationsTags.TURN_OFF else NotificationsTags.TURN_ON,
                ) { viewModel.change { it.withOn(!s.on) } }

                if (!s.on) {
                    val text = localizedString("mobile.notifications_nothing_shown")
                    Text(text, style = type.body, color = t.dim, modifier = Modifier.testable(NotificationsTags.NOTHING_SHOWN, text))
                    return@Column
                }
                SystemLine(allows, onAsk = { scope.launch { allows = runCatching { system.ask() }.getOrNull() } }, onSettings = system::openSettings)

                // ── Messages, calls, people you don't know yet ──
                val messageMode = s.messages.mode ?: NotifyMode.SOUND
                ModeChoice(NotificationsTags.MESSAGES, NotificationsTags::setMessages, localizedString("mobile.notifications_messages"), null, localizedString("mobile.notifications_mode_sound"), messageMode, can) { m ->
                    viewModel.change { it.withMessages(it.messages.copy(mode = m)) }
                }
                if (messageMode == NotifyMode.SOUND) {
                    SoundChoice(
                        NotificationsTags.MESSAGE_SOUND, NotificationsTags::setMessageSound, localizedString("mobile.notifications_message_sound"), Sounds.messages, s.messages.sound, can,
                        hear = { hear(Sounds.message(it)) },
                    ) { name -> viewModel.change { it.withMessages(it.messages.copy(sound = name)) } }
                }
                val callMode = s.calls.mode ?: NotifyMode.SOUND
                ModeChoice(NotificationsTags.CALLS, NotificationsTags::setCalls, localizedString("mobile.notifications_calls"), null, localizedString("mobile.notifications_mode_ring"), callMode, can) { m ->
                    viewModel.change { it.withCalls(it.calls.copy(mode = m)) }
                }
                if (callMode == NotifyMode.SOUND) {
                    SoundChoice(
                        NotificationsTags.RING, NotificationsTags::setRing, localizedString("mobile.notifications_ring"), Sounds.calls, s.calls.sound, can,
                        hear = { hear(Sounds.call(it)) },
                    ) { name -> viewModel.change { it.withCalls(it.calls.copy(sound = name)) } }
                }
                ModeChoice(
                    NotificationsTags.REQUESTS, NotificationsTags::setRequests, localizedString("mobile.notifications_requests"), localizedString("mobile.notifications_requests_help"),
                    localizedString("mobile.notifications_mode_sound"), s.requests, can,
                ) { m -> viewModel.change { it.withRequests(m) } }

                // ── Do not disturb in CIRIS ──
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(localizedString("mobile.notifications_quiet"), style = type.title, color = t.ink)
                    Text(localizedString("mobile.notifications_quiet_help"), style = type.body, color = t.dim)
                    val at = now()
                    val byHand = quietByHand(s, at.toEpochMilliseconds())
                    if (byHand != null || r.quietNow) {
                        val text = when {
                            byHand == null -> localizedString("mobile.notifications_quiet_by_times")
                            byHand.untilMs == null -> localizedString("mobile.notifications_quiet_until_off")
                            else -> localizedString("mobile.notifications_quiet_until", "time", clockOf(byHand.untilMs, at, zone))
                        }
                        Text(text, style = type.body, color = t.ink, modifier = Modifier.testable(NotificationsTags.QUIET_NOW, text))
                    }
                    if (byHand != null) {
                        CirisTextButton(localizedString("mobile.notifications_quiet_end"), tag = NotificationsTags.QUIET_END, enabled = can, onClick = { viewModel.change { it.withQuietNow(null) } })
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CirisTextButton(localizedString("mobile.notifications_quiet_hour"), tag = NotificationsTags.QUIET_HOUR, enabled = can, onClick = {
                                val until = now().toEpochMilliseconds() + 3_600_000L
                                viewModel.change { it.withQuietNow(Quiet(until)) }
                            })
                            CirisTextButton(localizedString("mobile.notifications_quiet_morning"), tag = NotificationsTags.QUIET_MORNING, enabled = can, onClick = {
                                val until = tomorrowMorningMs(now(), zone)
                                viewModel.change { it.withQuietNow(Quiet(until)) }
                            })
                            CirisTextButton(localizedString("mobile.notifications_quiet_on"), tag = NotificationsTags.QUIET_ON, enabled = can, onClick = { viewModel.change { it.withQuietNow(Quiet(null)) } })
                        }
                    }
                    NotificationsSwitchRow(
                        label = localizedString("mobile.notifications_repeat_calls"), on = s.repeatCalls, enabled = can,
                        tag = if (s.repeatCalls) NotificationsTags.REPEAT_OFF else NotificationsTags.REPEAT_ON,
                    ) { viewModel.change { it.withRepeatCalls(!s.repeatCalls) } }
                    Text(localizedString("mobile.notifications_repeat_calls_help"), style = type.body, color = t.dim)
                }

                OwnList(s, nameOf, onOwn.takeIf { can })

                val closed = localizedString("mobile.notifications_closed") + if (iPhone) " " + localizedString("mobile.notifications_closed_iphone") else ""
                // "Also when CIRIS is closed": on a phone a push service reaches, once the phone has answered and the
                // device has said how it stands. The switch is the device's word, so the page never says more than it.
                val standing = push.takeIf { viewModel.wakeable && allows != null }
                val woken = standing != null && standing.state != ai.ciris.mobile.shared.models.notifications.PushState.OFF
                if (standing != null) {
                    NotificationsSwitchRow(
                        label = localizedString("mobile.notifications_push"), on = woken, enabled = can,
                        tag = if (woken) NotificationsTags.PUSH_OFF else NotificationsTags.PUSH_ON,
                    ) { viewModel.change { it.withPush(!woken) } }
                    Text(localizedString("mobile.notifications_push_help"), style = type.body, color = t.dim)
                }
                val line = pushLine(standing?.state)
                if (woken && line != null) {
                    Text(line, style = type.body, color = t.dim, modifier = Modifier.testable(NotificationsTags.PUSH_STATE, line))
                } else {
                    Text(closed, style = type.body, color = t.dim, modifier = Modifier.testable(NotificationsTags.CLOSED, closed))
                }
            }
        }
        }
      }
      // What the last change came to. It stays where it is while the rows move under it, so that it is read wherever
      // on the page the press was; and it has its place whether or not it says anything, so that a save moves nothing
      // under a hand.
      if (read is NotificationsRead.Loaded) {
        Spacer(Modifier.height(8.dp))
        when {
            result == NotificationsWrite.REFUSED -> {
                val text = localizedString("mobile.notifications_not_saved", "why", refusalSentence(refusal?.reasonId, refusal?.detail)).trim()
                Text(text, style = type.body, color = t.danger, modifier = Modifier.testable(NotificationsTags.NOT_SAVED, text))
            }
            result == NotificationsWrite.NOT_KNOWN -> {
                val text = localizedString("mobile.notifications_not_known")
                Text(text, style = type.body, color = t.danger, modifier = Modifier.testable(NotificationsTags.NOT_KNOWN, text))
            }
            saving -> {
                val text = localizedString("mobile.settings_saving")
                Text(text, style = type.body, color = t.dim, modifier = Modifier.testable(NotificationsTags.SAVING, text))
            }
            else -> Text(" ", style = type.body, color = t.dim)
        }
      }
    }
}

/**
 * People and chats with settings of their own, each a way to its page: nothing a person set for somebody is kept where
 * they cannot find it again. Somebody who is no longer in the lists keeps their row, so that it can still be taken away.
 */
@Composable
private fun OwnList(s: NotificationSettings, nameOf: (OwnSubject) -> String?, onOwn: ((OwnSubject) -> Unit)?) {
    val people = s.people.filterValues { !it.isLikeEverythingElse }.keys.map { OwnSubject(OwnSubject.Kind.PERSON, it) }
    val rooms = s.rooms.filterValues { !it.isLikeEverythingElse }.keys.map { OwnSubject(OwnSubject.Kind.ROOM, it) }
    if (people.isEmpty() && rooms.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(localizedString("mobile.notifications_own_list"), style = CirisTheme.type.title, color = CirisTheme.tokens.ink)
        for (subject in people + rooms) {
            val person = subject.kind == OwnSubject.Kind.PERSON
            val name = nameOf(subject) ?: localizedString(if (person) "mobile.notifications_own_unknown_person" else "mobile.notifications_own_unknown_room")
            Box(Modifier.fillMaxWidth().testable(NotificationsTags.own(subject.key), name)) {
                ItemRow(
                    glyph = if (person) GlyphName.PERSON else GlyphName.CHAT, title = name,
                    tag = if (person) NotificationsTags.openPerson(subject.key) else NotificationsTags.openRoom(subject.key),
                    onClick = onOwn?.let { open -> { open(subject) } },
                )
            }
        }
    }
}

/** Under the switch, while this device's own system shows nothing of CIRIS: the switch would otherwise read "on" on a phone that is silent. */
@Composable
private fun SystemLine(allows: SystemNotices?, onAsk: () -> Unit, onSettings: () -> Unit) {
    if (allows == null || allows == SystemNotices.ALLOWED) return
    val refused = allows == SystemNotices.REFUSED
    val text = localizedString(if (refused) "mobile.notifications_system_refused" else "mobile.notifications_system_not_asked")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Text(text, style = CirisTheme.type.body, color = CirisTheme.tokens.ink, modifier = Modifier.testable(NotificationsTags.SYSTEM, text))
        if (refused) {
            CirisTextButton(localizedString("mobile.notifications_system_settings"), tag = NotificationsTags.SYSTEM_SETTINGS, onClick = onSettings)
        } else {
            CirisTextButton(localizedString("mobile.notifications_system_ask"), tag = NotificationsTags.SYSTEM_ASK, onClick = onAsk)
        }
    }
}

/** What the page says for the device's word about waking it; null where it says nothing. */
@Composable
private fun pushLine(state: ai.ciris.mobile.shared.models.notifications.PushState?): String? = when (state) {
    ai.ciris.mobile.shared.models.notifications.PushState.REGISTERED -> localizedString("mobile.notifications_push_registered")
    ai.ciris.mobile.shared.models.notifications.PushState.WAITING -> localizedString("mobile.notifications_push_waiting")
    ai.ciris.mobile.shared.models.notifications.PushState.NO_TOKEN -> localizedString("mobile.notifications_push_no_token")
    ai.ciris.mobile.shared.models.notifications.PushState.NOT_ANNOUNCED -> localizedString("mobile.notifications_push_not_announced")
    ai.ciris.mobile.shared.models.notifications.PushState.OFF, null -> null
}

@Composable
internal fun NotificationsSwitchRow(label: String, on: Boolean, enabled: Boolean, tag: String, press: () -> Unit) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = type.body, color = t.ink, modifier = Modifier.weight(1f))
        Switch(checked = on, enabled = enabled, onCheckedChange = { press() }, modifier = Modifier.testableClickable(tag, label, enabled = enabled) { press() })
    }
}

/** With its sound (a call: "Ring"), silent, or off: what the device holds, and a press on another answer saves it. */
@Composable
private fun ModeChoice(heldTag: String, actTag: (String) -> String, question: String, help: String?, soundLabel: String, mode: NotifyMode, enabled: Boolean, onMode: (NotifyMode) -> Unit) {
    HeldChoice(
        heldTag = heldTag, actTag = actTag, question = question, help = help, held = mode.wire, enabled = enabled,
        options = listOf(
            ChoiceOption(NotifyMode.SOUND.wire, soundLabel),
            ChoiceOption(NotifyMode.SILENT.wire, localizedString("mobile.notifications_mode_silent"), localizedString("mobile.notifications_mode_silent_cost")),
            ChoiceOption(NotifyMode.OFF.wire, localizedString("mobile.notifications_mode_off"), localizedString("mobile.notifications_mode_off_cost")),
        ),
        onPick = { key -> NotifyMode.of(key)?.let(onMode) },
    )
}

/**
 * Which of the sounds every app carries. A press on another plays it once and saves it; a press on the one that is held
 * plays it again. A name this app does not know is shown as the first of the list, which is what plays.
 */
@Composable
private fun SoundChoice(heldTag: String, actTag: (String) -> String, question: String, sounds: List<Sound>, chosen: String?, enabled: Boolean, hear: (String) -> Unit, onSound: (String) -> Unit) {
    val held = sounds.firstOrNull { it.name == chosen }?.name ?: Sounds.DEFAULT
    HeldChoice(
        heldTag = heldTag, actTag = actTag, question = question, held = held, enabled = enabled,
        options = sounds.map { ChoiceOption(it.name, localizedString("mobile.notifications_sound_${it.name}")) },
        onPick = { key -> hear(key); onSound(key) },
        onHeld = { hear(held) },
    )
}
