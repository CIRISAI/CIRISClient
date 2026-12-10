package ai.ciris.mobile.shared.api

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
}
