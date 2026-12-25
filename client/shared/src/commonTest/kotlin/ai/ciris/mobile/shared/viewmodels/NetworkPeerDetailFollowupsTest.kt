package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.models.federation.FederationPeerDetailResponse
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
 *  1. one change to the peer at a time;
 *  2. a refresh drops the last answer, and one that fails never leaves the old peer standing;
 *  3. opening the page again is a new visit;
 *  4. a change that did not go through is said by its remedy.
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
        /** The trust each write came with. */
        val writes = mutableListOf<PeerTrustState>()
        var look: PeerAppearance? = null
        var labelKept = true
        var reads = 0
        var peerThrows: Exception? = null
        /** When set, a read of the peer suspends until completed, and answers what was so when it was asked. */
        var peerGate: CompletableDeferred<Unit>? = null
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
        override suspend fun setFederationPeerTrust(keyId: String, trust: PeerTrustState): PeerTrustAnswer {
            trustGate?.await()
            trustThrows?.let { throw it }
            writes += trust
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

    // ── 1. One change at a time ────────────────────────────────────────────

    @Test
    fun aTrustChangeCannotStartWhileAnotherIsOnItsWay() = runTest(dispatcher) {
        val peers = FakePeers().apply { trustGate = CompletableDeferred() }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestTrust(PeerTrustState.UNTRUSTED); advanceUntilIdle()
        assertTrue(vm.writeInFlight.value)
        vm.requestTrust(PeerTrustState.TRUSTED); advanceUntilIdle()
        vm.requestTrust(PeerTrustState.BLOCKED)
        assertNull(vm.pendingTrust.value, "no question opens over a change on its way")
        peers.trustGate!!.complete(Unit); advanceUntilIdle()
        assertEquals(listOf(PeerTrustState.UNTRUSTED), peers.writes)
        assertEquals(PeerTrustState.UNTRUSTED, vm.detail.value?.peer?.trust)
        assertFalse(vm.writeInFlight.value)
    }

    @Test
    fun anAppearanceSaveMakesNoCallWhileATrustWriteIsInFlight() = runTest(dispatcher) {
        val peers = FakePeers().apply { trustGate = CompletableDeferred() }
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        vm.requestTrust(PeerTrustState.UNTRUSTED); advanceUntilIdle()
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

    // ── 2. A refresh drops the last answer ─────────────────────────────────

    // csd-case: CSD-104 peer=failed
    @Test
    fun aRefreshThatFailsNeverLeavesTheOldPeerStanding() = runTest(dispatcher) {
        val peers = FakePeers()
        val vm = vm(peers)
        vm.load(); advanceUntilIdle()
        assertNotNull(vm.detail.value)

        peers.peerGate = CompletableDeferred()
        peers.peerThrows = RuntimeException("store: timeout")
        vm.refresh()
        assertNull(vm.detail.value, "while the read is out, the last answer is not drawn as current")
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
    fun aFailedPeerReadIsNotNotFound() {
        fun why(status: Int, body: String = "", session: Boolean = true) =
            peerDetailFailureOf(AnsweredError.of("Federation peer fetch failed: $status for k404", status, body, carriedSession = session))
        assertEquals(PeerDetailFailure.NotFound, why(404, """{"error":"peer not found"}"""))
        assertIs<PeerDetailFailure.Failed>(why(503))
        assertIs<PeerDetailFailure.Failed>(peerDetailFailureOf(RuntimeException("connect to 10.0.4.04:4243 timed out for k404")), "a 404 in the text is not the answer")
        assertEquals(PeerDetailFailure.Refused(RefusedText.NOT_SIGNED_IN), why(401, """{"detail":"missing bearer session token"}""", session = false))
        assertEquals(PeerDetailFailure.Refused(RefusedText.SESSION_ENDED), why(401, """{"detail":"invalid session"}"""))
        assertEquals(PeerDetailFailure.Refused(RefusedText.NOT_THE_OWNER), why(403, """{"detail":"this device has another owner"}"""))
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

    // ── 3. Opening the page again is a new visit (CIRISClient#701) ─────────

    @Test
    fun nothingOfTheLastVisitIsDrawnWhenThePageOpensAgain() = runTest(dispatcher) {
        val peers = FakePeers()
        val vm = vm(peers)
        assertFalse(vm.loading.value || vm.detail.value != null || vm.detailFailure.value != null, "before the peer is asked for nothing is known of it")
        vm.load(); advanceUntilIdle()
        vm.requestTrust(PeerTrustState.UNTRUSTED); advanceUntilIdle()
        vm.toggleAppearanceExpanded(); vm.setAppearance(PeerAppearance(icon = "boat"))
        peers.trustThrows = NodeRefusal(null, "requires the owner", 403)
        vm.requestTrust(PeerTrustState.TRUSTED); advanceUntilIdle()
        vm.requestTrust(PeerTrustState.BLOCKED)
        assertTrue(vm.writeNote.value != null && vm.pendingTrust.value != null)

        peers.peerGate = CompletableDeferred()
        vm.load()
        assertNull(vm.detail.value)
        assertTrue(vm.loading.value)
        assertNull(vm.pendingTrust.value, "the question before Block does not open by itself")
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

    // ── 4. What is said of a change that did not go through ────────────────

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
