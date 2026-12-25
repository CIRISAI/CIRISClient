package ai.ciris.mobile.shared.ui.screens.setup

import ai.ciris.mobile.shared.api.AnsweredError
import ai.ciris.mobile.shared.api.CapacityAnswer
import ai.ciris.mobile.shared.auth.OwnerLinkAnswer
import ai.ciris.mobile.shared.models.NodeOwnership
import ai.ciris.mobile.shared.models.NodeOwnershipProbe
import ai.ciris.mobile.shared.models.SetupOptionsWrite
import ai.ciris.mobile.shared.models.federation.AddDeviceProgress
import ai.ciris.mobile.shared.models.federation.ClaimRemoteResponse
import ai.ciris.mobile.shared.models.federation.ClaimedSessionGrant
import ai.ciris.mobile.shared.models.federation.KeysetInspection
import ai.ciris.mobile.shared.models.federation.MintedIdentity
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.AddDeviceTags
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.BACK
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.CODE
import ai.ciris.mobile.shared.ui.screens.setup.SetupCase.Companion.LINKS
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
import ai.ciris.mobile.shared.viewmodels.ApplyItem.SIGN_IN_LINK
import ai.ciris.mobile.shared.viewmodels.ApplyItem.TRACES
import ai.ciris.mobile.shared.viewmodels.ApplyItem.VISIBILITY
import ai.ciris.mobile.shared.viewmodels.ApplyPhase
import ai.ciris.mobile.shared.viewmodels.WizardStep
import kotlinx.coroutines.CompletableDeferred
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
 * What setup does at the end (CSD-147): each step's outcome is brought about at the node, then read off the page and
 * out of what was sent. The card stands twice on the setup page (CSD-083), on a device that runs no assistant and on
 * one that does, so each test runs on both unless the step exists on one only.
 *
 * A write's own "no answer" is performed here; what the node says when it is asked afterwards is performed for the grant
 * here and for the other steps in `SetupReadBackTest`.
 */
class SetupCompletionCasesTest {

    @BeforeTest fun arm() { Dispatchers.setMain(Dispatchers.Unconfined); FirstRunKit.arm() }
    @AfterTest fun disarm() { FirstRunKit.disarm(); Dispatchers.resetMain() }

    private fun on(vararg modes: SetupMode, run: SetupCase.() -> Unit) = modes.forEach { SetupCase(it).use(run) }
    private fun onBoth(run: SetupCase.() -> Unit) = on(SetupMode.NODE, SetupMode.AGENT, run = run)
    /** The same where the longest a step may go without an answer is what the test is about. */
    private fun onBoth(itemTimeoutMs: Long, run: SetupCase.() -> Unit) = SetupMode.entries.forEach { SetupCase(it, itemTimeoutMs = itemTimeoutMs).use(run) }

    /** The steps of a new CIRIS ID, in the card's order. Scoring needs an assistant: a device without one has a single key, which never scores itself. */
    private fun SetupCase.steps(linked: Boolean = false, traces: Boolean = false): List<ApplyItem> = buildList {
        add(IDENTITY); add(CLAIM); add(OWNER_SESSION)
        if (linked) add(SIGN_IN_LINK)
        add(AGE); add(VISIBILITY); add(PRIVACY)
        if (traces) { if (mode.hasAgent) add(SCORING); add(TRACES) }
        if (mode.hasAgent) { add(AGENT_SETUP); add(ANCHOR) }
    }

    /** What the assistant's device sends after the answers. */
    private val SetupCase.agentCalls get() = if (mode.hasAgent) listOf("complete", "anchor") else emptyList()

    /** Every one of [steps] landed; a device without an assistant has no traces to share and says so. */
    private fun SetupCase.landed(case: String, steps: List<ApplyItem>) = steps.forEach {
        if (it == TRACES && !mode.hasAgent) says(case, it, "skipped", "mobile.setup_apply_skipped_no_agent") else says(case, it, "done")
    }

    /** Every step landed: the app opens by itself, once, and with the owner's session. */
    private fun SetupCase.opensByItself(case: String, session: String = "tok-owner") =
        assertEquals(listOf<String?>(session), opened.map { it?.accessToken }, "$mode, $case: the app opens by itself, once, with the owner's session")

    /** Setup ended with a step that didn't land: Open is there to press, and the app waits for it. */
    private fun SetupCase.waitsForOpen(case: String) {
        assertTrue(pressable(OPEN), "$mode, $case: Open is offered")
        assertEquals(0, opened.size, "$mode, $case: the app doesn't open by itself over a step that didn't land")
    }

    /** Setup can't go on without the step that didn't land: no Open, and the way to finish without an owner. */
    private fun SetupCase.stopped(case: String) {
        assertFalse(drawn(OPEN), "$mode, $case: no Open")
        assertFalse(drawn(OWNED), "$mode, $case: nobody is told to sign in as the owner")
        assertTrue(pressable(SetupTags.FINISH_UNCLAIMED), "$mode, $case: finishing without the claim is offered")
        assertEquals(0, opened.size, "$mode, $case: the app stays")
    }

    // ── Before the press, and behind a step that stopped the run ─────────────────────────────────

    // csd-case: CSD-147 identity_result=waiting @CSD-083(mode=node)
    // csd-case: CSD-147 claim_result=waiting @CSD-083(mode=node)
    // csd-case: CSD-147 session_result=waiting @CSD-083(mode=node)
    // csd-case: CSD-147 link_result=waiting @CSD-083(mode=node)
    // csd-case: CSD-147 age_result=waiting @CSD-083(mode=node)
    // csd-case: CSD-147 visibility_result=waiting @CSD-083(mode=node)
    // csd-case: CSD-147 privacy_result=waiting @CSD-083(mode=node)
    // csd-case: CSD-147 traces_result=waiting @CSD-083(mode=node)
    // csd-case: CSD-147 identity_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 claim_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 session_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 link_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 age_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 visibility_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 privacy_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 scoring_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 traces_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 agent_result=waiting @CSD-083(mode=agent)
    // csd-case: CSD-147 anchor_result=waiting @CSD-083(mode=agent)
    @Test
    fun every_step_waits_before_the_press_and_behind_the_one_that_stopped_the_run_then_all_run_once_in_order() = onBoth {
        node.signin = { LINKS }
        newId(provider = true)
        val steps = steps(linked = true, traces = true)
        assertEquals(steps.map { it.key }, lines(), "$mode: one line for each step the answers need, in the order they run")
        steps.forEach { says("before the press", it, "waiting") }
        assertEquals(emptyList(), sent, "$mode: nothing is sent before the press")

        node.mint = { _, _, _ -> throw refusal(503, "self_identity.owner_unreadable") }
        apply()
        assertEquals(steps.map { it.key }, lines(), "$mode: the lines stay when the run stops")
        (steps - IDENTITY).forEach { says("behind a CIRIS ID that was refused", it, "waiting") }
        assertEquals(listOf("mint"), sent, "$mode: nothing behind the CIRIS ID is sent")
        stopped("behind a CIRIS ID that was refused")

        node.mint = { _, _, _ -> MintedIdentity(keyId = "k-1", fedcode = "CIRIS-V2-X") }
        press(tryAgain(IDENTITY))
        until("the run ends") { drawn(OPEN) }
        landed("after Try again", steps)
        assertEquals(
            listOf("mint", "mint", "claim", "link:google:id_token", "age:adult", "announce", "options") +
                (if (mode.hasAgent) listOf("grant", "capture") else emptyList()) + agentCalls,
            sent, "$mode: what waited goes out once each, in the card's order",
        )
        // Traces that a device without an assistant can't share are not a step that landed, so there it waits for the press.
        if (mode.hasAgent) opensByItself("everything landed") else waitsForOpen("the traces were passed over")
    }

    // ── The CIRIS ID ─────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-147 identity=done @CSD-083(mode=node)
    // csd-case: CSD-147 identity_result=done @CSD-083(mode=node)
    // csd-case: CSD-147 identity=done @CSD-083(mode=agent)
    // csd-case: CSD-147 identity_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 claim=done @CSD-083(mode=node)
    // csd-case: CSD-147 claim_result=done @CSD-083(mode=node)
    // csd-case: CSD-147 claim=done @CSD-083(mode=agent)
    // csd-case: CSD-147 claim_result=done @CSD-083(mode=agent)
    @Test
    fun a_new_ciris_id_is_made_under_the_name_typed_and_claims_the_device_once_with_the_account_typed() = onBoth {
        val asked = mutableListOf<Triple<String?, String?, Boolean?>>()
        node.mint = { label, backend, provision -> asked += Triple(label, backend, provision); MintedIdentity(keyId = "k-1", fedcode = "CIRIS-V2-X") }
        newId(traces = false)
        apply()
        landed("a new CIRIS ID", steps())
        assertEquals(listOf(Triple<String?, String?, Boolean?>("Ada Lovelace", null, null)), asked, "$mode: one CIRIS ID, under the name typed, with the node's own choice of key")
        assertEquals(
            mapOf("username" to "ada", "password" to "correct-horse", "provider" to null, "subject" to null, "pin" to "PIN-1234"),
            node.lastClaim, "$mode: the claim carries the account and the device's own PIN",
        )
        assertEquals(listOf("mint", "claim", "age:adult", "announce", "options") + agentCalls, sent, "$mode: one claim, and no sign-in beside it")
        assertEquals(0, count("owner-probe"), "$mode: a claim that landed asks nobody who owns the device")
        assertEquals(listOf("tok-owner"), node.sessions, "$mode: the claim's own session is the owner's")
        opensByItself("everything landed")
    }

    // csd-case: CSD-147 identity=refused @CSD-083(mode=node)
    // csd-case: CSD-147 identity_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 identity=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 identity_result=refused @CSD-083(mode=agent)
    @Test
    fun a_refused_ciris_id_says_why_claims_nothing_and_leads_back_to_the_name() {
        onBoth {
            val names = mutableListOf<String?>()
            node.mint = { label, _, _ -> names += label; if (names.size < 3) throw refusal(409, "self_identity.alias_held") else MintedIdentity(keyId = "k-2", fedcode = "CIRIS-V2-Y") }
            newId(traces = false)
            apply()
            says("the name is taken", IDENTITY, "failed", "mobile.setup_alias_held_unverified", again = true)
            stopped("the name is taken")
            press(tryAgain(IDENTITY))
            says("the name is still taken", IDENTITY, "failed", "mobile.setup_alias_held_unverified", again = true)
            assertEquals(listOf("mint", "mint"), sent, "$mode: Try again sends the CIRIS ID alone, and nothing is claimed")

            assertTrue(pressable(BACK), "$mode: Back is offered")
            press(BACK)
            assertEquals("Ada Lovelace", text(SetupTags.NAME), "$mode: Back leads to the name")
            assertEquals("ada", text(SetupTags.USERNAME), "$mode: every other answer is kept")
            assertEquals("adult", text(SetupTags.AGE), "$mode: every other answer is kept")
            type(SetupTags.NAME, "Ada King")
            vm.goTo(WizardStep.REVIEW)
            frames()
            apply()
            landed("with another name", steps())
            assertEquals(listOf<String?>("Ada Lovelace", "Ada Lovelace", "Ada King"), names, "$mode: the new name is the one asked for")
            assertEquals(listOf("claim", "age:adult", "announce", "options") + agentCalls, sent.drop(3), "$mode: then the run goes on as ever")
            opensByItself("with another name")
        }
        // Any other no: who owns the device is asked, and with no owner found the node's reason is what the line says.
        onBoth {
            node.mint = { _, _, _ -> throw refusal(503, "self_identity.owner_unreadable") }
            newId(traces = false)
            apply()
            says("the node says no", IDENTITY, "failed", "self_identity.owner_unreadable", again = true)
            assertEquals(1, count("owner-probe"), "$mode: who owns the device is asked")
            assertEquals(listOf("mint"), sent, "$mode: nothing is claimed")
            stopped("the node says no")
        }
        // The same no from a device that has an owner is no fault of the CIRIS ID: it leads to the owner's sign-in.
        onBoth {
            node.mint = { _, _, _ -> throw refusal(503, "self_identity.owner_unreadable") }
            node.probe = { NodeOwnershipProbe.Known(NodeOwnership.CLAIMED) }
            newId(traces = false)
            apply()
            ownedBySomebody("a CIRIS ID refused by an owned device", IDENTITY)
            assertEquals(listOf("mint"), sent, "$mode: nothing is claimed")
        }
    }

    /** The device turned out to have an owner: its sign-in is the one thing left, and nothing is tried again. */
    private fun SetupCase.ownedBySomebody(case: String, item: ApplyItem) {
        says(case, item, "failed", "mobile.setup_claim_already_claimed")
        assertTrue(drawn(OWNED), "$mode, $case: the card that says so")
        assertTrue(pressable(SetupTags.OWNER_SIGN_IN), "$mode, $case: with the owner's sign-in")
        assertFalse(drawn(OPEN), "$mode, $case: no Open")
        assertFalse(drawn(SetupTags.FINISH_UNCLAIMED), "$mode, $case: nothing to finish without")
    }

    // csd-case: CSD-147 identity=failed @CSD-083(mode=node)
    // csd-case: CSD-147 identity_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 identity=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 identity_result=failed @CSD-083(mode=agent)
    @Test
    fun a_ciris_id_that_got_no_answer_asks_who_owns_the_device_and_is_tried_again_alone() {
        onBoth {
            node.mint = { _, _, _ -> noAnswer() }
            newId(traces = false)
            apply()
            says("no answer", IDENTITY, "failed", "mobile.setup_apply_no_answer", again = true)
            assertEquals(1, count("owner-probe"), "$mode: who owns the device is asked")
            assertEquals(listOf("mint"), sent, "$mode: nothing is claimed")
            stopped("no answer")

            node.mint = { _, _, _ -> MintedIdentity(keyId = "k-1", fedcode = "CIRIS-V2-X") }
            press(tryAgain(IDENTITY))
            landed("after Try again", steps())
            assertEquals(listOf("mint", "mint", "claim", "age:adult", "announce", "options") + agentCalls, sent, "$mode: once more, and then on")
            opensByItself("after Try again")
        }
        onBoth {
            node.mint = { _, _, _ -> noAnswer() }
            node.probe = { NodeOwnershipProbe.Known(NodeOwnership.CLAIMED) }
            newId(traces = false)
            apply()
            ownedBySomebody("no answer from an owned device", IDENTITY)
        }
    }

    // ── The claim that didn't land ───────────────────────────────────────────────────────────────

    // csd-case: CSD-147 claim=failed @CSD-083(mode=node)
    // csd-case: CSD-147 claim_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 owner_probe=ok @CSD-083(mode=node)
    // csd-case: CSD-147 claim=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 claim_result=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 owner_probe=ok @CSD-083(mode=agent)
    @Test
    fun a_claim_that_got_no_answer_is_sent_again_only_where_the_device_still_has_no_owner() {
        onBoth {
            node.claimAnswer = { noAnswer() }
            node.probe = { NodeOwnershipProbe.Known(NodeOwnership.FRESH) }
            newId(traces = false)
            apply()
            says("no answer, and no owner", CLAIM, "failed", "claim.did_not_land", again = true)
            assertEquals(1, count("owner-probe"), "$mode: who owns the device is asked")
            assertEquals(listOf("mint", "claim"), sent, "$mode: one claim, and nothing after it")
            stopped("no answer, and no owner")

            node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", identityKeyId = "k-1", role = "SYSTEM_ADMIN", accessToken = "tok-owner") }
            press(tryAgain(CLAIM))
            landed("after Try again", steps())
            assertEquals(listOf("mint", "claim", "claim"), sent.take(3), "$mode: the CIRIS ID is not made twice")
            opensByItself("after Try again")
        }
        onBoth {
            node.claimAnswer = { noAnswer() }
            node.probe = { NodeOwnershipProbe.Known(NodeOwnership.CLAIMED) }
            newId(traces = false)
            apply()
            ownedBySomebody("no answer, and an owner", CLAIM)
            assertEquals(listOf("mint", "claim"), sent, "$mode: no second claim over an owner")
        }
    }

    // csd-case: CSD-147 owner_probe=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 owner_probe=failed @CSD-083(mode=node)
    // csd-case: CSD-147 claim=refused @CSD-083(mode=node)
    // csd-case: CSD-147 claim_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 claim=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 claim_result=refused @CSD-083(mode=agent)
    @Test
    fun a_claim_nobody_can_vouch_for_stays_not_known_and_a_refused_one_keeps_its_reason() {
        onBoth {
            node.claimAnswer = { noAnswer() }
            node.probe = { NodeOwnershipProbe.Unknown("no answer") }
            newId(traces = false)
            apply()
            // The claim may have landed: another one is never offered.
            says("neither the claim nor the owner read answered", CLAIM, "failed", "mobile.setup_claim_not_known_still")
            says("neither the claim nor the owner read answered", OWNER_SESSION, "waiting")
            assertEquals(1, count("owner-probe"), "$mode: who owns the device is asked")
            assertEquals(listOf("mint", "claim"), sent, "$mode: one claim, and nothing after it")
            stopped("neither the claim nor the owner read answered")
        }
        onBoth {
            node.claimAnswer = { throw refusal(502, "claim.target_refused") }
            node.probe = { NodeOwnershipProbe.Unknown("no answer") }
            newId(traces = false)
            apply()
            // The claim answered: that nobody could say who owns the device takes nothing from its reason.
            says("a refused claim and no owner read", CLAIM, "failed", "mobile.setup_claim_target_refused", again = true)
            stopped("a refused claim and no owner read")
            node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", identityKeyId = "k-1", role = "SYSTEM_ADMIN", accessToken = "tok-owner") }
            press(tryAgain(CLAIM))
            landed("after Try again", steps())
            assertEquals(listOf("mint", "claim", "claim"), sent.take(3), "$mode: the CIRIS ID is not made twice")
            opensByItself("after Try again")
        }
    }

    /** A device too old to say who owns it: the sentence says to update it and then try again, so Try again is there, and nobody is sent to an owner's sign-in. */
    @Test
    fun a_device_too_old_to_say_who_owns_it_can_be_tried_again_after_the_update() = onBoth {
        node.mint = { _, _, _ -> noAnswer() }
        node.claimAnswer = { noAnswer() }
        node.probe = { NodeOwnershipProbe.RouteAbsent }
        newId(traces = false)
        apply()
        says("the CIRIS ID", IDENTITY, "failed", "claim.node_too_old", again = true)
        stopped("the CIRIS ID")
        node.mint = { _, _, _ -> MintedIdentity(keyId = "k-1", fedcode = "CIRIS-V2-X") }
        press(tryAgain(IDENTITY))
        says("the claim", CLAIM, "failed", "claim.node_too_old", again = true)
        stopped("the claim")
        node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", identityKeyId = "k-1", role = "SYSTEM_ADMIN", accessToken = "tok-owner") }
        press(tryAgain(CLAIM))
        landed("after the update", steps())
        assertEquals(listOf("mint", "mint", "claim", "claim"), sent.take(4), "$mode: each is sent again by the person's press alone")
        opensByItself("after the update")
    }

    /**
     * Finished without the claim, and the app opened. The wizard outlives its page and still holds that finished run, so
     * the app puts it back to its start with that press (LaunchWiringTest): else whoever opens setup again finds the same
     * finished page, however often Open is pressed.
     */
    @Test
    fun setup_opened_again_after_finishing_without_the_claim_starts_at_step_one() = onBoth {
        node.claimAnswer = { throw refusal(409, "auth.claim.pin_invalid") }
        newId(traces = false)
        apply()
        stopped("the claim was refused")
        press(SetupTags.FINISH_UNCLAIMED)
        press(OPEN)
        assertEquals(listOf<String?>(null), opened.map { it?.accessToken }, "$mode: the app opens without an owner's session")
        assertTrue(drawn("step_setup_review.review"), "$mode: the finished run is what the wizard still holds")

        vm.resetState()
        frames()
        assertTrue(drawn("step_setup_you.you"), "$mode: step 1: ${tags()}")
        assertEquals("", text(SetupTags.NAME).orEmpty(), "$mode: with nothing left of the last run")
        node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", identityKeyId = "k-1", role = "SYSTEM_ADMIN", accessToken = "tok-owner") }
        newId(traces = false)
        apply()
        says("the second run", CLAIM, "done")
    }

    // ── The owner's session ──────────────────────────────────────────────────────────────────────

    /** A claim that brings no session: the owner signs in with the password just set. */
    private fun SetupCase.claimWithoutSession() {
        node.claimAnswer = { ClaimRemoteResponse(waId = "wa-1", identityKeyId = "k-1", role = "SYSTEM_ADMIN", accessToken = null) }
    }

    // csd-case: CSD-147 session=done @CSD-083(mode=node)
    // csd-case: CSD-147 session_result=done @CSD-083(mode=node)
    // csd-case: CSD-147 session=done @CSD-083(mode=agent)
    // csd-case: CSD-147 session_result=done @CSD-083(mode=agent)
    @Test
    fun a_claim_that_brought_no_session_signs_the_owner_in_and_the_answers_go_out_with_it() = onBoth {
        claimWithoutSession()
        newId(traces = false)
        apply()
        landed("signed in", steps())
        assertEquals("wa-1" to "correct-horse", signedInWith, "$mode: as the owner the claim named, with the password typed")
        assertEquals(listOf("tok-password"), node.sessions, "$mode: that session carries what follows")
        assertEquals(listOf("mint", "claim", "login", "age:adult", "announce", "options") + agentCalls, sent, "$mode: signed in before the answers")
        opensByItself("signed in", session = "tok-password")
    }

    // csd-case: CSD-147 session=failed @CSD-083(mode=node)
    // csd-case: CSD-147 session_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 session=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 session_result=failed @CSD-083(mode=agent)
    @Test
    fun an_owner_sign_in_that_got_no_answer_holds_the_answers_back_until_it_is_tried_again() = onBoth {
        claimWithoutSession()
        node.login = { noAnswer() }
        newId(traces = true)
        apply()
        until("the run ends") { drawn(OPEN) }
        val answers = steps(traces = true).filter { it in setOf(AGE, VISIBILITY, PRIVACY, SCORING, TRACES) }
        says("no answer", OWNER_SESSION, "failed", "mobile.setup_apply_no_answer", again = true)
        answers.forEach { says("no session", it, "failed", "mobile.setup_step_reason_no_session") }
        assertEquals(
            listOf("mint", "claim", "login", "login") + (if (mode.hasAgent) listOf("complete") else emptyList()), sent,
            "$mode: asked once more by itself; no answer goes out without the owner's session; the assistant is still set up",
        )
        assertFalse(ANCHOR.key in lines(), "$mode: the base link can't be approved without it, and its line is gone")
        waitsForOpen("no answer")

        node.login = { "tok-password" }
        press(tryAgain(OWNER_SESSION))
        landed("after Try again", steps(traces = true) - ANCHOR)
        assertEquals(
            listOf("login", "age:adult", "announce", "options") + (if (mode.hasAgent) listOf("grant", "capture") else emptyList()),
            sent.drop(if (mode.hasAgent) 5 else 4), "$mode: the sign-in and the answers it held back; no second claim, no second setup of the assistant",
        )
        if (mode.hasAgent) opensByItself("after Try again", session = "tok-password") else waitsForOpen("the traces were passed over")
    }

    /** The seat's session comes from its pickup: no answer to that is no seat lost, and Try again collects it once more (CSD-093 §6). */
    @Test
    fun a_joined_session_that_got_no_answer_is_collected_once_more_on_try_again() = onBoth {
        joining()
        join.onRead = { ScriptedJoin.SEATED }
        join.onCollect = { noAnswer() }
        apply()
        until("the run ends") { drawn(OPEN) }
        says("no answer", JOIN, "done")
        says("no answer", OWNER_SESSION, "failed", "mobile.setup_apply_no_answer", again = true)
        listOf(VISIBILITY, PRIVACY).forEach { says("no session", it, "failed", "mobile.setup_step_reason_no_session") }
        val before = listOf("join", "join-session", "join-session") + (if (mode.hasAgent) listOf("complete") else emptyList())
        assertEquals(before, sent, "$mode: no answer goes out without the owner's session")
        waitsForOpen("no answer")
        assertFalse(pressable(BACK), "$mode: this device has joined: nothing leads back to the code")

        join.onCollect = { ClaimedSessionGrant(accessToken = "tok-joined", role = "SYSTEM_ADMIN") }
        press(tryAgain(OWNER_SESSION))
        until("the run ends") { opened.isNotEmpty() }
        landed("after Try again", joinSteps() - ANCHOR)
        assertEquals(before + listOf("join-session", "announce", "options"), sent, "$mode: the session is collected again, not the seat, and the answers go out with it")
        opensByItself("after Try again", session = "tok-joined")
    }

    /** The native Apple exchange throws its answer whole (`AnsweredError`): a no in it is the node's no, with its reason. */
    @Test
    fun a_provider_sign_in_the_node_turns_away_says_the_nodes_reason() = onBoth {
        claimWithoutSession()
        node.exchange = { throw AnsweredError.of("sign-in failed: 401", 401, """{"reason_id":"auth.oauth.native_token_invalid","error":"token is stale"}""", carriedSession = false) }
        newId(provider = true, traces = false)
        apply()
        says("turned away", OWNER_SESSION, "failed", "auth.oauth.native_token_invalid", again = true)
        assertFalse(english("mobile.setup_apply_no_answer") in words(), "$mode: the node did answer")
    }

    // ── The answers, one by one ──────────────────────────────────────────────────────────────────

    /**
     * One answer's step, refused and unanswered: its line says which, every step after it runs all the same, and Try
     * again sends that one answer once more and nothing else. [answer] makes the node answer it.
     */
    private fun answerStep(item: ApplyItem, call: String, reason: String, answer: SetupCase.(Reply) -> Unit) {
        onBoth {
            answer(Reply.LANDS)
            newId(traces = false)
            apply()
            landed("${item.key} lands", steps())
            assertEquals(1, count(call), "$mode: $call is sent once")
            opensByItself("${item.key} lands")
        }
        for ((reply, sentence) in listOf(Reply.REFUSED to reason, Reply.SILENT to "mobile.setup_apply_no_answer")) onBoth {
            val case = "${item.key} ${reply.name.lowercase()}"
            answer(reply)
            newId(traces = false)
            apply()
            says(case, item, "failed", sentence, again = true)
            landed(case, steps() - item)
            assertEquals(1, count(call), "$mode, $case: asked once, never again by itself")
            waitsForOpen(case)

            answer(Reply.LANDS)
            val before = sent.size
            press(tryAgain(item))
            says("$case, after Try again", item, "done")
            assertEquals(listOf(call), sent.drop(before), "$mode, $case: Try again sends this answer alone")
            opensByItself("$case, after Try again")
        }
    }

    private enum class Reply { LANDS, REFUSED, SILENT }

    // csd-case: CSD-147 record_age=done @CSD-083(mode=node)
    // csd-case: CSD-147 record_age=refused @CSD-083(mode=node)
    // csd-case: CSD-147 record_age=failed @CSD-083(mode=node)
    // csd-case: CSD-147 age_result=done @CSD-083(mode=node)
    // csd-case: CSD-147 age_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 age_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 record_age=done @CSD-083(mode=agent)
    // csd-case: CSD-147 record_age=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 record_age=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 age_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 age_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 age_result=failed @CSD-083(mode=agent)
    @Test
    fun the_age_lands_is_refused_or_gets_no_answer() = answerStep(AGE, "age:adult", "self.age_put_refused") { reply ->
        node.age = {
            when (reply) {
                Reply.LANDS -> Unit
                Reply.REFUSED -> throw refusal(409, "self.age_put_refused")
                Reply.SILENT -> noAnswer()
            }
        }
    }

    // csd-case: CSD-147 announce=done @CSD-083(mode=node)
    // csd-case: CSD-147 announce=refused @CSD-083(mode=node)
    // csd-case: CSD-147 announce=failed @CSD-083(mode=node)
    // csd-case: CSD-147 visibility_result=done @CSD-083(mode=node)
    // csd-case: CSD-147 visibility_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 visibility_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 announce=done @CSD-083(mode=agent)
    // csd-case: CSD-147 announce=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 announce=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 visibility_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 visibility_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 visibility_result=failed @CSD-083(mode=agent)
    @Test
    fun being_visible_lands_is_refused_or_gets_no_answer() = answerStep(VISIBILITY, "announce", "self.announce_refused") { reply ->
        node.announceAnswer = {
            when (reply) {
                Reply.LANDS -> Unit
                Reply.REFUSED -> throw refusal(409, "self.announce_refused")
                Reply.SILENT -> noAnswer()
            }
        }
    }

    // csd-case: CSD-147 options=done @CSD-083(mode=node)
    // csd-case: CSD-147 options=refused @CSD-083(mode=node)
    // csd-case: CSD-147 options=failed @CSD-083(mode=node)
    // csd-case: CSD-147 privacy_result=done @CSD-083(mode=node)
    // csd-case: CSD-147 privacy_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 privacy_result=failed @CSD-083(mode=node)
    // csd-case: CSD-147 options=done @CSD-083(mode=agent)
    // csd-case: CSD-147 options=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 options=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 privacy_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 privacy_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 privacy_result=failed @CSD-083(mode=agent)
    @Test
    fun the_privacy_choices_land_are_refused_or_get_no_answer() = answerStep(PRIVACY, "options", "setup_options_bad_request") { reply ->
        optionsAnswer = {
            when (reply) {
                Reply.LANDS -> SetupOptionsWrite.Kept("next_start")
                Reply.REFUSED -> SetupOptionsWrite.Refused(400, "setup_options_bad_request", null, "english", emptyList())
                Reply.SILENT -> SetupOptionsWrite.NoAnswer
            }
        }
    }

    // csd-case: CSD-147 grant=done @CSD-083(mode=agent)
    // csd-case: CSD-147 grant=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 grant=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 grant_seen=ok @CSD-083(mode=agent)
    // csd-case: CSD-147 grant_seen=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 scoring_result=done @CSD-083(mode=agent)
    // csd-case: CSD-147 scoring_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 scoring_result=failed @CSD-083(mode=agent)
    @Test
    fun a_refused_grant_may_be_tried_again_and_an_unanswered_one_is_read_once_and_never_sent_again() {
        val granted = CapacityAnswer.Done("granted", "row-1")
        on(SetupMode.AGENT) {
            newId()
            apply()
            says("granted", SCORING, "done")
            assertEquals(1 to 0, count("grant") to count("read-grant"), "$mode: one grant, and nothing to read back")
        }
        on(SetupMode.AGENT) {
            node.grant = { CapacityAnswer.Refused(409, "consent.consent_put_refused") }
            newId()
            apply()
            says("refused", SCORING, "failed", "consent.consent_put_refused", again = true)
            landed("refused", steps(traces = true) - SCORING)
            assertEquals(1 to 0, count("grant") to count("read-grant"), "$mode: an answer is not read back")
            waitsForOpen("refused")
            node.grant = { granted }
            val before = sent.size
            press(tryAgain(SCORING))
            says("refused, after Try again", SCORING, "done")
            assertEquals(listOf("grant"), sent.drop(before), "$mode: Try again sends the grant alone")
        }
        // No answer: the one read decides. Granted is done; anything else didn't happen; no answer to the read either is not known.
        for ((case, read, sentence) in listOf<Triple<String, () -> CapacityAnswer, String?>>(
            Triple("no answer, and it stands", { CapacityAnswer.Done("granted", null) }, null),
            Triple("no answer, and it doesn't stand", { CapacityAnswer.Done("unspecified", null) }, "mobile.setup_apply_did_not_happen"),
            Triple("no answer, nor to the read", { CapacityAnswer.NoAnswer }, "mobile.setup_apply_no_answer"),
            Triple("no answer, and the read broke", { noAnswer() }, "mobile.setup_apply_no_answer"),
        )) on(SetupMode.AGENT) {
            node.grant = { CapacityAnswer.NoAnswer }
            node.readGrant = read
            newId()
            apply()
            if (sentence == null) says(case, SCORING, "done") else says(case, SCORING, "failed", sentence)
            landed(case, steps(traces = true) - SCORING)
            assertEquals(1 to 1, count("grant") to count("read-grant"), "$mode, $case: read once, and never sent again")
        }
    }

    /**
     * A device without an assistant has one key, and a key never scores itself: it refuses every such grant
     * (`consent.single_key_node`). So none is sent and no line speaks of one, whatever the answers hold.
     */
    @Test
    fun a_device_without_an_assistant_sends_no_grant_for_scoring() = on(SetupMode.NODE) {
        node.grant = { CapacityAnswer.Refused(409, "consent.single_key_node") }
        newId(traces = true)
        assertEquals(true, vm.state.value.changes.traces.beScored, "$mode: the answer that used to be sent")
        apply()
        landed("the traces were shared", steps(traces = true))
        assertEquals(steps(traces = true).map { it.key }, lines(), "$mode: every line there is")
        assertEquals(0 to 0, count("grant") to count("read-grant"), "$mode: the device is not asked for what it always refuses")
    }

    // ── The sign-in, linked to the owner ─────────────────────────────────────────────────────────

    // csd-case: CSD-147 link=done:not_served @CSD-083(mode=agent)
    // csd-case: CSD-147 link=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 link=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 link_result=refused @CSD-083(mode=agent)
    // csd-case: CSD-147 link_result=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 link=done:not_served @CSD-083(mode=node)
    // csd-case: CSD-147 link=refused @CSD-083(mode=node)
    // csd-case: CSD-147 link=failed @CSD-083(mode=node)
    // csd-case: CSD-147 link_result=refused @CSD-083(mode=node)
    // csd-case: CSD-147 link_result=failed @CSD-083(mode=node)
    @Test
    fun a_sign_in_that_is_not_linked_never_stops_setup() {
        fun linking(answer: OwnerLinkAnswer, check: SetupCase.() -> Unit) = onBoth {
            node.signin = { LINKS }
            node.linkAnswers = mutableListOf(answer)
            newId(provider = true, traces = false)
            apply()
            landed("the link answered $answer", steps())
            assertEquals(1, count(LINK), "$mode: presented once")
            assertEquals(listOf<String?>("tok-owner", "google", null, "id-token"), node.linked.first(), "$mode: with the owner's session and the sign-in held")
            check()
        }
        linking(OwnerLinkAnswer.NotServed) {
            assertEquals(steps().map { it.key }, lines(), "$mode: a node that doesn't link has no line for it")
            opensByItself("not served")
        }
        linking(OwnerLinkAnswer.Refused("auth.oauth.link_taken", 409)) {
            // The sign-in that was refused is refused again every time.
            says("refused", SIGN_IN_LINK, "failed", "mobile.signin_link_link_taken")
            waitsForOpen("refused")
            press(OPEN)
            assertEquals(listOf<String?>("tok-owner"), opened.map { it?.accessToken }, "$mode: the owner's session stands")
        }
        linking(OwnerLinkAnswer.Unanswered) {
            says("no answer", SIGN_IN_LINK, "failed", "mobile.setup_apply_no_answer", again = true)
            waitsForOpen("no answer")
            node.linkAnswers = mutableListOf(OwnerLinkAnswer.Linked("wa-1", "google"))
            val before = sent.size
            press(tryAgain(SIGN_IN_LINK))
            says("no answer, after Try again", SIGN_IN_LINK, "done")
            assertEquals(listOf(LINK), sent.drop(before), "$mode: Try again presents the sign-in alone")
            opensByItself("no answer, after Try again")
        }
    }

    // ── Joining a CIRIS ID the person already has ────────────────────────────────────────────────

    private fun SetupCase.joinSteps() = listOf(JOIN, OWNER_SESSION, VISIBILITY, PRIVACY) + (if (mode.hasAgent) listOf(AGENT_SETUP, ANCHOR) else emptyList())
    private val SetupCase.afterTheJoin get() = listOf("join-session", "announce", "options") + agentCalls

    // csd-case: CSD-147 join=done @CSD-083(mode=node)
    // csd-case: CSD-147 join=done @CSD-083(mode=agent)
    // csd-case: CSD-147 join=refused @CSD-083(mode=node)
    // csd-case: CSD-147 join=refused @CSD-083(mode=agent)
    @Test
    fun a_join_sends_one_request_waits_for_the_seat_and_says_why_when_it_is_refused() {
        fun SetupCase.turnedDown(case: String, reason: String) {
            until(case) { drawn(tryAgain(JOIN)) }
            says(case, JOIN, "failed", reason, again = true)
            (joinSteps() - JOIN).forEach { says(case, it, "waiting") }
            stopped(case)
        }
        onBoth {
            joining()
            assertEquals(joinSteps().map { it.key }, lines(), "$mode: a device that joins makes no CIRIS ID and claims nothing")
            join.onRead = { DIALLING }
            apply()
            says("asked, and not answered yet", JOIN, "pending")
            assertTrue(drawn(SetupTags.APPLY_NOTE), "$mode: the page says to leave it open")
            assertFalse(drawn(OPEN), "$mode: no Open while it waits")
            assertFalse(pressable(BACK), "$mode: nor Back, over a request that is out")
            assertEquals(listOf("join"), sent, "$mode: nothing is sent before the seat")
            join.onRead = { ScriptedJoin.SEATED }
            until("the seat") { opened.isNotEmpty() }
            landed("seated", joinSteps())
            assertEquals(listOf("join") + afterTheJoin, sent, "$mode: one request, then its session, then the answers")
            assertEquals(listOf("tok-joined"), node.sessions, "$mode: the seat's own session is the owner's")
            opensByItself("seated", session = "tok-joined")
        }
        // The other device may say yes the next time.
        onBoth {
            joining()
            join.onRead = { DENIED }
            apply()
            turnedDown("the other device says no", "add_device.denied")
            assertEquals(listOf("join"), sent, "$mode: nothing else is sent")
            join.onRead = { ScriptedJoin.SEATED }
            press(tryAgain(JOIN))
            until("the seat") { opened.isNotEmpty() }
            landed("after Try again", joinSteps())
            assertEquals(listOf("join", "join") + afterTheJoin, sent, "$mode: Try again sends a new request")
        }
        // A code the device refuses is refused every time: the way on is another code, on step 1, and every answer is kept.
        onBoth {
            joining()
            join.onAsk = { if (join.asked.last().first == CODE) throw refusal(400, "add_device.malformed_code") else DIALLING }
            join.onRead = { ScriptedJoin.SEATED }
            apply()
            turnedDown("the code was cut off", "add_device.malformed_code")
            press(tryAgain(JOIN))
            turnedDown("the same code once more", "add_device.malformed_code")
            assertEquals(listOf("join", "join"), sent, "$mode: nothing else is sent")
            assertTrue(pressable(BACK), "$mode: Back is offered")
            press(BACK)
            assertEquals(CODE, text(AddDeviceTags.CONTACT), "$mode: Back leads to the code")
            type(AddDeviceTags.CONTACT, "CIRIS-V4-WHOLE")
            vm.goTo(WizardStep.REVIEW)
            frames()
            apply()
            until("the seat") { opened.isNotEmpty() }
            landed("with the whole code", joinSteps())
            assertEquals(listOf<Pair<String, String?>>(CODE to "Desk", CODE to "Desk", "CIRIS-V4-WHOLE" to "Desk"), join.asked, "$mode: the new code is the one asked with")
            assertEquals(listOf("join", "join", "join") + afterTheJoin, sent, "$mode: then the run goes on as ever")
        }
    }

    /** A request from before this wizard was taken up, so nobody typed its code here: Try again has none to send, and Back leads to where it goes. */
    @Test
    fun a_request_taken_up_at_opening_that_is_turned_down_leads_back_to_the_code_it_needs() = onBoth {
        join.onRead = { DIALLING }
        open()
        joining(code = null)
        apply()
        says("taken up, and not answered yet", JOIN, "pending")
        assertEquals(emptyList(), sent, "$mode: the request that is out is waited for")
        join.onRead = { DENIED }
        until("the other device says no") { drawn(tryAgain(JOIN)) }
        says("the other device says no", JOIN, "failed", "add_device.denied", again = true)
        press(tryAgain(JOIN))
        says("no code to ask with", JOIN, "failed", "mobile.setup_missing_contact", again = true)

        press(BACK)
        type(AddDeviceTags.CONTACT, CODE)
        vm.goTo(WizardStep.REVIEW)
        frames()
        join.onRead = { ScriptedJoin.SEATED }
        apply()
        until("the seat") { opened.isNotEmpty() }
        landed("with the code", joinSteps())
        assertEquals(listOf("join") + afterTheJoin, sent, "$mode: one request, with the code the person typed")
    }

    /** Called off on step 1, and the word on that came only at Apply: the person cancelled it, and nobody refused anything. */
    @Test
    fun a_request_the_person_cancelled_is_said_to_be_cancelled_by_them() = onBoth {
        open()
        press(SetupTags.ADD_DEVICE)
        type(AddDeviceTags.CONTACT, CODE)
        join.onRead = { DIALLING }
        press(AddDeviceTags.SEND)
        join.onCancel = { noAnswer() }
        join.onRead = { noAnswer() }
        press(AddDeviceTags.CANCEL)
        joining(code = null)
        apply()
        says("nobody knows yet what the cancel did", JOIN, "pending")
        join.onRead = { AddDeviceProgress(state = "idle") }
        until("the device says") { drawn(tryAgain(JOIN)) }
        says("it was withdrawn", JOIN, "failed", "add_device.cancelled", again = true)
        assertEquals(listOf("join", "join-cancel"), sent, "$mode: nothing more is sent by itself")
    }

    // csd-case: CSD-147 join=failed @CSD-083(mode=node)
    // csd-case: CSD-147 join=failed @CSD-083(mode=agent)
    // csd-case: CSD-147 join_seen=ok @CSD-083(mode=node)
    // csd-case: CSD-147 join_seen=ok @CSD-083(mode=agent)
    // csd-case: CSD-147 join_seen=failed @CSD-083(mode=node)
    // csd-case: CSD-147 join_seen=failed @CSD-083(mode=agent)
    @Test
    fun a_join_that_got_no_answer_is_never_sent_again_the_node_is_asked_where_it_stands() {
        // The node has a request after all: it is waited for like any other.
        onBoth(itemTimeoutMs = 60_000) {
            joining()
            join.onAsk = { noAnswer() }
            join.onRead = { noAnswer() }
            apply()
            val asked = count(ScriptedJoin.JOIN_READ)
            until("the node is asked again") { count(ScriptedJoin.JOIN_READ) > asked + 3 }
            says("no answer, nor to the read", JOIN, "pending")
            assertEquals(listOf("join"), sent, "$mode: a read without an answer concludes nothing and sends nothing")
            assertFalse(drawn(SetupTags.FINISH_UNCLAIMED), "$mode: setup has not stopped")
            assertFalse(drawn(OPEN), "$mode: nor finished")

            join.onRead = { ScriptedJoin.SEATED }
            until("the seat") { drawn(OPEN) }
            says("no answer, and the node says it is seated", JOIN, "done")
            assertEquals(1, count("join"), "$mode: the request was never sent again")
        }
        // Not a word for as long as any step may take: the join ends as no answer, and the page has a way on again.
        onBoth(itemTimeoutMs = 200) {
            joining()
            join.onAsk = { noAnswer() }
            join.onRead = { noAnswer() }
            apply()
            until("its time is over") { drawn(tryAgain(JOIN)) }
            says("not a word", JOIN, "failed", "mobile.setup_apply_no_answer", again = true)
            stopped("not a word")
            press(tryAgain(JOIN), frames = 1)
            until("its time is over again") { vm.state.value.apply.phase == ApplyPhase.STOPPED }
            says("not a word again", JOIN, "failed", "mobile.setup_apply_no_answer", again = true)
            assertEquals(listOf("join"), sent, "$mode: it may have arrived, so Try again asks on and sends no second one")

            press(BACK)
            assertTrue(drawn(AddDeviceTags.UNSURE) && pressable(AddDeviceTags.CANCEL), "$mode: Back leads to the request, which can be called off: ${tags()}")
            vm.goTo(WizardStep.REVIEW)
            frames()
            join.onRead = { ScriptedJoin.SEATED }
            apply()
            until("the seat") { drawn(OPEN) }
            says("the node says it is seated", JOIN, "done")
            assertEquals(1, count("join"), "$mode: one request in all")
        }
        // The node knows of none: that is said, and Try again sends a new one.
        onBoth {
            joining()
            join.onAsk = { noAnswer() }
            apply()
            until("the read decides") { drawn(tryAgain(JOIN)) }
            says("no answer, and the node has no request", JOIN, "failed", "mobile.add_device_interrupted", again = true)
            assertEquals(listOf("join"), sent, "$mode: one request")
            stopped("no answer, and the node has no request")

            join.onAsk = { DIALLING }
            join.onRead = { ScriptedJoin.SEATED }
            press(tryAgain(JOIN))
            until("the seat") { opened.isNotEmpty() }
            landed("after Try again", joinSteps())
            assertEquals(listOf("join", "join") + afterTheJoin, sent, "$mode: Try again sends a new one")
        }
    }

    // ── The assistant's setup ────────────────────────────────────────────────────────────────────

    // csd-case: CSD-147 setup_seen=failed @CSD-083(mode=agent)
    @Test
    fun an_assistant_that_answers_neither_its_setup_nor_the_read_stays_not_known_and_is_never_asked_twice() {
        for ((case, read) in listOf<Pair<String, () -> Boolean?>>("no answer" to { null }, "the read broke" to { noAnswer() })) on(SetupMode.AGENT) {
            node.complete = { noAnswer() }
            node.setupRequiredAnswer = read
            newId(traces = false)
            apply()
            says(case, AGENT_SETUP, "failed", "mobile.setup_complete_not_known")
            landed(case, steps() - AGENT_SETUP - ANCHOR)
            assertEquals(1 to 1, count("complete") to count("setup-status"), "$mode, $case: asked once, read once")
            assertFalse(ANCHOR.key in lines(), "$mode, $case: the base link waits for the assistant's setup, so its line is gone")
            assertEquals(0, count("anchor"), "$mode, $case: and nothing is approved")
            waitsForOpen(case)
        }
    }

    // ── A CIRIS ID from a folder ─────────────────────────────────────────────────────────────────

    // csd-case: CSD-147 keyset=ok @CSD-083(mode=node)
    // csd-case: CSD-147 keyset=failed @CSD-083(mode=node)
    // csd-case: CSD-147 keyset=ok @CSD-083(mode=agent)
    // csd-case: CSD-147 keyset=failed @CSD-083(mode=agent)
    @Test
    fun a_look_into_a_folder_says_what_is_there_for_that_folder_only_and_loads_nothing() = onBoth {
        vm.edit { it.copy(useHardwareOrStoredIdentity = true) }
        newId(traces = false)
        assertFalse(drawn(SetupTags.INSPECT), "$mode: no folder, nothing to look into")

        keyset = { null }
        type(SetupTags.IMPORT_DIR, "/media/usb")
        press(SetupTags.INSPECT)
        assertEquals(english("mobile.setup_hw_inspect_failed"), text(SetupTags.KEYSET), "$mode: the look got no answer")

        keyset = { KeysetInspection(dir = it, importable = false) }
        press(SetupTags.INSPECT)
        assertEquals(english("mobile.setup_hw_inspect_not_importable"), text(SetupTags.KEYSET), "$mode: nothing there to load")

        keyset = { KeysetInspection(dir = it, importable = true, alias = "ada") }
        press(SetupTags.INSPECT)
        assertEquals(english("mobile.setup_hw_inspect_ok", mapOf("name" to "ada")), text(SetupTags.KEYSET), "$mode: whose CIRIS ID it is")

        // Another folder: what was said is about the first one, and so is an answer that comes in late.
        val late = CompletableDeferred<KeysetInspection?>()
        keyset = { late.await() }
        press(SetupTags.INSPECT)
        assertNull(text(SetupTags.KEYSET), "$mode: while it looks, nothing is said to be there")
        assertFalse(pressable(SetupTags.INSPECT), "$mode: one look at a time")
        type(SetupTags.IMPORT_DIR, "/media/other")
        assertFalse(drawn(SetupTags.KEYSET), "$mode: nothing is said about a folder nobody looked into")
        late.complete(KeysetInspection(dir = "/media/usb", importable = true, alias = "ada"))
        frames()
        assertFalse(drawn(SetupTags.KEYSET), "$mode: a late answer about the first folder is not said of this one")
        assertTrue(pressable(SetupTags.INSPECT), "$mode: this one can be looked into")

        assertEquals(emptyList(), sent, "$mode: looking loads nothing")
        apply()
        landed("loaded from the folder", steps())
        assertEquals(listOf("import", "claim"), sent.take(2), "$mode: Apply loads that CIRIS ID and makes no new one")
        assertFalse(drawn(SetupTags.IMPORT_DIR) || drawn(SetupTags.KEYSET), "$mode: the folder is not asked for after Apply")
    }

    private companion object {
        const val OWNED = "card_setup_review_owned"
        /** The request is with the other device, and this device holds the pickup for its session. */
        val DIALLING = AddDeviceProgress(state = "dialling", person = "ada-v1", sessionPickup = "pickup")
        val DENIED = AddDeviceProgress(state = "denied", reasonId = "add_device.denied")
        const val LINK = "link:google:id_token"
    }
}
