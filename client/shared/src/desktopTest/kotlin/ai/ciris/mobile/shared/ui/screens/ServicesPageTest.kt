package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ServicesViewModel
import ai.ciris.mobile.shared.viewmodels.awaitThat
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **Services: what the AI assistant listed, and no verdict of this app's** (CSD-016). Each service has the health the AI
 * assistant gave it, a read that is out is loading and not the last answer, and every word is the person's
 * (CIRISClient#700, #701, #704).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ServicesPageTest {

    private val made = mutableListOf<ViewModel>()
    private val on get() = FirstRunKit.registered
    private fun text(tag: String): String? = on[tag]?.text

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        FirstRunKit.arm()
    }

    @AfterTest
    fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    // ── The read, on a real socket ──────────────────────────────────────────

    private val route = "/v1/system/services"
    private val two = 200 to """{"data":{"services":[{"name":"LocalGraphMemoryService","type":"graph","healthy":true,"available":true,"uptime_seconds":null,"metrics":{}},{"name":"OddOne","type":"unknown","healthy":false,"available":false,"uptime_seconds":null,"metrics":{}}],"total_services":2,"healthy_services":1,"timestamp":"2026-12-24T07:36:40Z"}}"""
    private val none = 200 to """{"data":{"services":[],"total_services":0,"healthy_services":0,"timestamp":"2026-12-24T07:36:40Z"}}"""

    private fun reading(answer: Pair<Int, String>, block: suspend (PageDevice, ServicesViewModel) -> Unit) = PageDevice(route to answer).use { device ->
        val vm = ServicesViewModel(CIRISApiClient(device.url, "tok")).also { made += it }
        runBlocking { block(device, vm) }
    }

    // csd-case: CSD-016 services=ok
    // csd-case: CSD-016 services.answer=listed
    @Test
    fun a_second_visit_starts_with_nothing_read_and_keeps_the_open_rows() = reading(two) { device, vm ->
        vm.startPolling()
        awaitThat("the first visit's list") { vm.servicesData.value.hasReading && !vm.isLoading.value }
        assertEquals(2, vm.servicesData.value.totalServices)
        vm.toggleServiceExpanded("graph_LocalGraphMemoryService_0")
        vm.stopPolling()
        device.hold = CountDownLatch(1)
        vm.startPolling()
        assertEquals(ServicesData(), vm.servicesData.value, "the last visit's list is no answer to this one")
        assertTrue(vm.isLoading.value)
        assertEquals(setOf("graph_LocalGraphMemoryService_0"), vm.expandedServiceIds.value)
    }

    @Test
    fun a_press_of_refresh_is_loading_until_its_own_answer() = reading(500 to "{}") { device, vm ->
        vm.startPolling()
        awaitThat("the failure") { vm.servicesData.value.readFailure != null && !vm.isLoading.value }
        device.routes[route] = none
        device.hold = CountDownLatch(1)
        vm.refresh()
        assertEquals(ServicesData(), vm.servicesData.value, "the last failure is not this read's")
        assertTrue(vm.isLoading.value)
        device.hold!!.countDown()
        awaitThat("the answer") { !vm.isLoading.value }
        assertTrue(vm.servicesData.value.hasReading)
        assertEquals(0, vm.servicesData.value.totalServices)
    }

    // csd-case: CSD-016 services=failed
    // csd-case: CSD-016 services.answer=refused
    // csd-case: CSD-016 services.answer=declined
    // csd-case: CSD-016 services.answer=limited
    // csd-case: CSD-016 services.answer=not_here
    @Test
    fun a_no_an_absent_route_and_a_failure_are_three_things() {
        val stopped = """{"detail":{"kind":"stopped_by_owner","message":"This agent was stopped by its owner","since":"2026-12-24T07:00:00Z"}}"""
        val tooMany = """{"detail":"Too many requests. Please wait 5 seconds before retrying.","error":"rate_limit_exceeded","retry_after":5}"""
        for ((answer, word, why) in listOf(
            Triple(423 to stopped, "refused", "notice.stop.text"),
            Triple(401 to """{"detail":"Invalid session token"}""", "refused", "auth.session_expired"),
            Triple(429 to tooMany, "refused", "mobile.state_too_many_requests"),
            Triple(404 to "", "not_on_this_node", null),
            Triple(502 to "", "error", null),
        )) reading(answer) { _, vm ->
            vm.startPolling()
            awaitThat("the answer ${answer.first}") { !vm.isLoading.value }
            val failure = vm.servicesData.value.readFailure
            assertEquals(word, failure?.stateWord(), "${answer.first}")
            assertEquals(why, (failure as? ReadFailure.Refused)?.textKey, "each no has its own sentence: ${answer.first}")
            assertFalse(vm.servicesData.value.hasReading)
        }
    }

    // ── The page, drawn ─────────────────────────────────────────────────────

    private fun drawn(data: ServicesData, loading: Boolean = false, open: Set<String> = emptySet(), look: () -> Unit) {
        on.clear()
        FirstRunKit.Scene(500, 2400, 1f) {
            FirstRunKit.Themed {
                ServicesScreen(data, isLoading = loading, expandedServiceIds = open, onRefresh = {}, onDiagnose = {}, onResetCircuitBreakers = {})
            }
        }.use { scene ->
            scene.frames(60)
            if (loading) scene.framesUntil { "btn_services_refresh__reason" in on }
            look()
        }
    }

    private val listed = ServicesData(
        totalServices = 3, healthyServices = 2, unhealthyServices = 1, hasReading = true,
        globalServices = mapOf(
            "graph" to listOf(ServiceProvider("LocalGraphMemoryService", healthy = true), ServiceProvider("GraphConfigService", healthy = true)),
            "unknown" to listOf(ServiceProvider("OddOne", healthy = false)),
            "tool" to emptyList(), "somethingNew" to emptyList(),
        ),
    )

    @Test
    fun the_overview_has_three_counts_and_no_verdict_of_this_apps() = drawn(listed) {
        assertEquals(listOf("3", "2", "1"), listOf("stat_services_total", "stat_services_healthy", "stat_services_unhealthy").map(::text))
        val said = on.values.map { it.text.orEmpty() }
        for (word in listOf("HEALTHY", "DEGRADED", "CRITICAL", "UNKNOWN", "Online", "Offline")) assertFalse(word in said, word)
        assertEquals("Healthy", text("chip_services_health.graph_LocalGraphMemoryService_0"))
        assertEquals("Unhealthy", text("chip_services_health.unknown_OddOne_0"))
    }

    @Test
    fun a_type_is_called_what_the_ai_assistant_sent() = drawn(listed) {
        assertEquals(
            listOf("Graph services", "Unknown type", "Tools", "somethingNew"),
            listOf("graph", "unknown", "tool", "somethingNew").map { text("card_services_group.$it") },
        )
    }

    @Test
    fun an_open_row_says_what_is_not_reported() = drawn(listed, open = setOf("graph_GraphConfigService_1")) {
        assertTrue("services_details_not_reported" in on, "${on.keys}")
    }

    @Test
    fun there_is_no_arrow_back() = drawn(listed) { assertFalse("btn_services_back" in on, "the shell's own arrow leaves the page") }

    @Test
    fun a_read_that_is_out_draws_a_spinner_and_says_why_refresh_is_off() = drawn(ServicesData(), loading = true) {
        assertTrue("services_loading" in on)
        assertEquals("loading", text("state_services_list"))
        assertFalse("card_services_overview" in on)
        assertEquals("Loading", text("btn_services_refresh__reason"))
    }
}
