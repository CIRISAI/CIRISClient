package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.Executors
import kotlin.test.fail

/** An AI assistant on a real socket: it answers as it is told, can keep an answer back, and remembers what it was asked. */
internal class AssistantStub : AutoCloseable {
    data class Asked(val method: String, val path: String, val query: String, val body: String)

    /** The answer to a call; null hangs up without one. Unless told, there is no such route here. */
    @Volatile var says: (Asked) -> Pair<Int, String>? = { 404 to "" }

    /** The calls that wait for their answer until this is false for them. */
    @Volatile var holds: (Asked) -> Boolean = { false }

    private val calls: MutableList<Asked> = Collections.synchronizedList(mutableListOf())
    private val threads = Executors.newCachedThreadPool()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { ex ->
            val asked = Asked(ex.requestMethod, ex.requestURI.path, ex.requestURI.query.orEmpty(), ex.requestBody.readBytes().decodeToString())
            calls += asked
            try {
                while (holds(asked)) Thread.sleep(10)
                says(asked)?.let { (status, body) ->
                    val bytes = body.toByteArray()
                    ex.responseHeaders.add("Content-Type", "application/json")
                    ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                    if (bytes.isNotEmpty()) ex.responseBody.write(bytes)
                }
            } catch (_: InterruptedException) {
                // The test is over.
            } finally {
                ex.close()
            }
        }
        start()
    }

    val client = CIRISApiClient("http://127.0.0.1:${server.address.port}")

    fun asked(method: String, path: String): List<Asked> = synchronized(calls) { calls.filter { it.method == method && it.path == path } }

    fun forget() = calls.clear()

    override fun close() {
        threads.shutdownNow()
        server.stop(0)
        // One 429 and the app holds back what it asks of any server on this computer, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
    }

    companion object {
        /** The owner's stop, as the AI assistant answers it on every route. */
        val STOPPED = 423 to """{"detail":{"kind":"stopped_by_owner","message":"Held by the owner","since":"2026-12-01T00:00:00Z"}}"""
        val BROKEN = 500 to """{"detail":"database is locked"}"""

        suspend fun awaitThat(what: String, condition: () -> Boolean) {
            try {
                withTimeout(30_000) { while (!condition()) delay(20) }
            } catch (e: Exception) {
                fail("timed out waiting for: $what")
            }
        }
    }
}
