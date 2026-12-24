package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.NodeProfile
import ai.ciris.mobile.shared.models.federation.ClaimRemoteResponse
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.ClaimNodeScreen
import ai.ciris.mobile.shared.ui.screens.HelpLinks
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Claim by code: a minor band on record, and the claim never starts** (Eric 2026-12-11, CIRISClient#357;
 * CC 3.2: a binding whose owner a row on record places in a minor band counts for nothing, and an owner with no
 * band on record counts). The band is the signed-in person's own, read from their own node before anything is
 * typed, and again in the one place the claim is sent. Every test counts the claims that left.
 */
class ClaimNodeMinorRefusalTest {

    private var savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
    private val viewModels = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedNodeUrl = CIRISApiClient.LOCAL_NODE_URL
        // The view model reloads owned-nodes on init: point it at nothing.
        CIRISApiClient.setLocalNodeUrl(CLOSED)
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        CIRISApiClient.setLocalNodeUrl(savedNodeUrl)
        stopViewModels(viewModels)
        viewModels.clear()
        Dispatchers.resetMain()
    }

    private val target = NodeProfile(id = "n1", name = "n1", baseUrl = CLOSED, pinnedKeyId = "node-key", pinnedPubkeyBase64 = "AAAA")

    /** A view model whose band read answers [band] (or throws when null), and whose claim is counted, never sent. */
    private class Rig(val vm: NodeSwitcherViewModel, val claims: MutableList<String>, val reads: IntArray)

    private fun rig(band: String?): Rig {
        val claims = mutableListOf<String>()
        val reads = IntArray(1)
        val vm = NodeSwitcherViewModel(
            CIRISApiClient(CLOSED, null),
            ageBandReader = { reads[0]++; band ?: error("no answer") },
            // Refused by the target (no role), so nothing after the claim is exercised here.
            claimSender = { code, _, _, _ -> claims += code; ClaimRemoteResponse(role = null, error = "pin_invalid") },
        ).also { viewModels += it }
        return Rig(vm, claims, reads)
    }

    // csd-case: CSD-085 ownership_result=adult_required
    // csd-case: CSD-085 age_seen=ok
    @Test
    fun everyMinorBandOnRecordEndsBeforeTheClaimIsSent() = runBlocking {
        for (band in MINOR_BANDS) {
            DebugLogBuffer.clear()
            val r = rig(band)
            r.vm.sendClaim(target, "CIRIS-V1-CODE", "1234-5678", "self")
            assertEquals(emptyList(), r.claims, "$band: no claim leaves this device")
            assertEquals(ClaimAgeGate.ADULT_REQUIRED, r.vm.claimAge.value, band)
            val b = r.vm.bootstrap.value
            assertFalse(b.claimInProgress, "a refusal is not a claim in flight")
            assertNull(b.claimError, "a refusal, never a failure")
            assertNull(b.claimFailure)
            assertNull(b.claimedRole)
            // The public door is shut too, before any of its own checks.
            r.vm.claimAdmin(target, claimPin = "1234-5678")
            assertEquals(emptyList(), r.claims)
            assertNull(r.vm.bootstrap.value.claimError)
            // Whoever is given the log for support reads that no claim went out, and not how old the person is.
            val log = DebugLogBuffer.entries.value.map { it.message }
            assertTrue(log.any { it == "[claimAdmin] not started" }, "$log")
            assertEquals(emptyList(), log.filter { "adult" in it || band in it }, band)
        }
    }

    // The control: the same call with no minor band on record DOES send the claim, so the empty list above is the
    // refusal's doing. `unknown` is no band on record (and what 0.6 reads for a self-declared adult, #379): such a
    // person is never refused.
    // csd-case: CSD-085 age_seen=ok
    // csd-case: CSD-085 age_seen=failed
    @Test
    fun anAdultNoBandOnRecordAndAReadWithNoAnswerAllClaim() = runBlocking {
        for ((band, gate) in listOf("adult" to ClaimAgeGate.OPEN, "unknown" to ClaimAgeGate.OPEN, "18_plus" to ClaimAgeGate.OPEN, null to ClaimAgeGate.UNREADABLE)) {
            val r = rig(band)
            r.vm.sendClaim(target, "CIRIS-V1-CODE", "1234-5678", "self")
            assertEquals(listOf("CIRIS-V1-CODE"), r.claims, "band=$band: the claim is sent")
            assertEquals(gate, r.vm.claimAge.value)
            assertEquals(1, r.reads[0], "the band is read once, before the claim")
        }
    }

    @Test
    fun onlyAMinorBandRefuses() {
        for (band in listOf("minor", "under_13", "13_15", "16_17")) assertEquals(ClaimAgeGate.ADULT_REQUIRED, claimAgeGate(band), band)
        for (band in listOf("adult", "unknown", "", "18_plus", "declined")) assertEquals(ClaimAgeGate.OPEN, claimAgeGate(band), band)
    }

    // csd-case: CSD-085 ownership_result=adult_required
    @Test
    fun theScreenDrawsTheRefusalInPlaceOfTheFormAndKeepsHelpInReach() {
        val r = rig("16_17")
        val opened = mutableListOf<String>()
        FirstRunKit.Scene(390, 844, 2f) {
            FirstRunKit.Themed { ClaimNodeScreen(viewModel = r.vm, onBack = {}, openBrowser = { opened += it }) }
        }.use { s ->
            s.frames(30)
            val seen = FirstRunKit.registered
            assertNotNull(seen["card_claim_node_refused"], "the refusal is drawn: ${seen.keys.sorted()}")
            assertEquals("CIRIS doesn't support accounts for people under 18 yet", seen["card_claim_node_refused__title"]?.text)
            for (gone in listOf("input_claim_node_code", "input_claim_node_pin", "input_claim_node_displayname", "btn_claim_node_submit", "radio_cohort_self")) {
                assertNull(seen[gone], "$gone is not drawn for a refused person")
            }
            assertTrue(TestAutomation.triggerClick("btn_claim_node_refused_help")); s.frames(5)
            assertEquals(listOf(HelpLinks.DOCS), opened, "the documentation stays in reach")
            assertNull(seen["btn_claim_node_refused_report"], "the issue tracker is not offered on a refusal")
            assertEquals(emptyList(), r.claims)
        }
    }

    // The control for the screen: with no band on record the form is drawn and the refusal is not.
    // csd-case: CSD-085 age_seen=ok
    @Test
    fun aPersonWithNoBandOnRecordIsNeverShownTheRefusal() {
        val r = rig("unknown")
        FirstRunKit.Scene(390, 844, 2f) {
            FirstRunKit.Themed { ClaimNodeScreen(viewModel = r.vm, onBack = {}) }
        }.use { s ->
            s.frames(30)
            val seen = FirstRunKit.registered
            assertNull(seen["card_claim_node_refused"])
            assertNotNull(seen["input_claim_node_code"], "the form is drawn: ${seen.keys.sorted()}")
            // The node's one-time PIN is typed and never read back.
            TestAutomation.requestTextInput("input_claim_node_pin", "1234-5678", clearFirst = true); s.frames(5)
            assertNull(TestAutomation.textInputRequests.value, "the field took the PIN")
            assertNull(TestAutomation.inputValue("input_claim_node_pin"))
            assertNull(FirstRunKit.registered["input_claim_node_pin"]?.text)
        }
    }

    private companion object {
        const val CLOSED = "http://127.0.0.1:1"
    }
}
