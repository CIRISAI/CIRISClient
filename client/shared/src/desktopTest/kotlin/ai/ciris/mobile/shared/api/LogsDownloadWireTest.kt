package ai.ciris.mobile.shared.api

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The route's contract over a real socket (CIRISAgent f8cce2431, 2.17.0). */
class LogsDownloadWireTest {
    private val servers = mutableListOf<HttpServer>()
    @AfterTest fun tearDown() { servers.forEach { it.stop(0) }; runBlocking { AgentRateGovernor.resetForTests() } }

    private fun agent(status: Int, body: ByteArray, headers: Map<String, String> = emptyMap(), seen: MutableList<String>): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { ex ->
            seen += "${ex.requestMethod} ${ex.requestURI} auth=${ex.requestHeaders.getFirst("Authorization")}"
            headers.forEach { (k, v) -> ex.responseHeaders.add(k, v) }
            ex.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) ex.responseBody.use { it.write(body) } else ex.close()
        }
        s.start(); servers += s
        return "http://127.0.0.1:${s.address.port}"
    }

    @Test fun the_zip_its_name_and_count_come_back_from_the_agent_base_url() = runBlocking {
        val seen = CopyOnWriteArrayList<String>()
        val zip = byteArrayOf(0x50, 0x4b, 3, 4, 9, 9)
        val url = agent(200, zip, mapOf("Content-Type" to "application/zip",
            "Content-Disposition" to "attachment; filename=\"ciris-logs-20261026T120000Z.zip\"", "X-CIRIS-Log-Files" to "4"), seen)
        val got = assertIs<LogsDownload.Got>(CIRISApiClient(url, "sess:tok").downloadLogsZip(512))
        assertTrue(got.bytes.contentEquals(zip))
        assertEquals("ciris-logs-20261026T120000Z.zip", got.fileName)
        assertEquals(4, got.fileCount)
        assertEquals(listOf("GET /v1/telemetry/logs/download?tail_kib=512 auth=Bearer sess:tok"), seen.toList())
    }

    @Test fun a_404_is_an_agent_too_old_and_a_403_is_not_the_owner() = runBlocking {
        val seen = CopyOnWriteArrayList<String>()
        assertEquals(LogsDownload.AgentTooOld, CIRISApiClient(agent(404, """{"detail":"Not Found"}""".toByteArray(), seen = seen), "t").downloadLogsZip())
        val r = CIRISApiClient(agent(403, """{"detail":"Insufficient permissions. Requires ADMIN role or higher."}""".toByteArray(), seen = seen), "t").downloadLogsZip()
        assertEquals(LogsDownload.NotOwner("Insufficient permissions. Requires ADMIN role or higher."), r)
    }

    // CIRISClient#374 (Pixel 6, agent 3.0.2 / server 0.6.6): "HTTP 502" with no words. The agent's handler
    // has no 502; the node's reverse proxy answers it, in plain text, when the agent behind it does not
    // answer (CIRISServer src/proxy.rs gateway_err). That is told apart from a 502 the agent words itself.
    @Test fun a_502_from_the_nodes_proxy_is_the_agent_not_answering_not_a_bare_status() = runBlocking {
        val seen = CopyOnWriteArrayList<String>()
        val nodes = "upstream http://127.0.0.1:8080/v1/telemetry/logs/download?tail_kib=2048: error sending request for url"
        assertEquals(LogsDownload.AgentNotAnswering, CIRISApiClient(agent(502, nodes.toByteArray(), seen = seen), "t").downloadLogsZip())
        val agents = """{"detail":"The folded node did not answer GET /v1/setup/owned-nodes."}"""
        assertEquals(
            LogsDownload.Failed(502, "The folded node did not answer GET /v1/setup/owned-nodes."),
            CIRISApiClient(agent(502, agents.toByteArray(), seen = seen), "t").downloadLogsZip(),
        )
        assertEquals(LogsDownload.Failed(502, null), CIRISApiClient(agent(502, "<html>Bad Gateway</html>".toByteArray(), seen = seen), "t").downloadLogsZip())
    }

    // The same two answers as a 0.7.7 node words them (CIRISServer#1055, src/proxy.rs agent_not_answering and
    // agent_answer_not_passed): one is a silent agent, the other keeps its id so the app can say it in the reader's language.
    @Test fun a_0_7_7_nodes_502_is_read_by_its_id() = runBlocking {
        val seen = CopyOnWriteArrayList<String>()
        val silent = """{"error":"The AI assistant on this device isn't answering right now.","reason_id":"proxy.agent_not_answering"}"""
        assertEquals(LogsDownload.AgentNotAnswering, CIRISApiClient(agent(502, silent.toByteArray(), seen = seen), "t").downloadLogsZip())
        val words = "The AI assistant answered, but this device couldn't pass the answer on."
        val notPassed = """{"error":"$words","reason_id":"proxy.agent_answer_not_passed"}"""
        assertEquals(LogsDownload.Failed(502, words, "proxy.agent_answer_not_passed"), CIRISApiClient(agent(502, notPassed.toByteArray(), seen = seen), "t").downloadLogsZip())
    }

    // CIRISClient#699: a no without an id names the sentence every page has for it, so the download's line says why in the
    // reader's language and not "HTTP 423".
    @Test fun a_no_without_an_id_names_its_sentence() = runBlocking {
        val seen = CopyOnWriteArrayList<String>()
        val stopped = """{"detail":{"kind":"stopped_by_owner","message":"stopped","since":"2026-12-24T07:40:00Z"}}"""
        assertEquals(LogsDownload.Failed(423, null, RefusedText.STOPPED), CIRISApiClient(agent(423, stopped.toByteArray(), seen = seen), "t").downloadLogsZip())
        val ended = """{"detail":"Invalid token"}"""
        assertEquals(LogsDownload.Failed(401, "Invalid token", RefusedText.SESSION_ENDED), CIRISApiClient(agent(401, ended.toByteArray(), seen = seen), "t").downloadLogsZip())
        val broke = """{"detail":"disk"}"""
        assertEquals(LogsDownload.Failed(500, "disk"), CIRISApiClient(agent(500, broke.toByteArray(), seen = seen), "t").downloadLogsZip())
    }

    // What a line's writer sent with it (CSD-029 section 7): the useful half of an error, which the client used to drop.
    // A correlation id that is the trace's own is not said twice, nor what the audit trail repeats, nor what is empty.
    @Test fun what_a_lines_writer_sent_with_it_comes_through() = runBlocking {
        val seen = CopyOnWriteArrayList<String>()
        val context = """{"trace_id":"t-1","correlation_id":"t-1","user_id":"u-1","entity_id":null,"error_details":{"provider":"http://127.0.0.1:9","status":503},"metadata":{"description":"call failed","retry":true,"note":"","error_details":{"provider":"http://127.0.0.1:9"}}}"""
        val body = """{"data":{"logs":[{"timestamp":"2026-12-24T08:12:01Z","level":"ERROR","service":"llm_service","message":"call failed","context":$context,"trace_id":"t-1"},{"timestamp":"2026-12-24T08:12:00Z","level":"INFO","service":"ciris_node","message":"plain","context":null,"trace_id":null}],"total":2,"has_more":false},"metadata":{}}"""
        val url = agent(200, body.toByteArray(), mapOf("Content-Type" to "application/json"), seen)
        val (failed, plain) = CIRISApiClient(url, "sess:tok").getSystemLogs().logs
        assertEquals("t-1", failed.traceId)
        assertEquals(mapOf("user_id" to "u-1", "provider" to "http://127.0.0.1:9", "status" to "503", "description" to "call failed", "retry" to "true"), failed.context)
        assertEquals(null, plain.context)
        assertEquals(null, plain.traceId)
    }

    // A 0.6 node's own logs have their own route, which does not pass through the agent.
    @Test fun a_0_6_nodes_own_logs_are_read_at_the_node_route_with_the_owners_session() = runBlocking {
        val seen = CopyOnWriteArrayList<String>()
        val body = """{"data":{"logs":[{"timestamp":"2026-12-09T08:12:01Z","level":"WARN","service":"ciris_server::proxy","message":"reverse proxy","context":null,"trace_id":null}],"total":1,"has_more":false}}"""
        val url = agent(200, body.toByteArray(), mapOf("Content-Type" to "application/json"), seen)
        val got = CIRISApiClient("http://127.0.0.1:9", "sess:tok").getNodeOwnLogs(level = "WARN", limit = 50, nodeUrl = url)
        assertEquals(listOf("GET /v1/node/telemetry/logs?level=WARN&limit=50 auth=Bearer sess:tok"), seen.toList())
        assertEquals(1, got.total)
        assertEquals("ciris_server::proxy", got.logs.single().service)
        assertEquals("reverse proxy", got.logs.single().message)
    }

    @Test fun tail_kib_is_kept_inside_the_agents_bounds() = runBlocking {
        val seen = CopyOnWriteArrayList<String>()
        val url = agent(404, ByteArray(0), seen = seen)
        CIRISApiClient(url, "t").downloadLogsZip(0); CIRISApiClient(url, "t").downloadLogsZip(99_999)
        assertEquals(listOf("tail_kib=1", "tail_kib=8192"), seen.map { it.substringAfter("?").substringBefore(" ") })
    }
}
