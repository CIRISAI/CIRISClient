package ai.ciris.mobile.shared.api

import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.websocket.WebSocketCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.isWebsocket
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CoroutineDispatcher

/** Devices in-process at any address: each signs in with a session of its own, and what every request carried is written down. */
class TwoDevices(private val on: CoroutineDispatcher, private val redirects: (Url) -> String? = { null }, private val refuses: (Url) -> Boolean = { false }) {
    data class Carried(val url: Url, val session: String?, val body: String)

    val carried = mutableListOf<Carried>()

    /** The requests that carried a session the addressed device didn't issue. [issuer] says who issued one. */
    fun astray(issuer: (String) -> String?) = carried.filter { it.session != null && issuer(it.session) != it.url.host }

    val engine = object : HttpClientEngineBase("two-devices") {
        override val config = HttpClientEngineConfig()
        override val dispatcher: CoroutineDispatcher get() = on
        override val supportedCapabilities: Set<HttpClientEngineCapability<*>> = setOf(HttpTimeoutCapability, WebSocketCapability)

        @OptIn(InternalAPI::class)
        override suspend fun execute(data: HttpRequestData): HttpResponseData {
            carried += Carried(data.url, bearerOf(data.headers[HttpHeaders.Authorization]), (data.body as? io.ktor.http.content.TextContent)?.text.orEmpty())
            check(!data.url.protocol.isWebsocket()) { "no web socket here" }
            val to = redirects(data.url)
            val body = """{"access_token":"new-of-${data.url.host}","token_type":"bearer","expires_in":60,"user_id":"u","role":"SYSTEM_ADMIN","remember_token":"rem:2"}"""
            return HttpResponseData(
                if (refuses(data.url)) HttpStatusCode.Unauthorized else if (to == null) HttpStatusCode.OK else HttpStatusCode.TemporaryRedirect, GMTDate(),
                Headers.build { append(HttpHeaders.ContentType, "application/json"); to?.let { append(HttpHeaders.Location, it) } },
                HttpProtocolVersion.HTTP_1_1, ByteReadChannel(body.encodeToByteArray()), callContext(),
            )
        }
    }
}
