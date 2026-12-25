package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AgentRateGovernor
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.AppVisibility
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertNotNull

/** The second reader's try over a real socket and the real client: a session that ends while Logs is open, then a new one. */
@OptIn(ExperimentalCoroutinesApi::class)
class RvLogsSessionTest {
    @Test fun a_new_session_brings_the_lines_back_by_the_timer() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        AppVisibility.resetForTests()
        val asked = CopyOnWriteArrayList<String>()
        val lines = """{"data":{"logs":[{"timestamp":"2026-12-24T08:12:01Z","level":"INFO","service":"svc","message":"a line","context":null,"trace_id":null}],"total":1,"has_more":false},"metadata":{"timestamp":"2026-12-24T08:12:01Z"}}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val auth = ex.requestHeaders.getFirst("Authorization")
            asked += "${ex.requestURI.path} $auth"
            val (status, body) = if (auth == "Bearer sess:new") 200 to lines else 401 to """{"detail":"Invalid session token"}"""
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        val client = CIRISApiClient("http://127.0.0.1:${server.address.port}", "sess:old")
        val vm = LogsViewModel(client, edition = { NodeEdition.EDITION_2 }, hasAgent = { true }, canReveal = false)
        try {
            vm.startPolling()
            runBlocking { withTimeout(20_000) { vm.state.first { asked.size >= 2 && !it.isLoading } } }
            val before = asked.size
            client.setAccessToken("sess:new") // what the sign-in sheet does (CIRISApp, adoptSession)
            val came = runBlocking { withTimeoutOrNull(35_000) { vm.state.first { it.logs.isNotEmpty() } } }
            assertNotNull(came, "35 s after the new session: asked again ${asked.drop(before)}, the page's state: ${vm.state.value}")
        } finally {
            vm.stopPolling(); server.stop(0)
            runBlocking { AgentRateGovernor.resetForTests() }
            Dispatchers.resetMain()
        }
    }
}
