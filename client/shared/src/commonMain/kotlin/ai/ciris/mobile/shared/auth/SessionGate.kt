package ai.ciris.mobile.shared.auth

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * **A 401 is judged against the session held now** (CIRISClient#455).
 *
 * The API client's session is replaced while the app runs: a renewal at launch and on the way back to the
 * foreground (`SessionRenewal`: the node revokes the session it swaps), a sign-in, a resume from the remember
 * token. A read sent just before a swap carries the session the node has just revoked and is answered 401, once,
 * though nothing is wrong: about 25 s after every launch on a phone the Wise Authority watch logged "Failed to
 * fetch approval data" for exactly that reason.
 *
 * So the client's request path ([ai.ciris.mobile.shared.api.SessionRetry], installed on every HttpClient
 * `CIRISApiClient` makes) asks here before it believes a 401:
 *
 *  - a swap runs inside [settling], and a 401 that arrives meanwhile WAITS for it;
 *  - a 401 for a session this client held and has since replaced is sent again, ONCE, with the session held now;
 *  - anything else stands: a 401 for the session held now, for a token that was never this client's session, or
 *    after sign-out. Whatever the second send answers is the answer; it is never sent a third time.
 *
 * One gate per API client. No token is ever logged from here.
 */
class SessionGate {
    companion object {
        /** How many replaced sessions are remembered, for requests still in flight with one of them. */
        const val FORMER_KEPT = 4
    }

    private val mutex = Mutex()
    private var held: String? = null
    private var former: List<String> = emptyList()

    /** The API client's session changed (a sign-in, a renewal, a resume) or went (sign-out: null). */
    fun sessionIs(session: String?) {
        val was = held
        if (was == session) return
        if (was != null) former = (former + was).takeLast(FORMER_KEPT)
        held = session
    }

    /** Run a swap of the session (a renewal, a resume): no 401 is judged until it has settled. */
    suspend fun <T> settling(swap: suspend () -> T): T = mutex.withLock { swap() }

    /**
     * A request that carried [refused] was answered 401. The session to send it with again, once; or null when
     * the 401 stands.
     */
    suspend fun afterRefusal(refused: String): String? = mutex.withLock {
        val now = held ?: return@withLock null
        if (now != refused) return@withLock if (refused in former) now else null
        null
    }
}
