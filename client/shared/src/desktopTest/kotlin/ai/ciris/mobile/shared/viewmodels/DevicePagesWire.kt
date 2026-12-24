package ai.ciris.mobile.shared.viewmodels

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A device on a real socket, for the tests of the pages of This device (CSD-031, 032, 033, 035, 036): each route answers
 * what [answers] holds for it at that moment, a route it does not hold answers a bare 404, and [hold] keeps one route's
 * next answers back until the test lets them go, which is how a read is seen while it is still out.
 */
internal class DevicePagesWire : AutoCloseable {
    data class Asked(val method: String, val path: String, val query: String?, val body: String)

    /** "METHOD /path" to status and body. */
    val answers = ConcurrentHashMap<String, Pair<Int, String>>()
    private val held = ConcurrentHashMap<String, CountDownLatch>()
    val asked: MutableList<Asked> = Collections.synchronizedList(mutableListOf())
    private val sent: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val threads = Executors.newCachedThreadPool()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { ex ->
            val body = ex.requestBody.readBytes().decodeToString()
            val route = "${ex.requestMethod} ${ex.requestURI.path}"
            // What it answers is settled when it is asked, as on a device: a held answer is an old one when it lands.
            val (status, out) = answers[route] ?: (404 to "")
            val latch = held[route]
            asked += Asked(ex.requestMethod, ex.requestURI.path, ex.requestURI.query, body)
            latch?.await(20, TimeUnit.SECONDS)
            val bytes = out.toByteArray()
            runCatching {
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                ex.responseBody.use { if (bytes.isNotEmpty()) it.write(bytes) }
            }
            sent += route
        }
        start()
    }
    val url = "http://127.0.0.1:${server.address.port}"

    /** From now on [route] answers only after the returned latch is counted down. What is asked before stays as it was. */
    fun hold(route: String): CountDownLatch = CountDownLatch(1).also { held[route] = it }

    /** [route] answers at once again; what waits on an earlier [hold] still waits for its own latch. */
    fun free(route: String) { held.remove(route) }

    fun count(route: String): Int = synchronized(asked) { asked.count { "${it.method} ${it.path}" == route } }

    /** How many answers of [route] have left the device, whether or not anybody still waited for them. */
    fun answered(route: String): Int = synchronized(sent) { sent.count { it == route } }

    override fun close() {
        held.values.forEach { it.countDown() }
        server.stop(0)
        threads.shutdownNow()
    }
}
