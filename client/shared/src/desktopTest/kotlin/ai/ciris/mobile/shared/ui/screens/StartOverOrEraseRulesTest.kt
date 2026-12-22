package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.ResetAccountResult
import ai.ciris.mobile.shared.api.WipeSigningKeyResult
import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ActOutcome
import ai.ciris.mobile.shared.viewmodels.ActOutcomeState
import ai.ciris.mobile.shared.viewmodels.DataManagementViewModel
import ai.ciris.mobile.shared.viewmodels.ResetCheck
import ai.ciris.mobile.shared.viewmodels.ResetCheckStore
import ai.ciris.mobile.shared.viewmodels.UnknownActKind
import ai.ciris.mobile.shared.viewmodels.stopViewModels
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * WHAT FOLLOWS THE NODE (CSD-039 section 1.1): the third fact of both confirms follows `node:reset-ends-ownership`, on
 * and off, and a node that refuses has erased nothing, so nothing restarts and nothing is checked after a restart.
 */
class StartOverOrEraseRulesTest {
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    private val home = Files.createTempDirectory("ciris-start-over-rules").toFile()

    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()); FirstRunKit.arm() }
    @AfterTest fun tearDown() {
        stopViewModels(made); Dispatchers.resetMain(); FirstRunKit.disarm(); home.deleteRecursively()
    }

    private class MemoryStore : ResetCheckStore {
        var value: String? = null
        override suspend fun load() = value
        override suspend fun save(value: String?) { this.value = value }
    }

    private fun vm(store: MemoryStore, reset: ResetAccountResult? = null, wipe: WipeSigningKeyResult? = null) = DataManagementViewModel(
        noNode("sess:test"), SecureStorage(), EnvFileUpdater(home),
        readLensIdentifier = { LensIdentifierData("abcdef0123456789", "a", false, null, null, 0, null) },
        readAccordSettings = { throw RuntimeException("no accord") },
        readNodeKeyId = { "k-1" },
        deleteStoredToken = { error("a refused act forgets nothing") },
        callWipeSigningKey = { wipe!! },
        callResetAccount = { reset!! },
        readSetupRequired = { true },
        resetCheckOverride = ResetCheck(store) { null },
    ).also { made += it }

    private fun text(tag: String) = assertNotNull(FirstRunKit.registered[tag], "$tag: ${FirstRunKit.registered.keys}").text.orEmpty()

    // ── The feature, both sides ──────────────────────────────────────────────

    @Test
    fun theFeatureIsReadFromTheNodesListAndFromNothingElse() {
        assertEquals("node:reset-ends-ownership", Capability.NODE_RESET_ENDS_OWNERSHIP)
        val lists = NodeCapabilities(null, features = setOf("node:reset-ends-ownership"))
        assertTrue(lists.hasFeature(Capability.NODE_RESET_ENDS_OWNERSHIP))
        val other = NodeCapabilities(null, features = setOf(Capability.NODE_RESET_CLEARS_ASSISTANT_FILES))
        assertFalse(other.hasFeature(Capability.NODE_RESET_ENDS_OWNERSHIP), "clearing the files does not say it signs")
        assertFalse(NodeCapabilities.UNDECLARED.hasFeature(Capability.NODE_RESET_ENDS_OWNERSHIP))
        assertFalse(NodeCapabilities.UNREACHABLE.hasFeature(Capability.NODE_RESET_ENDS_OWNERSHIP))
    }

    private fun thirdFacts(ends: Boolean): Pair<String, String> {
        val v = vm(MemoryStore())
        FirstRunKit.Scene(1280, 900, 1f) {
            FirstRunKit.Themed {
                DataManagementScreen(v, onNavigateBack = {}, onResetSetup = {}, resetClearsAssistantFiles = true, resetEndsOwnership = ends)
            }
        }.use { s ->
            loaded(s)
            assertTrue(TestAutomation.triggerClick("btn_reset_account"))
            s.frames(120)
            val start = text("reset_fact_3")
            assertTrue(TestAutomation.triggerClick("btn_reset_cancel"))
            s.frames(60)
            assertTrue(TestAutomation.triggerClick("btn_wipe_signing_key"))
            s.frames(120)
            return start to text("wipe_key_fact_3")
        }
    }

    @Test
    fun withTheFeatureBothConfirmsSayTheOwnershipEnds() {
        val (start, erase) = thirdFacts(ends = true)
        assertEquals("This also ends your ownership of this device. You can claim it again during setup. It can't be undone.", start)
        assertEquals("This also ends your ownership of this device. It can't be undone.", erase)
    }

    @Test
    fun withoutItBothSayNothingIsSignedAndNothingIsSaidOfTheOwnership() {
        val (start, erase) = thirdFacts(ends = false)
        assertEquals(start, erase)
        assertTrue(start.contains("nothing is signed as you") && start.contains("cannot be undone"), start)
        assertFalse(start.contains("ownership"), start)
    }

    // ── A refusal erased nothing ─────────────────────────────────────────────

    private fun drawnRefusal(v: DataManagementViewModel): String = FirstRunKit.Scene(1280, 2400, 1f) {
        FirstRunKit.Themed {
            StartOverOrEraseSection(
                startOverStays = emptyList(), eraseStays = emptyList(), isStartingOver = false, isErasing = false, locked = false,
                unknownAct = null, onReread = {}, refusal = v.actRefusal.value, onStartOver = {}, onErase = {},
            )
        }
    }.use { s ->
        s.frames(8)
        text("txt_data_act_refused")
    }

    // csd-case: CSD-039 reset=refused
    @Test
    fun aRefusedStartOverIsSaidWithItsReasonAndNothingRestarts() {
        val store = MemoryStore()
        val v = vm(store, reset = ResetAccountResult(false, "API error: HTTP 503", false, reasonId = "auth.owner_gate.not_owner"))
        v.factoryReset()
        val r = assertNotNull(v.actRefusal.value)
        assertEquals(UnknownActKind.RESET_ACCOUNT, r.kind)
        assertEquals("auth.owner_gate.not_owner", r.reasonId)
        assertFalse(v.resetSuccess.value, "no restart")
        assertNull(store.value, "no check after a restart that does not happen")
        assertNull(v.leftover.value)
        assertNull(v.unknownAct.value, "a refusal is known")
        assertTrue(drawnRefusal(v).startsWith("This device refused, so nothing was erased."), drawnRefusal(v))
        v.refresh()
        assertNull(v.actRefusal.value, "a refresh takes it away")
    }

    // csd-case: CSD-039 wipe=refused
    @Test
    fun aRefusedEraseIsSaidWithItsReasonAndNothingRestarts() {
        val store = MemoryStore()
        val v = vm(store, wipe = WipeSigningKeyResult(false, "API error: HTTP 500", false, reasonId = "auth.owner_gate.not_owner"))
        v.wipeSigningKey()
        assertEquals(UnknownActKind.WIPE_KEY, v.actRefusal.value?.kind)
        assertFalse(v.wipeSigningKeySuccess.value)
        assertNull(store.value)
        assertNull(v.unknownAct.value)
        assertTrue(drawnRefusal(v).startsWith("This device refused, so nothing was erased."))
    }

    // ── The page while an act runs, and the answer's spare line ──────────────

    @Test
    fun whileOneRunsNeitherCanBePressedAndItsOwnNameIsUsed() {
        var pressed = 0
        FirstRunKit.Scene(1280, 800, 1f) {
            FirstRunKit.Themed {
                StartOverOrEraseSection(
                    startOverStays = emptyList(), eraseStays = emptyList(), isStartingOver = true, isErasing = false, locked = false,
                    unknownAct = null, onReread = {}, refusal = null, onStartOver = { pressed++ }, onErase = { pressed++ },
                )
            }
        }.use { s ->
            s.frames(8)
            assertEquals("Starting over…", text("btn_reset_account"))
            assertEquals("Erase everything", text("btn_wipe_signing_key"))
            TestAutomation.triggerClick("btn_reset_account"); TestAutomation.triggerClick("btn_wipe_signing_key")
            assertEquals(0, pressed)
        }
    }

    @Test
    fun theAnswerHasRoomForOneMoreLineAndDrawsNoneUntilItIsGiven() {
        fun note(key: String?): String? {
            FirstRunKit.registered.clear()
            FirstRunKit.Scene(500, 800, 1f) {
                FirstRunKit.Themed {
                    ActOutcomeSheet(ActOutcome(UnknownActKind.WIPE_KEY, ActOutcomeState.STAYED, listOf("x"), "d", noteKey = key)) {}
                }
            }.use { s ->
                s.frames(60)
                return FirstRunKit.registered["data_act_leftover_note"]?.text
            }
        }
        assertNull(note(null))
        assertEquals("Your other apps and files are not affected.", note("mobile.data_other_apps_kept"))
    }

    // ── A phone's sign-in erase takes the skills too ─────────────────────────

    @Test
    fun onlyAComputerSaysImportedSkillsStay() {
        fun said(skillsStay: Boolean): String = FirstRunKit.Scene(411, 800, 1f) {
            FirstRunKit.Themed { EraseEverythingDialog(skillsStay = skillsStay, onConfirm = {}, onDismiss = {}) }
        }.use { s -> s.frames(60); text("txt_erase_dialog_body") }
        assertTrue(said(true).contains("Skills you imported stay on this device."))
        assertFalse(said(false).contains("kills"), "Android and iOS delete the whole CIRIS home")
    }
}
