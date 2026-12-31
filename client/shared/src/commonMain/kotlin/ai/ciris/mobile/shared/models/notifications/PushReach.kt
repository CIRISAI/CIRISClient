package ai.ciris.mobile.shared.models.notifications

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * How a push service reaches this device while CIRIS is closed (CSD-155, step 2): what the app hands to its own device
 * with `PUT /v1/self/notifications/push`. The device passes it to the gateways; nobody else gets it.
 *
 * [token] is Apple's or Google's device token, or the endpoint address of the open standard. It is a secret of this
 * device: it is written to no log, and [toString] leaves it out on purpose.
 */
class PushAddress(
    /** `apns`, `fcm` or `web`. */
    val platform: String,
    val token: String,
    /** Apple only: a development build's token, which Apple's sandbox takes. */
    val sandbox: Boolean? = null,
    /** The open standard's public key and secret (RFC 8291), which the gateway seals the wake to. */
    val p256dh: String? = null,
    val auth: String? = null,
) {
    fun body(): JsonObject = buildJsonObject {
        put("platform", platform)
        put("token", token)
        sandbox?.let { put("sandbox", it) }
        p256dh?.let { put("p256dh", it) }
        auth?.let { put("auth", it) }
    }

    override fun equals(other: Any?) = other is PushAddress && other.platform == platform && other.token == token &&
        other.sandbox == sandbox && other.p256dh == p256dh && other.auth == auth
    override fun hashCode() = 31 * platform.hashCode() + token.hashCode()
    override fun toString() = "PushAddress($platform)"
}

/** How it stands with waking this device, in the device's own word (`state`). */
enum class PushState(val wire: String) {
    /** Not asked for: notifications or "also when CIRIS is closed" are off. */
    OFF("off"),
    /** The device is not announced, and only an announced device is woken. The address is kept for when it is. */
    NOT_ANNOUNCED("not_announced"),
    /** The app has handed over no address. */
    NO_TOKEN("no_token"),
    /** Handed over; no gateway has taken it yet. */
    WAITING("waiting"),
    /** A gateway has it: a closed phone is woken. */
    REGISTERED("registered");

    companion object {
        fun of(s: String?): PushState? = entries.firstOrNull { it.wire == s }
    }
}

/**
 * `GET`, `PUT` and `DELETE /v1/self/notifications/push` → `{on, state, platform, gateways, devices_told, handles}`.
 * [state] is null for a word this app does not know: the page then says nothing about it, never a guess.
 */
data class PushStanding(val on: Boolean, val state: PushState?, val platform: String?, val devicesTold: Int, val handles: Int) {
    companion object {
        /** Null for a body that says no state at all. */
        fun parse(o: JsonObject?): PushStanding? {
            val state = (o?.get("state") as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
            return PushStanding(
                on = (o["on"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: false,
                state = PushState.of(state),
                platform = (o["platform"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull,
                devicesTold = (o["devices_told"] as? JsonPrimitive)?.takeIf { !it.isString }?.contentOrNull?.toIntOrNull() ?: 0,
                handles = (o["handles"] as? JsonArray)?.size ?: 0,
            )
        }
    }
}
