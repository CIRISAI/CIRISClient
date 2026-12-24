package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.AdminLadderCommitRequest
import ai.ciris.mobile.shared.models.AdminOpOutcome
import ai.ciris.mobile.shared.models.AdminPreviewOutcome
import ai.ciris.mobile.shared.models.AdminPreviewResponse
import ai.ciris.mobile.shared.models.AdminSelectionDto
import ai.ciris.mobile.shared.models.LadderRung
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.OwnedNodesDto
import ai.ciris.mobile.shared.models.safety.AgeBand
import ai.ciris.mobile.shared.models.safety.ExistenceVerdict
import ai.ciris.mobile.shared.models.safety.ModerationDuty
import ai.ciris.mobile.shared.models.safety.ModerationResponse
import ai.ciris.mobile.shared.models.safety.NamedModeratorResponse
import ai.ciris.mobile.shared.models.safety.SafetyStatusResponse
import ai.ciris.mobile.shared.models.safety.WatchlistClass
import ai.ciris.mobile.shared.models.safety.WatchlistListResponse
import ai.ciris.mobile.shared.models.safety.WatchlistMode
import ai.ciris.mobile.shared.models.safety.WatchlistResponse
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.AdminLadderApi
import ai.ciris.mobile.shared.viewmodels.AdminLadderViewModel
import ai.ciris.mobile.shared.viewmodels.SafetyApi
import ai.ciris.mobile.shared.viewmodels.SafetyViewModel
import ai.ciris.mobile.shared.viewmodels.selfAgeStatus
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * **Child safety and Moderation, drawn and pressed** (CSD-066, CSD-065): a press that can't be sent says what is missing
 * and opens nothing, a control that is off says why, and every line under the forms is a sentence of the bundle.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SafetyPagesDrawnTest {
    private val made = mutableListOf<ViewModel>()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(PageThread)
        FirstRunKit.arm()
    }

    @AfterTest
    fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private fun text(tag: String) = FirstRunKit.registered[tag]?.text
    private fun has(tag: String) = tag in FirstRunKit.registered

    /** The sentence of the bundle; a key it doesn't hold is a line no person can read. */
    private fun words(key: String) = FirstRunKit.english.getString(key).also { assertNotEquals(key, it, "no such sentence") }

    private fun FirstRunKit.Scene.until(what: String, holds: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!holds()) {
            assertTrue(System.nanoTime() < end, "$what; drawn: ${FirstRunKit.registered.mapValues { it.value.text }}")
            frames(1)
            Thread.sleep(10)
        }
    }

    private fun FirstRunKit.Scene.type(tag: String, value: String) {
        TestAutomation.requestTextInput(tag, value, clearFirst = true)
        until("$tag took nothing") { TestAutomation.inputValue(tag) == value }
    }

    /** One press, once the control takes one: what turns it on again can be drawn a frame before it is on. */
    private fun FirstRunKit.Scene.press(tag: String) = until("$tag takes no press") { TestAutomation.triggerClick(tag) }

    private fun draw(content: @Composable () -> Unit, then: FirstRunKit.Scene.() -> Unit) =
        FirstRunKit.Scene(460, 2400, 1f) { FirstRunKit.Themed { content() } }.use { it.frames(5); it.then() }

    /** The device, as far as these pages need it. A change waits for [answer], and [no] is what comes in its place. */
    private class Device(var band: String = "unknown") : SafetyApi {
        val sent = mutableListOf<String>()
        var answer = CompletableDeferred(Unit)
        var no: Exception? = null
        override suspend fun ownedNodes() = OwnedNodesDto(owner = "owner-id")
        override suspend fun selfKeyId() = "device-key"
        override suspend fun safetyStatus(keyId: String): SafetyStatusResponse = selfAgeStatus(keyId, band)
        override suspend fun watchlist(groupKeyId: String) = WatchlistListResponse(groupKeyId)
        override suspend fun setWatchlist(
            signerKeyId: String, groupKeyId: String, watchlistId: String, watchlistClass: WatchlistClass,
            enabled: Boolean, mode: WatchlistMode, routeToModerator: String?,
        ): WatchlistResponse {
            sent += "$watchlistId $enabled for $groupKeyId"
            answer.await()
            no?.let { throw it }
            return WatchlistResponse("att-1", enabled, watchlistId)
        }
        override suspend fun fileModeration(
            signerKeyId: String, communityKeyId: String, duty: ModerationDuty, allegationType: String,
            targetKeyIds: List<String>, note: String?,
        ) = ModerationResponse("att-2", duty).also { sent += "$allegationType in $communityKeyId" }
        override suspend fun flagSubject(
            signerKeyId: String, communityKeyId: String, subjectKeyId: String, contentClass: String, action: String,
        ): String = error("not asked")
        override suspend fun namedModerator(communityKeyId: String): NamedModeratorResponse {
            no?.let { throw it }
            return NamedModeratorResponse(communityKeyId, ExistenceVerdict("operate", moderatorPresent = true))
        }
        override suspend fun setAgeSelf(band: AgeBand): String {
            sent += "band $band"
            answer.await()
            no?.let { throw it }
            return "{}"
        }
    }

    private fun client() = CIRISApiClient(baseUrl = "http://127.0.0.1:9")
    private fun safety(device: SafetyApi) = SafetyViewModel(client(), device).also { made += it }

    // csd-case: CSD-066 watchlist_enable=done
    @Test
    fun enableNamesWhatIsMissingThenAsksAndIsOffWithAReasonWhileItIsOut() {
        val device = Device()
        val viewModel = safety(device)
        draw({ ChildSafetyScreen(viewModel) }) {
            for (tag in listOf("btn_watchlist_enable", "btn_watchlist_disable", "btn_watchlist_refresh")) {
                press(tag)
                until("$tag over an empty form says nothing") { has("txt_child_safety_error") }
                assertEquals(words("mobile.child_safety_group_required"), text("txt_child_safety_error"), tag)
                type("input_watchlist_group", "g")
                until("the line stayed beside a filled field") { !has("txt_child_safety_error") }
                type("input_watchlist_group", "")
            }
            type("input_watchlist_group", "group-1")
            press("btn_watchlist_disable")
            until("no word about the id") { text("txt_child_safety_error") == words("mobile.child_safety_watchlist_id_required") }
            frames(20)
            assertFalse(has("sheet_watchlist_enable") || has("sheet_watchlist_disable"), "a question over a form that names nothing")
            type("input_watchlist_id", "iwf-1")

            assertFalse(has("btn_watchlist_enable__reason"), "a reason beside a button that is on")
            device.answer = CompletableDeferred()
            press("btn_watchlist_enable")
            until("no question before it is turned on") { has("btn_watchlist_enable_confirm") }
            assertEquals(emptyList(), device.sent)
            press("btn_watchlist_enable_confirm")
            until("off without a word") { has("btn_watchlist_enable__reason") }
            assertEquals(words("mobile.change_being_sent"), text("btn_watchlist_enable__reason"))
            assertFalse(TestAutomation.triggerClick("btn_watchlist_enable") || TestAutomation.triggerClick("btn_watchlist_disable"))
            device.answer.complete(Unit)
            until("what became of it isn't said") { text("txt_child_safety_message") == words("mobile.child_safety_turned_on") }
            until("the reason stayed") { !has("btn_watchlist_enable__reason") }
            assertEquals(listOf("iwf-1 true for group-1"), device.sent)
        }
    }

    // csd-case: CSD-066 restate=done
    @Test
    fun underEighteenIsSaidToStandBeforeItIsStated() {
        val device = Device()
        val viewModel = safety(device)
        draw({ ChildSafetyScreen(viewModel) }) {
            until("the posture isn't read") { text("state_child_safety_status") == "empty" }
            press("btn_age_state_adult")
            until("no question") { has("btn_age_state_confirm") }
            assertFalse(has("age_state_note"), "with no minor band on record 18 or older has nothing to stand against")
            assertEquals(words("mobile.child_safety_restate_adult"), text("age_state_fact_2"))
            press("btn_age_state_cancel")
            until("the sheet stayed") { !has("btn_age_state_confirm") }

            press("btn_age_state_minor")
            until("no question") { has("btn_age_state_confirm") }
            assertEquals(words("mobile.child_safety_restate_minor_stands"), text("age_state_note"))
            assertEquals(emptyList(), device.sent)
            device.answer = CompletableDeferred()
            device.band = "under_13"
            press("btn_age_state_confirm")
            until("off without a word") { has("btn_age_state_adult__reason") }
            assertEquals(words("mobile.change_being_sent"), text("btn_age_state_adult__reason"))
            assertFalse(TestAutomation.triggerClick("btn_age_state_adult") || TestAutomation.triggerClick("btn_age_state_minor"))
            device.answer.complete(Unit)
            until("the posture isn't read again") { text("state_child_safety_status") == "populated" }

            // Over a minor band 18 or older changes nothing, and that is what the sheet and the line after it say.
            press("btn_age_state_adult")
            until("no question") { has("btn_age_state_confirm") }
            assertEquals(words("mobile.child_safety_restate_stays_minor"), text("age_state_fact_2"))
            press("btn_age_state_confirm")
            until("not sent") { device.sent == listOf("band MINOR", "band ADULT") }
        }
    }

    /** What a timeout says of itself. It is for the log, and no person reads it. */
    private fun silence() = RuntimeException("Request timeout has expired [url=http://127.0.0.1:9, request_timeout=10000 ms]")

    // csd-case: CSD-066 watchlist_enable=refused
    // csd-case: CSD-066 watchlist_enable=failed
    @Test
    fun aWatchlistChangeThatWasNotTakenIsSaidInASentenceAndNeverByItsStatus() {
        val device = Device()
        val viewModel = safety(device)
        draw({ ChildSafetyScreen(viewModel) }) {
            type("input_watchlist_group", "group-1")
            type("input_watchlist_id", "iwf-1")
            for ((no, tag, said) in listOf(
                Triple(NodeRefusal(null, "Not Found", 404), "watchlist_write_refused", words("mobile.child_safety_watchlist_not_on_this_node")),
                Triple(silence(), "watchlist_write_error", noAnswer("mobile.child_safety_write_unanswered")),
                Triple(NodeRefusal(null, "that list is not known here", 400), "watchlist_write_refused", "that list is not known here"),
                Triple(NodeRefusal(null, "store: locked", 500), "watchlist_write_error", noAnswer("mobile.child_safety_write_unanswered")),
                Triple(NodeRefusal(null, null, 400), "watchlist_write_refused", words("mobile.accord_declined_no_reason")),
            )) {
                device.no = no
                press("btn_watchlist_enable")
                until("no question") { has("btn_watchlist_enable_confirm") }
                press("btn_watchlist_enable_confirm")
                until("$no is told as ${text(tag)}") { text(tag) == said }
            }
            assertEquals(List(5) { "iwf-1 true for group-1" }, device.sent, "each asked for once")
        }
    }

    private fun noAnswer(body: String) = words("mobile.child_safety_no_answer_title") + "\n" + words(body)

    // csd-case: CSD-066 restate=refused
    // csd-case: CSD-066 restate=failed
    @Test
    fun anAgeThatWasNotTakenSaysWhyInWords() {
        val device = Device()
        val viewModel = safety(device)
        val notRecorded = words("mobile.child_safety_restate_failed")
        draw({ ChildSafetyScreen(viewModel) }) {
            until("the posture isn't read") { text("state_child_safety_status") == "empty" }
            for ((no, tag, said) in listOf(
                Triple(NodeRefusal(null, "invalid or expired session", 401), "txt_age_state_failed", notRecorded + "\n" + words("auth.session_expired")),
                Triple(silence(), "txt_age_state_unanswered", noAnswer("mobile.child_safety_restate_unanswered")),
                Triple(NodeRefusal(null, null, 400), "txt_age_state_failed", notRecorded),
                Triple(NodeRefusal(null, "store: locked", 503), "txt_age_state_unanswered", noAnswer("mobile.child_safety_restate_unanswered")),
                Triple(NodeRefusal(null, "Not Found", 404), "txt_age_state_failed", notRecorded),
            )) {
                device.no = no
                press("btn_age_state_minor")
                until("no question") { has("btn_age_state_confirm") }
                press("btn_age_state_confirm")
                until("$no is told as ${text(tag)}") { text(tag) == said }
            }
            assertEquals(List(5) { "band MINOR" }, device.sent, "each asked for once")
        }
    }

    // csd-case: CSD-065 verdict=failed
    @Test
    fun aCommunityThatCouldNotBeAskedAboutIsNoReportAndNoErrorText() {
        val device = Device().apply { no = silence() }
        val viewModel = safety(device)
        val ladder = AdminLadderViewModel(client(), edition = { NodeEdition.EDITION_2 }).also { made += it }
        draw({ ModerationScreen(viewModel, ladder, NodeEdition.EDITION_2) }) {
            type("input_moderation_community", "wa-comm-1")
            press("btn_load_named_moderator")
            until("nothing said") { has("txt_named_moderator_error") }
            assertEquals(words("mobile.moderation_named_unread"), text("txt_named_moderator_error"))
        }
    }

    // csd-case: CSD-065 file_report=done
    @Test
    fun theReportFormsLinesAreSentences() {
        val device = Device()
        val viewModel = safety(device)
        val ladder = AdminLadderViewModel(client(), edition = { NodeEdition.EDITION_2 }).also { made += it }
        draw({ ModerationScreen(viewModel, ladder, NodeEdition.EDITION_2) }) {
            press("btn_file_moderation")
            until("nothing said") { text("txt_moderation_error") == words("mobile.moderation_community_required") }
            type("input_moderation_community", "wa-comm-1")
            until("the line stayed") { !has("txt_moderation_error") }
            press("btn_file_moderation")
            until("nothing said") { text("txt_moderation_error") == words("mobile.moderation_allegation_required") }
            press("btn_flag_subject")
            until("nothing said") { text("txt_moderation_error") == words("mobile.moderation_subject_required") }
            type("input_allegation_type", "spam")
            press("btn_file_moderation")
            until("what became of it isn't said") { text("txt_moderation_message") == words("mobile.moderation_report_filed") }
            assertEquals(listOf("spam in wa-comm-1"), device.sent)
        }
    }

    /** A ladder whose commit gets no answer; the second look waits for [again]. */
    private class NoAnswer(val again: CompletableDeferred<AdminPreviewOutcome>) : AdminLadderApi {
        private var previews = 0
        override suspend fun preview(selection: AdminSelectionDto): AdminPreviewOutcome {
            previews += 1
            return if (previews == 1) AdminPreviewOutcome.Ok(AdminPreviewResponse(selectionHash = "h-1")) else again.await()
        }
        override suspend fun commit(op: LadderRung, request: AdminLadderCommitRequest): AdminOpOutcome = throw RuntimeException("reset")
    }

    private fun secondLook(answer: (CompletableDeferred<AdminPreviewOutcome>) -> Unit, state: String, said: String) {
        val again = CompletableDeferred<AdminPreviewOutcome>()
        val viewModel = safety(Device())
        val ladder = AdminLadderViewModel(client(), NoAnswer(again)) { NodeEdition.EDITION_1 }.also { made += it }
        draw({ ModerationScreen(viewModel, ladder, NodeEdition.EDITION_1) }) {
            assertEquals("idle", text("state_moderation_held_rows_line"))
            PageThread.run { // as presses do: each is over before the next begins
                ladder.setAttestingKeyId("key-a")
                ladder.runPreview()
                ladder.setDelegationId("deleg-1")
                ladder.setReason("because")
                ladder.commit()
            }
            until("asked again without a word") { text("state_moderation_held_rows_line__loading") == words("moderation.ladder.second_look_asking") }
            assertEquals("loading", text("state_moderation_held_rows_line"))
            answer(again)
            until("how it stands isn't said") { text("state_moderation_held_rows_line") == state }
            until("no sentence for it") { text("state_moderation_held_rows_line__$state") == words(said) }
            assertTrue(has("txt_moderation_commit_error"), "that the commit got no answer is still so")
        }
    }

    // csd-case: CSD-065 held_rows=ok
    @Test
    fun theSecondLookAfterARungWithNoAnswerSaysThatItWasRead() =
        secondLook({ it.complete(AdminPreviewOutcome.Ok(AdminPreviewResponse(selectionHash = "h-2"))) }, "populated", "moderation.ladder.second_look_read")

    // csd-case: CSD-065 held_rows=failed
    @Test
    fun theSecondLookThatFailedSaysSo() =
        secondLook({ it.completeExceptionally(RuntimeException("reset")) }, "error", "moderation.ladder.second_look_unread")
}
