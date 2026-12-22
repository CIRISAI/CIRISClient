package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.platform.SecureStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * WHAT A RESET OR WIPE DID, READ FROM THE NODE AFTER THE RESTART (CSD-039).
 *
 * A node can answer a reset with success and leave the data on the device: on Windows a file in use kept the whole
 * data folder, it was not a first run after the restart, and the old sign-in still worked. So the app does not take
 * the answer's word. When the act is answered it records that a check is due (with the session from before, held in
 * secure storage only until the check), and once the node answers again after the restart it asks two things:
 * is this a first run, and is the old session refused. Only both say it is done. Decided by what the node answers,
 * never by a version.
 */
enum class ResetCheckOutcome {
    /** A first run, and the session from before is refused. */
    DONE,

    /** The node answers as set up: the data on this device was not removed. */
    STILL_SET_UP,

    /** The session from before still works: the data on this device was not removed. */
    OLD_SESSION_WORKS,

    /** The node answered, but whether the old session is refused could not be read: not said to be done. */
    NOT_KNOWN,
}

data class ResetCheckResult(val kind: UnknownActKind, val outcome: ResetCheckOutcome) {
    /** Said in the danger colour, with what to do. */
    val notDone: Boolean get() = outcome == ResetCheckOutcome.STILL_SET_UP || outcome == ResetCheckOutcome.OLD_SESSION_WORKS
}

/**
 * What the start says when the node does not answer and a reset or wipe is due to be checked (CSD-039): CIRIS on this
 * device did not come back. A node that could not finish clearing refuses to start and says why on its console: the
 * last lines the app kept of it ([tail], where the app started the process) are shown as they are, never parsed;
 * without them, what to do. Keys and raw lines.
 */
data class NotBack(val headline: String, val hint: String?, val tail: List<String>)

fun notBack(kind: UnknownActKind, tail: List<String>, desktop: Boolean): NotBack = NotBack(
    headline = if (kind == UnknownActKind.WIPE_KEY) "mobile.data_check_not_back_wipe" else "mobile.data_check_not_back_reset",
    hint = if (tail.isNotEmpty()) null else if (desktop) "mobile.data_check_not_back_desktop" else "mobile.data_check_not_back_phone",
    tail = tail,
)

@Serializable
private data class PendingCheck(val kind: String, val session: String? = null)

/** Where the due check is kept across a restart. [SecureStorage] by default: it holds the session from before. */
interface ResetCheckStore {
    suspend fun load(): String?
    suspend fun save(value: String?)
}

class SecureResetCheckStore(private val storage: SecureStorage) : ResetCheckStore {
    override suspend fun load(): String? = storage.getApiKey(KEY).getOrNull()?.takeIf { it.isNotBlank() }
    override suspend fun save(value: String?) {
        storage.saveApiKey(KEY, value ?: "")
    }

    private companion object {
        const val KEY = "ciris_reset_check_due"
    }
}

class ResetCheck(
    private val store: ResetCheckStore,
    /** Does the node accept [session]? true accepted, false refused, null no answer. `GET /v1/auth/me` by default. */
    private val sessionAccepted: suspend (session: String) -> Boolean?,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The act was answered: check it after the restart. [session] is the session from before the act, or null. */
    suspend fun arm(kind: UnknownActKind, session: String?) {
        store.save(json.encodeToString(PendingCheck.serializer(), PendingCheck(kind.name, session)))
    }

    suspend fun disarm() = store.save(null)

    /** The act whose check is due, or null: the start that finds the node not answering says it did not come back. */
    suspend fun dueKind(): UnknownActKind? {
        val raw = store.load() ?: return null
        val k = runCatching { json.decodeFromString(PendingCheck.serializer(), raw).kind }.getOrNull()
        return UnknownActKind.entries.firstOrNull { it.name == k }
    }

    /**
     * The node has said whether this is a first run ([isFirstRun]; null when it could not be read). Null when no
     * check is due, or when the node could not be read (the check stays due: nothing can have been set up since).
     */
    suspend fun check(isFirstRun: Boolean?): ResetCheckResult? {
        val raw = store.load() ?: return null
        val due = runCatching { json.decodeFromString(PendingCheck.serializer(), raw) }.getOrNull()
        val kind = due?.kind?.let { k -> UnknownActKind.entries.firstOrNull { it.name == k } }
        if (due == null || kind == null) {
            store.save(null)
            return null
        }
        if (isFirstRun == null) return null
        val outcome = when {
            !isFirstRun -> ResetCheckOutcome.STILL_SET_UP
            due.session.isNullOrBlank() -> ResetCheckOutcome.DONE
            else -> when (sessionAccepted(due.session)) {
                true -> ResetCheckOutcome.OLD_SESSION_WORKS
                false -> ResetCheckOutcome.DONE
                null -> ResetCheckOutcome.NOT_KNOWN
            }
        }
        // Asked once: a later start may find a new owner set up, which is not this act's answer.
        store.save(null)
        return ResetCheckResult(kind, outcome)
    }
}
