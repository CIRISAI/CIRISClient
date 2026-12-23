package ai.ciris.mobile.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * `GET` / `PUT /v1/self/network/port-mapping` (CIRISServer `src/self_network.rs`, 0.6.14 and later): the owner's answer
 * to "let my router pass connections through to this device", and what the router did with it (CSD-150).
 */
@Serializable
data class PortMapping(
    /** The stored answer. Null is never asked, which is off. */
    val setting: Boolean? = null,
    /** `now` when the running mesh already follows [setting], else `next_boot`. */
    val applies: String? = null,
    /** The mesh running now, `{enabled, status, …}`, or null when none runs. */
    @SerialName("running") private val runningNow: JsonElement? = null,
    /** 0.7.7 (CIRISServer, pending): put the question to the person now. Absent on an older node: never put it. */
    val ask: Boolean? = null,
    /** 0.7.7: what holds, which the switch is drawn from. Absent on an older node: [setting]. */
    val enabled: Boolean? = null,
    /** 0.7.7: false where this device has no such setting: nothing is drawn. */
    val offered: Boolean? = null,
) {
    val on: Boolean get() = enabled ?: (setting == true)

    /**
     * Whether this device has the setting at all: the node's word, and without one (an older node) everywhere but on an
     * iPhone, whose node cannot use it.
     */
    fun offeredOn(iPhone: Boolean): Boolean = offered ?: !iPhone

    /** The node says to put the question now. */
    val asks: Boolean get() = ask == true && offered != false

    /** The change is stored and the running mesh does not follow it yet. */
    val waitsForNextStart: Boolean get() = applies == "next_boot"

    /** The router's word for the running mesh, or null. */
    val status: String?
        get() = ((runningNow as? JsonObject)?.get("status") as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    companion object {
        /** The statuses under which the router has been asked and has not answered for good. */
        val ASKING = setOf("pending", "renewing")
    }
}
