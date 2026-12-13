package ai.ciris.mobile.shared.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock

/**
 * **How a session the node refuses is replaced while the app runs** (CIRISClient#443), handed to the API
 * client's [SessionGate] by the app. Nothing here is a second copy of the launch's rule: [launch] IS
 * [StaySignedIn.launchSession], so the session is first put to the node (`GET /v1/auth/me`) and only one the
 * node REFUSES is traded for (a 401 that is a route's own, on a live session, trades nothing); where the person
 * signs in every time, on a node reached over the network, and on a node whose `signin-state` does not offer
 * `owner_signin.remember`, nothing is asked; and [adopt] is the launch path's own way of holding a session.
 */
class SessionRecovery(
    /**
     * [StaySignedIn.launchSession] for the session a request was refused with: that session back when the node
     * does not refuse it, a session from the remember token (the rotated token already kept), or sign-in.
     */
    val launch: suspend (refused: String) -> LaunchSession,
    /** Hold the new session everywhere the app holds one. */
    val adopt: suspend (session: String) -> Unit,
    /** The node said the remember token is dead (it is already cleared): the sign-in shows, as at launch. */
    val ended: suspend (reasonId: String?) -> Unit = {},
)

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
 *  - a 401 for the session held NOW means the session ended (CIRISClient#443: an owner session lives a day, and
 *    the app used to show "invalid or expired" until it was relaunched). Where a [recovery] is set, the launch's
 *    own order runs ONCE: the session is put to the node, and when the node refuses it the kept remember token
 *    is traded for a new session, which is adopted; the request is then sent again ONCE with it. Single-flight:
 *    every 401 for that session waits on the one exchange and uses its answer;
 *  - anything else stands: a token that was never this client's session, a 401 after sign-out, a session whose
 *    exchange was refused or brought nothing. Whatever the second send answers is the answer; it is never sent
 *    a third time, and a session an exchange has just brought is not exchanged again when the node refuses it.
 *
 * One gate per API client. No token is ever logged from here.
 */
class SessionGate {
    companion object {
        /** How many replaced sessions are remembered, for requests still in flight with one of them. */
        const val FORMER_KEPT = 4

        /**
         * A refused session whose exchange brought nothing (the node holds it live, no answer, not offered,
         * nothing kept) is not put to the node again before this: the pollers keep meeting the same 401, and
         * each one is not a new reason.
         */
        const val ASK_AGAIN_AFTER_MS = 60_000L

        /**
         * A session an exchange brought is not exchanged again inside this: the node issued it and refuses it at
         * once, so the 401 is real (a role, a route), and trading remember tokens for it would be a loop.
         */
        const val FRESH_SESSION_MS = 30_000L
    }

    /** Set by the app once it can adopt a session; null (a client nobody wired, a test) leaves every 401 as it is. */
    var recovery: SessionRecovery? = null

    /** The clock; a test replaces it. */
    internal var clock: () -> Long = { Clock.System.now().toEpochMilliseconds() }

    private val mutex = Mutex()
    private var held: String? = null
    private var former: List<String> = emptyList()
    private var askedFor: String? = null
    private var askedAtMs = 0L
    private var brought: String? = null
    private var broughtAtMs = 0L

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
        exchangeFor(refused)
    }

    /** The session held now is the one refused: one exchange for it, under the lock every other 401 waits on. */
    private suspend fun exchangeFor(refused: String): String? {
        val recovery = recovery ?: return null
        val at = clock()
        if (refused == askedFor && at - askedAtMs < ASK_AGAIN_AFTER_MS) return null
        if (refused == brought && at - broughtAtMs < FRESH_SESSION_MS) return null
        askedFor = refused
        askedAtMs = at
        return try {
            when (val launched = recovery.launch(refused)) {
                is LaunchSession.Use -> if (!launched.fromRemember) {
                    // The node does not refuse this session (or could not say): the 401 is not the session's.
                    null
                } else {
                    recovery.adopt(launched.token)
                    sessionIs(launched.token)
                    brought = launched.token
                    broughtAtMs = clock()
                    launched.token
                }
                is LaunchSession.SignIn -> {
                    (launched.resume as? RememberResume.Ended)?.let { recovery.ended(it.reasonId) }
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
