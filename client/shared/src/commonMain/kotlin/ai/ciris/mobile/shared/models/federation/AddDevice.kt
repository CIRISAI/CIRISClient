package ai.ciris.mobile.shared.models.federation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * **Add a device** — the wire shapes of CIRISServer 0.6's add-device plane (`e06b8e71`,
 *    `FSD/SERVER_0_6_REV19_ADD_DEVICE.md`, `src/add_device.rs`). Two halves:
 *
 *  * the NEW device (loopback, first run, no session): `POST /v1/setup/add-device`,
 *    `GET /v1/setup/add-device`, `DELETE /v1/setup/add-device`, `POST /v1/setup/add-device/session`;
 *  * the device the person ALREADY has (owner session): `/v1/self/add-device`
 *    — open the window, list, close, confirm, deny.
 *
 * Refusals on both halves are the auth surface's `{error, reason_id}`
 * ([ai.ciris.mobile.shared.api.NodeRefusal]); the `add_device.*` ids resolve in
 * the bundles.
 */

/**
 * `POST /v1/setup/add-device` body (`JoinBody`, `src/add_device.rs`): `code` is the person's contact code
 * the other device shows; `device_class` is one of `phone`, `laptop`, `server`, `embedded`, `service` and
 * is ALWAYS sent (a node not told states `server`); `via` is left out (the default is `mesh`).
 */
@Serializable
data class AddDeviceStartRequestSix(
    val code: String,
    val label: String? = null,
    @SerialName("device_class") val deviceClass: String,
)

/** `POST /v1/setup/add-device/session` body: the `session_pickup` the start answered with. A credential: never logged. */
@Serializable
data class AddDeviceSessionRequest(val pickup: String)

/**
 * Where this device's request stands — `GET /v1/setup/add-device`, and the 202 of the start
 * (CIRISServer `e06b8e71` `Progress`, `src/add_device.rs:228-290`). Members that do not apply are absent.
 *
 * [state] is `idle | dialling | waiting_for_owner | seating | seated | denied | expired | failed | cancelled`.
 * `idle` is the node's starting value, and what a restart leaves of a request in flight.
 */
@Serializable
data class AddDeviceProgress(
    val state: String,
    /** The pairing digits edge shows, once there are any. */
    val digits: String? = null,
    /** The pairing words, once there are any. Nothing assumes how many. */
    val words: List<String>? = null,
    /** The identity this device is joining, named from the first answer. Shown, never asked for. */
    val person: String? = null,
    @SerialName("owner_node") val ownerNode: String? = null,
    @SerialName("device_key_id") val deviceKeyId: String? = null,
    val via: String? = null,
    val link: Long? = null,
    @SerialName("seated_at_owner") val seatedAtOwner: Boolean? = null,
    /** Whether this device's NODE is now the person's: `bound`, `already_owned`, `owned_by_another`, `refused`. */
    @SerialName("node_owner") val nodeOwner: String? = null,
    @SerialName("node_owner_reason_id") val nodeOwnerReasonId: String? = null,
    @SerialName("node_owner_detail") val nodeOwnerDetail: String? = null,
    /** `waiting` (collect it), `collected` or `unavailable`; absent until the node is the person's. */
    val session: String? = null,
    /** Only in the 202 of the start. A credential: held in memory by the view model, never logged or saved. */
    @SerialName("session_pickup") val sessionPickup: String? = null,
    @SerialName("reason_id") val reasonId: String? = null,
    /** The node's English for an end: said where the bundle has no line for [reasonId]. */
    val error: String? = null,
    /** The diagnostic beside it (`Dial(Unreachable)`), sent with every end: never drawn while there is an [error]. */
    val detail: String? = null,
) {
    /** Never prints the pickup. */
    override fun toString(): String = "AddDeviceProgress(state=$state, session=$session, nodeOwner=$nodeOwner, reasonId=$reasonId)"
}

/** `POST /v1/self/add-device` body: the window, in seconds (the node's default is 600, its cap 1800). */
@Serializable
data class OpenAddDeviceBody(val seconds: Long? = null)

/**
 * `POST /v1/self/add-device` answer (`open`, CIRISServer `e06b8e71` `src/add_device.rs:1350`). [code] is
 * the person's contact code naming the approving node, [qrPayload] the same code ungrouped for a QR. Both
 * are held in memory only and never logged.
 */
@Serializable
data class OpenAddDeviceResponse(
    val open: Boolean = false,
    @SerialName("window_secs") val windowSecs: Long = 0,
    val code: String = "",
    @SerialName("qr_payload") val qrPayload: String = "",
    val person: String? = null,
    @SerialName("node_key_id") val nodeKeyId: String? = null,
    val destination: String? = null,
)

/**
 * One code on screen (`GET /v1/self/add-device`, rows at `:541-565`). [state] is `held`, `confirmed`,
 * `awaiting_voice`, `seated`, `denied`, `expired`, `gone` or `failed`; [reasonId] is a failed row's own id
 * (the bundle's sentence, never [detail]). The row carries no label and no device type.
 */
@Serializable
data class AddDeviceRow(
    val link: Long,
    val digits: String = "",
    val words: List<String> = emptyList(),
    @SerialName("shown_secs_ago") val shownSecsAgo: Long = 0,
    val state: String = "held",
    @SerialName("device_key_id") val deviceKeyId: String? = null,
    @SerialName("reason_id") val reasonId: String? = null,
    val detail: String? = null,
)

/** `GET /v1/self/add-device`: [windowSecsLeft] is a number exactly when [open] is true. */
@Serializable
data class AddDeviceList(
    val open: Boolean = false,
    @SerialName("window_secs_left") val windowSecsLeft: Long? = null,
    val requests: List<AddDeviceRow> = emptyList(),
)

/** `DELETE /v1/self/add-device` answer. */
@Serializable
data class CloseAddDeviceResponse(val open: Boolean = false)

/** `POST /v1/self/add-device/{link}/confirm` answer: released, not yet added; the row reads `seated` when it is. */
@Serializable
data class ConfirmAddDeviceResponse(val confirmed: Boolean = false, val link: Long = 0, val digits: String = "")

/** `POST /v1/self/add-device/{link}/deny` answer. */
@Serializable
data class DenyAddDeviceResponse(val denied: Boolean = false, val link: Long = 0)
