package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientCommons
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RouteNotOnThisHost
import ai.ciris.mobile.shared.models.safety.ModerationDuty
import ai.ciris.mobile.shared.ui.screens.memoryShowsEmpty
import ai.ciris.mobile.shared.ui.screens.meshPlaneState
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What was asked is what is answered, and a no is told as a no. Against a real socket. */
class AskedAndToldTest {

    private val made = mutableListOf<ViewModel>()
    private var server: HttpServer? = null

    @BeforeTest fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest fun tearDown() {
        stopViewModels(made)
        server?.stop(0)
        Dispatchers.resetMain()
        CIRISApiClient.setLocalNodeUrl(CIRISApiClient.DEFAULT_LOCAL_NODE_URL)
    }

    private fun serving(answer: (path: String, query: String) -> Pair<Int, String>): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.executor = Executors.newFixedThreadPool(4) { Thread(it).apply { isDaemon = true } }
        s.createContext("/") { ex ->
            val (status, body) = answer(ex.requestURI.path, ex.requestURI.query.orEmpty())
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            ex.responseBody.use { if (bytes.isNotEmpty()) it.write(bytes) }
        }
        s.start(); server = s
        return "http://127.0.0.1:${s.address.port}"
    }

    private suspend fun report(url: String) = CIRISApiClient(url).fileModeration(
        signerKeyId = "me", communityKeyId = "room", duty = ModerationDuty.entries.first(), allegationType = "harassment", nodeUrl = url,
    )

    @Test
    fun aRefusedReportKeepsItsReasonAndADeviceWithoutTheRouteItsStatus() {
        val refused = serving { _, _ -> 403 to """{"error":"Only a moderator may do this.","reason_id":"moderation.not_a_holder"}""" }
        val no = assertFailsWith<NodeRefusal> { runBlocking { report(refused) } }
        assertEquals("moderation.not_a_holder", no.reasonId)
        assertEquals("Only a moderator may do this.", no.detail)
        server?.stop(0)
        val absent = assertFailsWith<NodeRefusal> { runBlocking { report(serving { _, _ -> 404 to "" }) } }
        assertEquals(null to 404, absent.reasonId to absent.statusCode)
    }

    /** CSD-070 and CSD-023: an empty 404 is a server without the surface; the surface's own 404 names what it could not find. */
    @Test
    fun aSurfaceThisDeviceDoesNotHaveIsSaidAsThat() = runBlocking {
        for (absent in listOf("", """{"detail": "Not Found"}""")) {
            val url = serving { _, _ -> 404 to absent }
            CIRISApiClient.setLocalNodeUrl(url)
            val api = CIRISApiClient(url)
            assertFailsWith<RouteNotOnThisHost> { api.getCommonsStanding(cohort = "community", cohortKeyId = "room", actionId = "act") }
            val commons = CommonsViewModel(ClientCommons(api)).also { made += it }
            commons.setCohortKeyId("room"); commons.setActionId("act"); commons.readStanding()
            withTimeout(15_000) { while (commons.loading.value) delay(20) }
            assertEquals("mobile.chat_moderation_not_on_this_node", commons.error.value)
            val mesh = MeshConfigViewModel(api).also { made += it }
            mesh.refresh()
            withTimeout(15_000) { while (mesh.loading.value) delay(20) }
            assertEquals(null, mesh.readFailure.value)
            assertEquals("not_on_this_node", meshPlaneState(mesh.loading.value, mesh.readFailure.value, mesh.read.value, mesh.notServed.value))
            server?.stop(0)
        }
        val url = serving { _, _ -> 404 to """{"standing":"action_unknown","refused":false}""" }
        CIRISApiClient.setLocalNodeUrl(url)
        assertEquals("action_unknown", CIRISApiClient(url).getCommonsStanding(cohort = "community", cohortKeyId = "room", actionId = "act").standing)
    }

    /** CSD-027: a picked filter says that it asks, draws nothing of the last answer, and only the last pick's answer lands. */
    @Test
    fun aPickedFilterAsksAndOnlyTheLastPickAnswers() = runBlocking {
        fun node(id: String) = """{"id":"$id","type":"concept","scope":"local","attributes":{"created_by":"t","created_at":"2026-12-24T00:00:00Z","updated_at":"2026-12-24T00:00:00Z"},"version":1}"""
        val url = serving { path, query ->
            if (!path.endsWith("/timeline")) return@serving 500 to """{"detail":"x"}"""
            val slow = "hours=48" in query
            Thread.sleep(if (slow) 900 else 250)
            200 to """{"data":{"memories":[${node(if (slow) "of-the-first-pick" else "of-the-last-pick")}],"buckets":{},"start_time":"2026-12-23T00:00:00Z","end_time":"2026-12-24T00:00:00Z","total":1}}"""
        }
        val vm = MemoryViewModel(CIRISApiClient(url)).also { made += it }
        assertFalse(memoryShowsEmpty(vm.state.value), "nobody has asked yet")
        vm.updateFilter(vm.state.value.filter.copy(hours = 48))
        assertTrue(vm.state.value.isLoading)
        vm.updateFilter(vm.state.value.filter.copy(hours = 72))
        withTimeout(15_000) { while (vm.state.value.isLoading) delay(20) }
        assertEquals(listOf("of-the-last-pick"), vm.state.value.timelineNodes.map { it.id }, "error: ${vm.state.value.error}")
        delay(1_000)
        assertEquals(listOf("of-the-last-pick"), vm.state.value.timelineNodes.map { it.id }, "the slower answer to the first pick is not drawn")
        assertEquals(null, vm.state.value.error)
        vm.updateFilter(vm.state.value.filter.copy(hours = 48))
        assertEquals(emptyList(), vm.state.value.timelineNodes, "the memories of another question go at the press")
    }
}
