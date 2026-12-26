package ai.ciris.mobile.shared.auth

import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.nodeKeyOf
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * WHOSE A SESSION IS (CSD-084). Every request with an `Authorization` header carries the session that the addressed device
 * itself issued; a request to any other address carries none.
 *
 * Who issued a session is written down where its answer is read, by the address that answered. One nobody wrote down goes
 * nowhere. Many routes name their device themselves, whatever the client points to, so the address asked about is always
 * the request's own.
 */
class SessionOrigins {
    private val issued = MutableStateFlow<List<Pair<String, String>>>(emptyList())

    /** [token] came from the device at [url]. */
    fun issued(token: String, url: String) = deviceAt(url)?.let { knowsAs(token, it) } ?: Unit

    /** [token] is the session of [device], as [deviceOf] named it. */
    fun knowsAs(token: String, device: String) =
        issued.update { known -> (known.filterNot { it.first == token } + (token to device)).takeLast(KEPT) }

    /** The device that issued [token], or null when nobody wrote it down. */
    fun deviceOf(token: String): String? = issued.value.firstOrNull { it.first == token }?.second

    /** Whether [token] may go to [url]. */
    fun mayGo(token: String, url: String): Boolean = deviceOf(token).let { it != null && it == deviceAt(url) }

    private companion object {
        /** A session lives a day and is renewed; this many are more than one start of the app sees. */
        const val KEPT = 64
    }
}

/**
 * The device a request to [url] reaches: scheme, host and port as the request is really sent with, and this device under
 * any of its loopback names as one ([nodeKeyOf]). Null for what is no address.
 */
fun deviceAt(url: String): String? = runCatching { Url(url) }.getOrNull()?.takeIf { it.host.isNotBlank() }?.let {
    val scheme = when (it.protocol) { URLProtocol.WS -> "http"; URLProtocol.WSS -> "https"; else -> it.protocol.name }
    nodeKeyOf("$scheme://${it.host}:${it.port}")
}

/** Where the device that issued the kept session is kept, beside it. */
const val SESSION_FROM_KEY = "session_from"

/** The session kept on this device, and the device that issued it. */
class KeptSession(val token: String, val from: String) {
    override fun toString(): String = "KeptSession(<held>, from=$from)"
}

/** What ties [SESSION_FROM_KEY] to one session: another one written over it by something else isn't taken for it. */
internal fun mark(token: String) = token.hashCode().toString(16)

/** Keeps [token] on this device with the device that issued it. */
suspend fun SecureStorage.keepSession(token: String, from: String?): Result<Unit> {
    if (from == null) delete(SESSION_FROM_KEY) else save(SESSION_FROM_KEY, "${mark(token)} $from")
    return saveAccessToken(token)
}

/** Whether a session is kept and nothing says who issued it: one from before the app wrote that down. It isn't used. */
suspend fun SecureStorage.keepsUnknownSession(): Boolean = !getAccessToken().getOrNull().isNullOrBlank() && keptSession() == null

/** The kept session, or null when there is none or nothing says who issued it. */
suspend fun SecureStorage.keptSession(): KeptSession? {
    val token = getAccessToken().getOrNull()?.takeIf { it.isNotBlank() } ?: return null
    val from = get(SESSION_FROM_KEY).getOrNull()?.split(' ', limit = 2)?.takeIf { it.size == 2 && it[0] == mark(token) } ?: return null
    return KeptSession(token, from[1])
}
