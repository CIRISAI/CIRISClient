package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.PageOnNode.Companion.english
import ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel
import ai.ciris.mobile.shared.viewmodels.GroupNode
import ai.ciris.mobile.shared.viewmodels.GroupNode.Companion.ID
import ai.ciris.mobile.shared.viewmodels.GroupNode.Says
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **One group's page, drawn over a node** (CSD-103, and the inviter's half of CSD-106). The page asks for the one group it
 * was opened for and says what the node said: who is in it, whether the person is in it at all, and what each act came to.
 */
class GroupPageDrawnTest {
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        PersonNames.forgetAll()
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        PersonNames.forgetAll()
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun GroupNode.viewModel(tier: String = "community") = CommunitiesViewModel(CIRISApiClient(url), tier) { url }.also { made += it }

    /** The page of the group [ID] over [node], once the group's read has come to [state] and all that follows it is drawn. */
    private fun onPage(
        node: GroupNode = GroupNode(), state: String = "populated", moderation: ((String) -> Unit)? = null, height: Int = 6000, test: PageOnNode.(GroupNode) -> Unit,
    ) = node.use {
        val vm = node.viewModel()
        PageOnNode(height = height) { CommunityRosterScreen(vm, ID, moderation) }.use { page ->
            page.state(GROUP_STATE, state)
            if (state != "loading") page.settled(node)
            page.test(node)
        }
    }

    /** Open the add control, pick the contact [key] and press its button. */
    private fun PageOnNode.ask(key: String = "cy") {
        press(ADD_OPEN)
        press("row_community_add_contact_$key")
        press("btn_community_add_member_submit")
    }

    /** Whoever's yes can't be used any more is invited again from their own row, behind the same question, and is offered by the picker too. */
    @Test
    fun whoeverHadAcceptedIsInvitedAgainFromTheirRow() {
        fun sent(state: String, lapsed: String) = """{"community_id":"$ID","invites":[{"proposal_id":"p-cy","invitee_key_id":"cy","proposer_key_id":"ada","state":"$state","expires_at":"2030-01-01T00:00:00Z"$lapsed}]}"""
        for (state in listOf("pending", "expired")) onPage(GroupNode().also { it[GroupNode.INVITES] = Says(body = sent(state, ""","accepted_lapsed":true""")) }) { node ->
            until("their row") { drawn("btn_invitation_again_p_cy") }
            press("btn_invitation_again_p_cy"); assertEquals(0, node.asked(GroupNode.INVITE), "asked first")
            node[GroupNode.INVITES] = Says(body = sent("pending", ""","accepted_lapsed":false"""))
            press("btn_community_invite_confirm")
            until("sent") { node.asked(GroupNode.INVITE) == 1 && !drawn("btn_invitation_again_p_cy") }
            assertTrue("\"cy\"" in node.sent(GroupNode.INVITE).single(), "${node.sent(GroupNode.INVITE)}")
        }
        // Accepted, and nothing beside it that says this app couldn't bring them in: the members' part has its own row.
        onPage(GroupNode().also { it[GroupNode.INVITES] = Says(body = sent("accepted", "")) }) {
            until("their row") { drawn("row_layer_family_pending.p_cy") }
            assertTrue(words().any { "Accepted: waiting to be let in" in it }); assertFalse(words().any { "can't start that yet" in it }, "${words()}")
        }
        // An older server's answer has no such member: nobody is said to have accepted.
        onPage(GroupNode().also { it[GroupNode.INVITES] = Says(body = sent("pending", "")) }) { until("their row") { drawn("row_layer_family_pending.p_cy") }; assertFalse(drawn("btn_invitation_again_p_cy")) }
    }

    // ── The page and its one read ────────────────────────────────────────────────────────────────

    // csd-case: CSD-103 group=ok
    // csd-case: CSD-103 group.kind=shown
    // csd-case: CSD-103 invites=ok
    // csd-case: CSD-106 roster=ok
    // csd-case: CSD-106 roster.kind=listed
    @Test
    fun itAsksForTheOneGroupItWasOpenedForAndDrawsItsPeople() {
        val node = GroupNode()
        val answer = CountDownLatch(1)
        node[GroupNode.GROUP] = Says(body = GroupNode.group(), until = answer)
        val opened = mutableListOf<String>()
        onPage(node, state = "loading", moderation = { opened += it }) {
            assertTrue(drawn("community_roster_loading"), "the read that is out is said: ${tags()}")
            assertFalse(drawn("community_roster_list"), "nothing of the group before the node has answered")
            answer.countDown()
            state(GROUP_STATE, "populated")
            assertFalse(drawn("community_roster_loading"))

            // Who is in it, each named by the person behind their key in the room; a key only where no name tells them apart.
            assertEquals("Ada", words(member("room-me")).first())
            assertEquals("Bo", words(member("room-bo")).first())
            val someone = words(member("room-someone-7f3a"))
            assertEquals(english("mobile.person_unnamed_title"), someone.first())
            assertTrue(someone.any { it.startsWith("room-someone-7f3") }, "someone unnamed is told apart by the key: $someone")
            assertFalse(words(member("room-bo")).any { "room-bo" in it }, "a named person shows no key: ${words(member("room-bo"))}")
            assertFalse(drawn(remove("room-me")), "nobody removes themselves: leaving is another act")
            assertTrue(pressable(remove("room-bo")) && pressable(remove("room-someone-7f3a")))

            // Its invitations. A node of this edition keeps no list of what a group sent, and the page says that much.
            state(InviteTags.ROSTER_STATE, "empty")
            says(InviteTags.ROSTER_EMPTY, "mobile.invites_roster_not_listed")
            assertFalse(english("mobile.invites_roster_none") in words(), "an empty list here is no answer to who is invited")

            // The group itself stands on the same page, with the way to its moderation and the way out.
            assertEquals("Allotment", text(CommunityTags.DETAIL_NAME))
            assertEquals("3", words(CommunityTags.DETAIL_COUNT).last())
            assertEquals("Ada", words(CommunityTags.moderatorRow("room-me")).first(), "who moderates is named by the person, as the members are")
            says("txt_community_removal_voices", "mobile.community_removal_voices_needed", mapOf("n" to "2"))
            // Nothing else can be changed about it on this edition, which is said once in the place of the doors.
            says("txt_community_governed_pending", "mobile.community_governed_pending")
            assertFalse(drawn(CommunityTags.DISSOLVE) || drawn(CommunityTags.COSIGN) || drawn(CommunityTags.roleEdit("room-bo")))
            press(CommunityTags.OPEN_MODERATION)
            assertEquals(listOf(ID), opened)
            assertTrue(pressable(CommunityTags.LEAVE))
            assertFalse(drawn(CommunityTags.DETAIL_CLOSE), "the page is this group's and has nothing to close back to")
            untilAsked(node, GroupNode.HELD, 1)
            assertEquals(0, node.asked(GroupNode.ROOMS), "the page of one group needs no list of all of them: ${node.log.map { it.call }}")
            assertEquals(1, node.asked(GroupNode.GROUP))
        }
    }

    /** Between two people no removal can ever be decided: the page says that, and no number of voices. */
    @Test
    fun aGroupTooSmallToRemoveAnybodySaysSo() {
        val node = GroupNode()
        node[GroupNode.GROUP] = Says(body = GroupNode.group(GroupNode.ME, GroupNode.BO, needs = null))
        onPage(node) { says("txt_community_removal_voices", "mobile.community_removal_cannot_conclude") }
    }

    @Test
    fun refreshAsksTheSameAgainAndKeepsNothingMeanwhile() = onPage { node ->
        val answer = CountDownLatch(1)
        node[GroupNode.GROUP] = Says(body = GroupNode.group(GroupNode.ME), until = answer)
        press("btn_community_roster_refresh")
        state(GROUP_STATE, "loading")
        assertFalse(drawn(member("room-bo")), "what was read before is no answer to this ask")
        answer.countDown()
        state(GROUP_STATE, "populated")
        assertTrue(drawn(member("room-me")) && !drawn(member("room-bo")), "the group as it is now: ${tags()}")
        assertEquals(2, node.asked(GroupNode.CONTACTS), "the names are read again with it")
    }

    /** The group is here before the device has said what it can do: what stands under the group is read once, and by the right doors. */
    @Test
    fun whatStandsUnderTheGroupWaitsForTheEditionAndIsReadOnce() {
        val said = CountDownLatch(1)
        val node = GroupNode()
        node["GET /v1/federation/conformance"] = Says(body = """{"edition":2}""", until = said)
        node.use {
            PageOnNode(height = 6000) { CommunityRosterScreen(node.viewModel(), ID) }.use { page ->
                page.state(GROUP_STATE, "populated")
                page.stays("nothing is asked by a guess") { node.asked(GroupNode.INVITES) == 0 && node.asked(GroupNode.HELD) == 0 }
                said.countDown()
                page.until("they are read") { node.asked(GroupNode.HELD) == 1 && node.asked(GroupNode.INVITES) == 1 }
                page.stays("once") { node.asked(GroupNode.HELD) == 1 && node.asked(GroupNode.INVITES) == 1 }
            }
        }
    }

    /** A quick node answers Refresh before the page has drawn that it is asking: what stands under the group is read again all the same. */
    @Test
    fun refreshReadsTheInvitationsAgainHoweverQuickTheNodeIs() = onPage { node ->
        assertEquals(listOf(1, 1), listOf(node.asked(GroupNode.INVITES), node.asked(GroupNode.HELD)))
        node[GroupNode.HELD] = Says(body = GroupNode.held(GroupNode.heldRow("row-7", "widening", "room-cy", listOf("room-bo"))))
        pressAnsweredAtOnce("btn_community_roster_refresh", node)
        until("who waits is drawn") { drawn(APPROVE) }
        assertEquals(2, node.asked(GroupNode.INVITES))
    }

    /** The answer to an act stands where it can be seen, also where the act was pressed at the end of a long page. */
    @Test
    fun whatAnActCameToIsInViewWhereverThePageStands() {
        val many = (1..12).map { GroupNode.member("room-$it", "p$it", "Person $it") }
        val node = GroupNode()
        node[GroupNode.GROUP] = Says(body = GroupNode.group(GroupNode.ME, *many.toTypedArray()))
        node[GroupNode.LEAVE] = GroupNode.no(503, "community.undecided", "not decided yet")
        onPage(node, height = 640) {
            scrollDown()
            assertTrue(inView(CommunityTags.LEAVE), "the way out is at the end of the page")
            assertFalse(inView("btn_community_roster_refresh"), "and the top of it out of view")
            press(CommunityTags.LEAVE)
            until("it is said") { drawn(CommunityTags.WRITE_UNKNOWN) || drawn(CommunityTags.REFUSAL) }
            assertTrue(inView(CommunityTags.WRITE_UNKNOWN) || inView(CommunityTags.REFUSAL), "said out of view")
            assertFalse(inView("btn_community_roster_refresh"), "and the page didn't jump to its top")
        }
    }

    /**
     * A 0.5 node takes a removal of oneself for leaving, and names the reader's own row with the invitations, or not at all:
     * then its owner's key is asked for. Until it is known whose row is whose, none offers Remove.
     */
    @Test
    fun aNodeThatNamesNoRowOffersNoRemoveUntilItIsKnownWhoReads() {
        val people = GroupNode.olderGroup(GroupNode.member("ada", role = "founder"), GroupNode.member("bo"))
        val answers = mapOf(
            "it says who reads" to Says(body = """{"viewer_key_id":"ada","invites":[]}"""),
            "it doesn't" to Says(body = """{"invites":[]}"""),
            "it has no invitations" to Says(404),
            "it broke" to Says(503),
        )
        for ((case, says) in answers) {
            val answer = CountDownLatch(1)
            val node = GroupNode(edition = 1)
            node[GroupNode.GROUP] = Says(body = people)
            node[GroupNode.INVITES] = Says(says.status, says.body, until = answer)
            node.use {
                val vm = node.viewModel()
                PageOnNode { CommunityRosterScreen(vm, ID) }.use { page ->
                    page.state(GROUP_STATE, "populated")
                    page.until("the invitations are asked for") { node.asked(GroupNode.INVITES) >= 1 }
                    page.stays("$case: a Remove nobody can judge yet", ms = 120) { !page.drawn(remove("ada")) && !page.drawn(remove("bo")) }
                    answer.countDown()
                    page.until("$case: the others can be removed") { page.drawn(remove("bo")) }
                    page.stays("$case: and never oneself", ms = 60) { !page.drawn(remove("ada")) }
                }
            }
        }
    }

    // csd-case: CSD-103 group.kind=gone
    @Test
    fun aGroupThePersonIsNotInSaysWhichOfTheThreeItIs() {
        for (id in listOf("community.left", "community.removed", "community.not_found")) {
            val node = GroupNode()
            node[GroupNode.GROUP] = GroupNode.no(404, id)
            onPage(node, state = "gone") {
                says("community_roster_empty", id)
                assertFalse(drawn("community_roster_list") || drawn("community_roster_error"), "$id: ${tags()}")
                assertFalse(drawn(ADD_OPEN) || drawn(CommunityTags.LEAVE), "$id: nothing can be done to it")
                assertEquals(0, node.asked(GroupNode.INVITES), "$id: nothing more is asked about it")
            }
        }
    }

    // csd-case: CSD-103 group.kind=refused
    @Test
    fun aRefusedReadSaysWhyInTheIdsOwnWords() {
        val node = GroupNode()
        node[GroupNode.GROUP] = GroupNode.no(403, "community.delegation_denied", "this session may not read the chat")
        onPage(node, state = "refused") {
            assertEquals(english("community.delegation_denied"), said("community_roster_error").first())
            assertFalse(drawn("community_roster_list") || drawn("community_roster_empty"))
        }
    }

    // csd-case: CSD-103 group=failed
    @Test
    fun aReadThatFailedIsNeverANoOrAGroupThatIsntThere() {
        val answers = mapOf(
            "it broke and says what" to GroupNode.no(503, "chat.store_unavailable", "store closed"),
            "it broke" to Says(500),
            "a bare 404" to Says(404),
            "no answer" to Says(cut = true),
        )
        for ((case, says) in answers) {
            val node = GroupNode()
            node[GroupNode.GROUP] = says
            onPage(node, state = "error") {
                val why = if (case == "it broke and says what") "mobile.community_list_store_unavailable" else "mobile.state_read_failed"
                assertEquals(english(why), said("community_roster_error").first(), case)
                assertFalse(drawn("community_roster_empty") || drawn("community_roster_not_on_this_node"), "$case: ${tags()}")
                // Refresh is the way on.
                node[GroupNode.GROUP] = Says(body = GroupNode.group())
                press("btn_community_roster_refresh")
                state(GROUP_STATE, "populated")
            }
        }
    }

    /** They accepted and the group is still seating them: it says so, and asks again by itself after the node's time. */
    @Test
    fun whileThePersonIsSeatedItAsksAgainAndItsSentenceStays() {
        val node = GroupNode()
        node[GroupNode.GROUP] = GroupNode.no(409, CommunitiesViewModel.SEATING, retryAfter = 1)
        onPage(node, state = "refused") {
            says("community_roster_error", CommunitiesViewModel.SEATING)
            var flickered = false
            until("it asked again by itself") { if (text(GROUP_STATE) != "refused") flickered = true; node.asked(GroupNode.GROUP) >= 3 }
            assertFalse(flickered, "the sentence stays while it asks")
            node[GroupNode.GROUP] = Says(body = GroupNode.group())
            state(GROUP_STATE, "populated")
            val asked = node.asked(GroupNode.GROUP)
            stays("a group that is here is not asked for over and over", ms = 1300) { node.asked(GroupNode.GROUP) == asked }
        }
    }

    /** The page is for one group: another one opened in its place starts from nothing. */
    @Test
    fun anotherGroupInItsPlaceIsAskedForAndTheFirstLeavesNothing() = GroupNode().use { node ->
        val other = "b2c3d4e5f6071829"
        val answer = CountDownLatch(1)
        node["GET /v1/communities/$other"] = Says(body = GroupNode.group(GroupNode.ME, GroupNode.member("room-di", "di", "Di"), id = other, name = "Choir"), until = answer)
        node[GroupNode.remove("room-bo")] = GroupNode.no(404, "community.not_a_member", "room-bo")
        val vm = node.viewModel()
        var group by mutableStateOf(ID)
        PageOnNode { CommunityRosterScreen(vm, group) }.use { page ->
            page.state(GROUP_STATE, "populated")
            page.press(remove("room-bo"))
            page.confirm("community_remove")
            page.until("the refusal is said") { page.drawn(CommunityTags.REFUSAL) }
            group = other
            page.state(GROUP_STATE, "loading")
            assertFalse(page.drawn(CommunityTags.REFUSAL), "what the first group's node refused is nothing of this one")
            assertFalse(page.drawn(member("room-bo")))
            answer.countDown()
            page.state(GROUP_STATE, "populated")
            assertEquals("Di", page.words("row_community_member_${other}_room-di").first())
        }
    }

    // ── Its people ───────────────────────────────────────────────────────────────────────────────

    /** A removal the node holds: said on the person's row with who signed and how many must, and not offered again. */
    @Test
    fun aHeldRemovalIsSaidOnTheRowAndNotStartedAgain() {
        val node = GroupNode()
        node[GroupNode.HELD] = Says(body = GroupNode.held(GroupNode.heldRow("row-1", "removal", "room-bo", listOf("room-me"), voiced = true, mayVoice = false)))
        onPage(node) {
            val row = "${ID}_room-bo"
            says("txt_community_roster_member_removal.$row", "mobile.community_member_removal_waiting")
            says("txt_community_roster_member_removal_voices.$row", "mobile.accord_halt_signers", mapOf("signers" to "Ada"))
            says("txt_community_roster_member_removal_needed.$row", "mobile.community_removal_voices_needed", mapOf("n" to "2"))
            says("txt_community_roster_member_removal_others.$row", "mobile.community_member_removal_others")
            assertFalse(drawn(remove("room-bo")), "it waits already")
            assertTrue(drawn(remove("room-someone-7f3a")), "nobody else is meant")
        }
    }

    // csd-case: CSD-103 remove=done
    // csd-case: CSD-103 result=applied
    @Test
    fun aRemovalAsksFirstAndSaysItIsMade() = onPage { node ->
        press(remove("room-bo"))
        PageOnNode.assertFacts(
            listOf("Allotment", english("mobile.community_confirm_remove_what"), english("mobile.community_confirm_signs_governed", mapOf("rule" to "majority"))),
            this, "community_remove",
        )
        assertEquals(english("mobile.community_confirm_remove_title", mapOf("who" to "Bo")), text("sheet_community_remove"))
        assertEquals(emptyList(), node.writes, "nothing is sent before the yes")
        node[GroupNode.remove("room-bo")] = Says(body = GroupNode.removed("room-bo"), then = { node[GroupNode.GROUP] = Says(body = GroupNode.group(GroupNode.ME, GroupNode.SOMEONE)) })
        confirm("community_remove")
        says(CommunityTags.APPLIED, "households.notice_removed")
        until("the group is read again") { !drawn(member("room-bo")) }
        assertTrue(drawn(member("room-someone-7f3a")))
        assertEquals(listOf(GroupNode.remove("room-bo")), node.writes)
        assertFalse(drawn("sheet_community_remove"))
    }

    // csd-case: CSD-103 remove=refused
    // csd-case: CSD-103 result=refused
    @Test
    fun aRefusedRemovalSaysWhyAndTheRowStays() = onPage { node ->
        node[GroupNode.remove("room-bo")] = GroupNode.no(404, "community.not_a_member", "room-bo")
        press(remove("room-bo"))
        confirm("community_remove")
        until("the refusal is said") { drawn(CommunityTags.REFUSAL) }
        assertEquals(listOf(english("community.not_a_member")), said(CommunityTags.REFUSAL), "the sentence alone: what the node sends with it is the person's key")
        assertTrue(drawn(member("room-bo")))
        assertFalse(drawn(CommunityTags.APPLIED) || drawn(CommunityTags.WRITE_UNKNOWN))
        settled(node)
        assertEquals(1, node.asked(GroupNode.GROUP), "a no changed nothing: nothing is read again")
    }

    /** One act at a time: while the node still thinks about one, no other can be started and take its answer for its own. */
    @Test
    fun nothingElseIsStartedWhileAnActIsOut() = onPage { node ->
        val answer = CountDownLatch(1)
        node[GroupNode.remove("room-bo")] = Says(body = GroupNode.removed("room-bo"), until = answer)
        press(remove("room-bo"))
        confirm("community_remove")
        untilAsked(node, GroupNode.remove("room-bo"), 1)
        until("the sheet is gone") { !drawn("sheet_community_remove") }
        assertFalse(pressable(remove("room-someone-7f3a")) || pressable(remove("room-bo")) || pressable(CommunityTags.LEAVE), "the first one is still out")
        answer.countDown()
        until("and then they take a press again") { pressable(remove("room-someone-7f3a")) && pressable(CommunityTags.LEAVE) }
    }

    // csd-case: CSD-103 remove=failed
    // csd-case: CSD-103 result=failed
    @Test
    fun aRemovalWithNoAnswerIsNotKnownAndTheGroupIsReadAgain() {
        for (says in listOf(Says(cut = true), GroupNode.no(503, "chat.store_unavailable"))) onPage { node ->
            node[GroupNode.remove("room-bo")] = says
            press(remove("room-bo"))
            confirm("community_remove")
            says(CommunityTags.WRITE_UNKNOWN, "mobile.community_write_unknown")
            assertFalse(drawn(CommunityTags.REFUSAL) || drawn(CommunityTags.APPLIED), "no answer is neither a no nor a yes")
            untilAsked(node, GroupNode.GROUP, 2)
            assertEquals("populated", text(GROUP_STATE), "what is drawn stays while it is")
        }
    }

    /** The node holds a removal until enough members have signed: it isn't made, and nothing here is to be signed. */
    @Test
    fun aRemovalTheNodeHoldsIsNotSaidToBeMade() = onPage { node ->
        // The node says no more than that: who signed and how many must stands in the group's list of what waits.
        node[GroupNode.remove("room-bo")] = Says(409, """{"error":"removal row-1 of room-bo is not counted yet","reason_id":"community.quorum_pending"}""", then = {
            node[GroupNode.HELD] = Says(body = GroupNode.held(GroupNode.heldRow("row-1", "removal", "room-bo", listOf("room-me"), voiced = true, mayVoice = false)))
        })
        press(remove("room-bo"))
        confirm("community_remove")
        says("txt_community_removal_held", "mobile.community_removal_held")
        until("the row says that it waits") { drawn("txt_community_roster_member_removal.${ID}_room-bo") }
        assertFalse(drawn(CommunityTags.APPLIED) || drawn(CommunityTags.REFUSAL), "${tags()}")
        assertFalse(english("mobile.community_detail_pending_note") in words(), "there is nothing below to sign: the node holds it")
        assertTrue(drawn(member("room-bo")), "they are still in the group")
        // Somebody else signs it: the next look at the page finds them gone, and nothing waiting.
        node[GroupNode.HELD] = Says(body = GroupNode.held())
        node[GroupNode.GROUP] = Says(body = GroupNode.group(GroupNode.ME, GroupNode.SOMEONE))
        press("btn_community_roster_refresh")
        until("nothing is said to wait any more") { !drawn("txt_community_removal_held") && !drawn(member("room-bo")) && drawn(member("room-me")) }
    }

    // ── Inviting ─────────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-103 result=invited
    @Test
    fun anInvitationAsksOverTheOpenControlWhichClosesWithTheAnswer() = onPage { node ->
        val answer = CountDownLatch(1)
        node[GroupNode.INVITE] = Says(202, GroupNode.invited("cy"), until = answer)
        ask("cy")
        assertTrue(english("mobile.invites_community_add_body_contact") in words(), "only a contact can be invited here: ${words()}")
        PageOnNode.assertFacts(
            listOf(
                "Allotment",
                english("mobile.invites_community_invite_what") + " " + english("mobile.invites_community_invite_reads"),
                english("mobile.invites_community_signs", mapOf("rule" to "majority")),
            ),
            this, "community_invite",
        )
        assertTrue(drawn("input_community_add_member"), "the control stays open under its sheet")
        assertEquals(emptyList(), node.writes)
        confirm("community_invite")
        untilAsked(node, GroupNode.INVITE, 1)
        assertTrue(node.sent(GroupNode.INVITE).single().contains(""""key_id":"cy""""), "${node.sent(GroupNode.INVITE)}")
        stays("the control closed before the node had answered", ms = 150) { drawn("input_community_add_member") && !drawn("sheet_community_invite") }
        answer.countDown()
        until("it is said") { drawn("txt_community_roster_invited") }
        // The node says how long it carries an invitation: told with that time, never with a lifetime of the app's own.
        val until = Regex.fromLiteral("{time}").replace(FirstRunKit.english.getString("mobile.invites_notice_invited_until"), """\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d""")
        assertTrue(Regex(until).matches(text("txt_community_roster_invited").orEmpty()), "${text("txt_community_roster_invited")}")
        until("the control closed with the answer") { !drawn("input_community_add_member") && drawn(ADD_OPEN) }
        assertFalse(drawn(member("cy")), "somebody invited is no member yet")
    }

    /** A node that names no time has none told for it. */
    @Test
    fun anInvitationWithoutATimeIsToldWithoutOne() = onPage { node ->
        node[GroupNode.INVITE] = Says(202, GroupNode.invited("cy").replace(""","expires_at":"2026-12-25T10:00:00Z"""", ""))
        ask("cy")
        confirm("community_invite")
        says("txt_community_roster_invited", "mobile.invites_notice_invited")
    }

    // csd-case: CSD-103 invite=refused
    @Test
    fun aRefusedInvitationSaysWhyAndTheControlCloses() = onPage { node ->
        node[GroupNode.INVITE] = GroupNode.no(403, "community.not_a_contact")
        ask("cy")
        confirm("community_invite")
        says(CommunityTags.REFUSAL, "community.not_a_contact")
        until("the control closes") { drawn(ADD_OPEN) }
        assertFalse(drawn("txt_community_roster_invited"), "a no is no invitation")
    }

    // csd-case: CSD-103 invite=failed
    @Test
    fun anInvitationWithNoAnswerIsNotKnownAndTheInvitationsAreReadAgain() = onPage { node ->
        state(InviteTags.ROSTER_STATE, "empty")
        val before = node.asked(GroupNode.INVITES)
        node[GroupNode.INVITE] = Says(cut = true)
        ask("cy")
        confirm("community_invite")
        says(CommunityTags.WRITE_UNKNOWN, "mobile.community_write_unknown")
        until("the invitations are read again") { node.asked(GroupNode.INVITES) > before }
        until("the control closes") { drawn(ADD_OPEN) }
        assertFalse(drawn("txt_community_roster_invited") || drawn(CommunityTags.REFUSAL))
    }

    /** The control given up while the node still thinks, and opened again for somebody else, is the next act: it stays. */
    @Test
    fun anAnswerThatComesLateLeavesTheNextPersonsControlAlone() = onPage { node ->
        node[GroupNode.CONTACTS] = Says(body = GroupNode.contacts("cy" to "Cy", "di" to "Di"))
        press("btn_community_roster_refresh")
        state(GROUP_STATE, "populated")
        val answer = CountDownLatch(1)
        node[GroupNode.INVITE] = Says(202, GroupNode.invited("cy"), until = answer)
        ask("cy")
        confirm("community_invite")
        untilAsked(node, GroupNode.INVITE, 1)
        press("btn_community_add_member_cancel")
        press(ADD_OPEN)
        press("row_community_add_contact_di")
        answer.countDown()
        until("the answer is said") { drawn("txt_community_roster_invited") }
        stays("the answer about Cy closed the control opened for Di") {
            english("mobile.community_add_selected") in words("row_community_add_contact_di") && drawn("btn_community_add_member_submit")
        }
    }

    /** One outcome at a time: what the last act came to goes when the next one starts. */
    @Test
    fun theNextActTakesTheLastOnesOutcomeAway() = onPage { node ->
        node[GroupNode.INVITE] = Says(202, GroupNode.invited("cy"))
        ask("cy")
        confirm("community_invite")
        until("the invitation is said") { drawn("txt_community_roster_invited") }
        node[GroupNode.remove("room-bo")] = GroupNode.no(404, "community.not_a_member", "room-bo")
        press(remove("room-bo"))
        confirm("community_remove")
        until("the refusal is said") { drawn(CommunityTags.REFUSAL) }
        assertFalse(drawn("txt_community_roster_invited"), "an invitation sent before is not what this act came to")
        press(ADD_OPEN)
        assertFalse(drawn(CommunityTags.REFUSAL), "and opening the control starts over")
    }

    // csd-case: CSD-106 roster.kind=not_mounted
    @Test
    fun aNodeWithoutInvitationsAddsDirectly() {
        val node = GroupNode(edition = 1)
        node[GroupNode.GROUP] = Says(body = GroupNode.olderGroup(GroupNode.member("ada", role = "founder"), GroupNode.member("bo")))
        node[GroupNode.INVITES] = Says(404)
        onPage(node) {
            state(InviteTags.ROSTER_STATE, "not_on_this_node")
            says(InviteTags.ROSTER_NOT_ON_THIS_NODE, "mobile.invites_not_on_this_node")
            node[GroupNode.ADD] = Says(body = """{"community_id":"$ID","op":"add","key_id":"cy"}""")
            ask("cy")
            says(CommunityTags.APPLIED, "mobile.invites_notice_seated")
            assertEquals(listOf(GroupNode.ADD), node.writes)
        }
    }

    // csd-case: CSD-103 invites=failed
    // csd-case: CSD-106 roster=failed
    // csd-case: CSD-106 roster.kind=refused
    @Test
    fun invitationsThatCouldNotBeReadAreNeverNone() {
        for ((says, word) in listOf(Says(503) to "error", Says(cut = true) to "error", GroupNode.NOT_THE_OWNER to "refused")) {
            val node = GroupNode()
            node[GroupNode.INVITES] = says
            onPage(node) {
                state(InviteTags.ROSTER_STATE, word)
                assertEquals(english("mobile.invites_roster_read_failed"), said(InviteTags.ROSTER_INVITES_ERROR).first())
                if (word == "refused") assertTrue(english("auth.owner_gate.not_owner") in words(InviteTags.ROSTER_INVITES_ERROR), "${words(InviteTags.ROSTER_INVITES_ERROR)}")
                assertFalse(drawn(InviteTags.ROSTER_EMPTY), "it isn't known that nobody is invited")
                assertTrue(pressable(ADD_OPEN), "inviting goes on: the node says no for itself")
            }
        }
    }

    /** The line that says a block is being read waits a moment, so that a quick answer doesn't make the page jump. */
    @Test
    fun invitationsBeingReadSaySoOnlyAfterAMoment() {
        val node = GroupNode()
        val answer = CountDownLatch(1)
        node[GroupNode.INVITES] = Says(body = """{"invites":[]}""", until = answer)
        node.use {
            val vm = node.viewModel()
            PageOnNode { CommunityRosterScreen(vm, ID) }.use { page ->
                var atOnce: Boolean? = null
                page.until("the invitations are being read") {
                    (page.text(InviteTags.ROSTER_STATE) == "loading").also { if (it && atOnce == null) atOnce = page.drawn(InviteTags.ROSTER_LOADING) }
                }
                assertEquals(false, atOnce, "the line came with the ask")
                page.until("a read that takes long is said") { page.drawn(InviteTags.ROSTER_LOADING) }
                answer.countDown()
                page.until("and goes with the answer") { page.text(InviteTags.ROSTER_STATE) == "empty" && !page.drawn(InviteTags.ROSTER_LOADING) }
            }
        }
    }

    // ── Who accepted, and who has to agree ───────────────────────────────────────────────────────

    private fun waiting() = GroupNode().also {
        it[GroupNode.HELD] = Says(body = GroupNode.held(GroupNode.heldRow("row-7", "widening", "room-cy", listOf("room-bo"))))
    }

    // csd-case: CSD-106 seats=ok
    // csd-case: CSD-106 seats.kind=listed
    // csd-case: CSD-106 approve_seat=done
    @Test
    fun someoneWhoAcceptedIsLetInBehindItsOwnQuestion() = onPage(waiting()) { node ->
        press(APPROVE)
        // They invite nobody: they join. Two people without a name here are told apart by the key, as on their rows.
        assertEquals(listOf("mobile.invites_confirm_joins", "mobile.community_confirm_who", "mobile.community_confirm_what").map { english(it).uppercase() }, labels(InviteTags.CONFIRM_SEAT))
        PageOnNode.assertFacts(
            listOf(english("mobile.person_unnamed_title") + " · room-cy", "Allotment", english("mobile.invites_seat_confirm_means")), this, InviteTags.CONFIRM_SEAT,
        )
        assertEquals(emptyList(), node.writes)
        node[VOICE] = Says(body = """{"community_id":"$ID","attestation_id":"row-7","leaf":"widening","concluded":true,"voices":["room-bo","room-me"]}""", then = {
            node[GroupNode.HELD] = Says(body = GroupNode.held())
            node[GroupNode.GROUP] = Says(body = GroupNode.group(GroupNode.ME, GroupNode.BO, GroupNode.SOMEONE, GroupNode.member("room-cy", "cy", "Cy")))
        })
        confirm(InviteTags.CONFIRM_SEAT)
        says("txt_community_roster_invited", "mobile.invites_notice_seated")
        until("they are in the group") { drawn(member("room-cy")) }
        until("and no longer waiting") { !drawn(APPROVE) && !drawn(InviteTags.pending("row-7")) }
        assertEquals(listOf(VOICE), node.writes)
    }

    /** A voice that isn't the last one lets nobody in: it is said as that, and the row waits for the others. */
    @Test
    fun aVoiceThatIsNotTheLastOneIsNoSeat() = onPage(waiting()) { node ->
        node[VOICE] = Says(body = """{"community_id":"$ID","attestation_id":"row-7","leaf":"widening","concluded":false,"voices":["room-bo","room-me"]}""", then = {
            node[GroupNode.HELD] = Says(body = GroupNode.held(GroupNode.heldRow("row-7", "widening", "room-cy", listOf("room-bo", "room-me"), voiced = true, mayVoice = false)))
        })
        press(APPROVE)
        confirm(InviteTags.CONFIRM_SEAT)
        says("txt_community_roster_invited", "mobile.invites_notice_seat_awaiting")
        says(InviteTags.seatApproved("row-7"), "mobile.invites_seat_approved")
        assertFalse(drawn(APPROVE), "a voice is given once")
        assertFalse(drawn(member("room-cy")))
    }

    // csd-case: CSD-106 approve_seat=refused
    @Test
    fun aRefusedVoiceSaysWhyAndTheRowsAreReadAgain() = onPage(waiting()) { node ->
        node[VOICE] = GroupNode.no(409, "community.already_voiced", "row-7 already holds the voice of room-me")
        press(APPROVE)
        confirm(InviteTags.CONFIRM_SEAT)
        says(CommunityTags.REFUSAL, "community.already_voiced")
        until("what waits is read again") { node.asked(GroupNode.HELD) == 2 && drawn(APPROVE) }
    }

    /** A removal's `community.not_a_member` is about the person it names; a voice's is about the reader, whom the group took out meanwhile. */
    @Test
    fun aVoiceOfSomebodyNoLongerInTheGroupSaysThatOfThem() = onPage(waiting()) { node ->
        node[VOICE] = GroupNode.no(404, "community.not_a_member", "you hold no seated key in room $ID on this node")
        press(APPROVE)
        confirm(InviteTags.CONFIRM_SEAT)
        until("the refusal is said") { drawn(CommunityTags.REFUSAL) }
        assertEquals(listOf(english("drive.not_a_member")), said(CommunityTags.REFUSAL))
    }

    // csd-case: CSD-106 approve_seat=failed
    @Test
    fun aVoiceWithNoAnswerIsNotKnownAndTheRowsAreReadAgain() = onPage(waiting()) { node ->
        node[VOICE] = Says(cut = true)
        press(APPROVE)
        confirm(InviteTags.CONFIRM_SEAT)
        says(CommunityTags.WRITE_UNKNOWN, "mobile.community_write_unknown")
        until("what waits is read again") { node.asked(GroupNode.HELD) >= 2 && drawn(APPROVE) }
    }

    // csd-case: CSD-106 seats=failed
    // csd-case: CSD-106 seats.kind=refused
    @Test
    fun whoWaitsAndCouldNotBeReadSaysSoWithAWayToAskAgain() {
        for (says in listOf(Says(503), Says(cut = true), GroupNode.no(403, "community.delegation_denied"))) {
            val node = GroupNode()
            node[GroupNode.HELD] = says
            onPage(node) {
                says(InviteTags.SEAT_READ_FAILED, "mobile.invites_seat_read_failed")
                node[GroupNode.HELD] = Says(body = GroupNode.held(GroupNode.heldRow("row-7", "widening", "room-cy", listOf("room-bo"))))
                press(InviteTags.seatReload(ID))
                until("the rows are here") { drawn(APPROVE) }
                assertFalse(drawn(InviteTags.SEAT_READ_FAILED))
            }
        }
    }

    // csd-case: CSD-106 seats.kind=not_mounted
    @Test
    fun aNodeWithoutThatListHasNobodyWaitingToShow() {
        val node = GroupNode()
        node[GroupNode.HELD] = Says(404)
        onPage(node) {
            untilAsked(node, GroupNode.HELD, 1)
            state(InviteTags.ROSTER_STATE, "empty")
            stays("a node without the list is no failed read") { !drawn(InviteTags.SEAT_READ_FAILED) && !drawn(InviteTags.seatReload(ID)) }
        }
    }

    // ── A node of the 0.5 line: its own list of invitations, a rule to meet, and a way to take one back ─────────────

    private fun older(state: String = "pending", decision: String = "", rule: String = "quorum:2/3") = GroupNode(edition = 1).also {
        it[GroupNode.GROUP] = Says(body = GroupNode.olderGroup(
            GroupNode.member("ada", role = "founder"), GroupNode.member("bo", joined = "2026-12-02T10:00:00Z"), rule = rule,
        ))
        it[GroupNode.INVITES] = Says(body = """{"community_id":"$ID","viewer_key_id":"ada","invites":[{"proposal_id":"p-cy","invitee_key_id":"cy","role":"member",
            "proposer_key_id":"ada","proposed_at":"2026-12-20T10:00:00Z","expires_at":"2027-01-03T10:00:00Z","state":"$state"}]}""")
        it[GroupNode.SEATS] = Says(body = """{"decisions":[$decision]}""")
    }

    // csd-case: CSD-106 withdraw=done
    @Test
    fun anInvitationTakenBackIsGone() = onPage(older()) { node ->
        state(InviteTags.ROSTER_STATE, "populated")
        assertEquals("Cy", words(InviteTags.pending("p-cy")).first())
        assertTrue(drawn("txt_community_roster_member_late.${ID}_bo"), "who joined later is flagged: ${tags()}")
        says(CommunityTags.LIMIT_WIDENED, "mobile.group_page_late_note")
        node[WITHDRAW] = Says(body = "{}", then = { node[GroupNode.INVITES] = Says(body = """{"viewer_key_id":"ada","invites":[]}""") })
        press(InviteTags.withdraw("p-cy"))
        confirm(InviteTags.COMMUNITY_CONFIRM_WITHDRAW)
        says("txt_community_roster_invited", "mobile.invites_notice_withdrawn")
        state(InviteTags.ROSTER_STATE, "empty")
        says(InviteTags.ROSTER_EMPTY, "mobile.invites_roster_none")
        assertEquals(listOf(WITHDRAW), node.writes)
    }

    // csd-case: CSD-106 withdraw=refused
    // csd-case: CSD-106 withdraw=failed
    @Test
    fun oneThatCouldNotBeTakenBackStaysAndSaysWhich() {
        for ((says, tag) in listOf(GroupNode.no(403, "membership.owner_session_required") to CommunityTags.REFUSAL, Says(cut = true) to CommunityTags.WRITE_UNKNOWN)) onPage(older()) { node ->
            state(InviteTags.ROSTER_STATE, "populated")
            val before = node.asked(GroupNode.INVITES)
            node[WITHDRAW] = says
            press(InviteTags.withdraw("p-cy"))
            confirm(InviteTags.COMMUNITY_CONFIRM_WITHDRAW)
            until("it is said") { drawn(tag) }
            state(InviteTags.ROSTER_STATE, "populated")
            assertEquals(if (tag == CommunityTags.REFUSAL) before else before + 1, node.asked(GroupNode.INVITES), "read again only where it isn't known")
            assertFalse(drawn("txt_community_roster_invited"))
        }
    }

    // csd-case: CSD-103 seats=failed
    @Test
    fun anOlderNodesQueueThatDidntComeSaysSoWithAWayToAskAgain() {
        val decision = """{"decision_id":"quorum_cosign:p-cy","kind":"quorum_cosign","circle":"$ID","subject":"cy","required":2,"signed":1,"my_answer":null}"""
        for (says in listOf(Says(503), Says(cut = true), GroupNode.no(403, "community.delegation_denied"))) {
            val node = older("accepted", decision)
            node[GroupNode.SEATS] = says
            onPage(node) {
                says(InviteTags.SEAT_READ_FAILED, "mobile.invites_seat_read_failed")
                assertFalse(drawn(InviteTags.seatApprove("p-cy")), "nothing is approved from a queue nobody has read")
                node[GroupNode.SEATS] = Says(body = """{"decisions":[$decision]}""")
                press(InviteTags.seatReload(ID))
                until("the queue is here") { drawn(InviteTags.seatApprove("p-cy")) }
                assertFalse(drawn(InviteTags.SEAT_READ_FAILED))
            }
        }
    }

    // csd-case: CSD-103 seats=ok
    /** The queue of a 0.5 node says who may decide and how many it takes; the page counts nothing for itself. */
    @Test
    fun anOlderNodesQueueLetsSomeoneInByItsOwnCount() {
        val decision = """{"decision_id":"quorum_cosign:p-cy","kind":"quorum_cosign","circle":"$ID","subject":"cy","required":2,"signed":1,"my_answer":%s}"""
        onPage(older("accepted", decision.format("null"))) { node ->
            press(InviteTags.seatApprove("p-cy"))
            assertEquals(english("mobile.invites_seat_confirm_means_quorum", mapOf("required" to "2")), facts(InviteTags.CONFIRM_SEAT).last())
            node["POST /v1/self/decisions/quorum_cosign:p-cy/answer"] = Says(202, """{"decision_id":"quorum_cosign:p-cy","answer":"approve","state":"awaiting_members","required":2,"signed":1}""", then = {
                node[GroupNode.SEATS] = Says(body = """{"decisions":[${decision.format("\"approve\"")}]}""")
            })
            confirm(InviteTags.CONFIRM_SEAT)
            says("txt_community_roster_invited", "mobile.invites_notice_seat_awaiting")
            until("the row says that this voice is in") { drawn(InviteTags.seatApproved("p-cy")) }
            assertFalse(drawn(InviteTags.seatApprove("p-cy")))
        }
    }

    // ── Leaving ──────────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-102 leave=done
    // csd-case: CSD-102 result=applied
    /** Leaving takes one press; what it means stands beside it first. Its own page stays, and says once that they left. */
    @Test
    fun leavingIsOnePressAndThePageSaysItOnce() = onPage { node ->
        says(CommunityTags.LEAVE_NOTE, "mobile.community_confirm_leave_what")
        assertTrue(english("mobile.community_leave_means") in words(), "a heading says what the note is about: nobody has left yet")
        node[GroupNode.LEAVE] = Says(body = GroupNode.LEFT, then = {
            node[GroupNode.GROUP] = GroupNode.no(404, CommunitiesViewModel.LEFT)
            node[GroupNode.ROOMS] = Says(body = GroupNode.rooms())
        })
        press(CommunityTags.LEAVE)
        state(GROUP_STATE, "gone")
        says("community_roster_empty", CommunitiesViewModel.LEFT)
        assertEquals(1, times(CommunitiesViewModel.LEFT), "said once: ${words()}")
        says(CommunityTags.APPLIED, "households.notice_applied")
        assertEquals(listOf(GroupNode.LEAVE), node.writes, "one press, and nothing asked in between")
        assertFalse(drawn("community_roster_list"))
    }

    /** Out of reach of the others, the leave is made here: the page doesn't say more than that. */
    @Test
    fun aLeaveTheOthersDontKnowYetSaysSo() = onPage { node ->
        node[GroupNode.LEAVE] = Says(body = GroupNode.left("left_here"), then = { node[GroupNode.GROUP] = GroupNode.no(404, CommunitiesViewModel.LEFT) })
        press(CommunityTags.LEAVE)
        state(GROUP_STATE, "gone")
        says(CommunityTags.APPLIED, "mobile.community_left_here")
    }

    /** Where the node knows nothing of the group any more, the page can't say that the person left: the line of the act does. */
    @Test
    fun aLeaveIsSaidAlsoWhereTheNodeForgotTheGroup() = onPage { node ->
        node[GroupNode.LEAVE] = Says(body = GroupNode.LEFT, then = { node[GroupNode.GROUP] = GroupNode.NOT_IN_IT })
        press(CommunityTags.LEAVE)
        state(GROUP_STATE, "gone")
        says("community_roster_empty", "community.not_found")
        says(CommunityTags.APPLIED, CommunitiesViewModel.LEFT)
    }

    /** The person's own notes are left by nobody: the page says so, and stays. */
    @Test
    fun theOwnNotesAreLeftByNobody() = onPage { node ->
        node[GroupNode.LEAVE] = Says(body = GroupNode.left("own_notes"))
        press(CommunityTags.LEAVE)
        says(CommunityTags.APPLIED, "mobile.community_own_notes")
        state(GROUP_STATE, "populated")
    }

    // csd-case: CSD-102 leave=refused
    // csd-case: CSD-102 result=refused
    @Test
    fun aRefusedLeaveSaysWhyAndTheGroupStays() = onPage { node ->
        node[GroupNode.LEAVE] = GroupNode.NOT_IN_IT
        press(CommunityTags.LEAVE)
        says(CommunityTags.REFUSAL, "community.not_found")
        settled(node)
        assertEquals("populated", text(GROUP_STATE))
        assertFalse(drawn(CommunityTags.APPLIED) || drawn(CommunityTags.WRITE_UNKNOWN), "${tags()}")
        assertEquals(1, node.asked(GroupNode.GROUP), "a no changed nothing, so nothing is read again")
    }

    // csd-case: CSD-102 leave=failed
    // csd-case: CSD-102 result=failed
    @Test
    fun aLeaveWithNoAnswerIsNotKnownAndTheGroupIsReadAgain() = onPage { node ->
        val before = node.asked(GroupNode.ROOMS)
        node[GroupNode.LEAVE] = Says(cut = true)
        press(CommunityTags.LEAVE)
        says(CommunityTags.WRITE_UNKNOWN, "mobile.community_write_unknown")
        until("the group and the list are read again") { node.asked(GroupNode.GROUP) == 2 && node.asked(GroupNode.ROOMS) > before }
        assertEquals("populated", text(GROUP_STATE), "what is drawn stays meanwhile")
        assertFalse(drawn(CommunityTags.APPLIED) || drawn(CommunityTags.REFUSAL), "${tags()}")
    }

    // ── Older messages ───────────────────────────────────────────────────────────────────────────

    /** From 0.6 on a new member is given what is needed to read what was written before; nothing here says otherwise. */
    @Test
    fun nothingIsSaidOfOldMessagesWhereNobodyIsFlagged() = onPage {
        assertFalse(drawn(CommunityTags.LIMIT_WIDENED), "${tags()}")
        assertFalse(tags().any { it.startsWith("txt_community_roster_member_late.") })
    }

    private companion object {
        const val GROUP_STATE = "state_community_roster_group"
        const val ADD_OPEN = "btn_community_add_member_open_$ID"
        const val VOICE = "POST /v1/chat/$ID/pending/row-7/voice"
        const val WITHDRAW = "DELETE /v1/communities/$ID/invites/p-cy"
        val APPROVE = InviteTags.seatApprove("row-7")
        fun member(key: String) = "row_community_member_${ID}_$key"
        fun remove(key: String) = "btn_community_member_remove_${ID}_$key"
    }
}
