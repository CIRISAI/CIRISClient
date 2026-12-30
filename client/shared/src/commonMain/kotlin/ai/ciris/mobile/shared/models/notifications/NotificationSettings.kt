package ai.ciris.mobile.shared.models.notifications

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** What one kind of thing does: with its sound, shown without one, or not shown outside the app. */
enum class NotifyMode(val wire: String) {
    SOUND("sound"), SILENT("silent"), OFF("off");

    companion object {
        fun of(s: String?): NotifyMode? = entries.firstOrNull { it.wire == s }
    }
}

/**
 * How messages, or calls, are told: each member null where it is left out, which takes the next more general value
 * (a person's from the general ones, the general ones from `sound`, `default` and vibration on).
 */
data class Told(val mode: NotifyMode? = null, val sound: String? = null, val vibrate: Boolean? = null) {
    val isLeftOut: Boolean get() = mode == null && sound == null && vibrate == null
}

/** Muted, or do not disturb by hand: until [untilMs], or until it is turned off where that is null. */
data class Quiet(val untilMs: Long?)

/** One span of do not disturb at set times. [days]: 1 is Monday, 7 Sunday, the day it begins. [to] not later than [from] ends the next day. */
data class QuietSpan(val days: List<Int>, val from: String, val to: String)

/** What one person, or one chat, has of its own. [always]: gets through do not disturb (a person only). */
data class Own(val messages: Told = Told(), val calls: Told = Told(), val mute: Quiet? = null, val always: Boolean = false) {
    val isLikeEverythingElse: Boolean get() = messages.isLeftOut && calls.isLeftOut && mute == null && !always
}

/**
 * **This device's notification settings** (CSD-155; CIRISServer `FSD/NOTIFICATIONS.md` section 2): the document
 * `GET /v1/self/notifications` answers and `PUT` takes whole, with the `revision` that was read.
 *
 * It is kept as the device sent it, and a change replaces only the member it is about. The device refuses a member
 * it does not know and fills in one that is left out, so a typed copy would quietly undo what a newer app on the
 * same device had set. What is read here is read leniently; what is not understood is passed back untouched.
 */
class NotificationSettings(val doc: JsonObject) {
    private fun obj(o: JsonObject?, k: String) = o?.get(k) as? JsonObject
    private fun bool(o: JsonObject?, k: String) = (o?.get(k) as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
    private fun str(o: JsonObject?, k: String) = (o?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun told(o: JsonObject?) = Told(NotifyMode.of(str(o, "mode")), str(o, "sound"), bool(o, "vibrate"))

    /** `mute` and `dnd.now`: not there is off; `until_ms` null is on until it is turned off; a time is on until then. */
    private fun quiet(o: JsonObject?, k: String): Quiet? {
        val q = obj(o, k) ?: return null
        return Quiet((q["until_ms"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull)
    }

    private fun own(o: JsonObject?) = Own(told(obj(o, "messages")), told(obj(o, "calls")), quiet(o, "mute"), bool(o, "always") ?: false)

    val revision: Long get() = (doc["revision"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: 0

    /** Notifications on this device at all. A document without the member counts as on. */
    val on: Boolean get() = bool(doc, "on") ?: true

    val messages: Told get() = told(obj(doc, "messages"))
    val calls: Told get() = told(obj(doc, "calls"))

    /** Contact requests and invitations to a room: silent unless set. */
    val requests: NotifyMode get() = NotifyMode.of(str(obj(doc, "requests"), "mode")) ?: NotifyMode.SILENT

    /** Do not disturb, begun by hand. Whether it is in force now, by hand or by the times, is the answer's `dnd_on`. */
    val quietNow: Quiet? get() = quiet(obj(doc, "dnd"), "now")

    val quietSpans: List<QuietSpan> get() = (obj(doc, "dnd")?.get("schedule") as? JsonArray).orEmpty().mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val days = (o["days"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.intOrNull }
        QuietSpan(days, str(o, "from") ?: return@mapNotNull null, str(o, "to") ?: return@mapNotNull null)
    }

    /** This device's zone as the device last had it from the app, in minutes ahead of UTC. */
    val utcOffsetMin: Int? get() = (obj(doc, "dnd")?.get("utc_offset_min") as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

    /** Somebody who calls again within three minutes gets through do not disturb. */
    val repeatCalls: Boolean get() = bool(obj(doc, "dnd"), "repeat_calls") ?: true

    val people: Map<String, Own> get() = obj(doc, "people").orEmpty().mapValues { own(it.value as? JsonObject) }
    val rooms: Map<String, Own> get() = obj(doc, "rooms").orEmpty().mapValues { own(it.value as? JsonObject) }

    /** A closed device is woken too (step 2 of the design). */
    val push: Boolean get() = bool(obj(doc, "push"), "on") ?: false

    // ── A change: the same document with one member replaced ──

    private fun with(key: String, value: JsonElement?) = NotificationSettings(JsonObject(if (value == null) doc - key else doc + (key to value)))

    private fun JsonObject?.put(key: String, value: JsonElement?): JsonObject = JsonObject(if (value == null) this.orEmpty() - key else this.orEmpty() + (key to value))

    private fun json(t: Told): JsonObject? = if (t.isLeftOut) null else buildJsonObject {
        t.mode?.let { put("mode", JsonPrimitive(it.wire)) }
        t.sound?.let { put("sound", JsonPrimitive(it)) }
        t.vibrate?.let { put("vibrate", JsonPrimitive(it)) }
    }

    private fun json(q: Quiet?): JsonObject? = q?.let { buildJsonObject { put("until_ms", it.untilMs?.let(::JsonPrimitive) ?: JsonNull) } }

    fun withOn(on: Boolean) = with("on", JsonPrimitive(on))
    fun withMessages(t: Told) = with("messages", json(t))
    fun withCalls(t: Told) = with("calls", json(t))
    fun withRequests(mode: NotifyMode) = with("requests", obj(doc, "requests").put("mode", JsonPrimitive(mode.wire)))
    fun withQuietNow(q: Quiet?) = with("dnd", obj(doc, "dnd").put("now", json(q)))
    fun withRepeatCalls(on: Boolean) = with("dnd", obj(doc, "dnd").put("repeat_calls", JsonPrimitive(on)))
    fun withPush(on: Boolean) = with("push", obj(doc, "push").put("on", JsonPrimitive(on)))

    /** The times, with this device's zone as it is now: the device cannot always read a phone's own. */
    fun withQuietSpans(spans: List<QuietSpan>, utcOffsetMin: Int) = with(
        "dnd",
        obj(doc, "dnd")
            .put("schedule", buildJsonArray {
                spans.forEach { s ->
                    add(buildJsonObject {
                        put("days", buildJsonArray { s.days.forEach { add(JsonPrimitive(it)) } })
                        put("from", JsonPrimitive(s.from)); put("to", JsonPrimitive(s.to))
                    })
                }
            })
            .put("utc_offset_min", JsonPrimitive(utcOffsetMin)),
    )

    /** The zone alone, where it has changed since the device was last told and there are times that depend on it. */
    fun withUtcOffset(utcOffsetMin: Int) = with("dnd", obj(doc, "dnd").put("utc_offset_min", JsonPrimitive(utcOffsetMin)))

    private fun withOwn(key: String, id: String, own: Own, person: Boolean): NotificationSettings {
        val had = obj(obj(doc, key), id)
        val entry = if (own.isLikeEverythingElse) null else {
            var e = had.put("messages", json(own.messages)).put("calls", json(own.calls)).put("mute", json(own.mute))
            // `always` is a person's; a chat has none, and the device refuses a member it does not know.
            if (person) e = e.put("always", if (own.always) JsonPrimitive(true) else null)
            e
        }
        val all = obj(doc, key).put(id, entry)
        return with(key, all.takeIf { it.isNotEmpty() })
    }

    /** One person's own settings; like everything else takes the person out of the document again. */
    fun withPerson(person: String, own: Own) = withOwn("people", person, own, person = true)

    /** One chat's own settings. */
    fun withRoom(room: String, own: Own) = withOwn("rooms", room, own.copy(always = false), person = false)

    override fun equals(other: Any?) = other is NotificationSettings && other.doc == doc
    override fun hashCode() = doc.hashCode()
    override fun toString() = "NotificationSettings(revision=$revision)"
}

/** `GET` and `PUT /v1/self/notifications` → `{settings, dnd_on}`. [quietNow]: do not disturb is in force at this moment, by hand or by its times. */
data class NotificationSettingsAnswer(val settings: NotificationSettings, val quietNow: Boolean) {
    companion object {
        /** Null for a body that holds no document. */
        fun parse(o: JsonObject?): NotificationSettingsAnswer? {
            val settings = o?.get("settings") as? JsonObject ?: return null
            return NotificationSettingsAnswer(NotificationSettings(settings), (o["dnd_on"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: false)
        }
    }
}
