package ai.ciris.mobile.shared.models.notifications

import ai.ciris.mobile.shared.calls.Tell
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * What came in, as the device says it on `GET /v1/self/notifications/events` (CSD-155; CIRISServer
 * `FSD/NOTIFICATIONS.md` section 3). It says that there is something and where, never what. Each carries what the
 * device says it does here ([Tell]); one without a `tell` is one the device shows nothing for.
 *
 * Rings are not here: they stay on `GET /v1/calls/events`.
 */
sealed interface IncomingEvent {
    val tell: Tell?

    /** A message or a file in a chat. [room] is the chat's id in the list; [person] is null where the device does not know yet whose key it is. */
    data class Message(val room: String, val person: String?, val atMs: Long?, override val tell: Tell?) : IncomingEvent

    /** Somebody asks to be a contact. [waiting]: how many wait. At most one every 5 seconds, about the newest. */
    data class Request(val person: String?, val waiting: Int, override val tell: Tell?) : IncomingEvent

    /** Somebody invites into a room. [person] is null until it is proven the invitation is theirs. */
    data class Invitation(val room: String?, val person: String?, val waiting: Int, override val tell: Tell?) : IncomingEvent

    /** More came than this reader took: the lists hold everything. */
    data object Resync : IncomingEvent { override val tell: Tell? = null }

    companion object {
        /** An event this app does not know, or one missing what it must carry, is skipped: null. */
        fun parse(eventName: String?, o: JsonObject): IncomingEvent? {
            fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
            fun num(k: String) = (o[k] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
            val tell = Tell.parse(o["tell"] as? JsonObject)
            return when (eventName ?: str("type")) {
                "message" -> Message(str("room") ?: return null, str("person"), num("at_ms"), tell)
                "request" -> Request(str("person"), (num("waiting") ?: 1L).toInt(), tell)
                "invitation" -> Invitation(str("room"), str("person"), (num("waiting") ?: 1L).toInt(), tell)
                "resync" -> Resync
                else -> null
            }
        }
    }
}
