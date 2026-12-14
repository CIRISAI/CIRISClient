package ai.ciris.mobile.shared.api

import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CoroutineDispatcher

/**
 * A node in-process that knows which sessions are live: every route outside [open] answers 401
 * (`{"detail":"invalid or expired session"}`) to a Bearer it does not hold in [live], and [route] otherwise.
 * [dispatcher] is the test's, so a slow answer ([route] may suspend) passes on virtual time.
 */
class FakeSessionNode(
    private val dispatcherOverride: CoroutineDispatcher,
    val url: String = "http://fake-node.test:4243",
    private val route: suspend FakeSessionNode.(Hit) -> Reply? = { null },
) {
    data class Hit(val method: String, val path: String, val bearer: String?, val body: String)
    data class Reply(val status: Int, val body: String = "{}")
    data class Answered(val hit: Hit, val status: Int)

    /** The sessions this node honours. */
    val live = mutableSetOf<String>()

    /** Paths this node answers 401 whatever the session (a route's own refusal). */
    val refuses = mutableSetOf<String>()

    /** Every request that reached the node, in order, with what it answered. */
    val answered = mutableListOf<Answered>()

    fun hits(path: String): List<Answered> = answered.filter { it.hit.path == path }

    private val open = setOf("/v1/auth/signin-state", "/v1/auth/remember/session", "/v1/system/health")

    private fun served(path: String): Reply = when (path) {
        "/v1/wa/status" -> Reply(200, """{"data":{"service_healthy":true,"active_was":1,"pending_deferrals":2,"deferrals_24h":0,"average_resolution_time_minutes":0.0}}""")
        "/v1/wa/deferrals" -> Reply(200, """{"data":{"deferrals":[],"total":0}}""")
        "/v1/auth/me" -> Reply(200, """{"data":{"user_id":"owner","role":"SYSTEM_ADMIN"}}""")
        else -> Reply(404, """{"detail":"Not Found"}""")
    }

    val engine = object : HttpClientEngineBase("fake-session-node") {
        override val config = HttpClientEngineConfig()
        override val dispatcher: CoroutineDispatcher get() = dispatcherOverride
        override val supportedCapabilities: Set<HttpClientEngineCapability<*>> = setOf(HttpTimeoutCapability)

        @OptIn(InternalAPI::class)
        override suspend fun execute(data: HttpRequestData): HttpResponseData {
            val hit = Hit(
                method = data.method.value,
                path = data.url.encodedPath,
                bearer = bearerOf(data.headers[HttpHeaders.Authorization]),
                body = when (val b = data.body) {
                    is TextContent -> b.text
                    is OutgoingContent.ByteArrayContent -> b.bytes().decodeToString()
                    else -> ""
                },
            )
            val reply = route(hit)
                ?: if (hit.path in refuses || (hit.path !in open && hit.bearer !in live)) Reply(401, """{"detail":"invalid or expired session"}""")
                else served(hit.path)
            answered += Answered(hit, reply.status)
            return HttpResponseData(
                HttpStatusCode.fromValue(reply.status),
                GMTDate(),
                Headers.build { append(HttpHeaders.ContentType, "application/json") },
                HttpProtocolVersion.HTTP_1_1,
                ByteReadChannel(reply.body.encodeToByteArray()),
                callContext(),
            )
        }
    }
}
