package ai.ciris.mobile.shared.api

import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.okhttp.OkHttpConfig
import okhttp3.ConnectionPool
import okhttp3.RequestBody
import okio.BufferedSink

/** The connections kept for the next call, shared by these clients as the engine's own are by all others. */
private val kept = ConnectionPool()

/** Not `retryOnConnectionFailure(false)`: that would also give up at the first of two addresses that doesn't answer. */
internal actual fun HttpClientConfig<*>.sendBodiesOnce() {
    @Suppress("UNCHECKED_CAST")
    (this as HttpClientConfig<HttpClientEngineConfig>).engine {
        // The engine is the one the host app ships: where that isn't OkHttp, there is nothing to mark.
        (this as? OkHttpConfig)?.config {
            connectionPool(kept)
            addInterceptor { chain ->
                val request = chain.request()
                val body = request.body ?: return@addInterceptor chain.proceed(request)
                // The AI assistant hangs up on a connection that was idle for 5 s, and OkHttp looks whether one still
                // stands only after 10: in between, a request sent on it is lost, and this one isn't sent again. So it
                // gets a new connection.
                kept.evictAll()
                chain.proceed(request.newBuilder().method(request.method, SentOnce(body)).build())
            }
        }
    }
}

private class SentOnce(private val body: RequestBody) : RequestBody() {
    override fun contentType() = body.contentType()
    override fun contentLength() = body.contentLength()
    override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
    override fun isDuplex() = body.isDuplex()
    override fun isOneShot() = true
}
