package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.selfreader.OwnerAuthority
import ai.ciris.mobile.shared.models.selfreader.SelfStandingOutcome
import ai.ciris.mobile.shared.models.selfreader.ownerAuthority
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * CSD-045 on an edition-2 node. A 0.6 (and later) node mounts no `/v1/admin/self*`:
 * `GET /v1/admin/self` is an id-less 404, which is the route not on this node
 * (`not_on_this_node`), not a refusal. The six acts (the `POST /v1/admin/self/...` writes) are
 * offered only on a [SelfStandingOutcome.Read], so they are never offered there.
 * The gate is the node's own answer, never a version string.
 */
class SelfStandingNotMountedTest {

    private fun serving(status: Int, body: String): Pair<HttpServer, MutableList<String>> {
        val asked = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                asked += "${exchange.requestMethod} ${exchange.requestURI.path}"
                val bytes = body.toByteArray()
                exchange.sendResponseHeaders(status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
        return server to asked
    }

    @Test
    fun an_id_less_404_is_the_route_not_mounted_and_no_act_is_offered() = runBlocking {
        val (server, asked) = serving(404, "")
        try {
            val node = "http://127.0.0.1:${server.address.port}"
            val outcome = CIRISApiClient(node).getSelfStanding(nodeUrl = node, token = null)
            assertIs<SelfStandingOutcome.NotMounted>(outcome, "an id-less 404 is not a refusal")
            assertTrue(outcome !is SelfStandingOutcome.Read, "the acts are drawn only on a Read")
            assertIs<OwnerAuthority.NotSupplied>(outcome.ownerAuthority())
            assertEquals(listOf("GET /v1/admin/self"), asked, "nothing but the one read is asked")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun a_404_that_carries_the_admin_refusal_is_still_a_refusal() = runBlocking {
        val (server, _) = serving(404, """{"refused":true,"refusal":"node_unowned","message":{"id":"admin.node_unowned","text":"no owner"}}""")
        try {
            val node = "http://127.0.0.1:${server.address.port}"
            val outcome = CIRISApiClient(node).getSelfStanding(nodeUrl = node, token = null)
            assertIs<SelfStandingOutcome.Refused>(outcome)
            assertEquals("node_unowned", outcome.refusal.refusal)
        } finally {
            server.stop(0)
        }
    }
}
