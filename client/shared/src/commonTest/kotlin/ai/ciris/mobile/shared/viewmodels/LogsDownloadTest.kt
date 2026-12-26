package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LogsDownload
import ai.ciris.mobile.shared.api.LogsDownloadApi
import ai.ciris.mobile.shared.api.dispositionFileName
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** System Logs' Download (CIRISClient#249; CIRISAgent 2.17.0 GET /v1/telemetry/logs/download). */
class LogsDownloadTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private class Agent(val answer: LogsDownload) : LogsDownloadApi {
        var asked = 0
        override suspend fun download(tailKib: Int): LogsDownload { asked++; return answer }
    }

    /** The two log reads, recorded. The node's own route answers [nodeLines], or refuses when null. */
    private class Reads(
        val nodeLines: List<String>? = listOf("node line"),
        val no: Exception = ai.ciris.mobile.shared.api.NodeRefusal.fromBody(401, """{"reason_id":"auth.owner_gate.missing_bearer"}"""),
    ) : ai.ciris.mobile.shared.api.LogsReadApi {
        val asked = mutableListOf<String>()
        private fun data(lines: List<String>) = ai.ciris.mobile.shared.api.SystemLogsData(
            lines.map { ai.ciris.mobile.shared.api.SystemLogApiData("2026-12-09T08:12:01Z", "INFO", "svc", it) }, lines.size, false,
        )
        override suspend fun brainLogs(level: String?, service: String?, limit: Int): ai.ciris.mobile.shared.api.SystemLogsData {
            asked += "brain"; throw RuntimeException("API error: HTTP 502")
        }
        override suspend fun nodeLogs(level: String?, service: String?, limit: Int): ai.ciris.mobile.shared.api.SystemLogsData {
            asked += "node"; return data(nodeLines ?: throw no)
        }
    }

    private val saved = mutableListOf<Triple<String, String, Int>>()
    private val written = mutableListOf<String>()
    private fun vm(
        agent: Agent,
        writes: Boolean = true,
        reads: Reads = Reads(),
        edition: ai.ciris.mobile.shared.models.capability.NodeEdition = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN,
    ) = LogsViewModel(
        CIRISApiClient("http://127.0.0.1:9", "tok"), agent,
        save = { n, t, b -> saved += Triple(n, t, b.size); written += b.decodeToString(); if (writes) "Downloads/$n" else null },
        localBundle = { why -> "local.txt" to "logs download failed: $why" },
        reads = reads,
        edition = { edition },
        redact = { it.replace("sekrit", "<redacted>") },
    ).also { made += it }

    @Test fun a_zip_is_saved_where_the_person_can_find_it() {
        val zip = LogsDownload.Got(ByteArray(10), "ciris-logs-20261026T120000Z.zip", 5)
        val vm = vm(Agent(zip)); vm.downloadLogs()
        assertEquals(LogsDownloadState.Saved("Downloads/ciris-logs-20261026T120000Z.zip", 5), vm.download.value)
        assertEquals(listOf(Triple("ciris-logs-20261026T120000Z.zip", "application/zip", 10)), saved)
    }

    @Test fun a_zip_that_cannot_be_written_says_nothing_was_written() {
        val vm = vm(Agent(LogsDownload.Got(ByteArray(3), "l.zip", 1)), writes = false); vm.downloadLogs()
        assertEquals(LogsDownloadState.NotWritten("l.zip"), vm.download.value)
    }

    // CIRISClient#477: Download always ends with a file where one can be written. An agent that is
    // too old, or asked by someone who is not the owner, still leaves this device's own logs.
    @Test fun an_agent_before_2_17_is_too_old_not_a_failure_and_this_devices_logs_are_saved() {
        val vm = vm(Agent(LogsDownload.AgentTooOld)); vm.downloadLogs()
        assertEquals(LogsDownloadState.SavedLocal("Downloads/local.txt", null, LocalCause.AGENT_TOO_OLD), vm.download.value)
        assertEquals(listOf("local.txt"), saved.map { it.first })
        val none = vm(Agent(LogsDownload.AgentTooOld), writes = false); none.downloadLogs()
        assertEquals(LogsDownloadState.AgentTooOld, none.download.value)
    }

    @Test fun not_the_owner_and_other_failures_are_said() {
        val a = vm(Agent(LogsDownload.NotOwner("Insufficient permissions."))); a.downloadLogs()
        assertEquals(LogsDownloadState.SavedLocal("Downloads/local.txt", null, LocalCause.NOT_OWNER), a.download.value)
        val c = vm(Agent(LogsDownload.NotOwner(null)), writes = false); c.downloadLogs()
        assertEquals(LogsDownloadState.NotOwner, c.download.value)
        // Nothing can be written, so the failure is all there is to say.
        val b = vm(Agent(LogsDownload.Failed(500, null)), writes = false); b.downloadLogs()
        assertEquals(LogsDownloadState.Failed("HTTP 500"), b.download.value)
    }

    /** On the web nothing can be written, so the page's line is all there is: a sentence, not the technical line meant for the file. */
    @Test fun a_silent_assistant_is_said_in_words_where_nothing_can_be_written() {
        val words = ai.ciris.mobile.shared.localization.LocalizationHelper.getString("proxy.agent_not_answering").trimEnd('.')
        listOf(LogsDownload.AgentNotAnswering, LogsDownload.Failed(0, "ConnectException: refused")).forEach { answer ->
            val vm = vm(Agent(answer), writes = false); vm.downloadLogs()
            assertEquals(LogsDownloadState.Failed(words), vm.download.value)
        }
    }

    // CIRISClient#374: the zip is the only way logs leave a release build, so a
    // 502 from the agent still hands over what this device holds itself.
    @Test fun a_failed_download_still_saves_this_devices_own_logs_naming_the_failure() {
        val vm = vm(Agent(LogsDownload.Failed(502, null))); vm.downloadLogs()
        // The screen says the agent's files did not come and why; it no longer reads as the zip having saved.
        assertEquals(LogsDownloadState.SavedLocal("Downloads/local.txt", "HTTP 502"), vm.download.value)
        assertEquals(listOf(Triple("local.txt", "text/plain", "logs download failed: HTTP 502".length)), saved)
    }

    // The field report: the node is up and answers 502 for an agent that is not answering. On a 0.6
    // node the node's own logs have a route that does not pass through the agent, so they go in the file.
    @Test fun when_the_node_answers_for_a_silent_agent_the_file_names_it_and_carries_the_nodes_own_logs() {
        val reads = Reads(nodeLines = listOf("reverse proxy upstream refused", "token=sekrit"))
        val vm = vm(Agent(LogsDownload.AgentNotAnswering), reads = reads, edition = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2)
        vm.downloadLogs()
        assertEquals(LogsDownloadState.SavedLocal("Downloads/local.txt", null), vm.download.value)
        val file = written.single()
        assertTrue(file.startsWith("logs download failed: " + LogsViewModel.WHY_AGENT_NOT_ANSWERING), file)
        assertTrue("== node logs (GET /v1/node/telemetry/logs) ==" in file)
        assertTrue("svc: reverse proxy upstream refused" in file)
        assertTrue("sekrit" !in file, "the node's lines are redacted like the rest of the bundle")
        assertEquals(listOf("node"), reads.asked)
    }

    @Test fun a_node_that_refuses_its_own_logs_is_said_in_the_file_and_the_file_is_still_written() {
        val vm = vm(Agent(LogsDownload.AgentNotAnswering), reads = Reads(nodeLines = null), edition = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2)
        vm.downloadLogs()
        assertEquals(LogsDownloadState.SavedLocal("Downloads/local.txt", null), vm.download.value)
        assertTrue("not read: HTTP 401 auth.owner_gate.missing_bearer" in written.single(), written.single())
    }

    /** The same no as the client throws it since CIRISClient#699. */
    @Test fun the_file_names_the_status_of_a_no_whichever_way_it_comes() {
        val no = ai.ciris.mobile.shared.api.AnsweredError.of("API error: HTTP 401", 401, """{"reason_id":"auth.owner_gate.missing_bearer"}""", carriedSession = false)
        val vm = vm(Agent(LogsDownload.AgentNotAnswering), reads = Reads(nodeLines = null, no = no), edition = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2)
        vm.downloadLogs()
        assertTrue("not read: HTTP 401 auth.owner_gate.missing_bearer" in written.single(), written.single())
    }

    @Test fun an_earlier_node_is_not_asked_for_a_route_it_does_not_serve() {
        val reads = Reads()
        val vm = vm(Agent(LogsDownload.AgentNotAnswering), reads = reads, edition = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_1)
        vm.downloadLogs()
        assertEquals(LogsDownloadState.SavedLocal("Downloads/local.txt", null), vm.download.value)
        assertTrue(reads.asked.isEmpty())
    }

    // The Node source asked the agent's route for the node's logs, so a silent agent hid a running
    // node's logs (#374). There is no source to choose now (#477): the device's own route is always
    // asked, and a silent agent hides nothing of it.
    @Test fun a_silent_agent_does_not_hide_the_devices_own_lines() {
        val reads = Reads(nodeLines = listOf("node is fine"))
        val vm = vm(Agent(LogsDownload.AgentNotAnswering), reads = reads, edition = ai.ciris.mobile.shared.models.capability.NodeEdition.EDITION_2)
        vm.refresh()
        assertEquals(listOf("node", "brain"), reads.asked)
        assertEquals(listOf("node is fine"), vm.state.value.logs.map { it.message })
        assertEquals(setOf(ai.ciris.mobile.shared.api.LogOrigin.AGENT), vm.state.value.unread)
        assertNull(vm.state.value.error)
    }

    @Test fun the_nodes_gateway_502_is_told_from_one_with_words() {
        assertTrue(ai.ciris.mobile.shared.api.isNodeGatewayRefusal(502, "upstream http://127.0.0.1:8080/v1/telemetry/logs: error"))
        assertTrue(!ai.ciris.mobile.shared.api.isNodeGatewayRefusal(502, """{"detail":"The folded node did not answer"}"""))
        assertTrue(!ai.ciris.mobile.shared.api.isNodeGatewayRefusal(500, "upstream x"))
    }

    // CIRISServer#1055: since 0.7.7 the same 502 is a refusal with an id. The old plain text no longer comes, so an
    // app that knew only that drew the node's English and the cause "the assistant refused".
    @Test fun the_nodes_502_since_0_7_7_is_known_by_its_id() {
        val silent = """{"error":"The AI assistant on this device isn't answering right now.","reason_id":"proxy.agent_not_answering"}"""
        val notPassed = """{"error":"The AI assistant answered, but this device couldn't pass the answer on.","reason_id":"proxy.agent_answer_not_passed"}"""
        assertTrue(ai.ciris.mobile.shared.api.isNodeGatewayRefusal(502, silent))
        assertTrue(!ai.ciris.mobile.shared.api.isNodeGatewayRefusal(502, notPassed), "that assistant did answer")
        assertTrue(!ai.ciris.mobile.shared.api.isNodeGatewayRefusal(503, silent))
    }

    @Test fun the_file_name_comes_from_content_disposition_and_never_carries_a_path() {
        assertEquals("ciris-logs-20261026T120000Z.zip", dispositionFileName("""attachment; filename="ciris-logs-20261026T120000Z.zip""""))
        assertEquals("evil.zip", dispositionFileName("""attachment; filename="../../evil.zip""""))
        assertNull(dispositionFileName(null))
        assertNull(dispositionFileName("attachment"))
    }
}
