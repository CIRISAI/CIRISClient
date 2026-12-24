package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.InteractViewModel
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
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * **Health & Reputation: no score nobody measured** (CSD-004, CSD-044). The AI assistant's own score is not drawn as the
 * scoring service's, a read that failed leaves no number behind, and a device with no AI assistant is said to have none
 * (CIRISClient#707, #709, #711).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HealthReputationPageTest {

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

    private val route = "/v1/my-data/capacity"

    /** The two bodies the AI assistant 3.1.1 sends for `scope=both` (routes/my_data.py:1380-1451), numbers changed only. */
    private val scored = 200 to """{"success":true,"data":{"agent_name":"Ally","composite_score":0.72,"fragility_index":1.4,"category":"healthy","cached":false,"local_score":0.18,"local_category":"high_fragility","factors":{"C":{"score":0.8},"I_int":{"score":0.9},"R":{"score":0.7},"I_inc":{"score":0.6},"S":{"score":-0.35}}},"metadata":{"cached":false,"scope":"both"}}"""
    private val fallback = 200 to """{"success":true,"data":{"agent_name":"Ally","composite_score":0.18,"fragility_index":5.5,"category":"high_fragility","cached":false,"local_score":0.18,"local_category":"high_fragility","factors":{"C":{"score":0.18},"I_int":{"score":0.18},"R":{"score":0.18},"I_inc":{"score":0.18},"S":{"score":0.18}}},"metadata":{"cached":false,"scope":"local_fallback"}}"""

    private fun asking(answer: Pair<Int, String>, mode: ClientMode? = ClientMode.AGENT, block: suspend (PageDevice, InteractViewModel, CIRISApiClient) -> Unit) =
        PageDevice(route to answer).use { device ->
            val client = CIRISApiClient(device.url, "tok").also { c -> mode?.let(c::setClientMode) }
            val vm = InteractViewModel(client).also { made += it }
            runBlocking { block(device, vm, client) }
        }

    private fun InteractViewModel.settled() = capacity.value !is CapacityReading.Idle && capacity.value !is CapacityReading.Loading

    // csd-case: CSD-004 capacity=ok
    // csd-case: CSD-044 capacity=ok
    @Test
    fun the_answers_own_word_says_whose_numbers_they_are() {
        asking(scored) { _, vm, _ ->
            vm.startPolling()
            awaitThat("the reading") { vm.settled() }
            val read = assertIs<CapacityReading.Scored>(vm.capacity.value)
            assertEquals(listOf<Any?>(0.72, 1.4, "healthy", -0.35, 0.18), listOf(read.composite, read.fragilityIndex, read.category, read.s, read.localScore))
        }
        asking(fallback) { _, vm, _ ->
            vm.startPolling()
            awaitThat("the reading") { vm.settled() }
            assertEquals(CapacityReading.OwnScoreOnly(0.18), vm.capacity.value)
        }
    }

    // csd-case: CSD-004 capacity=failed
    // csd-case: CSD-044 capacity=failed
    @Test
    fun a_read_that_failed_leaves_no_number_of_this_apps() {
        for ((status, word) in listOf(500 to "error", 404 to "error", 403 to "refused")) asking(status to "{}") { _, vm, _ ->
            vm.startPolling()
            awaitThat("the answer $status") { vm.settled() }
            assertEquals(word, vm.capacity.value.stateWord(), "$status")
        }
    }

    /** The next read of the round, after one that answered: the score goes, and its category and its fragility index with it. */
    @Test
    fun a_later_read_that_failed_takes_the_held_score_away() = asking(scored) { device, vm, _ ->
        vm.startPolling()
        awaitThat("the reading") { vm.capacity.value is CapacityReading.Scored }
        device.routes[route] = 500 to "{}"
        vm.refreshCapacity()
        assertEquals("error", vm.capacity.value.stateWord())
    }

    /** A device that answers with no AI assistant is not asked, and does not warm up for ever. */
    @Test
    fun without_an_ai_assistant_nothing_is_asked_and_one_that_comes_later_is_asked_at_once() = asking(scored, mode = ClientMode.NODE) { device, vm, client ->
        vm.startPolling()
        awaitThat("the other reads") { device.asked.isNotEmpty() }
        assertEquals("idle", vm.capacity.value.stateWord())
        assertEquals(0, device.askedFor(route))
        client.setClientMode(ClientMode.AGENT)
        vm.askCapacityUnlessHeld()
        awaitThat("the reading") { vm.capacity.value is CapacityReading.Scored }
        vm.askCapacityUnlessHeld()
        assertEquals(1, device.askedFor(route), "an answer is held: the 15-minute round asks again")
    }

    /** Asked before the mode was known, answered by a device whose AI assistant was still starting. */
    @Test
    fun a_failure_from_before_the_mode_was_known_does_not_stand_for_15_minutes() = asking(404 to "{}", mode = null) { device, vm, client ->
        vm.startPolling()
        awaitThat("the answer") { vm.settled() }
        assertEquals("error", vm.capacity.value.stateWord())
        device.routes[route] = scored
        client.setClientMode(ClientMode.AGENT)
        vm.askCapacityUnlessHeld()
        awaitThat("the reading") { vm.capacity.value is CapacityReading.Scored }
    }

    @Test
    fun another_devices_score_is_not_this_ones() = asking(scored) { _, vm, client ->
        vm.startPolling()
        awaitThat("the first device's reading") { vm.capacity.value is CapacityReading.Scored }
        PageDevice(route to fallback).use { other ->
            other.hold = CountDownLatch(1)
            client.updateBaseUrl(other.url)
            vm.askCapacityUnlessHeld()
            assertEquals(CapacityReading.Loading, vm.capacity.value)
            other.hold!!.countDown()
            awaitThat("the second one's") { vm.capacity.value == CapacityReading.OwnScoreOnly(0.18) }
        }
    }

    @Test
    fun the_last_sessions_score_is_not_the_next_ones() = asking(scored) { device, vm, _ ->
        vm.startPolling()
        awaitThat("the reading") { vm.capacity.value is CapacityReading.Scored }
        vm.resetState()
        assertEquals(CapacityReading.Idle, vm.capacity.value)
        device.hold = CountDownLatch(1)
        vm.startPolling()
        assertEquals(CapacityReading.Loading, vm.capacity.value)
    }

    // ── The page, drawn ─────────────────────────────────────────────────────

    private fun drawn(reading: CapacityReading, noAssistant: Boolean = false, look: () -> Unit) {
        on.clear()
        FirstRunKit.Scene(500, 2600, 1f) { FirstRunKit.Themed { HealthReputationScreen(reading, noAssistant) } }.use { scene ->
            scene.frames(40)
            look()
        }
    }

    private val numbers = listOf("stat_health_reputation_composite", "factor_value_c", "factor_value_i_int", "factor_value_r", "factor_value_i_inc", "factor_value_s")
    private val read = CapacityReading.Scored(0.72, 1.4, "healthy", 0.8, 0.9, 0.7, 0.6, -0.35, localScore = 0.18)

    @Test
    fun the_scoring_services_reading_is_drawn_with_whose_it_is() = drawn(read) {
        assertEquals(listOf("0.72", "0.80", "0.90", "0.70", "0.60", "-0.35"), numbers.map(::text))
        assertEquals("0.18", text("stat_health_reputation_local"))
        assertEquals("Healthy", text("chip_health_reputation_category"))
        assertEquals("Scoring service and own score", text("chip_health_reputation_provenance"))
        assertTrue("txt_fragility_elevated" in on)
        assertEquals("populated", text("state_health_reputation_reading"))
        assertEquals("This is the CIRIS scoring service's reading for AI assistants built from the same template as this one.", text("federation_capacity_live"))
    }

    @Test
    fun the_fallback_draws_the_own_score_and_says_the_service_was_silent() = drawn(CapacityReading.OwnScoreOnly(0.18)) {
        assertEquals(List(6) { "—" }, numbers.map(::text))
        assertEquals("0.18", text("stat_health_reputation_local"))
        assertEquals("Own score only", text("chip_health_reputation_provenance"))
        assertFalse("chip_health_reputation_category" in on, "a category without the service's reading")
        assertFalse("txt_fragility_elevated" in on)
        assertFalse("federation_capacity_live" in on)
        assertTrue("state_health_reputation_reading__unknown" in on)
        assertEquals("unknown", text("state_health_reputation_reading"))
    }

    @Test
    fun a_read_that_failed_or_is_out_draws_dashes_and_why() {
        fun nothing(reading: CapacityReading, block: String) = drawn(reading) {
            assertEquals(List(6) { "—" }, numbers.map(::text), "$reading")
            assertEquals("—", text("stat_health_reputation_local"))
            for (tag in listOf("chip_health_reputation_category", "chip_health_reputation_provenance", "txt_fragility_elevated", "federation_capacity_live"))
                assertFalse(tag in on, "$tag at $reading")
            assertTrue(block in on, "$block of ${on.keys}")
            assertFalse(on.values.any { "500" in it.text.orEmpty() }, "a status is not for a person")
        }
        nothing(CapacityReading.Loading, "state_health_reputation_reading__loading")
        nothing(CapacityReading.NotRead(ReadFailure.Failed("HTTP 500")), "federation_capacity_error")
        nothing(CapacityReading.NotRead(ReadFailure.Refused(RefusedText.SESSION_ENDED)), "state_health_reputation_reading__refused")
    }

    @Test
    fun a_device_without_an_ai_assistant_is_told_in_one_line() = drawn(CapacityReading.Idle, noAssistant = true) {
        assertTrue("txt_health_reputation_no_assistant" in on)
        for (tag in numbers + listOf("card_capacity_composite", "state_health_reputation_reading", "chip_health_reputation_category"))
            assertFalse(tag in on, tag)
        assertTrue("btn_capacity_full_spec" in on)
    }
}
