package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.graph.CellBus
import ai.ciris.mobile.shared.ui.screens.graph.SelectionKind
import ai.ciris.mobile.shared.viewmodels.InteractViewModel.SelectionDetail
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * **What a tap on the live cell says is what the AI assistant answered** (CSD-010 §3). A read that failed was drawn as
 * "No recent task completions", as no providers and as zeros, and a number the answer did not hold as 0.
 */
class InteractCellDetailTest {

    private val answers = ConcurrentHashMap<String, Pair<Int, String>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            ex.requestBody.use { it.readBytes() }
            val (status, out) = answers[ex.requestURI.path] ?: (404 to """{"detail":"Not Found"}""")
            val bytes = out.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val made = mutableListOf<ViewModel>()
    private val words = LocalizationHelper.getManager()
    private val zone = TimeZone.getDefault()

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); LocalizationHelper.setManager(FirstRunKit.english) }
    @AfterTest fun tearDown() {
        stopViewModels(made); Dispatchers.resetMain(); server.stop(0)
        LocalizationHelper.setManager(words); TimeZone.setDefault(zone)
    }

    private fun data(json: String) = 200 to """{"data":$json,"metadata":{"timestamp":"2026-12-24T08:00:00Z","request_id":"r","duration_ms":1}}"""
    private val down = 503 to """{"detail":"AI service unavailable."}"""

    /** What the panel holds once the tap on [kind] was answered. */
    private fun tapped(kind: SelectionKind): SelectionDetail = runBlocking {
        val vm = InteractViewModel(CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok")).also { made += it }
        vm.setSelection(kind)
        withContext(Dispatchers.Default) { withTimeout(20_000) { vm.selectionDetail.first { it != null && it !is SelectionDetail.Loading }!! } }
    }

    private val finishedTasks = SelectionKind.GratitudeMote(startMs = 0)

    @Test
    fun aReadThatFailedIsSaidAndNotDrawnAsNothing() {
        for ((path, kind) in listOf(
            "/v1/audit/entries" to finishedTasks,
            "/v1/system/llm/providers" to SelectionKind.BusArc(CellBus.LLM),
            "/v1/telemetry/unified" to SelectionKind.BusArc(CellBus.MEMORY),
        )) {
            answers[path] = down
            val said = tapped(kind)
            assertIs<SelectionDetail.Error>(said, "$path failed and the panel draws $said")
            assertEquals("Couldn't read this", said.summaryLine)
        }
    }

    @Test
    fun aNumberTheAssistantDidNotSendIsNotAZero() {
        // As assistant 3.1.1 sends them: a bus that is not up has no numbers of its own.
        answers["/v1/telemetry/unified"] = 200 to
            """{"services":{"memory_bus":{"healthy":true,"custom_metrics":{"messages_sent":12}},"wise_bus":{"healthy":false,"requests_handled":0,"custom_metrics":null}}}"""
        val memory = assertIs<SelectionDetail.BusArc>(tapped(SelectionKind.BusArc(CellBus.MEMORY)))
        assertEquals(12L, memory.messagesSent)
        assertNull(memory.averageLatencyMs)
        assertNull(memory.queueDepth)
        assertNull(memory.errorsLastHour)
        val wise = assertIs<SelectionDetail.BusArc>(tapped(SelectionKind.BusArc(CellBus.WISE)))
        assertEquals("WISE -degraded -0 msg" to 0L, wise.summaryLine to wise.messagesSent)
        // The answer names no tool bus.
        val tools = assertIs<SelectionDetail.BusArc>(tapped(SelectionKind.BusArc(CellBus.TOOL)))
        assertEquals(listOf(null, null, null, null), listOf(tools.messagesSent, tools.averageLatencyMs, tools.queueDepth, tools.errorsLastHour))

        answers["/v1/system/adapters/a1"] = data("""{"adapter_id":"a1","adapter_type":"api","is_running":true}""")
        assertNull(assertIs<SelectionDetail.AdapterPort>(tapped(SelectionKind.AdapterPort("a1", "api", CellBus.COMM))).messagesProcessed)
    }

    /** Without a provider the bus's own numbers are drawn, and they are read only then. */
    @Test
    fun aBusWithoutAProviderShowsItsOwnNumbers() {
        answers["/v1/system/llm/providers"] = data("""{"providers":[],"total_count":0}""")
        answers["/v1/system/llm/status"] = data("""{"distribution_strategy":"round_robin","total_requests":7,"failed_requests":2,"average_latency_ms":120.0}""")
        val bus = assertIs<SelectionDetail.BusArc>(tapped(SelectionKind.BusArc(CellBus.LLM)))
        assertEquals(emptyList(), bus.llmProviders)
        assertEquals(7L, bus.messagesSent)
        assertEquals(120.0, bus.averageLatencyMs)
        assertEquals(2, bus.errorsLastHour)
        assertNull(bus.queueDepth, "the status names no queue")
        assertEquals("LLM -—/— providers -7 req -—", bus.summaryLine, "what it left out is not a 0, and not \"All active\"")

        answers["/v1/system/llm/status"] = down
        assertIs<SelectionDetail.Error>(tapped(SelectionKind.BusArc(CellBus.LLM)))
    }

    @Test
    fun onlyAThingWithAnIdOfItsOwnIsSaidToBeGone() {
        assertEquals("What you chose isn't there any more.", tapped(SelectionKind.CytoplasmMote("n1", "LOCAL")).summaryLine)
        assertEquals("What you chose isn't there any more.", tapped(SelectionKind.AdapterPort("a9", "api", CellBus.COMM)).summaryLine)
        // Nothing went away here: this host has no such route.
        assertEquals("Couldn't read this", tapped(finishedTasks).summaryLine)
        assertEquals("Couldn't read this", tapped(SelectionKind.BusArc(CellBus.WISE)).summaryLine)
    }

    @Test
    fun aFinishedTaskIsDatedInThePersonsOwnTime() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        answers["/v1/audit/entries"] = data(
            """{"entries":[{"id":"e1","action":"handler_action_task_complete","actor":"assistant","timestamp":"2026-10-20T23:30:00+00:00",
                "context":{"description":"Water the plants"}}],"total":1,"offset":0,"limit":5}""",
        )
        val done = assertIs<SelectionDetail.Gratitude>(tapped(finishedTasks))
        assertEquals(listOf("2026-10-21 08:30 -Water the plants"), done.recentCompletions)
    }
}
