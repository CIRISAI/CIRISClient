package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.federation.TrustRootBundleDto
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A very long answer is read whole. A node once answered with 148,945 bytes and the app failed with
 * "Content-Length mismatch: expected 148945 bytes, but received 0 bytes", while a curl repeat returned them all.
 * Those bytes were a whole trust root bundle, and `GET /v1/trust-root/bundle` still answers with one.
 */
class LargeAnswerTest {

    private val head = """{"bundle_fingerprint":"ab","charter_root_key_id":"humanity-accord","community":{"pad":""""
    private val tail = """"},"served_by":"node-1"}"""

    /** A bundle of [size] bytes, whose last member stands after the long one. */
    private fun bundle(size: Int): String = head + "x".repeat(size - head.length - tail.length) + tail

    /** The long member came whole, and so did what follows it. */
    private fun readWhole(dto: TrustRootBundleDto) {
        assertEquals(SIZE - head.length - tail.length, dto.community?.jsonObject?.get("pad")?.jsonPrimitive?.content?.length)
        assertEquals("node-1", dto.servedBy)
    }

    private fun serve(delayMs: Long, body: String): HttpServer =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                ex.requestBody.use { it.readBytes() }
                Thread.sleep(delayMs)
                val bytes = body.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }

    private fun roundTrip(delayMs: Long) {
        val node = serve(delayMs, bundle(SIZE))
        try {
            val url = "http://127.0.0.1:${node.address.port}"
            readWhole(runBlocking { CIRISApiClient(url, "tok").getTrustRootBundle(url) })
        } finally {
            node.stop(0)
        }
    }

    @Test fun aLargeAnswerIsReadWhole() = roundTrip(0)

    @Test fun aLargeAnswerThatIsLongInComingIsReadWhole() = roundTrip(3_000)

    /**
     * hyper's framing, by hand: the head written and flushed first, then — after
     * the handler's ~1.9 s — the body in 16 KiB writes on a kept-alive socket.
     */
    private fun rawServe(headDelayMs: Long, bodyDelayMs: Long, body: String): Pair<ServerSocket, Thread> {
        val ss = ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        val t = thread(isDaemon = true) {
            runCatching {
                ss.accept().use { sock ->
                    val inp = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    var len = 0
                    while (true) {
                        val line = inp.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.lowercase().startsWith("content-length:")) len = line.substringAfter(':').trim().toInt()
                    }
                    repeat(len) { inp.read() }
                    val bytes = body.toByteArray()
                    val out = sock.getOutputStream()
                    Thread.sleep(headDelayMs)
                    out.write("HTTP/1.1 200 OK\r\ncontent-type: application/json\r\ncontent-length: ${bytes.size}\r\ndate: Tue, 20 Oct 2026 15:11:11 GMT\r\n\r\n".toByteArray())
                    out.flush()
                    Thread.sleep(bodyDelayMs)
                    bytes.asList().chunked(16 * 1024).forEach { out.write(it.toByteArray()); out.flush(); Thread.sleep(5) }
                    Thread.sleep(500)
                }
            }
        }
        return ss to t
    }

    private fun rawRoundTrip(headDelayMs: Long, bodyDelayMs: Long) {
        val (ss, _) = rawServe(headDelayMs, bodyDelayMs, bundle(SIZE))
        try {
            val url = "http://127.0.0.1:${ss.localPort}"
            readWhole(runBlocking { CIRISApiClient(url, "tok").getTrustRootBundle(url) })
        } finally {
            ss.close()
        }
    }

    @Test fun headThenBodyInChunksIsReadWhole() = rawRoundTrip(1_900, 0)

    @Test fun headThenALateBodyIsReadWhole() = rawRoundTrip(0, 1_900)

    /**
     * What stood in that node's log: a small read ran again and again WHILE the long answer was in flight, each call
     * on its own client closed in `finally`, and the long one's save of its body read 0 of 148,945 bytes.
     */
    @Test fun aSmallReadBesideItDoesNotEmptyTheLongAnswer() {
        val body = bundle(SIZE)
        val small = """{"halted":false}"""
        val node = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            executor = java.util.concurrent.Executors.newCachedThreadPool()
            createContext("/") { ex ->
                ex.requestBody.use { it.readBytes() }
                val long = ex.requestURI.path == "/v1/trust-root/bundle"
                if (long) Thread.sleep(1_900)
                val bytes = (if (long) body else small).toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try {
            val url = "http://127.0.0.1:${node.address.port}"
            val api = CIRISApiClient(url, "tok")
            runBlocking {
                val long = async(Dispatchers.Default) { api.getTrustRootBundle(url) }
                val polled = AtomicInteger()
                val polls = launch(Dispatchers.Default) {
                    while (isActive) {
                        runCatching { api.getAccordHaltStatus(url) }.onSuccess { polled.incrementAndGet() }
                        delay(50)
                    }
                }
                val dto = long.await()
                polls.cancel()
                assertTrue(polled.get() > 0, "nothing was read beside it")
                readWhole(dto)
            }
        } finally {
            node.stop(0)
        }
    }

    private companion object {
        const val SIZE = 148_945
    }
}
