package ai.ciris.mobile.shared.viewmodels

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.fail

/**
 * A device on a real socket of this machine: it answers what [answer] says and remembers what it was asked. An answer
 * can be held back ([held]) so that a test sees the page while the read is out.
 */
internal class PageWire(@Volatile var answer: (Ask) -> Pair<Int, String>) : AutoCloseable {
    /** [path] as it was sent, still encoded. */
    data class Ask(val method: String, val path: String, val query: String, val body: String)

    val asked = CopyOnWriteArrayList<Ask>()
    private val pool = Executors.newCachedThreadPool { Thread(it, "page-wire").apply { isDaemon = true } }
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = pool
        createContext("/") { ex ->
            val ask = Ask(ex.requestMethod, ex.requestURI.rawPath, ex.requestURI.query.orEmpty(), ex.requestBody.readBytes().decodeToString())
            asked += ask
            val (status, out) = answer(ask)
            val bytes = out.toByteArray()
            runCatching { // the app may have hung up on a read it no longer wants
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }
        start()
    }
    val url get() = "http://127.0.0.1:${server.address.port}"

    fun count(method: String, path: String) = asked.count { it.method == method && it.path == path }

    override fun close() {
        server.stop(0)
        pool.shutdownNow()
    }

    companion object {
        /** Waits on the server's side until the test lets the answer go. */
        fun held(until: CountDownLatch) { until.await(15, TimeUnit.SECONDS) }

        suspend fun awaitThat(what: String, condition: () -> Boolean) {
            try { withTimeout(15_000) { while (!condition()) delay(10) } } catch (e: Exception) { fail("timed out waiting for: $what") }
        }
    }
}
