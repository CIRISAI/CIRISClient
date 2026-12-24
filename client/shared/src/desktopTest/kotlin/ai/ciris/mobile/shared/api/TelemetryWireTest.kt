package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.AuthType
import ai.ciris.mobile.shared.models.ExportDestinationUpdate
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **What telemetry sends and what it makes of the answer** (CSD-030), with the real client against a real socket that
 * answers as the AI assistant 3.1.1 does.
 */
class TelemetryWireTest {

    private var status = 200
    private var body = ""
    private var asked = ""
    private var sent = ""
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            asked = "${ex.requestMethod} ${ex.requestURI.path}"
            sent = ex.requestBody.use { it.readBytes().decodeToString() }
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            ex.responseBody.use { if (bytes.isNotEmpty()) it.write(bytes) }
        }
        start()
    }
    private val client = CIRISApiClient("http://127.0.0.1:${server.address.port}", "tok")

    @AfterTest
    fun stop() = server.stop(0)

    private val stored = """{"data":{"id":"d1","name":"Office","endpoint":"https://otlp.example.net/v1","format":"otlp","signals":["metrics"],"auth_type":"none","auth_value":null,"interval_seconds":60,"enabled":true}}"""
    private fun sentJson(): JsonObject = Json.parseToJsonElement(sent).jsonObject

    /** The AI assistant changes only the members it is sent: a null that is left out leaves the old credential in use. */
    @Test
    fun an_edit_to_no_credential_names_it_as_null() = runBlocking {
        body = stored
        client.updateExportDestination("d1", ExportDestinationUpdate(name = "Office", authType = AuthType.NONE), clearCredential = true)
        assertEquals("PUT /v1/telemetry/export/destinations/d1", asked)
        assertEquals(JsonNull, sentJson()["auth_value"], sent)
        // The switch names nothing but itself, and a credential left blank on an edit is left as it is stored.
        client.updateExportDestination("d1", ExportDestinationUpdate(enabled = true))
        assertEquals(setOf("enabled"), sentJson().keys, sent)
        client.updateExportDestination("d1", ExportDestinationUpdate(name = "Office", authType = AuthType.BEARER))
        assertFalse("auth_value" in sentJson(), sent)
    }

    @Test
    fun a_no_to_a_delete_or_a_test_is_thrown_as_a_no() = runBlocking {
        status = 403; body = """{"detail":"Insufficient permissions. Requires ADMIN role or higher."}"""
        assertEquals(403, assertFailsWith<AnsweredError> { client.deleteExportDestination("d1") }.status)
        assertEquals(403, assertFailsWith<AnsweredError> { client.testExportDestination("d1") }.status)
        status = 200; body = """{"data":{"success":false,"status_code":503,"message":"Server returned 503","latency_ms":12.0}}"""
        val answer = client.testExportDestination("d1")
        assertFalse(answer.success, "what the endpoint did is an answer, and no refusal")
        assertEquals("Server returned 503", answer.message)
    }

    /** A 422 repeats what it was sent: the credential in it must not reach the log a person hands on. */
    @Test
    fun a_refused_save_does_not_write_the_credential_to_the_log() = runBlocking {
        val secret = "not-a-real-token-4711"
        status = 422; body = """{"detail":[{"loc":["body"],"msg":"wrong","input":{"auth_value":"$secret"}}]}"""
        DebugLogBuffer.clear()
        assertEquals(422, assertFailsWith<AnsweredError> {
            client.updateExportDestination("d1", ExportDestinationUpdate(authType = AuthType.BEARER, authValue = secret))
        }.status)
        assertTrue(DebugLogBuffer.entries.value.isNotEmpty(), "the client writes a log")
        assertFalse(DebugLogBuffer.entries.value.any { secret in it.message }, "the credential is in the log")
    }

    /** A figure the overview does not carry is not a zero, and one it carries is read, tokens and disk too. */
    // csd-case: CSD-030 overview.answer=read
    // csd-case: CSD-025 telemetry.answer=read
    @Test
    fun the_overview_is_read_member_by_member() = runBlocking {
        body = """{"data":{"uptime_seconds":3700.5,"cognitive_state":"WORK","healthy_services":21,"degraded_services":2,"cpu_percent":0.0,"memory_mb":412.7,"disk_used_mb":2150.0,"tokens_24h":184203,"errors_24h":0,"cost_last_hour_cents":1.5}}"""
        val seen = client.getTelemetry().data
        assertEquals(listOf<Any?>(21, 23, 0.0, 412.7, 2150.0, 184203.0, 0), listOf(seen.services_online, seen.services_total, seen.cpu_percent, seen.memory_mb, seen.disk_used_mb, seen.tokens_24h, seen.errors_24h))
        assertNull(seen.messages_processed_24h, "not sent, so not 0")
        assertNull(seen.tasks_completed_24h)
        // The AI assistant's word for a state it could not read is no state.
        body = """{"data":{"cognitive_state":"UNKNOWN","healthy_services":0}}"""
        val little = client.getTelemetry().data
        assertNull(little.cognitive_state)
        assertNull(little.services_total, "half a count is none")
        assertNull(little.uptime_seconds)
    }
}
