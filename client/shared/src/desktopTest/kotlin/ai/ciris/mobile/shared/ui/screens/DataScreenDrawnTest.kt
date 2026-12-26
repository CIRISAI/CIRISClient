package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.AccordSettingsData
import ai.ciris.mobile.shared.api.AccordSettingsUpdateResult
import ai.ciris.mobile.shared.api.AdapterLoadResult
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.CaptureSetting
import ai.ciris.mobile.shared.api.LensDeletionResult
import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.ResetAccountResult
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.DeletionProof
import ai.ciris.mobile.shared.models.DeletionSigningKey
import ai.ciris.mobile.shared.models.DeletionVerification
import ai.ciris.mobile.shared.models.TraceErasureResult
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.DataErasureBackend
import ai.ciris.mobile.shared.viewmodels.DataErasureController
import ai.ciris.mobile.shared.viewmodels.DataManagementViewModel
import ai.ciris.mobile.shared.viewmodels.ErasePrefill
import ai.ciris.mobile.shared.viewmodels.ReceiptCheckState
import ai.ciris.mobile.shared.viewmodels.ResetCheck
import ai.ciris.mobile.shared.viewmodels.ResetCheckStore
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * **Data, drawn and pressed** (CSD-039, CIRISClient#727, #701, #699). Nothing here erases or leaves this machine: every
 * home is a temporary directory and every act is answered by the test.
 */
class DataScreenDrawnTest {
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    private val home = Files.createTempDirectory("ciris-data-drawn").toFile()
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest fun arm() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest fun disarm() {
        FirstRunKit.disarm()
        LocalizationHelper.setManager(savedWords)
        stopViewModels(made)
        Dispatchers.resetMain()
        home.deleteRecursively()
    }

    private var edition = NodeEdition.EDITION_1
    private var lens: suspend () -> LensIdentifierData = { LensIdentifierData("abcdef0123456789", "a", true, null, null, 0, null) }
    private var settings: suspend () -> AccordSettingsData = { AccordSettingsData("abcdef0123456789", true, null, null, null, 0, 0, 0) }
    private var peers: suspend () -> List<LocalPeerState> = { emptyList() }
    private var change: suspend () -> AccordSettingsUpdateResult = { AccordSettingsUpdateResult(true, "ok", emptyList()) }
    private var enable: suspend () -> AdapterLoadResult = { error("not used") }
    private var delete: suspend () -> LensDeletionResult = { error("not used") }
    private var reset: suspend () -> ResetAccountResult = { error("not used") }

    private fun vm() = DataManagementViewModel(
        CIRISApiClient(baseUrl = "http://127.0.0.1:9"), SecureStorage(), EnvFileUpdater(home),
        readLensIdentifier = { lens() },
        readAccordSettings = { settings() },
        readNodeKeyId = { "k-1" },
        deleteStoredToken = { Result.success(Unit) },
        callResetAccount = { reset() },
        callDeleteLensTraces = { delete() },
        edition = { edition },
        nodeUrl = { "http://node.test:4243" },
        readNodeCapture = { CaptureSetting.ON },
        writeAccordSettings = { _, _, _ -> change() },
        readCanonicalPeers = { peers() },
        loadAccordAdapter = { enable() },
        resetCheckOverride = ResetCheck(object : ResetCheckStore {
            override suspend fun load(): String? = null
            override suspend fun save(value: String?) {}
        }) { null },
    ).also { made += it }

    private fun draw(vm: DataManagementViewModel = vm(), connectedTo: String? = null, onHome: (() -> Unit)? = null, look: (FirstRunKit.Scene) -> Unit) =
        FirstRunKit.Scene(900, 3600, 1f) {
            FirstRunKit.Themed { DataManagementScreen(vm, onNavigateBack = {}, onResetSetup = {}, hasAgent = true, edition = edition, connectedTo = connectedTo, onHome = onHome) }
        }.use { scene -> scene.frames(4); look(scene) }

    /** Starting over and erasing are for the device in the person's hand (CSD-084 section 2.0). */
    @Test
    fun connectedToAnotherDeviceNeitherStartOverNorEraseIsOffered() {
        var home = 0
        draw(connectedTo = "Study", onHome = { home++ }) {
            assertTrue(TestAutomation.triggerClick("btn_data_this_device")); assertEquals(1, home)
            assertEquals("Starting over and erasing everything work only on this device. The app is connected to Study.", text("txt_data_reset_elsewhere"))
            assertFalse(drawn("btn_reset_account") || drawn("btn_wipe_signing_key"))
        }
        draw { assertTrue(drawn("btn_reset_account") && drawn("btn_wipe_signing_key")); assertFalse(drawn("txt_data_reset_elsewhere") || drawn("btn_data_this_device")) }
    }

    private fun drawn(tag: String) = tag in FirstRunKit.registered
    private fun text(tag: String): String = assertNotNull(FirstRunKit.registered[tag], "no $tag; drawn: ${FirstRunKit.registered.keys.sorted()}").text.orEmpty()
    private fun press(scene: FirstRunKit.Scene, tag: String) {
        assertTrue(TestAutomation.triggerClick(tag), "$tag can't be pressed; drawn: ${FirstRunKit.registered.keys.sorted()}")
        scene.frames(30)
    }
    private fun no(status: Int, reasonId: String? = null, said: String? = null) = AnsweredError("API error: HTTP $status", NodeRefusal(reasonId, said, status))

    // csd-case: CSD-039 page=failed
    @Test
    fun aPageThatCouldNotBeReadSaysSoInWords() {
        lens = { throw no(500, said = "sqlite: disk I/O error") }
        draw { scene ->
            assertEquals("error", text("state_data_page"))
            assertTrue(text("data_error").startsWith("Couldn't read this"), text("data_error"))
            assertFalse(text("data_error").contains("500") || text("data_error").contains("sqlite"), text("data_error"))
            val gate = CompletableDeferred<Unit>()
            lens = { gate.await(); LensIdentifierData("abcdef0123456789", "a", true, null, null, 0, null) }
            press(scene, "btn_refresh")
            assertEquals("loading", text("state_data_page"))
            assertFalse(drawn("data_error") || drawn("data_loaded"), "nothing of the last answer stands while this one is out")
            gate.complete(Unit)
            scene.frames(4)
            assertEquals("populated", text("state_data_page"))
        }
    }

    /** The sharing card stands on the page when its read failed too: it says why, in words, and only a missing adapter offers Enable. */
    @Test
    fun theSharingCardSaysWhyItWasNotReadAndShowsNothingOfTheRawAnswer() {
        val stopped = AnsweredError.of("API error: HTTP 423 Locked", 423, """{"detail":{"kind":"stopped_by_owner","message":"stopped"}}""", carriedSession = true)
        val broke = no(500, said = "sqlite: disk I/O error")
        val sentences = mapOf(
            stopped to "Your AI assistant on this device is stopped. It stays stopped until its owner resumes it.",
            no(401) to "Your session is no longer valid. Sign in again to continue.",
            broke to "Couldn't read this\nNothing here is a reading until this works. Try refreshing.",
        )
        val read = lens
        for ((answer, sentence) in sentences) {
            lens = { throw answer }
            draw { assertEquals(listOf(sentence, sentence), listOf(text("data_error"), text("data_accord_error")), "the page's own read: ${answer.message}") }
            lens = read
            settings = { throw answer }
            draw {
                assertEquals(sentence, text("data_accord_error"), "the settings alone: ${answer.message}")
                assertFalse(drawn("data_error") || drawn("btn_enable_accord"))
            }
        }
        settings = { throw no(404) }
        draw { assertTrue(drawn("btn_enable_accord") && !drawn("data_accord_error"), "the adapter isn't loaded") }
    }

    @Test
    fun onEdition2NoCanonicalPeerIsNamed() {
        edition = NodeEdition.EDITION_2
        draw {
            assertTrue(drawn("community_consent_state"))
            assertFalse(drawn("community_peer_state") || drawn("community_pending") || drawn("txt_data_community_peer_unread"))
        }
    }

    @Test
    fun aPeerReadThatFailedIsNotSaidToBePending() {
        peers = { throw no(500) }
        draw { scene ->
            assertTrue(drawn("txt_data_community_peer_unread"))
            assertFalse(drawn("community_pending"))
            peers = { emptyList() }
            press(scene, "btn_refresh")
            assertTrue(drawn("community_pending"), "the device's answer that it names none")
            assertFalse(drawn("txt_data_community_peer_unread"))
        }
    }

    @Test
    fun whatAChangeCameToIsSaidBesideItsControlAndNotAsThePagesError() {
        change = { AccordSettingsUpdateResult(false, "API error: HTTP 403", emptyList(), refusal = no(403)) }
        draw { scene ->
            press(scene, "switch_consent")
            assertEquals("http.403", text("txt_data_capture_write"))
            change = { AccordSettingsUpdateResult(false, "Error: timeout", emptyList(), noAnswer = true) }
            press(scene, "switch_consent")
            assertEquals("no_answer", text("txt_data_capture_write"))
            assertFalse(drawn("data_error"))
            assertEquals("populated", text("state_data_page"))
        }
    }

    @Test
    fun whatEnableCameToIsSaidUnderEnable() {
        settings = { throw no(404) }
        enable = { AdapterLoadResult(false, null, "API error: HTTP 403", refusal = no(403)) }
        draw { scene ->
            press(scene, "btn_enable_accord")
            assertEquals("http.403", text("txt_data_capture_write"))
            assertTrue(drawn("btn_enable_accord"))
            assertFalse(drawn("data_error"))
            enable = { AdapterLoadResult(false, null, "Error: reset", noAnswer = true) }
            press(scene, "btn_enable_accord")
            assertEquals("no_answer", text("txt_data_capture_write"))
        }
    }

    // csd-case: CSD-039 delete=refused
    // csd-case: CSD-039 delete_result=refused
    @Test
    fun aRefusedDeletionSaysWhyOnceAndInWords() {
        delete = { LensDeletionResult(false, null, "error", "API error: HTTP 429", false, false, refusal = no(429, "rate_limit_exceeded", "Rate limit exceeded")) }
        draw { scene ->
            press(scene, "btn_delete_traces")
            press(scene, "btn_delete_traces_confirm")
            val said = text("data_lens_deletion_refused")
            assertTrue(said.contains("Deletion failed") && said.contains(FirstRunKit.english.getString("mobile.state_too_many_requests")), said)
            assertFalse(said.contains("429") || said.contains("Rate limit exceeded"), said)
            assertFalse(drawn("data_error"), "and only there")
        }
    }

    /** Assistant 3.1.3 asks nobody to delete, because it can't: that is said, and nothing of a failure. */
    @Test
    fun aDeletionThatAskedNobodySaysThatAndNotThatItFailed() {
        delete = { LensDeletionResult(false, "a1", "not_sent", "Nothing was sent.", false, false, refusal = no(200, null, "Nothing was sent.")) }
        draw { scene ->
            press(scene, "btn_delete_traces")
            press(scene, "btn_delete_traces_confirm")
            assertTrue(text("txt_data_lens_not_sent").startsWith("Nothing was sent. This version can't ask other machines"), text("txt_data_lens_not_sent"))
            assertFalse(drawn("data_lens_deletion_refused") || drawn("data_lens_deletion_requested") || drawn("data_error"))
        }
    }

    @Test
    fun aStartOverThisAppCouldNotFinishSaysWhatToDo() {
        reset = { ResetAccountResult(true, "done", true) }
        val vm = vm()
        draw(vm) { scene ->
            vm.factoryReset(onSuccess = { error("this app could not restart itself") })
            scene.frames(4)
            assertTrue(text("data_error").startsWith("CIRIS on this device did not come back after starting over."), text("data_error"))
            assertTrue(text("data_error").contains("then open CIRIS again"), text("data_error"))
            assertFalse(text("data_error").contains("could not restart itself"))
        }
    }

    // ── The erasure and the receipt, each section alone ──────────────────────

    private class Backend(val erase: suspend () -> TraceErasureResult, val verify: suspend (DeletionProof) -> DeletionVerification) : DataErasureBackend {
        override suspend fun eraseAgentTraces(agentIdHash: String, reason: String) = erase()
        override suspend fun deletionSigningKey() = DeletionSigningKey("agent-k1", "/v1/verification/keys/agent-k1.pub", "Ed25519")
        override suspend fun deletionPublicKey(keyId: String) = "AAAA"
        override suspend fun verifyDeletionProof(proof: DeletionProof) = verify(proof)
    }

    private fun controller(erase: suspend () -> TraceErasureResult = { error("not used") }, verify: suspend (DeletionProof) -> DeletionVerification = { error("not used") }) =
        DataErasureController(Backend(erase, verify), CoroutineScope(Dispatchers.Unconfined))

    // csd-case: CSD-039 erase=refused
    // csd-case: CSD-039 erase_result=refused
    @Test
    fun anErasureThisDeviceDoesNotServeYetIsSaidInWordsAndNotAsAStatus() {
        val c = controller(erase = { throw NodeRefusal("erasure_not_in_62", "erase-agent-traces is not in this build", 501) })
        FirstRunKit.Scene(900, 1600, 1f) { FirstRunKit.Themed { NodeTraceErasureSection(c, ErasePrefill()) } }.use { scene ->
            c.eraseAgentTraces("abcdef", "asked")
            scene.frames(4)
            assertTrue(text("data_erase_refused").contains("Erasing this isn't available on this device yet."), text("data_erase_refused"))
            assertFalse(text("data_erase_refused").contains("501") || text("data_erase_refused").contains("this build"), text("data_erase_refused"))
        }
        // Who may erase is this page's own sentence, whatever the id says.
        val other = controller(erase = { throw NodeRefusal("auth.x", null, 403) })
        FirstRunKit.Scene(900, 1600, 1f) { FirstRunKit.Themed { NodeTraceErasureSection(other, ErasePrefill()) } }.use { scene ->
            other.eraseAgentTraces("abcdef", "asked")
            scene.frames(4)
            assertTrue(text("data_erase_refused").startsWith("Only this device's owner can erase traces"), text("data_erase_refused"))
        }
    }

    @Test
    fun aVerdictGoesWithThePastedTextWhenTheSectionGoes() {
        val c = controller(verify = { p -> DeletionVerification(valid = true, deletionId = p.deletionId) })
        var shown by mutableStateOf(true)
        FirstRunKit.Scene(900, 1600, 1f) { FirstRunKit.Themed { if (shown) DeletionReceiptSection(c) } }.use { scene ->
            scene.frames(4)
            c.checkReceipt(
                """{"deletion_id": "del-7", "user_identifier": "ada@example.org", "sources_deleted": {"sql": {"total_records_deleted": 15}},
                    "deleted_at": "2026-09-01T10:00:00+00:00", "signature": "c2ln", "public_key_id": "agent-k1"}""",
            )
            scene.frames(4)
            assertIs<ReceiptCheckState.Checked>(c.receiptCheck.value)
            assertTrue(drawn("data_receipt_verdict"))
            shown = false
            scene.frames(4)
            shown = true
            scene.frames(4)
            assertEquals(ReceiptCheckState.Idle, c.receiptCheck.value)
            assertFalse(drawn("data_receipt_verdict"), "a verdict over no text")
        }
    }
}
