package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ConsentWithdrawApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.PeeringApi
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.OwnedNodeDto
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.federation.PeeringRequest
import ai.ciris.mobile.shared.models.federation.PeeringResponse
import ai.ciris.mobile.shared.models.federation.RemoveContactResponse
import ai.ciris.mobile.shared.models.federation.RevokeGrantResponse
import ai.ciris.mobile.shared.models.federation.SignedKeyRecord
import ai.ciris.mobile.shared.platform.DisabledControls
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ConsentObjectsState
import ai.ciris.mobile.shared.viewmodels.ConsentObjectsViewModel
import ai.ciris.mobile.shared.viewmodels.GrantDirectionState
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** **Manage consent, drawn and pressed** (CSD-053, CIRISClient#727). */
class ManageConsentScreenDrawnTest {

    private class Device : PeeringApi, ConsentWithdrawApi {
        var devices: suspend () -> List<OwnedNodeDto> = { listOf(OwnedNodeDto("key-a", isSelf = true), OwnedNodeDto("key-b", label = "Kitchen tablet")) }
        var says = NodeEdition.EDITION_1
        var answer: suspend () -> PeeringResponse = { PeeringResponse(grantAttestationId = "grant-new") }
        var revoke: suspend (String) -> RevokeGrantResponse = { RevokeGrantResponse(it, withdraws = "w-1") }
        val sent = mutableListOf<List<String>>()
        val revoked = mutableListOf<String>()

        override suspend fun ownedNodes() = OwnedNodesDto(owner = "me", nodes = devices())
        override suspend fun edition(nodeUrl: String) = says
        override suspend fun selfKeyRecord(nodeUrl: String, token: String?) = SignedKeyRecord(keyId = "key-of-$nodeUrl")
        override suspend fun peer(nodeUrl: String, token: String?, request: PeeringRequest): PeeringResponse { sent += request.attestationPrefixes; return answer() }
        override suspend fun removeContact(nodeUrl: String, keyId: String): RemoveContactResponse = throw UnsupportedOperationException()
        override suspend fun revokeGrant(nodeUrl: String, attestationId: String, token: String?): RevokeGrantResponse { revoked += attestationId; return revoke(attestationId) }
    }

    private val device = Device()
    private val granted = ConsentObjectsState(aToB = GrantDirectionState.GRANTED, bToA = GrantDirectionState.GRANTED, aToBGrantId = "grant-1")
    private lateinit var vm: ConsentObjectsViewModel

    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest fun arm() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        FirstRunKit.arm()
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
    }

    @AfterTest fun disarm() {
        LocalizationHelper.setManager(savedWords)
        FirstRunKit.disarm()
        stopViewModels(listOf(vm))
        Dispatchers.resetMain()
    }

    /** What an AI assistant may do is said only where one is attached (CSD-054): the routes behind the door are its own. */
    @Test
    fun withoutAnAssistantItsDoorIsNotDrawn() = draw(hasAgent = false) { scene ->
        scene.frames(4)
        assertTrue(drawn("btn_open_data_sharing") && !drawn("btn_open_user_consent"), "${FirstRunKit.registered.keys}")
    }

    private fun draw(initial: ConsentObjectsState = ConsentObjectsState(), hasAgent: Boolean = true, look: (FirstRunKit.Scene) -> Unit) {
        vm = ConsentObjectsViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), withdraw = device, peering = device, initialState = initial)
        FirstRunKit.Scene(900, 2400, 1f) { FirstRunKit.Themed { ManageConsentScreen(vm, onBack = {}, hasAgent = hasAgent) } }.use { scene ->
            scene.frames(4)
            look(scene)
        }
    }

    private fun drawn(tag: String) = tag in FirstRunKit.registered
    private fun text(tag: String): String = assertNotNull(FirstRunKit.registered[tag], "no $tag; drawn: ${FirstRunKit.registered.keys.sorted()}").text.orEmpty()
    private fun press(scene: FirstRunKit.Scene, tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "$tag can't be pressed; drawn: ${FirstRunKit.registered.keys.sorted()}")
        scene.frames(4)
    }

    private fun until(scene: FirstRunKit.Scene, tag: String) {
        val end = System.nanoTime() + 5_000_000_000L
        while (!drawn(tag)) {
            assertTrue(System.nanoTime() < end, "no $tag; drawn: ${FirstRunKit.registered.keys.sorted()}")
            scene.frames(1)
            Thread.sleep(10)
        }
    }

    // csd-case: CSD-053 nodes=ok
    // csd-case: CSD-053 nodes=failed
    @Test
    fun onlyAnAnswerThatNamedOneDeviceSaysToAddOne() {
        val gate = CompletableDeferred<Unit>()
        device.devices = { gate.await(); throw NodeRefusal(null, "sqlite: disk I/O error", 500) }
        draw { scene ->
            assertEquals("loading", text("state_manage_consent_nodes"))
            assertFalse(drawn("text_consent_need_two_nodes"), "nothing is known yet")
            assertTrue(DisabledControls.isDisabled("btn_manage_consent_refresh"))
            until(scene, "btn_manage_consent_refresh__reason")

            gate.complete(Unit)
            scene.frames(4)
            assertEquals("error", text("state_manage_consent_nodes"))
            assertTrue("Couldn't read this" in text("state_manage_consent_nodes__error"))
            assertFalse(FirstRunKit.registered.values.any { "sqlite" in it.text.orEmpty() || "500" in it.text.orEmpty() }, "the device's own words are no sentence")
            assertFalse(drawn("text_consent_need_two_nodes") || drawn("btn_consent_setup_peering") || drawn("btn_consent_revoke_peering"))
            assertTrue(drawn("btn_open_user_consent") && drawn("btn_open_data_sharing"), "the two doors don't wait for the pair")

            device.devices = { listOf(OwnedNodeDto("key-a", isSelf = true)) }
            press(scene, "btn_manage_consent_refresh")
            assertEquals("empty", text("state_manage_consent_nodes"))
            assertTrue(drawn("text_consent_need_two_nodes"))
        }
    }

    @Test
    fun aSetUpIsAskedFirstAndSaysWhatEachDeviceShares() = draw { scene ->
        assertEquals("populated", text("state_manage_consent_nodes"))
        press(scene, "btn_consent_setup_peering")
        assertEquals(0, device.sent.size, "nothing goes out before the yes")
        assertTrue("This device  ↔  Kitchen tablet" in text("manage_consent_setup_sheet_fact_1"))
        val shares = text("manage_consent_setup_sheet_fact_2")
        assertTrue("This device  →  Kitchen tablet: reasoning traces, capacity scores, who owns the device" in shares, shares)
        assertTrue("Kitchen tablet  →  This device: device status reports" in shares, shares)
        assertTrue(drawn("manage_consent_setup_sheet_fact_3") && drawn("manage_consent_setup_sheet_note"))

        press(scene, "btn_manage_consent_setup_sheet_cancel")
        assertEquals(0, device.sent.size)
        press(scene, "btn_consent_setup_peering")
        press(scene, "btn_manage_consent_setup_sheet_confirm")
        assertEquals(listOf(listOf("trace:", "capacity:", "self:delegates_to:"), listOf("health:")), device.sent, "once in each direction, and what the question named")
        assertEquals("granted", text("row_consent_a_to_b"))
        assertTrue(drawn("bar_consent_message"))
    }

    /** CC 4.5.13: withdrawing is a way out. One press, no question in between. */
    @Test
    fun aRevokeIsOnePress() = draw(granted) { scene ->
        press(scene, "btn_consent_revoke_peering")
        assertEquals(listOf("grant-1"), device.revoked)
        assertEquals(emptyList(), FirstRunKit.registered.keys.filter { it.startsWith("sheet_") })
        assertTrue(drawn("text_consent_withdrawn"))
        assertEquals("not set", text("row_consent_a_to_b"))
        assertTrue(drawn("btn_consent_setup_peering"), "and the way back is there")
    }

    @Test
    fun whatARevokeCameToOutlivesAReadThatFails() = draw(granted) { scene ->
        device.devices = { throw NodeRefusal(null, null, 503) }
        press(scene, "btn_consent_revoke_peering")
        assertEquals("error", text("state_manage_consent_nodes"))
        assertTrue(drawn("text_consent_withdrawn"), "the withdrawal was answered, whatever the pair's read did")
    }

    @Test
    fun aRefusalWithoutAReasonIsSaidInThisPagesWords() = draw(granted) { scene ->
        device.revoke = { throw NodeRefusal(null, "grant row locked by writer 7", 409) }
        press(scene, "btn_consent_revoke_peering")
        assertEquals("This device refused, so nothing was withdrawn. The permission is still active.", text("consent_revoke_refusal"))
        assertEquals("granted", text("row_consent_a_to_b"))
        device.revoke = { throw NodeRefusal("consent.grant_not_live", "x", 404) }
        press(scene, "btn_consent_revoke_peering")
        assertEquals("That is not a live consent grant on this device. It may already be withdrawn.", text("consent_revoke_refusal"))
    }

    // csd-case: CSD-053 edition=ok
    @Test
    fun aDeviceThatLinksNoTwoDevicesThisWaySaysSoInThePlaceOfSetUp() {
        device.says = NodeEdition.EDITION_2
        draw { scene ->
            assertFalse(drawn("btn_consent_setup_peering"))
            assertEquals("not_on_this_node", text("state_manage_consent_door"))
            assertEquals("Linking two devices this way isn't available on this device. Add the person by their contact code instead.", text("state_manage_consent_door__not_on_this_node"))
            device.says = NodeEdition.UNKNOWN
            press(scene, "btn_manage_consent_refresh")
            assertEquals("error", text("state_manage_consent_door"))
            assertFalse(drawn("btn_consent_setup_peering"), "an edition nobody read is no permission to try")
            device.says = NodeEdition.EDITION_1
            press(scene, "btn_manage_consent_refresh")
            assertTrue(drawn("btn_consent_setup_peering"))
            assertFalse(drawn("state_manage_consent_door"))
        }
    }

    @Test
    fun aGreyButtonSaysWhichOfItsCausesItIs() {
        draw { scene ->
            assertTrue(DisabledControls.isDisabled("btn_consent_revoke_peering"))
            assertTrue(drawn("text_consent_revoke_needs_grant"), "no grant is named")
            assertFalse(drawn("btn_manage_consent_revoke__reason"))
            val out = CompletableDeferred<PeeringResponse>()
            device.answer = { out.await() }
            press(scene, "btn_consent_setup_peering")
            press(scene, "btn_manage_consent_setup_sheet_confirm")
            assertTrue(DisabledControls.isDisabled("btn_consent_setup_peering"))
            until(scene, "btn_manage_consent_setup__reason")
            assertEquals("A change is still being made.", text("btn_manage_consent_setup__reason"))
            assertFalse(TestAutomation.triggerClick("btn_consent_setup_peering"), "and off is off for a test too")
            out.complete(PeeringResponse(grantAttestationId = "grant-new"))
            scene.frames(4)
            assertFalse(drawn("btn_manage_consent_setup__reason"))
            assertFalse(DisabledControls.isDisabled("btn_consent_revoke_peering"), "the grant has a name now")

            val back = CompletableDeferred<RevokeGrantResponse>()
            device.revoke = { back.await() }
            press(scene, "btn_consent_revoke_peering")
            until(scene, "btn_manage_consent_revoke__reason")
            assertEquals("A change is still being made.", text("btn_manage_consent_revoke__reason"))
            back.complete(RevokeGrantResponse("grant-new", withdraws = "w-2"))
            scene.frames(4)
            assertEquals(listOf("grant-new"), device.revoked, "sent once")
        }
    }

    @Test
    fun aNarrowerGrantIsDrawnAsNarrower() {
        device.answer = { PeeringResponse(grantAttestationId = "g", attestationPrefixes = listOf("capacity:", "new_kind:")) }
        draw { scene ->
            press(scene, "btn_consent_setup_peering")
            press(scene, "btn_manage_consent_setup_sheet_confirm")
            assertEquals("granted\nLess than was asked for. Only this is allowed: capacity scores, new_kind:.", text("row_consent_a_to_b"))
        }
    }

    @Test
    fun aSetUpWithoutAnAnswerIsAnErrorLineThatCanBePutAway() {
        device.answer = { throw IllegalStateException("connection reset") }
        draw { scene ->
            press(scene, "btn_consent_setup_peering")
            press(scene, "btn_manage_consent_setup_sheet_confirm")
            assertTrue(drawn("bar_consent_error"), "no answer is an error line, not the line of a set-up both answered")
            assertFalse(drawn("bar_consent_message"))
            press(scene, "btn_manage_consent_message_dismiss")
            assertFalse(drawn("bar_consent_error"))
        }
    }
}
