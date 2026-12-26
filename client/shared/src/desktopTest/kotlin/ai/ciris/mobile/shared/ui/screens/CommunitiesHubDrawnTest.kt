package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientMembershipInvites
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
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
 * **A circle's groups, drawn over a node on that circle's hub** (CSD-102): the list, one group opened from it, and what only a
 * node of the 0.5 line offers to do with a group. What a person does on the pages the app opens is drawn on those: leaving a
 * group on its own page ([GroupPageDrawnTest]), founding one on People and on Chats ([NewGroupDrawnTest]), and answering an
 * invitation on Chats ([InvitationsInboxDrawnTest]).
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

    // ── A node of the 0.5 line, whose groups have a rule of their own ────────────────────────────

    private fun older(invitations: Boolean = true) = GroupNode(edition = 1).also {
        val group = GroupNode.olderGroup(GroupNode.member("ada", role = "founder"), GroupNode.member("bo"), GroupNode.member("cy"), rule = "quorum:2/3")
        it[GroupNode.GROUP] = Says(body = group)
        it[GroupNode.ROOMS] = Says(body = GroupNode.rooms(group))
        if (!invitations) it[GroupNode.INBOX] = Says(404)
    }

    /** Open the founding card, give a name and press Found it: the sheet is up. */
    private fun PageOnNode.found() {
        press(CommunityTags.CREATE_OPEN)
        type(CommunityTags.CREATE_NAME, "Choir")
        press(CommunityTags.CREATE_SUBMIT)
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

    // ── An invitation, on the hub of its circle ──────────────────────────────────────────────────

    /** An affiliation's invitation stands on its own circle's hub, and its answer is asked there. */
    @Test
    fun anAffiliationsInvitationIsAnsweredOnItsOwnHub() {
        val row = GroupNode.invitation("f607", "Partners").replace(""""group_kind":"community"""", """"group_kind":"affiliations"""")
        fun invited() = GroupNode().also { it[GroupNode.INBOX] = Says(body = GroupNode.inbox(row)) }
        val node = invited()
        node[GroupNode.ROOMS] = Says(body = GroupNode.rooms())
        onHub(node, state = "empty", tier = "affiliations") {
            state(InviteTags.INBOX_STATE, "populated")
            press(InviteTags.accept("f607"))
            until("the question comes") { drawn("sheet_${InviteTags.CONFIRM_ACCEPT}") }
        }
        onHub(invited()) { assertEquals("empty", text(InviteTags.INBOX_STATE), "and not among the communities'") }
    }

    private companion object {
        const val ROW = "community_row_$ID"
    }
}
