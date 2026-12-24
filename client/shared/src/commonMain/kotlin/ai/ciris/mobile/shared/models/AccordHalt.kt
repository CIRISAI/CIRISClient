package ai.ciris.mobile.shared.models

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * The accord's halt as the AI assistant reports it: `accord_halt` on `GET /v1/agent/status` (CSD-010 §2.3.2).
 *
 * [halted] decides. The assistant says true for every [reading] but `not_halted` and `lapsed`: a halt it could not look
 * up counts as one, and the page then says that, not that a halt was invoked.
 */
data class AccordHaltSeen(
    val halted: Boolean,
    val reading: String?,
    val invocationId: String? = null,
    /** When a halt that nobody confirmed ends by itself, as the device reports it. */
    val lapsesAt: String? = null,
) {
    /** The device reports a halt. [halted] without it: the AI assistant couldn't read whether there is one. */
    val inEffect: Boolean get() = halted && reading == IN_EFFECT

    companion object {
        const val IN_EFFECT = "in_effect"

        /** Null where the answer carries no `accord_halt`. One that says neither true nor false is no answer: it throws. */
        fun of(answer: JsonObject): AccordHaltSeen? {
            val halt = ((answer["data"] as? JsonObject) ?: answer)["accord_halt"] as? JsonObject ?: return null
            fun text(key: String) = (halt[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
            val halted = (halt["halted"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
                ?: throw IllegalStateException("accord_halt says neither true nor false")
            return AccordHaltSeen(halted, text("reading"), text("invocation_id"), text("lapses_at"))
        }
    }
}
