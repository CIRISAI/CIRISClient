package ai.ciris.mobile.shared.notifications

import ai.ciris.mobile.shared.models.notifications.NotificationSettings
import ai.ciris.mobile.shared.models.notifications.NotifyMode
import ai.ciris.mobile.shared.platform.createSecureStorage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * **The sound of a wake where the app shows the notice itself** (CSD-155, step 2; Android). The settings lie with the
 * device's node, which does not run in a closed app, so the app keeps the part a wake needs: whether, which sound, and
 * the quiet times. No person and no chat is in it, only whether any of them is set to be silent.
 *
 * A wake does not say who it is from, nor whether it is a message or a call. So it sounds only where that would be
 * right whatever it is; anything else is shown without a sound.
 */
object WakeSound {
    private const val KEY = "notifications_for_a_wake"
    private const val SOME_SILENT = "some_silent"

    /** What of [settings] is kept for a wake. */
    fun kept(settings: NotificationSettings): JsonObject {
        val own = settings.people.values + settings.rooms.values
        val silent = own.any { it.messages.mode == NotifyMode.SILENT || it.calls.mode == NotifyMode.SILENT }
        return JsonObject(settings.doc.filterKeys { it in setOf("on", "messages", "calls", "dnd") } + (SOME_SILENT to JsonPrimitive(silent)))
    }

    /** The name of the sound a wake at [nowMs] plays, or null for none. [kept] is null where nothing was kept yet. */
    fun of(kept: JsonObject?, nowMs: Long, utcOffsetMin: Int): String? {
        if (kept == null || kept[SOME_SILENT] != JsonPrimitive(false)) return null
        val s = NotificationSettings(kept)
        // A kind that is off wakes nobody, so a wake is never one of those.
        val waking = listOf(s.messages, s.calls).filter { it.mode != NotifyMode.OFF }
        if (!s.on || waking.isEmpty() || waking.any { (it.mode ?: NotifyMode.SOUND) != NotifyMode.SOUND }) return null
        if (isQuiet(s, nowMs, utcOffsetMin)) return null
        return s.messages.takeIf { it.mode != NotifyMode.OFF }?.sound ?: "default"
    }

    /** Do not disturb is in force at [nowMs], by hand or by its times. */
    internal fun isQuiet(s: NotificationSettings, nowMs: Long, utcOffsetMin: Int): Boolean {
        s.quietNow?.let { if (it.untilMs == null || nowMs < it.untilMs) return true }
        val minutes = nowMs.floorDiv(60_000L) + utcOffsetMin
        val day = minutes.floorDiv(DAY)
        val now = minutes.mod(DAY)
        // 1970-01-01 was a Thursday.
        fun weekday(d: Long) = (d + 3).mod(7) + 1
        return s.quietSpans.any { span ->
            val from = clock(span.from) ?: return@any false
            val to = (clock(span.to) ?: return@any false).let { if (it <= from) it + DAY else it }
            (weekday(day) in span.days && now >= from && now < to) || (weekday(day - 1) in span.days && now + DAY < to)
        }
    }

    private const val DAY = 24 * 60L

    private fun clock(s: String): Long? {
        val (h, m) = s.split(":").takeIf { it.size == 2 } ?: return null
        return (h.toLongOrNull() ?: return null) * 60 + (m.toLongOrNull() ?: return null)
    }

    /** Kept at every reading and every change of the settings. */
    suspend fun keep(settings: NotificationSettings) {
        createSecureStorage().save(KEY, kept(settings).toString())
    }

    suspend fun now(nowMs: Long, utcOffsetMin: Int): String? {
        val kept = createSecureStorage().get(KEY).getOrNull()?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
        return of(kept, nowMs, utcOffsetMin)
    }
}
