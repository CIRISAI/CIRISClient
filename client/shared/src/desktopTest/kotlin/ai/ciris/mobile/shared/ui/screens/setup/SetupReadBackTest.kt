package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.api.CapacityAnswer
import ai.ciris.mobile.shared.api.CaptureWrite
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.approvals.ClaimAnchorResult
import ai.ciris.mobile.shared.models.NodeOwnership
import ai.ciris.mobile.shared.models.NodeOwnershipProbe
import ai.ciris.mobile.shared.models.federation.ClaimRemoteResponse
import ai.ciris.mobile.shared.models.federation.MintedIdentity
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.BACK
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.OPEN
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.english
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.noAnswer
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.refusal
import ai.ciris.mobile.shared.viewmodels.ApplyItem
import ai.ciris.mobile.shared.viewmodels.ApplyItem.AGE
import ai.ciris.mobile.shared.viewmodels.ApplyItem.AGENT_SETUP
import ai.ciris.mobile.shared.viewmodels.ApplyItem.ANCHOR
import ai.ciris.mobile.shared.viewmodels.ApplyItem.CLAIM
import ai.ciris.mobile.shared.viewmodels.ApplyItem.IDENTITY
import ai.ciris.mobile.shared.viewmodels.ApplyItem.JOIN
import ai.ciris.mobile.shared.viewmodels.ApplyItem.OWNER_SESSION
import ai.ciris.mobile.shared.viewmodels.ApplyItem.PRIVACY
import ai.ciris.mobile.shared.viewmodels.ApplyItem.SCORING
import ai.ciris.mobile.shared.viewmodels.ApplyItem.TRACES
import ai.ciris.mobile.shared.viewmodels.ApplyItem.VISIBILITY
import ai.ciris.mobile.shared.viewmodels.ItemOutcome
import ai.ciris.mobile.shared.viewmodels.joinedWithoutSessionNotice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the end of setup (CSD-147 §2.2) makes of an answer that stays out, one that says "not yet" and one that says no:
 * the device is asked what became of the act before the line says anything, a claim it holds is waited for, and a no is
 * said as a no. And what the page says about the two signatures it makes: the CIRIS ID before the press, the template
 * of the base link while it is approved.
 */
class SetupReadBackTest {

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private fun on(vararg modes: SetupMode, run: SetupCase.() -> Unit) = modes.forEach { SetupCase(it).use(run) }
    private fun onBoth(run: SetupCase.() -> Unit) = on(SetupMode.NODE, SetupMode.AGENT, run = run)

    private val SetupCase.agentCalls get() = if (mode.hasAgent) listOf("complete", "anchor") else emptyList()
    private val claimed = ClaimRemoteResponse(waId = "wa-1", identityKeyId = "k-1", role = "SYSTEM_ADMIN", accessToken = "tok-owner")

    private fun SetupCase.ended() = until("the run ends") { drawn(OPEN) || drawn(SetupTags.FINISH_UNCLAIMED) }

    // ── A write that got no answer: the device is asked what it has ──────────────────────────────

    /**
     * [item]'s write gets no answer. [read] is asked once and decides: it is there, it isn't, or that can't be told.
     * [holds] makes the device say so. Nothing after it waits, and the write is only sent again on [again]'s press.
     */
    private fun readBack(
        item: ApplyItem, write: String, read: String, again: Boolean, vararg modes: SetupMode,
        silent: SetupCase.() -> Unit, holds: SetupCase.(() -> Boolean?) -> Unit,
    ) {
        for ((case, said, sentence) in listOf<Triple<String, () -> Boolean?, String?>>(
            Triple("the device has it", { true }, null),
            Triple("the device doesn't have it", { false }, "mobile.setup_apply_did_not_happen"),
            Triple("the device doesn't say", { null }, "mobile.setup_apply_no_answer"),
            Triple("the read got no answer", { noAnswer() }, "mobile.setup_apply_no_answer"),
        )) on(*modes) {
            silent()
            holds(said)
            newId(traces = item == TRACES)
            apply()
            ended()
            if (sentence == null) says(case, item, "done") else says(case, item, "failed", sentence, again = again)
            assertEquals(1 to 1, count(write) to count(read), "$mode, $case: written once and read once: $calls")
            lines().filter { it != item.key }.forEach { assertEquals("done", text("${SetupTags.APPLY}.$it"), "$mode, $case: $it runs all the same") }
            if (sentence == null) {
                assertEquals(1, opened.size, "$mode, $case: everything landed, so the app opens")
            } else {
                assertEquals(0, opened.size, "$mode, $case: the app doesn't open by itself over a step that didn't land")
                if (again) {
                    press(tryAgain(item))
                    ended()
                    assertEquals(2 to 2, count(write) to count(read), "$mode, $case: Try again writes once more, and asks again")
                }
            }
        }
    }

    // csd-case: CSD-147 age_seen=ok @CSD-083(mode=node)
    // csd-case: CSD-147 age_seen=failed @CSD-083(mode=node)
    // csd-case: CSD-147 age_seen=ok @CSD-083(mode=agent)
    // csd-case: CSD-147 age_seen=failed @CSD-083(mode=agent)
    @Test
    fun an_age_that_got_no_answer_is_read_back_before_its_line_says_anything() =
        readBack(AGE, "age:adult", "read-age", again = true, SetupMode.NODE, SetupMode.AGENT, silent = { node.age = { noAnswer() } }) { said ->
            // `unknown` is nothing on record; another band is on record, and says nothing about this answer.
            node.ageBand = { when (said()) { true -> "adult"; false -> "unknown"; null -> "16_17" } }
        }

    // csd-case: CSD-147 announce_seen=ok @CSD-083(mode=node)
    // csd-case: CSD-147 announce_seen=failed @CSD-083(mode=node)
    // csd-case: CSD-147 announce_seen=ok @CSD-083(mode=agent)
    // csd-case: CSD-147 announce_seen=failed @CSD-083(mode=agent)
    @Test
    fun being_visible_that_got_no_answer_is_read_back_before_its_line_says_anything() =
        readBack(VISIBILITY, "announce", "read-announce", again = true, SetupMode.NODE, SetupMode.AGENT, silent = { node.announceAnswer = { noAnswer() } }) { said ->
            node.announceStands = said
        }

    // csd-case: CSD-147 capture_seen=ok @CSD-083(mode=agent)
    // csd-case: CSD-147 capture_seen=failed @CSD-083(mode=agent)
    @Test
    fun traces_that_got_no_answer_are_read_back_once_and_never_sent_again() =
        readBack(TRACES, "capture", "read-capture", again = false, SetupMode.AGENT, silent = { node.capture = { CaptureWrite.NoAnswer } }) { said ->
            node.captureSwitch = said
        }

    /** A no is a no: nothing is read back behind it, and it isn't asked again. */
    @Test
    fun a_write_that_was_refused_is_not_read_back() = onBoth {
        node.age = { throw refusal(409, "self.age_put_refused") }
        node.announceAnswer = { throw refusal(409, "federation.a_reason_newer_than_this_app") }
        newId(traces = false)
        apply()
        ended()
        says("refused", AGE, "failed", "self.age_put_refused", again = true)
        says("refused", VISIBILITY, "failed", "mobile.setup_apply_refused", again = true)
        assertEquals(0 to 0, count("read-age") to count("read-announce"), "$mode: nothing to read back")
        assertEquals(1 to 1, count("age:adult") to count("announce"), "$mode: a no is final at once")
    }

    /** An error with no reason doesn't say whether it landed, so the device is asked, as after silence. */
    @Test
    fun an_error_without_a_reason_is_read_back_too() = onBoth {
        node.age = { throw NodeRefusal(null, null, 500) }
        node.ageBand = { "adult" }
        node.announceAnswer = { throw NodeRefusal(null, null, 500) }
        node.announceStands = { false }
        newId(traces = false)
        apply()
        ended()
        says("an error", AGE, "done")
        says("an error", VISIBILITY, "failed", "mobile.setup_apply_did_not_happen", again = true)
        assertEquals(1 to 1, count("read-age") to count("read-announce"), "$mode: each is asked for once")
        assertEquals(1 to 15, count("age:adult") to count("announce"), "$mode: a device that can't keep it yet is asked for half a minute first")
    }

    /** A route this device should have and doesn't is a no like any other: "not on this device yet" is said of nothing. */
    @Test
    fun a_missing_route_is_drawn_as_refused() = onBoth {
        node.age = { throw NodeRefusal(null, null, 404) }
        node.announceAnswer = { throw NodeRefusal(null, null, 404) }
        node.grant = { CapacityAnswer.NotServed }
        node.capture = { CaptureWrite.NotServed }
        newId()
        apply()
        ended()
        (listOf(AGE, VISIBILITY) + (if (mode.hasAgent) listOf(SCORING, TRACES) else emptyList())).forEach {
            says("a route the device doesn't have", it, "failed", "mobile.setup_apply_refused", again = true)
        }
    }

    // ── The owner's session ──────────────────────────────────────────────────────────────────────

    private fun SetupCase.claimWithoutSession() { node.claimAnswer = { claimed.copy(accessToken = null) } }

    // csd-case: CSD-147 session_seen=ok @CSD-083(mode=node)
    // csd-case: CSD-147 session_seen=ok @CSD-083(mode=agent)
    @Test
    fun an_owner_sign_in_that_got_no_answer_is_asked_once_more_before_any_answer_is_held_back() {
        onBoth {
            claimWithoutSession()
            node.login = { if (count("login") == 1) noAnswer() else "tok-password" }
            newId(traces = false)
            apply()
            until("the app opens") { opened.isNotEmpty() }
            says("the second one is answered", OWNER_SESSION, "done")
            assertEquals(listOf("mint", "claim", "login", "login", "age:adult", "announce", "options") + agentCalls, sent, "$mode: then the answers go out with it")
            assertEquals(listOf<String?>("tok-password"), opened.map { it?.accessToken })
        }
        // The provider's sign-in, the same way.
        onBoth {
            claimWithoutSession()
            node.exchange = { if (count("exchange") == 1) noAnswer() else "tok-provider" }
            newId(provider = true, traces = false)
            apply()
            until("the app opens") { opened.isNotEmpty() }
            says("the provider's second one is answered", OWNER_SESSION, "done")
            assertEquals(2, count("exchange"), "$mode: asked twice")
        }
    }

    @Test
    fun a_second_sign_in_that_is_refused_is_the_devices_no() = onBoth {
        claimWithoutSession()
        node.login = { if (count("login") == 1) noAnswer() else throw refusal(401, "auth.login.invalid_credentials") }
        newId(traces = false)
        apply()
        ended()
        says("no answer, then a no", OWNER_SESSION, "failed", "mobile.login_error_invalid_credentials", again = true)
        listOf(AGE, VISIBILITY, PRIVACY).forEach { says("no session", it, "failed", "mobile.setup_step_reason_no_session") }
        assertEquals(2, count("login"), "$mode: a no is final")
    }

    // csd-case: CSD-147 session_seen=failed @CSD-083(mode=node)
    // csd-case: CSD-147 session_seen=failed @CSD-083(mode=agent)
    @Test
    fun two_sign_ins_without_an_answer_hold_the_answers_back_and_no_third_is_sent() = onBoth {
        claimWithoutSession()
        node.login = { noAnswer() }
        newId(traces = false)
        apply()
        ended()
        says("no answer, twice", OWNER_SESSION, "failed", "mobile.setup_apply_no_answer", again = true)
        listOf(AGE, VISIBILITY, PRIVACY).forEach { says("no session", it, "failed", "mobile.setup_step_reason_no_session") }
        assertEquals(2, count("login"), "$mode: asked twice, and then the person decides")
    }

    // csd-case: CSD-147 session=refused @CSD-083(mode=node)
    // csd-case: CSD-147 session_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 session=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 session_result=refused @CSD-083(mode=agent)
    @Test
    fun a_wrong_password_is_the_devices_no_and_is_asked_once() = onBoth {
        claimWithoutSession()
        node.login = { throw refusal(401, "auth.login.invalid_credentials") }
        newId(traces = false)
        apply()
        ended()
        says("a wrong password", OWNER_SESSION, "failed", "mobile.login_error_invalid_credentials", again = true)
        assertEquals(1, count("login"), "$mode: a no is final at once")
    }

    // ── A claim the device holds ─────────────────────────────────────────────────────────────────

    /** `claim-remote` hands the device's own wait back as a refusal, with the token beside it (server 0.7.8, claim_remote.rs). */
    private fun held(token: String) = NodeRefusal(
        "claim.target_refused", "claim-remote failed", 409,
        """{"error":"claim-remote failed","reason_id":"claim.target_refused","target_status":409,"target_reason_id":"$token"}""",
    )

    @Test
    fun a_claim_the_device_holds_is_waited_for_and_finished_by_the_same_claim() {
        for (token in listOf("auth.claim.waits_on_key_covering_record", "auth.claim.waits_on_rows", "auth.claim.held")) onBoth {
            var probes = 0
            node.probe = { NodeOwnershipProbe.Known(if (++probes < 3) NodeOwnership.FRESH else NodeOwnership.CLAIMED) }
            node.claimAnswer = { if (count("claim") == 1) throw held(token) else claimed }
            newId(traces = false)
            apply()
            until("the app opens") { opened.isNotEmpty() }
            says("held, then read as the owner's", CLAIM, "done")
            assertEquals(3, count("owner-probe"), "$mode, $token: who owns the device is asked until it says")
            assertEquals(listOf("mint", "claim", "claim", "age:adult", "announce", "options") + agentCalls, sent, "$mode, $token: the claim that finishes it, and then the answers")
            assertFalse(drawn(SetupTags.OWNER_SIGN_IN), "$mode, $token: the owner is the person, so nobody is told to sign in as somebody else")
        }
    }

    @Test
    fun a_claim_still_held_says_so_and_is_not_sent_again_by_itself() = onBoth {
        node.claimAnswer = { throw held("auth.claim.waits_on_key_proof") }
        newId(traces = false)
        apply()
        ended()
        says("still held", CLAIM, "failed", "mobile.setup_claim_waits", again = true)
        says("still held", OWNER_SESSION, "waiting")
        assertEquals(listOf("mint", "claim"), sent, "$mode: each claim signs one more binding, so there is one")
        assertTrue(count("owner-probe") > 1, "$mode: the device was asked more than once")

        node.probe = { NodeOwnershipProbe.Known(NodeOwnership.CLAIMED) }
        node.claimAnswer = { claimed }
        press(tryAgain(CLAIM))
        until("the app opens") { opened.isNotEmpty() }
        says("still held, after Try again", CLAIM, "done")
        assertEquals(listOf("mint", "claim", "claim"), sent.take(3), "$mode: the CIRIS ID is not made twice")
    }

    /** Somebody else's claim landed while ours was held: the answer to ours says it, and it leads to the owner's sign-in. */
    @Test
    fun a_held_claim_that_somebody_else_won_leads_to_the_owners_sign_in() = onBoth {
        node.probe = { NodeOwnershipProbe.Known(NodeOwnership.CLAIMED) }
        node.claimAnswer = { if (count("claim") == 1) throw held("auth.claim.held") else throw refusal(409, "auth.claim.already_claimed") }
        newId(traces = false)
        apply()
        until("the owner's sign-in") { drawn(SetupTags.OWNER_SIGN_IN) }
        says("somebody else owns it", CLAIM, "failed", "mobile.setup_claim_already_claimed")
        assertEquals(listOf("mint", "claim", "claim"), sent, "$mode: nothing of the person's goes to somebody else's device")
    }

    /** Who owns the device is known by then; whether that claim's last step was done isn't, and the device says it. */
    @Test
    fun a_finishing_claim_without_an_answer_asks_whether_the_first_run_is_over() {
        for (answer in listOf<() -> Nothing>({ throw IllegalStateException("no answer") }, { throw NodeRefusal(null, null, 502) })) {
            for ((open, line) in listOf(true to "mobile.setup_claim_waits", null to "mobile.setup_claim_not_known_still")) onBoth {
                node.probe = { NodeOwnershipProbe.Known(NodeOwnership.CLAIMED) }
                node.firstRunOpen = { open }
                node.claimAnswer = { if (count("claim") == 1) throw held("auth.claim.held") else answer() }
                newId(traces = false)
                apply()
                ended()
                says("first run open: $open", CLAIM, "failed", line, again = true)
                assertFalse(drawn(SetupTags.OWNER_SIGN_IN), "$mode: there may be no owner to sign in as")
                assertEquals(listOf("mint", "claim", "claim"), sent, "$mode: not sent again by itself")
                node.claimAnswer = { claimed }
                press(tryAgain(CLAIM))
                until("the app opens") { opened.isNotEmpty() }
            }
            onBoth {
                node.probe = { NodeOwnershipProbe.Known(NodeOwnership.CLAIMED) }
                node.firstRunOpen = { false }
                node.claimAnswer = { if (count("claim") == 1) throw held("auth.claim.held") else answer() }
                newId(traces = false)
                apply()
                until("the owner's sign-in") { drawn(SetupTags.OWNER_SIGN_IN) }
            }
        }
    }

    /** The owner's statement can wait for a key as the claim does: that is no no. */
    @Test
    fun being_visible_that_waits_for_a_key_says_that_it_waits() = onBoth {
        node.announceAnswer = { throw refusal(409, "auth.claim.waits_on_key_proof") }
        newId(traces = false)
        apply()
        ended()
        says("held", VISIBILITY, "failed", "mobile.setup_claim_waits", again = true)
        assertEquals(1, count("announce"), "$mode: each one signs a statement more")
        assertEquals(0, count("read-announce"), "$mode")
        node.announceAnswer = {}
        press(tryAgain(VISIBILITY))
        until("it is done") { count("announce") == 2 }
        says("held, after Try again", VISIBILITY, "done")
    }

    // ── What the page says about what it signs ───────────────────────────────────────────────────

    @Test
    fun what_a_ciris_id_is_who_gets_it_and_that_it_stays_is_said_before_the_press() {
        onBoth {
            newId(traces = false)
            assertEquals(english("mobile.setup_review_mint_impact"), text(SetupTags.MINT_IMPACT), "$mode: under the CIRIS ID's line")
            assertEquals(emptyList(), sent, "$mode: before anything is sent")
            apply()
            ended()
            assertFalse(drawn(SetupTags.MINT_IMPACT), "$mode: once it is made there is nothing left to weigh")
        }
        onBoth {
            joining()
            assertFalse(drawn(SetupTags.MINT_IMPACT), "$mode: a device that joins makes none")
        }
    }

    @Test
    fun any_refused_ciris_id_leads_back_to_its_name_and_one_without_an_answer_does_not() {
        onBoth {
            node.mint = { label, _, _ -> if (label == "Ada Lovelace") throw refusal(503, "self_identity.owner_unreadable") else MintedIdentity(keyId = "k-2", fedcode = "CIRIS-V2-Y") }
            newId(traces = false)
            apply()
            ended()
            says("refused", IDENTITY, "failed", "self_identity.owner_unreadable", again = true)
            assertTrue(pressable(BACK), "$mode: Back is offered")
            press(BACK)
            assertEquals("Ada Lovelace", text(SetupTags.NAME), "$mode: it leads to the name")
            assertEquals("ada", text(SetupTags.USERNAME), "$mode: and the other answers are kept")
        }
        onBoth {
            node.mint = { _, _, _ -> noAnswer() }
            newId(traces = false)
            apply()
            ended()
            assertFalse(pressable(BACK), "$mode: whether it was made isn't known, so another name is no way out")
        }
    }

    @Test
    fun the_base_link_names_its_template_from_the_moment_it_is_approved_with_the_digest_a_tap_away() {
        val template = "default 3.0 (abcd…wxyz)"
        val approving = english("mobile.setup_step_anchor_approving", mapOf("template" to template))
        val named = "Template: $template"
        fun ends(result: ClaimAnchorResult, line: String, check: SetupCase.() -> Unit) = on(SetupMode.AGENT) {
            var during: List<String?> = emptyList()
            node.anchor = { draw ->
                assertFalse(drawn(SetupTags.ANCHOR_TEMPLATE), "nothing to name while it is looked for")
                draw(template, "digest-in-full")
                frames(6)
                during = listOf(text("${SetupTags.APPLY}__flag.${ANCHOR.key}"), text(SetupTags.ANCHOR_TEMPLATE))
                result
            }
            newId(traces = false)
            assertFalse(drawn(SetupTags.ANCHOR_TEMPLATE), "nor before the press")
            apply()
            ended()
            assertEquals(listOf<String?>("pending", approving), during, "$result: while it is approved")
            assertEquals(line, text(SetupTags.ANCHOR_TEMPLATE), "$result: and after")
            check()
            assertFalse(drawn(SetupTags.ANCHOR_DIGEST), "$result: the digest is one tap away")
            press(SetupTags.ANCHOR_DIGEST_SHOW)
            assertEquals("digest-in-full", text(SetupTags.ANCHOR_DIGEST), "$result: whole, as it was sent")
            assertTrue(pressable(SetupTags.ANCHOR_DIGEST_COPY), "$result: and it can be copied")
            press(SetupTags.ANCHOR_DIGEST_SHOW)
            assertFalse(drawn(SetupTags.ANCHOR_DIGEST), "$result: the same tap closes it")
        }
        ends(ClaimAnchorResult.Anchored("default", "3.0", "digest-in-full"), english("mobile.setup_step_anchor_done", mapOf("template" to template))) {
            says("anchored", ANCHOR, "done")
        }
        // The assistant's reasons have words of their own, the claim page's (CSD-085).
        ends(ClaimAnchorResult.Refused("profile_contested"), named) { says("refused", ANCHOR, "failed", "mobile.anchor_reason_profile_contested") }
        ends(ClaimAnchorResult.NotKnown, named) { says("no answer", ANCHOR, "failed", "mobile.setup_apply_no_answer") }
        // Nothing to approve: no line, so no template either.
        on(SetupMode.AGENT) {
            node.anchor = { ClaimAnchorResult.None }
            newId(traces = false)
            apply()
            ended()
            assertFalse(ANCHOR.key in lines() || drawn(SetupTags.ANCHOR_TEMPLATE))
        }
    }

    // ── Joining a CIRIS ID recorded as under 18 (CC 3.2, CIRISClient#684) ────────────────────────

    /**
     * The seat brings the person's keys at once and the row with their age over the mesh a moment later (0.7 to 2.5 s
     * between two devices on 0.7.8), so a device that has none on record, or doesn't answer, is asked again.
     */
    @Test
    fun a_device_that_joined_a_ciris_id_under_18_keeps_no_session_and_sends_nothing_for_it() {
        for ((band, notYet) in listOf<Pair<String, (() -> String?)?>>(
            "minor" to null, "under_13" to null, "13_15" to null, "16_17" to null,
            "16_17" to { "unknown" }, "16_17" to { noAnswer() },
        )) onBoth {
            DebugLogBuffer.clear()
            joining()
            join.onRead = { ScriptedJoin.SEATED }
            val meanwhile = mutableListOf<ItemOutcome>()
            node.ageBand = {
                meanwhile += vm.state.value.apply.outcome(OWNER_SESSION)
                if (notYet != null && count("read-age") < 4) notYet() else band
            }
            apply()
            ended()
            assertEquals(List<ItemOutcome>(if (notYet == null) 1 else 4) { ItemOutcome.Working() }, meanwhile, "$mode, $band: asked until it is known, with the line at work")
            says("under 18", JOIN, "done")
            says("under 18", OWNER_SESSION, "failed", "mobile.add_device_adult_required")
            (listOf(VISIBILITY, PRIVACY) + (if (mode.hasAgent) listOf(AGENT_SETUP) else emptyList())).forEach {
                says("under 18", it, "failed", "mobile.setup_step_reason_no_session")
            }
            assertEquals(listOf("join", "join-session"), sent, "$mode, $band: nothing is set up here for a person under 18")
            assertEquals(1, node.dropped, "$mode, $band: the session is let go")
            assertFalse(band in words().joinToString(" "), "$mode: their own answer is not repeated to whoever sits here")
            press(OPEN)
            assertNull(opened.single(), "$mode, $band: the app opens signed out")
            assertEquals("mobile.add_device_adult_required", joinedWithoutSessionNotice(vm.state.value.apply, null), "$mode: and the sign-in page says why")
            val log = DebugLogBuffer.entries.value.map { it.message }
            assertTrue(log.any { "add_device_session not kept" in it }, "$mode: the log says what became of the session")
            assertEquals(emptyList(), log.filter { "adult" in it || band in it }, "$mode, $band: and not how old the person is")
        }
    }

    @Test
    fun a_device_that_joined_anybody_else_goes_on() {
        for ((case, band, reads) in listOf<Triple<String, () -> String?, Int>>(
            Triple("an adult", { "adult" }, 1),
            // Asked again, once a millisecond here, until the 6 ms it may take are over: then nothing is known, and that is no reason to turn them away.
            Triple("no age on record", { "unknown" }, 7),
            Triple("no answer", { noAnswer() }, 7),
        )) onBoth {
            joining()
            join.onRead = { ScriptedJoin.SEATED }
            node.ageBand = band
            apply()
            until("the app opens") { opened.isNotEmpty() }
            assertEquals(listOf("join", "join-session", "announce", "options") + agentCalls, sent, "$mode, $case: nothing speaks against them")
            assertEquals(0 to listOf<String?>("tok-joined"), node.dropped to opened.map { it?.accessToken }, "$mode, $case: the session is kept")
            assertEquals(reads, count("read-age"), "$mode, $case: how often their age is asked for")
        }
    }
}
