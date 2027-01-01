package ai.ciris.mobile.shared.calls

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * What the device says a ring, a new message or a request does here (CSD-155; CIRISServer `FSD/NOTIFICATIONS.md`
 * section 3): the device keeps the person's settings and decides, and the app does what it is told, so that no two
 * apps come to differ. Where a device sends none, the app does what it did before there was one.
 *
 * [show]: shown outside the app at all. [sound]: the name of the sound, null for none (`none` is vibration only).
 * [vibrate]: where the device can. [throughDnd]: it passed do not disturb (somebody who always gets through, or a
 * second call within three minutes).
 *
 * The app's own part comes after this and only ever takes away: the app is in front, that chat is open, this device
 * is in a call.
 */
data class Tell(val show: Boolean, val sound: String? = null, val vibrate: Boolean = false, val throughDnd: Boolean = false) {
    companion object {
        /** Null for no `tell`, and for one this app cannot read: then the app does as it did before. */
        fun parse(o: JsonObject?): Tell? {
            fun bool(k: String) = (o?.get(k) as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
            val show = bool("show") ?: return null
            return Tell(
                show = show,
                sound = (o?.get("sound") as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() },
                vibrate = bool("vibrate") ?: false,
                throughDnd = bool("through_dnd") ?: false,
            )
        }
    }
}
