package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.factsState
import ai.ciris.mobile.shared.ui.screens.savedState
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** **Transport against a real socket** (CSD-031): its two reads, its Apply, and what a second visit still knows. */
@OptIn(ExperimentalCoroutinesApi::class)
class TransportWireTest {
    private val made = mutableListOf<ViewModel>()
    private val wire = DevicePagesWire()
    private val savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        LocalizationHelper.setManager(FirstRunKit.english)
        CIRISApiClient.setLocalNodeUrl(wire.url)
        wire.answers[IDENTITY] = 200 to identity("first-key", total = 14, canonical = 3)
        wire.answers[CONFIG] = 200 to SAVED
        KEYS.forEach { wire.answers["PUT /v1/config/$it"] = 200 to """{"key":"$it","value":null}""" }
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        wire.close()
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun page() = TransportViewModel(CIRISApiClient(wire.url, "tok")).also { made += it }

    private suspend fun TransportViewModel.settled() = awaitThat("both reads") {
        state.value.identity.let { it is PageRead.Ok || it is PageRead.Failed } && state.value.saved.let { it is PageRead.Ok || it is PageRead.Failed }
    }

    private fun puts() = synchronized(wire.asked) { wire.asked.filter { it.method == "PUT" }.map { it.path.substringAfterLast('/') } }

    // csd-case: CSD-031 identity=ok
    // csd-case: CSD-031 radio=ok
    // csd-case: CSD-031 radio.answer=listed
    @Test
    fun the_page_asks_both_reads_and_the_form_is_what_this_device_has_saved() = runBlocking {
        val vm = page()
        assertEquals("idle", factsState(vm.state.value.identity))
        assertEquals("idle", savedState(vm.state.value.saved))
        vm.startPolling()
        vm.settled()
        val st = vm.state.value
        assertEquals("first-key", st.identity.answer?.signerKeyId)
        assertTrue(st.mayApply)
        assertTrue(st.radioEnabled)
        assertEquals("915000000", st.frequencyHz)
        assertEquals("", st.bandwidthHz, "a value nobody saved is an empty field, not a made-up number")
        assertTrue(st.hasEmptyNumber)
    }

    // csd-case: CSD-031 identity=failed
    @Test
    fun a_missing_route_and_a_broken_one_are_both_a_failed_read() = runBlocking {
        for (status in listOf(404, 500)) {
            wire.answers[IDENTITY] = status to ""
            val vm = page()
            vm.loadTransports()
            awaitThat("the read ends") { vm.state.value.identity is PageRead.Failed }
            assertIs<ReadFailure.Failed>(vm.state.value.identity.failure, "$status: every device serves this route")
            assertEquals("error", factsState(vm.state.value.identity))
        }
    }

    // csd-case: CSD-031 radio.answer=refused
    // csd-case: CSD-031 radio=failed
    @Test
    fun a_refused_and_a_failed_read_of_the_saved_values_leave_no_form_to_apply() = runBlocking {
        val vm = page()
        wire.answers[CONFIG] = 403 to """{"error":"unowned","reason_id":"config.node_unowned"}"""
        vm.loadRadioConfig()
        awaitThat("the refusal") { vm.state.value.saved is PageRead.Failed }
        assertEquals("config.node_unowned", assertIs<ReadFailure.Refused>(vm.state.value.saved.failure).textKey)
        assertEquals("refused", savedState(vm.state.value.saved))
        vm.applyRadioConfig()
        for ((status, body) in listOf(503 to """{"error":"x","reason_id":"config.store_unavailable"}""", 404 to "", 500 to "")) {
            wire.answers[CONFIG] = status to body
            vm.loadRadioConfig()
            awaitThat("the failure") { vm.state.value.saved.failure is ReadFailure.Failed }
            assertEquals("error", savedState(vm.state.value.saved), "$status")
            assertFalse(vm.state.value.mayApply)
            vm.applyRadioConfig()
        }
        delay(200)
        assertEquals(emptyList(), puts(), "nothing is written over values nobody read")
    }

    // csd-case: CSD-031 apply=done
    @Test
    fun an_apply_writes_every_value_once_and_the_switch_last() = runBlocking {
        wire.answers[CONFIG] = 200 to SAVED_FULL
        val vm = page()
        vm.startPolling()
        vm.settled()
        val latch = wire.hold("PUT /v1/config/net.radio.serial_port")
        vm.applyRadioConfig()
        vm.applyRadioConfig()
        assertTrue(vm.state.value.isSaving)
        latch.countDown()
        awaitThat("saved") { vm.state.value.apply != RadioApply.None }
        assertEquals(RadioApply.Saved, vm.state.value.apply)
        assertFalse(vm.state.value.isSaving)
        assertEquals(KEYS, puts(), "each value once, and the radio is switched on with nothing left to write")
    }

    @Test
    fun a_number_left_empty_is_not_written_and_the_form_shows_the_one_this_device_kept() = runBlocking {
        wire.answers[CONFIG] = 200 to SAVED_FULL
        val vm = page()
        vm.startPolling()
        vm.settled()
        vm.updateFrequencyHz("")
        vm.applyRadioConfig()
        awaitThat("saved, and the values again") { wire.count(CONFIG) == 2 && vm.state.value.apply == RadioApply.Saved && vm.state.value.mayApply }
        assertEquals(KEYS - "net.radio.frequency_hz", puts())
        assertEquals("915000000", vm.state.value.frequencyHz)
    }

    // csd-case: CSD-031 apply=refused
    @Test
    fun a_no_part_way_says_why_and_shows_what_this_device_holds() = runBlocking {
        wire.answers[CONFIG] = 200 to SAVED_FULL
        val vm = page()
        vm.startPolling()
        vm.settled()
        vm.updateFrequencyHz("868000000")
        vm.updateEnabled(false)
        wire.answers["PUT /v1/config/net.radio.bandwidth_hz"] =
            403 to """{"error":"delegation_denied","denied_by":"grant","verb":"config:write","goal":"g","detail":"raw words"}"""
        vm.applyRadioConfig()
        awaitThat("the refusal, and the saved values again") { wire.count(CONFIG) == 2 && vm.state.value.apply != RadioApply.None && vm.state.value.mayApply }
        assertEquals(RadioApply.Refused("config.delegation_denied"), vm.state.value.apply)
        assertEquals("915000000", vm.state.value.frequencyHz, "the form is what this device says it holds, not what was typed")
        assertTrue(vm.state.value.radioEnabled)
        assertFalse("net.radio.enabled" in puts(), "the switch was never written")
    }

    @Test
    fun each_no_has_its_sentence() = runBlocking {
        val says = listOf(
            Triple(401, """{"error":"x","reason_id":"config.invalid_session"}""", "config.invalid_session"),
            Triple(403, """{"error":"x","reason_id":"config.not_owner"}""", "config.not_owner"),
            Triple(409, """{"error":"x","reason_id":"config.owner_row_in_force"}""", "config.owner_row_in_force"),
            Triple(401, "", RefusedText.SESSION_ENDED),
            Triple(422, """{"detail":"english"}""", "config.write_failed"),
        )
        for ((status, body, key) in says) {
            wire.answers["PUT /v1/config/net.radio.serial_port"] = status to body
            val vm = page()
            vm.loadRadioConfig()
            awaitThat("the form") { vm.state.value.mayApply }
            vm.applyRadioConfig()
            awaitThat("the answer") { vm.state.value.apply != RadioApply.None }
            assertEquals(RadioApply.Refused(key), vm.state.value.apply)
        }
    }

    // csd-case: CSD-031 apply=failed
    @Test
    fun no_answer_says_that_it_is_not_known_and_reads_the_values_again() = runBlocking {
        val vm = page()
        vm.startPolling()
        vm.settled()
        wire.answers["PUT /v1/config/net.radio.serial_port"] = 503 to """{"error":"x","reason_id":"config.store_unavailable"}"""
        vm.updateFrequencyHz("1")
        vm.applyRadioConfig()
        awaitThat("the line, and the values again") { wire.count(CONFIG) == 2 && vm.state.value.apply == RadioApply.Unknown && vm.state.value.mayApply }
        assertEquals("915000000", vm.state.value.frequencyHz)
        vm.refresh()
        assertEquals(RadioApply.None, vm.state.value.apply, "a refresh takes the line away")
    }

    @Test
    fun a_refresh_drops_the_last_answer_before_it_asks() = runBlocking {
        val vm = page()
        vm.startPolling()
        vm.settled()
        val identity = wire.hold(IDENTITY)
        val config = wire.hold(CONFIG)
        wire.answers[IDENTITY] = 500 to ""
        vm.refresh()
        assertEquals("loading", factsState(vm.state.value.identity))
        assertEquals("loading", savedState(vm.state.value.saved))
        assertNull(vm.state.value.identity.answer)
        assertFalse(vm.state.value.mayApply, "no form while this device is being asked what is saved")
        identity.countDown(); config.countDown()
        vm.settled()
        assertEquals("error", factsState(vm.state.value.identity), "a read that failed has no earlier answer to show")
        assertNull(vm.state.value.identity.answer)
    }

    /** CIRISClient#701: the second visit starts with nothing, and an answer the first one still waited for writes nothing into it. */
    @Test
    fun a_visit_starts_with_nothing_of_the_last_one() = runBlocking {
        val vm = page()
        vm.startPolling()
        vm.settled()
        vm.updateFrequencyHz("7")
        vm.applyRadioConfig()
        awaitThat("saved") { vm.state.value.apply == RadioApply.Saved }
        val old = wire.hold(IDENTITY)
        vm.refresh()
        awaitThat("the first visit's last question is out") { wire.count(IDENTITY) == 2 }
        vm.stopPolling()

        wire.answers[IDENTITY] = 200 to identity("second-key", total = 0, canonical = 0)
        val second = wire.hold(IDENTITY) // the first visit's question still waits for its own
        val config = wire.hold(CONFIG)
        vm.startPolling()
        val opened = vm.state.value
        assertEquals("loading", factsState(opened.identity), "nothing of the last visit is drawn as this one's answer")
        assertEquals("loading", savedState(opened.saved))
        assertEquals("", opened.frequencyHz, "nor what was typed then")
        assertEquals(RadioApply.None, opened.apply)
        second.countDown()
        awaitThat("this visit's identity") { vm.state.value.identity is PageRead.Ok }
        old.countDown(); config.countDown()
        vm.settled()
        delay(200)
        assertEquals("second-key", vm.state.value.identity.answer?.signerKeyId, "the late answer of the last visit changes nothing")
        assertEquals("empty", factsState(vm.state.value.identity), "peers that were counted and are none")
    }

    /** An Apply that is out when the page is left goes on: the next visit cannot send it a second time, and reads what it left. */
    @Test
    fun an_apply_that_is_still_out_survives_the_visit() = runBlocking {
        val vm = page()
        vm.startPolling()
        vm.settled()
        val latch = wire.hold("PUT /v1/config/net.radio.enabled")
        vm.applyRadioConfig()
        awaitThat("the last value is on its way") { "net.radio.enabled" in puts() }
        vm.stopPolling()
        vm.startPolling()
        vm.settled()
        assertTrue(vm.state.value.isSaving, "the button is still taken")
        vm.applyRadioConfig()
        val before = wire.count(CONFIG)
        latch.countDown()
        awaitThat("it ends, and the values are read again") { !vm.state.value.isSaving && wire.count(CONFIG) == before + 1 && vm.state.value.mayApply }
        assertEquals(1, puts().count { it == "net.radio.enabled" })
    }

    private companion object {
        const val IDENTITY = "GET /v1/federation/identity"
        const val CONFIG = "GET /v1/config"
        val KEYS = listOf("serial_port", "frequency_hz", "bandwidth_hz", "spreading_factor", "coding_rate", "tx_power_dbm", "enabled").map { "net.radio.$it" }

        fun identity(key: String, total: Int, canonical: Int) =
            """{"data":{"signer_key_id":"$key","crate_version":"0.7.8","capabilities":["blob"],"peer_count_total":$total,"peer_count_canonical":$canonical,"peer_counts_standing":"measured"}}"""
        fun entry(key: String, value: String) = """"net.radio.$key":{"key":"net.radio.$key","value":$value,"version":1,"updated_by":"owner","scope":"local"}"""
        val SAVED = "{${entry("enabled", "true")},${entry("frequency_hz", "915000000")}}"
        val SAVED_FULL = "{${entry("enabled", "true")},${entry("serial_port", "\"/dev/ttyUSB0\"")},${entry("frequency_hz", "915000000")}," +
            "${entry("bandwidth_hz", "125000")},${entry("spreading_factor", "8")},${entry("coding_rate", "5")},${entry("tx_power_dbm", "17")}}"
    }
}
