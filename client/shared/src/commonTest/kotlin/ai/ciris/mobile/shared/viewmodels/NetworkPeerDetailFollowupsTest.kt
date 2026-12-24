package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.federation.FederationPeerDetailResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerSASResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerSASUpdateResponse
import ai.ciris.mobile.shared.models.federation.LocalPeerState
import ai.ciris.mobile.shared.models.federation.PeerAppearance
import ai.ciris.mobile.shared.models.federation.PeerTrustAnswer
import ai.ciris.mobile.shared.models.federation.PeerTrustState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant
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
 * CSD-104 follow-ups (Codex review of #117), each pinned:
 *  1. a mismatch on a BLOCKED peer never weakens it to UNTRUSTED;
 *  2. a refused trust step is classified by remedy, not as a generic failure;
 *  3. a recorded mismatch's warning survives a later refused outcome and is
 *     cleared only by a superseding match;
 *  4. SAS and manual trust writes never overlap;
 *  5. a refresh drops the last answer, and one that fails never leaves the old peer standing;
 *  6. opening the page again is a new visit;
 *  7. a change that did not go through is said by its remedy.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkPeerDetailFollowupsTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() = Dispatchers.setMain(dispatcher)

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher: a cancelled view model's resume queues on its scheduler and never runs, so nothing leaks, and stopViewModels() would wait forever.
    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun peer(trust: PeerTrustState) = LocalPeerState(
        keyId = "k", pubkeyEd25519Base64 = "AA==", canonical = false, trust = trust,
        firstSeen = Instant.fromEpochSeconds(0),
    )

    private class FakePeers(var trust: PeerTrustState = PeerTrustState.TRUSTED) : PeerSidebandApi {
        val writes = mutableListOf<PeerWrite>()
        var look: PeerAppearance? = null
        var labelKept = true
        var reads = 0
        var peerThrows: Exception? = null
        /** When set, a read of the peer suspends until completed, and answers what was so when it was asked. */
        var peerGate: CompletableDeferred<Unit>? = null
        var sasWriteThrows: Exception? = null
        var trustThrows: Exception? = null
        /** When set, the trust write suspends until completed — to hold a write in flight. */
        var trustGate: CompletableDeferred<Unit>? = null
        private fun peer(keyId: String) = LocalPeerState(
            keyId = keyId, pubkeyEd25519Base64 = "AA==", canonical = false, trust = trust,
            firstSeen = Instant.fromEpochSeconds(0), appearance = look,
        )
        override suspend fun getFederationPeer(keyId: String): FederationPeerDetailResponse {
            reads += 1
            val now = peer(keyId)
            val no = peerThrows
            peerGate?.await()
            no?.let { throw it }
            return FederationPeerDetailResponse(peer = now)
        }
        var codeReads = 0
        override suspend fun getFederationPeerSAS(keyId: String): FederationPeerSASResponse {
            codeReads += 1
            return FederationPeerSASResponse(words = listOf("a", "b", "c", "d", "e"), digits = "123456", keyId = keyId)
        }
        override suspend fun setFederationPeerSASVerified(keyId: String, verified: Boolean): FederationPeerSASUpdateResponse {
            sasWriteThrows?.let { throw it }
            writes += PeerWrite.Sas(verified)
            return FederationPeerSASUpdateResponse(keyId = keyId, verified = verified)
        }
        override suspend fun setFederationPeerTrust(keyId: String, trust: PeerTrustState): PeerTrustAnswer {
            trustGate?.await()
            trustThrows?.let { throw it }
            writes += PeerWrite.Trust(trust)
            if (labelKept) this.trust = trust
            return PeerTrustAnswer(peer(keyId), labelKept)
        }
        override suspend fun setFederationPeerAppearance(keyId: String, appearance: PeerAppearance): LocalPeerState {
            val answer = setFederationPeerTrust(keyId, trust).peer
            look = appearance
            return answer.copy(appearance = appearance)
        }
    }

    private fun vm(peers: FakePeers) = NetworkPeerDetailViewModel(CIRISApiClient("http://127.0.0.1:1", null), "k", peers)

    // ── 1. BLOCKED is stricter than UNTRUSTED ──────────────────────────────

    @Test
    fun aMismatchOnABlockedPeerDoesNotWeakenItToUntrusted() {
        assertEquals(listOf<PeerWrite>(PeerWrite.Sas(verified = false)), SasOutcome.MISMATCH.writes(PeerTrustState.BLOCKED))
        // Every other standing still gets the protective write first.
        for (t in listOf(PeerTrustState.TRUSTED, PeerTrustState.UNKNOWN, PeerTrustState.UNTRUSTED, null)) {
            assertEquals(PeerWrite.Trust(PeerTrustState.UNTRUSTED), SasOutcome.MISMATCH.writes(t).first(), "trust=$t")
        }
    }

    @Test
    fun aMismatchOnABlockedPeerLeavesItBlocked() = runTest(dispatcher) {
        val peers = FakePeers(trust = PeerTrustState.BLOCKED)
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
        assertEquals(listOf<PeerWrite>(PeerWrite.Sas(verified = false)), peers.writes)
        assertEquals(PeerTrustState.BLOCKED, vm.detail.value?.peer?.trust)
        assertTrue(vm.recordedMismatch.value)
    }

    // ── 2. The trust step's refusal keeps its remedy ───────────────────────

    @Test
    fun aRefusedTrustStepIsClassifiedByRemedy() = runTest(dispatcher) {
        val peers = FakePeers().apply { trustThrows = NodeRefusal(null, "requires the owner", 403) }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
        val r = assertIs<SasOutcomeResult.Refused>(vm.lastOutcome.value)
        assertEquals(SasWriteRefusal.NOT_OWNER, r.reason)
        assertEquals(PeerWrite.Trust(PeerTrustState.UNTRUSTED), r.failedAt)
    }

    // ── 3. The mismatch warning outlives a later refusal ───────────────────

    @Test
    fun theMismatchWarningIsKeptSeparately() {
        assertTrue(mismatchWarningAfter(false, SasOutcomeResult.Recorded(SasOutcome.MISMATCH)))
        val refusedMatch = SasOutcomeResult.Refused(SasOutcome.MATCH, emptyList(), PeerWrite.Sas(true), SasWriteRefusal.NOT_OWNER, null)
        assertTrue(mismatchWarningAfter(true, refusedMatch), "a refused match landed nothing; the danger stands")
        assertTrue(mismatchWarningAfter(true, SasOutcomeResult.Recorded(SasOutcome.WITHDRAW)), "withdrawing a check says nothing about the key")
        assertFalse(mismatchWarningAfter(true, SasOutcomeResult.Recorded(SasOutcome.MATCH)), "a recorded match supersedes")
        assertFalse(mismatchWarningAfter(false, refusedMatch))
    }

    @Test
    fun aRefusedMatchAfterAMismatchKeepsTheWarningOnScreen() = runTest(dispatcher) {
        val peers = FakePeers()
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
        assertTrue(vm.recordedMismatch.value)
        peers.sasWriteThrows = NodeRefusal(null, "requires the owner", 403)
        vm.requestOutcome(SasOutcome.MATCH); vm.confirmOutcome(); advanceUntilIdle()
        assertIs<SasOutcomeResult.Refused>(vm.lastOutcome.value)
        assertTrue(vm.recordedMismatch.value, "nothing corrective landed, so the warning must stay")
        peers.sasWriteThrows = null
        vm.requestOutcome(SasOutcome.MATCH); vm.confirmOutcome(); advanceUntilIdle()
        assertFalse(vm.recordedMismatch.value, "a recorded match supersedes the mismatch")
    }

    // csd-case: CSD-104 record_match=done
    // csd-case: CSD-104 record_match=refused
    // csd-case: CSD-104 record_match=failed
    // csd-case: CSD-104 record_mismatch=done
    // csd-case: CSD-104 record_mismatch=refused
    // csd-case: CSD-104 record_mismatch=failed
    // csd-case: CSD-104 record_withdraw=done
    // csd-case: CSD-104 record_withdraw=refused
    // csd-case: CSD-104 record_withdraw=failed
    @Test
    fun whateverAnAnswerCameToIsSaidAndTheCodeIsReadAgain() = runTest(dispatcher) {
        val cameTo = listOf<Pair<Exception?, SasWriteRefusal?>>(
            null to null,
            NodeRefusal(null, "requires the owner", 403) to SasWriteRefusal.NOT_OWNER,
            RuntimeException("timeout") to SasWriteRefusal.FAILED,
        )
        for (answer in listOf(SasOutcome.MATCH, SasOutcome.MISMATCH, SasOutcome.WITHDRAW)) for ((no, reason) in cameTo) {
            val peers = FakePeers()
            val vm = vm(peers)
            vm.load(); advanceUntilIdle()
            vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
            peers.sasWriteThrows = no
            val codes = peers.codeReads
            vm.requestOutcome(answer); vm.confirmOutcome(); advanceUntilIdle()
            val said = "$answer, $reason"
            if (reason == null) assertEquals<SasOutcomeResult?>(SasOutcomeResult.Recorded(answer), vm.lastOutcome.value, said)
            else assertEquals(reason, assertIs<SasOutcomeResult.Refused>(vm.lastOutcome.value, said).reason, said)
            // Only a match that was recorded takes the warning of the mismatch before it away.
            assertEquals(answer != SasOutcome.MATCH || reason != null, vm.recordedMismatch.value, said)
            assertEquals(codes + 1, peers.codeReads, said)
            assertIs<SasRead.Ready>(vm.sasRead.value, said)
        }
    }

    // ── 4. One write at a time ─────────────────────────────────────────────

    @Test
    fun aManualTrustWriteCannotRaceAMismatch() = runTest(dispatcher) {
        val peers = FakePeers().apply { trustGate = CompletableDeferred() }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
        assertTrue(vm.writeInFlight.value, "the mismatch's untrust is held in flight")
        vm.requestTrust(PeerTrustState.TRUSTED); advanceUntilIdle()
        peers.trustGate!!.complete(Unit); advanceUntilIdle()
        assertEquals(listOf(PeerWrite.Trust(PeerTrustState.UNTRUSTED), PeerWrite.Sas(verified = false)), peers.writes)
        assertEquals(PeerTrustState.UNTRUSTED, vm.detail.value?.peer?.trust)
        assertFalse(vm.writeInFlight.value)
    }

    @Test
    fun anOutcomeCannotStartWhileAManualTrustWriteIsInFlight() = runTest(dispatcher) {
        val peers = FakePeers().apply { trustGate = CompletableDeferred() }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestTrust(PeerTrustState.UNKNOWN); advanceUntilIdle()
        assertTrue(vm.writeInFlight.value)
        vm.requestOutcome(SasOutcome.MATCH)
        assertNull(vm.pendingOutcome.value, "no sheet opens over a write in flight")
        peers.trustGate!!.complete(Unit); advanceUntilIdle()
        assertEquals(listOf<PeerWrite>(PeerWrite.Trust(PeerTrustState.UNKNOWN)), peers.writes)
    }

    // ── 5. A refresh drops the last answer ─────────────────────────────────

    // csd-case: CSD-104 peer=failed
    @Test
    fun aRefreshThatFailsNeverLeavesTheOldPeerStanding() = runTest(dispatcher) {
        val peers = FakePeers()
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        assertNotNull(vm.detail.value)
        assertIs<SasRead.Ready>(vm.sasRead.value)

        peers.peerGate = CompletableDeferred()
        peers.peerThrows = RuntimeException("store: timeout")
        vm.refresh()
        assertNull(vm.detail.value, "while the read is out, the last answer is not drawn as current")
        assertIs<SasRead.Loading>(vm.sasRead.value, "nor is the code of it")
        assertTrue(vm.loading.value)

        peers.peerGate!!.complete(Unit); advanceUntilIdle()
        assertNull(vm.detail.value)
        assertEquals(PeerDetailFailure.Failed, vm.detailFailure.value, "a read that failed is the page's own state")
        assertNull(vm.writeNote.value, "and never a line over the old peer")

        peers.peerThrows = null
        vm.refresh(); advanceUntilIdle()
        assertNull(vm.detailFailure.value)
        assertNotNull(vm.detail.value)
    }

    @Test
    fun anOlderReadNeverLandsOverANewerOne() = runTest(dispatcher) {
        val peers = FakePeers(PeerTrustState.TRUSTED).apply { peerGate = CompletableDeferred() }
        val first = peers.peerGate!!
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        peers.trust = PeerTrustState.BLOCKED
        peers.peerGate = null
        vm.refresh(); advanceUntilIdle()
        first.complete(Unit); advanceUntilIdle()
        assertEquals(PeerTrustState.BLOCKED, vm.detail.value?.peer?.trust)
        assertFalse(vm.loading.value)
    }

    @Test
    fun theLookThatIsBeingWrittenOutlivesARead() = runTest(dispatcher) {
        val peers = FakePeers().apply { look = PeerAppearance(icon = "leaf") }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        assertEquals("leaf", vm.appearanceDraft.value.icon, "the editor starts with what the device has")
        vm.toggleAppearanceExpanded()
        vm.setAppearance(PeerAppearance(icon = "boat"))
        vm.refresh(); advanceUntilIdle()
        assertEquals("boat", vm.appearanceDraft.value.icon)
        vm.toggleAppearanceExpanded()
        vm.refresh(); advanceUntilIdle()
        assertEquals("leaf", vm.appearanceDraft.value.icon, "a closed editor is what the device has")
    }

    // ── 6. Opening the page again is a new visit (CIRISClient#701) ─────────

    @Test
    fun nothingOfTheLastVisitIsDrawnWhenThePageOpensAgain() = runTest(dispatcher) {
        val peers = FakePeers()
        val vm = vm(peers)
        assertFalse(vm.loading.value || vm.detail.value != null || vm.detailFailure.value != null, "before the peer is asked for nothing is known of it")
        vm.load(); advanceUntilIdle()
        vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
        vm.toggleAppearanceExpanded(); vm.setAppearance(PeerAppearance(icon = "boat"))
        peers.trustThrows = NodeRefusal(null, "requires the owner", 403)
        vm.requestTrust(PeerTrustState.TRUSTED); advanceUntilIdle()
        vm.requestOutcome(SasOutcome.MATCH); vm.requestTrust(PeerTrustState.BLOCKED)
        assertTrue(vm.recordedMismatch.value && vm.writeNote.value != null && vm.pendingOutcome.value != null && vm.pendingTrust.value != null)

        peers.peerGate = CompletableDeferred()
        vm.load()
        assertNull(vm.detail.value)
        assertTrue(vm.loading.value)
        assertFalse(vm.recordedMismatch.value, "the warning is for the visit it was found on")
        assertNull(vm.lastOutcome.value)
        assertNull(vm.pendingOutcome.value, "no sheet opens by itself")
        assertNull(vm.pendingTrust.value, "nor the question before Block")
        assertNull(vm.writeNote.value)
        assertFalse(vm.appearanceExpanded.value)
        peers.peerGate!!.complete(Unit); advanceUntilIdle()
        assertNull(vm.appearanceDraft.value.icon, "the editor starts with what the device has")
        assertEquals(PeerTrustState.UNTRUSTED, vm.detail.value?.peer?.trust)
    }

    @Test
    fun whatAChangeOfTheLastVisitCameToIsNotSaidInThisOne() = runTest(dispatcher) {
        val peers = FakePeers(PeerTrustState.TRUSTED).apply { trustGate = CompletableDeferred() }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestTrust(PeerTrustState.UNKNOWN); advanceUntilIdle()
        vm.load(); advanceUntilIdle()
        assertTrue(vm.writeInFlight.value, "the change goes on, and no other starts beside it")
        peers.trustThrows = NodeRefusal(null, "requires the owner", 403)
        peers.trustGate!!.complete(Unit); advanceUntilIdle()
        assertNull(vm.writeNote.value)
        assertFalse(vm.writeInFlight.value)

        // One that went through is drawn, and a read that began before it landed is asked again.
        peers.trustThrows = null
        peers.trustGate = CompletableDeferred()
        vm.requestTrust(PeerTrustState.UNKNOWN); advanceUntilIdle()
        val late = CompletableDeferred<Unit>().also { peers.peerGate = it }
        vm.load(); advanceUntilIdle()
        peers.peerGate = null
        peers.trustGate!!.complete(Unit); advanceUntilIdle()
        late.complete(Unit); advanceUntilIdle()
        assertEquals(PeerTrustState.UNKNOWN, vm.detail.value?.peer?.trust)
        assertNull(vm.writeNote.value)
    }

    // ── 7. What is said of a change that did not go through ────────────────

    private fun answered(status: Int, body: String) = AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true)

    @Test
    fun aRefusedChangeIsSaidByItsRemedy() {
        val none: (String) -> Boolean = { false }
        fun trust(e: Exception) = peerWriteNoteOf(e, oneRow = false, known = none)
        fun look(e: Exception) = peerWriteNoteOf(e, oneRow = true, known = none)
        for (status in listOf(401, 403)) {
            assertEquals(PeerWriteNote.NOT_OWNER, trust(NodeRefusal(null, "requires the owner", status)))
            assertEquals(PeerWriteNote.NOT_OWNER, look(answered(status, """{"error":"requires the owner"}""")))
        }
        val unknownKey = """{"error":"PEER_NOT_FOUND","key_id":"k","detail":"no such key"}"""
        assertEquals(PeerWriteNote.NOT_IN_DIRECTORY, trust(NodeRefusal.fromBody(404, unknownKey)))
        assertEquals(PeerWriteNote.NOT_IN_DIRECTORY, look(answered(404, unknownKey)))
        assertEquals(PeerWriteNote.FAILED, trust(NodeRefusal(null, "bad request: x", 400)))
        assertEquals(PeerWriteNote.FAILED, look(answered(400, """{"error":"bad request: x"}""")))
        // No answer, and a 5xx to a change of several steps, leave it unknown.
        assertEquals(PeerWriteNote.NO_ANSWER, trust(RuntimeException("timeout")))
        assertEquals(PeerWriteNote.NO_ANSWER, trust(NodeRefusal(null, "store: timeout", 503)))
        assertEquals(PeerWriteNote.NO_ANSWER, look(RuntimeException("timeout")))
        assertEquals(PeerWriteNote.NO_ANSWER, look(answered(502, "")))
        // A look is one row: the device's own error is its answer.
        assertEquals(PeerWriteNote.FAILED, look(answered(500, """{"error":"sideband: no row for this key"}""")))
        // A reason the bundle has a sentence for is said by that sentence.
        assertEquals("peer.block_self", peerWriteNoteOf(NodeRefusal("peer.block_self", "x", 400), oneRow = false, known = { it == "peer.block_self" }).textKey)
    }

    // csd-case: CSD-104 save_appearance=refused
    // csd-case: CSD-104 save_appearance=failed
    @Test
    fun aLookThatWasNotSavedStaysToBeSentAgain() = runTest(dispatcher) {
        val peers = FakePeers().apply { look = PeerAppearance(icon = "leaf") }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.toggleAppearanceExpanded(); vm.setAppearance(PeerAppearance(icon = "boat"))
        for ((e, said) in listOf(
            answered(403, """{"error":"requires the owner"}""") to PeerWriteNote.NOT_OWNER,
            answered(500, """{"error":"sideband: no row for this key"}""") to PeerWriteNote.FAILED,
        )) {
            peers.trustThrows = e // the fake's appearance write goes through the trust write
            val before = peers.reads
            vm.saveAppearance(); advanceUntilIdle()
            assertEquals(said, vm.writeNote.value)
            assertEquals(before + if (said.readsAgain) 1 else 0, peers.reads)
            assertEquals("leaf", vm.detail.value?.peer?.appearance?.icon, "the peer is drawn as the device has it")
            assertEquals("boat", vm.appearanceDraft.value.icon, "what was typed is still there")
            assertTrue(vm.appearanceExpanded.value)
        }
    }

    // csd-case: CSD-104 save_appearance=done
    @Test
    fun aLookThatWasSavedClosesTheEditor() = runTest(dispatcher) {
        val peers = FakePeers()
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.toggleAppearanceExpanded(); vm.setAppearance(PeerAppearance(icon = "boat"))
        vm.saveAppearance(); advanceUntilIdle()
        assertEquals("boat", vm.detail.value?.peer?.appearance?.icon)
        assertFalse(vm.appearanceExpanded.value)
        assertNull(vm.writeNote.value)
    }

    // csd-case: CSD-104 set_trust=done
    @Test
    fun aWordTheDeviceDoesNotKeepIsSaid() = runTest(dispatcher) {
        val peers = FakePeers(PeerTrustState.TRUSTED).apply { labelKept = false }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestTrust(PeerTrustState.UNTRUSTED); advanceUntilIdle()
        assertEquals(PeerWriteNote.LABEL_NOT_KEPT, vm.writeNote.value)
        assertEquals(PeerTrustState.TRUSTED, vm.detail.value?.peer?.trust, "the page draws what the device has")
        peers.labelKept = true
        vm.requestTrust(PeerTrustState.UNTRUSTED); advanceUntilIdle()
        assertNull(vm.writeNote.value, "a change that went through takes the line away")
        assertEquals(PeerTrustState.UNTRUSTED, vm.detail.value?.peer?.trust)
    }

    // ── The one banner (CSD-104 `banner`) ──────────────────────────────────

    // csd-case: CSD-104 set_trust=failed
    @Test
    fun theLineThatAChangeMayNotHaveHappenedCanBePutAway() = runTest(dispatcher) {
        val peers = FakePeers()
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        peers.trustThrows = NodeRefusal(null, "store: timeout", 503)
        vm.requestTrust(PeerTrustState.TRUSTED); vm.confirmPendingTrust(); advanceUntilIdle()
        assertEquals(PeerWriteNote.NO_ANSWER, vm.writeNote.value, "no answer is not a refusal")
        vm.dismissBanner()
        assertNull(vm.writeNote.value, "its X puts it away")
        vm.requestTrust(PeerTrustState.TRUSTED); vm.confirmPendingTrust(); advanceUntilIdle()
        assertEquals(PeerWriteNote.NO_ANSWER, vm.writeNote.value)
        vm.refresh(); advanceUntilIdle()
        assertNull(vm.writeNote.value, "what the node said now answers it")
    }

    // ── Batch G: P1–P5 ─────────────────────────────────────────────────────

    @Test
    fun p1TheStoppedTrustingLineIsDrawnOnlyWhileUntrustedOrBlocked() = runTest(dispatcher) {
        assertTrue(mismatchUntrustedLineShown(true, PeerTrustState.UNTRUSTED))
        assertTrue(mismatchUntrustedLineShown(true, PeerTrustState.BLOCKED))
        assertFalse(mismatchUntrustedLineShown(true, PeerTrustState.TRUSTED))
        assertFalse(mismatchUntrustedLineShown(true, PeerTrustState.UNKNOWN))
        assertFalse(mismatchUntrustedLineShown(false, PeerTrustState.UNTRUSTED))
        val vm = vm(FakePeers())
        vm.load(); advanceUntilIdle()
        vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
        assertTrue(mismatchUntrustedLineShown(vm.recordedMismatch.value, vm.detail.value?.peer?.trust))
        vm.requestTrust(PeerTrustState.TRUSTED); advanceUntilIdle()
        assertTrue(vm.recordedMismatch.value, "the warning stays")
        assertFalse(mismatchUntrustedLineShown(vm.recordedMismatch.value, vm.detail.value?.peer?.trust))
    }

    @Test
    fun p2ThePartialWriteSentenceGoesOnceTheKeyIsTrustedAgain() = runTest(dispatcher) {
        val peers = FakePeers().apply { sasWriteThrows = RuntimeException("boom") }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
        assertTrue(partialWriteLineShown(vm.lastOutcome.value, vm.detail.value?.peer?.trust))
        vm.requestTrust(PeerTrustState.TRUSTED); advanceUntilIdle()
        assertFalse(partialWriteLineShown(vm.lastOutcome.value, vm.detail.value?.peer?.trust))
    }

    @Test
    fun p3AnAppearanceSaveMakesNoCallWhileATrustWriteIsInFlight() = runTest(dispatcher) {
        val peers = FakePeers().apply { trustGate = CompletableDeferred() }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
        assertTrue(vm.writeInFlight.value)
        val writesBefore = peers.writes.size
        vm.saveAppearance(); advanceUntilIdle()
        assertFalse(vm.appearanceSaving.value, "the save did not start")
        assertEquals(writesBefore, peers.writes.size, "no call was made by the blocked save")
        peers.trustGate!!.complete(Unit); advanceUntilIdle()
        assertEquals(PeerTrustState.UNTRUSTED, peers.trust, "the untrust was not undone by a save")
        // And a save holds the same flag, so a trust change cannot start under it.
        peers.trustGate = CompletableDeferred()
        vm.saveAppearance(); advanceUntilIdle()
        assertTrue(vm.writeInFlight.value && vm.appearanceSaving.value, "the save holds the write flag")
        val before = peers.writes.size
        vm.requestTrust(PeerTrustState.TRUSTED); advanceUntilIdle()
        peers.trustGate!!.complete(Unit); advanceUntilIdle()
        assertEquals(before + 1, peers.writes.size, "only the save's own call landed; the trust change was refused")
        assertEquals(PeerTrustState.UNTRUSTED, peers.trust)
        assertFalse(vm.writeInFlight.value)
    }

    @Test
    fun p4TheMismatchSheetOnABlockedKeyDoesNotSayUntrusted() {
        assertTrue(mismatchSheetKeepsBlock(PeerTrustState.BLOCKED))
        for (t in listOf(PeerTrustState.TRUSTED, PeerTrustState.UNKNOWN, PeerTrustState.UNTRUSTED, null)) {
            assertFalse(mismatchSheetKeepsBlock(t), "trust=$t")
        }
    }

    @Test
    fun p5TheCheckedAnswerIsNotCurrentWhileTheRereadIsInFlight() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        var gated = false
        val peers = object : PeerSidebandApi by FakePeers() {
            override suspend fun getFederationPeerSAS(keyId: String): FederationPeerSASResponse {
                if (gated) gate.await()
                return FederationPeerSASResponse(words = listOf("a", "b", "c", "d", "e"), digits = "123456", keyId = keyId, verified = true)
            }
        }
        val vm = NetworkPeerDetailViewModel(CIRISApiClient("http://127.0.0.1:1", null), "k", peers)
        vm.load(); advanceUntilIdle()
        assertIs<SasRead.Ready>(vm.sasRead.value)
        gated = true
        vm.requestOutcome(SasOutcome.MISMATCH); vm.confirmOutcome(); advanceUntilIdle()
        assertIs<SasRead.Loading>(vm.sasRead.value)
        gate.complete(Unit); advanceUntilIdle()
        assertIs<SasRead.Ready>(vm.sasRead.value)
    }

    // ── set_trust / appearance with no answer ─────────────────────────────

    private fun noAnswerCase(trustThrows: Exception) = runTest(dispatcher) {
        val peers = FakePeers(PeerTrustState.TRUSTED)
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        // The node applied the write but the answer never came back.
        peers.trustThrows = trustThrows
        peers.trust = PeerTrustState.UNTRUSTED
        vm.requestTrust(PeerTrustState.UNTRUSTED); advanceUntilIdle()
        assertEquals(PeerWriteNote.NO_ANSWER, vm.writeNote.value, "drawn as not known, not as a refusal")
        assertEquals(PeerTrustState.UNTRUSTED, vm.detail.value?.peer?.trust, "the re-read shows what the node says")
        assertFalse(vm.writeInFlight.value)
    }

    @Test
    fun aTrustWriteThatTimesOutIsUnknownAndRereadsThePeer() = noAnswerCase(RuntimeException("timeout"))

    @Test
    fun aTrustWriteAnswered503IsUnknownAndRereadsThePeer() = noAnswerCase(NodeRefusal(null, null, 503))

    // csd-case: CSD-104 set_trust=refused
    @Test
    fun aTrustWriteRefusedWithAnIdStaysARefusal() = runTest(dispatcher) {
        val peers = FakePeers(PeerTrustState.TRUSTED).apply { trustThrows = NodeRefusal("PEER_NOT_FOUND", "no such key", 404) }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        peers.trust = PeerTrustState.UNTRUSTED
        vm.requestTrust(PeerTrustState.UNKNOWN); advanceUntilIdle()
        assertEquals(PeerWriteNote.NOT_IN_DIRECTORY, vm.writeNote.value, "the refusal is on the banner, by its remedy")
        assertEquals(PeerTrustState.TRUSTED, vm.detail.value?.peer?.trust, "a refusal does not re-read")
    }

    @Test
    fun anAppearanceSaveThatTimesOutIsUnknownAndRereadsThePeer() = runTest(dispatcher) {
        val peers = FakePeers(PeerTrustState.TRUSTED)
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        peers.trustThrows = RuntimeException("timeout") // the fake's appearance write goes through the trust write
        peers.trust = PeerTrustState.BLOCKED
        vm.saveAppearance(); advanceUntilIdle()
        assertEquals(PeerWriteNote.NO_ANSWER, vm.writeNote.value)
        assertEquals(PeerTrustState.BLOCKED, vm.detail.value?.peer?.trust)
    }
}
