package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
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
import io.ktor.http.Parameters
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CoroutineDispatcher

/**
 * A device in-process that answers each question of a page's view model with [answer], which may wait: a test holds one
 * answer back while the next question goes out. [dispatcher] is the test's, so nothing leaves virtual time.
 */
class AskedServer(
    private val dispatcherOverride: CoroutineDispatcher,
    /** The status and the body for one question. */
    var answer: suspend (Ask) -> Pair<Int, String>,
) {
    data class Ask(val path: String, val query: Parameters)

    /** What was asked, in order. */
    val asks = mutableListOf<Ask>()

    private val engine = object : HttpClientEngineBase("asked-server") {
        override val config = HttpClientEngineConfig()
        override val dispatcher: CoroutineDispatcher get() = dispatcherOverride
        override val supportedCapabilities: Set<HttpClientEngineCapability<*>> = setOf(HttpTimeoutCapability)

        @OptIn(InternalAPI::class)
        override suspend fun execute(data: HttpRequestData): HttpResponseData {
            val ask = Ask(data.url.encodedPath, data.url.parameters)
            asks += ask
            val (status, body) = answer(ask)
            return HttpResponseData(
                HttpStatusCode.fromValue(status),
                GMTDate(),
                Headers.build { append(HttpHeaders.ContentType, "application/json") },
                HttpProtocolVersion.HTTP_1_1,
                ByteReadChannel(body.encodeToByteArray()),
                callContext(),
            )
        }
    }

    val client = CIRISApiClient("http://asked.test:4243", "tok", engine)
}
