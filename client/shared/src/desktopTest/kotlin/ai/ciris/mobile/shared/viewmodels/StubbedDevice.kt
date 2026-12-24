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

/** A device on a real socket, with its AI assistant behind it: it answers as told, can keep an answer back, and counts what it was sent. */
internal class StubbedDevice : AutoCloseable {
    data class Sent(val method: String, val path: String, val body: String, val query: String? = null) {
        val call get() = "$method $path"
    }

    /** The answer to a call; null hangs up without one. Unless told, nobody is behind the device: a bare 404. */
    @Volatile var says: (Sent) -> Pair<Int, String>? = { 404 to "" }

    /** Calls that get no answer for as long as this is true of them. */
    @Volatile var keeps: (Sent) -> Boolean = { false }

    private val calls: MutableList<Sent> = Collections.synchronizedList(mutableListOf())
    private val threads = Executors.newCachedThreadPool()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { ex ->
            val sent = Sent(ex.requestMethod, ex.requestURI.path, ex.requestBody.readBytes().decodeToString(), ex.requestURI.query)
            calls += sent
            try {
                while (keeps(sent)) Thread.sleep(5)
                says(sent)?.let { (status, body) ->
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

    val url = "http://127.0.0.1:${server.address.port}"
    val client = CIRISApiClient(url, "tok")

    /** Every call so far that [call] names, as "POST /v1/…". */
    fun sent(call: String): List<Sent> = sent { it.call == call }

    fun sent(which: (Sent) -> Boolean): List<Sent> = synchronized(calls) { calls.filter(which) }

    /** The calls that change something, in their order. */
    fun writes(): List<String> = synchronized(calls) { calls.map { it.call }.filterNot { it.startsWith("GET ") } }

    fun forget() = calls.clear()

    override fun close() {
        threads.shutdownNow()
        server.stop(0)
        // One 429 and the app holds back what it asks of any server on this computer, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
    }

    companion object {
        /** The owner's stop, as the AI assistant answers it on nearly every route. */
        val STOPPED = 423 to """{"detail":{"kind":"stopped_by_owner","message":"Held by the owner","since":"2026-12-24T07:40:00Z"}}"""
        val BROKEN = 500 to """{"detail":"database is locked"}"""
        val MAY_NOT = 403 to """{"detail":"Insufficient permissions. Requires ADMIN role or higher."}"""
        val SIGNED_OUT = 401 to """{"detail":"Invalid session token"}"""
        val NOBODY = 404 to ""

        /** An AI assistant that has no such route. */
        val NO_ROUTE = 404 to """{"detail":"Not Found"}"""

        /** Ask with this last: the client itself slows down after one. */
        val TOO_MANY = 429 to """{"detail":"Too many requests","error":"rate_limit_exceeded","retry_after":1}"""

        suspend fun awaitThat(what: String, condition: () -> Boolean) {
            try {
                withTimeout(30_000) { while (!condition()) delay(10) }
            } catch (e: Exception) {
                fail("timed out waiting for: $what")
            }
        }
    }
}
