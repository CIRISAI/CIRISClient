package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.servedEverywhere
import ai.ciris.mobile.shared.ui.screens.stateWord
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **A no is not a failure** (CIRISClient#699). The real client against a real socket that answers every read the way the
 * device and the AI assistant do: 423 while the owner has it stopped, 401 without a session that stands, 403 for an
 * account that may not, 429 for too many requests. Each comes out as the sentence a person can act on.
 */
class AnsweredNoWireTest {

    private var status = 200
    private var body = ""
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            ex.requestBody.use { it.readBytes() }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            ex.responseBody.use { if (bytes.isNotEmpty()) it.write(bytes) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"

    /** The reads about peers ask the device's own node, wherever the client itself points. */
    private val savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL

    @BeforeTest
    fun start() = CIRISApiClient.setLocalNodeUrl(url)

    @AfterTest
    fun stop() {
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        server.stop(0)
        // One 429 and the app holds back what it asks of any server on this computer, in later tests too.
        runBlocking { AgentRateGovernor.resetForTests() }
    }

    /** Reads that ask in three different ways: the generated API, the config plane, and a request of the client's own. */
    private val reads: Map<String, suspend (CIRISApiClient) -> Any?> = mapOf(
        "services" to { it.getServices() },
        "runtime state" to { it.getRuntimeState() },
        "audit entries" to { it.getAuditEntries() },
        "memory totals" to { it.getMemoryStats() },
        "settings" to { it.listConfigs() },
        "peers" to { it.listFederationPeers() },
        "one peer" to { it.getFederationPeer("p-404") },
        "network figures" to { it.getFederationMetrics() },
        "scheduled tasks" to { it.getScheduledTasks() },
        "the assistant's log lines" to { it.getSystemLogs() },
        "the device's own log lines" to { it.getNodeOwnLogs() },
    )

    private fun outcomes(status: Int, body: String, token: String? = "tok"): Map<String, ReadFailure> {
        this.status = status; this.body = body
        return reads.mapValues { (name, read) ->
            val thrown = runBlocking { runCatching { read(CIRISApiClient(url, token)) } }.exceptionOrNull()
            ReadFailure.of(assertNotNull(thrown, "$name answered $status and nothing was thrown"))
        }
    }

    private fun assertRefused(textKey: String, status: Int, body: String, token: String? = "tok") =
        outcomes(status, body, token).forEach { (name, f) ->
            assertEquals(textKey, assertIs<ReadFailure.Refused>(f, "$name: $status is a no, not a failure").textKey, name)
        }

    @Test
    fun theOwnersStopIsSaidAsTheOwnersStop() =
        assertRefused(RefusedText.STOPPED, 423, """{"detail":{"kind":"stopped_by_owner","message":"stopped","since":"2026-12-24T10:00:00Z"}}""")

    @Test
    fun aSessionThatEndedAsksToSignInAgainAndNoSessionAsksToSignIn() {
        assertRefused(RefusedText.SESSION_ENDED, 401, """{"detail":"Invalid token"}""")
        assertRefused(RefusedText.NOT_SIGNED_IN, 401, """{"detail":"Not authenticated"}""", token = null)
    }

    @Test
    fun anAccountThatMayNotSeeItIsToldThat() = assertRefused(RefusedText.NOT_THE_OWNER, 403, """{"detail":"Admin role required"}""")

    @Test
    fun tooManyRequestsIsSaidAsThat() =
        assertRefused(RefusedText.TOO_MANY_REQUESTS, 429, """{"error":"rate_limit_exceeded","detail":"Too many requests"}""")

    @Test
    fun aBrokenReadIsStillAFailureAndAMissingRouteStillAboutTheDevice() {
        outcomes(500, """{"detail":"boom"}""").forEach { (name, f) -> assertIs<ReadFailure.Failed>(f, name) }
        outcomes(502, "upstream: connection refused").forEach { (name, f) -> assertIs<ReadFailure.Failed>(f, name) }
        outcomes(404, "").forEach { (name, f) -> assertIs<ReadFailure.NotOnThisNode>(f, name) }
    }

    @Test
    fun aReasonTheBundleKnowsWinsOverTheStatus() {
        val refusal = NodeRefusal.fromBody(403, """{"error":"only on the device","reason_id":"auth.loopback_only"}""")
        assertEquals("auth.loopback_only", refusedBecause(refusal) { it == "auth.loopback_only" })
        assertEquals(RefusedText.NOT_THE_OWNER, refusedBecause(refusal) { false }, "an id nobody has words for is not drawn raw")
        assertNull(refusedBecause(NodeRefusal.fromBody(409, """{"detail":"conflict"}""")) { false }, "a 4xx nobody has words for is a failure")
        assertNull(refusedBecause(NodeRefusal.fromBody(503, """{"reason_id":"auth.loopback_only"}""")) { true }, "a 5xx is no refusal")
    }

    /** A device that names what is wrong with it: the read failed, and the person is told of what. */
    @Test
    fun aFailureThatNamesItsCauseIsAFailureWithASentence() {
        val named = NodeRefusal.fromBody(503, """{"error":"cannot read","reason_id":"memory.graph_unreadable"}""")
        assertEquals("memory.graph_unreadable", brokeBecause(named) { it == "memory.graph_unreadable" })
        assertNull(brokeBecause(named) { false }, "an id nobody has words for is not drawn raw")
        assertNull(brokeBecause(NodeRefusal.fromBody(403, """{"reason_id":"auth.loopback_only"}""")) { true }, "a no is not a failure")
        assertEquals("error", ReadFailure.Failed("HTTP 503", because = "memory.graph_unreadable").stateWord())
    }

    /** An act that was declined says why, in words: the bundle's, else the answer's own, and never a status. */
    @Test
    fun aDeclinedActSaysWhy() {
        val words = mapOf(RefusedText.STOPPED to "It is stopped.", RefusedText.NOT_THE_OWNER to "Only the owner can.")
        fun why(status: Int, body: String) = declinedBecause(AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true)) { words[it] ?: it }
        assertEquals("It is stopped.", why(423, """{"detail":{"kind":"stopped_by_owner","message":"stopped"}}"""))
        assertEquals("Only the owner can.", why(403, """{"detail":"Admin role required"}"""))
        assertEquals("There is nothing to pause.", why(409, """{"detail":"There is nothing to pause."}"""), "the answer's own words where the bundle has none")
        assertNull(why(500, ""), "an answer without words gives no reason, and its status is none")
        assertNull(declinedBecause(IllegalStateException("connect timed out")) { it }, "no answer is not a no")
    }

    /** On a route every device serves, a 404 is a failed read: "it belongs to an AI assistant" would be untrue. */
    @Test
    fun aMissingRouteEveryDeviceServesIsAFailedRead() {
        assertEquals(ReadFailure.Failed("HTTP 404"), ReadFailure.NotOnThisNode("HTTP 404").servedEverywhere())
        val refused = ReadFailure.Refused(RefusedText.STOPPED)
        assertEquals<ReadFailure>(refused, refused.servedEverywhere())
    }

    /** A key without a sentence would be drawn as the key. */
    @Test
    fun everySentenceIsInTheBundle() {
        val en = Json.parseToJsonElement(File("src/desktopMain/resources/localization/en.json").readText()).jsonObject
        fun has(key: String): Boolean {
            var at: kotlinx.serialization.json.JsonElement = en
            key.split('.').forEach { part -> at = (at as? kotlinx.serialization.json.JsonObject)?.get(part) ?: return false }
            return at.jsonPrimitive.content.isNotBlank()
        }
        listOf(RefusedText.STOPPED, RefusedText.NOT_SIGNED_IN, RefusedText.SESSION_ENDED, RefusedText.NOT_THE_OWNER, RefusedText.TOO_MANY_REQUESTS)
            .forEach { assertTrue(has(it), "$it is not in en.json") }
    }
}
