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

data class ResetCheckResult(
    val kind: UnknownActKind,
    val outcome: ResetCheckOutcome,
    /** What the act's answer said stayed (`data.not_removed_places` ids), said again with the verdict. */
    val places: List<String> = emptyList(),
) {
    /** Said in the danger colour, with what to do. */
    val notDone: Boolean get() = outcome == ResetCheckOutcome.STILL_SET_UP || outcome == ResetCheckOutcome.OLD_SESSION_WORKS
}

/**
 * What the start says when the node does not answer and a reset or wipe is due to be checked (CSD-039): CIRIS on this
 * device did not come back. A node that could not finish clearing refuses to start and says why on its console: the
 * last lines the app kept of it ([tail], where the app started the process) are shown as they are, never parsed;
 * without them, what to do. Keys and raw lines.
 */
data class NotBack(val headline: String, val hint: String?, val tail: List<String>, val detail: String? = null)

/**
 * [remote]: this app did not start the CIRIS it reset (a device someone else runs, in a container). There the process
 * exits after a reset and stays down until its operator starts it, and the new claim PIN is only inside: a CIRIS that
 * does not come back is not a failed reset, so it is said as stopped, with who has to start it. [detail] is the act's
 * answer's message.
 */
fun notBack(kind: UnknownActKind, tail: List<String>, desktop: Boolean, remote: Boolean = false, detail: String? = null): NotBack =
    if (remote) {
        NotBack(headline = "mobile.data_check_stopped_remote", hint = null, tail = emptyList(), detail = detail)
    } else {
        NotBack(
            headline = if (kind == UnknownActKind.WIPE_KEY) "mobile.data_erase_all_not_back" else "mobile.data_start_over_not_back",
            hint = if (tail.isNotEmpty()) null else if (desktop) "mobile.data_check_not_back_desktop" else "mobile.data_check_not_back_phone",
            tail = tail,
            detail = detail,
        )
    }

@Serializable
private data class PendingCheck(
    val kind: String, val session: String? = null, val message: String? = null, val places: List<String> = emptyList(),
    /** The device that issued [session]; absent where nobody knew it, and in a record written before it was kept. */
    val from: String? = null,
)

/**
 * Where the due check is kept across a restart. [SecureStorage] by default: it holds the session from before.
 *
 * Kept with the storage's plain `save` / `get` / `delete`, never with `saveApiKey` / `getApiKey`: those are the
 * person's AI key, and on a desktop they read and rewrite the key's line in the home's `.env`. Through them this
 * record read the AI key as its own value, did not recognise it, and cleared it (found on a live-provider leg of
 * the 0.7.0 pair run, before any release). `ResetCheckStoreDesktopTest` holds both halves.
 */
interface ResetCheckStore {
    suspend fun load(): String?
    suspend fun save(value: String?)
}

class SecureResetCheckStore(private val storage: SecureStorage) : ResetCheckStore {
    override suspend fun load(): String? = storage.get(KEY).getOrNull()?.takeIf { it.isNotBlank() }
    override suspend fun save(value: String?) {
        if (value.isNullOrBlank()) storage.delete(KEY) else storage.save(KEY, value)
    }

    private companion object {
        const val KEY = "ciris_reset_check_due"
    }
}

class ResetCheck(
    private val store: ResetCheckStore,
    /**
     * Does the node say it has an owner? `claimed` from `GET /v1/auth/signin-state` (no session needed; every node
     * since 0.6.11): true, false, or null for no answer or no member. Read for a CIRIS this app did not start.
     */
    private val claimed: suspend () -> Boolean? = { null },
    /** How often `claimed: true` is asked again: a node that cannot read its store answers true (it fails closed). */
    private val claimedAttempts: Int = 3,
    private val claimedRetryMs: Long = 2_000,
    /** The device that issued a session, or null when that isn't known. Kept with the session: after the restart nothing else says it. */
    private val issuedBy: (session: String) -> String? = { null },
    /** The session from before is the one of this device: said before it is asked about, since it is sent to no other. */
    private val knowsAs: (session: String, device: String) -> Unit = { _, _ -> },
    /** Does the node accept [session]? true accepted, false refused, null no answer. `GET /v1/auth/me` by default. */
    private val sessionAccepted: suspend (session: String) -> Boolean?,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The act was answered: check it after the restart. [session] is the session from before the act, or null. */
    suspend fun arm(kind: UnknownActKind, session: String?, message: String? = null, places: List<String> = emptyList()) {
        store.save(json.encodeToString(PendingCheck.serializer(), PendingCheck(kind.name, session, message?.takeIf { it.isNotBlank() }, places, session?.let(issuedBy))))
    }

    suspend fun disarm() = store.save(null)

    /**
     * Run [block] and keep the due check through it. The app's own erase of what it holds for a home
     * (`wipeLocalData`; on a desktop it removes the home's Preferences node, where this record is kept) is run today
     * only by the Login screen's reset, which arms no check, so nothing is carried yet. It is here so that an erase
     * added to a path that does arm a check cannot lose the record.
     */
    suspend fun <T> keepAcross(block: suspend () -> T): T {
        val raw = runCatching { store.load() }.getOrNull()
        try {
            return block()
        } finally {
            if (raw != null) runCatching { store.save(raw) }
        }
    }

    /** The act whose check is due, or null: the start that finds the node not answering says it did not come back. */
    suspend fun dueKind(): UnknownActKind? = due()?.first

    /** The act whose check is due and its answer's message, or null. */
    suspend fun due(): Pair<UnknownActKind, String?>? {
        val raw = store.load() ?: return null
        val p = runCatching { json.decodeFromString(PendingCheck.serializer(), raw) }.getOrNull() ?: return null
        val k = UnknownActKind.entries.firstOrNull { it.name == p.kind } ?: return null
        return k to p.message
    }

    /**
     * The node has said whether this is a first run ([isFirstRun]; null when it could not be read). Null when no
     * check is due, or when the node could not be read (the check stays due: nothing can have been set up since).
     *
     * [remote]: this app did not start the CIRIS it reset (a device someone else runs, in a container). Its settings
     * come from its container, so it never answers as a first run, not even new: there the first-run answer is
     * ignored. The old session still accepted is not done; refused and `claimed: false` is done; refused and
     * `claimed: true` is asked again a few times (a node that cannot read its store says true), then not known:
     * never done and never failed on that alone.
     */
    suspend fun check(isFirstRun: Boolean?, remote: Boolean = false): ResetCheckResult? {
        val raw = store.load() ?: return null
        val due = runCatching { json.decodeFromString(PendingCheck.serializer(), raw) }.getOrNull()
        val kind = due?.kind?.let { k -> UnknownActKind.entries.firstOrNull { it.name == k } }
        if (due == null || kind == null) {
            store.save(null)
            return null
        }
        if (isFirstRun == null) return null
        if (due.session != null && due.from != null) knowsAs(due.session, due.from)
        val outcome = if (remote) remoteOutcome(due.session) else when {
            !isFirstRun -> ResetCheckOutcome.STILL_SET_UP
            due.session.isNullOrBlank() -> ResetCheckOutcome.DONE
            else -> when (sessionAccepted(due.session)) {
                true -> ResetCheckOutcome.OLD_SESSION_WORKS
                false -> ResetCheckOutcome.DONE
                null -> ResetCheckOutcome.NOT_KNOWN
            }
        }
        // The act's answer's own message is not carried on: it was said before the restart ("CIRIS has stopped. Start it
        // again …"), and this node has just answered. It is drawn only where nothing answers ([notBack]).
        // Asked once: a later start may find a new owner set up, which is not this act's answer.
        store.save(null)
        return ResetCheckResult(kind, outcome, due.places)
    }

    private suspend fun remoteOutcome(session: String?): ResetCheckOutcome {
        if (!session.isNullOrBlank()) {
            when (sessionAccepted(session)) {
                true -> return ResetCheckOutcome.OLD_SESSION_WORKS
                null -> return ResetCheckOutcome.NOT_KNOWN
                false -> Unit
            }
        }
        repeat(claimedAttempts) { i ->
            when (claimed()) {
                false -> return ResetCheckOutcome.DONE
                null -> return ResetCheckOutcome.NOT_KNOWN
                true -> if (i < claimedAttempts - 1) kotlinx.coroutines.delay(claimedRetryMs)
            }
        }
        return ResetCheckOutcome.NOT_KNOWN
    }

    companion object {
        /** The app's own: it asks through [client], which sends a session to the device that issued it and to no other. */
        fun through(client: ai.ciris.mobile.shared.api.CIRISApiClient, store: ResetCheckStore) = ResetCheck(
            store,
            claimed = { client.signinClaimed() },
            issuedBy = client::sessionDevice,
            knowsAs = client::knowSession,
            sessionAccepted = { session -> client.sessionLiveness(session) },
        )
    }
}
