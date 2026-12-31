package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.ResetAccountResult
import ai.ciris.mobile.shared.api.WipeSigningKeyResult
import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.models.capability.NodeCapabilities
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.Platform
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
        assertEquals("This also ends your ownership of this device. You can claim it again during setup. Afterwards this device has no owner: whoever sets it up next owns it. It can't be undone.", start)
        assertEquals("This also ends your ownership of this device. Afterwards this device has no owner: whoever sets it up next owns it. It can't be undone.", erase)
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

    // ── The page while an act runs ───────────────────────────────────────────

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

    // ── What the answer says stayed (CIRISServer 0.7.7) ──────────────────────

    private fun <T> outcome(o: ActOutcome, read: () -> T): T {
        FirstRunKit.registered.clear()
        return FirstRunKit.Scene(500, 900, 1f) { FirstRunKit.Themed { ActOutcomeSheet(o) {} } }.use { s -> s.frames(60); read() }
    }

    private fun erased(places: List<String> = emptyList(), ownershipKept: Boolean = false) =
        ActOutcome(UnknownActKind.WIPE_KEY, ActOutcomeState.STAYED, emptyList(), "d", places = places, ownershipKept = ownershipKept)

    private fun vmErasing(store: MemoryStore, wipe: WipeSigningKeyResult) = DataManagementViewModel(
        noNode("sess:test"), SecureStorage(), EnvFileUpdater(home),
        readLensIdentifier = { LensIdentifierData("abcdef0123456789", "a", false, null, null, 0, null) },
        readAccordSettings = { throw RuntimeException("no accord") },
        readNodeKeyId = { "k-1" },
        deleteStoredToken = { Result.success(Unit) },
        callWipeSigningKey = { wipe },
        readSetupRequired = { true },
        resetCheckOverride = ResetCheck(store) { false },
    ).also { made += it }

    private val general = "Something else is still on this device."

    /** What the bundle says for [key], or [otherwise]: the server's 0.7.7 sentences arrive in their own change. */
    private fun worded(key: String, otherwise: String) = FirstRunKit.english.getString(key).takeIf { it != key } ?: otherwise

    @Test
    fun aKeyThatMayRemainIsSaidFirstAndMarkedAndNoIdIsShownRawOrDropped() {
        val ids = listOf("imported_skills", "skill_drafts", "assistant_keys", "assistant_signing_secret", "assistant_folder_not_checked", "assistant_debug_recording", "a_place_from_later")
        assertEquals(listOf(true, true, true, true, false, false, false), placesSaid(ids).map { it.attention }, "a key, a secret or a conversation first")
        assertEquals(
            setOf("mobile.data_left_imported_skills", "mobile.data_left_skill_drafts", "mobile.data_left_assistant_keys",
                "mobile.data_left_assistant_signing_secret", "mobile.data_left_assistant_folder_not_checked",
                "mobile.data_left_assistant_debug_recording", "mobile.data_left_a_place_from_later"),
            placesSaid(ids).map { it.key }.toSet(), "each asked for by its id, none dropped",
        )
        outcome(erased(ids)) {
            assertEquals("Your CIRIS data was erased", text("sheet_data_act_leftover"))
            listOf("assistant_keys", "assistant_signing_secret", "assistant_folder_not_checked", "assistant_debug_recording").forEach {
                assertTrue(text("data_act_leftover_fact_1").contains(worded("mobile.data_left_$it", general)), it)
            }
            val rest = text("data_act_leftover_fact_2")
            assertTrue(rest.contains(worded("mobile.data_left_imported_skills", general)), rest)
            assertTrue(rest.contains(general), "an id with no words is said in general: $rest")
            val all = FirstRunKit.registered.values.mapNotNull { it.text }
            ids.forEach { id -> assertFalse(all.any { it.contains(id) }, "raw: $id") }
            assertFalse(all.any { it.contains("Everything was erased", ignoreCase = true) })
        }
    }

    @Test
    fun placesStopTheRestartUntilTheyAreReadAndAreSaidAgainAfterIt() = kotlinx.coroutines.runBlocking<Unit> {
        val store = MemoryStore()
        val v = vmErasing(store, WipeSigningKeyResult(true, "done", true, answered = true, places = listOf("assistant_keys")))
        v.wipeSigningKey()
        assertEquals(listOf("assistant_keys"), v.leftover.value?.places)
        assertFalse(v.wipeSigningKeySuccess.value, "said before the restart takes the screen away")
        v.continueAfterLeftover()
        assertTrue(v.wipeSigningKeySuccess.value)
        val r = assertNotNull(ResetCheck(store) { false }.check(isFirstRun = true))
        assertEquals(listOf("assistant_keys"), r.places)
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(600, 800, 1f) { FirstRunKit.Themed { ResetCheckSheet(r) {} } }.use { s ->
            s.frames(8)
            assertEquals("Needs your attention: " + worded("mobile.data_left_assistant_keys", general), text("txt_reset_check_attention"))
            assertFalse(text("txt_reset_check_verdict").contains("everything", ignoreCase = true))
        }
    }

    @Test
    fun noPlacesSaidIsAnOlderNodeAndAnEmptyListIsNothingLeft() {
        for (places in listOf<List<String>?>(null, emptyList())) {
            val v = vmErasing(MemoryStore(), WipeSigningKeyResult(true, "done", true, answered = true, places = places))
            v.wipeSigningKey()
            assertNull(v.leftover.value)
            assertTrue(v.wipeSigningKeySuccess.value)
        }
        assertTrue("mobile.data_imported_skills_stay" in resetSaid(hasAgent = true, clears = true, windows = false, wipe = true).note, "today's notes stay")
    }

    @Test
    fun aHostedEraseThatKeptTheOwnershipIsOneMoreLineAndNotAFailure() {
        val store = MemoryStore()
        val v = vmErasing(store, WipeSigningKeyResult(true, "done", true, answered = true, reasonId = "system_data.ownership_not_ended"))
        v.wipeSigningKey()
        val o = assertNotNull(v.leftover.value, "said before the restart")
        assertTrue(o.ownershipKept)
        assertNull(v.actRefusal.value)
        assertNotNull(store.value, "the erase happened, so it is checked after the restart")
        outcome(o) {
            assertEquals("Your CIRIS data was erased", text("sheet_data_act_leftover"))
            assertEquals(FirstRunKit.english.getString("system_data.ownership_not_ended"), text("data_act_leftover_note"), "asked for by its id")
        }
        outcome(erased(listOf("imported_skills"))) { assertFalse("data_act_leftover_note" in FirstRunKit.registered) }
    }

    @Test
    fun anOwnershipThatCouldNotBeEndedErasedNothingHoweverItIsSent() {
        // A 2xx that says it did not succeed, and a 5xx: both carry the id.
        for (answered in listOf(true, false)) {
            val store = MemoryStore()
            val v = vm(store, wipe = WipeSigningKeyResult(false, "m", false, answered = answered, reasonId = "system_data.ownership_end_failed"))
            v.wipeSigningKey()
            assertEquals("system_data.ownership_end_failed", v.actRefusal.value?.reasonId)
            assertNull(v.leftover.value, "not 'did not complete'")
            assertNull(store.value)
            assertFalse(v.wipeSigningKeySuccess.value)
        }
    }

    @Test
    fun theNewMembersAreReadFromTheWire() = kotlinx.coroutines.runBlocking<Unit> {
        var status = 200
        var answer = """{"data":{"success":true,"message":"m","reason_id":"system_data.ownership_not_ended","not_removed":[],"not_removed_places":[{"id":"imported_skills"},{"id":"later","more":1}]}}"""
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val b = answer.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(status, b.size.toLong())
                ex.responseBody.use { it.write(b) }
            }
            start()
        }
        try {
            val c = ai.ciris.mobile.shared.api.CIRISApiClient("http://127.0.0.1:${server.address.port}", "sess:test")
            for ((places, reason) in listOf(c.wipeSigningKey().let { it.places to it.reasonId }, c.resetAccount().let { it.places to it.reasonId })) {
                assertEquals(listOf("imported_skills", "later"), places)
                assertEquals("system_data.ownership_not_ended", reason)
            }
            answer = """{"data":{"success":true,"message":"m"}}"""
            assertNull(c.wipeSigningKey().places, "an older node: not an empty list")
            status = 503
            answer = """{"error":"e","reason_id":"system_data.ownership_end_failed"}"""
            val r = c.resetAccount()
            assertFalse(r.noAnswer, "a reason id is a refusal, even on a 5xx")
            assertEquals("system_data.ownership_end_failed", r.reasonId)
        } finally {
            server.stop(0)
        }
    }

    // ── A phone's sign-in erase takes the skills too ─────────────────────────

    @Test
    fun aHaltInForceIsSaidInTheSignInConfirmAndNothingIsSaidWithoutOne() {
        fun said(halted: Boolean): String = FirstRunKit.Scene(411, 900, 1f) {
            FirstRunKit.Themed { EraseEverythingDialog(skillsStay = false, onConfirm = {}, onDismiss = {}, readHalted = { halted }) }
        }.use { s -> s.frames(60); text("txt_erase_dialog_body") }
        assertTrue(said(true).endsWith(FirstRunKit.english.getString("mobile.constitutional_halt_active")))
        assertFalse(said(false).contains("halt", ignoreCase = true))
    }

    @Test
    fun aHaltInForceIsSaidInBothConfirmsOfTheDataPageAndOnlyThen() {
        val halt = FirstRunKit.english.getString("mobile.constitutional_halt_active")
        fun notes(halted: Boolean, hasAgent: Boolean): List<String?> = listOf("reset", "wipe_key").map { tag ->
            FirstRunKit.registered.clear()
            FirstRunKit.Scene(1280, 900, 1f) {
                FirstRunKit.Themed {
                    val said = resetSaid(hasAgent = hasAgent, clears = true, windows = false, wipe = tag == "wipe_key")
                    if (tag == "reset") StartOverConfirm(said, false, {}, {}, readHalted = { halted })
                    else EraseEverythingConfirm(said, false, {}, {}, readHalted = { halted })
                }
            }.use { s -> s.frames(120); FirstRunKit.registered["${tag}_note"]?.text }
        }
        assertEquals(listOf<String?>(halt, halt), notes(halted = true, hasAgent = false))
        assertEquals(listOf<String?>(null, null), notes(halted = false, hasAgent = false))
        notes(halted = true, hasAgent = true).forEach { assertTrue(it!!.contains("Skills you imported stay") && it.endsWith(halt), it) }
        notes(halted = false, hasAgent = true).forEach { assertFalse(it!!.contains("halt", ignoreCase = true), it) }
    }

    /** On an iPhone the app goes with either act and nothing opens it again: said before the press. Elsewhere it isn't. */
    @Test
    fun onlyAnIphoneSaysBeforehandThatCirisCloses() {
        val closes = "CIRIS closes afterwards. Open it again to set it up."
        fun changes(on: Platform): List<String> = listOf("reset", "wipe_key").map { tag ->
            FirstRunKit.registered.clear()
            FirstRunKit.Scene(375, 1400, 1f) {
                FirstRunKit.Themed {
                    val said = resetSaid(hasAgent = false, clears = true, windows = false, wipe = tag == "wipe_key")
                    if (tag == "reset") StartOverConfirm(said, false, {}, {}, closes = closesAfterwards(on))
                    else EraseEverythingConfirm(said, false, {}, {}, closes = closesAfterwards(on))
                }
            }.use { s -> s.frames(120); text("${tag}_fact_2") }
        }
        changes(Platform.IOS).forEach { assertTrue(closes in it, it) }
        for (other in Platform.entries - Platform.IOS) changes(other).forEach { assertFalse("CIRIS closes" in it, "$other: $it") }
        assertFalse(closesAfterwards(), "a computer")
        fun signIn(on: Platform): String = FirstRunKit.Scene(411, 900, 1f) {
            FirstRunKit.Themed { EraseEverythingDialog(skillsStay = false, onConfirm = {}, onDismiss = {}, closes = closesAfterwards(on)) }
        }.use { s -> s.frames(60); text("txt_erase_dialog_body") }
        assertTrue(signIn(Platform.IOS).endsWith(closes))
        assertFalse("CIRIS closes" in signIn(Platform.ANDROID))
    }

    /** Neither act keeps the device for the person who pressed it: said at each door, before the press. */
    @Test
    fun everyDoorSaysThatWhoeverSetsTheDeviceUpNextOwnsIt() {
        val said = FirstRunKit.english.getString("mobile.data_no_owner_after")
        for (wipe in listOf(true, false)) {
            assertTrue(NO_OWNER_AFTER in ownerFact(wipe, endsOwnership = true).second, "wipe=$wipe")
            assertFalse(NO_OWNER_AFTER in ownerFact(wipe, endsOwnership = false).second, "a node that ends no ownership")
        }
        FirstRunKit.Scene(411, 900, 1f) {
            FirstRunKit.Themed { EraseEverythingDialog(skillsStay = false, onConfirm = {}, onDismiss = {}) }
        }.use { s -> s.frames(60); assertTrue(said in text("txt_erase_dialog_body")) }
    }

    @Test
    fun onlyAComputerSaysImportedSkillsStay() {
        fun said(skillsStay: Boolean): String = FirstRunKit.Scene(411, 800, 1f) {
            FirstRunKit.Themed { EraseEverythingDialog(skillsStay = skillsStay, onConfirm = {}, onDismiss = {}) }
        }.use { s -> s.frames(60); text("txt_erase_dialog_body") }
        assertTrue(said(true).contains("Skills you imported stay on this device."))
        assertFalse(said(false).contains("kills"), "Android and iOS delete the whole CIRIS home")
    }
}
