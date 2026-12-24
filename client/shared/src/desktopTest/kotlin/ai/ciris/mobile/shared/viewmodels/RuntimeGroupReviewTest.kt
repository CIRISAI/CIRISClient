package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.parseConfigListBody
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.RuntimeActNote
import ai.ciris.mobile.shared.ui.screens.RuntimeData
import ai.ciris.mobile.shared.ui.screens.RuntimeRead
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The runtime group review (CSD-002, 011, 012, 023, 024, 025, 029, 031).
 *
 * Driven against a REAL socket serving the shapes CIRISAgent main and
 * CIRISServer origin/main actually send, because every defect here lived in
 * the gap between the wire and the mapper: a step point read from a field the
 * step route never sends, a node's bare config map read as a missing envelope,
 * a WARN the agent spells WARNING, agent routes asked of a bare node.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RuntimeGroupReviewTest {

    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest
    fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest
    fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    data class Seen(val method: String, val path: String, val query: String?, val body: String)

    /** Serves "METHOD /path" (or "/path") → status to body; records every request. */
    private class Stub(routes: Map<String, Pair<Int, String>>, fallback: Pair<Int, String> = 404 to "{}") {
        val seen: MutableList<Seen> = Collections.synchronizedList(mutableListOf())
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val body = ex.requestBody.readBytes().decodeToString()
                val path = ex.requestURI.path
                seen += Seen(ex.requestMethod, path, ex.requestURI.query, body)
                val (status, out) = routes["${ex.requestMethod} $path"] ?: routes[path] ?: fallback
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
        fun client() = CIRISApiClient(url)
        fun paths() = synchronized(seen) { seen.map { it.path } }
    }

    private fun using(stub: Stub, block: suspend (CIRISApiClient) -> Unit) {
        try { runBlocking { block(stub.client()) } } finally { stub.server.stop(0) }
    }

    private suspend fun awaitThat(what: String, condition: () -> Boolean) {
        try { withTimeout(15_000) { while (!condition()) delay(20) } } catch (e: Exception) { fail("timed out waiting for: $what") }
    }

    private val health = """{"data":{"status":"healthy","cognitive_state":"work"}}"""

    // ── Runtime (CSD-024) ────────────────────────────────────────────────────

    private val paused = 200 to """{"data":{"success":true,"message":"ok","processor_state":"paused","cognitive_state":"WORK","queue_depth":2}}"""

    private suspend fun runtimeRead(vm: RuntimeViewModel) =
        awaitThat("the runtime read") { !vm.runtimeData.value.loading && vm.runtimeData.value.read != RuntimeRead.Idle }

    @Test
    fun runtime_step_reads_the_step_route_shape() = using(Stub(mapOf(
        "POST /v1/system/runtime/state" to paused,
        "POST /v1/system/runtime/step" to (200 to """{"data":{"success":true,"message":"Processed","processor_state":"paused",
            "cognitive_state":"WORK","queue_depth":2,"step_point":"perform_dmas","processing_time_ms":412.7,"tokens_used":null}}"""),
    ))) { client ->
        val vm = RuntimeViewModel(client).also { made += it }
        vm.refresh()
        runtimeRead(vm)
        vm.singleStep()
        runtimeRead(vm)
        assertNull(vm.runtimeData.value.actNote)
        assertEquals("PERFORM_DMAS", vm.runtimeData.value.steps?.point, "the step point the pipeline card marks")
        assertEquals(412L, vm.runtimeData.value.steps?.timeMs)
    }

    @Test
    fun runtime_a_resume_the_agent_declined_is_not_reported_done() = using(Stub(mapOf(
        "POST /v1/system/runtime/state" to paused,
        "POST /v1/system/runtime/resume" to (200 to """{"data":{"success":false,"message":"Not paused","processor_state":"unknown"}}"""),
    ))) { client ->
        val vm = RuntimeViewModel(client).also { made += it }
        vm.refresh()
        runtimeRead(vm)
        vm.resumeRuntime()
        runtimeRead(vm)
        assertIs<RuntimeActNote.Declined>(vm.runtimeData.value.actNote, "a declined resume is said")
        assertEquals(true, (vm.runtimeData.value.read as RuntimeRead.Answered).paused)
    }

    @Test
    fun runtime_claims_nothing_before_the_agent_says_it() {
        val vm = RuntimeViewModel(CIRISApiClient("http://127.0.0.1:9")).also { made += it }
        assertEquals(RuntimeData(), vm.runtimeData.value)
        assertEquals(RuntimeRead.Idle, vm.runtimeData.value.read)
    }

    /** Both at once said "you may not" over "couldn't be read". */
    @Test
    fun runtime_a_403_is_a_refusal_and_a_read_that_fails_after_it_is_a_failed_read() {
        val routes = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, String>>()
        routes["POST /v1/system/runtime/state"] = 403 to """{"detail":"Insufficient permissions. Requires admin role or higher."}"""
        using(Stub(routes)) { client ->
            val vm = RuntimeViewModel(client).also { made += it }
            vm.refresh()
            runtimeRead(vm)
            assertEquals(RuntimeRead.Forbidden, vm.runtimeData.value.read)
            routes["POST /v1/system/runtime/state"] = 500 to "{}"
            vm.refresh()
            runtimeRead(vm)
            assertIs<RuntimeRead.NotRead>(vm.runtimeData.value.read)
        }
    }

    // ── System (CSD-025) ─────────────────────────────────────────────────────

    @Test
    fun system_on_a_bare_node_asks_no_agent_route_and_claims_no_state() {
        val stub = Stub(mapOf("/v1/system/health" to (200 to """{"data":{"status":"healthy"}}""")))
        using(stub) { client ->
            val vm = SystemViewModel(client).also { made += it }
            vm.loadSystemData()
            awaitThat("health read") { vm.systemData.value.health != null }
            delay(300)
            val asked = stub.paths()
            assertFalse(asked.any { it.startsWith("/v1/telemetry") || it.startsWith("/v1/agent") || it.startsWith("/v1/system/runtime") },
                "a bare node was asked agent routes: $asked")
            assertFalse(vm.systemData.value.agentAttached)
            assertNull(vm.systemData.value.cognitiveState, "no defaulted WORK")
        }
    }

    @Test
    fun system_with_an_agent_a_failed_channels_read_is_not_no_channels() {
        val stub = Stub(mapOf(
            "/v1/system/health" to (200 to health),
            "/v1/agent/channels" to (500 to """{"detail":"boom"}"""),
        ))
        using(stub) { client ->
            val vm = SystemViewModel(client).also { made += it }
            vm.setAgentAttached(true)
            vm.loadSystemData()
            awaitThat("agent half read") { vm.systemData.value.agentAttached && vm.systemData.value.health != null }
            assertNotNull(vm.systemData.value.channelsFailure, "a 500 drew as an empty channel list")
            assertNotNull(vm.systemData.value.agentReadFailure, "telemetry 404 must be said, not drawn as zeros")
            assertEquals("WORK", vm.systemData.value.cognitiveState)
        }
    }

    // ── Sessions (CSD-011) ───────────────────────────────────────────────────

    @Test
    fun sessions_a_403_says_admin_only() = using(Stub(mapOf(
        "POST /v1/system/state/transition" to (403 to """{"detail":"Insufficient permissions."}"""),
    ))) { client ->
        val vm = SessionsViewModel(client).also { made += it }
        vm.initiateSession("DREAM")
        awaitThat("transition settled") { vm.errorMessage.value != null }
        assertEquals(LocalizationHelper.getString("mobile.sessions_error_forbidden"), vm.errorMessage.value)
    }

    @Test
    fun sessions_an_accepted_request_is_not_written_as_an_arrival() = using(Stub(mapOf(
        "POST /v1/system/state/transition" to (200 to """{"data":{"success":true,"message":"ok","current_state":"dream","previous_state":"work"}}"""),
        "/v1/system/health" to (200 to health),
    ))) { client ->
        val vm = SessionsViewModel(client).also { made += it }
        vm.initiateSession("DREAM")
        awaitThat("re-read") { vm.currentState.value.state != null }
        assertEquals("WORK", vm.currentState.value.state, "the reading is the health read, not the request's echo")
    }

    @Test
    fun sessions_setup_is_not_a_state_you_return_to_work_from() = using(Stub(mapOf(
        "/v1/system/health" to (200 to """{"data":{"status":"healthy","cognitive_state":"setup"}}"""),
    ))) { client ->
        val vm = SessionsViewModel(client).also { made += it }
        vm.refresh()
        awaitThat("read") { vm.currentState.value.state != null }
        assertFalse(vm.canReturnToWork())
    }

    // ── Scheduler (CSD-012) ──────────────────────────────────────────────────

    @Test
    fun scheduler_a_multi_line_prompt_is_valid_json() {
        val stub = Stub(mapOf("POST /v1/scheduler/tasks" to (200 to
            """{"data":{"task_id":"t1","name":"n","goal_description":"g","status":"PENDING","trigger_prompt":"p","created_at":"2026-09-27T00:00:00Z"}}""")))
        using(stub) { client ->
            runCatching { client.createScheduledTask("n", "g", "line one\nline \\two", deferUntil = "2026-10-01T00:00:00Z") }
            val body = stub.seen.single { it.method == "POST" }.body
            val parsed = Json.parseToJsonElement(body).jsonObject
            assertEquals("line one\nline \\two", parsed["trigger_prompt"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun scheduler_reads_the_quarantined_count() = using(Stub(mapOf(
        "/v1/scheduler/stats" to (200 to """{"data":{"tasks_pending":1,"tasks_dead_lettered":3}}"""),
    ))) { client ->
        assertEquals(3, client.getSchedulerStats().tasksDeadLettered)
    }

    // ── Config / Transport (CSD-023 / CSD-031) ───────────────────────────────

    private val nodeConfigMap = """{"net.radio.enabled":{"key":"net.radio.enabled","value":true,"version":2,"updated_by":"owner","scope":"local"},
        "net.radio.frequency_hz":{"key":"net.radio.frequency_hz","value":915000000,"version":1,"updated_by":"owner","scope":"local"}}"""

    @Test
    fun config_reads_the_nodes_bare_map() {
        val list = parseConfigListBody(nodeConfigMap)
        assertEquals(listOf("net.radio.enabled", "net.radio.frequency_hz"), list.configs.map { it.key })
        assertEquals("915000000", list.configs[1].displayValue)
    }

    @Test
    fun config_a_put_the_node_accepted_is_not_a_failure() = using(Stub(mapOf(
        "PUT /v1/config/net.radio.serial_port" to (200 to """{"key":"net.radio.serial_port","value":"/dev/ttyUSB0","version":3,"updated_by":"owner","scope":"local"}"""),
    ))) { client ->
        val item = client.updateConfig("net.radio.serial_port", "/dev/ttyUSB0", "r")
        assertEquals("/dev/ttyUSB0", item.displayValue)
    }

    @Test
    fun transport_writes_typed_values_at_the_node_and_reads_them_back() {
        val node = Stub(mapOf("GET /v1/config" to (200 to nodeConfigMap)), fallback = 200 to """{"key":"k","value":null}""")
        val agent = Stub(emptyMap(), fallback = 500 to "{}")
        try {
            runBlocking {
                val vm = TransportViewModel(agent.client(), nodeUrl = { node.url }).also { made += it }
                vm.loadRadioConfig()
                awaitThat("read back") { vm.state.value.radioConfigRead }
                assertTrue(vm.state.value.radioEnabled)
                assertEquals("915000000", vm.state.value.frequencyHz)
                vm.applyRadioConfig()
                awaitThat("saved") { vm.state.value.successMessage != null || vm.state.value.error != null }
                assertNull(vm.state.value.error)
                val puts = synchronized(node.seen) { node.seen.filter { it.method == "PUT" } }
                assertEquals(7, puts.size, "every key reached the node")
                val enabled = Json.parseToJsonElement(puts.single { it.path.endsWith("net.radio.enabled") }.body).jsonObject["value"]
                assertEquals(JsonPrimitive(true), enabled, "a boolean, not \"true\"")
                val freq = Json.parseToJsonElement(puts.single { it.path.endsWith("frequency_hz") }.body).jsonObject["value"] as JsonPrimitive
                assertFalse(freq.isString, "an integer, not a string")
                assertTrue(agent.seen.isEmpty(), "radio keys went to the agent: ${agent.paths()}")
            }
        } finally {
            node.server.stop(0); agent.server.stop(0)
        }
    }

    @Test
    fun config_reads_writes_and_deletes_at_the_node_never_the_agent() {
        val node = Stub(mapOf("GET /v1/config" to (200 to nodeConfigMap)), fallback = 200 to """{"key":"k","value":null}""")
        val agent = Stub(emptyMap(), fallback = 500 to "{}")
        try {
            runBlocking {
                val vm = ConfigViewModel(agent.client(), nodeUrl = { node.url }).also { made += it }
                vm.startPolling()
                awaitThat("read") { !vm.configData.value.loading }
                assertNull(vm.configData.value.readFailure)
                vm.updateConfig("net.radio.enabled", "false")
                awaitThat("saved") { !vm.configData.value.loading }
                assertNull(vm.configData.value.writeNote)
                vm.deleteConfig("net.radio.frequency_hz")
                awaitThat("deleted") { !vm.configData.value.loading }
                assertNull(vm.configData.value.writeNote)
                val methods = synchronized(node.seen) { node.seen.map { it.method }.toSet() }
                assertEquals(setOf("GET", "PUT", "DELETE"), methods, "the node saw the read, the write and the delete")
                assertTrue(agent.seen.isEmpty(), "This node › Config reached the agent: ${agent.paths()}")
            }
        } finally {
            node.server.stop(0); agent.server.stop(0)
        }
    }

    /** Until the re-read has answered, the page says that it is loading: the list from before is not what is set now. */
    @Test
    fun config_a_save_is_over_once_the_settings_were_read_again() {
        val answers = java.util.concurrent.Semaphore(1)
        val routes = object : java.util.concurrent.ConcurrentHashMap<String, Pair<Int, String>>(mapOf("GET /v1/config" to (200 to nodeConfigMap))) {
            override fun get(key: String): Pair<Int, String>? {
                if (key == "GET /v1/config") answers.tryAcquire(10, java.util.concurrent.TimeUnit.SECONDS)
                return super.get(key)
            }
        }
        val stub = Stub(routes, fallback = 200 to """{"key":"k","value":null}""")
        try {
            runBlocking {
                val vm = ConfigViewModel(stub.client(), nodeUrl = { stub.url }).also { made += it }
                vm.startPolling()
                awaitThat("the first read") { !vm.configData.value.loading && vm.configData.value.sections?.isNotEmpty() == true }
                vm.updateConfig("net.radio.enabled", "false")
                awaitThat("the save is answered") { !vm.configData.value.writing }
                delay(300)
                assertTrue(vm.configData.value.reading, "the re-read is still out")
                assertNull(vm.configData.value.sections, "and the list from before is gone")
                answers.release()
                awaitThat("the re-read") { !vm.configData.value.loading }
                assertNull(vm.configData.value.readFailure)
            }
        } finally { stub.server.stop(0) }
    }

    // ── Consent (CSD-054) ────────────────────────────────────────────────────

    /** Between "changed" and the new record the page still draws the old one, so it goes on saying that it is loading. */
    @Test
    fun consent_a_change_of_stream_is_over_once_the_record_was_read_again() {
        val stub = Stub(emptyMap(), fallback = 200 to """{"user_id":"u","stream":"temporary","categories":[],"granted_at":"2026-12-24T00:00:00Z","expires_at":null,"last_modified":"2026-12-24T00:00:00Z","impact_score":0.0,"attribution_count":0}""")
        try {
            runBlocking {
                val second = kotlinx.coroutines.CompletableDeferred<ai.ciris.mobile.shared.ui.screens.ConsentScreenData>()
                var reads = 0
                val vm = ConsentViewModel(stub.client(), readRecord = {
                    reads += 1
                    if (reads == 1) ai.ciris.mobile.shared.ui.screens.ConsentScreenData(hasConsent = true, currentStream = "anonymous") else second.await()
                }).also { made += it }
                vm.loadConsentData()
                awaitThat("the first read") { !vm.isLoading.value && vm.consentData.value.currentStream == "anonymous" }
                vm.changeStream("temporary")
                awaitThat("the change is said") { vm.successMessage.value != null && reads == 2 }
                delay(300)
                assertTrue(vm.isLoading.value, "the re-read is still out, over the record from before")
                assertEquals("anonymous", vm.consentData.value.currentStream)
                second.complete(ai.ciris.mobile.shared.ui.screens.ConsentScreenData(hasConsent = true, currentStream = "temporary"))
                awaitThat("the re-read") { !vm.isLoading.value }
                assertEquals("temporary", vm.consentData.value.currentStream)
                assertNull(vm.error.value)
            }
        } finally { stub.server.stop(0) }
    }

    // ── Environment (CSD-002) ────────────────────────────────────────────────

    @Test
    fun environment_a_failed_items_read_is_not_no_items_and_a_bare_node_is_not_asked_for_enrichment() {
        val stub = Stub(mapOf("POST /v1/memory/query" to (500 to """{"error":"boom"}""")))
        using(stub) { client ->
            val vm = EnvironmentInfoViewModel(client).also { made += it }
            vm.startPolling()
            awaitThat("load settled") { !vm.state.value.isLoading && stub.paths().isNotEmpty() && vm.state.value.itemsFailure != null }
            assertIs<ReadFailure.Failed>(vm.state.value.itemsFailure)
            assertFalse(vm.state.value.agentAttached)
            assertFalse(stub.paths().any { it.contains("context-enrichment") }, "a bare node was asked for enrichment")
        }
    }

    // ── Logs (CSD-029) ───────────────────────────────────────────────────────

    @Test
    fun logs_warn_asks_both_spellings() {
        // A level is a minimum now (CIRISClient#477), and both hosts still match one exactly: a
        // route that may be either host is asked for both spellings of a warning, and what is above it.
        val either = ai.ciris.mobile.shared.models.capability.NodeEdition.UNKNOWN
        val brain = ai.ciris.mobile.shared.api.LogsRoute.BRAIN
        assertEquals(listOf<String?>("WARNING", "WARN", "ERROR", "CRITICAL"), ai.ciris.mobile.shared.api.wireLevelsAtOrAbove("WARN", brain, either))
        assertEquals(listOf<String?>("ERROR", "CRITICAL"), ai.ciris.mobile.shared.api.wireLevelsAtOrAbove("ERROR", brain, either))
        assertEquals(listOf<String?>(null), ai.ciris.mobile.shared.api.wireLevelsAtOrAbove(null, brain, either))
    }
}
