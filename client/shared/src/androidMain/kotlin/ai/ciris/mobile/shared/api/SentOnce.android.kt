package ai.ciris.mobile.shared.api

import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.okhttp.OkHttpConfig
import okhttp3.Interceptor
import okhttp3.RequestBody
import okio.BufferedSink

/** Not `retryOnConnectionFailure(false)`: that would also give up at the first of two addresses that doesn't answer. */
internal actual fun HttpClientConfig<*>.sendBodiesOnce() {
    @Suppress("UNCHECKED_CAST")
    (this as HttpClientConfig<HttpClientEngineConfig>).engine {
        // The engine is the one the host app ships: where that isn't OkHttp, there is nothing to mark.
        (this as? OkHttpConfig)?.addInterceptor(Interceptor { chain ->
            val request = chain.request()
            val body = request.body
            chain.proceed(if (body == null) request else request.newBuilder().method(request.method, SentOnce(body)).build())
        })
    }
}

private class SentOnce(private val body: RequestBody) : RequestBody() {
    override fun contentType() = body.contentType()
    override fun contentLength() = body.contentLength()
    override fun writeTo(sink: BufferedSink) = body.writeTo(sink)
    override fun isDuplex() = body.isDuplex()
    override fun isOneShot() = true
}
