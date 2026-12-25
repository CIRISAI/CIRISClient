package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.auth.SessionGate
import ai.ciris.mobile.shared.platform.LOOPBACK_LITERAL
import ai.ciris.mobile.shared.platform.isLoopbackName
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url

/** What [SessionRetry] needs from the client that installs it. */
class SessionRetryConfig {
    /** The client's gate. Null: the plugin does nothing. */
    var gate: SessionGate? = null

    /** The base URL of the node whose sessions the client holds, read at each 401 (it moves on a node switch). */
    var node: () -> String = { "" }

    /** Whether a session may go to an address ([ai.ciris.mobile.shared.auth.SessionOrigins]). Unless somebody says so, it may not. */
    var mayGoTo: (session: String, url: String) -> Boolean = { _, _ -> false }
}

private const val BEARER = "Bearer "

/** The token of an `Authorization: Bearer …` header, or null for any other scheme or none. */
internal fun bearerOf(authorization: String?): String? =
    authorization?.takeIf { it.startsWith(BEARER) }?.removePrefix(BEARER)?.takeIf { it.isNotBlank() }

private fun sameMachine(host: String): String =
    host.lowercase().let { if (isLoopbackName(it) || it == "::1" || it == "[::1]") LOOPBACK_LITERAL else it }

/**
 * Whether a 401 on [path] at [host] is one the gate is asked about. Not the auth routes: they are how a session
 * is judged, renewed and replaced (`/v1/auth/me`, `/refresh`, `/remember…`), so their 401 is the answer itself.
 * And only the node the client's sessions come from ([nodeBaseUrl]'s host, any port: the agent's front door and
 * the node share one machine): a 401 from another node is that node's.
 */
internal fun sessionRetryApplies(path: String, host: String, nodeBaseUrl: String): Boolean {
    if (path.startsWith("/v1/auth/")) return false
    val nodeHost = runCatching { Url(nodeBaseUrl).host }.getOrNull()?.takeIf { nodeBaseUrl.isNotBlank() } ?: return false
    return sameMachine(host) == sameMachine(nodeHost)
}

/**
 * **The one place a 401 is settled before a caller sees it** (CIRISClient#455, #443): installed on every
 * HttpClient [CIRISApiClient] makes, the generated APIs' included. A 401 on a request that carried a Bearer
 * session is put to the client's [SessionGate], which waits out a swap of the session, or trades the remember
 * token for a new one when the session has ended; when the gate names a session to use, the request is sent
 * again ONCE with it, and that answer is returned whatever it is. Installed before [AgentRateLimit], so each
 * send is paced.
 */
val SessionRetry = createClientPlugin("SessionRetry", ::SessionRetryConfig) {
    val gate = pluginConfig.gate
    val node = pluginConfig.node
    val mayGoTo = pluginConfig.mayGoTo
    on(Send) { request ->
        // The last place before a request leaves, each step of a redirect and a web socket's first request included.
        bearerOf(request.headers[HttpHeaders.Authorization])?.let { session ->
            if (!mayGoTo(session, request.url.buildString())) request.headers.remove(HttpHeaders.Authorization)
        }
        val call = proceed(request)
        if (gate == null || call.response.status != HttpStatusCode.Unauthorized) return@on call
        val refused = bearerOf(request.headers[HttpHeaders.Authorization]) ?: return@on call
        val url = request.url.build()
        if (!sessionRetryApplies(url.encodedPath, url.host, node())) return@on call
        val session = gate.afterRefusal(refused)?.takeIf { mayGoTo(it, request.url.buildString()) } ?: return@on call
        request.headers[HttpHeaders.Authorization] = BEARER + session
        proceed(request)
    }
}
