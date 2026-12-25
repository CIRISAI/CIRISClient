package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AccordSettingsData
import ai.ciris.mobile.shared.api.AccordSettingsUpdateResult
import ai.ciris.mobile.shared.api.AdapterLoadResult
import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.CaptureSetting
import ai.ciris.mobile.shared.api.CaptureWrite
import ai.ciris.mobile.shared.api.LensDeletionResult
import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.ResetAccountResult
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Data: what one visit reads, and what its acts came to** (CSD-039, CIRISClient#727, #701, #699). Nothing here erases:
 * every home is a temporary directory and every act is answered by the test.
 */
class DataPageVisitTest {
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    private val home = Files.createTempDirectory("ciris-data-visit").toFile()

    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain(); home.deleteRecursively() }

    private fun identifier(hash: String = "abcdef0123456789") = LensIdentifierData(hash, "a", false, null, null, 0, null)
    private fun peer(canonical: Boolean) =
        LocalPeerState("ciris-canonical", "", canonical = canonical, trust = PeerTrustState.TRUSTED, firstSeen = Instant.fromEpochSeconds(0))

    /** The device and the AI assistant, answered by the test. */
    private inner class Answers {
        var edition = NodeEdition.EDITION_1
        var lens: suspend () -> LensIdentifierData = { identifier() }
        var settings: suspend () -> AccordSettingsData = { AccordSettingsData("abcdef0123456789", true, null, null, null, 0, 0, 0) }
        var peers: suspend () -> List<LocalPeerState> = { emptyList() }
        var change: suspend () -> AccordSettingsUpdateResult = { AccordSettingsUpdateResult(true, "ok", emptyList()) }
        var enable: suspend () -> AdapterLoadResult = { AdapterLoadResult(true, "x", null) }
        var delete: suspend () -> LensDeletionResult = { error("not used") }
        var reset: suspend () -> ResetAccountResult = { error("not used") }
        var lensReads = 0
        var peerReads = 0
        val changes = mutableListOf<Boolean?>()
        var enables = 0

        fun vm() = DataManagementViewModel(
            CIRISApiClient(baseUrl = "http://127.0.0.1:9"), SecureStorage(), EnvFileUpdater(home),
            readLensIdentifier = { lensReads++; lens() },
            readAccordSettings = { settings() },
            readNodeKeyId = { "k-1" },
            deleteStoredToken = { Result.success(Unit) },
            callResetAccount = { reset() },
            readSetupRequired = { false },
            callDeleteLensTraces = { delete() },
            edition = { edition },
            nodeUrl = { "http://node.test:4243" },
            readNodeCapture = { CaptureSetting.ON },
            writeAccordSettings = { on, _, _ -> changes += on; change() },
            readCanonicalPeers = { peerReads++; peers() },
            loadAccordAdapter = { enables++; enable() },
            resetCheckOverride = ResetCheck(object : ResetCheckStore {
                override suspend fun load(): String? = null
                override suspend fun save(value: String?) {}
            }) { null },
        ).also { made += it }
    }

    private fun no(status: Int, reasonId: String? = null) = AnsweredError("API error: HTTP $status", NodeRefusal(reasonId, null, status))

    // ── One visit ────────────────────────────────────────────────────────────

    @Test
    fun aPageNobodyHasAskedForYetIsIdleAndNotLoading() {
        val a = Answers()
        val gate = CompletableDeferred<Unit>()
        a.lens = { gate.await(); identifier() }
        val vm = a.vm()
        assertFalse(vm.isLoading.value, "nothing is being read yet")
        assertFalse(vm.wasAsked.value)
        vm.enter()
        assertTrue(vm.isLoading.value && vm.wasAsked.value)
        gate.complete(Unit)
        assertFalse(vm.isLoading.value)
        assertTrue(vm.wasAsked.value, "read once, it is never idle again")
    }

    @Test
    fun everyOpeningIsAVisitAndALateAnswerOfTheLastOneIsNotTakenForThisOne() {
        val a = Answers()
        a.delete = { LensDeletionResult(false, null, "error", "no", false, false, refusal = no(429)) }
        a.change = { AccordSettingsUpdateResult(false, "no", emptyList(), refusal = no(403)) }
        val vm = a.vm()
        vm.enter()
        vm.setTraceCapture(false)
        vm.deleteLensTraces(null)
        assertNotNull(vm.captureWrite.value); assertNotNull(vm.lensDeletionResult.value)

        val last = CompletableDeferred<Unit>()
        a.lens = { last.await(); identifier("from-the-last-visit") }
        vm.refresh()
        val now = CompletableDeferred<Unit>()
        a.lens = { now.await(); identifier("from-this-visit") }
        vm.enter()
        assertNull(vm.captureWrite.value, "what the last visit said is gone")
        assertNull(vm.lensDeletionResult.value)
        assertNull(vm.lensIdentifier.value, "and so is what it read")
        assertNull(vm.accordSettings.value)
        assertEquals(CaptureSetting.NOT_KNOWN, vm.capture.value)

        last.complete(Unit)
        assertNull(vm.lensIdentifier.value, "the last visit's answer is not this one's")
        assertTrue(vm.isLoading.value, "and it does not end this visit's read")
        now.complete(Unit)
        assertEquals("from-this-visit", vm.lensIdentifier.value?.agentIdHash)
        assertFalse(vm.isLoading.value)
    }

    @Test
    fun anActNobodyAnsweredStillLocksThePageOnTheNextVisit() {
        val a = Answers()
        a.reset = { ResetAccountResult(false, "No answer", false, noAnswer = true) }
        val vm = a.vm()
        vm.enter()
        vm.factoryReset()
        val said = assertNotNull(vm.unknownAct.value)
        vm.enter()
        assertEquals(said, vm.unknownAct.value, "a second press could do it twice")
    }

    // ── What the page's own read came to ─────────────────────────────────────

    @Test
    fun aFailedReadIsThePagesAndASentenceNotAStatus() {
        val a = Answers()
        a.lens = { throw no(503) }
        val vm = a.vm()
        vm.enter()
        assertIs<ReadFailure.Failed>(vm.pageFailure.value)
        assertNull(vm.errorMessage.value, "no English sentence is made of it")
        a.lens = { throw no(404) }
        vm.refresh()
        assertIs<ReadFailure.Failed>(vm.pageFailure.value, "every device answers this read: a 404 is no fact about it")
        assertIs<ReadFailure.Failed>(vm.accordFailure.value, "nor about the adapter, whose route was not asked: no Enable")
        a.lens = { throw no(401) }
        vm.refresh()
        assertEquals("auth.session_expired", assertIs<ReadFailure.Refused>(vm.pageFailure.value).textKey)
        assertEquals("auth.session_expired", assertIs<ReadFailure.Refused>(vm.accordFailure.value, "the sharing card's reason is the page's").textKey)
        a.lens = { identifier() }
        vm.refresh()
        assertNull(vm.pageFailure.value)
    }

    // ── The canonical community peer ─────────────────────────────────────────

    @Test
    fun onEdition2NoPeerIsReadBecauseNothingNamesOne() {
        val a = Answers()
        a.edition = NodeEdition.EDITION_2
        a.peers = { listOf(peer(canonical = true)) }
        val vm = a.vm()
        vm.enter()
        assertEquals(0, a.peerReads)
        assertEquals(CommunityPeerRead.NotAsked, vm.communityPeer.value)
        a.edition = NodeEdition.EDITION_1
        vm.refresh()
        assertEquals("ciris-canonical", assertIs<CommunityPeerRead.Answered>(vm.communityPeer.value).peer?.keyId)
    }

    @Test
    fun onlyAnAnswerThatNamesNoPeerIsPending() {
        val a = Answers()
        val vm = a.vm()
        a.peers = { throw no(500) }
        vm.enter()
        assertEquals(CommunityPeerRead.Failed, vm.communityPeer.value)
        a.peers = { listOf(peer(canonical = false)) }
        vm.refresh()
        assertEquals(CommunityPeerRead.Answered(null), vm.communityPeer.value)
    }

    // ── What the acts came to ────────────────────────────────────────────────

    @Test
    fun aChangeTheAiAssistantRefusedAndOneNobodyAnsweredAreTwoLinesAndNeitherIsThePagesError() {
        val a = Answers()
        val vm = a.vm()
        vm.enter()
        a.change = { AccordSettingsUpdateResult(false, "API error: HTTP 403", emptyList(), refusal = no(403, "auth.x")) }
        vm.setTraceCapture(false)
        assertEquals(CaptureWrite.Refused(403, "auth.x"), vm.captureWrite.value)
        a.change = { AccordSettingsUpdateResult(false, "Error: timeout", emptyList(), noAnswer = true) }
        val reads = a.lensReads
        vm.setTraceCapture(false)
        assertEquals(CaptureWrite.NoAnswer, vm.captureWrite.value)
        assertEquals(reads + 1, a.lensReads, "what is so is read again")
        assertNull(vm.errorMessage.value); assertNull(vm.pageFailure.value)
        assertEquals(listOf<Boolean?>(false, false), a.changes, "and nothing is sent a second time by itself")
    }

    @Test
    fun enableSaysTheSameTwoThingsWhereItWasPressed() {
        val a = Answers()
        a.settings = { throw no(404) }
        val vm = a.vm()
        vm.enter()
        a.enable = { AdapterLoadResult(false, null, "API error: HTTP 403", refusal = no(403)) }
        vm.enableAccordMetrics()
        assertEquals(CaptureWrite.Refused(403, null), vm.captureWrite.value)
        a.enable = { throw RuntimeException("connection reset") }
        val reads = a.lensReads
        vm.enableAccordMetrics()
        assertEquals(CaptureWrite.NoAnswer, vm.captureWrite.value)
        assertEquals(reads + 1, a.lensReads, "it may have been loaded, so the page is read again")
        assertNull(vm.errorMessage.value); assertNull(vm.pageFailure.value)
        assertEquals(2, a.enables)
        assertFalse(vm.isLoadingAdapter.value)
    }

    // csd-case: CSD-039 delete=refused
    // csd-case: CSD-039 delete=failed
    @Test
    fun aRefusedDeletionKeepsItsAnswerAndOneNobodyAnsweredIsNotARefusal() {
        val a = Answers()
        val vm = a.vm()
        a.delete = { LensDeletionResult(false, null, "error", "API error: HTTP 429", false, false, refusal = no(429, "rate_limit_exceeded")) }
        vm.deleteLensTraces(null)
        assertEquals(429, vm.lensDeletionResult.value?.refusal?.status)
        assertNull(vm.errorMessage.value, "said once, on its own line")
        assertEquals(0, a.lensReads)
        a.delete = { throw RuntimeException("connection reset") }
        vm.deleteLensTraces(null)
        assertEquals(true, vm.lensDeletionResult.value?.noAnswer)
        assertNull(vm.errorMessage.value)
        assertEquals(1, a.lensReads)
    }

    @Test
    fun aStartOverTheDeviceDidThatThisAppCouldNotFinishIsNoFailedRead() {
        val a = Answers()
        a.reset = { ResetAccountResult(true, "done", true) }
        val vm = a.vm()
        vm.enter()
        vm.factoryReset(onSuccess = { error("this app could not restart itself") })
        assertEquals(UnknownActKind.RESET_ACCOUNT, vm.stoppedAfter.value)
        assertNull(vm.errorMessage.value, "no exception's text")
        assertNull(vm.pageFailure.value)
        vm.refresh()
        assertEquals(UnknownActKind.RESET_ACCOUNT, vm.stoppedAfter.value, "still true: only opening the app again ends it")
    }
}
