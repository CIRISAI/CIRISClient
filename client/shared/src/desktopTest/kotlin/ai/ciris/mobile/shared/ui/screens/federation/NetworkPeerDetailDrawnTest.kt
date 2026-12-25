package ai.ciris.mobile.shared.ui.screens.federation

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.federation.FederationPeerDetailResponse
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerAppearance
import ai.ciris.mobile.shared.models.federation.PeerTrustAnswer
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.NetworkPeerDetailViewModel
import ai.ciris.mobile.shared.viewmodels.PeerSidebandApi
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the peer page draws and what a press on it does (CSD-104), on the real page and model over a device that answers as told. */
class NetworkPeerDetailDrawnTest {

    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()
    private val drawn get() = FirstRunKit.registered

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    /** A device of 0.7.8: it says how the peer stands, and answers the changes. */
    private class Device(
        var peerSays: () -> Unit = {},
        var changeSays: () -> Unit = {},
        var keeps: Boolean = true,
    ) : PeerSidebandApi {
        var trust = PeerTrustState.TRUSTED
        var look: PeerAppearance? = null
        var reading: CompletableDeferred<Unit>? = null
        var writing: CompletableDeferred<Unit>? = null
        val sent = mutableListOf<String>()
        private fun peer() = LocalPeerState(
            keyId = KEY, pubkeyEd25519Base64 = "AA==", canonical = false, trust = trust,
            firstSeen = Instant.fromEpochSeconds(0), appearance = look,
        )
        override suspend fun getFederationPeer(keyId: String): FederationPeerDetailResponse {
            reading?.await(); peerSays()
            return FederationPeerDetailResponse(peer = peer())
        }
        override suspend fun setFederationPeerTrust(keyId: String, trust: PeerTrustState): PeerTrustAnswer {
            sent += trust.wire; writing?.await(); changeSays()
            if (keeps) this.trust = trust
            return PeerTrustAnswer(peer(), labelKept = keeps)
        }
        override suspend fun setFederationPeerAppearance(keyId: String, appearance: PeerAppearance): LocalPeerState {
            sent += "look"; writing?.await(); changeSays()
            look = appearance
            return peer()
        }
    }

    private fun page(device: Device, height: Int = 2400, steps: (look: (Int) -> Unit) -> Unit) {
        val none = CIRISApiClient(baseUrl = "http://127.0.0.1:1")
        val vm = NetworkPeerDetailViewModel(none, KEY, device).also { made += it }
        FirstRunKit.Scene(420, height, 1f) { FirstRunKit.Themed { NetworkPeerDetailScreen(none, KEY, vm) } }.use { s -> steps { s.frames(it) } }
    }

    private fun words(tag: String) = drawn[tag]?.text
    private fun press(tag: String) = assertTrue(TestAutomation.triggerClick(tag), "$tag can be pressed")
    private fun answered(status: Int, body: String) = AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true)

    // csd-case: CSD-104 peer=ok
    // csd-case: CSD-104 peer.kind=found
    // csd-case: CSD-104 peer.kind=not_found
    // csd-case: CSD-104 peer.kind=refused
    @Test
    fun eachAnswerOfThePeerReadIsDrawnAsItself() {
        page(Device()) { look -> look(4); assertEquals("populated", words("state_peer_detail_peer")) }
        page(Device(peerSays = { throw answered(404, """{"error":"peer not found"}""") })) { look ->
            look(4)
            assertEquals("empty", words("state_peer_detail_peer"))
            assertTrue("peer_detail_not_found" in drawn)
        }
        page(Device(peerSays = { throw answered(403, """{"error":"requires the owner"}""") })) { look ->
            look(4)
            assertEquals("refused", words("state_peer_detail_peer"))
            assertFalse("peer_detail_error" in drawn, "a no is not a failed read")
        }
        page(Device(peerSays = { throw answered(500, """{"error":"store: disk I/O error"}""") })) { look ->
            look(4)
            assertEquals("error", words("state_peer_detail_peer"))
            val said = drawn.values.mapNotNull { it.text }.joinToString("\n")
            assertFalse("HTTP" in said || "store:" in said, "what was thrown is not shown to a person: $said")
        }
    }

    @Test
    fun beforeThePeerIsAskedForNothingIsSaidOfIt() {
        val device = Device().apply { reading = CompletableDeferred() }
        page(device) { look ->
            repeat(4) {
                look(1)
                assertFalse("peer_detail_not_found" in drawn, "not found is only what the device said (frame $it: ${words("state_peer_detail_peer")})")
            }
            assertEquals("loading", words("state_peer_detail_peer"))
            device.reading!!.complete(Unit)
            look(4)
            assertEquals("populated", words("state_peer_detail_peer"))
        }
    }

    /** Top to bottom, and nothing more: a device has no code to compare two keys by (CSD-104 section 3.2, question 1). */
    @Test
    fun thePageIsWhoTrustReachabilityTheLookAndTheNotes() {
        page(Device()) { look ->
            look(4)
            assertEquals(
                listOf("card_peer_header", "card_section_trust_state_title", "card_section_reachability_title", "card_appearance", "card_section_notes_title"),
                drawn.entries.filter { it.key.startsWith("card_") }.sortedBy { it.value.y }.map { it.key },
            )
            assertTrue("text_peer_detail_key_id" in drawn && "btn_copy_peer_key" in drawn, "the whole id stands there, to copy")
        }
    }

    @Test
    fun whileAChangeIsBeingSavedTheControlsAreOffAndSayWhy() {
        val device = Device().apply { writing = CompletableDeferred() }
        page(device) { look ->
            look(4)
            press("btn_appearance_expand"); look(4)
            assertNull(words("txt_peer_detail_trust_saving"), "nothing is being saved")
            assertNull(words("txt_peer_detail_appearance_saving"))

            press("btn_trust_unknown"); look(4)
            assertEquals("Saving...", words("txt_peer_detail_trust_saving"))
            assertEquals("Saving...", words("txt_peer_detail_appearance_saving"))
            for (tag in listOf("btn_trust_trusted", "btn_trust_untrusted", "btn_trust_blocked", "btn_save_appearance")) {
                assertFalse(TestAutomation.triggerClick(tag), "$tag is off")
            }
            assertEquals(listOf("unknown"), device.sent)

            device.writing!!.complete(Unit); look(4)
            assertNull(words("txt_peer_detail_trust_saving"))
            assertNull(words("txt_peer_detail_appearance_saving"))
            assertNull(words("txt_peer_detail_banner"), "it went through")
        }
    }

    @Test
    fun aChangeThatDidNotGoThroughIsSaidInAWordAPersonCanActOn() {
        val device = Device()
        page(device) { look ->
            look(4)
            fun said(say: () -> Unit): String? {
                device.changeSays = say
                press("btn_trust_unknown"); look(6)
                return words("txt_peer_detail_banner")
            }
            assertEquals("Only this device's owner can change this. Sign in as the owner and try again.", said { throw NodeRefusal(null, "requires the owner", 403) })
            press("btn_peer_detail_banner_dismiss"); look(4)
            assertNull(words("txt_peer_detail_banner"))
            assertEquals("This device has no record of this key, so nothing was changed.", said { throw NodeRefusal(null, "PEER_NOT_FOUND", 404) })
            assertEquals("That was not saved. This is what this device says now.", said { throw NodeRefusal(null, "bad request: x", 400) })
            assertEquals("No answer came back, so it isn't known whether the change was made. This is what this device says now.", said { throw RuntimeException("timeout") })
            assertEquals("You can't block yourself.", said { throw NodeRefusal("peer.block_self", "You can't block yourself.", 400) }, "a reason with a sentence of its own is said by it")
            device.keeps = false
            assertEquals("This device can't keep that choice for this key. This is what this device says now.", said {})
        }
    }

    @Test
    fun theLineComesIntoSightWhereverThePageStood() {
        val device = Device(changeSays = { throw answered(403, """{"error":"requires the owner"}""") })
        page(device, height = 420) { look ->
            look(4)
            // On a small window the editor stands below the fold.
            fun toTheEnd() {
                TestAutomationState.requestScroll(testTag = "", direction = "down", amount = 20_000, container = "network_peer_detail_list")
                look(12)
            }
            toTheEnd()
            press("btn_appearance_expand"); look(4)
            toTheEnd()
            press("btn_save_appearance"); look(8)
            val line = drawn["txt_peer_detail_banner"]
            assertEquals("Only this device's owner can change this. Sign in as the owner and try again.", line?.text)
            assertTrue(line!!.y in 0 until 420, "drawn where a person sees it: $line")
        }
    }

    private companion object {
        const val KEY = "k-ann-0123456789abcdef"
    }
}
