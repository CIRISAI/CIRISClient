package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.TelemetryApi
import ai.ciris.mobile.shared.models.AuthType
import ai.ciris.mobile.shared.models.ExportDestination
import ai.ciris.mobile.shared.models.ExportDestinationCreate
import ai.ciris.mobile.shared.models.ExportDestinationUpdate
import ai.ciris.mobile.shared.models.ExportFormat
import ai.ciris.mobile.shared.models.TelemetryResponse
import ai.ciris.mobile.shared.models.TestResult
import ai.ciris.mobile.shared.ui.screens.ReadFailure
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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The client's own wording for a served 404, which `ReadFailure.of` reads as "not on this node". */
private const val SERVED_404 = "API error: HTTP 404 Not Found"

/**
 * A node whose two telemetry reads answer what the test says — each may wait at a gate first — and which writes down
 * every write it was sent, in order.
 */
internal class FakeTelemetry(
    var answerOverview: suspend () -> TelemetryResponse = { throw RuntimeException(SERVED_404) },
    var answerDestinations: suspend () -> List<ExportDestination> = { throw RuntimeException(SERVED_404) },
    var overviewGate: CompletableDeferred<Unit>? = null,
    var destinationsGate: CompletableDeferred<Unit>? = null,
    /** What every write but the test comes to. */
    var answerWrite: suspend () -> Unit = {},
    var answerTest: suspend () -> TestResult = { TestResult(success = true, statusCode = 200, message = "Connection successful") },
) : TelemetryApi {
    val sent = mutableListOf<String>()
    var created: ExportDestinationCreate? = null
    var updated: ExportDestinationUpdate? = null
    var clearedCredential: Boolean? = null
    var destinationReads = 0

    override suspend fun overview(): TelemetryResponse {
        overviewGate?.await()
        return answerOverview()
    }
    override suspend fun exportDestinations(): List<ExportDestination> {
        destinationReads++
        destinationsGate?.await()
        return answerDestinations()
    }
    override suspend fun createDestination(destination: ExportDestinationCreate) {
        sent += "create"; created = destination
        answerWrite()
    }
    override suspend fun updateDestination(id: String, update: ExportDestinationUpdate, clearCredential: Boolean) {
        sent += "update $id"; updated = update; clearedCredential = clearCredential
        answerWrite()
    }
    override suspend fun deleteDestination(id: String) {
        sent += "delete $id"
        answerWrite()
    }
    override suspend fun testDestination(id: String): TestResult {
        sent += "test $id"
        return answerTest()
    }
}

/** An answer of the AI assistant's that is a no, as the client throws it. */
internal fun answeredNo(status: Int, body: String): AnsweredError =
    AnsweredError.of("API error: HTTP $status", status, body, carriedSession = true)

/**
 * **A failed telemetry read draws no metrics** (CSD-030), asserted on the
 * state the view model PUBLISHES after the reads answer — not awaited against
 * a stub server on a clock. `HonestStatesTest.telemetry_a_failed_read_draws_no_metrics`
 * did the latter and timed out on CI (#98, #122): the overview and the
 * destinations reads complete on two threads and each wrote the shared value
 * by read-copy-write, so one answer could publish over the other's and the
 * card never settled. The mapping of a served 404 through the real client is
 * still held next door, in `HonestStatesTest`, sequentially.
 */
class TelemetryHonestStateTest {
    private val dispatcher = UnconfinedTestDispatcher()
    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(fake: FakeTelemetry) = TelemetryViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), reads = fake).also { made += it }

    @Test
    fun a_failed_read_draws_no_metrics() {
        val vm = vm(FakeTelemetry())
        vm.refresh()
        vm.loadExportDestinations()
        val data = vm.telemetryData.value
        assertFalse(data.hasReading, "no reading, so the metric cards do not draw")
        assertNull(data.cognitiveState, "never a default WORK")
        assertIs<ReadFailure.NotOnThisNode>(data.readFailure)
        assertIs<ReadFailure.NotOnThisNode>(data.destinationsFailure, "no destinations read is not 'none configured'")
        assertFalse(vm.isLoading.value, "the read has settled")
    }

    @Test
    fun the_two_reads_keep_each_others_answer_whichever_lands_second() {
        // Destinations answers first while the overview is still out, then the
        // overview fails: the overview's failure must not publish over the
        // destinations' — and the other way round.
        val overviewGate = CompletableDeferred<Unit>()
        val slowOverview = vm(FakeTelemetry(overviewGate = overviewGate))
        slowOverview.refresh()
        slowOverview.loadExportDestinations()
        assertIs<ReadFailure.NotOnThisNode>(slowOverview.telemetryData.value.destinationsFailure)
        assertNull(slowOverview.telemetryData.value.readFailure, "the overview has not answered yet")
        overviewGate.complete(Unit)
        assertIs<ReadFailure.NotOnThisNode>(slowOverview.telemetryData.value.readFailure)
        assertIs<ReadFailure.NotOnThisNode>(slowOverview.telemetryData.value.destinationsFailure, "lost when the overview published")

        val destinationsGate = CompletableDeferred<Unit>()
        val slowDestinations = vm(FakeTelemetry(destinationsGate = destinationsGate))
        slowDestinations.refresh()
        slowDestinations.loadExportDestinations()
        assertIs<ReadFailure.NotOnThisNode>(slowDestinations.telemetryData.value.readFailure)
        destinationsGate.complete(Unit)
        assertIs<ReadFailure.NotOnThisNode>(slowDestinations.telemetryData.value.readFailure, "lost when the destinations published")
        assertIs<ReadFailure.NotOnThisNode>(slowDestinations.telemetryData.value.destinationsFailure)
    }

    @Test
    fun a_failed_read_after_a_success_drops_the_old_reading() {
        val fake = FakeTelemetry(answerOverview = {
            TelemetryResponse(
                data = ai.ciris.mobile.shared.models.TelemetryData(cognitive_state = "work", services_online = 3, services_total = 3),
            )
        })
        val vm = vm(fake)
        vm.refresh()
        assertTrue(vm.telemetryData.value.hasReading)
        assertEquals("WORK", vm.telemetryData.value.cognitiveState)

        fake.answerOverview = { throw RuntimeException("boom") }
        vm.refresh()
        val data = vm.telemetryData.value
        assertFalse(data.hasReading, "the last success must not stand as if current")
        assertNull(data.cognitiveState)
        assertIs<ReadFailure.Failed>(data.readFailure)
    }

    // ── What becomes of a write (CSD-030 `result`, `tested`) ────────────────

    private val list = listOf(ExportDestination(id = "d1", name = "Office", endpoint = "https://otlp.example.net/v1", format = ExportFormat.OTLP))
    private val save = ExportDestinationCreate(name = "Office", endpoint = "https://otlp.example.net/v1", format = ExportFormat.OTLP)

    /** A save is out and the person presses again: the destination would be made twice. */
    @Test
    fun one_write_at_a_time() {
        val out = CompletableDeferred<Unit>()
        val fake = FakeTelemetry(answerDestinations = { list }, answerWrite = { out.await() })
        val vm = vm(fake)
        vm.showAddDestinationDialog()
        vm.saveDestination(save)
        vm.saveDestination(save)
        vm.deleteDestination("d1")
        assertEquals(listOf("create"), fake.sent)
        assertTrue(vm.writing.value)
        out.complete(Unit)
        assertFalse(vm.writing.value)
        assertFalse(vm.showDestinationDialog.value, "made: the form closes")
        assertNull(vm.writeOutcome.value)
        assertEquals(1, fake.destinationReads, "and the list is read again")
    }

    // csd-case: CSD-030 create=refused
    // csd-case: CSD-030 result=declined
    @Test
    fun a_refused_save_keeps_the_form_and_says_why() {
        val fake = FakeTelemetry(answerDestinations = { list }, answerWrite = { throw answeredNo(400, """{"detail":"Destination with name 'Office' already exists"}""") })
        val vm = vm(fake)
        vm.showAddDestinationDialog()
        vm.saveDestination(save)
        assertEquals(DestinationWrite.Declined("Destination with name 'Office' already exists"), vm.writeOutcome.value)
        assertTrue(vm.showDestinationDialog.value, "the form stays open to be put right")
        assertEquals(0, fake.destinationReads, "nothing changed, so nothing is read again")
        // A 422's own words are a list of members, no sentence: the form says what it takes.
        fake.answerWrite = { throw answeredNo(422, """{"detail":[{"loc":["body","interval_seconds"],"msg":"Input should be greater than or equal to 10","input":5}]}""") }
        vm.saveDestination(save)
        assertEquals(DestinationWrite.Declined(because = null, form = true), vm.writeOutcome.value)
        // The words of a 404 name the destination by an id nobody can read.
        fake.answerWrite = { throw answeredNo(404, """{"detail":"Destination 'a3f9c1d7' not found"}""") }
        vm.saveDestination(save)
        assertEquals(DestinationWrite.Declined(because = null), vm.writeOutcome.value)
    }

    // csd-case: CSD-030 create=failed
    // csd-case: CSD-030 result=unknown
    @Test
    fun a_save_without_an_answer_is_not_a_no_and_is_not_sent_again() {
        for (broken in listOf<Throwable>(RuntimeException("timeout"), answeredNo(502, "upstream"))) {
            val fake = FakeTelemetry(answerDestinations = { list }, answerWrite = { throw broken })
            val vm = vm(fake)
            vm.showAddDestinationDialog()
            vm.saveDestination(save)
            assertEquals(DestinationWrite.Unknown, vm.writeOutcome.value, "$broken")
            assertFalse(vm.showDestinationDialog.value)
            assertEquals(1, fake.destinationReads, "the list is what tells whether it was made")
            assertEquals(listOf("create"), fake.sent)
        }
    }

    // csd-case: CSD-030 delete=refused
    // csd-case: CSD-030 delete=failed
    // csd-case: CSD-030 enable=refused
    // csd-case: CSD-030 disable=failed
    @Test
    fun a_refused_delete_and_one_without_an_answer_are_told_apart() {
        val fake = FakeTelemetry(answerDestinations = { list }, answerWrite = { throw answeredNo(400, """{"detail":"It is in use."}""") })
        val vm = vm(fake)
        vm.deleteDestination("d1")
        assertEquals(DestinationWrite.Declined("It is in use."), vm.writeOutcome.value)
        vm.setDestinationEnabled("d1", true)
        assertEquals(DestinationWrite.Declined("It is in use."), vm.writeOutcome.value)
        assertEquals(0, fake.destinationReads)
        fake.answerWrite = { throw RuntimeException("timeout") }
        vm.deleteDestination("d1")
        assertEquals(DestinationWrite.Unknown, vm.writeOutcome.value)
        vm.setDestinationEnabled("d1", false)
        assertEquals(DestinationWrite.Unknown, vm.writeOutcome.value)
        assertEquals(2, fake.destinationReads)
        // The next thing the person does takes the line away.
        vm.showAddDestinationDialog()
        assertNull(vm.writeOutcome.value)
    }

    // csd-case: CSD-030 test=refused
    // csd-case: CSD-030 test=failed
    @Test
    fun a_no_to_the_test_is_not_the_endpoint_failing() {
        val fake = FakeTelemetry(answerDestinations = { list }, answerTest = { throw answeredNo(400, """{"detail":"Not now."}""") })
        val vm = vm(fake)
        vm.testDestination("d1")
        assertEquals(DestinationTest.Declined("d1", "Not now."), vm.testResult.value)
        fake.answerTest = { throw RuntimeException("timeout") }
        vm.testDestination("d1")
        assertEquals(DestinationTest.Unknown("d1"), vm.testResult.value)
        assertEquals(1, fake.destinationReads)
        val answer = TestResult(success = false, statusCode = 503, message = "Server returned 503")
        fake.answerTest = { answer }
        vm.testDestination("d1")
        assertEquals(DestinationTest.Answered("d1", answer), vm.testResult.value, "what the endpoint did is the test's own answer")
    }

    /** One test at a time: the second press sends nothing. */
    @Test
    fun a_test_that_is_out_is_not_sent_twice() {
        val out = CompletableDeferred<TestResult>()
        val fake = FakeTelemetry(answerDestinations = { list }, answerTest = { out.await() })
        val vm = vm(fake)
        vm.testDestination("d1")
        vm.testDestination("d1")
        assertEquals(listOf("test d1"), fake.sent)
        assertEquals("d1", vm.testing.value)
        out.complete(TestResult(success = true, message = "ok"))
        assertNull(vm.testing.value)
    }

    // csd-case: CSD-030 update=done
    @Test
    fun an_edit_saved_with_no_credential_leaves_none_behind() {
        val fake = FakeTelemetry(answerDestinations = { list })
        val vm = vm(fake)
        val stored = list.single().copy(authType = AuthType.BEARER, authValue = "***REDACTED***")
        vm.showEditDestinationDialog(stored)
        vm.saveDestination(save.copy(authType = AuthType.NONE))
        assertEquals(true, fake.clearedCredential, "None is what the form showed, so none is what stays")
        vm.showEditDestinationDialog(stored)
        vm.saveDestination(save.copy(authType = AuthType.BEARER))
        assertEquals(false, fake.clearedCredential, "a field left blank keeps the stored one")
        vm.setDestinationEnabled("d1", true)
        assertEquals(false, fake.clearedCredential)
    }

    /** The view model is the app's: what the last visit read, wrote and left open must not greet the next one (#701). */
    @Test
    fun each_visit_starts_with_nothing_read() {
        val fake = FakeTelemetry(
            answerOverview = { TelemetryResponse(data = ai.ciris.mobile.shared.models.TelemetryData(cognitive_state = "WORK")) },
            answerDestinations = { list },
        )
        val vm = vm(fake)
        vm.startPolling(); vm.loadExportDestinations()
        assertTrue(vm.telemetryData.value.hasReading && vm.telemetryData.value.destinationsRead)
        vm.testDestination("d1")
        vm.showEditDestinationDialog(list.single())
        // Refresh is pressed and the page left while it is out: its answer belongs to nobody's visit.
        val late = CompletableDeferred<Unit>()
        fake.overviewGate = late; fake.destinationsGate = late
        vm.refresh(); vm.loadExportDestinations()
        vm.stopPolling()

        val now = CompletableDeferred<Unit>()
        fake.overviewGate = now; fake.destinationsGate = now
        vm.startPolling(); vm.loadExportDestinations()
        fun nothingYet(why: String) {
            assertFalse(vm.telemetryData.value.hasReading, why)
            assertFalse(vm.telemetryData.value.destinationsRead, why)
            assertTrue(vm.exportDestinations.value.isEmpty(), why)
            assertTrue(vm.isLoading.value && vm.destinationsLoading.value, why)
        }
        nothingYet("the last visit's answers are gone")
        assertFalse(vm.showDestinationDialog.value, "and its form")
        assertNull(vm.testResult.value, "and its test's line")
        late.complete(Unit)
        nothingYet("the last visit's reads don't answer into this one")
        now.complete(Unit)
        assertTrue(vm.telemetryData.value.hasReading && vm.telemetryData.value.destinationsRead)
        assertFalse(vm.isLoading.value || vm.destinationsLoading.value)
    }
}
