package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientMembershipInvites
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.localization.LocalizationManager
import ai.ciris.mobile.shared.localization.LocalizationResourceLoader
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.SecureStorage
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.PageOnNode.Companion.english
import ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel
import ai.ciris.mobile.shared.viewmodels.GroupNode
import ai.ciris.mobile.shared.viewmodels.GroupNode.Companion.ID
import ai.ciris.mobile.shared.viewmodels.GroupNode.Says
import ai.ciris.mobile.shared.viewmodels.InvitationsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **A circle's groups, drawn over a node** (CSD-102), with the invitations addressed to the person above them (the
 * invitee's half of CSD-106): the list, one group opened from it, founding one, and what each act came to.
 */
class CommunitiesHubDrawnTest {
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

    /** The hub of [tier] over [node], once its list has come to [state] and it asks nothing more. */
    private fun onHub(node: GroupNode = GroupNode(), state: String = "populated", tier: String = "community", test: PageOnNode.(GroupNode) -> Unit) = node.use {
        val api = CIRISApiClient(node.url)
        val rooms = CommunitiesViewModel(api, tier) { node.url }.also { made += it }
        val mine = InvitationsViewModel(ClientMembershipInvites(api, node.url)).also { made += it }
        PageOnNode { Column(Modifier.fillMaxWidth()) { CommunityGovernanceSection(rooms, onOpenModeration = {}, invitations = mine) } }.use { page ->
            page.state(CommunityTags.ROOMS_STATE, state)
            if (state != "loading") page.settled(node)
            page.test(node)
        }
    }

    private fun PageOnNode.openGroup(state: String = "populated") {
        press(ROW)
        this.state(CommunityTags.DETAIL_STATE, state)
    }

    // ── The list ─────────────────────────────────────────────────────────────────────────────────

    // csd-case: CSD-102 rooms=ok
    // csd-case: CSD-102 rooms.kind=listed
    // csd-case: CSD-102 edition=ok
    @Test
    fun theGroupsOfThisCircleAreListedAndAChatOfTwoIsNone() {
        val answer = CountDownLatch(1)
        val node = GroupNode()
        val two = GroupNode.group(GroupNode.ME, GroupNode.BO, id = "c3d4", name = "Bo")
        val elsewhere = GroupNode.group(id = "d4e5", name = "Partners", tier = "affiliations")
        node[GroupNode.ROOMS] = Says(body = GroupNode.rooms(GroupNode.group(), two, elsewhere), until = answer)
        onHub(node, state = "loading") {
            assertTrue(drawn(CommunityTags.LOADING))
            answer.countDown()
            state(CommunityTags.ROOMS_STATE, "populated")
            assertEquals("Allotment", words(ROW).first())
            assertEquals(listOf(ROW), tags().filter { it.startsWith("community_row_") })
            // On this edition the node's own rule holds for every group: none is offered to choose from.
            settled(node)
            press(CommunityTags.CREATE_OPEN)
            says("txt_community_found_node_rule", "mobile.community_found_node_rule")
            assertFalse(tags().any { it.startsWith("opt_community_protocol_") })
        }
    }

    @Test
    fun noGroupYetSaysThatAndNothingElse() {
        val node = GroupNode()
        node[GroupNode.ROOMS] = Says(body = GroupNode.rooms())
        onHub(node, state = "empty") {
            assertEquals(english("mobile.community_empty"), words(CommunityTags.EMPTY).first())
            assertTrue(pressable(CommunityTags.CREATE_OPEN))
        }
    }

    // csd-case: CSD-102 rooms=failed
    // csd-case: CSD-102 rooms.kind=refused
    // csd-case: CSD-102 rooms.kind=not_mounted
    @Test
    fun aListThatDidntComeIsNeverNoGroups() {
        val answers = listOf(
            Triple("error", Says(cut = true), "mobile.community_read_failed"),
            Triple("refused", GroupNode.no(403, "community.delegation_denied"), "community.delegation_denied"),
            Triple("not_on_this_node", Says(404), "mobile.community_not_on_this_node"),
        )
        for ((word, says, sentence) in answers) {
            val node = GroupNode()
            node[GroupNode.ROOMS] = says
            onHub(node, state = word) {
                assertEquals(english(sentence), said(CommunityTags.ROOMS_STATE).first(), word)
                assertFalse(drawn(CommunityTags.EMPTY) || drawn(CommunityTags.LIST), "$word: ${tags()}")
            }
        }
    }

    // ── One group, opened from the list ──────────────────────────────────────────────────────────

    // csd-case: CSD-102 detail=ok
    // csd-case: CSD-102 detail.kind=loaded
    @Test
    fun aGroupOpensUnderTheListAndClosesAgain() = onHub { node ->
        openGroup()
        assertEquals("Allotment", text(CommunityTags.DETAIL_NAME))
        assertEquals("3", words(CommunityTags.DETAIL_COUNT).last())
        // The moderator is named by the person, as the members are.
        assertEquals("Ada", words(CommunityTags.moderatorRow("room-me")).first())
        // Nothing to change here on this edition, said once in the place of the doors.
        assertFalse(drawn(CommunityTags.DISSOLVE) || drawn(CommunityTags.COSIGN) || drawn(CommunityTags.roleEdit("room-bo")))
        says("txt_community_governed_pending", "mobile.community_governed_pending")
        press(CommunityTags.DETAIL_CLOSE)
        until("the card is closed") { !drawn(CommunityTags.DETAIL) }
        assertEquals(1, node.asked(GroupNode.GROUP))
    }

    // csd-case: CSD-102 detail=failed
    // csd-case: CSD-102 detail.kind=not_found
    // csd-case: CSD-102 detail.kind=refused
    // csd-case: CSD-102 detail.kind=not_mounted
    @Test
    fun aGroupThatDidntOpenSaysWhichOfFourThingsHappened() {
        val answers = listOf(
            listOf("gone", GroupNode.no(404, "community.not_found"), CommunityTags.DETAIL_NOT_FOUND, "mobile.community_detail_not_found"),
            listOf("refused", GroupNode.no(403, "community.delegation_denied"), CommunityTags.DETAIL_ERROR, "community.delegation_denied"),
            listOf("not_on_this_node", Says(404), CommunityTags.DETAIL_NOT_ON_THIS_NODE, "mobile.community_not_on_this_node"),
            listOf("error", Says(500), CommunityTags.DETAIL_ERROR, "mobile.community_read_failed"),
            listOf("error", Says(cut = true), CommunityTags.DETAIL_ERROR, "mobile.community_read_failed"),
        )
        for ((word, says, tag, sentence) in answers) {
            val node = GroupNode()
            node[GroupNode.GROUP] = says as Says
            onHub(node) {
                openGroup(word as String)
                assertEquals(english(sentence as String), said(tag as String).first(), word)
                assertFalse(drawn(CommunityTags.LEAVE), "$word: nothing is offered for a group that isn't here")
                assertTrue(pressable(CommunityTags.DETAIL_CLOSE))
            }
        }
    }

    // csd-case: CSD-102 leave=done
    // csd-case: CSD-102 result=applied
    @Test
    fun leavingIsOnePressAndTheCardCloses() = onHub { node ->
        openGroup()
        says(CommunityTags.LEAVE_NOTE, "mobile.community_confirm_leave_what")
        assertTrue(english("mobile.community_leave_means") in words(CommunityTags.DETAIL), "a heading says what the note is about: nobody has left yet")
        node[GroupNode.LEAVE] = Says(body = GroupNode.LEFT, then = { node[GroupNode.ROOMS] = Says(body = GroupNode.rooms()) })
        press(CommunityTags.LEAVE)
        says(CommunityTags.APPLIED, CommunitiesViewModel.LEFT)
        until("the card closes") { !drawn(CommunityTags.DETAIL) }
        state(CommunityTags.ROOMS_STATE, "empty")
        assertEquals(listOf(GroupNode.LEAVE), node.writes)
        assertEquals(1, node.asked(GroupNode.GROUP), "the card is closed: the group is not asked for again")
    }

    /** Out of reach of the others, the leave is made on this device; the person's own notes are left by nobody. */
    @Test
    fun aLeaveIsToldByWhatItCameTo() {
        for ((state, sentence) in listOf("left_here" to "mobile.community_left_here", "own_notes" to "mobile.community_own_notes")) onHub { node ->
            openGroup()
            node[GroupNode.LEAVE] = Says(body = GroupNode.left(state))
            press(CommunityTags.LEAVE)
            says(CommunityTags.APPLIED, sentence)
        }
    }

    // csd-case: CSD-102 leave=refused
    // csd-case: CSD-102 result=refused
    @Test
    fun aRefusedLeaveSaysWhyAndTheCardStays() = onHub { node ->
        openGroup()
        node[GroupNode.LEAVE] = GroupNode.NOT_IN_IT
        press(CommunityTags.LEAVE)
        says(CommunityTags.REFUSAL, "community.not_found")
        assertEquals("populated", text(CommunityTags.DETAIL_STATE))
        assertFalse(drawn(CommunityTags.APPLIED))
    }

    // csd-case: CSD-102 leave=failed
    // csd-case: CSD-102 result=failed
    @Test
    fun aLeaveWithNoAnswerIsNotKnownAndTheListIsReadAgain() = onHub { node ->
        openGroup()
        val before = node.asked(GroupNode.ROOMS)
        node[GroupNode.LEAVE] = Says(cut = true)
        press(CommunityTags.LEAVE)
        says(CommunityTags.WRITE_UNKNOWN, "mobile.community_write_unknown")
        until("the list is read again") { node.asked(GroupNode.ROOMS) > before }
        assertFalse(drawn(CommunityTags.APPLIED) || drawn(CommunityTags.REFUSAL))
    }

    // ── Founding one ─────────────────────────────────────────────────────────────────────────────

    /** Open the founding card, give the name and press Found it: the sheet is up. */
    private fun PageOnNode.found(name: String = "Choir") {
        press(CommunityTags.CREATE_OPEN)
        assertFalse(pressable(CommunityTags.CREATE_SUBMIT), "a group needs a name")
        assertTrue(english("community.name_empty") in words(CommunityTags.CREATE_CARD))
        type(CommunityTags.CREATE_NAME, name)
        press(CommunityTags.CREATE_SUBMIT)
    }

    // csd-case: CSD-102 found_node=done
    @Test
    fun foundingAsksFirstAndOpensWhatWasFounded() = onHub { node ->
        found()
        val alone = english("membership.founding_member_unsigned")
        PageOnNode.assertFacts(listOf("Choir", alone, english("mobile.community_found_signs")), this, "community_found")
        says(InviteTags.FOUND_ALONE_COMMUNITY, "membership.founding_member_unsigned")
        assertEquals(emptyList(), node.writes, "nothing is founded before the yes")

        val new = GroupNode.group(GroupNode.ME, id = "e5f6", name = "Choir", needs = null)
        node[GroupNode.FOUND] = Says(201, new, then = { node[GroupNode.ROOMS] = Says(body = GroupNode.rooms(GroupNode.group(), new)) })
        node["GET /v1/communities/e5f6"] = Says(body = new)
        confirm("community_found")
        says(CommunityTags.APPLIED, "mobile.community_applied_create")
        state(CommunityTags.DETAIL_STATE, "populated")
        assertEquals("Choir", text(CommunityTags.DETAIL_NAME))
        says("txt_community_removal_voices", "mobile.community_removal_cannot_conclude")
        until("it is in the list") { drawn("community_row_e5f6") }
        assertFalse(drawn(CommunityTags.CREATE_CARD))
        val sent = node.sent(GroupNode.FOUND).single()
        assertTrue(""""name":"Choir"""" in sent && """"members":[]""" in sent, sent)
        assertFalse("consensus_protocol" in sent, "this edition has one rule and takes none: $sent")
    }

    /** Not now closes the sheet and leaves the card as it was typed. */
    @Test
    fun givingUpTheQuestionKeepsWhatWasTyped() = onHub { node ->
        found("Choir")
        press("btn_community_found_cancel")
        until("the sheet is gone") { !drawn("sheet_community_found") }
        assertTrue(pressable(CommunityTags.CREATE_SUBMIT), "the name is still there")
        assertEquals(emptyList(), node.writes)
    }

    // csd-case: CSD-102 found_node=refused
    // csd-case: CSD-102 found_node=failed
    @Test
    fun aGroupThatWasNotFoundedSaysSoOrThatItIsNotKnown() {
        for ((says, tag) in listOf(GroupNode.no(403, "community.delegation_denied") to CommunityTags.REFUSAL, Says(cut = true) to CommunityTags.WRITE_UNKNOWN)) onHub { node ->
            val before = node.asked(GroupNode.ROOMS)
            node[GroupNode.FOUND] = says
            found()
            confirm("community_found")
            until("it is said") { drawn(tag) }
            settled(node)
            assertEquals(if (tag == CommunityTags.REFUSAL) before else before + 1, node.asked(GroupNode.ROOMS), "the list is read again only where it isn't known")
            assertFalse(drawn(CommunityTags.APPLIED) || drawn(CommunityTags.DETAIL))
        }
    }

    /** What the node says of its gate is a developer's English: it stands under no sentence, and only where there is none. */
    @Test
    fun aGroupThatWasRefusedSaysWhyInThisAppsWordsAndNoOthers() {
        val answers = listOf(
            GroupNode.no(403, "auth.owner_gate.not_owner", "contacts and chat are owner (SYSTEM_ADMIN) surfaces") to listOf(english("auth.not_the_owner")),
            GroupNode.no(401, "auth.owner_gate.invalid_session", "invalid or expired session") to listOf(english("auth.session_expired")),
            // A reason newer than this app: what is known is that nothing was made, and what the node says to it.
            GroupNode.no(409, "community.newer_than_this_app", "Rooms are closed today.") to listOf(english("mobile.community_act_failed"), "Rooms are closed today."),
        )
        for ((no, lines) in answers) onHub { node ->
            node[GroupNode.FOUND] = no
            found()
            confirm("community_found")
            until("it is said") { drawn(CommunityTags.REFUSAL) }
            assertEquals(lines, said(CommunityTags.REFUSAL))
            assertFalse(words().any { "SYSTEM_ADMIN" in it }, "${words()}")
        }
    }

    /** The node takes 200 characters and answers a longer name as it does none, so the field holds no more. */
    @Test
    fun aNameIsNoLongerThanTheNodeTakes() = onHub { node ->
        found("C".repeat(250))
        confirm("community_found")
        until("it is sent") { node.asked(GroupNode.FOUND) == 1 }
        assertTrue("\"name\":\"${"C".repeat(200)}\"" in node.sent(GroupNode.FOUND).single(), node.sent(GroupNode.FOUND).single())
    }

    // ── A node of the 0.5 line, whose groups have a rule of their own ────────────────────────────

    private fun older(invitations: Boolean = true) = GroupNode(edition = 1).also {
        val group = GroupNode.olderGroup(GroupNode.member("ada", role = "founder"), GroupNode.member("bo"), GroupNode.member("cy"), rule = "quorum:2/3")
        it[GroupNode.GROUP] = Says(body = group)
        it[GroupNode.ROOMS] = Says(body = GroupNode.rooms(group))
        if (!invitations) it[GroupNode.INBOX] = Says(404)
    }

    // csd-case: CSD-102 found=done
    @Test
    fun anOlderNodesGroupIsFoundedWithARuleAndItsPeople() {
        val node = older(invitations = false)
        onHub(node) {
            press(CommunityTags.CREATE_OPEN)
            press(CommunityTags.createMember("bo"))
            press(CommunityTags.protocolOption("unanimous"))
            type(CommunityTags.CREATE_NAME, "Choir")
            press(CommunityTags.CREATE_SUBMIT)
            assertEquals("Bo\n" + english("mobile.community_protocol_unanimous_body"), facts("community_found")[1])
            node[GroupNode.FOUND] = Says(201, GroupNode.olderGroup(GroupNode.member("ada", role = "founder"), GroupNode.member("bo"), rule = "unanimous"))
            confirm("community_found")
            says(CommunityTags.APPLIED, "mobile.community_applied_create")
            val sent = node.sent(GroupNode.FOUND).single()
            assertTrue(""""members":["bo"]""" in sent && """"consensus_protocol":"unanimous"""" in sent, sent)
        }
    }

    // csd-case: CSD-102 found=refused
    // csd-case: CSD-102 found=failed
    // csd-case: CSD-102 support=ok
    @Test
    fun anOlderNodeThatFoundsNothingSaysSoOrThatItIsNotKnown() {
        for ((says, tag) in listOf(GroupNode.no(409, "membership.founding_member_unsigned") to CommunityTags.REFUSAL, Says(503) to CommunityTags.WRITE_UNKNOWN)) onHub(older()) { node ->
            node[GroupNode.FOUND] = says
            found()
            // Where people are invited, a group begins with its founder on this edition too, and the card says so before the press.
            says(InviteTags.FOUND_ALONE_COMMUNITY, "membership.founding_member_unsigned")
            assertFalse(drawn(CommunityTags.createMember("bo")), "nobody to pick: they are invited afterwards")
            assertTrue(facts("community_found")[1].startsWith(english("membership.founding_member_unsigned")))
            confirm("community_found")
            until("it is said") { drawn(tag) }
            assertFalse(drawn(CommunityTags.APPLIED))
        }
    }

    // csd-case: CSD-102 support=failed
    @Test
    fun whetherPeopleAreInvitedIsNotGuessedFromAReadThatFailed() {
        val node = older()
        node[GroupNode.INBOX] = Says(503)
        onHub(node) {
            press(CommunityTags.CREATE_OPEN)
            assertTrue(drawn(CommunityTags.createMember("bo")), "the people to found it with stay on offer; the node answers for itself")
            assertFalse(drawn(InviteTags.FOUND_ALONE_COMMUNITY))
        }
    }

    /** A founding card scrolled out of its list is taken apart; what was typed and picked is there when it comes back. */
    @Test
    fun aFoundingCardKeepsWhatWasTypedWhileItIsOutOfView() {
        val bo = ai.ciris.mobile.shared.models.federation.Contact(keyId = "bo", servedName = "Bo")
        var inView by mutableStateOf(true)
        PageOnNode {
            val list = rememberSaveableStateHolder()
            if (inView) list.SaveableStateProvider("founding") {
                CreateCommunityCard(tierKey = "", contacts = listOf(bo), foundAlone = false, busy = false, onCreate = { _, _, _ -> }, onCancel = {}, edition = NodeEdition.EDITION_1)
            }
        }.use { page ->
            page.type(CommunityTags.CREATE_NAME, "Choir")
            page.press(CommunityTags.createMember("bo"))
            page.press(CommunityTags.protocolOption("quorum"))
            page.type(CommunityTags.CREATE_QUORUM_M, "2")
            val before = page.words()
            inView = false
            page.until("it is out of view") { !page.drawn(CommunityTags.CREATE_CARD) }
            inView = true
            page.until("it is back") { page.drawn(CommunityTags.CREATE_CARD) }
            assertEquals(before, page.words())
            assertEquals("Choir", page.text(CommunityTags.CREATE_NAME))
            assertTrue(page.drawn(CommunityTags.CREATE_QUORUM_M), "the rule picked: ${page.tags()}")
        }
    }

    // csd-case: CSD-102 edition=failed
    @Test
    fun anUnreadEditionOffersNoRuleAndNothingToChange() {
        val node = older()
        node["GET /v1/federation/conformance"] = Says(503)
        onHub(node) {
            openGroup()
            assertFalse(drawn(CommunityTags.DISSOLVE) || drawn(CommunityTags.roleEdit("bo")) || drawn(CommunityTags.COSIGN), "${tags()}")
            assertFalse(drawn("txt_community_governed_pending"), "what this node doesn't do isn't known either")
            assertTrue(pressable(CommunityTags.LEAVE), "leaving is always the person's own")
            press(CommunityTags.CREATE_OPEN)
            assertFalse(tags().any { it.startsWith("opt_community_protocol_") || it.startsWith("chip_community_create_member_") })
        }
    }

    // csd-case: CSD-102 role=done
    // csd-case: CSD-102 role=refused
    // csd-case: CSD-102 role=failed
    @Test
    fun aRoleIsChangedInOnePress() {
        val answers = listOf(
            Says(body = """{"community_id":"$ID","op":"role","key_id":"bo"}""") to CommunityTags.APPLIED,
            GroupNode.no(404, "community.not_a_member") to CommunityTags.REFUSAL,
            Says(cut = true) to CommunityTags.WRITE_UNKNOWN,
        )
        for ((says, tag) in answers) onHub(older()) { node ->
            openGroup()
            settled(node)
            val before = node.asked(GroupNode.GROUP)
            node["POST /v1/communities/$ID/members/bo/role"] = says
            press(CommunityTags.roleEdit("bo"))
            type(CommunityTags.ROLE_INPUT, "treasurer")
            press(CommunityTags.ROLE_SUBMIT)
            until("it is said: $tag") { drawn(tag) }
            if (tag == CommunityTags.APPLIED) says(tag, "households.notice_role_changed")
            settled(node)
            assertEquals(if (tag == CommunityTags.REFUSAL) before else before + 1, node.asked(GroupNode.GROUP), "$tag: the group is read again unless the node said no")
            assertEquals("""{"role":"treasurer"}""", node.sent("POST /v1/communities/$ID/members/bo/role").single())
        }
    }

    // csd-case: CSD-102 dissolve=done
    // csd-case: CSD-102 dissolve=refused
    // csd-case: CSD-102 dissolve=failed
    @Test
    fun dissolvingAsksFirst() {
        val answers = listOf(
            Says(body = """{"community_id":"$ID","op":"dissolve"}""") to CommunityTags.APPLIED,
            GroupNode.no(403, "community.delegation_denied") to CommunityTags.REFUSAL,
            Says(cut = true) to CommunityTags.WRITE_UNKNOWN,
        )
        for ((says, tag) in answers) onHub(older()) { node ->
            openGroup()
            press(CommunityTags.DISSOLVE)
            assertEquals(listOf("Allotment", english("mobile.community_confirm_dissolve_what")), facts("community_dissolve").take(2))
            assertEquals(emptyList(), node.writes)
            node["DELETE /v1/communities/$ID"] = says
            confirm("community_dissolve")
            until("it is said: $tag") { drawn(tag) }
            if (tag == CommunityTags.APPLIED) {
                says(tag, "mobile.community_applied_dissolve")
                until("its card closes") { !drawn(CommunityTags.DETAIL) }
            } else assertTrue(drawn(CommunityTags.DETAIL), "$tag: the card stays")
        }
    }

    // csd-case: CSD-102 cosign=done
    // csd-case: CSD-102 cosign=refused
    // csd-case: CSD-102 cosign=failed
    @Test
    fun aChangeSomeoneSentIsSignedAndTheSignatureIsHandedBack() {
        val answers = listOf(
            Says(body = """{"community_id":"$ID","op":"add","signature":{"key_id":"ada","sig":"c2ln"}}""") to CommunityTags.COSIGNATURE,
            GroupNode.no(409, "community.not_found") to CommunityTags.REFUSAL,
            Says(cut = true) to CommunityTags.WRITE_UNKNOWN,
        )
        for ((says, tag) in answers) onHub(older()) { node ->
            openGroup()
            node["POST /v1/communities/$ID/changes/cosign"] = says
            type(CommunityTags.COSIGN_ENVELOPE, """{"op":"add","key_id":"di"}""")
            press(CommunityTags.COSIGN_SUBMIT)
            until("it came to $tag") { drawn(tag) }
            assertTrue(node.sent("POST /v1/communities/$ID/changes/cosign").single().contains(""""change_envelope":{"op":"add""""))
            assertFalse(drawn(CommunityTags.APPLIED), "a signature given is no change made")
        }
    }

    /** A removal under a 2-of-3 rule comes back to be signed: the change with this person's own signature on it. */
    private fun heldChange(valid: Int) = Says(409, """{"error":"$valid of 2 required signature(s)","reason_id":"community.quorum_pending","community_id":"$ID",
        "change_envelope":{"op":"remove","key_id":"cy"},"signatures":[{"key_id":"ada","sig":"YQ=="}],"valid":$valid,"required":2,
        "eligible_signers":["ada","bo"],"consensus_protocol":"quorum:2/3"}""")

    // csd-case: CSD-102 held=ok
    // csd-case: CSD-102 assemble=done
    // csd-case: CSD-102 assemble=refused
    // csd-case: CSD-102 assemble=failed
    @Test
    fun aHeldChangeIsAppliedOnceEnoughHaveSigned() {
        val assemble = "POST /v1/communities/$ID/changes/assemble"
        val answers = listOf(
            Says(body = """{"community_id":"$ID","op":"remove","key_id":"cy"}""") to CommunityTags.APPLIED,
            GroupNode.no(403, "community.delegation_denied") to CommunityTags.REFUSAL,
            Says(cut = true) to CommunityTags.WRITE_UNKNOWN,
        )
        for ((says, tag) in answers) onHub(older()) { node ->
            openGroup()
            // The hub's card changes a role, which this group's rule holds too.
            node["POST /v1/communities/$ID/members/cy/role"] = heldChange(1)
            press(CommunityTags.roleEdit("cy"))
            type(CommunityTags.ROLE_INPUT, "treasurer")
            press(CommunityTags.ROLE_SUBMIT)
            until("the change waits to be signed") { drawn(CommunityTags.PENDING) }
            assertFalse(pressable(CommunityTags.PENDING_ASSEMBLE), "one signature of two is not enough")
            assertFalse(drawn(CommunityTags.APPLIED))
            type(CommunityTags.PENDING_SIGNATURE, """{"key_id":"bo","sig":"Yg=="}""")
            press(CommunityTags.PENDING_ADD_SIGNATURE)
            node[assemble] = says
            press(CommunityTags.PENDING_ASSEMBLE)
            until("it came to $tag") { drawn(tag) }
            val sent = node.sent(assemble).single()
            assertTrue(""""sig":"YQ=="""" in sent && """"sig":"Yg=="""" in sent, "both signatures go with it: $sent")
            assertEquals(tag != CommunityTags.APPLIED, drawn(CommunityTags.PENDING), "$tag: what is held is kept until it is made")
        }
    }

    // ── Invitations addressed to the person ──────────────────────────────────────────────────────

    private fun invited(vararg rows: String = arrayOf(GroupNode.invitation("f607", "Choir"))) = GroupNode().also { it[GroupNode.INBOX] = Says(body = GroupNode.inbox(*rows)) }

    // csd-case: CSD-106 inbox=ok
    // csd-case: CSD-106 inbox.kind=listed
    @Test
    fun anInvitationSaysIntoWhatAndWhatDecliningMeans() = onHub(invited()) {
        state(InviteTags.INBOX_STATE, "populated")
        val row = words(InviteTags.row("f607"))
        assertEquals(english("mobile.invites_row_unknown"), row.first())
        assertTrue(english("mobile.invites_group_called", mapOf("group" to "\u201CChoir\u201D")) in row, "$row")
        assertTrue(drawn(InviteTags.expires("f607")))
        assertEquals(english("mobile.invites_decline_final"), text(InviteTags.DECLINE_MEANS), "said before it is pressed")
    }

    /**
     * The node names who invited only outside a private group: there it is a key of that group, which no contact has. Then the
     * row says that it can't be told, and never that somebody unnamed, or somebody who wants to connect, sent it.
     */
    @Test
    fun whoInvitedIsSaidOnlyWhereItCanBeTold() {
        val unknown = english("mobile.invites_row_unknown")
        val cantTell = english("mobile.invites_who_unknown")
        val known = english("mobile.invites_row_from_norole", mapOf("who" to "Bo"))
        val claimed = english("mobile.invites_row_from_norole", mapOf("who" to english("mobile.invite_unproven_who", mapOf("who" to "Bo"))))
        val rows = listOf(
            Triple("a private group's", GroupNode.invitation("f607", "Choir"), unknown to cantTell),
            Triple("a public group's", GroupNode.invitation("f607", "Choir", private = false), known to null),
            Triple("a 0.5 node's", GroupNode.invitation("f607", "Choir", private = null), known to null),
            Triple("one nobody proved", GroupNode.invitation("f607", "Choir", private = false, proven = false), unknown to cantTell),
            Triple("one that claims to be Bo's", GroupNode.invitation("f607", "Choir", private = false, proven = null, claims = "bo"), claimed to english("mobile.invite_unproven_cannot_tell")),
        )
        // Names are learnt from the contacts, which the groups' read asks for.
        PersonNames.learn(mapOf("bo" to "Bo"))
        for ((case, row, says) in rows) onHub(invited(row)) {
            state(InviteTags.INBOX_STATE, "populated")
            val words = words(InviteTags.row("f607"))
            assertEquals(says.first, words.first(), case)
            for (line in listOf(cantTell, english("mobile.invite_unproven_cannot_tell"))) assertEquals(line == says.second, line in words, "$case: $words")
            assertFalse(words.any { "key-in-" in it }, "$case: a key of the group tells nobody anything: $words")
            for (wrong in listOf("mobile.person_unnamed_title", "mobile.contact_requests_title_someone")) assertFalse(words.any { english(wrong) in it }, "$case: $words")
            press(InviteTags.accept("f607"))
            val who = if (says.first == claimed) "${english("mobile.invite_unproven_who", mapOf("who" to "Bo"))}. ${english("mobile.invite_unproven_cannot_tell")}" else if (says.first == known) "Bo" else cantTell
            assertEquals(who, facts(InviteTags.CONFIRM_ACCEPT).first(), case)
        }
    }

    /** A 0.5 node shows a new invitation by the same person again; from 0.6 on a no holds for those as well. */
    @Test
    fun whatDecliningMeansIsWhatThisNodeMakesOfIt() = onHub(invited(GroupNode.invitation("f607", "Choir", private = null))) {
        assertEquals(english("mobile.invites_decline_means") + " " + english("mobile.invite_decline_told"), text(InviteTags.DECLINE_MEANS))
    }

    @Test
    fun noInvitationSaysNothing() = onHub {
        state(InviteTags.INBOX_STATE, "empty")
        assertEquals(emptyList(), words(InviteTags.INBOX_STATE))
        assertFalse(drawn(InviteTags.DECLINE_MEANS))
    }

    // csd-case: CSD-106 inbox=failed
    // csd-case: CSD-106 inbox.kind=refused
    // csd-case: CSD-106 inbox.kind=not_mounted
    @Test
    fun invitationsThatDidntComeSayWhy() {
        val answers = listOf(
            Triple("error", Says(cut = true), InviteTags.INBOX_ERROR), Triple("error", Says(500), InviteTags.INBOX_ERROR),
            Triple("refused", GroupNode.NOT_THE_OWNER, InviteTags.INBOX_ERROR),
            Triple("not_on_this_node", Says(404), InviteTags.INBOX_NOT_ON_THIS_NODE),
        )
        for ((word, says, tag) in answers) {
            val node = GroupNode()
            node[GroupNode.INBOX] = says
            onHub(node) {
                state(InviteTags.INBOX_STATE, word)
                val said = said(tag)
                assertEquals(english(if (tag == InviteTags.INBOX_ERROR) "mobile.invites_read_failed" else "mobile.invites_not_on_this_node"), said.first(), word)
                if (word == "refused") assertTrue(english("auth.owner_gate.not_owner") in said, "$said")
                assertFalse(drawn(InviteTags.INBOX_EMPTY))
            }
        }
    }

    // csd-case: CSD-106 accept=done
    @Test
    fun acceptingAsksFirstAndIsNotYetBeingIn() = onHub(invited()) { node ->
        press(InviteTags.accept("f607"))
        assertEquals(listOf(english("mobile.invites_who_unknown"), english("mobile.invites_accept_means_community")), facts(InviteTags.CONFIRM_ACCEPT).let { listOf(it.first(), it.last()) })
        assertEquals(emptyList(), node.writes)
        node["POST /v1/self/invites/f607/accept"] = Says(body = answered("accepted"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox()) })
        confirm(InviteTags.CONFIRM_ACCEPT)
        says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_accepted")
        state(InviteTags.INBOX_STATE, "empty")
        assertFalse(drawn(InviteTags.row("f607")))
    }

    // csd-case: CSD-106 decline=done
    @Test
    fun decliningIsOnePress() = onHub(invited()) { node ->
        node["POST /v1/self/invites/f607/decline"] = Says(body = answered("declined"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox()) })
        press(InviteTags.decline("f607"))
        says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_declined")
        state(InviteTags.INBOX_STATE, "empty")
        assertEquals(listOf("POST /v1/self/invites/f607/decline"), node.writes, "one press, and nothing asked in between")
    }

    /** Without a key to answer with, the node drops the invitation and tells nobody: no more than that is said. */
    @Test
    fun aNoThatNobodyHeardOfSaysSo() = onHub(invited()) { node ->
        node["POST /v1/self/invites/f607/decline"] = Says(body = answered("declined_here"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox()) })
        press(InviteTags.decline("f607"))
        says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_declined_here")
    }

    /** The next row comes to stand where the declined one stood. A second press meant for the first must not answer that one too. */
    @Test
    fun aSecondPressDeclinesNoOther() {
        val (choir, garden, chess) = listOf("Choir", "Garden", "Chess").mapIndexed { i, name -> GroupNode.invitation("f60$i", name) }
        onHub(invited(choir, garden, chess)) { node ->
            node["POST /v1/self/invites/f600/decline"] = Says(body = answered("declined"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox(garden, chess)) })
            press(InviteTags.decline("f600"))
            var atOnce: Boolean? = null
            until("the others are back") {
                (drawn(InviteTags.row("f601")) && !drawn(InviteTags.row("f600"))).also { if (it && atOnce == null) atOnce = pressable(InviteTags.decline("f601")) }
            }
            assertEquals(false, atOnce, "the row under the finger took a no the moment it came there")
            assertEquals(listOf("POST /v1/self/invites/f600/decline"), node.writes)
            until("and takes one after a moment") { pressable(InviteTags.decline("f601")) && pressable(InviteTags.decline("f602")) }
        }
    }

    /** What an answer came to is news for one visit: said when it came, also where it came while the page was away, and then gone. */
    @Test
    fun whatAnAnswerCameToIsSaidForOneVisit() = invited(GroupNode.invitation("f607", "Choir"), GroupNode.invitation("f608", "Garden")).use { node ->
        val api = CIRISApiClient(node.url)
        val rooms = CommunitiesViewModel(api, "community") { node.url }.also { made += it }
        val mine = InvitationsViewModel(ClientMembershipInvites(api, node.url)).also { made += it }
        var here by mutableStateOf(true)
        PageOnNode { if (here) CommunityGovernanceSection(rooms, invitations = mine) }.use { page ->
            fun away() { here = false; page.until("the page is away") { !page.drawn(InviteTags.INBOX_STATE) } }
            fun back() { here = true; page.state(CommunityTags.ROOMS_STATE, "populated"); page.settled(node) }
            node["POST /v1/self/invites/f607/decline"] = Says(body = answered("declined"), then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox(GroupNode.invitation("f608", "Garden"))) })
            page.press(InviteTags.decline("f607"))
            page.says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_declined")
            away()
            back()
            assertFalse(page.drawn(InviteTags.INBOX_NOTICE), "the visit it was given in is over")

            val answer = CountDownLatch(1)
            node["POST /v1/self/invites/f608/decline"] = Says(body = answered("declined"), until = answer, then = { node[GroupNode.INBOX] = Says(body = GroupNode.inbox()) })
            page.press(InviteTags.decline("f608"))
            away()
            answer.countDown()
            page.until("it is answered while nobody looks") { mine.answered.value != null && !mine.busy.value }
            back()
            page.says(InviteTags.INBOX_NOTICE, "mobile.invites_notice_declined")
            away()
            back()
            assertFalse(page.drawn(InviteTags.INBOX_NOTICE), "said once")
        }
    }

    /** On a small phone, in a language with long words, all of what the group is called and both answers can be read. */
    @Test
    fun aLongNameAndBothAnswersAreWholeOnASmallPhone() {
        val german = LocalizationManager(CoroutineScope(Dispatchers.Default), SecureStorage(), LocalizationResourceLoader())
        runBlocking { german.initialize(); german.preloadLanguages(listOf("de")) }
        german.setTemporaryLanguage("de")
        LocalizationHelper.setManager(german)
        val name = "Nachbarschaftshilfe Kreuzberg und Freundeskreis Gemeinschaft"
        invited(GroupNode.invitation("f607", name)).use { node ->
            val api = CIRISApiClient(node.url)
            val rooms = CommunitiesViewModel(api, "community") { node.url }.also { made += it }
            val mine = InvitationsViewModel(ClientMembershipInvites(api, node.url)).also { made += it }
            // 360 dp, less the page's own margins.
            PageOnNode(width = 328, language = german) { CommunityGovernanceSection(rooms, invitations = mine) }.use { page ->
                page.state(InviteTags.INBOX_STATE, "populated")
                assertTrue(page.words(InviteTags.row("f607")).any { name in it }, "${page.words(InviteTags.row("f607"))}")
                assertEquals(emptyList(), page.cut(InviteTags.row("f607")))
                for ((tag, key) in listOf(InviteTags.decline("f607") to "mobile.invites_decline", InviteTags.accept("f607") to "mobile.invites_accept")) {
                    val word = page.set(tag).single()
                    assertEquals(german.getString(key), word.layoutInput.text.text)
                    assertEquals(1, word.lineCount, "a button's word is broken: ${word.layoutInput.text}")
                }
            }
            // The same row in half the width does lose text: the check above can fail.
            // The page reads the invitations again as it opens, and draws no row until they are there.
            PageOnNode(width = 150, language = german) { CommunityGovernanceSection(rooms, invitations = mine) }.use { page ->
                page.until("the row loses text") { page.cut(InviteTags.row("f607")).isNotEmpty() }
            }
        }
    }

    // csd-case: CSD-106 accept=refused
    // csd-case: CSD-106 accept=failed
    // csd-case: CSD-106 decline=refused
    // csd-case: CSD-106 decline=failed
    @Test
    fun anAnswerThatWasNotTakenSaysWhyAndTheInvitationIsReadAgain() {
        for (act in listOf("accept", "decline")) for ((says, sentence) in listOf(
            GroupNode.NOT_THE_OWNER to "auth.owner_gate.not_owner",
            // What the device couldn't do, in words about an invitation and not about a message or a key record.
            GroupNode.no(502, "chat.write_failed", "The invitation could not be answered.") to "mobile.invites_answer_not_saved",
            GroupNode.no(503, "chat.store_unavailable", "The invitation could not be answered.") to "mobile.community_list_store_unavailable",
            Says(cut = true) to "mobile.invites_no_answer",
            Says(503) to "mobile.invites_no_answer",
        )) onHub(invited()) { node ->
            val before = node.asked(GroupNode.INBOX)
            node["POST /v1/self/invites/f607/$act"] = says
            press(if (act == "accept") InviteTags.accept("f607") else InviteTags.decline("f607"))
            if (act == "accept") confirm(InviteTags.CONFIRM_ACCEPT)
            says(InviteTags.INBOX_REFUSAL, sentence)
            until("$act: the invitations are read again and it is still there") { node.asked(GroupNode.INBOX) > before && pressable(InviteTags.accept("f607")) }
            assertFalse(drawn(InviteTags.INBOX_NOTICE), "$act: nothing was answered")
            assertNull(text("sheet_${InviteTags.CONFIRM_ACCEPT}"))
        }
    }

    /** With the device gone altogether the list wasn't read again either, and nothing says that it was. */
    @Test
    fun noAnswerAndNoListIsNotCalledReadAgain() = onHub(invited()) { node ->
        node["POST /v1/self/invites/f607/decline"] = Says(cut = true, then = { node[GroupNode.INBOX] = Says(cut = true) })
        press(InviteTags.decline("f607"))
        state(InviteTags.INBOX_STATE, "error")
        says(InviteTags.INBOX_REFUSAL, "mobile.data_act_no_answer")
    }

    /** An affiliation's invitation stands on its own circle's hub, and its answer is asked there. */
    @Test
    fun anAffiliationsInvitationIsAnsweredOnItsOwnHub() {
        val row = GroupNode.invitation("f607", "Partners").replace(""""group_kind":"community"""", """"group_kind":"affiliations"""")
        val node = invited(row)
        node[GroupNode.ROOMS] = Says(body = GroupNode.rooms())
        onHub(node, state = "empty", tier = "affiliations") {
            state(InviteTags.INBOX_STATE, "populated")
            press(InviteTags.accept("f607"))
            until("the question comes") { drawn("sheet_${InviteTags.CONFIRM_ACCEPT}") }
        }
        onHub(invited(row)) { assertEquals("empty", text(InviteTags.INBOX_STATE), "and not among the communities'") }
    }

    private fun answered(state: String) =
        """{"state":"$state","proposal_id":"f607","reply_id":"r1","group_kind":"community","group_id":"f607","awaiting":${if (state == "accepted") "\"the group's widening\"" else "null"}}"""

    private companion object {
        const val ROW = "community_row_$ID"
    }
}
