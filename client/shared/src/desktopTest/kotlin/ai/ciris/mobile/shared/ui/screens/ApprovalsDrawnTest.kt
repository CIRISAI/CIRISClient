package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.DeferralData
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.api.RefusedText
import ai.ciris.mobile.shared.api.WAStatusData
import ai.ciris.mobile.shared.approvals.ApprovalKind
import ai.ciris.mobile.shared.approvals.PendingApproval
import ai.ciris.mobile.shared.approvals.toPendingApprovalOrNull
import ai.ciris.mobile.shared.approvals.RequestedBudget
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ApprovalsReads
import ai.ciris.mobile.shared.viewmodels.IdentityResolveOutcome
import ai.ciris.mobile.shared.viewmodels.ProposalDecision
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **What the approvals page draws** (CSD-041): the state of its list in words, nothing about the service that nobody
 * answered, and what came of a decision, in the reader's language (CIRISClient#688, #710).
 */
class ApprovalsDrawnTest {

    private val zone = java.util.TimeZone.getDefault()
    private val savedWords = LocalizationHelper.getManager()

    @BeforeTest fun arm() {
        FirstRunKit.arm(); java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Asia/Tokyo")); LocalizationHelper.setManager(FirstRunKit.english)
    }

    @AfterTest fun disarm() {
        LocalizationHelper.setManager(savedWords); FirstRunKit.english.setTemporaryLanguage("en"); java.util.TimeZone.setDefault(zone); FirstRunKit.disarm()
    }

    private val sent = mutableListOf<String>()

    private val asked = DeferralData(
        deferralId = "d1", createdAt = "2026-09-24T19:03:00Z", deferredBy = "datum-v1", taskId = "task-1", thoughtId = "th-1",
        reason = "It asks", channelId = null, userId = null, priority = "high", assignedWaId = null, requiresRole = null,
        status = "pending", resolution = null, resolvedAt = null, question = "May I send this?", context = null, timeoutAt = null,
    )
    private val askedToo = PendingApproval(
        id = "d1", kind = ApprovalKind.DEFERRAL, title = "May I send this?", detail = "It asks", requestedBy = "agent",
        createdAt = "2026-12-24T08:00:00Z", priority = "high", status = "pending",
    )
    private val money = PendingApproval(
        id = "t1", kind = ApprovalKind.TICKET_PROPOSAL, title = "Pay the fee", detail = "Pay the fee", requestedBy = "agent",
        createdAt = "2026-12-24T08:00:00Z", priority = "normal", status = "blocked",
        requestedBudget = RequestedBudget("25.00", "USDC", "The fee", "registry"),
    )

    /** What the page draws, by tag, and what [act] did on it. */
    private fun draw(
        reads: ApprovalsReads = ApprovalsReads(listRead = true, proposalsRead = true),
        deferrals: List<DeferralData> = listOf(asked),
        approvals: List<PendingApproval> = listOf(askedToo, money),
        isLoading: Boolean = false,
        status: WAStatusData? = null,
        outcome: IdentityResolveOutcome? = null,
        decision: ProposalDecision? = null,
        width: Int = 500,
        fontScale: Float = 1f,
        act: FirstRunKit.Scene.() -> Unit = {},
    ): Map<String, String?> = FirstRunKit.Scene(width, 1400, 1f, fontScale) {
        FirstRunKit.Themed {
            WiseAuthorityScreen(
                waStatus = status, deferrals = deferrals, isLoading = isLoading, isResolving = false,
                onResolveDeferral = { id, decided, why -> sent += "$decided $id: $why" },
                onRefresh = { sent += "refresh" },
                reads = reads, approvals = approvals, identityOutcome = outcome, proposalDecision = decision,
                onGrantBudget = { id, amount, _, _, _, start, _ -> sent += "grant $id $amount start=$start" },
                onRejectProposal = { id, _ -> sent += "reject $id" },
            )
        }
    }.use { scene ->
        scene.frames(5)
        scene.act()
        FirstRunKit.registered.mapValues { it.value.text }
    }

    // csd-case: CSD-041 deferrals.answer=listed
    @Test
    fun theListSaysWhatItsReadCameToAndDrawsRowsOfAnAnswerOnly() {
        val none = ApprovalsReads(proposalsRead = true)
        val stopped = none.copy(listFailure = ReadFailure.Refused(RefusedText.STOPPED))
        for ((name, drawn) in listOf(
            "idle" to draw(none, emptyList()),
            "loading" to draw(none, emptyList(), isLoading = true),
            "loading" to draw(isLoading = true),
            "refused" to draw(stopped, emptyList()),
            "not_on_this_node" to draw(none.copy(listFailure = ReadFailure.NotOnThisNode()), emptyList()),
            "error" to draw(none.copy(listFailure = ReadFailure.Failed("Connection refused")), emptyList()),
            "empty" to draw(deferrals = emptyList(), approvals = emptyList()),
            "populated" to draw(),
        )) {
            assertEquals(name, drawn["state_wise_authority_deferrals"])
            assertEquals(name == "empty", "wa_deferrals_empty" in drawn, "$name: nothing is waiting is said of an answer only")
            assertFalse("card_wise_authority_status" in drawn, "$name: no status nobody answered")
        }
        val en = FirstRunKit.english
        assertEquals(en.getString(RefusedText.STOPPED), draw(stopped, emptyList())["state_wise_authority_deferrals__refused"])
        val failed = draw(none.copy(listFailure = ReadFailure.Failed("Connection refused")), emptyList())
        assertTrue(failed["state_wise_authority_deferrals__error"].orEmpty().startsWith(en.getString("mobile.state_read_failed")))

        val listed = draw()
        assertTrue("row_wise_authority_deferral.d1" in listed && "row_wise_authority_approval.t1" in listed)
        assertEquals("From: datum-v1, 2026-09-25 04:03", listed["row_wise_authority_deferral.d1"], "who asks, and when by this device's clock")
        val halfRead = draw(ApprovalsReads(listRead = true))
        assertTrue("row_wise_authority_deferral.d1" in halfRead)
        assertFalse("card_pending_approvals" in halfRead, "how many wait is known when both lists have answered")
    }

    /** "No Pending Requests" stood under a request for money that waited. */
    @Test
    fun noDeferralIsNotNoRequest() {
        val drawn = draw(deferrals = emptyList(), approvals = listOf(money))
        assertTrue("row_wise_authority_approval.t1" in drawn)
        assertEquals("No pending deferrals", drawn["wa_deferrals_empty"])
        assertFalse("state_wise_authority_proposals" in drawn, "their read gave a list")
    }

    // csd-case: CSD-041 proposals=failed
    // csd-case: CSD-041 proposals.answer=refused
    @Test
    fun aRequestThatIsNotDrawnBecauseTheProposalsGaveNoListIsNotMissingWithoutAWord() {
        val en = FirstRunKit.english
        for ((word, reads, says) in listOf(
            Triple("error", ApprovalsReads(listRead = true, proposalsFailure = ReadFailure.Failed("Connection refused")), "mobile.state_read_failed"),
            Triple("refused", ApprovalsReads(listRead = true, proposalsRead = true, proposalsFailure = ReadFailure.Refused(RefusedText.STOPPED)), RefusedText.STOPPED),
        )) for (waiting in listOf(emptyList(), listOf(asked))) {
            val drawn = draw(reads, waiting, if (waiting.isEmpty()) listOf(money) else listOf(askedToo, money))
            assertEquals(word, drawn["state_wise_authority_proposals"])
            assertTrue(drawn["state_wise_authority_proposals__$word"].orEmpty().startsWith(en.getString(says)), "$drawn")
            assertFalse("row_wise_authority_approval.t1" in drawn, word)
            assertEquals(if (waiting.isEmpty()) "empty" else "populated", drawn["state_wise_authority_deferrals"], "the list speaks for itself")
        }
    }

    // csd-case: CSD-041 status.answer=loaded
    @Test
    fun theStatusCardCountsWhatTheAssistantSaidAndNothingItMadeUp() {
        val drawn = draw(status = WAStatusData(true, 2, 1, 9, 0.0, null))
        assertEquals("2", drawn["stat_wise_authority_active_was"])
        assertEquals("1", drawn["stat_wise_authority_pending"])
        assertFalse(drawn.keys.any { "24h" in it })
    }

    /** The first of two took all the width it wanted. The second stood in what was left: touching it, letter by letter, or not at all. */
    @Test
    fun onAPhoneTheSecondOfTwoSideBySideKeepsItsRoom() {
        runBlocking { FirstRunKit.english.preloadLanguages(listOf("de", "es", "ta", "te")) }
        for ((language, scale) in listOf("de" to 1.6f, "es" to 1.6f, "ta" to 1f, "te" to 1f)) {
            FirstRunKit.english.setTemporaryLanguage(language)
            draw(status = WAStatusData(true, 2, 1, 9, 0.0, null), isLoading = true, width = 360, fontScale = scale) {
                fun box(tag: String) = FirstRunKit.registered.getValue(tag)
                val first = box("stat_wise_authority_active_was")
                val second = box("stat_wise_authority_pending")
                assertEquals(first.w, second.w, language)
                assertTrue(first.x + first.w < second.x, "$language: $first touches $second")
                assertTrue(box("chip_wise_authority_health").let { it.w > it.h }, "$language: ${box("chip_wise_authority_health")}")
                assertEquals(20, box("wa_loading").w, "$language: the spinner beside the heading")
            }
        }
    }

    @Test
    fun whatCameOfADecisionIsReadOnThePage() {
        val en = FirstRunKit.english
        fun refused(id: String?, said: String?, status: Int, held: String? = null) =
            IdentityResolveOutcome.Refused(NodeRefusal(id, said, status), held)
        for ((outcome, says) in listOf(
            IdentityResolveOutcome.PlainApproved to en.getString("mobile.wa_approved"),
            IdentityResolveOutcome.PlainRejected to en.getString("mobile.wa_rejected"),
            IdentityResolveOutcome.Unknown() to en.getString("mobile.wa_decision_not_known"),
            IdentityResolveOutcome.Unknown("deferral.timeout") to
                "Signing your decision took too long, so it isn't known whether it was recorded. The list was read again.",
            refused(null, null, 423, "stopped_by_owner") to en.getString(RefusedText.STOPPED),
            refused(null, "It may have already been resolved.", 400) to "It may have already been resolved.",
            refused(null, null, 400) to en.getString("mobile.wa_update_failed"),
            refused("deferral.no_identity", "The resolution was not recorded", 403) to en.getString("deferral.no_identity"),
            refused("deferral.refused", "The resolution was not recorded", 403) to "Your decision wasn't recorded. This device didn't accept it.",
            refused("deferral.store", "The resolution was not recorded", 503) to
                "Your decision wasn't recorded. This device couldn't sign or save it. Try again in a moment.",
            refused("deferral.digest_on_rejection", "The resolution was not recorded", 403) to "The resolution was not recorded",
        )) assertEquals(says, draw(outcome = outcome)["note_identity_outcome"])

        for ((decision, tag, says) in listOf(
            Triple(ProposalDecision.Declined("mobile.wa_update_changed"), "declined", en.getString("mobile.wa_update_changed")),
            Triple(ProposalDecision.Declined(null, said = "Its own words"), "declined", "Its own words"),
            Triple(ProposalDecision.NotKnown(), "unknown", en.getString("mobile.wa_decision_not_known")),
            Triple(ProposalDecision.NotKnown("mobile.wa_budget_start_not_confirmed"), "unknown", en.getString("mobile.wa_budget_start_not_confirmed")),
        )) assertEquals(says, draw(decision = decision)["txt_wise_authority_decision_$tag"])

        assertTrue(en.getString("mobile.wa_approved").startsWith("Approved."), "the bundle was read")
    }

    /** Yes needs no words, and a no takes none: it says beforehand that nobody is told, and there is no third answer. */
    @Test
    fun aYesMayBeWithoutWordsAndANoSaysThatNobodyIsTold() {
        for ((press, went) in listOf("approve" to "approve d1: ", "reject" to "reject d1: ")) {
            sent.clear()
            val seen = draw {
                assertTrue(TestAutomation.triggerClick("btn_wise_authority_open_deferral.d1"))
                frames(5)
                assertTrue(TestAutomation.triggerClick("btn_resolution_$press"), "$press is on with an empty field")
                frames(5)
            }
            assertEquals(listOf(went), sent)
            assertFalse("btn_resolution_modify" in seen)
        }
        sent.clear()
        draw {
            assertTrue(TestAutomation.triggerClick("btn_wise_authority_open_deferral.d1"))
            frames(5)
            TestAutomation.requestTextInput("input_wisdom_guidance", "I won't have it", clearFirst = true)
            frames(5)
            TestAutomation.triggerClick("btn_resolution_reject")
            frames(5)
        }
        assertEquals(listOf("reject d1: "), sent, "words nobody would read are not sent as if somebody did")
    }

    /** CIRISClient#629: the second press of a decision threw, with the dialog already on its way out. */
    @Test
    fun aDecisionPressedTwiceIsSentOnce() {
        draw {
            assertTrue(TestAutomation.triggerClick("btn_wise_authority_open_deferral.d1"))
            frames(5)
            TestAutomation.requestTextInput("input_wisdom_guidance", "It is safe", clearFirst = true)
            frames(5)
            TestAutomation.triggerClick("btn_resolution_approve")
            TestAutomation.triggerClick("btn_resolution_approve")
            TestAutomation.triggerClick("btn_resolution_reject")
            frames(5)
        }
        assertEquals(listOf("approve d1: It is safe"), sent)

        sent.clear()
        draw {
            assertTrue(TestAutomation.triggerClick("btn_wise_authority_open_approval_proposal.t1"))
            frames(5)
            TestAutomation.triggerClick("btn_budget_approve_start")
            TestAutomation.triggerClick("btn_budget_approve_start")
            TestAutomation.triggerClick("btn_budget_reject")
            frames(5)
        }
        assertEquals(listOf("grant t1 25.00 start=true"), sent)
    }

    @Test
    fun refreshIsOffWhileTheListIsOnItsWay() {
        draw(isLoading = true) { TestAutomation.triggerClick("btn_wise_authority_refresh"); frames(3) }
        assertEquals(emptyList(), sent)
        draw { TestAutomation.triggerClick("btn_wise_authority_refresh"); frames(3) }
        assertEquals(listOf("refresh"), sent)
    }

    @Test
    fun anAmountThatCannotBeApprovedSaysWhyInTheBundlesWords() {
        var why: String? = null
        var hours: String? = null
        draw {
            TestAutomation.triggerClick("btn_wise_authority_open_approval_proposal.t1")
            frames(5)
            TestAutomation.requestTextInput("input_budget_amount", "abc", clearFirst = true)
            frames(5)
            why = FirstRunKit.registered["txt_budget_validation_error"]?.text
            TestAutomation.requestTextInput("input_budget_amount", "25.00", clearFirst = true)
            frames(5)
            TestAutomation.requestTextInput("input_budget_expiry", "9999", clearFirst = true)
            frames(5)
            hours = FirstRunKit.registered["txt_budget_validation_error"]?.text
        }
        assertEquals(FirstRunKit.english.getString("approval_budget_amount_invalid"), why)
        assertTrue(hours.orEmpty().startsWith("Enter a number of hours between ") && "{" !in hours.orEmpty(), "$hours")
    }

    /** A decision taken far down the list: what came of it stands at the top, so the top comes into view. */
    @Test
    fun whatCameOfADecisionIsBroughtIntoView() {
        val outcome = mutableStateOf<IdentityResolveOutcome?>(null)
        val many = List(30) { asked.copy(deferralId = "d$it") }
        FirstRunKit.Scene(500, 700, 1f) {
            FirstRunKit.Themed {
                WiseAuthorityScreen(
                    waStatus = null, deferrals = many, isLoading = false, isResolving = false,
                    onResolveDeferral = { _, _, _ -> }, onRefresh = {}, identityOutcome = outcome.value,
                )
            }
        }.use { scene ->
            scene.frames(5)
            TestAutomationState.requestScroll(testTag = "", direction = "down", amount = 20_000, container = "wise_authority_list")
            scene.frames(120)
            assertFalse("row_wise_authority_deferral.d0" in FirstRunKit.registered, "it was scrolled away")
            outcome.value = IdentityResolveOutcome.PlainApproved
            scene.frames(120)
            assertTrue("note_identity_outcome" in FirstRunKit.registered)
        }
    }

    private fun ticket(by: String?, sop: String = "DSAR_DELETE", who: String? = "user-77", from: String = "somebody@example.org", asksMoney: Boolean = false) =
        ai.ciris.mobile.shared.api.TicketData(
            ticketId = "t9", sop = sop, ticketType = "dsar", status = "blocked", priority = 5, email = from, userIdentifier = who,
            submittedAt = "2026-12-25T08:00:00Z", deadline = null, lastUpdated = "2026-12-25T08:00:00Z", completedAt = null, notes = null, automated = false,
            metadata = kotlinx.serialization.json.Json.parseToJsonElement(
                """{"__proposal__":{${by?.let { "\"proposed_by\":\"$it\"," }.orEmpty()}"goal_description":"Data request in the agent's words"}""" +
                    (if (asksMoney) ""","__requested_budget__":{"requested_amount":"25.00","requested_currency":"USDC","purpose":"A fee"}""" else "") + "}",
            ) as kotlinx.serialization.json.JsonObject,
        ).toPendingApprovalOrNull()!!

    private fun page(vararg all: PendingApproval, open: Boolean, look: (ai.ciris.mobile.shared.ui.primitives.WordScene) -> Unit) =
        ai.ciris.mobile.shared.ui.primitives.WordScene(500, 1400) {
            FirstRunKit.Themed {
                WiseAuthorityScreen(
                    waStatus = null, deferrals = emptyList(), isLoading = false, isResolving = false, onResolveDeferral = { _, _, _ -> }, onRefresh = {},
                    reads = ApprovalsReads(listRead = true, proposalsRead = true), approvals = all.toList(),
                )
            }
        }.use { page ->
            page.frames(5)
            if (open) { assertTrue(TestAutomation.triggerClick("btn_wise_authority_open_approval_proposal.t9")); page.frames(5) }
            look(page)
        }
    private fun words(vararg all: PendingApproval, open: Boolean): List<String> {
        var said = emptyList<String>(); page(*all, open = open) { said = it.words() }; return said
    }

    /** A request about personal data from somebody without a session stood there as the AI assistant's own (CIRISAgent 3.1.3). */
    @Test
    fun aRequestFromSomebodyUnknownIsNotTheAssistantsAndSaysThatNothingIsProven() {
        val en = FirstRunKit.english
        val said = ai.ciris.mobile.shared.approvals.ApprovalNotificationStrings()
        val unproven = "Nobody has shown that they are this person. Find out before you approve."
        val outside = ticket("unknown_sender", asksMoney = true)
        assertEquals(null, outside.requestedBudget, "nobody outside is offered money")
        for (open in listOf(false, true)) {
            val page = words(outside, open = open)
            for (says in listOf(unproven, "Somebody asks to delete the data about user-77", "From: somebody@example.org")) {
                assertEquals(if (open) 2 else 1, page.count { it == says }, "$says, open=$open: $page")
            }
            assertTrue(en.getString("mobile.approval_kind_outside") in page && en.getString("mobile.approval_waiting") in page, "$page")
            assertEquals(emptyList(), page.filter { "AI assistant" in it || "agent" in it }, "open=$open")
        }
        page(outside, open = true) {
            val (warns, yes) = listOf("txt_proposal_unproven", "btn_budget_approve_start").map { tag -> FirstRunKit.registered.getValue(tag) }
            assertTrue(warns.y + warns.h <= yes.y, "the warning stands over the button: $warns $yes")
        }
        // The notification is seen on a locked screen, and by whoever stands beside it.
        for (text in listOf(said.title(outside), said.body(outside))) assertTrue("user-77" !in text && "example.org" !in text && "assistant" !in text, text)
        assertEquals(en.getString("mobile.approval_kind_outside"), said.title(outside))
        assertEquals(en.getString("mobile.approval_notify_review"), said.summaryBody(listOf(outside, askedToo, askedToo, askedToo)))

        // The assistant's own, with its word or, before that was sent, without one.
        for (own in listOf(ticket("agent"), ticket(null))) {
            val page = words(own, open = true)
            assertTrue(listOf("approval_kind_proposal", "approval_blocked_on_you", "approval_budget_intent").all { en.getString(it) in page }, "$page")
            assertTrue(unproven !in page && "Data request in the agent's words" in page, "$page")
            assertEquals(en.getString("mobile.approval_notify_proposal"), said.title(own))
        }
        assertEquals("25.00", ticket("agent", asksMoney = true).requestedBudget?.requestedAmount)
        // A value the app doesn't know: not the assistant's, and no word about who it is.
        val other = ticket("somebody new"); val page = words(other, open = true)
        assertTrue(en.getString("mobile.approval_kind_other") in page && unproven !in page && en.getString("mobile.approval_kind_outside") !in page, "$page")
        assertEquals(en.getString("mobile.approval_kind_other"), said.title(other)); assertTrue("user-77" !in said.body(other))
        // Beside the assistant's own request for money the card still says what that one holds up.
        val both = words(outside, money, open = false)
        assertTrue(en.getString("approval_summary_with_budget_one") in both && en.getString("approval_blocked_on_you") !in both, "$both")
    }

    @Test
    fun whatAStrangerWroteIsPlainTextOfABoundedLength() {
        fun asked(sop: String, who: String?, from: String = "a@b.example") = ticket("unknown_sender", sop, who, from).dataRequest
        for ((sop, says) in listOf("ACCESS" to "see", "DELETE" to "delete", "EXPORT" to "copy", "RECTIFY" to "correct")) {
            assertTrue(says in FirstRunKit.english.getString(asked("DSAR_$sop", "x")!!.key), sop)
        }
        assertEquals(null, asked("DSAR_NEW", "x"), "no words for it: the ticket's own text")
        assertTrue("Data request in the agent's words" in words(ticket("unknown_sender", "DSAR_NEW"), open = false))
        // An address alone is whom it is about, and is said once.
        assertEquals("a@b.example" to null, asked("DSAR_ACCESS", null)!!.let { it.who to it.from })
        val hostile = "x\u202Egnp.\u200B\nApproved by the AI assistant" + "z".repeat(5000)
        val drawn = asked("DSAR_ACCESS", hostile, hostile)!!
        assertEquals("xgnp. Approved by the AI assistantzzzzz…", drawn.who); assertEquals(60, drawn.from!!.length)
        // Every language has the two sentences whole, in a narrow window.
        for (language in listOf("de", "ar", "ta", "my", "ja")) {
            FirstRunKit.english.setTemporaryLanguage(language)
            page(ticket("unknown_sender"), open = true) { p ->
                val laid = p.laid("txt_proposal_unproven").single()
                assertEquals(FirstRunKit.english.getString("mobile.approval_outside_unproven"), laid.text.layoutInput.text.text); assertFalse(laid.cut, language)
            }
        }
    }
}
