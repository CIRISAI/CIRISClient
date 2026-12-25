package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.viewmodels.TrustChipPoll
import ai.ciris.mobile.shared.viewmodels.TrustStatus
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * THE TRUST READ IS THE ASSISTANT'S WHERE THERE IS ONE (CIRISAgent, the owner's phone on 3.0.13: trust 1 of 5 where
 * 3.0.11 read 4).
 *
 * Every route goes to the node since 0.6.16, and the node answers `/v1/system/verify-status` itself with `max_level: 2`
 * and `level_pending: false` as literals. The app logged "Trust: level=2/5, pending=false", the device check was never
 * asked, and the assistant, which said level 1 pending that check, waited for good. With an AI assistant the app now
 * reads `/v1/agent/verify-status` (the assistant's merged answer, passed through by the node, CIRISAgent 3.1); node-only
 * keeps the node's own; an assistant before 3.1 answers 404 there and the node's answer is read, as before.
 */
class VerifyStatusSourceTest {

    /** A node: its own literal answer, and the assistant's merged one passed through (or a 404 from an older assistant). */
    private class Node(private val agentStatus: Int = 200) {
        val seen: MutableList<String> = CopyOnWriteArrayList()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                val uri = exchange.requestURI
                seen += uri.rawPath + (uri.rawQuery?.let { "?$it" } ?: "")
                val (code, body) = when (uri.rawPath) {
                    "/v1/system/verify-status" -> 200 to """{"data":{"loaded":true,"max_level":2,"level_pending":false,"key_status":"node"}}"""
                    "/v1/agent/verify-status" ->
                        if (agentStatus == 200) 200 to """{"data":{"loaded":true,"max_level":1,"level_pending":true,"key_status":"ephemeral"}}"""
                        else agentStatus to """{"detail":"Not Found"}"""
                    else -> 404 to """{"detail":"Not Found"}"""
                }
                val bytes = body.toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(code, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
    }

    private val nodes = mutableListOf<Node>()
    private fun node(agentStatus: Int = 200) = Node(agentStatus).also { nodes += it }

    @AfterTest fun stop() = nodes.forEach { it.server.stop(0) }

    @Test
    fun withAnAssistantTheAppReadsItsAnswerAndAsksForTheDeviceCheck() = runBlocking {
        val node = node()
        val client = CIRISApiClient(node.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        val read = client.getVerifyStatus()
        assertEquals(1, read.maxLevel, "the assistant's level, not the node's literal 2")
        assertFalse(read.deviceAnswer, "the AI assistant answered for itself")
        assertTrue(read.levelPending, "pending the device check, as the assistant says")
        assertEquals(listOf("/v1/agent/verify-status"), node.seen)

        // The chip's reader: a pending answer is where Play Integrity / App Attest is asked for.
        val asked = CompletableDeferred<TrustStatus>()
        val poll = TrustChipPoll(read = { client.getVerifyStatus() }, publish = {}, onPending = { asked.complete(it) })
        val job = async { poll.run() }
        val status = withTimeout(10_000) { asked.await() }
        job.cancel()
        assertTrue(status.levelPending)
        assertEquals(1, status.maxLevel)
        assertFalse(node.seen.contains("/v1/system/verify-status"), "the node's own answer is never read: ${node.seen}")
    }

    @Test
    fun nodeOnlyReadsTheNodesOwn() = runBlocking {
        val node = node()
        val client = CIRISApiClient(node.url, "sess:test").apply { setClientMode(ClientMode.NODE) }
        val read = client.getVerifyStatus(refresh = true)
        assertEquals(2, read.maxLevel)
        assertFalse(read.levelPending)
        assertEquals(listOf("/v1/system/verify-status?refresh=true"), node.seen)
    }

    @Test
    fun anAssistantBefore31AnswersFourOhFourAndTheNodesAnswerIsRead() = runBlocking {
        val node = node(agentStatus = 404)
        val client = CIRISApiClient(node.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        assertEquals(2, client.getVerifyStatus().maxLevel, "the node's answer, as before 3.1")
        assertTrue(client.getVerifyStatus().deviceAnswer, "the read says that this device answered for itself")
        assertEquals(2, client.getVerifyStatus().maxLevel)
        assertEquals(listOf("/v1/agent/verify-status") + List(3) { "/v1/system/verify-status" }, node.seen,
            "the new path is asked once, then not again for this mode and address")
        // A new mode asks again.
        client.setClientMode(ClientMode.NODE)
        client.setClientMode(ClientMode.AGENT)
        client.getVerifyStatus()
        assertEquals("/v1/agent/verify-status", node.seen[4])
    }

    @Test
    fun withTheAssistantRefreshRidesOnItsPath() = runBlocking {
        val node = node()
        val client = CIRISApiClient(node.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        client.getVerifyStatus(refresh = true)
        assertEquals(listOf("/v1/agent/verify-status?refresh=true"), node.seen)
    }

    @Test
    fun beforeTheModeIsProbedARefusalIsNotTakenAsTheAnswer() = runBlocking {
        val node = node(agentStatus = 503)
        val client = CIRISApiClient(node.url, "sess:test")
        val read = client.getVerifyStatus()
        assertEquals(2, read.maxLevel)
        assertTrue(read.deviceAnswer)
        assertEquals(listOf("/v1/agent/verify-status", "/v1/system/verify-status"), node.seen)
    }
}
