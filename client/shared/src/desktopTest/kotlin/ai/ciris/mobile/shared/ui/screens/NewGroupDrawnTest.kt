package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.QrCameraAccess
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.screens.PageOnNode.Companion.english
import ai.ciris.mobile.shared.viewmodels.ContactsViewModel
import ai.ciris.mobile.shared.viewmodels.GroupNode
import ai.ciris.mobile.shared.viewmodels.GroupNode.Companion.ID
import ai.ciris.mobile.shared.viewmodels.GroupNode.Says
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * **"New group", drawn over a node** (the founding card of CSD-102) on the two pages that offer it, People (CSD-005) and Chats
 * (CSD-110): what it says, the question before anything is founded, and what the answer came to. Each page has code of its
 * own around the one card, so everything is tried on both.
 */
class NewGroupDrawnTest {
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(PageThread)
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

    /** Where it is offered: the button that opens the card, the state of the page's list, and the row a group has there. */
    private enum class Place(val open: String, val list: String, val row: (String) -> String) {
        PEOPLE(PeopleTags.GROUP_NEW, PeopleTags.LIST_STATE, PeopleTags::group),
        CHATS(ChatsOnNode.NEW_GROUP, ChatsOnNode.ROOMS_STATE, ChatsOnNode.Companion::room),
    }

    private val choir = GroupNode.group(GroupNode.ME, id = "e5f6", name = "Choir", needs = null)

    /** From now on the group founded here is there, beside the one that was. */
    private fun GroupNode.hasTheChoir() {
        this[GroupNode.ROOMS] = Says(body = GroupNode.rooms(GroupNode.group(), choir))
        this["GET /v1/communities/e5f6"] = Says(body = choir)
    }

    /** [place] over [node], once its list and the group that is there are drawn and the page asks nothing more. */
    private fun on(place: Place, node: GroupNode = GroupNode(), height: Int = 6000, test: PageOnNode.(GroupNode) -> Unit) = node.use {
        val chats = ChatsOnNode(node).also { made += it.models }
        val people = ContactsViewModel(CIRISApiClient(node.url), { node.url }, edition = { NodeEdition.EDITION_2 }).also { made += it }
        PageOnNode(height = height) {
            when (place) {
                Place.CHATS -> chats.Page()
                Place.PEOPLE -> ContactsScreen(people, onBack = {}, destination = PeopleDestination(
                    QrCameraAccess.Granted, onOpenGroup = {}, founding = chats.founding, invitations = chats.invitations,
                ))
            }
        }.use { page ->
            page.state(place.list, "populated")
            page.until("the group that is there") { page.drawn(place.row(ID)) }
            page.settled(node)
            page.test(node)
        }
    }

    private fun onEach(test: PageOnNode.(Place, GroupNode) -> Unit) { for (place in Place.entries) on(place) { node -> test(place, node) } }

    /** The card opened on [place], the name [name] given and Found it pressed: the question is up. */
    private fun PageOnNode.ask(place: Place, name: String = "Choir") {
        press(place.open)
        // What the card can say it says once the edition is read: until then it knows neither rule nor people.
        says("txt_community_found_node_rule", "mobile.community_found_node_rule")
        type(CommunityTags.CREATE_NAME, name)
        press(CommunityTags.CREATE_SUBMIT)
        until("the question comes") { drawn("sheet_community_found") }
    }

    // csd-case: CSD-102 found_node=done
    @Test
    fun aGroupIsFoundedAfterAYesAndStandsInThePagesOwnList() = onEach { place, node ->
        press(place.open)
        assertEquals(english("mobile.people_group_new"), words(CommunityTags.CREATE_CARD).first(), "$place")
        // On this edition one rule holds for every group, and it begins with its founder: neither is offered to choose.
        says("txt_community_found_node_rule", "mobile.community_found_node_rule")
        says(InviteTags.FOUND_ALONE_COMMUNITY, "membership.founding_member_unsigned")
        assertFalse(tags().any { it.startsWith("opt_community_protocol_") || it.startsWith("chip_community_create_member_") }, "$place: ${tags()}")
        assertFalse(pressable(CommunityTags.CREATE_SUBMIT), "$place: a group needs a name")
        assertTrue(english("community.name_empty") in words(CommunityTags.CREATE_CARD), "$place: and the card says so")

        type(CommunityTags.CREATE_NAME, "Choir")
        press(CommunityTags.CREATE_SUBMIT)
        until("$place: the question comes") { text("sheet_community_found") == english("mobile.people_group_new") }
        PageOnNode.assertFacts(listOf("Choir", english("membership.founding_member_unsigned"), english("mobile.community_found_signs")), this, "community_found")
        assertEquals(emptyList(), node.writes, "$place: nothing is founded before the yes")

        node[GroupNode.FOUND] = Says(201, choir, then = { node.hasTheChoir() })
        confirm("community_found")
        says(CommunityTags.APPLIED, "mobile.community_applied_create")
        until("$place: it is in the list") { "Choir" in words(place.row("e5f6")) }
        assertTrue(drawn(place.row(ID)), "$place: beside the one that was there")
        assertFalse(drawn(CommunityTags.CREATE_CARD), "$place: the card is done with")
        assertTrue(pressable(place.open), "$place: and another one can be founded")
        val sent = node.sent(GroupNode.FOUND).single()
        assertTrue(""""name":"Choir"""" in sent && """"members":[]""" in sent, "$place: $sent")
        assertFalse("consensus_protocol" in sent, "$place: this edition has one rule and takes none: $sent")
    }

    /** Not now closes the sheet and leaves the card as it was typed; the card's own Cancel puts it away. */
    @Test
    fun givingUpTheQuestionKeepsWhatWasTyped() = onEach { place, node ->
        ask(place)
        press("btn_community_found_cancel")
        until("$place: the sheet is gone") { !drawn("sheet_community_found") }
        assertEquals("Choir", text(CommunityTags.CREATE_NAME), "$place: the name is still there")
        assertTrue(pressable(CommunityTags.CREATE_SUBMIT), "$place")
        press("btn_community_create_cancel")
        until("$place: the card is put away") { !drawn(CommunityTags.CREATE_CARD) && pressable(place.open) }
        assertEquals(emptyList(), node.writes, "$place")
    }

    // csd-case: CSD-102 found_node=refused
    @Test
    fun aGroupThatWasNotFoundedSaysWhy() = onEach { place, node ->
        node[GroupNode.FOUND] = GroupNode.no(403, "community.delegation_denied")
        ask(place)
        confirm("community_found")
        says(CommunityTags.REFUSAL, "community.delegation_denied")
        assertFalse(drawn(CommunityTags.APPLIED) || drawn(CommunityTags.WRITE_UNKNOWN), "$place: ${tags()}")
        assertEquals(1, node.sent(GroupNode.FOUND).size, "$place: asked once")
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
        for ((no, lines) in answers) onEach { place, node ->
            node[GroupNode.FOUND] = no
            ask(place)
            confirm("community_found")
            until("$place: it is said") { drawn(CommunityTags.REFUSAL) }
            assertEquals(lines, said(CommunityTags.REFUSAL), "$place")
            assertFalse(words().any { "SYSTEM_ADMIN" in it }, "$place: ${words()}")
        }
    }

    /** The node takes 200 characters and answers a longer name as it does none, so the field holds no more. */
    @Test
    fun aNameIsNoLongerThanTheNodeTakes() = onEach { place, node ->
        ask(place, "C".repeat(250))
        confirm("community_found")
        until("$place: it is sent") { node.asked(GroupNode.FOUND) == 1 }
        val sent = node.sent(GroupNode.FOUND).single()
        assertTrue("\"name\":\"${"C".repeat(200)}\"" in sent, "$place: $sent")
    }

    // csd-case: CSD-102 found_node=failed
    /** No answer is neither a yes nor a no. The page says so and reads its list again: a group that was founded all the same is there. */
    @Test
    fun aFoundingWithNoAnswerIsNotKnownUntilTheListIsReadAgain() = onEach { place, node ->
        node[GroupNode.FOUND] = Says(cut = true, then = { node.hasTheChoir() })
        ask(place)
        confirm("community_found")
        says(CommunityTags.WRITE_UNKNOWN, "mobile.community_write_unknown")
        assertFalse(drawn(CommunityTags.APPLIED) || drawn(CommunityTags.REFUSAL), "$place: ${tags()}")
        // Chats reads its list again every ten seconds, whatever happened; nobody has to wait for that here.
        if (place == Place.CHATS) press(ChatsOnNode.REFRESH)
        until("$place: the group is in the list") { "Choir" in words(place.row("e5f6")) }
        assertEquals(1, node.sent(GroupNode.FOUND).size, "$place: asked once")
    }

    /** People is one list, and what is scrolled out of it is taken apart: the card is there again, with its name, when it comes back. */
    @Test
    fun theCardOnPeopleKeepsItsNameWhileItIsOutOfView() {
        val node = GroupNode()
        node[GroupNode.CONTACTS] = Says(body = GroupNode.contacts(*Array(40) { "person-${it + 10}" to "Person ${it + 10}" }))
        fun PageOnNode.scroll(direction: String) {
            TestAutomationState.requestScroll("", direction, 100_000, "people")
            until("the list is scrolled") { TestAutomationState.scrollRequests.value == null }
        }
        on(Place.PEOPLE, node, height = 700) {
            press(PeopleTags.GROUP_NEW)
            type(CommunityTags.CREATE_NAME, "Choir")
            scroll("down")
            until("the last of them is in view, and the card is not") { drawn(PeopleTags.row("person-49")) && !drawn(CommunityTags.CREATE_CARD) }
            scroll("up")
            until("it is back") { drawn(CommunityTags.CREATE_CARD) }
            assertEquals("Choir", text(CommunityTags.CREATE_NAME))
        }
    }
}
