package ai.ciris.mobile.shared.models

import ai.ciris.mobile.shared.platform.SecureStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What this device remembers of a person's request to be a partner (CSD-054 §7).
 *
 * After an owner's no the AI assistant (3.1.3) says `none`, as if nobody had ever asked. So the device remembers that a
 * request is out, for each AI assistant and person, and says once that it wasn't accepted when it is gone.
 */
object PartnershipRequestOut {
    const val OUT = "out"

    /** Whether to say now that the owner didn't accept, and what to remember from here on. */
    data class Step(val notAccepted: Boolean, val remember: String?)

    /** [status] and [lastRequest] are the AI assistant's answer (null: it doesn't say), [remembered] is what is kept from before. */
    fun step(status: String, lastRequest: JsonElement?, remembered: String?): Step = when {
        status == "pending" -> Step(false, OUT)
        status != "none" -> Step(false, null)
        // It says itself how the request ended, or that there was none. Said once: the same end is remembered as said.
        lastRequest != null -> {
            val declined = ((lastRequest as? JsonObject)?.get("state") as? JsonPrimitive)?.content == "declined"
            val end = lastRequest.toString()
            if (declined) Step(end != remembered, end) else Step(false, null)
        }
        else -> Step(remembered == OUT, null)
    }
}

/** Where it is kept: one value for each AI assistant and person. */
interface PartnershipRequestStore {
    suspend fun read(whose: String): String?
    suspend fun keep(whose: String, value: String?)
}

/** Kept as long as the app runs. */
class PartnershipRequestsInMemory : PartnershipRequestStore {
    private val kept = mutableMapOf<String, String>()
    override suspend fun read(whose: String): String? = kept[whose]
    override suspend fun keep(whose: String, value: String?) {
        if (value == null) kept.remove(whose) else kept[whose] = value
    }
}

/** Kept on the device. */
class PartnershipRequestsOnDevice(private val storage: SecureStorage) : PartnershipRequestStore {
    override suspend fun read(whose: String): String? = all()[whose]

    override suspend fun keep(whose: String, value: String?) {
        val before = all()
        if (before[whose] == value) return
        storage.save(KEY, Json.encodeToString(if (value == null) before - whose else before + (whose to value)))
    }

    private suspend fun all(): Map<String, String> =
        storage.get(KEY).getOrNull()?.let { runCatching { Json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()

    private companion object {
        const val KEY = "partnership_requests_out"
    }
}
