package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.screens.federation.NetworkIdentityScreen
import ai.ciris.mobile.shared.viewmodels.DevicePagesWire
import ai.ciris.mobile.shared.viewmodels.NetworkIdentityViewModel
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
import kotlin.test.assertTrue

/** **The Identity page against a real socket** (CSD-032): each block follows its own read, and only that. */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkIdentityPageTest {
    private val made = mutableSetOf<ViewModel>()
    private val wire = DevicePagesWire()
    private val savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(PageThread)
        LocalizationHelper.setManager(FirstRunKit.english)
        CIRISApiClient.setLocalNodeUrl(wire.url)
        wire.answers[IDENTITY] = 200 to identity("\"$KEY\"", COUNTED)
        wire.answers[CODE] = 200 to """{"code":"CIRIS-V1-AAAA","qr_payload":"CIRISV1AAAA","key_id":"k","alias_hint":null,"contact_code":null,"contact_qr_payload":null,"contact_code_unavailable":"no_mesh"}"""
        wire.answers[AGGREGATE] = 200 to """{"data":{"aggregate":{"key_id":"k-1","ed25519_pubkey_b64":"AAAA"}}}"""
        wire.answers[OWNER] = 200 to """{"owner":null,"nodes":[]}"""
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        wire.close()
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun page(width: Int = 900, textScale: Float = 1f): DevicePageOnScreen {
        val api = wire.client()
        return DevicePageOnScreen(width = width, textScale = textScale) {
            made += viewModel { NetworkIdentityViewModel(api) } // the one the page then takes
            NetworkIdentityScreen(apiClient = api, onNavigateBack = {})
        }
    }

    /** Refresh is off from the first of the four reads to the end of the last one. */
    private fun DevicePageOnScreen.settled() = await("the four reads have ended") { canPress(REFRESH) }

    // csd-case: CSD-032 identity=ok
    // csd-case: CSD-032 code=ok
    // csd-case: CSD-032 aggregate.kind=held
    // csd-case: CSD-032 owner.kind=claimed
    @Test
    fun every_block_shows_what_its_own_read_answered() {
        wire.answers[OWNER] = 200 to """{"owner":"the-owner-of-this-device-v1","nodes":[]}"""
        page().use { page ->
            page.settled()
            assertEquals("populated", page["state_network_identity_identity"])
            assertEquals("<the-owne…ice-v1>", page["text_signer_key_id_short"])
            assertEquals(KEY, page["text_node_key_id"], "this device's own key is the second line")
            assertEquals("Peers total: 7", page["text_peer_count_total"])
            assertEquals("Canonical: 2", page["text_peer_count_canonical"])
            assertEquals("Edge 0.7.8", page["text_crate_version"])
            assertTrue("chip_capability_sas" in page)
            assertEquals("populated", page["state_network_identity_code_read"])
            assertEquals("CIRIS-V1-AAAA", page["text_my_node_code"])
            assertEquals("populated", page["state_network_identity_federation_id"])
            assertFalse("text_signer_key_id" in page)
            page.press("btn_node_key_expand")
            assertEquals("the-owner-of-this-device-v1", page["text_signer_key_id"])
            listOf("btn_copy_signer_key", "btn_copy_my_node_code").forEach { assertTrue(page.canPress(it), it) }
            assertTrue(page.picture("btn_copy_signer_key").toSet().size > 1, "a button that has only an icon shows it")
        }
    }

    @Test
    fun on_a_small_phone_in_large_text_every_capability_is_one_line() {
        wire.answers[IDENTITY] = 200 to identity("\"$KEY\"", COUNTED).replace("\"sas\"", "\"sas\",\"reticulum\",\"directory\"")
        page(width = 360, textScale = 1.6f).use { page ->
            page.settled()
            for (chip in listOf("sas", "fetch_content", "reticulum", "directory").map { "chip_capability_$it" }) {
                assertTrue(page.inSight(chip) && page.box(chip).h <= 48, "$chip: ${page.box(chip)}")
            }
        }
    }

    // csd-case: CSD-032 owner.kind=unclaimed
    // csd-case: CSD-032 owner=ok
    // csd-case: CSD-032 aggregate=ok
    @Test
    fun with_no_owner_the_first_key_is_this_device_s() = page().use { page ->
        page.settled()
        assertEquals("<${KEY.take(8)}…${KEY.takeLast(6)}>", page["text_signer_key_id_short"])
        assertFalse("text_node_key_id" in page)
    }

    // csd-case: CSD-032 identity=failed
    @Test
    fun a_failed_identity_read_is_said_as_soon_as_it_failed_and_takes_the_header_s_place() {
        for (status in listOf(404, 500)) {
            wire.answers[IDENTITY] = status to """{"detail":"boom"}"""
            val code = wire.hold(CODE)
            page().use { page ->
                page.await("the failure") { page["state_network_identity_identity"] == "error" }
                assertEquals("loading", page["state_network_identity_code_read"], "the code read is still out")
                assertEquals(FAILED, page["federation_identity_error"], "$status")
                assertFalse("federation_identity_not_on_this_node" in page, "every device serves this route")
                listOf("card_identity_header", "row_identity_stats", "card_identity_capabilities").forEach { assertFalse(it in page, it) }
                code.countDown()
                page.settled()
                assertEquals("CIRIS-V1-AAAA", page["text_my_node_code"], "one failed read takes nothing from the others")
            }
            wire.free(CODE)
            stopViewModels(made)
        }
    }

    // csd-case: CSD-032 code=failed
    @Test
    fun a_failed_code_read_is_said_in_the_code_s_own_block() {
        for ((status, body) in listOf(500 to "", 404 to "", 200 to "not json")) {
            wire.answers[CODE] = status to body
            page().use { page ->
                page.settled()
                assertEquals("error", page["state_network_identity_code_read"])
                assertEquals(FAILED, page["network_identity_code_error"], "no status and no address of the device")
                assertEquals(NOT_READ, page["text_my_node_code"])
                listOf("btn_copy_my_node_code", "qr_network_identity_code_qr", "banner_federation_error", "btn_dismiss_error")
                    .forEach { assertFalse(it in page, it) }
                assertEquals("populated", page["state_network_identity_identity"])
                assertTrue("card_identity_header" in page)
            }
            stopViewModels(made)
        }
    }

    @Test
    fun a_device_that_can_not_read_its_own_key_says_that() {
        wire.answers[IDENTITY] = 200 to identity("null", """"peer_count_total":0,"peer_count_canonical":0,"peer_counts_standing":"mesh_not_running"""")
        page().use { page ->
            page.settled()
            assertEquals("unknown", page["state_network_identity_identity"])
            assertEquals("This device can't read its own key yet.", page["state_network_identity_identity__unknown"])
            assertEquals(NOT_READ, page["text_signer_key_id_short"])
            listOf("btn_node_key_expand", "btn_copy_signer_key", "federation_identity_error").forEach { assertFalse(it in page, it) }
        }
        stopViewModels(made)
        // The owner's fed-ID is a key too: with one named, there is something to open and to copy.
        wire.answers[OWNER] = 200 to """{"owner":"the-owner","nodes":[]}"""
        page().use { page ->
            page.settled()
            assertEquals("unknown", page["state_network_identity_identity"])
            assertEquals("<the-owner>", page["text_signer_key_id_short"])
            assertTrue(page.canPress("btn_node_key_expand") && page.canPress("btn_copy_signer_key"))
        }
    }

    @Test
    fun a_count_is_drawn_only_when_it_is_a_reading() {
        for ((sent, total, canonical) in listOf(
            Triple(COUNTED, "7", "2"),
            Triple(""""peer_count_total":7,"peer_count_canonical":0,"peer_counts_standing":"store_unavailable"""", "7", NOT_READ),
            Triple(""""peer_count_total":0,"peer_count_canonical":0,"peer_counts_standing":"mesh_not_running"""", NOT_READ, NOT_READ),
            Triple("", NOT_READ, NOT_READ),
        )) {
            wire.answers[IDENTITY] = 200 to identity("\"$KEY\"", sent)
            page().use { page ->
                page.settled()
                assertEquals("populated", page["state_network_identity_identity"], "an answer without the counts is an answer: $sent")
                assertEquals("Peers total: $total", page["text_peer_count_total"], sent)
                assertEquals("Canonical: $canonical", page["text_peer_count_canonical"], sent)
            }
            stopViewModels(made)
        }
    }

    @Test
    fun the_qr_says_what_was_sent_with_the_code_that_is_drawn() {
        page().use { page ->
            page.settled()
            assertEquals("CIRISV1AAAA", page["qr_network_identity_code_qr"])
        }
        stopViewModels(made)
        wire.answers[CODE] = 200 to """{"code":"CIRIS-V1-AAAA","qr_payload":"CIRISV1AAAA","key_id":"k","contact_code":"CIRIS-V4-BBBB","contact_qr_payload":"CIRISV4BBBB"}"""
        page().use { page ->
            page.settled()
            assertEquals("CIRIS-V1-AAAA", page["text_my_node_code"])
            assertEquals("CIRISV1AAAA", page["qr_network_identity_code_qr"], "a V4 code sent beside it is refused by both uses the words name")
        }
    }

    @Test
    fun refresh_drops_every_answer_until_the_new_ones_are_there_and_says_why_it_is_off() = page().use { page ->
        page.settled()
        val again = wire.hold(IDENTITY)
        page.press(REFRESH)
        page.await("the identity is asked again") { wire.count(IDENTITY) == 2 }
        assertEquals("loading", page["state_network_identity_identity"])
        assertTrue("state_network_identity_identity__loading" in page)
        assertEquals(NOT_READ, page["text_signer_key_id_short"])
        assertEquals("Peers total: $NOT_READ", page["text_peer_count_total"])
        assertEquals(NOT_READ, page["text_my_node_code"])
        listOf("btn_node_key_expand", "btn_copy_signer_key", "btn_copy_my_node_code", "qr_network_identity_code_qr", "federation_id_card", "chip_capability_sas")
            .forEach { assertFalse(it in page, "$it belongs to the last answers") }
        assertEquals("idle", page["state_network_identity_code_read"], "it is asked after the identity")
        assertFalse(page.canPress(REFRESH))
        page.await("why it is off") { "${REFRESH}__reason" in page }
        again.countDown()
        page.settled()
        assertEquals("CIRIS-V1-AAAA", page["text_my_node_code"])
    }

    @Test
    fun a_second_visit_has_asked_nothing_yet_and_a_late_answer_of_the_first_is_not_its_own() {
        val late = wire.hold(IDENTITY)
        page().use { page ->
            page.await("the first visit asks") { wire.count(IDENTITY) == 1 }
            page.leave()
            wire.free(IDENTITY)
            wire.answers[IDENTITY] = 200 to identity("\"second-visit-key\"", COUNTED)
            page.enter()
            page.settled()
            late.countDown()
            repeat(20) { page.frames(1); Thread.sleep(10) }
            assertEquals("<second-visit-key>", page["text_signer_key_id_short"])
            page.leave()
            val out = wire.hold(IDENTITY)
            page.enter()
            page.await("the third visit asks") { wire.count(IDENTITY) == 3 }
            assertEquals("loading", page["state_network_identity_identity"])
            assertEquals(NOT_READ, page["text_signer_key_id_short"])
            assertEquals(NOT_READ, page["text_my_node_code"])
            out.countDown()
            page.settled()
        }
    }

    // csd-case: CSD-032 aggregate.kind=initializing
    // csd-case: CSD-032 aggregate.kind=not_here
    // csd-case: CSD-032 aggregate.kind=refused
    // csd-case: CSD-032 aggregate.kind=declined
    // csd-case: CSD-032 aggregate.kind=limited
    // csd-case: CSD-032 aggregate=failed
    @Test
    fun the_federation_id_follows_the_assistant_s_answer() {
        val english = FirstRunKit.english
        for ((answer, state, said) in listOf(
            Triple(503 to """{"error":"FEDERATION_IDENTITY_UNAVAILABLE","detail":"x"}""", "unknown", null),
            Triple(404 to "", "not_on_this_node", "mobile.state_not_on_this_node"),
            Triple(423 to """{"detail":{"kind":"stopped_by_owner","message":"m"}}""", "refused", "notice.stop.text"),
            Triple(401 to """{"detail":"Invalid session token"}""", "refused", "auth.session_expired"),
            Triple(502 to "", "error", null),
            // The last one: after a 429 every request to this address is held back for a while.
            Triple(429 to """{"detail":"x","error":"rate_limit_exceeded"}""", "refused", "mobile.state_too_many_requests"),
        )) {
            wire.answers[AGGREGATE] = answer
            page().use { page ->
                page.settled()
                assertEquals(state, page["state_network_identity_federation_id"], "$answer")
                assertEquals(state == "unknown", "federation_id_card" in page, "$answer")
                said?.let { key ->
                    val tag = if (state == "refused") "state_network_identity_federation_id__refused" else "federation_id_card_not_on_this_node"
                    assertEquals(english.getString(key), page[tag], "$answer")
                }
                if (state == "error") assertEquals(FAILED, page["federation_id_card_error"])
                assertEquals("CIRIS-V1-AAAA", page["text_my_node_code"], "what the AI assistant says takes nothing from this device's own answers")
            }
            stopViewModels(made)
        }
    }

    // csd-case: CSD-032 owner.kind=refused
    // csd-case: CSD-032 owner=failed
    @Test
    fun without_an_owner_s_name_the_header_is_this_device_s_own() {
        for (answer in listOf(403 to """{"error":"x","reason_id":"auth.loopback_only"}""", 500 to "")) {
            wire.answers[OWNER] = answer
            page().use { page ->
                page.settled()
                assertEquals("<${KEY.take(8)}…${KEY.takeLast(6)}>", page["text_signer_key_id_short"])
                assertEquals("populated", page["state_network_identity_identity"])
            }
            stopViewModels(made)
        }
    }

    private companion object {
        const val IDENTITY = "GET /v1/federation/identity"
        const val CODE = "GET /v1/federation/node-code"
        const val AGGREGATE = "GET /v1/system/peers/federation-identity"
        const val OWNER = "GET /v1/setup/owned-nodes"
        const val REFRESH = "btn_federation_identity_refresh"
        const val KEY = "ciris-node-4a19c2-long-enough"
        const val COUNTED = """"peer_count_total":7,"peer_count_canonical":2,"peer_counts_standing":"measured""""
        val FAILED get() = FirstRunKit.english.getString("mobile.state_read_failed") + "\n" + FirstRunKit.english.getString("mobile.state_read_failed_body")
        fun identity(key: String, counts: String) =
            """{"data":{"signer_key_id":$key,"crate_version":"0.7.8","server_version":"0.7.8","capabilities":["sas","fetch_content"]${if (counts.isEmpty()) "" else ",$counts"}}}"""
    }
}
