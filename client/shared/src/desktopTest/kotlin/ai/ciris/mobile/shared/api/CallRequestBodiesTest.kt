package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.calls.CallStats
import ai.ciris.mobile.shared.calls.DeclineReason
import ai.ciris.mobile.shared.calls.LeaveReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A call request carries a body only where the node's handler takes one.
 *
 * WHY. A node that answers a request without reading the body it was sent closes
 * the connection on the unread bytes, and the answer it had already written is
 * lost with it: the app reads "Connection reset" or "the server prematurely
 * closed the connection" for a request the node logged as answered 200. On
 * ciris-server 0.7.1 that was the start of a screen share, which this client
 * sent with a `{}` body to a handler that takes none: 15 of 20 starts lost in
 * one call (2026-12-17, the call matrix's `share_starts`), none of 20 without
 * the body. The app showed "not known" and a person pressed share again.
 *
 * WHICH ROUTES TAKE ONE is read from the node's handlers, CIRISServer
 * `src/call_routes.rs` at tag v0.7.1 (the extractor list of each `async fn`):
 *
 *     POST   …/call           join(…, body: Option<Json<JoinBody>>)        a body
 *     GET    …/call           state(State, HeaderMap, Path)                none
 *     DELETE …/call           leave(…, Query<LeaveQuery>)                  none
 *     POST   …/call/stats     client_stats(…, Json<ClientFacts>)           a body
 *     POST   …/call/relay     set_relay(…, Json<RelayBody>)                a body
 *     POST   …/call/share     share(State, HeaderMap, Path)                none
 *     DELETE …/call/share     unshare(State, HeaderMap, Path)              none
 *     POST   …/call/decline   decline(…, body: Option<Json<DeclineBody>>)  a body
 *     GET    /v1/calls/ringing  ringing_now(State, HeaderMap)              none
 *
 * A route added to the client is added here with the handler it was read from.
 * The node here is a plain socket, so what is judged is what was on the wire.
 */
class CallRequestBodiesTest {
    private class Seen(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray) {
        val declared: Long get() = headers["content-length"]?.toLongOrNull() ?: 0
        val chunked: Boolean get() = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
    }

    /** A node that reads all it is sent, keeps it, and answers 200 with an empty object. */
    private class Node : AutoCloseable {
        private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val seen = CopyOnWriteArrayList<Seen>()
        val url = "http://127.0.0.1:${server.localPort}"
        private val accepting = thread(isDaemon = true) {
            while (!server.isClosed) {
                val s = try { server.accept() } catch (e: Exception) { break }
                thread(isDaemon = true) { runCatching { s.use(::serve) } }
            }
        }

        private fun serve(s: Socket) {
            s.soTimeout = 5_000
            val input = s.getInputStream()
            val head = ByteArrayOutputStream()
            // The head ends at the first empty line; read by the byte so no body byte is taken with it.
            while (true) {
                val b = input.read()
                if (b < 0) return
                head.write(b)
                val h = head.toByteArray()
                if (h.size >= 4 && h[h.size - 4] == CR && h[h.size - 3] == LF && h[h.size - 2] == CR && h[h.size - 1] == LF) break
            }
            val lines = head.toString(Charsets.ISO_8859_1).split("\r\n").filter { it.isNotEmpty() }
            val (method, target) = lines.first().split(" ")
            val headers = lines.drop(1).associate { it.substringBefore(":").trim().lowercase() to it.substringAfter(":").trim() }
            val length = headers["content-length"]?.toIntOrNull() ?: 0
            val body = ByteArray(length)
            var got = 0
            while (got < length) {
                val n = input.read(body, got, length - got)
                if (n < 0) break
                got += n
            }
            seen += Seen(method, target.substringBefore("?"), headers, body.copyOf(got))
            val answer = "{}"
            s.getOutputStream().apply {
                write(
                    ("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${answer.length}\r\n" +
                        "Connection: close\r\n\r\n$answer").toByteArray(Charsets.ISO_8859_1),
                )
                flush()
            }
        }

        override fun close() {
            server.close()
            accepting.join(2_000)
        }

        private companion object {
            const val CR = '\r'.code.toByte()
            const val LF = '\n'.code.toByte()
        }
    }

    private val node = Node()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest fun tearDown() {
        scope.cancel()
        node.close()
    }

    /** What the node's handler takes, by request line. The table in this file's head, as data. */
    private val takesABody = linkedMapOf(
        "POST /v1/chat/r1/call" to true,
        "GET /v1/chat/r1/call" to false,
        "POST /v1/chat/r1/call/stats" to true,
        "POST /v1/chat/r1/call/relay" to true,
        "POST /v1/chat/r1/call/share" to false,
        "DELETE /v1/chat/r1/call/share" to false,
        "DELETE /v1/chat/r1/call" to false,
        "POST /v1/chat/r1/call/decline" to true,
        "GET /v1/calls/ringing" to false,
    )

    /** Always said: an older node reads past it, and a newer one takes a device that says nothing for an older one. */
    @Test fun everyJoinSaysHowManyPeoplesVideoThisDeviceShows() = runBlocking {
        val calls = CIRISApiClient(node.url, "session-of-a-test").callTransport(node.url, scope)
        for (video in listOf(true, false)) runCatching { calls.join("r1", video) }
        val said = node.seen.filter { it.method == "POST" }.map { it.body.decodeToString() }
        assertEquals(2, said.size)
        assertTrue(said.all { """"video_people":4""" in it }, "$said")
        // Four was played on real devices, in a browser never (CSD-134 §2.2): a change here is a decision, not a side effect.
        assertTrue(ai.ciris.mobile.shared.platform.Platform.entries.all { ai.ciris.mobile.shared.calls.media.videoPeople(it) == if (it == ai.ciris.mobile.shared.platform.Platform.WEB) 2 else 4 })
    }

    @Test fun aCallRequestCarriesABodyOnlyWhereTheNodeTakesOne() = runBlocking {
        val api = CIRISApiClient(node.url, "session-of-a-test")
        val calls = api.callTransport(node.url, scope)
        val rings = api.ringTransport(node.url)
        // Each request is made as the app makes it. What the app then makes of this node's
        // empty answer is not judged here, so a parse that fails is let go.
        val asks: List<suspend () -> Unit> = listOf(
            { calls.join("r1", video = true, relay = null, alert = null) },
            { calls.reach("r1") },
            { calls.postStats("r1", CallStats(codec = "opus", micOn = true)) },
            { calls.setRelay("r1", true) },
            { calls.startShare("r1") },
            { calls.stopShare("r1") },
            { calls.leave("r1", LeaveReason.LEFT) },
            { rings.decline("r1", DeclineReason.DECLINED) },
            { rings.ringingNow() },
        )
        for (ask in asks) runCatching { withTimeout(20_000) { ask() } }

        val got = node.seen.associateBy { "${it.method} ${it.path}" }
        assertEquals(takesABody.keys.toList(), node.seen.map { "${it.method} ${it.path}" }, "every call request reached the node, once, in turn")
        for ((line, takes) in takesABody) {
            val r = got.getValue(line)
            println("[wire] $line: content-length ${r.headers["content-length"] ?: "none"}, content-type ${r.headers["content-type"] ?: "none"}, ${r.body.size} body byte(s)")
            if (takes) {
                assertTrue(r.body.isNotEmpty(), "$line: the node's handler takes a body and none was sent")
                assertEquals("application/json", r.headers["content-type"]?.substringBefore(";"), "$line: the body is JSON and says so")
            } else {
                assertTrue(
                    r.declared == 0L && !r.chunked && r.body.isEmpty(),
                    "$line carries a body of ${r.declared} byte(s) (${String(r.body)}), and the node's handler reads none: " +
                        "the node answers and closes on the unread bytes, and the answer is lost",
                )
            }
        }
    }
}
