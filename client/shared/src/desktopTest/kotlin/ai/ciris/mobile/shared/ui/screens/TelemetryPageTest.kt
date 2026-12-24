package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.AuthType
import ai.ciris.mobile.shared.models.ExportDestination
import ai.ciris.mobile.shared.models.ExportFormat
import ai.ciris.mobile.shared.models.SignalType
import ai.ciris.mobile.shared.models.TelemetryResponse
import ai.ciris.mobile.shared.models.TestResult
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.FakeTelemetry
import ai.ciris.mobile.shared.viewmodels.TelemetryViewModel
import ai.ciris.mobile.shared.viewmodels.answeredNo
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import kotlin.test.assertTrue
import ai.ciris.mobile.shared.models.TelemetryData as Overview

/**
 * **Telemetry, drawn and pressed** (CSD-030). Before a destination that takes traces is saved or turned on, the person
 * has read what traces hold (CIRISClient#686); nothing that starts, moves or ends a flow out of the device is sent from
 * one press; and nothing is called "none" or 0 that nobody said was (#709).
 *
 * The real screen over the real view model, with a fake AI assistant. Words come out as their keys here.
 */
class TelemetryPageTest {

    private val made = mutableListOf<ViewModel>()
    private val on get() = FirstRunKit.registered
    private fun text(tag: String): String? = on[tag]?.text

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        FirstRunKit.arm()
    }

    @AfterTest
    fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private val traces = ExportDestination(
        id = "d1", name = "Office", endpoint = "https://otlp.example.net/v1", format = ExportFormat.OTLP,
        signals = listOf(SignalType.METRICS, SignalType.TRACES), authType = AuthType.BEARER, authValue = "***REDACTED***",
        intervalSeconds = 30, enabled = false,
    )

    private fun answering(vararg destinations: ExportDestination) = FakeTelemetry(
        answerOverview = { TelemetryResponse(data = Overview(services_online = 21, services_total = 23, cognitive_state = "WORK")) },
        answerDestinations = { destinations.toList() },
    )

    @Composable
    private fun Page(vm: TelemetryViewModel) {
        DisposableEffect(vm) {
            vm.startPolling()
            vm.loadExportDestinations()
            onDispose { vm.stopPolling() }
        }
        val data by vm.telemetryData.collectAsState()
        val loading by vm.isLoading.collectAsState()
        val destinations by vm.exportDestinations.collectAsState()
        val destinationsLoading by vm.destinationsLoading.collectAsState()
        val writing by vm.writing.collectAsState()
        val outcome by vm.writeOutcome.collectAsState()
        val form by vm.showDestinationDialog.collectAsState()
        val editing by vm.editingDestination.collectAsState()
        val testing by vm.testing.collectAsState()
        val test by vm.testResult.collectAsState()
        TelemetryScreen(
            telemetryData = data, isLoading = loading, onRefresh = { vm.refresh(); vm.loadExportDestinations() }, onNavigateBack = {},
            exportDestinations = destinations, destinationsLoading = destinationsLoading, writing = writing, writeOutcome = outcome,
            showDestinationDialog = form, editingDestination = editing, testing = testing, testResult = test,
            onAddDestination = vm::showAddDestinationDialog, onEditDestination = vm::showEditDestinationDialog,
            onDeleteDestination = vm::deleteDestination, onSetDestinationEnabled = vm::setDestinationEnabled,
            onTestDestination = vm::testDestination, onSaveDestination = vm::saveDestination,
            onClearWriteOutcome = vm::clearWriteOutcome, onDismissDialog = vm::dismissDestinationDialog, onClearTestResult = vm::clearTestResult,
        )
    }

    private class Hand(val until: (() -> Boolean) -> Unit, val frames: () -> Unit) {
        fun press(tag: String) {
            assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${FirstRunKit.registered.keys}")
            frames()
        }
        fun type(tag: String, text: String) {
            assertTrue(TestAutomation.hasInputSink(tag), "$tag takes no text: ${FirstRunKit.registered.keys}")
            TestAutomation.requestTextInput(tag, text, clearFirst = true)
            frames()
        }
    }

    /** Tall enough that the whole list is composed. [english]: in the app's words, not in their keys. */
    private fun page(fake: FakeTelemetry, width: Int = 500, font: Float = 1f, english: Boolean = false, steps: Hand.() -> Unit) {
        val vm = TelemetryViewModel(CIRISApiClient(baseUrl = "http://127.0.0.1:9"), reads = fake).also { made += it }
        FirstRunKit.registered.clear()
        FirstRunKit.Scene(width, (2400 * font).toInt(), 1f, font) { if (english) FirstRunKit.Themed { Page(vm) } else Page(vm) }.use { scene ->
            scene.frames(12)
            Hand(scene::framesUntil) { scene.frames(12) }.steps()
        }
    }

    private fun facts(prefix: String) = (1..3).map { text("${prefix}_fact_$it") }

    // ── #686: what traces hold is read before they leave ───────────────────

    // csd-case: CSD-030 create=done
    // csd-case: CSD-030 destinations.answer=listed
    @Test
    fun traces_are_explained_when_they_are_ticked_and_again_before_the_save() {
        val fake = answering()
        page(fake) {
            press("btn_telemetry_add")
            type("input_telemetry_name", "Office")
            type("input_telemetry_endpoint", "https://otlp.example.net/v1")
            assertFalse("txt_telemetry_traces_warning" in on, "metrics alone need no warning")
            press("opt_telemetry_signals.with_traces")
            assertEquals("mobile.telemetry_traces_warning", text("txt_telemetry_traces_warning"))

            press("btn_telemetry_save")
            assertTrue("sheet_telemetry_confirm_create" in on, "Save asks first: ${on.keys}")
            assertEquals(emptyList(), fake.sent, "and nothing is sent yet")
            assertTrue("mobile.telemetry_traces_warning" in text("telemetry_confirm_create_note").orEmpty(), "the sheet says it again: ${text("telemetry_confirm_create_note")}")
            assertTrue("mobile.telemetry_sent_stays" in text("telemetry_confirm_create_note").orEmpty())
            val (where, what, credential) = facts("telemetry_confirm_create")
            assertTrue("https://otlp.example.net/v1" in where.orEmpty() && "60" in where.orEmpty(), "where to and how often: $where")
            assertTrue("mobile.telemetry_signal_traces" in what.orEmpty() && "mobile.adapter_metrics" in what.orEmpty(), "$what")
            assertTrue("mobile.common_none" in credential.orEmpty(), "$credential")

            press("btn_telemetry_confirm_create_cancel")
            assertEquals(emptyList(), fake.sent)
            assertEquals("Office", text("input_telemetry_name"), "the form is as it was")
            press("btn_telemetry_save")
            press("btn_telemetry_confirm_create_confirm")
        }
        assertEquals(listOf("create"), fake.sent)
        assertEquals(setOf(SignalType.METRICS, SignalType.TRACES), fake.created?.signals?.toSet(), "what was shown is what was sent")
    }

    // csd-case: CSD-030 enable=done
    // csd-case: CSD-030 disable=done
    @Test
    fun turning_on_a_destination_says_what_its_traces_hold_and_turning_it_off_is_one_step() {
        val off = answering(traces)
        page(off) {
            press("btn_telemetry_enable.d1")
            assertEquals(emptyList(), off.sent, "the switch asks first")
            assertTrue("mobile.telemetry_traces_warning" in text("telemetry_confirm_enable_note").orEmpty(), "${on.keys}")
            assertTrue("https://otlp.example.net/v1" in facts("telemetry_confirm_enable")[0].orEmpty())
            press("btn_telemetry_confirm_enable_confirm")
        }
        assertEquals(listOf("update d1"), off.sent)
        assertEquals(true, off.updated?.enabled)

        val running = answering(traces.copy(enabled = true))
        page(running) { press("btn_telemetry_disable.d1") }
        assertEquals(listOf("update d1"), running.sent, "the way out of the flow asks nothing")
        assertEquals(false, running.updated?.enabled)
    }

    @Test
    fun an_edit_that_takes_traces_is_told_the_same_and_shows_what_becomes_of_the_credential() {
        val fake = answering(traces)
        page(fake) {
            press("btn_telemetry_edit.d1")
            assertTrue("txt_telemetry_traces_warning" in on, "they are ticked already")
            press("btn_telemetry_save_changes")
            val note = text("telemetry_confirm_update_note").orEmpty()
            assertTrue("mobile.telemetry_traces_warning" in note, note)
            assertTrue("mobile.telemetry_saved_off" in note, "it stays off, so nothing is sent: $note")
            assertTrue("mobile.telemetry_credential_kept" in facts("telemetry_confirm_update")[2].orEmpty(), "${facts("telemetry_confirm_update")}")
            press("btn_telemetry_confirm_update_cancel")
            press("opt_telemetry_auth_type")
            press("opt_telemetry_auth_type.none")
            press("btn_telemetry_save_changes")
            assertTrue("mobile.telemetry_credential_removed" in facts("telemetry_confirm_update")[2].orEmpty(), "${facts("telemetry_confirm_update")}")
            press("btn_telemetry_confirm_update_confirm")
        }
        assertEquals(true, fake.clearedCredential)
    }

    // csd-case: CSD-030 delete=done
    @Test
    fun a_destination_is_deleted_only_from_its_sheet() {
        val fake = answering(traces)
        page(fake) {
            press("btn_telemetry_delete.d1")
            assertEquals(emptyList(), fake.sent)
            assertTrue("mobile.telemetry_delete_credential" in facts("telemetry_confirm_delete")[1].orEmpty(), "the credential goes too: ${facts("telemetry_confirm_delete")}")
            press("btn_telemetry_confirm_delete_cancel")
            assertEquals(emptyList(), fake.sent)
            press("btn_telemetry_delete.d1")
            press("btn_telemetry_confirm_delete_confirm")
        }
        assertEquals(listOf("delete d1"), fake.sent)
    }

    /** The AI assistant takes one address twice, metrics here and traces there: what is taken away is this one of them, and the other goes on. */
    @Test
    fun deleting_a_destination_promises_nothing_about_its_address() {
        val other = traces.copy(id = "d2", name = "Office traces", signals = listOf(SignalType.TRACES), enabled = true)
        page(answering(traces.copy(enabled = true), other), english = true) {
            press("btn_telemetry_delete.d1")
            val said = facts("telemetry_confirm_delete")
            assertEquals("Nothing more is sent to this destination. Other destinations stay as they are.", said[0])
            assertFalse(said.any { "otlp.example.net" in it.orEmpty() }, "$said")
        }
    }

    // ── what nobody said is not drawn as said ──────────────────────────────

    // csd-case: CSD-030 destinations=ok
    // csd-case: CSD-030 destinations.answer=declined
    // csd-case: CSD-030 destinations.answer=not_here
    // csd-case: CSD-030 destinations=failed
    @Test
    fun none_is_configured_only_when_the_list_said_so_and_only_then_can_one_be_added() {
        val gate = CompletableDeferred<Unit>()
        val fake = answering().apply { destinationsGate = gate }
        page(fake) {
            assertEquals("loading", text("state_telemetry_destinations"))
            assertTrue("state_telemetry_destinations__loading" in on && "telemetry_destinations_empty" !in on, "${on.keys}")
            assertFalse("btn_telemetry_add" in on, "no form before the list is known")
            gate.complete(Unit)
            frames()
            assertEquals("empty", text("state_telemetry_destinations"))
            assertTrue("telemetry_destinations_empty" in on && "btn_telemetry_add" in on, "${on.keys}")
            // A role below ADMIN is refused the list, and could save nothing either.
            fake.answerDestinations = { throw answeredNo(403, """{"detail":"Insufficient permissions."}""") }
            press("btn_telemetry_refresh")
            assertEquals("refused", text("state_telemetry_destinations"))
            assertFalse("btn_telemetry_add" in on || "telemetry_destinations_empty" in on, "${on.keys}")
            fake.answerDestinations = { throw answeredNo(404, "") }
            press("btn_telemetry_refresh")
            assertEquals("not_on_this_node", text("state_telemetry_destinations"))
            fake.answerDestinations = { throw answeredNo(500, "") }
            press("btn_telemetry_refresh")
            assertEquals("error", text("state_telemetry_destinations"))
            assertFalse("btn_telemetry_add" in on)
        }
    }

    // csd-case: CSD-030 overview=ok
    // csd-case: CSD-030 overview.answer=refused
    // csd-case: CSD-030 overview=failed
    @Test
    fun while_the_overview_is_read_no_old_answer_stands_as_this_one() {
        val fake = answering()
        page(fake) {
            assertEquals("populated", text("state_telemetry_reading"))
            assertEquals("21/23", text("stat_telemetry_services_online"))
            val gate = CompletableDeferred<Unit>()
            fake.overviewGate = gate
            press("btn_telemetry_refresh")
            assertTrue("telemetry_loading" in on && "stat_telemetry_services_online" !in on, "${on.keys}")
            assertFalse(TestAutomation.triggerClick("btn_telemetry_refresh"), "off while the read is out")
            until { "btn_telemetry_refresh__reason" in on }
            assertEquals("mobile.state_loading", text("btn_telemetry_refresh__reason"), "and says why")
            fake.answerOverview = { throw answeredNo(423, """{"detail":{"kind":"stopped_by_owner","message":"stopped"}}""") }
            gate.complete(Unit)
            frames()
            assertEquals("refused", text("state_telemetry_reading"))
            fake.answerOverview = { throw answeredNo(503, "") }
            press("btn_telemetry_refresh")
            assertEquals("error", text("state_telemetry_reading"))
            assertFalse("stat_telemetry_cpu" in on)
        }
    }

    @Test
    fun a_figure_that_was_not_sent_is_a_dash_and_the_cost_is_drawn() {
        val fake = answering()
        val figures = listOf("cpu", "memory", "disk", "messages", "tasks", "errors", "tokens_24h")
        page(fake) {
            for (f in figures) assertEquals(NOT_READ, text("stat_telemetry_$f"), f)
            assertEquals("mobile.interact_state_work", text("txt_telemetry_cognitive_state"))
        }
        fake.answerOverview = { TelemetryResponse(data = Overview(errors_24h = 0, tokens_24h = 184203.0, disk_used_mb = 2150.4)) }
        page(fake) {
            assertEquals(NOT_READ, text("stat_telemetry_services_online"))
            assertEquals(NOT_READ, text("txt_telemetry_cognitive_state"))
            assertEquals("0", text("stat_telemetry_errors"), "a zero that was sent is a zero")
            assertEquals("184203", text("stat_telemetry_tokens_24h"))
            assertEquals("mobile.setup_privacy_unit_gb", text("stat_telemetry_disk"))
        }
    }

    // ── what became of an act ──────────────────────────────────────────────

    @Test
    fun save_says_what_it_waits_for() {
        page(answering()) {
            press("btn_telemetry_add")
            val reason = text("btn_telemetry_save__reason").orEmpty()
            assertTrue("mobile.common_required" in reason && "mobile.telemetry_name" in reason && "mobile.telemetry_endpoint" in reason, reason)
            assertFalse(TestAutomation.triggerClick("btn_telemetry_save"), "off")
            type("input_telemetry_name", "Office")
            type("input_telemetry_endpoint", "https://otlp.example.net/v1")
            assertFalse("btn_telemetry_save__reason" in on, "${on.keys}")
            // A blank interval used to be sent as 60, which the form did not show.
            type("input_telemetry_interval", "")
            assertTrue("mobile.telemetry_interval" in text("btn_telemetry_save__reason").orEmpty())
            assertFalse(TestAutomation.triggerClick("btn_telemetry_save"))
        }
    }

    /**
     * The AI assistant takes a custom header without a name. On an edit it then goes on under the old one, on a new
     * destination it can't be tested at all, and neither is said: so Save waits for the name.
     */
    @Test
    fun a_custom_header_is_saved_only_with_its_name() {
        val fake = answering(traces.copy(authType = AuthType.HEADER, authHeader = "X-Old-Name"))
        page(fake) {
            press("btn_telemetry_edit.d1")
            assertFalse("btn_telemetry_save_changes__reason" in on, "it has its name: ${on.keys}")
            type("input_telemetry_header", "")
            assertEquals("mobile.common_required: mobile.telemetry_header_name", text("btn_telemetry_save_changes__reason"))
            assertFalse(TestAutomation.triggerClick("btn_telemetry_save_changes"), "off")
            press("btn_telemetry_cancel")

            press("btn_telemetry_add")
            type("input_telemetry_name", "Home")
            type("input_telemetry_endpoint", "https://otlp.example.net/v1")
            press("opt_telemetry_auth_type")
            press("opt_telemetry_auth_type.header")
            type("input_telemetry_secret", "not-a-real-token")
            assertEquals("mobile.common_required: mobile.telemetry_header_name", text("btn_telemetry_save__reason"))
            assertFalse(TestAutomation.triggerClick("btn_telemetry_save"), "off")
            type("input_telemetry_header", "X-Home-Key")
            press("btn_telemetry_save")
            assertTrue("X-Home-Key" in facts("telemetry_confirm_create")[2].orEmpty(), "${facts("telemetry_confirm_create")}")
            press("btn_telemetry_confirm_create_confirm")
        }
        assertEquals(listOf("create"), fake.sent)
        assertEquals("X-Home-Key", fake.created?.authHeader)
    }

    @Test
    fun a_refusal_is_said_in_the_form_and_no_answer_on_the_page() {
        val fake = answering(traces).apply { answerWrite = { throw answeredNo(422, """{"detail":[{"msg":"no"}]}""") } }
        page(fake) {
            press("btn_telemetry_edit.d1")
            press("btn_telemetry_save_changes")
            press("btn_telemetry_confirm_update_confirm")
            assertEquals("mobile.telemetry_form_not_accepted", text("txt_telemetry_form_declined"))
            assertTrue("input_telemetry_name" in on, "the form stays open")
            fake.answerWrite = { throw RuntimeException("timeout") }
            press("btn_telemetry_save_changes")
            press("btn_telemetry_confirm_update_confirm")
            assertFalse("input_telemetry_name" in on, "the form closes: ${on.keys}")
            assertEquals("mobile.invites_no_answer", text("txt_telemetry_write_unknown"))
            // The switch that sprang back without a word.
            fake.answerWrite = { throw answeredNo(400, "") }
            press("btn_telemetry_enable.d1")
            assertFalse("txt_telemetry_write_unknown" in on, "the next act takes the last one's line away")
            press("btn_telemetry_confirm_enable_confirm")
            assertEquals("mobile.telemetry_declined", text("txt_telemetry_write_declined"))
        }
    }

    // csd-case: CSD-030 test=done
    @Test
    fun a_test_that_was_refused_does_not_say_the_endpoint_failed() {
        val fake = answering(traces).apply { answerTest = { throw answeredNo(403, """{"detail":"Insufficient permissions. Requires ADMIN role or higher."}""") } }
        page(fake) {
            press("btn_telemetry_test.d1")
            assertFalse("403" in text("txt_telemetry_test_result.d1").orEmpty(), text("txt_telemetry_test_result.d1"))
            fake.answerTest = { TestResult(success = false, statusCode = 503, message = "Server returned 503") }
            press("btn_telemetry_test.d1")
            assertEquals("Server returned 503", text("txt_telemetry_test_result.d1"))
            press("btn_telemetry_clear_test.d1")
            assertFalse("txt_telemetry_test_result.d1" in on)
        }
    }

    /** One test goes out at a time, and it may take twenty seconds: no other row's looks as if it could be sent. */
    @Test
    fun while_a_test_is_out_every_rows_test_is_off_and_says_why() {
        val out = CompletableDeferred<TestResult>()
        val fake = answering(traces, traces.copy(id = "d2", name = "Home")).apply { answerTest = { out.await() } }
        page(fake) {
            press("btn_telemetry_test.d1")
            for (row in listOf("d1", "d2")) {
                assertFalse(TestAutomation.triggerClick("btn_telemetry_test.$row"), "$row: off")
                assertEquals("mobile.state_loading", text("btn_telemetry_test__reason.$row"), row)
            }
            out.complete(TestResult(success = true, message = "Connection successful"))
            frames()
            assertEquals("Connection successful", text("txt_telemetry_test_result.d1"))
            press("btn_telemetry_test.d2")
        }
        assertEquals(listOf("test d1", "test d2"), fake.sent)
    }

    // ── the row, on a phone ────────────────────────────────────────────────

    /** All that leaves the device is on the row: a third signal takes neither its own words nor the format off a phone. */
    @Test
    fun a_row_on_a_phone_has_room_for_every_signal_and_the_format() {
        val all = traces.copy(id = "d2", name = "Home", signals = SignalType.entries)
        for (font in listOf(1f, 1.5f)) page(answering(traces.copy(signals = listOf(SignalType.METRICS)), all), width = 360, font = font, english = true) {
            val (alone, beside) = listOf("d1", "d2").map { on.getValue("chip_telemetry_destination_format.$it") }
            assertTrue(alone.w > 0 && alone.h > 0, "$alone")
            assertEquals(alone.w to alone.h, beside.w to beside.h, "the format after three signals, text at $font")
        }
    }

    /** With large text too the row says what leaves: a chip is as tall as its words, on two lines where one is too short for them. */
    @Test
    fun a_signals_chip_is_as_tall_as_its_words() {
        val row = traces.copy(signals = listOf(SignalType.TRACES), format = ExportFormat.PROMETHEUS)
        for ((font, lines) in listOf(2f to 1, 3f to 2)) page(answering(row), width = 360, font = font, english = true) {
            // The format is under the chip, 4 dp lower, and is itself one line of the same text and 8 dp.
            val format = on.getValue("chip_telemetry_destination_format.d1")
            val chip = format.y - on.getValue("chip_telemetry_destination_signals.d1").y - 4
            assertTrue(chip >= lines * (format.h - 8), "$chip dp for $lines line(s) of ${format.h - 8}, text at $font")
        }
    }
}
