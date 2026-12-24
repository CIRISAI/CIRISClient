package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.models.federation.FederationIdentity
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.PageRead
import ai.ciris.mobile.shared.viewmodels.RadioApply
import ai.ciris.mobile.shared.viewmodels.TransportScreenState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** **What Transport draws** (CSD-031), in the words a person reads: the real page, the real English bundle. */
class TransportScreenDrawnTest {
    private var page: DevicePageOnScreen? = null

    private fun counted(total: Int?, canonical: Int?, standing: String?) =
        FederationIdentity("a1b2c3d4", "0.7.8", total, canonical, listOf("blob", "stream"), standing)

    private val read = TransportScreenState(
        identity = PageRead.Ok(counted(14, 3, "measured")),
        saved = PageRead.Ok(Unit), radioEnabled = false, serialPort = "", frequencyHz = "915000000", bandwidthHz = "125000",
        spreadingFactor = "8", codingRate = "5", txPowerDbm = "17",
    )

    private fun <T> drawn(
        state: TransportScreenState, nodeMode: Boolean = true, onRefresh: () -> Unit = {}, onApply: () -> Unit = {}, until: () -> Boolean = { true },
        words: LocalizationManager = FirstRunKit.english, width: Int = 420, height: Int = 1800, textScale: Float = 1f, look: () -> T,
    ): T = DevicePageOnScreen(words, width, height, textScale) {
        TransportScreen(
            state = state, onRefresh = onRefresh, onEnabledChange = {}, onSerialPortChange = {}, onFrequencyChange = {},
            onBandwidthChange = {}, onSpreadingFactorChange = {}, onCodingRateChange = {}, onTxPowerChange = {},
            onApply = onApply, isNodeMode = nodeMode,
        )
    }.use {
        page = it
        it.await("the line that comes after a moment", until)
        look()
    }

    private fun text(tag: String): String? = page!![tag]
    private fun shown(tag: String): Boolean = tag in page!!
    private val form = listOf("toggle_radio_enabled", "input_radio_serial_port", "input_radio_frequency", "input_radio_bandwidth",
        "input_radio_spreading_factor", "input_radio_coding_rate", "input_radio_tx_power", "btn_radio_apply")

    @Test
    fun before_anything_was_asked_the_page_guesses_at_nothing() = drawn(TransportScreenState()) {
        assertEquals("idle", text("state_transport_facts"))
        assertEquals("idle", text("state_transport_saved"))
        listOf("row_transport_address", "row_transport_peers", "transport_error", "transport_loading").forEach { assertFalse(shown(it), it) }
        form.forEach { assertFalse(shown(it), "$it before this device said what is saved") }
        assertTrue(shown("txt_transport_desktop_only"))
    }

    @Test
    fun while_the_reads_are_out_only_that_is_drawn() = drawn(TransportScreenState(identity = PageRead.Loading, saved = PageRead.Loading)) {
        assertEquals("loading", text("state_transport_facts"))
        assertTrue(shown("transport_loading"))
        assertEquals("loading", text("state_transport_saved"))
        assertTrue(shown("state_transport_saved__loading"))
        form.forEach { assertFalse(shown(it), it) }
    }

    @Test
    fun a_failed_read_says_so_and_a_refused_one_says_why() = drawn(TransportScreenState(
        identity = PageRead.Failed(ReadFailure.Failed("HTTP 404")), saved = PageRead.Failed(ReadFailure.Refused("config.node_unowned")),
    )) {
        assertEquals("error", text("state_transport_facts"))
        assertTrue(shown("transport_error"))
        assertFalse(shown("transport_not_on_this_node"), "every device reports its transports")
        assertEquals("refused", text("state_transport_saved"))
        assertTrue(shown("state_transport_saved__refused"))
        form.forEach { assertFalse(shown(it), it) }
    }

    @Test
    fun a_failed_read_of_the_saved_values_is_drawn_in_its_own_block() =
        drawn(read.copy(saved = PageRead.Failed(ReadFailure.Failed("HTTP 503")))) {
            assertEquals("error", text("state_transport_saved"))
            assertTrue(shown("transport_saved_error"))
            form.forEach { assertFalse(shown(it), it) }
        }

    @Test
    fun the_facts_are_the_ones_this_device_sent() {
        drawn(read) {
            assertEquals("populated", text("state_transport_facts"))
            assertEquals("a1b2c3d4", text("row_transport_address"))
            assertEquals("14 (3 canonical)", text("row_transport_peers"))
            assertEquals("blob, stream", text("row_transport_capabilities"))
        }
        drawn(read.copy(identity = PageRead.Ok(counted(0, 0, "mesh_not_running")))) {
            assertEquals(NOT_READ, text("row_transport_peers"), "a mesh that is not running has counted nobody")
            assertEquals("populated", text("state_transport_facts"))
            assertFalse(shown("state_transport_facts__empty"))
        }
        drawn(read.copy(identity = PageRead.Ok(counted(5, 0, "store_unavailable")))) { assertEquals(NOT_READ, text("row_transport_peers")) }
        drawn(read.copy(identity = PageRead.Ok(counted(null, null, null)))) {
            assertFalse(shown("row_transport_peers"), "the counts were not sent, so there is no row and no zero")
            assertEquals("a1b2c3d4", text("row_transport_address"))
        }
        drawn(read.copy(identity = PageRead.Ok(FederationIdentity(null, "0.7.8")))) {
            assertEquals(NOT_READ, text("row_transport_address"))
            assertEquals(NOT_READ, text("row_transport_capabilities"))
        }
    }

    @Test
    fun on_a_small_phone_in_large_text_refresh_is_there_and_a_value_is_not_broken_into_letters() = drawn(
        read.copy(identity = PageRead.Ok(FederationIdentity("ciris-node-4a19c2f07b6d4e21a5", "0.7.8", 14, 3, listOf("sas", "fetch_content", "reticulum"), "measured"))),
        words = DevicePageOnScreen.german, width = 360, height = 2600, textScale = 1.6f,
    ) {
        for (tag in listOf("btn_transport_refresh", "row_transport_address", "row_transport_capabilities")) {
            val seen = page!!.box(tag)
            assertTrue(seen.w > 100 && seen.h <= 100, "$tag: $seen")
        }
    }

    @Test
    fun nobody_reachable_yet_is_said_beside_the_address() = drawn(read.copy(identity = PageRead.Ok(counted(0, 0, "measured")))) {
        assertEquals("empty", text("state_transport_facts"))
        assertEquals("Nobody reachable yet", text("state_transport_facts__empty"))
        assertEquals("a1b2c3d4", text("row_transport_address"))
        assertEquals("0 (0 canonical)", text("row_transport_peers"), "a counted zero is a number")
    }

    @Test
    fun the_form_is_drawn_once_this_device_said_what_is_saved() {
        var applied = 0
        drawn(read, onApply = { applied++ }) {
            assertEquals("populated", text("state_transport_saved"))
            form.forEach { assertTrue(shown(it), it) }
            assertFalse(shown("txt_transport_empty_kept"))
            assertTrue(TestAutomation.triggerClick("btn_radio_apply"))
        }
        assertEquals(1, applied)
        drawn(read.copy(frequencyHz = "")) {
            assertEquals("A number left empty isn't saved. This device keeps the value it already uses.", text("txt_transport_empty_kept"))
        }
    }

    @Test
    fun an_apply_that_is_out_holds_the_button_and_says_why() {
        var applied = 0; var asked = 0
        drawn(read.copy(isSaving = true), onApply = { applied++ }, onRefresh = { asked++ }, until = { shown("btn_radio_apply__reason") }) {
            assertEquals("Saving...", text("btn_radio_apply__reason"))
            assertFalse(TestAutomation.triggerClick("btn_radio_apply"), "off is off for a test too")
            assertTrue(TestAutomation.triggerClick("btn_transport_refresh"), "a refresh is never off")
        }
        assertEquals(0, applied)
        assertEquals(1, asked)
    }

    @Test
    fun what_an_apply_came_to_is_one_line() {
        val lines = listOf("txt_transport_apply_saved", "transport_save_error", "txt_transport_apply_unknown")
        val says = mapOf(
            RadioApply.None to null,
            RadioApply.Saved to ("txt_transport_apply_saved" to "The radio settings are saved on this device."),
            RadioApply.Refused("config.delegation_denied") to ("transport_save_error" to "The owner has not allowed this sign-in to change settings."),
            RadioApply.Unknown to ("txt_transport_apply_unknown" to "It isn't known what was saved. The saved settings are read again."),
        )
        for ((apply, line) in says) drawn(read.copy(apply = apply)) {
            assertEquals(listOfNotNull(line?.first), lines.filter { shown(it) }, "$apply")
            line?.let { (tag, words) -> assertEquals(words, text(tag)) }
        }
    }

    @Test
    fun the_line_with_an_ai_assistant_says_whose_settings_these_are() {
        drawn(read, nodeMode = false) {
            assertEquals("These radio settings are this device's, not the AI assistant's.", text("txt_transport_agent_hint"))
        }
        drawn(read, nodeMode = true) { assertFalse(shown("txt_transport_agent_hint")) }
    }
}
