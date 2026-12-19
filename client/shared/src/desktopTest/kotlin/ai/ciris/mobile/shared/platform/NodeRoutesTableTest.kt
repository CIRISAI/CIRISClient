package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.calls.DeclineReason
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * NODE ROUTES GO TO THE NODE, NEVER TO THE AI ASSISTANT (CIRISServer#1041).
 *
 * A table of routes to backend, held against the client three ways: the rule [NodeRoutes.decide],
 * the client's own source (no node route built on the client's base, which is the assistant on an
 * install with one), and the wire (the launcher's configuration, both addresses the assistant, with
 * every node route arriving at the node and every assistant route at the assistant).
 */
class NodeRoutesTableTest {

    private class Recorder(role: String) {
        val seen: MutableList<String> = CopyOnWriteArrayList()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                seen += exchange.requestURI.rawPath
                val body = if (exchange.requestURI.path == "/v1/system/health") {
                    """{"data":{"status":"healthy","role":"$role"}}"""
                } else {
                    "{}"
                }
                val bytes = body.toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
        fun got(path: String) = seen.any { it == path }
    }

    private var savedLocal = CIRISApiClient.LOCAL_NODE_URL
    private var savedExplicit = CIRISApiClient.localNodeUrlIsExplicit

    @BeforeTest fun setUp() {
        savedLocal = CIRISApiClient.LOCAL_NODE_URL
        savedExplicit = CIRISApiClient.localNodeUrlIsExplicit
        NodeRoutes.reset()
    }

    @AfterTest fun tearDown() {
        NodeRoutes.reset()
        CIRISApiClient.setLocalNodeUrl(savedLocal, explicit = savedExplicit)
    }

    // ── The table ──────────────────────────────────────────────────────────

    @Test
    fun theRoutesTheRulingNamesAreTheNodes() {
        val node = listOf(
            "/v1/calls/events", "/v1/calls/ringing", "/v1/chat/r1/call", "/v1/chat/r1/call/frames",
            "/v1/chat/r1/call/decline", "/v1/chat/r1/messages", "/v1/communities", "/v1/contacts",
            "/v1/contacts/requests", "/v1/files/a1", "/v1/drive", "/v1/self/oauth-link",
            "/v1/federation/events/paths", "/v1/setup/owned-nodes", "/v1/setup/claim-remote",
        )
        val agent = listOf(
            "/v1/agent/interact", "/v1/agent/conditions", "/v1/emergency/resume", "/v1/setup/status",
            "/v1/setup/llm", "/v1/setup/list-models", "/v1/system/llm/providers",
        )
        node.forEach { assertEquals(Backend.NODE, NodeRoutes.backendOf(it), it) }
        agent.forEach { assertEquals(Backend.AGENT, NodeRoutes.backendOf(it), it) }
        // A prefix is a whole segment: `/v1/chatter` is not `/v1/chat`.
        assertNull(NodeRoutes.backendOf("/v1/chatter"))
        assertNull(NodeRoutes.backendOf("/v1/auth/native"))
    }

    @Test
    fun theAssistantsNodeIsOnItsHostAtTheReadPort() {
        assertEquals("http://localhost:4243", NodeRoutes.foldedNodeOf("http://localhost:8080"))
        assertEquals("http://127.0.0.1:4243", NodeRoutes.foldedNodeOf("http://127.0.0.1:8080/"))
        assertEquals("https://10.0.0.5:4243", NodeRoutes.foldedNodeOf("https://10.0.0.5:9000/x"))
        assertEquals("http://[::1]:4243", NodeRoutes.foldedNodeOf("http://[::1]:8080"))
        assertTrue(NodeRoutes.sameAddress("http://localhost:8080/", "http://127.0.0.1:8080"))
    }

    @Test
    fun onlyAnAssistantWhoseNodeAnswersMovesTheRoutes() {
        assertEquals(NodeRoutes.Outcome.UNDECIDED, NodeRoutes.decide(null, givenAnswered = false, nodeAnswered = false, nodeRole = null))
        assertEquals(NodeRoutes.Outcome.IS_NODE, NodeRoutes.decide("fabric-node", true, false, null))
        // A runtime too old to say its role is not taken for the assistant.
        assertEquals(NodeRoutes.Outcome.IS_NODE, NodeRoutes.decide(null, true, false, null))
        assertEquals(NodeRoutes.Outcome.NODE_SILENT, NodeRoutes.decide("agent", true, false, null))
        assertEquals(NodeRoutes.Outcome.NODE_SILENT, NodeRoutes.decide("agent", true, true, "agent"))
        assertEquals(NodeRoutes.Outcome.ROUTED, NodeRoutes.decide("agent", true, true, "fabric-node"))
    }

    // ── The client's source ────────────────────────────────────────────────

    /**
     * No node route is built on the client's own base. `baseUrl` is the AI assistant on an
     * install with one; a node route goes through a node address the caller hands in, or through
     * [NodeRoutes.nodeFor]. A parser that finds nothing fails: the scan has gone blind.
     */
    @Test
    fun noNodeRouteIsBuiltOnTheClientsBase() {
        val src = File("src/commonMain/kotlin/ai/ciris/mobile/shared/api/CIRISApiClient.kt")
        assertTrue(src.exists(), "run from client/shared: ${src.absolutePath}")
        val onBase = Regex("""\$\{?baseUrl}?(/v1/[A-Za-z0-9_\-/]*)""")
        var judged = 0
        val wrong = mutableListOf<String>()
        src.readLines().forEachIndexed { i, line ->
            if (line.trimStart().startsWith("//") || line.trimStart().startsWith("*")) return@forEachIndexed
            onBase.findAll(line).forEach { m ->
                val path = m.groupValues[1]
                judged++
                if (NodeRoutes.backendOf(path) == Backend.NODE) wrong += "CIRISApiClient.kt:${i + 1} $path"
            }
        }
        assertTrue(judged > 20, "the scan found only $judged routes on baseUrl: the pattern no longer matches the source")
        if (wrong.isNotEmpty()) fail("node routes built on the client's base (the AI assistant):\n" + wrong.joinToString("\n"))
    }

    // ── The wire ───────────────────────────────────────────────────────────

    /**
     * The launcher's configuration today: the client's base AND the node address it is given are
     * both the assistant. Once [NodeRoutes.resolve] has asked, every node route arrives at the
     * node and none at the assistant; the assistant's own routes still go to the assistant.
     */
    @Test
    fun withBothAddressesTheAssistantNodeRoutesReachTheNode(): Unit = runBlocking {
        val agent = Recorder("agent")
        val node = Recorder("fabric-node")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            CIRISApiClient.setLocalNodeUrl(agent.url, explicit = true)
            val client = CIRISApiClient(agent.url, "sess:test")
            val outcome = NodeRoutes.resolve(
                given = agent.url,
                health = { url -> client.getNodeHealth(url).role },
                foldedOf = { node.url },
            )
            assertEquals(NodeRoutes.Outcome.ROUTED, outcome)
            val n = NodeRoutes.nodeFor(agent.url)
            assertEquals(node.url, n)
            // The direct readers of the local node follow, and an operator's pin stays a pin.
            assertEquals(node.url, CIRISApiClient.LOCAL_NODE_URL)
            assertTrue(CIRISApiClient.localNodeUrlIsExplicit)

            // route under test → what the app does with it (CIRISApp hands NodeRoutes.nodeFor's answer)
            val rows: List<Triple<String, Backend, suspend () -> Unit>> = listOf(
                Triple("/v1/calls/ringing", Backend.NODE, suspend { client.ringTransport(n).ringingNow(); Unit }),
                Triple("/v1/calls/events", Backend.NODE, suspend {
                    withTimeoutOrNull(3_000) { client.ringTransport(n).stream { } }; Unit
                }),
                Triple("/v1/chat/r1/call/decline", Backend.NODE, suspend { client.ringTransport(n).decline("r1", DeclineReason.DECLINED); Unit }),
                Triple("/v1/chat/r1/call", Backend.NODE, suspend { client.callTransport(n, scope).join("r1", false); Unit }),
                Triple("/v1/chat/r1/messages", Backend.NODE, suspend { client.listChatMessages("r1", n); Unit }),
                Triple("/v1/contacts", Backend.NODE, suspend { client.listContacts(n); Unit }),
                Triple("/v1/communities", Backend.NODE, suspend { client.listCommunities(n); Unit }),
                Triple("/v1/files/a1", Backend.NODE, suspend { client.withdrawFile("a1", "self", null, n) }),
                Triple("/v1/self/oauth-link", Backend.NODE, suspend { client.preprovisionOAuthEmail("a@example.org"); Unit }),
                Triple("/v1/agent/conditions", Backend.AGENT, suspend { client.getAgentConditions(); Unit }),
            )
            val misrouted = mutableListOf<String>()
            for ((path, backend, call) in rows) {
                runCatching { call() }
                val (want, other) = if (backend == Backend.NODE) node to agent else agent to node
                assertEquals(backend, NodeRoutes.backendOf(path), "the table disagrees with the row for $path")
                if (!want.got(path) || other.got(path)) {
                    misrouted += "$path: node=${node.got(path)} assistant=${agent.got(path)} (wanted $backend)"
                }
            }
            if (misrouted.isNotEmpty()) fail("routes sent to the wrong backend:\n" + misrouted.joinToString("\n"))
            val nodeRoutesAtAssistant = agent.seen.filter { NodeRoutes.backendOf(it) == Backend.NODE }
            assertTrue(nodeRoutesAtAssistant.isEmpty(), "the assistant was sent node routes: $nodeRoutesAtAssistant")
        } finally {
            scope.cancel()
            agent.server.stop(0)
            node.server.stop(0)
        }
    }

    /** A node is a node: nothing moves, and a later call for it goes where it was given. */
    @Test
    fun aGivenNodeMovesNothing(): Unit = runBlocking {
        val node = Recorder("fabric-node")
        try {
            val client = CIRISApiClient(node.url)
            val outcome = NodeRoutes.resolve(node.url, health = { url -> client.getNodeHealth(url).role })
            assertEquals(NodeRoutes.Outcome.IS_NODE, outcome)
            assertNull(NodeRoutes.routed.value)
            assertEquals(node.url, NodeRoutes.nodeFor(node.url))
        } finally {
            node.server.stop(0)
        }
    }

    /** An assistant whose node does not answer on its host keeps its proxy: the routes are not lost. */
    @Test
    fun anAssistantWhoseNodeIsSilentKeepsItsAddress(): Unit = runBlocking {
        val agent = Recorder("agent")
        try {
            val client = CIRISApiClient(agent.url)
            val outcome = NodeRoutes.resolve(
                agent.url,
                health = { url -> client.getNodeHealth(url).role },
                foldedOf = { "http://127.0.0.1:9" },
            )
            assertEquals(NodeRoutes.Outcome.NODE_SILENT, outcome)
            assertEquals(agent.url, NodeRoutes.nodeFor(agent.url))
        } finally {
            agent.server.stop(0)
        }
    }
}
