package ai.ciris.mobile.shared.api

import ai.ciris.mobile.shared.models.ClientMode
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * WHOSE SETTINGS (CSD-023). Every route goes to the node since 0.6.16, and the node serves `/v1/config` ITSELF: this
 * device's settings, never passed on. A caller that means the AI assistant's settings reads `/v1/agent/config`, which
 * the node passes on (CIRISAgent 3.1); node-only reads the device's; an assistant before 3.1 answers 404 there and the
 * device's are read, remembered until the mode or the address changes. A write goes where its read went. The screens
 * that mean this device's settings (Config, Transport) stay on `/v1/config` whatever is attached.
 */
class ConfigSourceTest {

    /** A node with its own `/v1/config`, and the assistant's `/v1/agent/config` passed through (or a 404 from an older one). */
    private class Node(private val aliasStatus: Int = 200) {
        val seen: MutableList<String> = CopyOnWriteArrayList()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                val path = exchange.requestURI.rawPath
                seen += "${exchange.requestMethod} $path"
                val (code, body) = when {
                    // This device's own: the node's bare map, and a bare entry.
                    path == "/v1/config" ->
                        200 to """{"llm.model":{"key":"llm.model","value":"device-value","version":1,"updated_by":"node","scope":"self"}}"""
                    path.startsWith("/v1/config/") ->
                        200 to """{"key":"${path.removePrefix("/v1/config/")}","value":"device-value","version":1,"updated_by":"node","scope":"self"}"""
                    // The assistant's: its envelope, typed values, and its own 404 for a key it does not have.
                    aliasStatus != 200 && path.startsWith("/v1/agent/config") -> aliasStatus to """{"detail":"Not Found"}"""
                    path == "/v1/agent/config" ->
                        200 to """{"data":{"configs":[{"key":"llm.model","value":{"string_value":"assistant-value"},"updated_at":"2026-12-22T00:00:00Z","updated_by":"owner","is_sensitive":false}],"total":1}}"""
                    path == "/v1/agent/config/missing" -> 404 to """{"detail":"Configuration key 'missing' not found"}"""
                    path.startsWith("/v1/agent/config/") ->
                        200 to """{"data":{"key":"${path.removePrefix("/v1/agent/config/")}","value":{"string_value":"assistant-value"},"updated_at":"2026-12-22T00:00:00Z","updated_by":"owner","is_sensitive":false}}"""
                    else -> 404 to """{"detail":"Not Found"}"""
                }
                val bytes = body.toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(code, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
    }

    private val nodes = mutableListOf<Node>()
    private fun node(aliasStatus: Int = 200) = Node(aliasStatus).also { nodes += it }

    @AfterTest fun stop() = nodes.forEach { it.server.stop(0) }

    @Test
    fun withAnAssistantTheAppReadsItsSettingsNotTheDevices() = runBlocking {
        val node = node()
        val client = CIRISApiClient(node.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        assertEquals("assistant-value", client.getConfig("llm.model").displayValue, "the assistant's answer, not the device's")
        assertEquals("assistant-value", client.listAssistantConfigs().configs.single().displayValue)
        assertEquals(listOf("GET /v1/agent/config/llm.model", "GET /v1/agent/config"), node.seen)
    }

    @Test
    fun nodeOnlyReadsTheDevicesOwn() = runBlocking {
        val node = node()
        val client = CIRISApiClient(node.url, "sess:test").apply { setClientMode(ClientMode.NODE) }
        assertEquals("device-value", client.getConfig("llm.model").displayValue)
        assertEquals(listOf("GET /v1/config/llm.model"), node.seen)
    }

    @Test
    fun anAssistantBefore31AnswersFourOhFourAndTheDevicesAreReadOnceLearned() = runBlocking {
        val node = node(aliasStatus = 404)
        val client = CIRISApiClient(node.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        assertEquals("device-value", client.getConfig("llm.model").displayValue, "this device's, as before 3.1")
        assertEquals("device-value", client.getConfig("llm.model").displayValue)
        assertEquals(
            listOf("GET /v1/agent/config/llm.model", "GET /v1/agent/config", "GET /v1/config/llm.model", "GET /v1/config/llm.model"),
            node.seen,
            "the alias is asked once (and its list, to tell a missing route from a missing key), then not again",
        )
        assertEquals("/v1/config/llm.model", client.configPath(ConfigScope.ASSISTANT, "llm.model"))

        // A new mode asks again.
        client.setClientMode(ClientMode.NODE)
        client.setClientMode(ClientMode.AGENT)
        node.seen.clear()
        client.getConfig("llm.model")
        assertEquals("GET /v1/agent/config/llm.model", node.seen.first())

        // So does a new address.
        val other = node()
        client.updateBaseUrl(other.url)
        client.getConfig("llm.model")
        assertEquals("GET /v1/agent/config/llm.model", other.seen.first(), "a new node is asked again: ${other.seen}")
    }

    @Test
    fun aWriteGoesWhereItsReadWent() = runBlocking {
        // With the alias: read and write on the assistant's.
        val withAlias = node()
        val a = CIRISApiClient(withAlias.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        a.getConfig("llm.model")
        a.updateAssistantConfig("llm.model", JsonPrimitive("next"))
        assertEquals(listOf("GET /v1/agent/config/llm.model", "PUT /v1/agent/config/llm.model"), withAlias.seen)

        // Before 3.1, once the read learned it: read and write on the device's, and the alias is not asked again.
        val older = node(aliasStatus = 404)
        val b = CIRISApiClient(older.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        b.getConfig("llm.model")
        older.seen.clear()
        b.updateAssistantConfig("llm.model", JsonPrimitive("next"))
        assertEquals(listOf("PUT /v1/config/llm.model"), older.seen)

        // A write that is the first to meet the missing alias learns it the same way, and lands once.
        val fresh = node(aliasStatus = 404)
        val c = CIRISApiClient(fresh.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        c.updateAssistantConfig("llm.model", JsonPrimitive("next"))
        assertEquals(listOf("PUT /v1/agent/config/llm.model", "GET /v1/agent/config", "PUT /v1/config/llm.model"), fresh.seen)
    }

    @Test
    fun aMissingKeyOnTheAssistantIsItsAnswerNotAMissingRoute() = runBlocking {
        val node = node()
        val client = CIRISApiClient(node.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        assertFailsWith<RuntimeException> { client.getConfig("missing") }
        assertEquals(listOf("GET /v1/agent/config/missing", "GET /v1/agent/config"), node.seen)
        assertFalse(node.seen.any { it.startsWith("GET /v1/config") }, "the device's settings are not read in its place")
        assertEquals("/v1/agent/config/llm.model", client.configPath(ConfigScope.ASSISTANT, "llm.model"), "still the alias")
    }

    @Test
    fun theDevicesScreensStayOnTheDeviceWhateverIsAttached() = runBlocking {
        val node = node()
        val client = CIRISApiClient(node.url, "sess:test").apply { setClientMode(ClientMode.AGENT) }
        assertEquals("device-value", client.listConfigs().configs.single().displayValue)
        client.updateConfig("net.radio.region", JsonPrimitive("US"))
        client.deleteConfig("net.radio.region")
        assertEquals(
            listOf("GET /v1/config", "PUT /v1/config/net.radio.region", "DELETE /v1/config/net.radio.region"),
            node.seen,
        )
        assertTrue(node.seen.none { "/v1/agent/" in it })
    }

    @Test
    fun oneFunctionDecidesThePath() {
        val client = CIRISApiClient("http://127.0.0.1:1", "sess:test")
        client.setClientMode(ClientMode.AGENT)
        assertEquals("/v1/config", client.configPath(ConfigScope.DEVICE))
        assertEquals("/v1/config/a.b", client.configPath(ConfigScope.DEVICE, "a.b"))
        assertEquals("/v1/agent/config", client.configPath(ConfigScope.ASSISTANT))
        assertEquals("/v1/agent/config/a%20b", client.configPath(ConfigScope.ASSISTANT, "a b"))
        client.setClientMode(ClientMode.NODE)
        assertEquals("/v1/config/a.b", client.configPath(ConfigScope.ASSISTANT, "a.b"), "node-only has no assistant")
    }
}
