package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.NotificationsApi
import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import ai.ciris.mobile.shared.models.notifications.NotificationSettingsAnswer
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.ui.screens.isInviteRouteMissing
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** What the page knows of this device's notification settings (CSD-155's states). */
sealed interface NotificationsRead {
    data object NotAsked : NotificationsRead
    data object Loading : NotificationsRead
    /** A device that has no such settings: every one before the feature word `self:notifications`. Never drawn as empty. */
    data object NotOnThisDevice : NotificationsRead
    /** [refusal]: the device's own no, by its reason id. Null: no answer. */
    data class Failed(val refusal: NodeRefusal?) : NotificationsRead
    /** [quietNow]: do not disturb is in force at this moment, by hand or by its times, as the device works it out. */
    data class Loaded(val settings: NotificationSettings, val quietNow: Boolean) : NotificationsRead
}

/** What the last change came to. */
enum class NotificationsWrite { NONE, REFUSED, NOT_KNOWN }

/**
 * **Notifications on this device** (CSD-155): the settings read from the device, and each change saved to it at once
 * as the whole document with the revision that was read.
 *
 * One change at a time: while one is out the page offers no other ([saving]). Saved, the device's answer is drawn.
 * Refused, the page says it was not saved, with the device's words, and draws the present settings: the commonest
 * refusal is that another window of the same person was quicker, and that answer carries them. No answer: it is not
 * known whether it was saved, so the settings are read again and nothing is drawn that the device did not say.
 */
class NotificationSettingsViewModel(
    private val api: NotificationsApi,
    private val nodeUrl: () -> String,
    /** This device's zone now, in minutes ahead of UTC: the device is told with the times of day that depend on it. */
    private val utcOffsetMin: () -> Int,
    /**
     * This device's push service, where it has one: with it the page offers "Also when CIRIS is closed" and says how
     * it stands. Null on a device nothing wakes (a computer): the page then says that a closed CIRIS is told nothing.
     */
    private val registrar: ai.ciris.mobile.shared.notifications.PushRegistrar? = null,
) : ViewModel() {
    private val _read = MutableStateFlow<NotificationsRead>(NotificationsRead.NotAsked)
    val read: StateFlow<NotificationsRead> = _read.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    private val _result = MutableStateFlow(NotificationsWrite.NONE)
    val result: StateFlow<NotificationsWrite> = _result.asStateFlow()

    private val _refusal = MutableStateFlow<NodeRefusal?>(null)
    /** The device's refusal of the last change, drawn by its reason id. */
    val refusal: StateFlow<NodeRefusal?> = _refusal.asStateFlow()

    /** This device can be woken at all: it has a push service. */
    val wakeable: Boolean get() = registrar != null

    private val _push = MutableStateFlow<ai.ciris.mobile.shared.models.notifications.PushStanding?>(null)
    /**
     * How it stands with waking this device, in the device's words; null until it has said, and where it could not.
     * The switch "Also when CIRIS is closed" is drawn from it.
     */
    val push: StateFlow<ai.ciris.mobile.shared.models.notifications.PushStanding?> = _push.asStateFlow()

    /** Advanced when the page opens anew or the app is on another device: an answer to an older ask is dropped. */
    private var asks = 0L

    /** The page opened: what an earlier visit left is not drawn, and the device is asked. */
    fun open() {
        asks += 1
        _read.value = NotificationsRead.NotAsked
        _result.value = NotificationsWrite.NONE
        _refusal.value = null
        _push.value = null
        viewModelScope.launch { reload() }
    }

    /** Ask again, where the page could not read. */
    fun retry() {
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        val ask = ++asks
        if (_read.value !is NotificationsRead.Loaded) _read.value = NotificationsRead.Loading
        val next = try {
            api.read(nodeUrl()).let { NotificationsRead.Loaded(it.settings, it.quietNow) }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            PlatformLogger.w(TAG, "[read] ${errorForLog(e)}")
            when {
                isInviteRouteMissing(e) -> NotificationsRead.NotOnThisDevice
                e is NodeRefusal -> NotificationsRead.Failed(e)
                else -> NotificationsRead.Failed(null)
            }
        }
        if (ask != asks) return
        _read.value = next
        zoneMoved()
        if (next is NotificationsRead.Loaded) settle(ask)
    }

    /**
     * How waking stands is asked, set right by the device's own word (the address handed over, or taken back) and
     * drawn. A device that does not say, or says a word this app does not know, draws nothing of it.
     */
    private suspend fun settle(ask: Long) {
        val r = registrar ?: return
        val now = try { r.settle().takeIf { it.state != null } } catch (e: CancellationException) { throw e } catch (e: Exception) {
            PlatformLogger.w(TAG, "[push] ${errorForLog(e)}")
            null
        }
        if (ask == asks) _push.value = now
    }

    /** The times of day are on this device's clock: where it is in another zone than the device was told, the device is told. */
    private fun zoneMoved() {
        val had = (_read.value as? NotificationsRead.Loaded)?.settings ?: return
        val now = utcOffsetMin()
        if (had.quietSpans.isNotEmpty() && had.utcOffsetMin != now && !_saving.value) save(had.withUtcOffset(now), quietly = true)
    }

    /** One change, saved at once. Nothing happens while another is out, or where the change changes nothing. */
    fun change(edit: (NotificationSettings) -> NotificationSettings) {
        val had = (_read.value as? NotificationsRead.Loaded)?.settings ?: return
        if (_saving.value) return
        val next = edit(had)
        if (next == had) return
        save(next, quietly = false)
    }

    /** The times of day, with this device's zone as it is now. */
    fun changeTimes(spans: List<ai.ciris.mobile.shared.models.notifications.QuietSpan>) = change { it.withQuietSpans(spans, utcOffsetMin()) }

    private fun save(next: NotificationSettings, quietly: Boolean) {
        val ask = ++asks
        _saving.value = true
        if (!quietly) { _result.value = NotificationsWrite.NONE; _refusal.value = null }
        viewModelScope.launch {
            try {
                val answer = api.write(nodeUrl(), next)
                if (ask == asks) _read.value = NotificationsRead.Loaded(answer.settings, answer.quietNow)
                // A saved change puts away what the device last said of waking, and it is asked again: the two
                // switches change it, and nothing stale is drawn.
                if (ask == asks && registrar != null) { _push.value = null; settle(ask) }
            } catch (e: CancellationException) { throw e } catch (e: NodeRefusal) {
                PlatformLogger.w(TAG, "[write] refused status=${e.statusCode} reason_id=${e.reasonId ?: "<none>"}")
                if (!quietly) { _result.value = NotificationsWrite.REFUSED; _refusal.value = e }
                // A 409 carries the present settings: another window was quicker. Any other no is followed by a read.
                val present = present(e)
                if (present != null) { if (ask == asks) _read.value = NotificationsRead.Loaded(present.settings, present.quietNow) } else { _saving.value = false; reload() }
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "[write] no answer: ${errorForLog(e)}")
                if (!quietly) _result.value = NotificationsWrite.NOT_KNOWN
                _saving.value = false
                reload()
            } finally {
                _saving.value = false
            }
        }
    }

    private fun present(e: NodeRefusal): NotificationSettingsAnswer? =
        e.body?.let { raw -> runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() }?.let(NotificationSettingsAnswer::parse)

    /** The line about the last change is put away. */
    fun clearResult() {
        _result.value = NotificationsWrite.NONE
        _refusal.value = null
    }

    private companion object {
        const val TAG = "NotificationSettingsVM"
    }
}
