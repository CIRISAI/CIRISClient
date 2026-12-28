package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.NodeOwnership
import ai.ciris.mobile.shared.models.NodeOwnershipProbe
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/**
 * `GET /v1/setup/owned-nodes` against a real socket (CSD-133): a refusal with a reason id reaches the
 * caller as a typed [NodeRefusal] carrying that id, an empty 404 is a refusal with no id (not served),
 * and a 200 is the list.
 */
class OwnedNodesWireTest {
    private fun serve(status: Int, body: String): HttpServer =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val bytes = body.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                if (bytes.isEmpty()) ex.sendResponseHeaders(status, -1) else {
                    ex.sendResponseHeaders(status, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                ex.close()
            }
            start()
        }

    private fun url(s: HttpServer) = "http://127.0.0.1:${s.address.port}"

    private fun <T> withServer(status: Int, body: String, block: suspend (String) -> T): T {
        val s = serve(status, body)
        try {
            return runBlocking { block(url(s)) }
        } finally {
            s.stop(0)
        }
    }

    @Test
    fun aRefusalWithAReasonIdIsTyped() {
        val refusal = withServer(403, """{"error":"loopback only","reason_id":"auth.loopback_only"}""") { u ->
            assertFailsWith<NodeRefusal> { CIRISApiClient(baseUrl = u).getOwnedNodes(u) }
        }
        assertEquals("auth.loopback_only", refusal.reasonId)
        assertEquals(403, refusal.statusCode)
    }

    @Test
    fun anEmpty404IsARefusalWithNoIdNotServed() {
        val refusal = withServer(404, "") { u ->
            assertFailsWith<NodeRefusal> { CIRISApiClient(baseUrl = u).getOwnedNodes(u) }
        }
        assertNull(refusal.reasonId)
        assertEquals(404, refusal.statusCode)
    }

    @Test
    fun a200IsTheList() {
        val dto = withServer(200, """{"owner":"o","nodes":[{"key_id":"n1","is_self":true}]}""") { u ->
            CIRISApiClient(baseUrl = u).getOwnedNodes(u)
        }
        assertEquals(listOf("n1"), dto.nodes.map { it.keyId })
    }

    /** A device that takes one session and no other, and answers who owns it to whoever has none. */
    private fun <T> asked(takes: String?, first: Pair<Int, String>? = null, block: suspend (url: String, seen: List<String>) -> T): T {
        val seen = java.util.concurrent.CopyOnWriteArrayList<String>()
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val session = ex.requestHeaders.getFirst("Authorization")
                seen += "${ex.requestURI.path} ${session ?: "-"}"
                val (status, body) = when {
                    first != null -> first
                    session != null && session != "Bearer $takes" -> 401 to """{"error":"expired","reason_id":"auth.owner_gate.invalid_session"}"""
                    else -> 200 to """{"owner":"o","nodes":[]}"""
                }
                if (status == 302) ex.responseHeaders.add("Location", "/elsewhere")
                val bytes = body.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json"); ex.sendResponseHeaders(status, bytes.size.toLong()); ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        try { return runBlocking { block(url(s), seen) } } finally { s.stop(0) }
    }

    /** What both functions send, and that both find the owner. */
    private suspend fun both(c: CIRISApiClient, url: String) {
        assertEquals("o", c.getOwnedNodes(url).owner)
        assertEquals(NodeOwnershipProbe.Known(NodeOwnership.CLAIMED), c.probeNodeOwnershipForClaim(url))
    }

    private val at = "/v1/setup/owned-nodes"

    @Test
    fun theListIsAskedForWithThePersonsSessionAndWithoutOneAsBefore() {
        asked("mine") { u, seen ->
            both(CIRISApiClient(u), u); assertEquals(listOf("$at -", "$at -"), seen)
            both(CIRISApiClient(u).also { it.setAccessToken("mine", from = u) }, u); assertEquals(listOf("$at Bearer mine", "$at Bearer mine"), seen.drop(2))
        }
    }

    @Test
    fun aSessionOfAnotherDeviceIsntHandedOver() {
        asked("mine") { u, seen ->
            both(CIRISApiClient(u).also { it.setAccessToken("theirs", from = "http://192.0.2.7:4243") }, u)
            assertEquals(listOf("$at -", "$at -"), seen)
        }
    }

    /** Whether there is an owner is known all the same. Asked twice, not more. */
    @Test
    fun aSessionThatRanOutLeavesTheOwnerKnown() {
        asked("newer") { u, seen ->
            both(CIRISApiClient(u).also { it.setAccessToken("old", from = u) }, u)
            assertEquals(listOf("$at Bearer old", "$at -", "$at Bearer old", "$at -"), seen)
        }
    }

    @Test
    fun aNoWithoutASessionStandsAndNoRedirectIsFollowed() {
        asked(null, first = 401 to """{"error":"no","reason_id":"auth.owner_gate.missing_bearer"}""") { u, seen ->
            assertEquals(401, assertFailsWith<NodeRefusal> { CIRISApiClient(u).getOwnedNodes(u) }.statusCode); assertEquals(1, seen.size)
        }
        asked("mine", first = 302 to "") { u, seen ->
            assertFailsWith<Exception> { CIRISApiClient(u).also { it.setAccessToken("mine", from = u) }.getOwnedNodes(u) }
            assertEquals(listOf("$at Bearer mine"), seen)
        }
    }
}
