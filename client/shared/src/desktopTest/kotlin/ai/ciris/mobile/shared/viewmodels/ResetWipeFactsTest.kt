package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.ResetAccountResult
import ai.ciris.mobile.shared.api.WipeSigningKeyResult
import ai.ciris.mobile.shared.models.capability.Capability
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.ActOutcomeSheet
import ai.ciris.mobile.shared.ui.screens.ResetCheckSheet
import ai.ciris.mobile.shared.ui.screens.ResetSaid
import ai.ciris.mobile.shared.ui.screens.resetCheckWords
import ai.ciris.mobile.shared.ui.screens.resetSaid
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * RESET AND WIPE SAY ONLY WHAT IS DONE, AND THE APP CHECKS (CSD-039).
 *
 * On CIRISAgent's CI runners a node answered a reset with success and left the data: on Windows a file in use kept the
 * whole data folder, it was not a first run after the restart, and the old sign-in still worked; a wipe there took the
 * key and left the data. So:
 *  - before the press, without `node:reset-clears-assistant-files`, the confirm says this version may not remove the
 *    data (on a Windows desktop: will not, until CIRIS is updated) and that the app checks afterwards;
 *  - the answer is said as it is: finishes when CIRIS restarts (never "done"), these stayed, or did not complete;
 *  - after the restart the node is read again, and the act is "done" only when it answers as a first run and the old
 *    session is refused. Otherwise the person is told, in the danger colour, that the data on this device was not
 *    removed and to update CIRIS and act again. Decided by what the node answers, never by a version.
 */
class ResetWipeFactsTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain(); FirstRunKit.disarm() }

    private class MemoryStore : ResetCheckStore {
        var value: String? = null
        override suspend fun load() = value
        override suspend fun save(value: String?) { this.value = value?.takeIf { it.isNotBlank() } }
    }

    // ── Before the press ─────────────────────────────────────────────────────

    @Test
    fun theFeatureWordIsTheNodes() {
        assertEquals("node:reset-clears-assistant-files", Capability.NODE_RESET_CLEARS_ASSISTANT_FILES)
    }

    @Test
    fun withTheWordNothingIsHedged() {
        assertEquals(ResetSaid(), resetSaid(hasAgent = false, clears = true, windows = true, wipe = false), "node-only: nothing added")
        val agent = resetSaid(hasAgent = true, clears = true, windows = true, wipe = true)
        assertEquals(ResetSaid(removed = "mobile.data_assistant_files_removed", note = listOf("mobile.data_imported_skills_stay")), agent)
        val en = FirstRunKit.english
        val removed = en.getString("mobile.data_assistant_files_removed")
        listOf("chats", "memories", "settings", "AI provider key", "choices", "logs", "older archived data").forEach {
            assertTrue(removed.contains(it), "said in a person's words: $it")
        }
        assertFalse(removed.contains("skill", ignoreCase = true), "imported skills are never promised to go")
        assertEquals("Skills you imported stay on this device.", en.getString("mobile.data_imported_skills_stay"))
    }

    @Test
    fun withoutTheWordTheConfirmSaysTheDataMayStayAndTheAppChecks() {
        assertEquals(listOf("mobile.data_reset_may_not_remove"), resetSaid(hasAgent = false, clears = false, windows = false, wipe = false).note)
        val agent = resetSaid(hasAgent = true, clears = false, windows = false, wipe = false)
        assertNull(agent.removed, "removal is never promised without the word")
        assertEquals(listOf("mobile.data_reset_may_not_remove", "mobile.data_assistant_files_stay", "mobile.data_imported_skills_stay"), agent.note)
        val en = FirstRunKit.english
        assertTrue(en.getString("mobile.data_reset_may_not_remove").contains("may not remove its data (chats, memories, settings)"))
        assertTrue(en.getString("mobile.data_reset_may_not_remove").contains("checks afterwards"))
    }

    @Test
    fun onAWindowsDesktopWithoutTheWordItWillNotRemoveAndWipeTakesTheKeyAnyway() {
        val reset = resetSaid(hasAgent = true, clears = false, windows = true, wipe = false)
        assertEquals(listOf("mobile.data_reset_will_not_remove", "mobile.data_assistant_files_stay", "mobile.data_imported_skills_stay"), reset.note)
        val wipe = resetSaid(hasAgent = false, clears = false, windows = true, wipe = true)
        assertEquals(listOf("mobile.data_reset_will_not_remove", "mobile.data_wipe_key_goes_anyway"), wipe.note)
        val en = FirstRunKit.english
        assertTrue(en.getString("mobile.data_reset_will_not_remove").contains("will not remove its data"))
        assertTrue(en.getString("mobile.data_reset_will_not_remove").contains("until CIRIS is updated"))
    }

    // ── The answer ───────────────────────────────────────────────────────────

    private fun vm(
        store: MemoryStore = MemoryStore(),
        reset: suspend () -> ResetAccountResult = { ResetAccountResult(true, "done", true, answered = true) },
        wipe: suspend () -> WipeSigningKeyResult = { WipeSigningKeyResult(true, "done", true, answered = true) },
    ) = DataManagementViewModel(
        CIRISApiClient("http://127.0.0.1:9", "sess:before"), SecureStorage(), EnvFileUpdater(),
        readLensIdentifier = { LensIdentifierData("abcdef0123456789", "a", false, null, null, 0, null) },
        readAccordSettings = { throw RuntimeException("no accord") },
        readNodeKeyId = { "k-1" },
        deleteStoredToken = { Result.success(Unit) },
        callWipeSigningKey = wipe,
        callResetAccount = reset,
        readSetupRequired = { true },
        resetCheckOverride = ResetCheck(store) { null },
    ).also { made += it }

    @Test
    fun finishesOnRestartIsSaidAndNeverDone() {
        val v = vm(reset = { ResetAccountResult(true, "1 path in use; finishes at next start", true, notRemoved = listOf("data/ciris.db"), finishesOnRestart = true, answered = true) })
        v.factoryReset()
        val out = assertNotNull(v.leftover.value)
        assertEquals(ActOutcomeState.FINISHES_ON_RESTART, out.state)
        assertEquals(listOf("data/ciris.db"), out.paths)
        assertFalse(v.resetSuccess.value, "not done, and the restart waits for the person")
        FirstRunKit.arm()
        FirstRunKit.Scene(500, 800, 1f) { FirstRunKit.Themed { ActOutcomeSheet(out) {} } }.use { s ->
            s.frames(8)
            val title = FirstRunKit.registered["sheet_data_act_leftover"]?.text
            assertEquals("This finishes when CIRIS restarts", title)
            assertFalse(FirstRunKit.registered.values.any { it.text?.contains("done", ignoreCase = true) == true }, "never 'done'")
        }
        v.continueAfterLeftover()
        assertTrue(v.resetSuccess.value, "Continue goes on to the restart, where the node finishes and is checked")
    }

    @Test
    fun whatStayedIsListed() {
        val v = vm(wipe = { WipeSigningKeyResult(true, "1 path error", true, notRemoved = listOf(".env", "logs/"), answered = true) })
        v.wipeSigningKey()
        val out = assertNotNull(v.leftover.value)
        assertEquals(ActOutcomeState.STAYED, out.state)
        assertEquals(listOf(".env", "logs/"), out.paths)
        assertEquals("1 path error", out.detail, "the message is detail, never parsed")
        assertFalse(v.wipeSigningKeySuccess.value)
        v.continueAfterLeftover()
        assertTrue(v.wipeSigningKeySuccess.value)
    }

    @Test
    fun successFalseIsSaidAsNotCompleteAndNothingRestarts() {
        val store = MemoryStore()
        val v = vm(store, reset = { ResetAccountResult(false, "could not record what is left", false, notRemoved = listOf("data/"), answered = true) })
        v.factoryReset()
        val out = assertNotNull(v.leftover.value)
        assertEquals(ActOutcomeState.NOT_COMPLETE, out.state)
        assertNull(v.errorMessage.value)
        v.continueAfterLeftover()
        assertNull(v.leftover.value)
        assertFalse(v.resetSuccess.value, "no restart after a reset that did not complete")
        assertNull(store.value, "nothing to check after a restart that does not happen")
        FirstRunKit.arm()
        FirstRunKit.Scene(500, 800, 1f) { FirstRunKit.Themed { ActOutcomeSheet(out) {} } }.use { s ->
            s.frames(8)
            assertEquals("Starting over did not complete", FirstRunKit.registered["sheet_data_act_leftover"]?.text)
        }
    }

    @Test
    fun theAnswerIsRead() = runBlocking {
        var answer = """{"data":{"success":true,"message":"m","signing_key_preserved":true,"not_removed":["data/ciris.db"],"finishes_on_restart":true}}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                val b = answer.toByteArray()
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, b.size.toLong())
                ex.responseBody.use { it.write(b) }
            }
            start()
        }
        try {
            val c = CIRISApiClient("http://127.0.0.1:${server.address.port}", "sess:test")
            val r = c.resetAccount()
            assertTrue(r.success && r.answered && r.finishesOnRestart)
            assertEquals(listOf("data/ciris.db"), r.notRemoved)
            answer = """{"data":{"success":false,"message":"could not record","wallet_access_destroyed":true,"not_removed":["data/"]}}"""
            val w = c.wipeSigningKey()
            assertFalse(w.success)
            assertTrue(w.answered, "an answer that says it did not complete is not a refusal")
            assertFalse(w.finishesOnRestart)
            answer = """{"data":{"success":true,"message":"Reset."}}"""
            val old = c.resetAccount()
            assertEquals(emptyList(), old.notRemoved, "a node before 0.7.6 sends neither member")
            assertFalse(old.finishesOnRestart)
        } finally {
            server.stop(0)
        }
    }

    // ── After the restart ────────────────────────────────────────────────────

    @Test
    fun theActIsCheckedWithTheSessionFromBefore() = runBlocking {
        val store = MemoryStore()
        val v = vm(store)
        v.factoryReset()
        assertTrue(v.resetSuccess.value)
        assertNotNull(store.value, "the check is due across the restart")
        val asked = mutableListOf<String>()
        val r = ResetCheck(store) { s -> asked += s; false }.check(isFirstRun = true)
        assertEquals(listOf("sess:before"), asked, "the old session is the one asked about")
        assertEquals(ResetCheckOutcome.DONE, r?.outcome, "with the word, all clear: a first run and the old session refused")
        assertNull(store.value, "asked once")
    }

    @Test
    fun aNodeNotInFirstRunAfterTheRestartIsNotDone() = runBlocking {
        val store = MemoryStore()
        val c = ResetCheck(store) { error("not asked: the first-run answer already says it") }
        c.arm(UnknownActKind.RESET_ACCOUNT, "sess:before")
        val r = assertNotNull(c.check(isFirstRun = false))
        assertEquals(ResetCheckOutcome.STILL_SET_UP, r.outcome)
        assertTrue(r.notDone)
        assertEquals(listOf("mobile.data_start_over_check_not_done", "mobile.data_check_still_set_up"), resetCheckWords(r))
    }

    @Test
    fun anOldSessionStillAcceptedIsNotDone() = runBlocking {
        val store = MemoryStore()
        val c = ResetCheck(store) { true }
        c.arm(UnknownActKind.WIPE_KEY, "sess:before")
        val r = assertNotNull(c.check(isFirstRun = true))
        assertEquals(ResetCheckOutcome.OLD_SESSION_WORKS, r.outcome)
        assertEquals(listOf("mobile.data_erase_all_check_not_done", "mobile.data_check_old_session"), resetCheckWords(r))
        FirstRunKit.arm()
        FirstRunKit.Scene(600, 800, 1f) { FirstRunKit.Themed { ResetCheckSheet(r) {} } }.use { s ->
            s.frames(8)
            assertTrue("sheet_reset_check_not_done" in FirstRunKit.registered, FirstRunKit.registered.keys.toString())
            assertEquals("The sign-in from before still works.", FirstRunKit.registered["txt_reset_check_why"]?.text)
            val said = FirstRunKit.registered["txt_reset_check_verdict"]?.text.orEmpty()
            assertTrue(said.startsWith("The erase did not remove the data on this device") && said.contains("Update CIRIS"), said)
        }
    }

    @Test
    fun anUnreadableNodeKeepsTheCheckDueAndAnUnreadSessionIsNeverDone() = runBlocking {
        val store = MemoryStore()
        val c = ResetCheck(store) { null }
        c.arm(UnknownActKind.RESET_ACCOUNT, "sess:before")
        assertNull(c.check(isFirstRun = null), "the node did not answer: nothing said")
        assertNotNull(store.value, "still due")
        val r = assertNotNull(c.check(isFirstRun = true))
        assertEquals(ResetCheckOutcome.NOT_KNOWN, r.outcome)
        assertFalse(r.notDone)
        assertEquals(listOf("mobile.data_check_not_known"), resetCheckWords(r), "never said to be done")
        assertNull(ResetCheck(MemoryStore()) { false }.check(isFirstRun = true), "nothing due: nothing said")
    }

    // ── The node does not come back ──────────────────────────────────────────

    @Test
    fun aNodeThatDoesNotComeBackIsSaidWithItsOwnWordsOrWhatToDo() = runBlocking {
        val store = MemoryStore()
        val c = ResetCheck(store) { null }
        assertNull(c.dueKind(), "nothing due: the start says what it always said")
        c.arm(UnknownActKind.RESET_ACCOUNT, "sess:before")
        assertEquals(UnknownActKind.RESET_ACCOUNT, c.dueKind())

        val kept = listOf("reset not finished: close every CIRIS window or restart the computer", "old data not opened")
        val withOutput = notBack(UnknownActKind.RESET_ACCOUNT, kept, desktop = true)
        assertEquals("mobile.data_start_over_not_back", withOutput.headline)
        assertNull(withOutput.hint, "its own words, shown as they are")
        assertEquals(kept, withOutput.tail)

        assertEquals("mobile.data_check_not_back_desktop", notBack(UnknownActKind.WIPE_KEY, emptyList(), desktop = true).hint)
        assertEquals("mobile.data_erase_all_not_back", notBack(UnknownActKind.WIPE_KEY, emptyList(), desktop = true).headline)
        assertEquals("mobile.data_check_not_back_phone", notBack(UnknownActKind.RESET_ACCOUNT, emptyList(), desktop = false).hint)
        val en = FirstRunKit.english
        assertTrue(en.getString("mobile.data_check_not_back_desktop").contains("Close every CIRIS window, or restart the computer"))
        assertTrue(en.getString("mobile.data_start_over_not_back").contains("did not come back"))
        assertEquals(UnknownActKind.RESET_ACCOUNT, c.dueKind(), "still due: the check runs when the node answers")
    }

    // ── A CIRIS someone else runs (this app did not start it) ────────────────

    @Test
    fun aHostedCirisNeverPromisesTheProviderKeyGoes() {
        val en = FirstRunKit.english
        val withWord = resetSaid(hasAgent = true, clears = true, windows = false, wipe = false, remote = true)
        assertEquals("mobile.data_assistant_files_removed_remote", withWord.removed)
        assertFalse(en.getString(withWord.removed!!).contains("provider key"), "the key comes from its container: never promised")
        assertEquals(listOf("mobile.data_provider_key_remote", "mobile.data_imported_skills_stay"), withWord.note)
        assertTrue(en.getString("mobile.data_provider_key_remote").contains("whoever runs this CIRIS"))
        val without = resetSaid(hasAgent = true, clears = false, windows = true, wipe = true, remote = true)
        assertEquals(
            listOf("mobile.data_reset_may_not_remove", "mobile.data_provider_key_remote", "mobile.data_imported_skills_stay", "mobile.data_wipe_key_goes_anyway"),
            without.note,
            "this machine's Windows says nothing of a CIRIS elsewhere",
        )
    }

    @Test
    fun aHostedCirisThatDoesNotComeBackHasStoppedItHasNotFailed() = runBlocking<Unit> {
        val store = MemoryStore()
        val c = ResetCheck(store) { null }
        c.arm(UnknownActKind.RESET_ACCOUNT, "sess:before", "Reset complete; the process exits now.")
        val (kind, message) = assertNotNull(c.due())
        val nb = notBack(kind, tail = listOf("ignored"), desktop = true, remote = true, detail = message)
        assertEquals("mobile.data_check_stopped_remote", nb.headline)
        assertNull(nb.hint)
        assertEquals(emptyList(), nb.tail, "no console of a process this app did not start")
        assertEquals("Reset complete; the process exits now.", nb.detail, "the node's sentence, as detail")
        val said = FirstRunKit.english.getString(nb.headline)
        assertTrue(said.startsWith("CIRIS has stopped.") && said.contains("new claim PIN"), said)
        assertFalse(said.contains("did not remove") || said.contains("did not come back"), "stopped is not a failed reset")
        assertNotNull(store.value, "still due: it is checked when its operator starts it")
    }

    @Test
    fun aHostedCirisWhoseOldSessionStillWorksIsNotDone() = runBlocking<Unit> {
        val store = MemoryStore()
        val c = ResetCheck(store, claimed = { error("not asked: the old session already says it") }) { true }
        c.arm(UnknownActKind.WIPE_KEY, "sess:before", "Wipe complete.")
        val r = assertNotNull(c.check(isFirstRun = false, remote = true))
        assertEquals(ResetCheckOutcome.OLD_SESSION_WORKS, r.outcome)
        assertTrue(r.notDone, "the danger verdict: it came back and still takes the old session")
        FirstRunKit.arm()
        FirstRunKit.Scene(600, 800, 1f) { FirstRunKit.Themed { ResetCheckSheet(r) {} } }.use { s ->
            s.frames(8)
            assertTrue("sheet_reset_check_not_done" in FirstRunKit.registered)
            assertNull(FirstRunKit.registered["txt_reset_check_detail"], "what it said before the restart is not said of a CIRIS that answers")
        }
    }

    /** Real 0.7.7: "ready to set up", and under it "CIRIS has stopped. Start it again …", of a CIRIS that was running. */
    @Test
    fun aDoneCheckDoesNotRepeatThatCirisHasStopped() = runBlocking<Unit> {
        val stopped = "CIRIS has stopped. Start it again to set it up."
        val c = ResetCheck(MemoryStore()) { false }
        c.arm(UnknownActKind.RESET_ACCOUNT, "sess:before", stopped)
        assertEquals(stopped, c.due()?.second, "kept while nothing answers: there it is true")
        val r = assertNotNull(c.check(isFirstRun = true))
        FirstRunKit.arm()
        FirstRunKit.Scene(600, 800, 1f) { FirstRunKit.Themed { ResetCheckSheet(r) {} } }.use { s ->
            s.frames(8)
            assertEquals("Starting over is done. This device is ready to set up.", FirstRunKit.registered["txt_reset_check_verdict"]?.text)
            assertFalse(FirstRunKit.registered.values.any { "has stopped" in it.text.orEmpty() }, FirstRunKit.registered.toString())
        }
    }

    @Test
    fun aHostedCirisRefusingTheOldSessionWithNoOwnerIsDoneWhateverItsFirstRunSays() = runBlocking<Unit> {
        val store = MemoryStore()
        val c = ResetCheck(store, claimed = { false }) { false }
        c.arm(UnknownActKind.RESET_ACCOUNT, "sess:before")
        // A hosted CIRIS answers is_first_run false and setup_required false always: its settings are its container's.
        val r = assertNotNull(c.check(isFirstRun = false, remote = true))
        assertEquals(ResetCheckOutcome.DONE, r.outcome, "claimed false is the proof the reset took")
        assertFalse(r.notDone)
    }

    @Test
    fun aHostedCirisStillClaimedIsAskedAgainThenNotConfirmedNeverFailed() = runBlocking<Unit> {
        val store = MemoryStore()
        var asked = 0
        val c = ResetCheck(store, claimed = { asked++; true }, claimedAttempts = 3, claimedRetryMs = 0) { false }
        c.arm(UnknownActKind.RESET_ACCOUNT, "sess:before")
        val r = assertNotNull(c.check(isFirstRun = false, remote = true))
        assertEquals(3, asked, "asked again, within a bound")
        assertEquals(ResetCheckOutcome.NOT_KNOWN, r.outcome, "a node that cannot read its store says claimed: true")
        assertFalse(r.notDone, "never failed on that alone")
        assertEquals(listOf("mobile.data_check_not_known"), resetCheckWords(r), "and never done")

        // A later read that says no owner is done.
        var n = 0
        val d = ResetCheck(MemoryStore(), claimed = { n++; n < 2 }, claimedRetryMs = 0) { false }
        d.arm(UnknownActKind.RESET_ACCOUNT, "sess:before")
        assertEquals(ResetCheckOutcome.DONE, d.check(isFirstRun = false, remote = true)?.outcome)
    }

    @Test
    fun onThisMachineTheFirstRunAnswerStillDecides() = runBlocking<Unit> {
        val store = MemoryStore()
        val c = ResetCheck(store, claimed = { false }) { false }
        c.arm(UnknownActKind.RESET_ACCOUNT, "sess:before")
        assertEquals(ResetCheckOutcome.STILL_SET_UP, c.check(isFirstRun = false, remote = false)?.outcome)
    }
}
