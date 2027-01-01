package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.calls.RingSound
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import ai.ciris.mobile.shared.models.notifications.NotifyMode
import ai.ciris.mobile.shared.models.notifications.Own
import ai.ciris.mobile.shared.models.notifications.Quiet
import ai.ciris.mobile.shared.models.notifications.Told
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.sounds.Sound
import ai.ciris.mobile.shared.sounds.Sounds
import ai.ciris.mobile.shared.ui.components.refusalSentence
import ai.ciris.mobile.shared.ui.primitives.ChoiceOption
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.HeldChoice
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.Text
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.NotificationSettingsViewModel
import ai.ciris.mobile.shared.viewmodels.NotificationsRead
import ai.ciris.mobile.shared.viewmodels.NotificationsWrite
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone

/**
 * Whose settings: one person's, which hold in a chat of two and for their calls, or one chat's of more than two, which
 * hold whoever writes there (CSD-155; the device's rule, CIRISServer `FSD/NOTIFICATIONS.md` section 3). [id] is the
 * person's id as the device names them, or the chat's id in the list.
 */
data class OwnSubject(val kind: Kind, val id: String) {
    enum class Kind { PERSON, ROOM }

    /** The part of the id a tag can carry. */
    val key: String get() = id.substringAfterLast(':')

    fun of(settings: NotificationSettings): Own = (if (kind == Kind.PERSON) settings.people[id] else settings.rooms[id]) ?: Own()

    fun put(settings: NotificationSettings, own: Own): NotificationSettings =
        if (kind == Kind.PERSON) settings.withPerson(id, own) else settings.withRoom(id, own)
}

/** Tags of the page for one person or one chat. Its state and its last line are the general page's: one read, one write. */
object NotificationsOwnTags {
    const val SCREEN = "screen_notifications_own"
    const val STATE = "state_notifications_own_settings"
    const val LOADING = "state_notifications_own_settings__loading"
    const val ERROR = "state_notifications_own_settings__error"
    const val REFUSED = "state_notifications_own_settings__refused"
    const val NOT_HERE = "state_notifications_own_settings__not_on_this_node"
    const val ROWS = "state_notifications_own_settings__populated"
    const val RETRY = "btn_notifications_own_retry"
    const val TITLE = "txt_notifications_own_title"
    const val OFF_HERE = "txt_notifications_own_off_here"

    /** The answer that holds for each, "Like everything else" among them. */
    const val MESSAGES = "txt_notifications_own_messages"
    const val MESSAGE_SOUND = "txt_notifications_own_message_sound"
    const val CALLS = "txt_notifications_own_calls"
    const val RING = "txt_notifications_own_ring"
    fun setMessages(mode: String) = "btn_notifications_own_set_messages.$mode"
    fun setMessageSound(sound: String) = "btn_notifications_own_set_message_sound.$sound"
    fun setCalls(mode: String) = "btn_notifications_own_set_calls.$mode"
    fun setRing(sound: String) = "btn_notifications_own_set_ring.$sound"

    const val MUTED = "txt_notifications_own_muted"
    const val UNMUTE = "btn_notifications_own_unmute"
    const val MUTE_HOUR = "btn_notifications_own_mute_hour"
    const val MUTE_MORNING = "btn_notifications_own_mute_morning"
    const val MUTE_ON = "btn_notifications_own_mute_on"
    const val ALWAYS_ON = "btn_notifications_own_always_turn_on"
    const val ALWAYS_OFF = "btn_notifications_own_always_turn_off"

    const val SAVING = "txt_notifications_own_saving"
    const val NOT_SAVED = "txt_notifications_own_not_saved"
    const val NOT_KNOWN = "txt_notifications_own_not_known"

    /** The key of "Like everything else": no mode and no sound of its own. */
    const val LIKE = "like"
}

/** A mute that has not run out. One that has is not drawn as on: the device no longer acts on it either. */
internal fun mutedNow(own: Own, nowMs: Long): Quiet? = own.mute?.takeIf { it.untilMs == null || it.untilMs > nowMs }

/**
 * The notifications of one person or one chat (CSD-155): the general page's rows with one more answer each, "Like
 * everything else", which is how a setting is taken away again; mute; and for a person, whether they get through do
 * not disturb in CIRIS. It reads and writes the same document as the general page, through the same view model.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationsOwnScreen(
    viewModel: NotificationSettingsViewModel,
    subject: OwnSubject,
    /** What the person calls them, or the chat: a label, never an identity. */
    name: String,
    modifier: Modifier = Modifier,
    preview: RingSound? = null,
    now: () -> Instant = { Clock.System.now() },
    zone: TimeZone = TimeZone.currentSystemDefault(),
) {
    LaunchedEffect(viewModel) { viewModel.open() }
    val read by viewModel.read.collectAsState()
    val saving by viewModel.saving.collectAsState()
    val result by viewModel.result.collectAsState()
    val refusal by viewModel.refusal.collectAsState()
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val scope = rememberCoroutineScope()
    val hearing = remember { arrayOfNulls<Job>(1) }
    DisposableEffect(preview) { onDispose { hearing[0]?.cancel(); runCatching { preview?.stop() } } }
    fun hear(sound: Sound?) {
        if (preview == null || sound == null) return
        hearing[0]?.cancel()
        hearing[0] = scope.launch {
            runCatching { preview.stop(); preview.start(sound) }
            try { delay(minOf(sound.lengthMs.toLong(), 3_000L)) } finally { runCatching { preview.stop() } }
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(16.dp).testable(NotificationsOwnTags.SCREEN)) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().testableVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(36.dp))
            val title = localizedString("mobile.notifications_own_title", "name", name)
            Text(title, style = type.title, color = t.ink, modifier = Modifier.testable(NotificationsOwnTags.TITLE, title))
            val state = when (val r = read) {
                NotificationsRead.NotAsked -> "idle"
                NotificationsRead.Loading -> "loading"
                NotificationsRead.NotOnThisDevice -> "not_on_this_node"
                is NotificationsRead.Failed -> if (r.refusal != null) "refused" else "error"
                is NotificationsRead.Loaded -> "populated"
            }
            Column(modifier = Modifier.fillMaxWidth().testable(NotificationsOwnTags.STATE, state)) {
                when (val r = read) {
                    NotificationsRead.NotAsked, NotificationsRead.Loading -> StateBlock(ListState.Loading, tag = NotificationsOwnTags.LOADING)
                    NotificationsRead.NotOnThisDevice -> StateBlock(ListState.Empty(localizedString("mobile.chat_op_no_route")), tag = NotificationsOwnTags.NOT_HERE)
                    is NotificationsRead.Failed -> if (r.refusal != null) {
                        StateBlock(ListState.Error(refusalSentence(r.refusal.reasonId, r.refusal.detail)), tag = NotificationsOwnTags.REFUSED)
                    } else {
                        StateBlock(ListState.Error(localizedString("mobile.notifications_read_failed")), tag = NotificationsOwnTags.ERROR) {
                            CirisTextButton(localizedString("mobile.common_retry"), tag = NotificationsOwnTags.RETRY, onClick = viewModel::retry)
                        }
                    }
                    is NotificationsRead.Loaded -> OwnRows(
                        settings = r.settings, subject = subject, can = !saving, now = now, zone = zone,
                        hear = ::hear, change = { edit -> viewModel.change { s -> subject.put(s, edit(subject.of(s))) } },
                    )
                }
            }
        }
        // As on the general page: what the last change came to, in its place at the foot whether or not it says anything.
        if (read is NotificationsRead.Loaded) {
            Spacer(Modifier.height(8.dp))
            when {
                result == NotificationsWrite.REFUSED -> {
                    val text = localizedString("mobile.notifications_not_saved", "why", refusalSentence(refusal?.reasonId, refusal?.detail)).trim()
                    Text(text, style = type.body, color = t.danger, modifier = Modifier.testable(NotificationsOwnTags.NOT_SAVED, text))
                }
                result == NotificationsWrite.NOT_KNOWN -> {
                    val text = localizedString("mobile.notifications_not_known")
                    Text(text, style = type.body, color = t.danger, modifier = Modifier.testable(NotificationsOwnTags.NOT_KNOWN, text))
                }
                saving -> {
                    val text = localizedString("mobile.settings_saving")
                    Text(text, style = type.body, color = t.dim, modifier = Modifier.testable(NotificationsOwnTags.SAVING, text))
                }
                else -> Text(" ", style = type.body, color = t.dim)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OwnRows(
    settings: NotificationSettings, subject: OwnSubject, can: Boolean, now: () -> Instant, zone: TimeZone,
    hear: (Sound?) -> Unit, change: ((Own) -> Own) -> Unit,
) {
    val t = CirisTheme.tokens
    val type = CirisTheme.type
    val own = subject.of(settings)
    Column(modifier = Modifier.fillMaxWidth().testable(NotificationsOwnTags.ROWS), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (!settings.on) {
            // What is set here is kept and holds again when notifications are turned on: the page says why nothing comes of it now.
            val text = localizedString("mobile.notifications_nothing_shown")
            Text(text, style = type.body, color = t.ink, modifier = Modifier.testable(NotificationsOwnTags.OFF_HERE, text))
        }
        val like = localizedString("mobile.notifications_like_general")
        // ── Messages ──
        OwnMode(
            NotificationsOwnTags.MESSAGES, NotificationsOwnTags::setMessages, localizedString("mobile.notifications_messages"),
            like, localizedString("mobile.notifications_mode_sound"), own.messages.mode, can,
        ) { m -> change { it.copy(messages = it.messages.copy(mode = m, sound = it.messages.sound.takeIf { m == null || m == NotifyMode.SOUND })) } }
        if ((own.messages.mode ?: settings.messages.mode ?: NotifyMode.SOUND) == NotifyMode.SOUND) {
            OwnSound(
                NotificationsOwnTags.MESSAGE_SOUND, NotificationsOwnTags::setMessageSound, localizedString("mobile.notifications_message_sound"),
                like, Sounds.messages, own.messages.sound, can, hear = { hear(Sounds.message(it ?: settings.messages.sound ?: Sounds.DEFAULT)) },
            ) { name -> change { it.copy(messages = it.messages.copy(sound = name)) } }
        }
        // ── Calls ──
        OwnMode(
            NotificationsOwnTags.CALLS, NotificationsOwnTags::setCalls, localizedString("mobile.notifications_calls"),
            like, localizedString("mobile.notifications_mode_ring"), own.calls.mode, can,
        ) { m -> change { it.copy(calls = it.calls.copy(mode = m, sound = it.calls.sound.takeIf { m == null || m == NotifyMode.SOUND })) } }
        if ((own.calls.mode ?: settings.calls.mode ?: NotifyMode.SOUND) == NotifyMode.SOUND) {
            OwnSound(
                NotificationsOwnTags.RING, NotificationsOwnTags::setRing, localizedString("mobile.notifications_ring"),
                like, Sounds.calls, own.calls.sound, can, hear = { hear(Sounds.call(it ?: settings.calls.sound ?: Sounds.DEFAULT)) },
            ) { name -> change { it.copy(calls = it.calls.copy(sound = name)) } }
        }
        // ── Mute ──
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Text(localizedString("mobile.notifications_mute"), style = type.title, color = t.ink)
            Text(localizedString("mobile.notifications_mute_help"), style = type.body, color = t.dim)
            val at = now()
            val muted = mutedNow(own, at.toEpochMilliseconds())
            if (muted != null) {
                val text = if (muted.untilMs == null) localizedString("mobile.notifications_muted_until_off")
                else localizedString("mobile.notifications_muted_until", "time", clockOf(muted.untilMs, at, zone))
                Text(text, style = type.body, color = t.ink, modifier = Modifier.testable(NotificationsOwnTags.MUTED, text))
                CirisTextButton(localizedString("mobile.notifications_unmute"), tag = NotificationsOwnTags.UNMUTE, enabled = can, onClick = { change { it.copy(mute = null) } })
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CirisTextButton(localizedString("mobile.notifications_quiet_hour"), tag = NotificationsOwnTags.MUTE_HOUR, enabled = can, onClick = {
                        val until = now().toEpochMilliseconds() + 3_600_000L
                        change { it.copy(mute = Quiet(until)) }
                    })
                    CirisTextButton(localizedString("mobile.notifications_quiet_morning"), tag = NotificationsOwnTags.MUTE_MORNING, enabled = can, onClick = {
                        val until = tomorrowMorningMs(now(), zone)
                        change { it.copy(mute = Quiet(until)) }
                    })
                    CirisTextButton(localizedString("mobile.notifications_quiet_on"), tag = NotificationsOwnTags.MUTE_ON, enabled = can, onClick = { change { it.copy(mute = Quiet(null)) } })
                }
            }
        }
        // ── A person only: through do not disturb in CIRIS ──
        if (subject.kind == OwnSubject.Kind.PERSON) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                NotificationsSwitchRow(
                    label = localizedString("mobile.notifications_always"), on = own.always, enabled = can,
                    tag = if (own.always) NotificationsOwnTags.ALWAYS_OFF else NotificationsOwnTags.ALWAYS_ON,
                ) { change { it.copy(always = !own.always) } }
                Text(localizedString("mobile.notifications_always_help"), style = type.body, color = t.dim)
            }
        }
    }
}

/** With a sound, silent, off, and before them "Like everything else": no mode of its own. */
@Composable
private fun OwnMode(heldTag: String, actTag: (String) -> String, question: String, like: String, soundLabel: String, mode: NotifyMode?, enabled: Boolean, onMode: (NotifyMode?) -> Unit) {
    HeldChoice(
        heldTag = heldTag, actTag = actTag, question = question, held = mode?.wire ?: NotificationsOwnTags.LIKE, enabled = enabled,
        options = listOf(
            ChoiceOption(NotificationsOwnTags.LIKE, like),
            ChoiceOption(NotifyMode.SOUND.wire, soundLabel),
            ChoiceOption(NotifyMode.SILENT.wire, localizedString("mobile.notifications_mode_silent"), localizedString("mobile.notifications_mode_silent_cost")),
            ChoiceOption(NotifyMode.OFF.wire, localizedString("mobile.notifications_mode_off"), localizedString("mobile.notifications_mode_off_cost")),
        ),
        onPick = { key -> onMode(NotifyMode.of(key)) },
    )
}

/** The sounds every app carries, and before them "Like everything else". A name this app does not know reads as the first sound, which is what plays. */
@Composable
private fun OwnSound(
    heldTag: String, actTag: (String) -> String, question: String, like: String, sounds: List<Sound>, chosen: String?, enabled: Boolean,
    hear: (String?) -> Unit, onSound: (String?) -> Unit,
) {
    val held = if (chosen == null) NotificationsOwnTags.LIKE else sounds.firstOrNull { it.name == chosen }?.name ?: Sounds.DEFAULT
    HeldChoice(
        heldTag = heldTag, actTag = actTag, question = question, held = held, enabled = enabled,
        options = listOf(ChoiceOption(NotificationsOwnTags.LIKE, like)) + sounds.map { ChoiceOption(it.name, localizedString("mobile.notifications_sound_${it.name}")) },
        onPick = { key -> val name = key.takeIf { it != NotificationsOwnTags.LIKE }; hear(name); onSound(name) },
        onHeld = { hear(held.takeIf { it != NotificationsOwnTags.LIKE }) },
    )
}
