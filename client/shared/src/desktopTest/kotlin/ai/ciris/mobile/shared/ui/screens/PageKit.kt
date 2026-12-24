package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking

/**
 * A device on a real socket, for the test of a page: path → status to body, 404 for any other path. While [hold] is up a
 * request is taken and not answered. [asked] is every path in the order it came, [sent] the body of every write.
 *
 * It starts and ends with no rate limit remembered: one 429 from 127.0.0.1 holds the background reads of every later test
 * in this process back, by seconds.
 */
internal class PageDevice(vararg served: Pair<String, Pair<Int, String>>) : AutoCloseable {
    val routes = ConcurrentHashMap(mapOf(*served))
    val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
    val sent: MutableList<String> = Collections.synchronizedList(mutableListOf())
    @Volatile var hold: CountDownLatch? = null
    private val pool = Executors.newCachedThreadPool()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = pool
        createContext("/") { ex ->
            val body = ex.requestBody.readBytes().decodeToString()
            if (ex.requestMethod != "GET") sent += body
            asked += ex.requestURI.path
            hold?.await(20, TimeUnit.SECONDS)
            val (status, out) = routes[ex.requestURI.path] ?: (404 to "{}")
            val bytes = out.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            runCatching {
                ex.sendResponseHeaders(status, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
        }
        start()
    }
    init { runBlocking { AgentRateGovernor.resetForTests() } }
    val url get() = "http://127.0.0.1:${server.address.port}"
    fun askedFor(path: String) = synchronized(asked) { asked.count { it == path } }
    override fun close() {
        hold?.countDown()
        server.stop(0)
        pool.shutdownNow()
        runBlocking { AgentRateGovernor.resetForTests() }
    }
}

/** Frames until [ready], for what comes by the clock: why Refresh is off is said once a read is out for 300 ms. */
internal fun FirstRunKit.Scene.framesUntil(ready: () -> Boolean) {
    val end = System.nanoTime() + 10_000_000_000
    while (!ready() && System.nanoTime() < end) {
        frames()
        Thread.sleep(10)
    }
}
