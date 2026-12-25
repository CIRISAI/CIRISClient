package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **What the acts of the Data page are answered, over a real socket** (CSD-039, CIRISClient#727, #699): a no keeps the
 * reason it came with, and no answer is not a no. The AI assistant is a stand-in: nothing is deleted or loaded.
 */
class DataActsWireTest {

    private var status = 200
    private var body = ""
    private val asked = CopyOnWriteArrayList<String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            asked += "${ex.requestMethod} ${ex.requestURI.path}"
            ex.requestBody.use { it.readBytes() }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            ex.responseBody.use { if (bytes.isNotEmpty()) it.write(bytes) }
        }
        start()
    }
    private val client = CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok")

    /** Nobody listens on port 9: the call is dropped, and that is no answer. */
    private val nobody = CIRISApiClient("http://127.0.0.1:9", "tok")

    @AfterTest
    fun stop() { server.stop(0); noPause() }

    /** After a 429 the client pauses for this host, process-wide; no other test is to wait for that. */
    private fun noPause() = runBlocking { AgentRateGovernor.resetForTests() }

    private fun answer(status: Int, body: String) { this.status = status; this.body = body }

    /** The key of the sentence a person reads for it; the bundle isn't loaded here, so a known key says itself. */
    private fun said(e: AnsweredError?, vararg known: String) =
        declinedBecause(assertNotNull(e)) { key -> if (key in known) "<$key>" else key }

    /** The page's two reads: a no keeps its reason, a failure stays one, and a bare 404 is still "not here" (the settings' Enable). */
    @Test
    fun aRefusedReadKeepsTheReasonItCameWith() {
        val reads = mapOf<String, suspend () -> Any>("lens-identifier" to { client.getLensIdentifier() }, "accord-settings" to { client.getAccordSettings() })
        for ((route, read) in reads) {
            fun of(status: Int, body: String): ReadFailure {
                answer(status, body)
                return ReadFailure.of(assertFails("$route: HTTP $status") { runBlocking { read() } }).also { noPause() }
            }
            fun refused(status: Int, body: String) = assertIs<ReadFailure.Refused>(of(status, body), "$route: HTTP $status").textKey
            assertEquals("notice.stop.text", refused(423, """{"detail":{"kind":"stopped_by_owner","message":"stopped"}}"""))
            assertEquals("auth.session_expired", refused(401, """{"detail":"Invalid session token"}"""))
            assertEquals("auth.not_the_owner", refused(403, """{"detail":"Insufficient permissions"}"""))
            assertEquals("mobile.state_too_many_requests", refused(429, """{"detail":"Too many requests.","error":"rate_limit_exceeded","retry_after":20}"""))
            assertIs<ReadFailure.Failed>(of(500, """{"detail":"sqlite: disk I/O error"}"""), route)
            assertIs<ReadFailure.NotOnThisNode>(of(404, """{"detail":"Accord metrics adapter is not loaded. Load it with --adapter ciris_accord_metrics."}"""), route)
            assertEquals(List(6) { "GET /v1/my-data/$route" }, asked.toList(), "each once")
            asked.clear()
        }
    }

    @Test
    fun aRefusedDeletionKeepsTheReasonItCameWith() {
        fun delete() = runBlocking { client.deleteLensTraces(null) }
        answer(429, """{"detail":"Too many requests. Please wait 20 seconds before trying again.","error":"rate_limit_exceeded","retry_after":20}""")
        assertEquals("<mobile.state_too_many_requests>", said(delete().refusal, "mobile.state_too_many_requests"))
        noPause()
        answer(423, """{"detail":{"kind":"stopped_by_owner","message":"stopped"}}""")
        assertEquals("<notice.stop.text>", said(delete().refusal, "notice.stop.text"))
        answer(404, """{"detail":"Agent identity not available."}""")
        delete().let {
            assertFalse(it.success); assertFalse(it.noAnswer)
            assertEquals("Agent identity not available.", said(it.refusal), "nobody has words for it: the AI assistant's own, never a status")
        }
        assertEquals(List(3) { "DELETE /v1/my-data/lens-traces" }, asked.toList(), "each request once")
        answer(500, "")
        assertTrue(delete().noAnswer, "a failure without a reason may have filed it")
        assertTrue(runBlocking { nobody.deleteLensTraces(null) }.noAnswer)
    }

    @Test
    fun aRefusedEnableAndOneNobodyAnsweredAreTold() {
        fun load(of: CIRISApiClient = client) = runBlocking { of.loadAdapterWithConfig("ciris_accord_metrics", mapOf("consent_given" to true)) }
        answer(403, """{"detail":"Insufficient permissions"}""")
        load().let { assertFalse(it.success); assertFalse(it.noAnswer); assertEquals(403, it.refusal?.status) }
        answer(200, """{"data":{"success":false,"adapter_id":"ciris_accord_metrics","adapter_type":"ciris_accord_metrics","message":"Adapter type not found"}}""")
        load().let { assertFalse(it.success); assertFalse(it.noAnswer); assertEquals("Adapter type not found", it.refusal?.refusal?.detail) }
        answer(200, """{"data":{"success":true,"adapter_id":"accord-1","adapter_type":"ciris_accord_metrics","message":"ok"}}""")
        load().let { assertTrue(it.success); assertNull(it.refusal); assertFalse(it.noAnswer) }
        answer(502, "")
        assertTrue(load().noAnswer)
        assertTrue(load(nobody).noAnswer)
    }

    @Test
    fun aRefusedChangeOnEdition1AndOneNobodyAnsweredAreTold() {
        fun change(of: CIRISApiClient = client) = runBlocking { of.updateAccordSettings(consentGiven = false, traceLevel = null, edition = NodeEdition.EDITION_1) }
        answer(403, """{"detail":"Insufficient permissions"}""")
        change().let { assertFalse(it.success); assertFalse(it.noAnswer); assertEquals(403, it.refusal?.status); assertNull(it.captureRefusal) }
        answer(503, "")
        assertTrue(change().noAnswer)
        assertTrue(change(nobody).noAnswer)
        assertEquals(List(2) { "PUT /v1/my-data/accord-settings" }, asked.toList())
    }
}
