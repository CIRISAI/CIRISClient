package ai.ciris.mobile.shared.platform

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.calls.DeclineReason
import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.NodeTooOldForAppScreen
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
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * ONE BASE, THE NODE, FOR EVERY ROUTE (CIRISServer#1041; server 0.7.4).
 *
 * The routes table ([NodeRoutes.TABLE]) held against the client: with the launcher's real
 * environment (CIRIS_API_URL and CIRIS_NODE_URL both the AI assistant's :8080), every route,
 * the assistant's own included, reaches the node's base and nothing reaches the assistant's port.
 * And a node that names no `edition` is refused on every install, and on one with an AI assistant also a node that does not
 * forward its routes.
 */
class NodeRoutesTableTest {

    private class Recorder {
        val seen: MutableList<String> = CopyOnWriteArrayList()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                seen += exchange.requestURI.rawPath
                val bytes = "{}".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
        val port get() = server.address.port
        val url get() = "http://127.0.0.1:$port"
    }

    private var savedLocal = CIRISApiClient.LOCAL_NODE_URL
    private var savedExplicit = CIRISApiClient.localNodeUrlIsExplicit

    @BeforeTest fun setUp() {
        savedLocal = CIRISApiClient.LOCAL_NODE_URL
        savedExplicit = CIRISApiClient.localNodeUrlIsExplicit
    }

    @AfterTest fun tearDown() {
        NodeRoutes.assistantPort = NodeRoutes.ASSISTANT_PORT
        NodeRoutes.nodePort = NodeRoutes.NODE_READ_PORT
        CIRISApiClient.setLocalNodeUrl(savedLocal, explicit = savedExplicit)
    }

    // ── The rule ───────────────────────────────────────────────────────────

    @Test
    fun anAddressOnTheAssistantsPortIsItsNodeOnTheSameHost() {
        assertEquals("http://127.0.0.1:4243", NodeRoutes.baseFor("http://127.0.0.1:8080"))
        assertEquals("http://localhost:4243", NodeRoutes.baseFor("http://localhost:8080/"))
        assertEquals("http://192.168.50.8:4243", NodeRoutes.baseFor("http://192.168.50.8:8080"))
        assertEquals("http://[::1]:4243", NodeRoutes.baseFor("http://[::1]:8080"))
        // A node is a node.
        assertEquals("http://127.0.0.1:4243", NodeRoutes.baseFor("http://127.0.0.1:4243"))
        assertEquals("http://127.0.0.1:4343", NodeRoutes.baseFor("http://127.0.0.1:4343"))
        assertEquals("https://node.example.net", NodeRoutes.baseFor("https://node.example.net"))
        // The launcher's environment, today and long term: the same base.
        val today = mapOf("CIRIS_API_URL" to "http://localhost:8080", "CIRIS_NODE_URL" to "http://localhost:8080")
        assertEquals("http://localhost:4243", NodeRoutes.baseFromEnv { today[it] })
        val later = mapOf("CIRIS_API_URL" to "http://127.0.0.1:8080", "CIRIS_NODE_URL" to "http://127.0.0.1:4243")
        assertEquals("http://127.0.0.1:4243", NodeRoutes.baseFromEnv { later[it] })
        // CIRIS_API_URL alone is not read for routes.
        assertEquals("http://127.0.0.1:4243", NodeRoutes.baseFromEnv { mapOf("CIRIS_API_URL" to "http://10.0.0.9:9000")[it] })
    }

    @Test
    fun everyWayABaseEntersTheClientIsTheNode() {
        assertEquals("http://127.0.0.1:4243", CIRISApiClient("http://127.0.0.1:8080").baseUrl)
        val c = CIRISApiClient("http://127.0.0.1:4343")
        c.updateBaseUrl("http://localhost:8080")
        assertEquals("http://localhost:4243", c.baseUrl)
        CIRISApiClient.setLocalNodeUrl("http://127.0.0.1:8080", explicit = true)
        assertEquals("http://127.0.0.1:4243", CIRISApiClient.LOCAL_NODE_URL)
    }

    // ── The requirement, by the device's own answer ────────────────────────

    /** Every edition, with and without an AI assistant, with and without the feature. Only the first row is new in kind: it closes every install. */
    @Test
    fun aDeviceThatNamesNoEditionIsTooOldOnEveryInstallAndOneThatWasNotReadNeverIs() {
        for (assistant in listOf(false, true)) for (forwards in listOf(false, true)) {
            val features = if (forwards) setOf(Capability.NODE_FORWARDS_AGENT_ROUTES) else setOf(Capability.CHAT_CALL)
            fun gate(edition: NodeEdition) =
                NodeRoutes.gate(assistant, NodeCapabilities(declared = emptySet(), features = features, edition = edition))
            val install = "assistant=$assistant forwards=$forwards"
            assertEquals(NodeRoutes.Gate.NODE_TOO_OLD, gate(NodeEdition.EDITION_1), install)
            val byFeature = if (assistant && !forwards) NodeRoutes.Gate.NODE_TOO_OLD else NodeRoutes.Gate.OPEN
            assertEquals(byFeature, gate(NodeEdition.EDITION_2), install)
            assertEquals(byFeature, gate(NodeEdition.UNKNOWN), "$install: a number this app doesn't know is not an old one")
        }
        assertEquals(NodeRoutes.Gate.NOT_READ, NodeRoutes.gate(true, NodeCapabilities.UNREACHABLE))
        assertEquals(NodeRoutes.Gate.OPEN, NodeRoutes.gate(false, NodeCapabilities.UNREACHABLE))
    }

    @Test
    fun anInstallWithAnAssistantNeedsTheForwardingFeature() {
        val without = NodeCapabilities(declared = emptySet(), features = setOf(Capability.CHAT_CALL))
        val with = without.copy(features = setOf(Capability.CHAT_CALL, Capability.NODE_FORWARDS_AGENT_ROUTES))
        assertEquals(NodeRoutes.Gate.NODE_TOO_OLD, NodeRoutes.gate(assistantInstalled = true, caps = without))
        assertEquals(NodeRoutes.Gate.NODE_TOO_OLD, NodeRoutes.gate(true, NodeCapabilities(declared = null)))
        assertEquals(NodeRoutes.Gate.OPEN, NodeRoutes.gate(true, with))
        // Unread is not "too old": nothing is decided until the node answers.
        assertEquals(NodeRoutes.Gate.NOT_READ, NodeRoutes.gate(true, NodeCapabilities.UNREACHABLE))
        // A node-only install needs no feature.
        assertEquals(NodeRoutes.Gate.OPEN, NodeRoutes.gate(false, without))
        assertEquals(NodeRoutes.Gate.OPEN, NodeRoutes.gate(false, NodeCapabilities.UNREACHABLE))
    }

    @Test
    fun theRefusalSaysSoAndNothingElse() {
        FirstRunKit.arm()
        try {
            FirstRunKit.Scene(800, 600, 1f) { FirstRunKit.Themed { NodeTooOldForAppScreen() } }.use { scene ->
                scene.frames(20)
                assertTrue("screen_node_too_old_for_app" in FirstRunKit.registered, "the refusal is drawn: ${FirstRunKit.registered.keys}")
                val text = FirstRunKit.registered["txt_node_too_old_for_app"]?.text
                val english = FirstRunKit.english.getString("mobile.node_too_old_for_app")
                assertTrue(english.startsWith("This app needs a newer CIRIS"), "the key is in the bundle: $english")
                if (text != null) assertEquals(english, text)
            }
        } finally {
            FirstRunKit.disarm()
        }
    }

    // ── The source: no request of its own to the assistant's port ──────────

    /**
     * Requests that bypass the client (a host's raw health probe, a Swift call) are written as
     * literals; none of them may name the assistant's port with a route. A scan that reads no file
     * fails: it has gone blind.
     */
    @Test
    fun noRouteIsWrittenToTheAssistantsPort() {
        val roots = listOf("src/commonMain", "src/desktopMain", "src/androidMain", "src/iosMain",
            "../androidApp/src/main", "../desktopApp/src/main", "../iosApp/iosApp").map(::File)
        val files = roots.filter { it.exists() }.flatMap { r ->
            r.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "swift") }.toList()
        }
        assertTrue(files.size > 100, "the scan read only ${files.size} files: run from client/shared")
        val literal = Regex("""(127\.0\.0\.1|localhost):8080/v1/""")
        val wrong = files.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line ->
                if (literal.containsMatchIn(line) && !line.trimStart().startsWith("//") && !line.trimStart().startsWith("*")) {
                    "${f.path}:${i + 1}: ${line.trim()}"
                } else null
            }
        }
        if (wrong.isNotEmpty()) fail("routes written to the AI assistant's :8080:\n" + wrong.joinToString("\n"))
    }

    // ── The wire, with the launcher's real environment ─────────────────────

    @Test
    fun withTheLaunchersEnvironmentEveryRouteReachesTheNode(): Unit = runBlocking {
        val assistant = Recorder()
        val node = Recorder()
        // The two ports this test can bind stand for :8080 and :4243.
        NodeRoutes.assistantPort = assistant.port
        NodeRoutes.nodePort = node.port
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val env = mapOf("CIRIS_API_URL" to assistant.url, "CIRIS_NODE_URL" to assistant.url)
            // What Main.kt does with it: the base, the local node, and the client CIRISApp builds on it.
            val base = NodeRoutes.baseFromEnv { env[it] }
            assertEquals(node.url, base)
            CIRISApiClient.setLocalNodeUrl(env.getValue("CIRIS_NODE_URL"), explicit = true)
            assertEquals(node.url, CIRISApiClient.LOCAL_NODE_URL)
            val client = CIRISApiClient(env.getValue("CIRIS_NODE_URL"), "sess:test")
            assertEquals(node.url, client.baseUrl)

            val calls: Map<String, suspend () -> Unit> = mapOf(
                "/v1/calls/events" to suspend { withTimeoutOrNull(3_000) { client.ringTransport(base).stream { } }; Unit },
                "/v1/calls/ringing" to suspend { client.ringTransport(base).ringingNow(); Unit },
                "/v1/chat/{room}/call/decline" to suspend { client.ringTransport(base).decline("r1", DeclineReason.DECLINED); Unit },
                "/v1/chat/{room}/call" to suspend { client.callTransport(base, scope).join("r1", false); Unit },
                "/v1/chat/{room}/messages" to suspend { client.listChatMessages("r1", base); Unit },
                "/v1/contacts" to suspend { client.listContacts(base); Unit },
                "/v1/communities" to suspend { client.listCommunities(base); Unit },
                "/v1/files/{id}" to suspend { client.withdrawFile("a1", "self", null, base) },
                "/v1/self/oauth-link" to suspend { client.preprovisionOAuthEmail("a@example.org"); Unit },
                "/v1/auth/oauth/providers" to suspend { client.getOAuthProviders(base); Unit },
                "/v1/agent/conditions" to suspend { client.getAgentConditions(); Unit },
                "/v1/setup/status" to suspend { client.getSetupStatus(); Unit },
                "/v1/system/llm/status" to suspend { client.getLlmBusStatus(); Unit },
                "/v1/agent/verify-status" to suspend { client.setClientMode(ai.ciris.mobile.shared.models.ClientMode.AGENT); client.getVerifyStatus(); Unit },
                "/v1/agent/config" to suspend { client.setClientMode(ai.ciris.mobile.shared.models.ClientMode.AGENT); client.listAssistantConfigs(); Unit },
                "/v1/agent/config/{key}" to suspend { client.setClientMode(ai.ciris.mobile.shared.models.ClientMode.AGENT); client.getConfig("k1"); Unit },
            )
            assertEquals(NodeRoutes.TABLE.toSet(), calls.keys, "every row of the table is driven, and only those")
            val missed = mutableListOf<String>()
            for (row in NodeRoutes.TABLE) {
                runCatching { calls.getValue(row)() }
                val path = row.replace("{room}", "r1").replace("{id}", "a1").replace("{key}", "k1")
                if (node.seen.none { it == path }) missed += "$row (node saw ${node.seen.takeLast(3)})"
            }
            assertTrue(assistant.seen.isEmpty(), "the AI assistant's port was sent: ${assistant.seen}")
            if (missed.isNotEmpty()) fail("routes that did not reach the node:\n" + missed.joinToString("\n"))
        } finally {
            scope.cancel()
            assistant.server.stop(0)
            node.server.stop(0)
        }
    }
}
