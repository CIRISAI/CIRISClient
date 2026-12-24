package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.AdminLadderCommitRequest
import ai.ciris.mobile.shared.models.AdminMessage
import ai.ciris.mobile.shared.models.AdminOpOutcome
import ai.ciris.mobile.shared.models.AdminOpResponse
import ai.ciris.mobile.shared.models.AdminPreviewOutcome
import ai.ciris.mobile.shared.models.AdminPreviewResponse
import ai.ciris.mobile.shared.models.AdminRefusal
import ai.ciris.mobile.shared.models.AdminSelectionDto
import ai.ciris.mobile.shared.models.CatalogueSource
import ai.ciris.mobile.shared.models.LadderRung
import ai.ciris.mobile.shared.models.capability.NodeEdition
import androidx.lifecycle.ViewModel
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeLadder(
    var commit: (LadderRung) -> AdminOpOutcome,
    var preview: suspend () -> AdminPreviewOutcome,
) : AdminLadderApi {
    var previews = 0
    var commits = 0
    override suspend fun preview(selection: AdminSelectionDto): AdminPreviewOutcome {
        previews += 1
        return preview()
    }
    override suspend fun commit(op: LadderRung, request: AdminLadderCommitRequest): AdminOpOutcome {
        commits += 1
        return commit(op)
    }
}

/** A ladder commit that gets no answer is not known to have failed, and the node is asked again (CSD-065). */
class AdminLadderNoAnswerTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun previewOf(hash: String) = AdminPreviewOutcome.Ok(AdminPreviewResponse(selectionHash = hash))

    private fun ready(
        fake: FakeLadder,
        op: LadderRung? = null,
        edition: () -> NodeEdition = { NodeEdition.EDITION_1 },
    ): AdminLadderViewModel {
        val vm = AdminLadderViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), fake, edition).also { made += it }
        op?.let { vm.selectOp(it) }
        vm.setAttestingKeyId("key-a")
        vm.runPreview()
        vm.setDelegationId("deleg-1")
        vm.setReason("because")
        fake.previews = 0
        return vm
    }

    /**
     * An edition 2 node lists the ladder in GET /v1/operations and serves none of it
     * (CIRISServer#914): the ladder is not offered there and nothing is sent. An unread
     * edition offers nothing either.
     */
    @Test
    fun onANodeThatDoesNotServeTheLadderNoPreviewAndNoCommitIsSent() {
        assertTrue(LadderEditionGate.offered(NodeEdition.EDITION_1))
        for (e in listOf(NodeEdition.EDITION_2, NodeEdition.UNKNOWN)) {
            assertFalse(LadderEditionGate.offered(e), "$e")
            val fake = FakeLadder(commit = { error("a commit was sent on $e") }, preview = { previewOf("h") })
            val vm = AdminLadderViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), fake) { e }.also { made += it }
            assertFalse(vm.offered(), "$e")
            vm.setAttestingKeyId("key-a")
            vm.runPreview()
            vm.setDelegationId("deleg-1")
            vm.setReason("because")
            vm.commit()
            vm.load()
            assertEquals(0, fake.previews, "$e: no preview is sent")
            assertEquals(0, fake.commits, "$e: no commit is sent")
            assertNull(vm.state.value.preview, "$e: and none is shown")
            assertEquals(CatalogueSource.NotLoaded, vm.state.value.catalogueSource, "$e: the catalogue is not read")
        }
    }

    @Test
    fun aDroppedConnectionOnEveryRungAsksThePreviewAgainAndKeepsTheNoAnswerLine() {
        for (op in LadderRung.fallback()) {
            var n = 0
            val fake = FakeLadder(
                commit = { throw RuntimeException("connection reset") },
                preview = { n += 1; previewOf(if (n == 1) "h-before" else "h-after") },
            )
            val vm = ready(fake, op)
            assertEquals("h-before", vm.state.value.preview?.selectionHash, op.op)
            vm.commit()
            val s = vm.state.value
            assertEquals(1, fake.commits, op.op)
            assertEquals(1, fake.previews, "${op.op}: the selection is read again")
            assertNotNull(s.commitError, "${op.op}: the no-answer line stays")
            assertNull(s.result)
            assertNull(s.commitRefusal)
            assertEquals(false, s.committing)
            assertEquals("h-after", s.preview?.selectionHash, "${op.op}: what the node holds now is what shows")
        }
    }

    @Test
    fun anUnreadableFiveHundredIsNoAnswerToo() {
        val fake = FakeLadder(
            commit = { AdminOpOutcome.Refused(502, AdminRefusal(refusal = "unparsable_response", message = AdminMessage("x", "y"))) },
            preview = { previewOf("h") },
        )
        val vm = ready(fake)
        vm.commit()
        assertNotNull(vm.state.value.commitError)
        assertNull(vm.state.value.commitRefusal)
        assertEquals(1, fake.previews)
    }

    @Test
    fun aRefusalWithAnIdStaysARefusalAndReadsNothing() {
        val fake = FakeLadder(
            commit = { AdminOpOutcome.Refused(403, AdminRefusal(refusal = "quorum_insufficient")) },
            preview = { previewOf("h") },
        )
        val vm = ready(fake)
        vm.commit()
        assertEquals("quorum_insufficient", vm.state.value.commitRefusal?.refusal)
        assertNull(vm.state.value.commitError)
        assertEquals(0, fake.previews)
    }

    @Test
    fun aCommitThatAnswersReadsNothingAgain() {
        val fake = FakeLadder(
            commit = { AdminOpOutcome.Ok(AdminOpResponse(op = "x")) },
            preview = { previewOf("h") },
        )
        val vm = ready(fake)
        vm.commit()
        assertNotNull(vm.state.value.result)
        assertEquals(0, fake.previews)
    }

    @Test
    fun aReReadThatAlsoGetsNoAnswerKeepsTheLineAndTheOldPreview() {
        var n = 0
        val fake = FakeLadder(
            commit = { throw RuntimeException("timeout") },
            preview = { n += 1; if (n == 1) previewOf("h-before") else throw RuntimeException("timeout") },
        )
        val vm = ready(fake)
        vm.commit()
        assertTrue(vm.state.value.commitError != null)
        assertEquals("h-before", vm.state.value.preview?.selectionHash)
        assertEquals(HeldRows.UNREAD, vm.state.value.heldRows, "and says that this read failed as well")
    }

    /** The page says how the second look stands (CSD-065 `held_rows_line`): asked, read, or let go with what it was about. */
    @Test
    fun theSecondLookSaysHowItStandsAndGoesWithItsSelection() {
        val asked = CompletableDeferred<AdminPreviewOutcome>()
        var n = 0
        val fake = FakeLadder(
            commit = { throw RuntimeException("connection reset") },
            preview = { n += 1; if (n == 2) asked.await() else previewOf("h-$n") },
        )
        val vm = ready(fake)
        assertEquals(HeldRows.NOT_ASKED, vm.state.value.heldRows, "a preview the person asked for is no second look")
        vm.commit()
        assertEquals(HeldRows.ASKING, vm.state.value.heldRows)
        assertEquals("h-1", vm.state.value.preview?.selectionHash, "the old one stays until the answer")
        asked.complete(previewOf("h-2"))
        assertEquals(HeldRows.READ, vm.state.value.heldRows)
        assertEquals("h-2", vm.state.value.preview?.selectionHash)
        vm.runPreview()
        assertEquals(HeldRows.NOT_ASKED, vm.state.value.heldRows, "a new preview is its own answer")
        vm.commit()
        assertEquals(HeldRows.READ, vm.state.value.heldRows)
        vm.setAttestingKeyId("key-b")
        assertEquals(HeldRows.NOT_ASKED, vm.state.value.heldRows, "it was about the selection that is gone")
    }

    /** An answer about a selection the form no longer holds is dropped: a preview is only ever drawn beside what it covers. */
    @Test
    fun anAnswerAboutASelectionThatWasEditedMeanwhileIsNotPutBack() {
        val asked = CompletableDeferred<AdminPreviewOutcome>()
        var n = 0
        val fake = FakeLadder(
            commit = { throw RuntimeException("connection reset") },
            preview = { n += 1; if (n >= 2) asked.await() else previewOf("h-$n") },
        )
        val vm = ready(fake)
        vm.commit()
        vm.setAttestingKeyId("key-b")
        asked.complete(previewOf("h-old"))
        assertNull(vm.state.value.preview, "the second look was about key-a")
        assertNull(vm.state.value.previewedSelection)
        assertEquals(HeldRows.NOT_ASKED, vm.state.value.heldRows)

        val slow = CompletableDeferred<AdminPreviewOutcome>()
        val other = FakeLadder(commit = { error("nothing to commit") }, preview = { slow.await() })
        val typing = ready(other)
        typing.setAttestingKeyId("key-b")
        slow.complete(previewOf("h-a"))
        assertNull(typing.state.value.preview, "the preview was about key-a")
        assertEquals(false, typing.state.value.previewing, "and the button is free again")
    }
}
