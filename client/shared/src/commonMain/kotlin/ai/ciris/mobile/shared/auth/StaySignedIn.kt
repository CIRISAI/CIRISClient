package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.models.SigninState
import ai.ciris.mobile.shared.platform.LOOPBACK_LITERAL
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.isLoopbackUrl
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

// ─── Which node serves the stay-signed-in and link routes (CIRISClient#436) ──

/** The owner sign-in routes of CIRISServer#992, each advertised in `signin-state` `owner_signin`. */
enum class OwnerSigninRoute { REMEMBER, LINK, OWNER_PASSWORD }

/**
 * How the client treats one of those routes on this node. NEVER a version string: the node's own word.
 *
 *  - [OFFERED]: `owner_signin.<route>` is true (a loopback caller on a node that has it): call it.
 *  - [NOT_OFFERED]: the key is absent (an older node) or false (a caller over the network, or a node without the
 *    route): do not call it, and change nothing the person sees; they sign in as before.
 *  - [UNKNOWN]: `signin-state` gave no answer: the route is asked, and a 404 or 405 is read as an older node
 *    (the defence behind the gate, never the gate itself).
 */
enum class AuthRouteGate { OFFERED, NOT_OFFERED, UNKNOWN }

fun authRouteGate(state: SigninState?, route: OwnerSigninRoute): AuthRouteGate {
    if (state == null) return AuthRouteGate.UNKNOWN
    val offer = state.ownerSignin ?: return AuthRouteGate.NOT_OFFERED
    val on = when (route) {
        OwnerSigninRoute.REMEMBER -> offer.remember
        OwnerSigninRoute.LINK -> offer.link
        OwnerSigninRoute.OWNER_PASSWORD -> offer.ownerPassword
    }
    return if (on) AuthRouteGate.OFFERED else AuthRouteGate.NOT_OFFERED
}

// ─── What the remember routes answered ──────────────────────────────────────────

/** `POST /v1/auth/remember` (Bearer = the session). */
sealed interface RememberIssue {
    /** `{remember_token: "rem:…", expires_in}`: kept in secure storage. */
    data class Issued(val token: String, val expiresInSeconds: Long?) : RememberIssue {
        override fun toString(): String = "Issued(<held>, expiresIn=$expiresInSeconds)"
    }
    /** 404/405: an older node. */
    data object NotServed : RememberIssue
    /** The node said no, by id (`auth.loopback_only`, an owner-gate refusal). */
    data class Refused(val reasonId: String?, val status: Int) : RememberIssue
    /** No answer, or one this client could not read. */
    data object Unanswered : RememberIssue
}

/** `POST /v1/auth/remember/session {remember_token}`. */
sealed interface RememberedSessionAnswer {
    /** The usual session body plus a NEW remember token; the one presented is spent. */
    data class Session(
        val accessToken: String,
        val role: String?,
        val rememberToken: String,
        val rememberExpiresInSeconds: Long?,
    ) : RememberedSessionAnswer {
        override fun toString(): String = "Session(role=$role, <held>, rememberExpiresIn=$rememberExpiresInSeconds)"
    }
    /** 401 `auth.remember.unknown` or `auth.remember.account_inactive` (or any 401): the token is dead. */
    data class Ended(val reasonId: String?) : RememberedSessionAnswer
    /** 404/405: an older node. */
    data object NotServed : RememberedSessionAnswer
    /** Another refusal by id (`auth.loopback_only`): the token is kept, it may serve where it was minted. */
    data class Refused(val reasonId: String?, val status: Int) : RememberedSessionAnswer
    /** No answer. The token is kept. */
    data object Unanswered : RememberedSessionAnswer
}

const val REMEMBER_UNKNOWN = "auth.remember.unknown"
const val REMEMBER_ACCOUNT_INACTIVE = "auth.remember.account_inactive"

private val wire = Json { ignoreUnknownKeys = true; isLenient = true }

private fun bodyObject(body: String?): JsonObject? = try {
    body?.takeIf { it.isNotBlank() }?.let { wire.parseToJsonElement(it) as? JsonObject }?.let { (it["data"] as? JsonObject) ?: it }
} catch (_: Exception) {
    null
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

/** The refusal id a non-2xx body carries: `reason_id`, a nested `detail.reason_id`, or an `error` that is an id. */
fun authReasonId(body: String?): String? {
    val o = bodyObject(body) ?: return null
    return o.str("reason_id") ?: (o["detail"] as? JsonObject)?.str("reason_id")
        ?: o.str("error")?.takeIf { it.matches(Regex("^[a-z0-9_]+(\\.[a-z0-9_]+)+$")) }
}

/** Classify a remember answer. Pure, so the API client stays thin and a test reads the wire. */
fun rememberIssueFrom(status: Int, body: String?): RememberIssue = when {
    status in 200..299 -> {
        val o = bodyObject(body)
        val token = o?.str("remember_token")
        if (token.isNullOrBlank()) RememberIssue.Unanswered else RememberIssue.Issued(token, o.long("expires_in"))
    }
    status == 404 || status == 405 -> RememberIssue.NotServed
    status in 400..499 -> RememberIssue.Refused(authReasonId(body), status)
    else -> RememberIssue.Unanswered
}

/** Classify a remember/session answer. */
fun rememberedSessionFrom(status: Int, body: String?): RememberedSessionAnswer = when {
    status in 200..299 -> {
        val o = bodyObject(body)
        val access = o?.str("access_token")
        val next = o?.str("remember_token")
        if (access.isNullOrBlank() || next.isNullOrBlank()) RememberedSessionAnswer.Unanswered
        else RememberedSessionAnswer.Session(
            accessToken = access,
            role = o.str("role") ?: (o["user"] as? JsonObject)?.str("role"),
            rememberToken = next,
            rememberExpiresInSeconds = o.long("remember_expires_in"),
        )
    }
    status == 401 -> RememberedSessionAnswer.Ended(authReasonId(body))
    status == 404 || status == 405 -> RememberedSessionAnswer.NotServed
    status in 400..499 -> RememberedSessionAnswer.Refused(authReasonId(body), status)
    else -> RememberedSessionAnswer.Unanswered
}

// ─── The node and the store, as ports ───────────────────────────────────────────

/** The three remember routes, each at the address it is asked at. The real one is `CIRISApiClient`; a test hands a fake. */
interface RememberRoutes {
    suspend fun remember(bearer: String, at: String): RememberIssue
    suspend fun session(rememberToken: String, at: String): RememberedSessionAnswer
    /** Best effort: the token leaves this device whatever the node answers. */
    suspend fun forget(rememberToken: String, bearer: String?, at: String)
}

/**
 * A remember token as kept: the token, when it was issued (ms), and the address that issued it ([addressOf]; null for one
 * from before that was written down). Never printed.
 */
class KeptRemember(val token: String, val issuedAtMs: Long, val from: String?) {
    override fun toString(): String = "KeptRemember(<held>, issuedAtMs=$issuedAtMs, from=$from)"
}

/**
 * The address of the CIRIS at [url]: scheme, host and port, with the loopback names as one. Two on one computer differ in
 * their port alone, and neither knows the other's remember token.
 */
internal fun addressOf(url: String): String? = runCatching { Url(url) }.getOrNull()?.takeIf { it.host.isNotBlank() }?.let {
    "${it.protocol.name}://${if (isLoopbackUrl(url)) LOOPBACK_LITERAL else it.host.lowercase()}:${it.port}"
}

/** Where the remember token lives: the platform's secure storage (per CIRIS home on desktop, CIRISClient#413). */
interface RememberStore {
    suspend fun read(): KeptRemember?
    suspend fun write(kept: KeptRemember)
    suspend fun clear()
}

/** The secure-storage keys of the remember token. Not in [SESSION_KEYS]: sign-out forgets it at the node first. */
const val REMEMBER_TOKEN_KEY = "remember_token"
const val REMEMBER_ISSUED_AT_KEY = "remember_token_issued_at"
const val REMEMBER_FROM_KEY = "remember_token_from"

fun SecureStorage.asRememberStore(): RememberStore {
    val storage = this
    return object : RememberStore {
        override suspend fun read(): KeptRemember? {
            val token = storage.get(REMEMBER_TOKEN_KEY).getOrNull()?.takeIf { it.isNotBlank() } ?: return null
            val at = storage.get(REMEMBER_ISSUED_AT_KEY).getOrNull()?.toLongOrNull() ?: 0L
            val from = storage.get(REMEMBER_FROM_KEY).getOrNull()?.split(' ', limit = 2)?.takeIf { it.size == 2 && it[0] == mark(token) }
            return KeptRemember(token, at, from?.get(1))
        }
        override suspend fun write(kept: KeptRemember) {
            // The note first: a token is never kept without it.
            if (kept.from == null) storage.delete(REMEMBER_FROM_KEY) else storage.save(REMEMBER_FROM_KEY, "${mark(kept.token)} ${kept.from}").getOrThrow()
            storage.save(REMEMBER_TOKEN_KEY, kept.token).getOrThrow()
            storage.save(REMEMBER_ISSUED_AT_KEY, kept.issuedAtMs.toString())
        }
        override suspend fun clear() {
            storage.delete(REMEMBER_TOKEN_KEY)
            storage.delete(REMEMBER_ISSUED_AT_KEY)
            storage.delete(REMEMBER_FROM_KEY)
        }
    }
}

// ─── Stay signed in ─────────────────────────────────────────────────────────────

/** What a launch did with the remember token. */
sealed interface RememberResume {
    /** A new session from the remember token (the new remember token is already kept). */
    data class Resumed(val accessToken: String, val role: String?) : RememberResume {
        override fun toString(): String = "Resumed(role=$role)"
    }
    /** Nothing kept, or this device signs in every time: the sign-in screen. */
    data object NothingKept : RememberResume
    /** The node said the token is dead (401): it is cleared, and the sign-in screen shows. */
    data class Ended(val reasonId: String?) : RememberResume
    /** An older node (404): today's behaviour, the sign-in screen, and no line. */
    data object NotServed : RememberResume
    /** Refused otherwise, or no answer: the token is kept for next time; the sign-in screen shows. */
    data class NotNow(val reasonId: String?) : RememberResume
}

/** Where a launch's session came from. */
sealed interface LaunchSession {
    /** The session to go on with: the one tried, or one the remember token brought. */
    data class Use(val token: String, val fromRemember: Boolean) : LaunchSession {
        override fun toString(): String = "Use(fromRemember=$fromRemember)"
    }
    /** No session: the sign-in screen. [resume] says what the remember token did. */
    data class SignIn(val resume: RememberResume) : LaunchSession
}

/**
 * **STAY SIGNED IN** (CIRISClient#436, CIRISServer#992).
 *
 * An owner session lives 24 hours on the node. A desktop left closed longer than that used to find its session
 * expired and send the owner to Login, where a Google sign-in that was never linked to the owner reached an
 * Observer. The node now issues a remember token (90 days, one use, rotated at each use, loopback only):
 *
 *  - after ANY session is adopted, [afterSession] asks for one (`POST /v1/auth/remember`) and keeps it: after a setup
 *    or a sign-in by hand whatever is kept (a phone's keychain outlives the app, and with it a token of a home that is
 *    gone), after a session that only goes on ([goesOn]) when none is kept or it is getting old;
 *  - at launch, [launchSession]: the stored session; if it is missing, expired or refused, the remember token
 *    (`POST /v1/auth/remember/session`), whose NEW token is kept (the old one is spent); only then sign-in;
 *  - through a change to the ways to sign in, [through]: this device stays signed in, with a new token;
 *  - on sign-out, [forget] (`POST /v1/auth/remember/forget`) and clear.
 *
 * Only where the person signs in once ([allowed], `SignInLockState.signInOnce`): "Require sign-in every time"
 * means what it says, and a computer whose store another account could read keeps no 90-day token. The token goes to
 * the address that issued it and to no other ([addressOf]): another CIRIS on this computer is not asked, and the token
 * stays kept. One without a note, from before the app wrote that down, belongs to the app's own node ([own]). An older
 * node (404) is remembered for the process and never asked again; nothing the person sees changes.
 */
class StaySignedIn(
    private val routes: RememberRoutes,
    private val store: RememberStore,
    private val allowed: () -> Boolean,
    /** The address the app asks now. */
    private val at: () -> String,
    /** The address of the node this app runs, or was told is its own. */
    private val own: () -> String,
    /** `signin-state` `owner_signin.remember`, as [authRouteGate] reads it. */
    private val gate: suspend () -> AuthRouteGate = { AuthRouteGate.UNKNOWN },
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val log: (String) -> Unit = {},
    private val reissueAfterMs: Long = REISSUE_AFTER_MS,
) {
    companion object {
        /**
         * A kept token older than this is replaced at the next session: a desktop that opens on its live session
         * every day never presents its remember token, so it would otherwise run out at 90 days unused.
         */
        const val REISSUE_AFTER_MS = 30L * 24L * 60L * 60L * 1000L
    }

    private fun issuer(kept: KeptRemember): String? = kept.from ?: addressOf(own())

    private val mutex = Mutex()
    private var notServed = false

    /** Sessions that go on from an earlier sign-in, or whose sign-in has its token already. */
    private val settled = MutableStateFlow<List<String>>(emptyList())

    /** The address of a sign-in by hand that has no token of its own yet: the next session there asks again. */
    private var owedAt: String? = null

    /** [session] is no new sign-in: the one kept on this device, or a renewal. */
    fun goesOn(session: String) = settled.update { (it - session + session).takeLast(16) }

    /** True when a remember token is kept on this device. */
    suspend fun holdsRemembered(): Boolean = mutex.withLock { store.read() != null }

    /** A session was adopted (claim, add-device, password, a provider sign-in that reached the owner, a resume). */
    suspend fun afterSession(session: String) = mutex.withLock {
        if (notServed || !allowed() || session.isBlank()) return@withLock
        val here = at()
        val kept = store.read()
        val ours = kept != null && issuer(kept) == addressOf(here)
        if (session !in settled.value) owedAt = addressOf(here)
        val signedIn = owedAt != null && owedAt == addressOf(here)
        // Of a session that only goes on: the token has its time, and one of another address stays.
        if (!signedIn && kept != null && (!ours || now() - kept.issuedAtMs < reissueAfterMs)) return@withLock
        if (gateSays() == AuthRouteGate.NOT_OFFERED) return@withLock
        when (val issue = call { routes.remember(session, here) } ?: RememberIssue.Unanswered) {
            is RememberIssue.Issued -> {
                store.write(KeptRemember(issue.token, now(), addressOf(here)))
                goesOn(session)
                owedAt = null
                log("remember token kept (expires_in=${issue.expiresInSeconds})")
                // The one it replaces is retired where it was issued, best effort.
                if (kept != null) retire(kept, session)
            }
            RememberIssue.NotServed -> {
                notServed = true
                log("remember not served by this node: signing in as before")
            }
            is RememberIssue.Refused -> log("remember refused: ${issue.reasonId ?: "http.${issue.status}"}")
            RememberIssue.Unanswered -> log("remember: no answer")
        }
    }

    /** Trade the kept remember token for a session. */
    suspend fun resume(): RememberResume = mutex.withLock {
        if (!allowed()) return@withLock RememberResume.NothingKept
        val here = at()
        // One that another address issued says nothing here, and what is said here says nothing about it.
        val kept = store.read()?.takeIf { issuer(it) == addressOf(here) } ?: return@withLock RememberResume.NothingKept
        // Not offered (an older node, or reached over the network): the token is kept, and sign-in shows as before.
        if (notServed || gateSays() == AuthRouteGate.NOT_OFFERED) return@withLock RememberResume.NotServed
        when (val a = call { routes.session(kept.token, here) } ?: RememberedSessionAnswer.Unanswered) {
            is RememberedSessionAnswer.Session -> {
                // The presented token is spent: the new one replaces it before anything else can fail.
                store.write(KeptRemember(a.rememberToken, now(), addressOf(here)))
                goesOn(a.accessToken)
                log("resumed a session from the remember token (role=${a.role})")
                RememberResume.Resumed(a.accessToken, a.role)
            }
            is RememberedSessionAnswer.Ended -> {
                store.clear()
                log("remember token ended: ${a.reasonId}; sign in")
                RememberResume.Ended(a.reasonId)
            }
            RememberedSessionAnswer.NotServed -> {
                notServed = true
                RememberResume.NotServed
            }
            is RememberedSessionAnswer.Refused -> RememberResume.NotNow(a.reasonId ?: "http.${a.status}")
            RememberedSessionAnswer.Unanswered -> RememberResume.NotNow(null)
        }
    }

    /**
     * The launch order: [tried] (the session `sessionToTry` chose) when the node does not refuse it; else the
     * remember token; else sign-in. [isLive] is `GET /v1/auth/me`: true live, false refused, null not known
     * (a session the node could not be asked about is kept, as before: the launch check reads it).
     */
    suspend fun launchSession(tried: String?, isLive: suspend (String) -> Boolean?): LaunchSession {
        if (tried != null && !allowed()) return LaunchSession.Use(tried, fromRemember = false)
        if (tried != null) {
            val live = try { isLive(tried) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            if (live != false) return LaunchSession.Use(tried, fromRemember = false)
            log("the stored session is refused; trying the remember token")
        }
        return when (val r = resume()) {
            is RememberResume.Resumed -> LaunchSession.Use(r.accessToken, fromRemember = true)
            else -> LaunchSession.SignIn(r)
        }
    }

    /**
     * **This device stays signed in through [act]**, a change to the ways to sign in (CSD-154): the token kept here is asked for anew once
     * the change is made, with the session that goes on ([session], or the new one the answer brings, which [adopt] takes over first).
     *
     * It is marked as due before the change, so an app that is closed in the middle of it asks at its next session. Once begun it goes
     * on to its end, whoever leaves. The answer is [act]'s, whatever comes of the token.
     */
    suspend fun through(session: () -> String?, adopt: suspend (String) -> Unit, act: suspend () -> WaysAnswer): WaysAnswer = withContext(NonCancellable) {
        val was = quietly("mark it as due") { due() }
        val answer = try { act() } catch (e: Exception) { log("the change got no answer: ${e::class.simpleName}"); WaysAnswer.NoAnswer }
        val next = (answer as? WaysAnswer.Done)?.session
        if (next != null) quietly("adopt the new session") { adopt(next) }
        if (was != null) quietly("ask anew") {
            when (answer) {
                is WaysAnswer.Done -> askAnew(was, next ?: session(), made = true)
                WaysAnswer.NoAnswer -> askAnew(was, session(), made = false)
                is WaysAnswer.Refused -> mutex.withLock { if (store.read()?.token == was.token) store.write(was) }
            }
        }
        answer
    }

    /** The token kept for this address, now marked so that the next session replaces it (best effort); null where there is none to replace. */
    private suspend fun due(): KeptRemember? = mutex.withLock {
        val kept = if (allowed()) store.read() else null
        kept?.takeIf { issuer(it) == addressOf(at()) }?.also { call { store.write(KeptRemember(it.token, 0L, it.from)) } }
    }

    /** [made]: the change is known to be made. Else the kept token may still be good: it stays, still due, unless there is a new one. */
    private suspend fun askAnew(was: KeptRemember, session: String?, made: Boolean) = mutex.withLock {
        // Signed out meanwhile, or the new session has asked already.
        if (!allowed() || store.read()?.token != was.token) return@withLock
        val here = at()
        if (issuer(was) != addressOf(here)) return@withLock
        val issue = if (session.isNullOrBlank() || gateSays() == AuthRouteGate.NOT_OFFERED) null else call { routes.remember(session, here) }
        val kept = issue is RememberIssue.Issued && call { store.write(KeptRemember(issue.token, now(), addressOf(here))) } != null
        if (kept) {
            goesOn(session!!)
            owedAt = null
            log("stays signed in: a new remember token is kept")
            if (!made) retire(was, session)
        } else {
            if (made) store.clear()
            owedAt = addressOf(here)
            log("no new remember token (${issue?.let { it::class.simpleName } ?: "not asked"}): the next session asks")
        }
    }

    private suspend fun <T> quietly(what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: Exception) {
        log("stay signed in: could not $what: ${e::class.simpleName}")
        null
    }

    /** Sign-out: the token leaves this device first, then the node that issued it is told (best effort). */
    suspend fun forget(bearer: String?) = mutex.withLock {
        val kept = store.read() ?: return@withLock
        store.clear()
        retire(kept, bearer)
        log("remember token forgotten")
    }

    /** Its issuer is told, with this address's session only when it is this address. */
    private suspend fun retire(kept: KeptRemember, bearer: String?) {
        val from = issuer(kept) ?: return
        call { routes.forget(kept.token, bearer.takeIf { from == addressOf(at()) }, from) }
    }

    private suspend fun gateSays(): AuthRouteGate {
        val g = try { gate() } catch (e: CancellationException) { throw e } catch (e: Exception) { AuthRouteGate.UNKNOWN }
        if (g == AuthRouteGate.NOT_OFFERED) log("remember not offered by this node (signin-state owner_signin): signing in as before")
        return g
    }

    private suspend fun <T> call(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("remember route failed: ${e::class.simpleName}")
        null
    }
}

// ─── A provider sign-in on a claimed node never replaces the owner's session ────

/** What to do with a session a provider sign-in returned. */
enum class ProviderSignInVerdict {
    /** Keep it, as any sign-in does. */
    ADOPT,
    /**
     * An Observer session on a claimed node while this device holds the owner's session or remember token: the
     * provider account is not linked to the owner. Not stored; one line says how to fix it.
     */
    NOT_LINKED,
}

/**
 * @param role the role the node gave the provider session (`OBSERVER` for an account it does not know as owner)
 * @param nodeClaimed the node has an owner (not a first run)
 * @param ownerHeld this device keeps an owner session or a remember token
 */
fun providerSignInVerdict(role: String?, nodeClaimed: Boolean, ownerHeld: Boolean): ProviderSignInVerdict =
    if (role != null && role.trim().equals("OBSERVER", ignoreCase = true) && nodeClaimed && ownerHeld) ProviderSignInVerdict.NOT_LINKED
    else ProviderSignInVerdict.ADOPT

/** The line Login shows for [ProviderSignInVerdict.NOT_LINKED]. */
const val SIGNIN_NOT_LINKED_KEY = "mobile.signin_not_linked_to_owner"

/**
 * Is the session the app is about to keep refused by the node? Only `/v1/auth/me`'s own
 * answer says so ([live] false). A session renewed a moment ago is live; "could not tell"
 * (null, an error) is not a refusal, and the launch's other check decides. A node's status
 * route answers without a session, so it can never be the test of one.
 */
suspend fun launchSessionRefused(renewed: Boolean, live: suspend () -> Boolean?): Boolean {
    if (renewed) return false
    return try {
        live() == false
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }
}
