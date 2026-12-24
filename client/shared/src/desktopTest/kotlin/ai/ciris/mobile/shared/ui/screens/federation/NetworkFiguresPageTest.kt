package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.ui.screens.NOT_READ
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.BROKEN
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NOT_THE_OWNER
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NO_ROUTE
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NO_SESSION
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.answer
import ai.ciris.mobile.shared.viewmodels.federation.NetworkInterfacesViewModel
import ai.ciris.mobile.shared.viewmodels.federation.NetworkQueueViewModel
import ai.ciris.mobile.shared.viewmodels.federation.TransportStatus
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The two pages that draw this device's network figures, for each answer to the one read of them: Interfaces (CSD-048) and Queue (CSD-049). */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkFiguresPageTest {
    private lateinit var device: AskedDevice
    private val made = mutableListOf<ViewModel>()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        device = AskedDevice()
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        device.close()
        Dispatchers.resetMain()
    }

    private fun interfaces(look: NetworkPage.() -> Unit) {
        val vm = NetworkInterfacesViewModel(device.client).also { made += it }
        NetworkPage { NetworkInterfacesScreen(device.client, vm = vm) }.use { it.look() }
    }

    private fun queue(look: NetworkPage.() -> Unit) {
        val vm = NetworkQueueViewModel(device.client).also { made += it }
        NetworkPage { NetworkQueueScreen(device.client, vm = vm) }.use { it.look() }
    }

    /** What stands for a transport: its card and its figures. */
    private fun NetworkPage.transports() =
        drawn.keys.filter { it.startsWith("card_transport_") || it.startsWith("stat_federation_interfaces_") }.toSet()

    private fun NetworkPage.figures() = FIGURES.filter { has(it) }

    // csd-case: CSD-048 metrics=ok
    @Test
    fun a_transport_is_drawn_with_the_figures_the_device_sent_for_it() {
        device.answers(METRICS to PER_TRANSPORT)
        device.holds = { true }
        interfaces {
            assertEquals("loading", text(LIST))
            assertTrue(has("${LIST}__loading") && !has("empty_interfaces") && transports().isEmpty(), "${drawn.keys}")
            device.holds = { false }
            until(LIST, "populated")
            assertEquals("2.00 KB↑", text("stat_federation_interfaces_bytes_in.reticulum-tcp"))
            assertEquals("1.00 KB↓", text("stat_federation_interfaces_bytes_out.reticulum-tcp"))
            // The device sent nothing out for this one and no reach: it said neither 0 nor 0%.
            assertEquals("512 B↑", text("stat_federation_interfaces_bytes_in.ble"))
            assertEquals(listOf(NOT_READ, NOT_READ), listOf("bytes_out", "reach").map { text("stat_federation_interfaces_$it.ble") })
            assertEquals(1, device.asked("GET", METRICS), "asked once as the page opens")
        }
    }

    /** What a 0.7.8 device counts, it counts by the event's name. Each of these was drawn as a transport of that name. */
    @Test
    fun a_device_that_does_not_count_by_transport_says_so() {
        device.answers(METRICS to BY_EVENT)
        interfaces {
            until(LIST, "not_on_this_node")
            assertEquals(sentence("network.interfaces.not_counted"), text("${LIST}__not_on_this_node"))
            assertTrue(transports().isEmpty() && !has("empty_interfaces"), "${drawn.keys}")
            saysNothingOf("mesh_row")
        }
    }

    @Test
    fun a_device_that_named_no_transport_says_so() {
        device.answers(METRICS to (200 to """{"data":{"transport_bytes_in_total":{},"transport_bytes_out_total":{},"peer_reachability_ratio":{}}}"""))
        interfaces {
            until(LIST, "empty")
            assertEquals(sentence("network.interfaces.none_reported"), text("empty_interfaces"))
        }
    }

    /** The empty sentence stood there before anything was asked. */
    @Test
    fun before_the_device_was_asked_neither_page_says_anything_of_it() {
        NetworkPage { TransportList(Reading.Idle, statusOf = { TransportStatus.UNKNOWN }) }.use {
            assertEquals("idle", it.text(LIST))
            assertTrue(it.has("${LIST}__idle") && !it.has("empty_interfaces"), "${it.drawn.keys}")
        }
        NetworkPage { QueuePage(Reading.Idle, onRefresh = {}) }.use {
            assertEquals("idle" to emptyList(), it.text(SNAPSHOT) to it.figures())
            assertTrue(it.has("${SNAPSHOT}__idle"), "${it.drawn.keys}")
        }
    }

    // csd-case: CSD-048 metrics=failed
    @Test
    fun a_refresh_takes_the_transports_away_and_a_failure_does_not_bring_them_back() {
        device.answers(METRICS to PER_TRANSPORT)
        interfaces {
            until(LIST, "populated")
            device.holds = { true }
            press("btn_federation_interfaces_refresh")
            assertEquals("loading" to emptySet(), text(LIST) to transports())
            device.says = { BROKEN }
            device.holds = { false }
            until(LIST, "error")
            saysItCouldNotRead("federation_interfaces_error")
            assertTrue(transports().isEmpty() && !has("empty_interfaces"), "${drawn.keys}")
        }
    }

    // csd-case: CSD-049 snapshot=ok
    @Test
    fun the_queue_draws_the_devices_figures_and_none_where_it_sent_none() {
        device.answers(METRICS to BY_EVENT)
        device.holds = { true }
        queue {
            assertEquals("loading" to emptyList(), text(SNAPSHOT) to figures())
            assertTrue(has("${SNAPSHOT}__loading"), "${drawn.keys}")
            device.holds = { false }
            until(SNAPSHOT, "populated")
            assertEquals(listOf(NOT_READ, "3", "7", "0", "1"), FIGURES.map { text(it) }, "a depth nobody counted is not 0")
            assertEquals(1, device.asked("GET", METRICS), "asked once as the page opens")
        }
    }

    // csd-case: CSD-049 snapshot=failed
    @Test
    fun a_refresh_takes_the_queues_figures_away_and_a_failure_does_not_bring_them_back() {
        device.answers(METRICS to BY_EVENT)
        queue {
            until(SNAPSHOT, "populated")
            device.holds = { true }
            press("btn_federation_queue_refresh")
            assertEquals("loading" to emptyList(), text(SNAPSHOT) to figures())
            device.says = { BROKEN }
            device.holds = { false }
            until(SNAPSHOT, "error")
            saysItCouldNotRead("federation_queue_error")
            assertEquals(emptyList(), figures())
        }
    }

    /** Every device serves its figures itself, so a 404 there is a failure and never "it belongs to an AI assistant". */
    @Test
    fun a_404_is_a_read_that_failed_and_a_refusal_says_why() {
        for ((open, block, tags) in listOf(
            Triple(this::interfaces, LIST, "federation_interfaces"), Triple(this::queue, SNAPSHOT, "federation_queue"),
        )) {
            device.says = { NO_ROUTE }
            open {
                until(block, "error")
                saysItCouldNotRead("${tags}_error")
                assertFalse(has("${tags}_not_on_this_node"))
            }
            for ((answer, why) in listOf(NO_SESSION to "auth.not_signed_in", NOT_THE_OWNER to "auth.not_the_owner")) {
                device.says = { answer }
                open {
                    until(block, "refused")
                    assertEquals(sentence(why), text("${block}__refused"))
                }
            }
        }
    }

    /** The pages ask again by themselves every few seconds. What is drawn stays until that read has ended, whichever way. */
    @Test
    fun a_read_the_clock_asked_for_takes_nothing_away_until_it_has_ended() {
        device.answers(METRICS to PER_TRANSPORT)
        val transports = NetworkInterfacesViewModel(device.client).also { made += it }
        val queue = NetworkQueueViewModel(device.client).also { made += it }
        for ((start, read) in listOf(
            { transports.startAutoRefresh(intervalMs = 50) } to { transports.transports.value },
            { queue.startAutoRefresh(intervalMs = 50) } to { queue.metrics.value },
        )) {
            start()
            waitFor("the first answer") { read() is Reading.Answered }
            val asked = device.asked("GET", METRICS)
            device.holds = { true }
            waitFor("the clock's own read") { device.asked("GET", METRICS) > asked }
            assertTrue(read().answer() != null, "${read()}")
            device.says = { BROKEN }
            device.holds = { false }
            waitFor("the failure") { read() is Reading.NotAnswered }
            device.answers(METRICS to PER_TRANSPORT)
        }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!condition()) {
            if (System.currentTimeMillis() > end) throw AssertionError("$what never came")
            Thread.sleep(10)
        }
    }

    private companion object {
        const val METRICS = "/v1/federation/metrics"
        const val LIST = "state_federation_interfaces_list"
        const val SNAPSHOT = "state_federation_queue_snapshot"
        val FIGURES = listOf("text_queue_depth", "text_envelopes_sent", "text_envelopes_received", "text_send_failures", "text_verify_failures")

        /** Figures kept by transport, as a 0.5 device keeps them. */
        val PER_TRANSPORT = 200 to """{"data":{"envelopes_sent_total":{"announce":3},"envelopes_received_total":{"announce":7},
            "transport_bytes_in_total":{"reticulum-tcp":2048,"ble":512},"transport_bytes_out_total":{"reticulum-tcp":1024},
            "peer_reachability_ratio":{"peer-1:reticulum-tcp":0.5}}}"""

        /** Figures kept by event, as a 0.7.8 device keeps them; it does not count its queue. */
        val BY_EVENT = 200 to """{"data":{"durable_enqueued_total":{},"durable_queue_depth":null,"edge_version":"47.7.1",
            "envelopes_received_total":{"mesh_row_received":7},"envelopes_sent_total":{"mesh_row_sent":3},"mesh_started":true,
            "metrics_totals":{"mesh_load_pressure_normal":1,"mesh_row_received":7},"peer_reachability_ratio":{},
            "replication_applied_total":{},"replication_envelopes_served_total":{},"send_failures_total":{},
            "transport_bytes_in_total":{"mesh_row_received_bytes":2048},"transport_bytes_out_total":{"mesh_row_sent_bytes":1024},
            "verify_failures_total":{"mesh_row_refused":1}}}"""
    }
}
