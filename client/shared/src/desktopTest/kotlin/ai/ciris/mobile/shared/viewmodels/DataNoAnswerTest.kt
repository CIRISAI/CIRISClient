package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.LensDeletionResult
import ai.ciris.mobile.shared.api.LensIdentifierData
import ai.ciris.mobile.shared.api.ResetAccountResult
import ai.ciris.mobile.shared.api.WipeSigningKeyResult
import ai.ciris.mobile.shared.api.noAnswerFor
import ai.ciris.mobile.shared.models.DeletionProof
import ai.ciris.mobile.shared.models.DeletionSigningKey
import ai.ciris.mobile.shared.models.DeletionVerification
import ai.ciris.mobile.shared.models.TraceErasureResult
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.platform.EnvFileUpdater
import ai.ciris.mobile.shared.platform.SecureStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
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
 * Wipe the key, reset the account, delete lens traces, erase traces: on NO ANSWER none
 * of them is drawn as failed. It is "not known whether this was done", then a re-read.
 * A refusal with a reason id stays a refusal (CSD-039 item 8).
 */
class DataNoAnswerTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    @Test
    fun whatCountsAsNoAnswer() {
        assertTrue(noAnswerFor(null, null), "timeout or dropped connection")
        assertTrue(noAnswerFor(502, null))
        assertTrue(noAnswerFor(500, null))
        assertFalse(noAnswerFor(500, "wipe.failed"), "a reason id is a refusal")
        assertFalse(noAnswerFor(403, null), "a 4xx is an answer")
        assertFalse(noAnswerFor(409, "x.y"))
    }

    private fun lens() = LensIdentifierData("abcdef0123456789", "a", false, null, null, 0, null)

    private class Reads {
        var keyIdNow: String? = "k-1"
        var keyThrows = false
        var setupRequired: Boolean? = false
        var wipeCalls = 0
        var resetCalls = 0
        var deleteCalls = 0
        var lensReads = 0
    }

    private fun vm(
        r: Reads,
        wipe: suspend () -> WipeSigningKeyResult = { WipeSigningKeyResult(false, "x", false, noAnswer = true) },
        reset: suspend () -> ResetAccountResult = { ResetAccountResult(false, "x", false, noAnswer = true) },
        delete: suspend (String?) -> LensDeletionResult = { throw IllegalStateException("not used") },
    ) = DataManagementViewModel(
        CIRISApiClient(baseUrl = "http://127.0.0.1:9"), SecureStorage(), EnvFileUpdater(),
        readLensIdentifier = { r.lensReads++; lens() },
        readAccordSettings = { throw RuntimeException("no accord") },
        readNodeKeyId = { if (r.keyThrows) throw RuntimeException("gone") else r.keyIdNow },
        callWipeSigningKey = { r.wipeCalls++; wipe() },
        callResetAccount = { r.resetCalls++; reset() },
        readSetupRequired = { r.setupRequired ?: throw RuntimeException("unreadable") },
        callDeleteLensTraces = { reason -> r.deleteCalls++; delete(reason) },
    ).also { made += it }

    // ── Wipe the signing key ─────────────────────────────────────────────────

    @Test
    fun aWipeWithNoAnswerIsNotDrawnAsFailedAndTheKeyIsReadAgain() {
        val r = Reads().apply { keyIdNow = "k-1" }
        val v = vm(r)
        v.wipeSigningKey()
        assertNull(v.errorMessage.value, "never 'Failed to wipe signing key'")
        val a = assertNotNull(v.unknownAct.value)
        assertEquals(UnknownActKind.WIPE_KEY, a.kind)
        assertEquals(UnknownActRead.NOT_HAPPENED, a.read, "the same key id: the wipe did not happen")
        assertFalse(a.locksActs)
        assertFalse(v.wipeSigningKeySuccess.value)
    }

    @Test
    fun aChangedKeyAfterANoAnswerWipeSaysItWentThroughAndLocksTheActs() {
        val r = Reads()
        val v = vm(r, wipe = { r.keyIdNow = "k-2"; WipeSigningKeyResult(false, "x", false, noAnswer = true) })
        v.wipeSigningKey()
        assertEquals(UnknownActRead.HAPPENED, v.unknownAct.value?.read)
        assertTrue(v.unknownAct.value!!.locksActs, "no second wipe offered")
    }

    @Test
    fun anUnreadableKeyIsStillNotKnownAndKeepsTheActsLocked() {
        // The key id was readable BEFORE the wipe; after the call the node does not answer.
        val r = Reads()
        val v = vm(r, wipe = { r.keyThrows = true; WipeSigningKeyResult(false, "x", false, noAnswer = true) })
        v.wipeSigningKey()
        assertEquals(UnknownActRead.UNREADABLE, v.unknownAct.value?.read)
        assertTrue(v.unknownAct.value!!.locksActs)
        // Reading again once the node answers shows it did not happen: the acts unlock.
        r.keyThrows = false
        v.rereadUnknownAct()
        assertEquals(UnknownActRead.NOT_HAPPENED, v.unknownAct.value?.read)
        assertEquals(1, r.wipeCalls, "reading again never re-sends the wipe")
    }

    @Test
    fun withoutAKeyIdFromBeforeTheWipeTheReadCannotTellAndStaysLocked() {
        val r = Reads().apply { keyThrows = true }
        val v = vm(r)
        v.wipeSigningKey()
        r.keyThrows = false
        v.rereadUnknownAct()
        assertEquals(UnknownActRead.UNREADABLE, v.unknownAct.value?.read, "nothing to compare with: not known")
        assertTrue(v.unknownAct.value!!.locksActs)
    }

    @Test
    fun aRefusedWipeWithAReasonIdStaysARefusal() {
        val r = Reads()
        val v = vm(r, wipe = { WipeSigningKeyResult(false, "API error: HTTP 403", false, reasonId = "auth.not_owner") })
        v.wipeSigningKey()
        assertNull(v.unknownAct.value)
        assertNotNull(v.errorMessage.value)
    }

    @Test
    fun aThrowingWipeCallIsNoAnswerToo() {
        val r = Reads()
        val v = DataManagementViewModel(
            CIRISApiClient(baseUrl = "http://127.0.0.1:9"), SecureStorage(), EnvFileUpdater(),
            readNodeKeyId = { "k-1" },
            callWipeSigningKey = { throw java.io.IOException("reset by peer") },
        ).also { made += it }
        v.wipeSigningKey()
        assertNull(v.errorMessage.value)
        assertEquals(UnknownActKind.WIPE_KEY, v.unknownAct.value?.kind)
        assertEquals(0, r.wipeCalls)
    }

    // ── Reset the account ────────────────────────────────────────────────────

    @Test
    fun aResetWithNoAnswerReadsSetupStateAndSaysWhatItShows() {
        val r = Reads().apply { setupRequired = true }
        val v = vm(r)
        v.factoryReset()
        assertNull(v.errorMessage.value, "never 'Failed to reset'")
        assertEquals(UnknownActRead.HAPPENED, v.unknownAct.value?.read)
        assertTrue(v.unknownAct.value!!.locksActs)
        assertFalse(v.resetSuccess.value, "the success path (restart) is not taken on a read")

        val r2 = Reads().apply { setupRequired = false }
        val v2 = vm(r2)
        v2.factoryReset()
        assertEquals(UnknownActRead.NOT_HAPPENED, v2.unknownAct.value?.read)
        assertFalse(v2.unknownAct.value!!.locksActs)

        val r3 = Reads().apply { setupRequired = null }
        val v3 = vm(r3)
        v3.factoryReset()
        assertEquals(UnknownActRead.UNREADABLE, v3.unknownAct.value?.read)
        assertTrue(v3.unknownAct.value!!.locksActs)
        assertEquals(1, r3.resetCalls)
    }

    @Test
    fun aRefusedResetStaysARefusal() {
        val r = Reads()
        val v = vm(r, reset = { ResetAccountResult(false, "API error: HTTP 403", false, reasonId = "auth.not_admin") })
        v.factoryReset()
        assertNull(v.unknownAct.value)
        assertEquals("API error: HTTP 403", v.errorMessage.value)
    }

    // ── Delete lens traces ───────────────────────────────────────────────────

    @Test
    fun aDeletionWithNoAnswerIsNotARefusalAndThePageIsReadAgain() {
        val r = Reads()
        val v = vm(r, delete = { LensDeletionResult(false, null, "error", "No answer", false, false, noAnswer = true) })
        v.deleteLensTraces("because")
        assertNull(v.errorMessage.value, "not the agent's refusal")
        assertEquals(true, v.lensDeletionResult.value?.noAnswer)
        assertTrue(r.lensReads >= 1, "the page was read again")
    }

    @Test
    fun aDeletionRefusedWithAnIdKeepsItsRefusalAndReadsNothing() {
        val r = Reads()
        val v = vm(r, delete = { LensDeletionResult(false, null, "error", "API error: HTTP 403", false, false, reasonId = "auth.x") })
        v.deleteLensTraces(null)
        assertEquals("auth.x", v.lensDeletionResult.value?.reasonId)
        assertNull(v.errorMessage.value, "said once, on the deletion's own line, and never as a status")
        assertEquals(0, r.lensReads)
    }

    // ── Erase traces ─────────────────────────────────────────────────────────

    private class Backend(val failure: Throwable) : DataErasureBackend {
        override suspend fun eraseAgentTraces(agentIdHash: String, reason: String): TraceErasureResult = throw failure
        override suspend fun deletionSigningKey(): DeletionSigningKey = throw failure
        override suspend fun deletionPublicKey(keyId: String): String = throw failure
        override suspend fun verifyDeletionProof(proof: DeletionProof): DeletionVerification = throw failure
    }

    private fun erase(failure: Throwable): Pair<Int, TraceErasureState> {
        var rereads = 0
        val c = DataErasureController(Backend(failure), CoroutineScope(Dispatchers.Unconfined), rereadAfterErase = { rereads++ })
        c.eraseAgentTraces("abcdef", "because")
        return rereads to c.traceErasure.value
    }

    @Test
    fun anEraseWithNoAnswerReadsThePageAgain() {
        val (rereads, state) = erase(java.io.IOException("timeout"))
        assertEquals(1, rereads)
        assertIs<TraceErasureState.Failed>(state)
        assertEquals(1, erase(NodeRefusal(null, null, 503)).first, "a 5xx with no reason id is no answer")
    }

    @Test
    fun anEraseRefusedWithAReasonOrA4xxReadsNothing() {
        assertEquals(0, erase(NodeRefusal("federation.erase_refused", "x", 403)).first)
        assertEquals(0, erase(NodeRefusal("x.y", null, 500)).first, "a reason id on a 5xx is a refusal")
        assertEquals(0, erase(NodeRefusal(null, "Not Found", 404)).first)
    }
}
