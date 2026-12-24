package ai.ciris.mobile.shared.api

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * An AI assistant that answers by a script over a real socket: what a page asked for and what it sent, in order, is in
 * [asked]. A route without an answer is a bare 404.
 */
internal class ScriptedAssistant : AutoCloseable {
    data class Asked(val what: String, val body: String)
    private class Answer(val status: Int, val body: String, val held: CountDownLatch?)

    val asked = CopyOnWriteArrayList<Asked>()
    private val answers = ConcurrentHashMap<String, Answer>()
    private val threads = Executors.newCachedThreadPool { run -> Thread(run).apply { isDaemon = true } }
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = threads
        createContext("/") { ex ->
            val what = "${ex.requestMethod} ${ex.requestURI.rawPath}"
            val body = ex.requestBody.use { it.readBytes().decodeToString() }
            asked += Asked(what, body)
            val answer = answers[what]
            answer?.held?.await(20, TimeUnit.SECONDS)
            val bytes = (answer?.body ?: """{"detail":"Not Found"}""").toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(answer?.status ?: 404, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }
    val url = "http://127.0.0.1:${server.address.port}"

    /** What [what] (`GET /v1/…`) is answered from now on; with [held], not before that is counted down. */
    fun answer(what: String, body: String, status: Int = 200, held: CountDownLatch? = null) {
        answers[what] = Answer(status, body, held)
    }

    /** The writes that came, in order: everything but a read. */
    fun writes(): List<String> = asked.map { it.what }.filterNot { it.startsWith("GET ") }

    fun bodies(what: String): List<String> = asked.filter { it.what == what }.map { it.body }

    override fun close() {
        server.stop(0)
        threads.shutdownNow()
    }
}
