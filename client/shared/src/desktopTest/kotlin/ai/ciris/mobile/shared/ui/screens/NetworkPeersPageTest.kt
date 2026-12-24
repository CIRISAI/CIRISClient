package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.models.ClientMode
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.screens.federation.NetworkPeersScreen
import ai.ciris.mobile.shared.ui.screens.federation.codeEnds
import ai.ciris.mobile.shared.viewmodels.DevicePagesWire
import ai.ciris.mobile.shared.viewmodels.NetworkPeersViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** **The Peers page against a real socket** (CSD-033): the list is one answer at a time, and an added peer was asked about first. */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkPeersPageTest {
    private val made = mutableSetOf<ViewModel>()
    private val wire = DevicePagesWire()
    private val savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(PageThread)
        LocalizationHelper.setManager(FirstRunKit.english)
        CIRISApiClient.setLocalNodeUrl(wire.url)
        wire.answers[PEERS] = 200 to peers(SEED, FRIEND, STRANGER)
        wire.answers[ADD] = 200 to """{"data":{"peer":$STRANGER,"was_already_present":false}}"""
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        wire.close()
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun page(
        api: CIRISApiClient = wire.client(),
        words: LocalizationManager = FirstRunKit.english,
        width: Int = 900,
        textScale: Float = 1f,
    ) = DevicePageOnScreen(words, width, height = 1600, textScale) {
        made += viewModel { NetworkPeersViewModel(api) } // the one the page then takes
        NetworkPeersScreen(apiClient = api, onNavigateBack = {}, onPeerClick = {})
    }

    private fun said(key: String) = FirstRunKit.english.getString(key)

    private val DevicePageOnScreen.rows get() = tags.filter { it.startsWith("peer_row_") }.map { it.removePrefix("peer_row_") }.toSet()
    private fun DevicePageOnScreen.list(state: String) = await("the list is $state") { this["state_network_peers_list"] == state }

    // ── the list ─────────────────────────────────────────────────────────────

    // csd-case: CSD-033 peers=ok
    @Test
    fun no_peer_is_said_to_be_missing_before_the_device_answered() {
        val answer = wire.hold(PEERS)
        page().use { page ->
            page.list("loading")
            assertTrue("state_network_peers_list__loading" in page)
            assertFalse("empty_peers" in page)
            assertFalse(page.canPress(REFRESH))
            page.await("why Refresh is off") { "${REFRESH}__reason" in page }
            answer.countDown()
            page.list("populated")
            assertEquals(setOf("seed-1", "friend-2", "stranger-3"), page.rows)
            assertFalse("empty_peers" in page)
        }
    }

    // csd-case: CSD-033 peers=failed
    @Test
    fun a_refresh_drops_the_rows_and_one_that_fails_does_not_bring_them_back() = page().use { page ->
        page.list("populated")
        wire.answers[PEERS] = 500 to """{"error":"store locked at 10.0.0.7"}"""
        val answer = wire.hold(PEERS)
        page.press(REFRESH)
        page.list("loading")
        assertEquals(emptySet(), page.rows)
        answer.countDown()
        page.list("error")
        assertEquals(emptySet(), page.rows, "the rows of an earlier answer are not this read's")
        assertFalse("10.0.0.7" in page["federation_peers_error"].orEmpty(), "the device's own words are not drawn")
        assertTrue(page.canPress(REFRESH))
    }

    @Test
    fun a_404_is_a_read_that_failed_and_a_no_is_drawn_as_a_no() {
        wire.answers[PEERS] = 404 to ""
        page().use { page ->
            page.list("error")
            assertTrue("federation_peers_error" in page)
            assertFalse("federation_peers_not_on_this_node" in page, "the device serves its own peers with or without an AI assistant")
        }
        wire.answers[PEERS] = 403 to """{"error":"peer list is owner only here"}"""
        page().use { page ->
            page.list("refused")
            assertFalse("owner only here" in page["state_network_peers_list__refused"].orEmpty(), page["state_network_peers_list__refused"])
            assertFalse("federation_peers_error" in page)
        }
    }

    @Test
    fun a_filter_draws_only_the_answer_to_its_own_question() = page().use { page ->
        page.list("populated")
        val slow = wire.hold(PEERS)
        page.press(REFRESH)
        page.await("the device has the question") { wire.count(PEERS) == 2 }
        page.press("btn_filter_trusted")
        page.list("loading")
        assertEquals(emptySet(), page.rows)
        slow.countDown()
        page.list("populated")
        assertEquals(setOf("friend-2"), page.rows)
        page.press("btn_filter_canonical")
        page.await("the shipped one alone") { page.rows == setOf("seed-1") }
    }

    @Test
    fun what_is_picked_above_leaves_out_is_not_said_to_be_missing() {
        wire.answers[PEERS] = 200 to peers(SEED)
        page().use { page ->
            page.list("populated")
            page.press("btn_filter_blocked")
            page.list("empty")
            assertEquals(said("network.peers.nothing_matches"), page["empty_peers"])
            page.press("btn_filter_all")
            page.list("populated")
            val asked = wire.count(PEERS)
            page.press("switch_show_infra")
            assertEquals("empty", page["state_network_peers_list"])
            assertEquals(said("network.peers.nothing_matches"), page["empty_peers"])
            page.press("switch_show_infra")
            assertEquals("populated", page["state_network_peers_list"])
            assertEquals(asked, wire.count(PEERS), "the switch narrows what is drawn; it asks nothing")
            wire.answers[PEERS] = 200 to peers()
            page.press(REFRESH)
            page.await("the device knows no peer") { page["empty_peers"] == said("network.peers.empty_title") }
        }
    }

    @Test
    fun every_visit_begins_at_its_first_values() = page().use { page ->
        page.list("populated")
        page.press("btn_filter_trusted")
        page.await("one row") { page.rows == setOf("friend-2") }
        page.press("switch_show_infra")
        page.press("btn_add_peer")
        page.type("input_add_peer_code", CODE)
        page.leave()
        val answer = wire.hold(PEERS)
        page.enter()
        page.list("loading")
        assertEquals(emptySet(), page.rows, "the last visit's rows are not this one's")
        assertFalse("sheet_add_peer" in page, "nor is its sheet")
        answer.countDown()
        page.list("populated")
        assertEquals(setOf("seed-1", "friend-2", "stranger-3"), page.rows, "every peer, and the shipped ones with them")
        page.press("btn_add_peer")
        page.await("the sheet, empty") { "input_add_peer_code" in page && page["input_add_peer_code"].orEmpty().isEmpty() }
    }

    // ── adding a peer ────────────────────────────────────────────────────────

    private fun DevicePageOnScreen.openWith(code: String) {
        list("populated")
        press("btn_add_peer")
        await("the sheet") { "input_add_peer_code" in this }
        type("input_add_peer_code", code)
    }

    private fun DevicePageOnScreen.add(code: String) {
        openWith(code)
        press("btn_add_peer_submit")
        await("the question") { canPress(CONFIRM) }
        press(CONFIRM)
    }

    // csd-case: CSD-033 add_peer=done
    @Test
    fun a_peer_is_added_once_and_only_after_the_person_said_yes() = page().use { page ->
        page.openWith(CODE)
        page.press("btn_add_peer_submit")
        page.await("the question") { "sheet_network_peers_add_confirm" in page }
        val facts = (1..3).map { page["network_peers_add_confirm_fact_$it"].orEmpty() }
        assertTrue(codeEnds(CODE) in facts[0], facts[0])
        assertTrue(said("network.peers.add_confirm_changes") in facts[1], facts[1])
        assertTrue(said("network.peers.add_confirm_back_value") in facts[2], facts[2])
        assertEquals(0, wire.count(ADD), "Add asks first")
        page.press("btn_network_peers_add_confirm_cancel")
        page.await("the question is gone") { "sheet_network_peers_add_confirm" !in page }
        assertEquals(0, wire.count(ADD))

        val listed = wire.count(PEERS)
        page.press("btn_add_peer_submit")
        page.await("the question again") { page.canPress(CONFIRM) }
        val answer = wire.hold(ADD)
        page.press(CONFIRM)
        page.await("the device has it") { wire.count(ADD) == 1 }
        assertFalse(page.canPress("btn_add_peer_submit"), "one at a time")
        page.type("input_add_peer_code", "another")
        assertEquals(CODE, page["input_add_peer_code"], "the code on its way is the one that is drawn")
        answer.countDown()
        page.await("the sheet closes and the list is read again") { "sheet_add_peer" !in page && wire.count(PEERS) == listed + 1 }
        assertEquals(1, wire.count(ADD))
        assertTrue("\"$CODE\"" in wire.asked.single { it.method == "POST" }.body)
        page.list("populated")
    }

    // csd-case: CSD-033 add_peer=refused
    @Test
    fun a_peer_that_was_not_added_says_why_in_the_persons_words() {
        val answers = listOf(
            400 to """{"error":"INVALID_NODE_CODE","subtype":"CHECKSUM_MISMATCH","detail":"crc 0x1f"}""" to "network.peers.add_error_checksum",
            400 to """{"error":"INVALID_NODE_CODE","subtype":"INVALID_VERSION","detail":"v9"}""" to "network.peers.add_error_version",
            400 to """{"error":"INVALID_NODE_CODE","subtype":"MALFORMED","detail":"short"}""" to "auth.claim.node_code_invalid",
            409 to """{"error":"PUBKEY_CONFLICT","detail":"kept under k-9"}""" to "network.peers.add_error_conflict",
            503 to """{"error":"BOOTSTRAP_SEEDER_UNAVAILABLE"}""" to "network.peers.add_error_not_ready",
            422 to """{"detail":"boom"}""" to "network.peers.add_error_declined",
            404 to "" to "network.peers.add_error_no_assistant",
        )
        for ((answer, key) in answers) {
            wire.answers[ADD] = answer
            page().use { page ->
                page.add(CODE)
                page.await("$answer is said") { "text_add_peer_error" in page }
                assertEquals(said(key), page["text_add_peer_error"], "$answer")
                assertEquals(CODE, page["input_add_peer_code"], "the code stays to be put right")
                page.type("input_add_peer_code", "CIRIS-V1-OTHER")
                assertFalse("text_add_peer_error" in page, "the line was about the other code")
            }
        }
        assertEquals(answers.size, wire.count(ADD), "nothing is sent twice")
        assertEquals(answers.size, wire.count(PEERS), "nothing was added, so nothing is read again")
    }

    // csd-case: CSD-033 add_peer=failed
    @Test
    fun without_an_answer_it_is_not_known_and_the_list_is_read_again() {
        wire.answers[ADD] = 500 to """{"error":"boom at 10.0.0.7"}"""
        page().use { page ->
            page.add(CODE)
            page.await("it is said") { "text_add_peer_error" in page }
            assertEquals(said("network.peers.add_error_not_known"), page["text_add_peer_error"])
            page.await("the list is read again") { wire.count(PEERS) == 2 }
            assertEquals(1, wire.count(ADD), "and the add is not sent again by itself")
            page.press("btn_add_peer_submit")
            page.await("Add asks again, and the last one's line is gone") { page.canPress(CONFIRM) && "text_add_peer_error" !in page }
            assertEquals(1, wire.count(ADD))
        }
    }

    @Test
    fun an_answer_the_device_lost_on_the_way_is_no_refusal() {
        // The device's own words for it (0.7.8, src/proxy.rs): the AI assistant may have added the peer behind either.
        for (id in listOf("proxy.agent_not_answering", "proxy.agent_answer_not_passed")) {
            wire.answers[ADD] = 502 to """{"error":"x","reason_id":"$id"}"""
            page().use { page ->
                page.add(CODE)
                page.await("it is said") { "text_add_peer_error" in page }
                assertEquals(said("network.peers.add_error_not_known"), page["text_add_peer_error"], id)
            }
        }
        assertEquals(2, wire.count(ADD), "and nothing is sent again by itself")
    }

    @Test
    fun a_device_without_an_assistant_is_asked_nothing() {
        val api = wire.client().also { it.setClientMode(ClientMode.NODE) }
        page(api).use { page ->
            page.add(CODE)
            page.await("it is said") { "text_add_peer_error" in page }
            assertEquals(said("network.peers.add_error_no_assistant"), page["text_add_peer_error"])
            assertEquals(0, wire.count(ADD))
        }
    }

    @Test
    fun an_add_that_is_still_out_survives_the_page() = page().use { page ->
        val answer = wire.hold(ADD)
        page.add(CODE)
        page.await("the device has it") { wire.count(ADD) == 1 }
        page.leave()
        page.enter()
        page.list("populated")
        page.await("its sheet is still there, with the code it sent") { page["input_add_peer_code"] == CODE }
        assertFalse(page.canPress("btn_add_peer_submit"))
        answer.countDown()
        page.await("it is through") { "sheet_add_peer" !in page }
        assertEquals(1, wire.count(ADD))
    }

    @Test
    fun add_says_why_it_is_off_and_scan_says_that_it_is_not_there_yet() = page().use { page ->
        page.openWith("")
        assertFalse(page.canPress("btn_add_peer_submit"))
        page.await("why Add is off") { page["btn_add_peer_submit__reason"] == said("network.peers.add_peer_paste_label") }
        page.press("btn_scan_qr")
        assertEquals(said("network.peers.add_peer_scan_qr_unavailable"), page["txt_network_peers_scan_unavailable"])
        page.type("input_add_peer_code", CODE)
        page.await("Add is on") { page.canPress("btn_add_peer_submit") }
        assertFalse("btn_add_peer_submit__reason" in page)
    }

    @Test
    fun on_a_small_phone_no_button_of_the_sheet_breaks_its_word() = page(words = DevicePageOnScreen.german, width = 360).use { page ->
        page.openWith(CODE)
        for (button in listOf("btn_scan_qr", "btn_add_peer_cancel", "btn_add_peer_submit")) {
            assertTrue(page.inSight(button) && page.box(button).h <= 48, "$button: ${page.box(button)}")
        }
    }

    @Test
    fun on_a_small_phone_in_large_text_the_mark_of_a_peer_leaves_its_name_the_room() {
        wire.answers[PEERS] = 200 to peers(peer("harbour-1", canonical = true, trust = "trusted"), peer("harbour-2", canonical = false, trust = "trusted"))
        page(words = DevicePageOnScreen.german, width = 360, textScale = 1.6f).use { page ->
            page.list("populated")
            val (marked, plain) = listOf("peer_row_harbour-1", "peer_row_harbour-2").map { page.box(it).h }
            assertTrue(marked > plain, "the mark has a line of its own: $marked, and without a mark $plain")
        }
    }

    @Test
    fun the_trust_of_a_row_is_said_in_the_persons_language() {
        val chip = "chip_network_peers_trust.friend-2"
        val english = page().use { it.list("populated"); it[chip] }
        val german = page(words = DevicePageOnScreen.german).use { it.list("populated"); it[chip] }
        assertEquals(said("network.peers.trust_trusted"), english)
        assertNotEquals(english, german)
    }

    private companion object {
        const val PEERS = "GET /v1/federation/peers"
        const val ADD = "POST /v1/system/peers/add-from-code"
        const val REFRESH = "btn_federation_peers_refresh"
        const val CONFIRM = "btn_network_peers_add_confirm_confirm"
        const val CODE = "CIRIS-V1-AFJW-7PUM-PAMO-IHJL-XNGO-ZUBP-DA2P-CRZD-SBEK-5UVO"
        val SEED = peer("seed-1", canonical = true, trust = "unknown")
        val FRIEND = peer("friend-2", canonical = false, trust = "trusted")
        val STRANGER = peer("stranger-3", canonical = false, trust = "unknown")

        fun peer(id: String, canonical: Boolean, trust: String) =
            """{"key_id":"$id","pubkey_ed25519_base64":"AAAA","canonical":$canonical,"trust":"$trust","first_seen":"2026-12-01T10:00:00Z"}"""

        fun peers(vararg rows: String) = """{"peers":[${rows.joinToString(",")}],"total":${rows.size}}"""
    }
}
