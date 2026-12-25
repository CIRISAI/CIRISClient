package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.bundleHas
import ai.ciris.mobile.shared.platform.PlatformLogger
import ai.ciris.mobile.shared.platform.errorForLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.Clock

/**
 * DOES THIS DEVICE HAVE AN OWNER? What the launch asks this device's node before it opens the wizard or a sign-in
 * (CSD-080 section 2.2, `setup` with `owner_seen`).
 *
 * Four answers, and two of them are none. Until now they were a Boolean and a null, and a check that ran out of time
 * over a node that answered its health fell through to "nobody owns it": the wizard opened over a device that has an
 * owner, or whose node had refused to say.
 */
sealed interface OwnerAnswer {
    /** Nobody owns this device: the wizard. */
    data object FirstRun : OwnerAnswer

    /** It has an owner: a sign-in, whatever setup may still have to do. */
    data object Owned : OwnerAnswer

    /** The node refused to say. [textKey] is its reason, in the bundle's words; asking again changes nothing. */
    data class Refused(val textKey: String, val detail: String) : OwnerAnswer

    /** No usable answer in [seconds]. This is not "a new device". */
    data class NotKnown(val detail: String, val seconds: Int = 0) : OwnerAnswer
}

/** The two reads the question takes. Each throws when it has no reading. */
interface OwnerReads {
    /** `GET /v1/setup/status`, `setup_required`: false says that the node has an owner. */
    suspend fun setupRequired(): Boolean

    /** `GET /v1/setup/owned-nodes`, `owner`: the owner on record, null where there is none. */
    suspend fun owner(): String?
}

/** The two reads of the node at [url], asked each time, because a start can move it. Neither takes a session. */
class NodeOwnerReads(private val url: () -> String) : OwnerReads {
    private var client: Pair<String, CIRISApiClient>? = null

    private fun client(): CIRISApiClient {
        val at = url()
        return client?.takeIf { it.first == at }?.second ?: CIRISApiClient(at).also { client = at to it }
    }

    override suspend fun setupRequired(): Boolean = client().getSetupStatus().data.setup_required

    override suspend fun owner(): String? = url().let { client().getOwnedNodes(it).owner }
}

/**
 * One asking.
 *
 * TWO STORES, AND THE OWNER IS DECISIVE. `setup_required` false is a node with an owner. True is not yet a new device: a
 * node can have an owner on record while something else is still to be set up (CIRISAgent#1061), and the wizard would
 * claim it a second time. So "a first run" needs both: setup is still to be done, and nobody is on record.
 *
 * AN ANSWERING NODE IS NOT AN OWNED ONE, whichever backend is there. A fresh node that stands alone was once read as set
 * up because it answered its health, and drew a password form for an owner it did not have.
 *
 * A read that failed is never a no. The one failure with a meaning is a bare 404, a node older than the route.
 */
suspend fun askOwnerOnce(reads: OwnerReads, known: (String) -> Boolean = ::bundleHas): OwnerAnswer {
    val setup = read("GET /v1/setup/status") { reads.setupRequired() }
    if (setup.value == false) return OwnerAnswer.Owned
    setup.refused(known)?.let { return it }
    val owner = read("GET /v1/setup/owned-nodes") { reads.owner() }
    if (!owner.value.isNullOrBlank()) return OwnerAnswer.Owned
    owner.refused(known)?.let { return it }
    val toSetUp = setup.value == true || setup.routeAbsent
    val nobody = owner.failure == null || owner.routeAbsent
    if (toSetUp && nobody) return OwnerAnswer.FirstRun
    return OwnerAnswer.NotKnown(listOfNotNull(setup.said, owner.said).joinToString("; "))
}

/**
 * The question, asked again every [everyMs] until it has an answer or [limitMs] of time awake has passed. Where [up] says
 * that nothing is there to ask, the turn ends with that. [onAgain] hears how many turns brought no answer.
 */
suspend fun askOwner(
    reads: OwnerReads,
    limitMs: Long = 30_000L,
    everyMs: Long = 500L,
    nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    known: (String) -> Boolean = ::bundleHas,
    up: suspend () -> Boolean = { true },
    onAgain: (asked: Int) -> Unit = {},
): OwnerAnswer {
    var asked = 0
    var awake = 0L
    var last = nowMs()
    while (true) {
        val said = if (up()) askOwnerOnce(reads, known) else OwnerAnswer.NotKnown("nothing answers there")
        asked++
        if (said !is OwnerAnswer.NotKnown) {
            PlatformLogger.i(TAG, "asked $asked time(s): $said")
            return said
        }
        val now = nowMs()
        awake += (now - last).coerceIn(0, LONGEST_TURN_MS)
        last = now
        if (awake >= limitMs) {
            PlatformLogger.e(TAG, "no usable answer in ${awake / 1000}s, asked $asked time(s): ${said.detail}")
            return said.copy(seconds = (awake / 1000).toInt())
        }
        if (asked == 1 || asked % 10 == 0) PlatformLogger.i(TAG, "asked $asked time(s), asking again: ${said.detail}")
        onAgain(asked)
        delay(everyMs)
    }
}

/** One read: its value, or how it failed. */
private class OwnerRead<T>(private val route: String, val value: T?, val failure: Throwable?) {
    private val refusal: NodeRefusal? = (failure as? AnsweredError)?.refusal ?: failure as? NodeRefusal

    /** A node older than the route. A 404 that names a reason is an answer about something else. */
    val routeAbsent: Boolean = refusal != null && refusal.statusCode == 404 && refusal.reasonId == null

    /** A no with a reason the bundle has words for. A 4xx without one says nothing about this device. */
    fun refused(known: (String) -> Boolean): OwnerAnswer.Refused? =
        refusal?.takeIf { it.statusCode in 400..499 }?.reasonId?.takeIf(known)
            ?.let { OwnerAnswer.Refused(it, "$route: ${refusal.statusCode} $it") }

    val said: String? = failure?.let { "$route: ${errorForLog(it)}" }
}

private suspend fun <T> read(route: String, ask: suspend () -> T): OwnerRead<T> = try {
    // A read that hangs is one asking, not the whole wait.
    val got = withTimeoutOrNull(OWNER_READ_LIMIT_MS) { OwnerRead(route, ask(), null) }
    got ?: OwnerRead(route, null, IllegalStateException("no answer in ${OWNER_READ_LIMIT_MS / 1000}s"))
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    OwnerRead(route, null, e)
}

private const val TAG = "FirstRunCheck"
private const val OWNER_READ_LIMIT_MS = 10_000L

/** More than one turn takes while the device is awake: two reads that hang, and the look before them. The rest was sleep. */
private const val LONGEST_TURN_MS = 30_000L
