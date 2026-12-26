package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientAddDeviceOwner
import ai.ciris.mobile.shared.api.NodeRefusal
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Adding a device, on the wire** (CSD-093 and CSD-094, CIRISServer `e06b8e71`).
 *
 * The real client against a real socket shaped as `src/add_device.rs` answers: the new device's loopback calls
 * with no bearer, the refusal body `{error, reason_id}`, the bare 404 that is a failed read, the one-time
 * session pickup, and the approving device's owner routes WITH its bearer.
 */
class AddDeviceWireTest {

    private class Seen(val method: String, val path: String, val body: String, val auth: String?)

    private class Node(val routes: MutableMap<String, () -> Pair<Int, String>>) {
        val seen: MutableList<Seen> = CopyOnWriteArrayList()
        val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val body = ex.requestBody.use { it.readBytes().decodeToString() }
                seen += Seen(ex.requestMethod, ex.requestURI.rawPath, body, ex.requestHeaders.getFirst("Authorization"))
                // Unrouted is axum's bare 404: empty body, no id.
                val (status, out) = routes["${ex.requestMethod} ${ex.requestURI.rawPath}"]?.invoke() ?: (404 to "")
                val bytes = out.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) } else ex.close()
            }
            start()
        }
        val url get() = "http://127.0.0.1:${server.address.port}"
    }

    private var savedLocal = CIRISApiClient.LOCAL_NODE_URL

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedLocal = CIRISApiClient.LOCAL_NODE_URL
    }

    private val made = mutableListOf<androidx.lifecycle.ViewModel>()

    @AfterTest fun tearDown() {
        stopViewModels(made)
        CIRISApiClient.setLocalNodeUrl(savedLocal)
        Dispatchers.resetMain()
    }

    private fun refusal(id: String, english: String) = """{"error":"$english","reason_id":"$id"}"""

    @Test
    fun theRequestCarriesTheCodeLabelAndClassWithNoBearerAndReadsTheDigitsAndWords() = runBlocking {
        // csd-case: CSD-093 send=done
        // csd-case: CSD-093 join.phase=dialling
        val node = Node(mutableMapOf(
            "POST /v1/setup/add-device" to {
                202 to """{"state":"dialling","person":"eric-moore-v1","owner_node":"ciris-node-a","via":"mesh","session_pickup":"pickup-held-in-memory"}"""
            },
        ))
        try {
            val api = CIRISApiClient(node.url, null)
            val p = api.addDeviceStartSix("a-contact-code", "S23 Phone", "phone", node.url)
            assertEquals("dialling", p.state)
            assertEquals("eric-moore-v1", p.person)
            assertEquals("pickup-held-in-memory", p.sessionPickup)
            assertTrue("pickup-held" !in p.toString(), "the pickup is never printed")
            val call = node.seen.single()
            assertEquals("/v1/setup/add-device", call.path)
            val body = Json.parseToJsonElement(call.body) as JsonObject
            assertEquals("a-contact-code", body["code"]?.jsonPrimitive?.content)
            assertEquals("S23 Phone", body["label"]?.jsonPrimitive?.content)
            assertEquals("phone", body["device_class"]?.jsonPrimitive?.content)
            assertNull(call.auth, "first run: no session to send")
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun eachRefusalArrivesAsItsReasonIdAndABareStatusHasNone() = runBlocking {
        // csd-case: CSD-093 send=refused
        for ((status, id) in listOf(400 to "add_device.malformed_code", 409 to "add_device.join_in_flight", 503 to "add_device.no_transport")) {
            val node = Node(mutableMapOf("POST /v1/setup/add-device" to { status to refusal(id, "english") }))
            try {
                val e = assertFailsWith<NodeRefusal> { CIRISApiClient(node.url, null).addDeviceStartSix("c", null, "laptop", node.url) }
                assertEquals(id, e.reasonId)
                assertEquals(status, e.statusCode)
            } finally {
                node.server.stop(0)
            }
        }
        val bare = Node(mutableMapOf())
        try {
            val e = assertFailsWith<NodeRefusal> { CIRISApiClient(bare.url, null).addDeviceStatus(bare.url) }
            assertNull(e.reasonId, "a bare 404 names nothing: a failed read")
        } finally {
            bare.server.stop(0)
        }
    }

    @Test
    fun theSessionIsCollectedOnceWithThePickupAndNoBearer() = runBlocking {
        // The collect is Apply's owner-session item on the add-a-device path (CSD-147 `session`, after `run_join`);
        // CSD-093's section no longer holds it, and this wire test does not drive Apply, so it claims no case.
        val node = Node(mutableMapOf(
            "POST /v1/setup/add-device/session" to {
                200 to """{"access_token":"tok-owner","token_type":"Bearer","expires_in":86400,"role":"SYSTEM_ADMIN","user_id":"wa-root-1"}"""
            },
        ))
        try {
            val g = CIRISApiClient(node.url, null).collectAddDeviceSession("pickup-held-in-memory", node.url)
            assertEquals("tok-owner", g.accessToken)
            val call = node.seen.single()
            assertEquals("pickup-held-in-memory", ((Json.parseToJsonElement(call.body) as JsonObject)["pickup"])?.jsonPrimitive?.content)
            assertNull(call.auth)
            node.routes["POST /v1/setup/add-device/session"] = { 404 to refusal("add_device.session_collected", "taken") }
            val e = assertFailsWith<NodeRefusal> { CIRISApiClient(node.url, null).collectAddDeviceSession("pickup-held-in-memory", node.url) }
            assertEquals("add_device.session_collected", e.reasonId)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun cancelIsADeleteOnTheSameRoute() = runBlocking {
        // csd-case: CSD-093 cancel_join=done
        val node = Node(mutableMapOf("DELETE /v1/setup/add-device" to { 200 to """{"state":"cancelled","reason_id":"add_device.cancelled"}""" }))
        try {
            val p = CIRISApiClient(node.url, null).addDeviceCancel(node.url)
            assertEquals("cancelled", p.state)
        } finally {
            node.server.stop(0)
        }
    }

    @Test
    fun theApprovingDevicesCallsCarryItsOwnerSession() = runBlocking {
        // csd-case: CSD-094 open_window=done
        // csd-case: CSD-094 approve=done
        // csd-case: CSD-094 deny=refused
        val node = Node(mutableMapOf(
            "POST /v1/self/add-device" to { 200 to """{"open":true,"window_secs":600,"code":"code-held-in-memory","qr_payload":"qr-held-in-memory","person":"eric-moore-v1"}""" },
            "GET /v1/self/add-device" to {
                200 to """{"open":true,"window_secs_left":590,"requests":[{"link":7,"digits":"482913","words":["amber","otter","lantern"],"shown_secs_ago":12,"state":"held"}]}"""
            },
            "POST /v1/self/add-device/7/confirm" to { 200 to """{"confirmed":true,"link":7,"digits":"482913"}""" },
            "POST /v1/self/add-device/7/deny" to { 404 to refusal("add_device.request_unknown", "no such code") },
        ))
        try {
            val api = CIRISApiClient(node.url, null)
            api.setAccessToken("tok-owner", from = api.baseUrl)
            val vm = ApproveDeviceViewModel(ClientAddDeviceOwner(api) { node.url }).also { made += it }

            vm.open()
            withContext(Dispatchers.Default) { withTimeout(10_000) { vm.state.first { it.loaded && it.requests.isNotEmpty() } } }
            val row = vm.state.value.requests.single()
            assertEquals("482913", row.digits)
            assertEquals("code-held-in-memory", vm.state.value.contactCode)

            vm.askApprove(row)
            vm.confirm()
            withContext(Dispatchers.Default) { withTimeout(10_000) { vm.state.first { it.outcome is DeviceRequestOutcome.Confirmed } } }

            vm.deny(row)
            val s = withContext(Dispatchers.Default) { withTimeout(10_000) { vm.state.first { it.refusal != null } } }
            assertEquals("add_device.request_unknown", s.refusal?.reasonId)

            val owned = node.seen.filter { it.path.startsWith("/v1/self/add-device") }
            assertTrue(owned.isNotEmpty())
            assertTrue(owned.all { it.auth == "Bearer tok-owner" }, "every owner route carries the owner session")
            assertEquals("{}", node.seen.first { it.path.endsWith("/confirm") }.body)
        } finally {
            node.server.stop(0)
        }
    }

    /** The age on record is read with the person's own session, from the device the confirm goes to (CC 3.2, CIRISClient#684). */
    @Test
    fun theConfirmReadsTheApproversAgeFirstAndUnderEighteenSendsNothing() = runBlocking {
        for ((band, sent) in listOf("adult" to 1, "unknown" to 1, "16_17" to 0)) {
            val node = Node(mutableMapOf(
                "GET /v1/self/add-device" to {
                    200 to """{"open":true,"window_secs_left":300,"requests":[{"link":9,"digits":"111222","words":["a","b"],"shown_secs_ago":5,"state":"held"}]}"""
                },
                "GET /v1/self/age" to { 200 to """{"band":"$band"}""" },
                "POST /v1/self/add-device/9/confirm" to { 200 to """{"confirmed":true,"link":9,"digits":"111222"}""" },
            ))
            try {
                val api = CIRISApiClient(node.url, null)
                api.setAccessToken("tok-owner", from = api.baseUrl)
                val vm = ApproveDeviceViewModel(ClientAddDeviceOwner(api) { node.url }).also { made += it }
                vm.refreshNow()
                vm.askApprove(vm.state.value.requests.single())
                vm.confirm()
                val s = withContext(Dispatchers.Default) {
                    withTimeout(10_000) { vm.state.first { it.working == null && (it.outcome != null || it.refusal != null) } }
                }
                assertEquals(if (sent == 1) null else ApproveDeviceViewModel.ADULT_REQUIRED, s.refusal?.reasonId, band)
                val calls = node.seen.map { "${it.method} ${it.path} ${it.auth}" }
                assertEquals("GET /v1/self/age Bearer tok-owner", calls[1], "$band: asked before anything is sent, with the session: $calls")
                assertEquals(sent, calls.count { it.startsWith("POST ") }, "$band: $calls")
            } finally {
                node.server.stop(0)
            }
        }
    }

    @Test
    fun afterANodeSwitchTheConfirmGoesToTheNewNode() = runBlocking {
        // A URL captured at construction sent a confirm to the PREVIOUS node while the card showed the new one.
        fun owner() = Node(mutableMapOf(
            "GET /v1/self/add-device" to {
                200 to """{"open":true,"window_secs_left":300,"requests":[{"link":9,"digits":"111222","words":["a","b"],"shown_secs_ago":5,"state":"held"}]}"""
            },
            "POST /v1/self/add-device/9/confirm" to { 200 to """{"confirmed":true,"link":9,"digits":"111222"}""" },
        ))
        val first = owner()
        val second = owner()
        try {
            val api = CIRISApiClient(first.url, null)
            api.setAccessToken("tok-owner", from = api.baseUrl)
            var active = first.url
            val vm = ApproveDeviceViewModel(ClientAddDeviceOwner(api) { active }).also { made += it }
            vm.refreshNow()
            assertEquals(1, first.seen.size)

            active = second.url
            vm.refreshNow()
            vm.askApprove(vm.state.value.requests.single())
            vm.confirm()
            withContext(Dispatchers.Default) { withTimeout(10_000) { vm.state.first { it.outcome != null } } }

            assertTrue(second.seen.any { it.path == "/v1/self/add-device/9/confirm" }, "confirmed on the node the card shows")
            assertTrue(first.seen.none { it.path.endsWith("/confirm") }, "nothing reaches the previous node")
        } finally {
            first.server.stop(0)
            second.server.stop(0)
        }
    }
}
