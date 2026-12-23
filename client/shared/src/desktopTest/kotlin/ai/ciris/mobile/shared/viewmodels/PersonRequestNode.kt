package ai.ciris.mobile.shared.viewmodels

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.fail

/** A node on a real socket whose `POST /v1/chat` answers when, and as, the test says (CIRISClient#646). */
internal class PersonRequestNode {
    class Ask(val contact: String, val requestId: String?)

    val chats: MutableList<Ask> = CopyOnWriteArrayList()
    val adds: MutableList<Ask> = CopyOnWriteArrayList()

    /** The answer to the n-th ask for a contact. Runs on the request's own thread, so it may wait. */
    @Volatile var answer: (contact: String, n: Int) -> Pair<Int, String> = { contact, _ -> 200 to room(contact) }
    @Volatile var invites: Pair<Int, String> = 200 to """{"invites":[]}"""
    /** The paths of the invitations answered, in order. */
    val answers: MutableList<String> = CopyOnWriteArrayList()
    @Volatile var rooms: String = """{"communities":[],"total":0}"""
    @Volatile var contacts: String = """{"contacts":[],"total":0}"""

    private val pool = Executors.newCachedThreadPool()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = pool
        createContext("/") { x -> runCatching { serve(x) } }
        start()
    }
    val url = "http://127.0.0.1:${server.address.port}"

    private fun serve(x: HttpExchange) {
        val path = x.requestURI.path
        val key = Regex(""""key_id":"([^"]*)"""").find(x.requestBody.readBytes().decodeToString())?.groupValues?.get(1).orEmpty()
        val id = x.requestHeaders.getFirst("x-ciris-request-id")
        val (status, body) = when {
            path == "/v1/chat" && x.requestMethod == "POST" -> {
                chats += Ask(key, id)
                answer(key, chats.count { it.contact == key })
            }
            path == "/v1/contacts" && x.requestMethod == "POST" -> {
                adds += Ask(key, id)
                200 to """{"key_id":"person-of-code","kind":"user","freshly_added":true}"""
            }
            path == "/v1/contacts" -> 200 to contacts
            path == "/v1/self/invites" -> invites
            path.startsWith("/v1/self/invites/") -> { answers += path; 200 to """{"state":"accepted","proposal_id":"p"}""" }
            path == "/v1/communities" -> 200 to rooms
            path.endsWith("/messages") -> 200 to """{"community_id":"${path.split("/")[3]}","messages":[],"total":0}"""
            else -> 404 to ""
        }
        val bytes = body.toByteArray()
        x.responseHeaders.add("Content-Type", "application/json")
        x.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        x.responseBody.use { it.write(bytes) }
    }

    fun stop() {
        server.stop(0)
        pool.shutdownNow()
    }

    companion object {
        fun room(contact: String) =
            """{"community_id":"room-$contact","member_key_ids":["me","$contact"],"state":"open","freshly_created":false}"""
        fun CountDownLatch.hold() { await(60, TimeUnit.SECONDS) }
    }
}

internal suspend fun awaitThat(what: String, ms: Long = 15_000, condition: () -> Boolean) {
    try {
        withTimeout(ms) { while (!condition()) delay(20) }
    } catch (e: TimeoutCancellationException) {
        fail("timed out waiting for: $what")
    }
}
