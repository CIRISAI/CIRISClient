package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.LocalLocalization
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.ADA
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.BO
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.BROKEN
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.KEY
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NOT_THE_OWNER
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NO_PEERS
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NO_ROUTE
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.NO_SESSION
import ai.ciris.mobile.shared.ui.screens.federation.AskedDevice.Companion.PEERS
import ai.ciris.mobile.shared.viewmodels.Reading
import ai.ciris.mobile.shared.viewmodels.SUPPORTED_LANGUAGES
import ai.ciris.mobile.shared.viewmodels.federation.NetworkTrustGraphViewModel
import ai.ciris.mobile.shared.viewmodels.federation.PeerWithReachability
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import java.io.File
import kotlin.math.hypot
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the trust graph draws for each answer to its two reads, and where a vertex and the way back lead (CSD-046). */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkTrustGraphPageTest {
    private lateinit var device: AskedDevice
    private val made = mutableListOf<ViewModel>()
    private val opened = mutableListOf<String>()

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

    private fun page(look: NetworkPage.(NetworkTrustGraphViewModel) -> Unit) {
        val vm = NetworkTrustGraphViewModel(device.client).also { made += it }
        NetworkPage { NetworkTrustGraphScreen(device.client, onPeerClick = { opened += it }, vm = vm) }.use { it.look(vm) }
    }

    /** What stands for a peer or was counted: the vertices, and the count line in the bar. */
    private fun NetworkPage.peersDrawn() = drawn.keys.filter { it.startsWith(VERTEX) || it == COUNT }.toSet()

    // csd-case: CSD-046 peers=ok
    // csd-case: CSD-046 identity=ok
    @Test
    fun each_peer_is_a_vertex_and_the_centre_carries_this_devices_name() {
        device.answers(LIST to PEERS, IDENTITY to key(KEY))
        device.holds = { true }
        page {
            assertEquals("loading", text(BLOCK))
            assertTrue(has("${BLOCK}__loading") && peersDrawn().isEmpty() && !has(CENTRE), "${drawn.keys}")
            device.holds = { false }
            until(BLOCK, "populated")
            until("this device's name") { has(CENTRE) }
            assertEquals(setOf(VERTEX + ADA, VERTEX + BO, COUNT), peersDrawn())
            assertEquals("2 peers · 1 canonical", text(COUNT))
            assertEquals(shortKey(KEY), text(CENTRE), "the key the device named, and nothing else")
            assertEquals(listOf(1, 1), listOf(LIST, IDENTITY).map { device.asked("GET", it) })
            press(VERTEX + BO)
            assertEquals(listOf(BO), opened)
        }
    }

    /** "No peers to visualize" stood on the first frame, before anything was asked. */
    @Test
    fun before_the_device_was_asked_nothing_is_said_of_its_peers() =
        NetworkPage { TrustGraphPage(Reading.Idle, Reading.Idle, selectedPeerId = null, onRefresh = {}, onPeerTap = {}) }.use {
            assertEquals("idle", it.text(BLOCK))
            assertTrue(it.has("${BLOCK}__idle") && !it.has("empty_trust_graph"), "${it.drawn.keys}")
        }

    // csd-case: CSD-046 peers=failed
    @Test
    fun a_refresh_takes_the_last_answer_away_and_a_failure_does_not_bring_it_back() {
        device.answers(LIST to PEERS, IDENTITY to key(KEY))
        page {
            until(BLOCK, "populated")
            until("this device's name") { has(CENTRE) }
            device.holds = { true }
            press("btn_trust_graph_refresh")
            assertEquals("loading", text(BLOCK))
            assertTrue(peersDrawn().isEmpty() && !has(CENTRE), "the earlier answer is not this one's: ${drawn.keys}")
            device.says = { BROKEN }
            device.holds = { false }
            until(BLOCK, "error")
            saysItCouldNotRead("federation_trust_graph_error")
            assertTrue(peersDrawn().isEmpty() && !has(CENTRE) && !has("empty_trust_graph"), "${drawn.keys}")
        }
    }

    /** Every device has these routes, so "it belongs to an AI assistant" was never true of this page. */
    @Test
    fun a_404_is_a_read_that_failed() {
        device.says = { NO_ROUTE }
        page {
            until(BLOCK, "error")
            saysItCouldNotRead("federation_trust_graph_error")
            assertFalse(has("federation_trust_graph_not_on_this_node"))
        }
    }

    @Test
    fun a_refusal_says_why() {
        for ((answer, why) in listOf(NO_SESSION to "auth.not_signed_in", NOT_THE_OWNER to "auth.not_the_owner")) {
            device.says = { answer }
            page {
                until(BLOCK, "refused")
                assertEquals(sentence(why), text("${BLOCK}__refused"))
            }
        }
    }

    @Test
    fun a_device_that_knows_nobody_says_so() {
        device.answers(LIST to NO_PEERS, IDENTITY to key(KEY))
        page {
            until(BLOCK, "empty")
            assertEquals(sentence("network.trust_graph.empty"), text("empty_trust_graph"))
            assertTrue(peersDrawn().isEmpty())
        }
    }

    // csd-case: CSD-046 identity=failed
    @Test
    fun without_this_devices_name_the_graph_is_drawn_all_the_same() {
        for (answer in listOf(BROKEN, NO_ROUTE, key(null))) {
            device.answers(LIST to PEERS, IDENTITY to answer)
            page { vm ->
                until(BLOCK, "populated")
                until("the end of the identity read") { vm.identity.value is Reading.NotAnswered }
                frames()
                assertEquals(setOf(VERTEX + ADA, VERTEX + BO, COUNT), peersDrawn(), "$answer")
                assertFalse(has(CENTRE), "$answer")
            }
        }
    }

    /** Only the device's operator is sent the peer counts, which this page does not draw. */
    @Test
    fun a_caller_who_is_not_sent_the_counts_still_sees_whose_graph_it_is() {
        device.answers(LIST to PEERS, IDENTITY to key(KEY, counts = false))
        page { until("this device's name") { drawn[CENTRE] == shortKey(KEY) } }
    }

    private fun peer(keyId: String, alias: String? = null, canonical: Boolean = false) = PeerWithReachability(
        LocalPeerState(keyId, "AA==", canonical = canonical, trust = PeerTrustState.TRUSTED, firstSeen = Instant.fromEpochSeconds(0), aliasOverride = alias),
        reachability = null,
    )

    /** On a phone, with the network's three own peers: two stand beside the centre's name, and a contact right above the third. */
    @Test
    fun the_names_have_room_between_the_vertices() {
        val own = listOf(ADA, ADA.replace("8Z", "Zk"), ADA.replace("8Z", "qq"))
        val peers = Reading.Answered(own.map { peer(it, canonical = true) } + peer(BO))
        NetworkPage(width = 720, density = 2f) {
            TrustGraphPage(peers, Reading.Answered(KEY), selectedPeerId = null, onRefresh = {}, onPeerTap = {})
        }.use { page ->
            val name = page.place(CENTRE)
            for (key in own) {
                val vertex = page.place(VERTEX + key)
                val middle = vertex.center
                val dx = maxOf(name.left - middle.x, middle.x - name.right, 0)
                val dy = maxOf(name.top - middle.y, middle.y - name.bottom, 0)
                assertTrue(hypot(dx.toFloat(), dy.toFloat()) > vertex.width / 2f + RING, "this device's name runs into a vertex: $name, $vertex")
            }
            // The canvas writes a vertex's name 4 px under it, in 9 sp: some 22 px here.
            val room = page.place(VERTEX + ADA).top - RING - page.place(VERTEX + BO).bottom
            assertTrue(room > 4 + 22, "a contact's name runs into the vertex below it: $room px")
        }
    }

    /** A device without an AI assistant draws this graph too, and its legend said that the public servers come with the assistant. */
    @Test
    fun the_legend_is_true_without_an_ai_assistant() {
        val legend = WordScene(900, 900) {
            FirstRunKit.Themed { TrustGraphPage(Reading.Idle, Reading.Idle, selectedPeerId = null, onRefresh = {}, onPeerTap = {}) }
        }.use { it.frames(); it.words(LEGEND) }
        assertTrue("Thicker ring outline = canonical (one of the CIRIS public servers)." in legend, "$legend")
    }

    /** On a phone the four words were wider than their row in many languages, and the last one ran down the legend letter by letter. */
    @Test
    fun no_word_of_the_legend_is_broken_on_a_phone() {
        val all = SUPPORTED_LANGUAGES.map { it.code }
        val words = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader())
        runBlocking { words.initialize(); words.preloadLanguages(all) }

        /** How far down the legend its first dot stands: at half the height of its row, so a word broken into lines takes it down. */
        fun firstDot(languages: List<String>, width: Int, textSize: Float): Map<String, Int> {
            var trusted = Color.Unspecified
            return NetworkPage(width) {
                trusted = MaterialTheme.colorScheme.primary
                CompositionLocalProvider(LocalLocalization provides words, LocalDensity provides Density(1f, textSize)) {
                    TrustGraphPage(Reading.Idle, Reading.Idle, selectedPeerId = null, onRefresh = {}, onPeerTap = {})
                }
            }.use { page -> languages.associateWith { words.setTemporaryLanguage(it); page.frames(); page.depth(LEGEND, trusted) } }
        }
        for ((textSize, languages) in listOf(1f to all, 1.6f to listOf("en", "de"))) {
            val whole = firstDot(listOf("en"), width = 900, textSize).getValue("en")
            // A second line takes the dot down by half a line, 8 px or more; a script with a font of its own, by a pixel or two.
            val broken = firstDot(languages, width = 360, textSize).filterValues { it > whole + 4 }
            assertEquals(emptyMap(), broken, "the first dot stands further down than in a wide window ($whole), at text size $textSize")
        }
    }

    /** Every key id starts with the same words, so its first six characters named every peer "urn:ie". */
    @Test
    fun two_peers_are_not_drawn_with_one_label() {
        assertEquals(listOf("8ZPurY", "NWiQa6"), listOf(ADA, BO).map { labelFor(peer(it)) })
        assertEquals("Bo", labelFor(peer(BO, alias = "Bo")), "the person's own name for it comes first")
    }

    /** Back from a peer opened on the graph led to the list. CIRISApp has no Compose harness, so its source is read. */
    @Test
    fun back_from_a_peer_leads_to_the_page_it_was_opened_on() {
        assertEquals<Screen>(Screen.NetworkPeers, Screen.NetworkPeerDetail(BO).from)
        val roots = listOf("src/commonMain/kotlin", "shared/src/commonMain/kotlin", "client/shared/src/commonMain/kotlin")
        val app = roots.map { File(it, "ai/ciris/mobile/shared/CIRISApp.kt") }.first { it.exists() }.readText()
        val backs = Regex("""is Screen\.NetworkPeerDetail -> (?!ai\.ciris)(.+)""").findAll(app).map { it.groupValues[1].trim() }.toList()
        assertEquals(List(2) { "(currentScreen as Screen.NetworkPeerDetail).from" }, backs, "the device's back button and the page's")
        assertTrue("Screen.NetworkPeerDetail(keyId, from = Screen.NetworkTrustGraph)" in app, "the graph says that it opened the peer")
    }

    private companion object {
        const val LIST = "/v1/federation/peers"
        const val IDENTITY = "/v1/federation/identity"
        const val BLOCK = "state_federation_trust_graph_peers"
        const val VERTEX = "btn_federation_trust_graph_open_peer."
        const val COUNT = "stat_federation_trust_graph_count"
        const val CENTRE = "txt_federation_trust_graph_centre"
        const val LEGEND = "card_federation_trust_graph_legend"

        /** How far the ring around one of the network's own peers stands out from its vertex. */
        const val RING = 5.5f

        fun key(keyId: String?, counts: Boolean = true) = 200 to
            """{"data":{"capabilities":["metrics"],"crate_version":"47.7.1",${if (counts) """"peer_count_canonical":1,"peer_count_total":2,""" else ""}"server_version":"0.7.8","signer_key_id":${keyId?.let { "\"$it\"" }}}}"""
    }
}
