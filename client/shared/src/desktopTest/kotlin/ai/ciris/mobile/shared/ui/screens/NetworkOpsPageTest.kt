package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.models.AgentMode
import ai.ciris.mobile.shared.models.AgentModeChangeResult
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.DevicePagesWire
import ai.ciris.mobile.shared.viewmodels.NetworkViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** **The Network page against a real socket** (CSD-036): the real page, its view model, a device that answers. */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkOpsPageTest {
    private val made = mutableSetOf<ViewModel>()
    private val wire = DevicePagesWire()
    private val savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(PageThread)
        LocalizationHelper.setManager(FirstRunKit.english)
        CIRISApiClient.setLocalNodeUrl(wire.url)
        wire.answers[IDENTITY] = 200 to identity("\"ciris-node-4a19c2\"")
        wire.answers[MODE] = 200 to mode(""""mode":"server","available_disk_bytes":214748364800,"server_minimum_disk_bytes":107374182400,"server_eligible":true,"data_dir":"/srv/ciris"""")
        wire.answers[AGGREGATE] = 200 to HELD
    }

    @AfterTest
    fun tearDown() {
        stopViewModels(made)
        wire.close()
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun client() = wire.client()

    private fun page(words: LocalizationManager = FirstRunKit.english, width: Int = 900, textScale: Float = 1f): DevicePageOnScreen {
        val api = client()
        return DevicePageOnScreen(words, width, textScale = textScale) {
            val vm = viewModel { NetworkViewModel(api) }
            made += vm
            NetworkOpsScreen(viewModel = vm, onOpenFederationHub = {}, apiClient = api)
        }
    }

    private fun DevicePageOnScreen.settled() = await("the page's three reads") {
        listOf("identity", "mode", "federation_id").all { this["state_network_ops_$it"] !in listOf(null, "idle", "loading") }
    }

    // csd-case: CSD-036 identity=ok
    // csd-case: CSD-036 agent_mode=ok
    // csd-case: CSD-036 aggregate=ok
    @Test
    fun every_value_is_the_one_that_was_sent() = page().use { page ->
        page.settled()
        assertEquals("populated", page["state_network_ops_identity"])
        assertEquals("ciris-node-4a19c2", page["row_netops_signer_key"])
        assertEquals("populated", page["state_network_ops_federation_id"])
        assertTrue("federation_id_card" in page)
        assertEquals("populated", page["state_network_ops_mode"])
        assertEquals("SERVER", page["row_netops_mode"])
        assertEquals("Yes", page["row_netops_server_eligible"])
        assertEquals("200.0 GB", page["row_netops_disk_available"])
        assertEquals("100.0 GB", page["row_netops_disk_minimum"])
        assertFalse("progress_netops_mode" in page)
    }

    @Test
    fun nothing_is_drawn_as_out_before_it_was_asked_and_a_reread_drops_the_last_answer() = page().use { page ->
        page.settled()
        val identity = wire.hold(IDENTITY)
        val mode = wire.hold(MODE)
        page.leave()
        page.enter()
        page.await("the second visit's reads are out") { wire.count(IDENTITY) == 2 && wire.count(MODE) == 2 }
        page.frames()
        assertEquals("loading", page["state_network_ops_identity"])
        assertEquals(NOT_READ, page["row_netops_signer_key"], "the key of the last visit is no answer of this one")
        assertTrue("state_network_ops_identity__loading" in page)
        assertEquals("loading", page["state_network_ops_mode"])
        assertEquals("loading", page["progress_netops_mode"])
        assertEquals("idle", page["state_network_ops_federation_id"], "it is asked after the identity")
        listOf("row_netops_mode", "row_netops_server_eligible", "card_netops_disk", "federation_id_card").forEach { assertFalse(it in page, it) }
        identity.countDown(); mode.countDown()
        page.settled()
        assertEquals("ciris-node-4a19c2", page["row_netops_signer_key"])
        assertEquals("SERVER", page["row_netops_mode"])
    }

    @Test
    fun what_the_last_visit_was_still_asking_is_not_this_visit_s_answer() {
        val late = wire.hold(IDENTITY)
        val lateMode = wire.hold(MODE)
        page().use { page ->
            page.await("the first visit's reads are out") { wire.count(IDENTITY) == 1 && wire.count(MODE) == 1 }
            page.leave()
            wire.free(IDENTITY); wire.free(MODE)
            wire.answers[IDENTITY] = 200 to identity("\"second-key\"")
            wire.answers[MODE] = 200 to mode(""""mode":"client"""")
            page.enter()
            page.settled()
            assertEquals("second-key", page["row_netops_signer_key"])
            late.countDown(); lateMode.countDown()
            repeat(20) { page.frames(1); Thread.sleep(10) }
            assertEquals("second-key", page["row_netops_signer_key"])
            assertEquals("CLIENT", page["row_netops_mode"])
            assertEquals("populated", page["state_network_ops_mode"])
        }
    }

    // csd-case: CSD-036 identity=failed
    // csd-case: CSD-036 agent_mode=failed
    // csd-case: CSD-036 aggregate=failed
    @Test
    fun a_failed_read_says_so_in_its_own_place_and_no_status_or_exception() = page().use { page ->
        page.settled()
        wire.answers[IDENTITY] = 500 to """{"detail":"boom at /srv/x.py"}"""
        wire.answers[MODE] = 500 to ""
        wire.answers[AGGREGATE] = 502 to "Bad Gateway"
        page.leave(); page.enter()
        page.settled()
        assertEquals("error", page["state_network_ops_identity"])
        assertEquals(NOT_READ, page["row_netops_signer_key"])
        assertEquals("error", page["state_network_ops_mode"])
        assertFalse("row_netops_mode" in page)
        assertFalse("card_netops_disk" in page)
        assertEquals("error", page["state_network_ops_federation_id"])
        assertFalse("federation_id_card" in page, "a failed read is no identity that is still initializing")
        val said = setOf("Couldn't read this. Leave this page and open it again to try once more.")
        assertEquals(said, setOf(page["netops_identity_error"], page["netops_error"], page["federation_id_card_error"]), "this page has no Refresh to try")
    }

    @Test
    fun a_device_that_can_not_read_its_own_key_says_that_and_not_that_the_read_failed() {
        wire.answers[IDENTITY] = 200 to """{"data":{"signer_key_id":null,"crate_version":"0.7.8","capabilities":[]}}"""
        page().use { page ->
            page.settled()
            assertEquals("unknown", page["state_network_ops_identity"])
            assertEquals("This device can't read its own key yet.", page["state_network_ops_identity__unknown"])
            assertEquals(NOT_READ, page["row_netops_signer_key"])
            assertFalse("netops_identity_error" in page)
        }
    }

    @Test
    fun a_mode_this_app_does_not_know_and_one_that_is_missing_are_no_mode() {
        for (body in listOf(mode(""""mode":"relay","server_eligible":true"""), mode(""""available_disk_bytes":5"""), "{}")) {
            wire.answers[MODE] = 200 to body
            page().use { page ->
                page.settled()
                assertEquals("error", page["state_network_ops_mode"], body)
                assertFalse("row_netops_mode" in page, "$body was drawn as ${page["row_netops_mode"]}")
                assertFalse("card_netops_disk" in page)
            }
        }
    }

    @Test
    fun a_number_the_answer_did_not_carry_is_not_a_number() {
        wire.answers[MODE] = 200 to mode(""""mode":"proxy","server_minimum_disk_bytes":107374182400""")
        page().use { page ->
            page.settled()
            assertEquals("PROXY", page["row_netops_mode"])
            assertEquals(NOT_READ, page["row_netops_disk_available"])
            assertEquals("100.0 GB", page["row_netops_disk_minimum"])
            assertEquals(NOT_READ, page["row_netops_server_eligible"], "nobody said no")
        }
    }

    @Test
    fun a_mode_that_was_taken_is_not_a_failure_because_its_answer_does_not_repeat_it() = runBlocking {
        wire.answers["PUT /v1/system/agent-mode"] = 200 to """{"requires_restart":true}"""
        val done = assertIs<AgentModeChangeResult.Success>(client().setAgentMode(AgentMode.CLIENT))
        assertEquals(AgentMode.CLIENT, done.status.mode)
    }

    @Test
    fun the_federation_id_says_initializing_only_when_the_assistant_did() {
        val answers = listOf(
            (503 to """{"error":"FEDERATION_IDENTITY_UNAVAILABLE","detail":"x"}""") to "unknown",
            (503 to """{"detail":"could not judge"}""") to "error",
            (404 to "") to "not_on_this_node",
            (423 to """{"detail":{"kind":"stopped_by_owner","message":"m"}}""") to "refused",
            (401 to """{"detail":"Invalid session token"}""") to "refused",
            (429 to """{"detail":"x","error":"rate_limit_exceeded"}""") to "refused",
        )
        for ((answer, state) in answers) {
            wire.answers[AGGREGATE] = answer
            page().use { page ->
                page.settled()
                assertEquals(state, page["state_network_ops_federation_id"], "$answer")
                assertEquals(state == "unknown", "federation_id_card" in page, "$answer")
                assertEquals(state == "refused", "state_network_ops_federation_id__refused" in page, "$answer")
                assertEquals(state == "not_on_this_node", "federation_id_card_not_on_this_node" in page, "$answer")
                if (state == "unknown") assertEquals("Identity initializing…", page["federation_id_key"])
            }
        }
    }

    @Test
    fun an_identity_without_a_transport_key_is_not_one_that_is_still_initializing() {
        for ((keys, line) in listOf("" to NOT_READ, ""","reticulum_x25519_pubkey_b64":"XXXX"""" to "XXXX", ""","reticulum_ed25519_pubkey_b64":"EEEE"""" to "EEEE")) {
            wire.answers[AGGREGATE] = 200 to """{"data":{"aggregate":{"key_id":"k-1","ed25519_pubkey_b64":"AAAA"$keys}}}"""
            page().use { page ->
                page.settled()
                assertEquals("populated", page["state_network_ops_federation_id"])
                assertEquals(line, page["federation_id_key"], keys)
            }
        }
    }

    @Test
    fun every_label_is_in_the_reader_s_language() {
        val rows = listOf("row_netops_signer_key", "row_netops_mode", "row_netops_server_eligible", "row_netops_disk_available",
            "row_netops_disk_minimum", "row_netops_data_dir")
        val cards = listOf("card_netops_identity", "card_netops_mode", "card_netops_disk")
        fun DevicePageOnScreen.labels(): Map<String, List<Int>> {
            settled()
            return rows.associateWith { picture(it, part = 0.5) } + cards.associateWith { picture(it, part = 0.5, lines = 40) }
        }
        val english = page().use { it.labels() }
        val german = page(DevicePageOnScreen.german).use { it.labels() }
        assertEquals(english, page().use { it.labels() }, "the same page is drawn the same twice, so a difference is a word")
        for ((what, look) in english) assertNotEquals(look, german[what], "$what is drawn in English for a German reader")
        for ((words, line) in listOf(FirstRunKit.english to "key id: k-1", DevicePageOnScreen.german to "Schlüssel-ID: k-1")) {
            assertEquals(line, page(words).use { it.settled(); it["txt_federation_id_key_id"] })
        }
    }

    @Test
    fun on_a_small_phone_in_large_text_a_value_is_still_read() {
        wire.answers[IDENTITY] = 200 to identity("\"ciris-node-4a19c2f07b6d4e21a5\"")
        fun <T> onAPhone(look: (DevicePageOnScreen) -> T) = page(DevicePageOnScreen.german, width = 360, textScale = 1.6f).use { it.settled(); look(it) }
        val yes = onAPhone { page ->
            assertTrue(page.box("row_netops_signer_key").h <= 100, "its name and two lines of the key: ${page.box("row_netops_signer_key")}")
            page.picture("row_netops_server_eligible")
        }
        wire.answers[MODE] = 200 to mode(""""mode":"server","server_eligible":false""")
        assertNotEquals(yes, onAPhone { it.picture("row_netops_server_eligible") }, "Yes or No is drawn, not only the question")
    }

    private companion object {
        const val IDENTITY = "GET /v1/federation/identity"
        const val MODE = "GET /v1/system/agent-mode"
        const val AGGREGATE = "GET /v1/system/peers/federation-identity"
        const val HELD = """{"data":{"aggregate":{"key_id":"k-1","ed25519_pubkey_b64":"AAAA"},"node_code_key_id":"k-1"}}"""
        fun identity(key: String) = """{"data":{"signer_key_id":$key,"crate_version":"0.7.8","server_version":"0.7.8","capabilities":["sas"]}}"""
        fun mode(members: String) = """{"data":{$members}}"""
    }
}
