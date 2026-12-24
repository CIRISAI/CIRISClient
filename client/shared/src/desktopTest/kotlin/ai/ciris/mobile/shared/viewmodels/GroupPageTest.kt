package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.federation.GroupInvite
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.appliedLineKey
import ai.ciris.mobile.shared.ui.screens.communityGroupState
import ai.ciris.mobile.shared.ui.screens.groupReadFailure
import ai.ciris.mobile.shared.viewmodels.GroupNode.Companion.ID
import ai.ciris.mobile.shared.viewmodels.GroupNode.Says
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What one group's page rests on in its view model (CSD-103): whose outcome is said where, and which answer counts. */
class GroupPageTest {
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() = Dispatchers.setMain(Dispatchers.Unconfined)

    @AfterTest fun tearDown() {
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    private fun withNode(test: suspend CommunitiesViewModel.(GroupNode) -> Unit) = GroupNode().use { node ->
        val vm = CommunitiesViewModel(CIRISApiClient(node.url), "community") { node.url }.also { made += it }
        runBlocking { vm.test(node) }
    }

    private suspend fun CommunitiesViewModel.openPage() {
        openGroup(ID)
        awaitThat("the group is here") { detail.value is CommunityDetailRead.Loaded && edition.value == NodeEdition.EDITION_2 }
    }

    /** What an act came to is said on the page of the group it was done to, and goes with the visit it was done in. */
    @Test
    fun anOutcomeBelongsToItsGroupAndItsVisit() = withNode { node ->
        openPage()
        node[GroupNode.remove("room-bo")] = GroupNode.no(409, "community.pair_room_fixed")
        removeMember(ID, "room-bo")
        awaitThat("the refusal") { refusal.value != null && !busy.value }
        assertEquals(ID, outcomeOf.value)

        openGroup(ID)
        assertEquals("community.pair_room_fixed", refusal.value?.reasonId, "a Refresh is the same visit")
        closeGroup(ID)
        assertNull(refusal.value, "the next visit starts without it")
        assertNull(selected.value)
        assertEquals(CommunityDetailRead.NotAsked, detail.value)
    }

    /** The answer of an act done on a page left since is still the lists' to say, and no other group's page's. */
    @Test
    fun anAnswerAfterThePageWasLeftIsNotAnotherGroups() = withNode { node ->
        val other = "b2c3d4e5f6071829"
        node["GET /v1/communities/$other"] = Says(body = GroupNode.group(id = other, name = "Choir"))
        openPage()
        val answer = CountDownLatch(1)
        node[GroupNode.LEAVE] = Says(body = GroupNode.LEFT, until = answer)
        leave(ID)
        awaitThat("the leave is out") { node.asked(GroupNode.LEAVE) == 1 }
        openGroup(other)
        closeGroup(ID)
        awaitThat("the other group is here") { detail.value is CommunityDetailRead.Loaded }
        answer.countDown()
        awaitThat("the leave is answered") { applied.value == "leave" && !busy.value }
        assertEquals(other, selected.value, "the page that is open keeps its group")
        assertIs<CommunityDetailRead.Loaded>(detail.value)
        assertTrue(outcomeOf.value != other, "and says nothing of another group")
    }

    /** A group founded from People while another's page is open leaves that page alone; with no page open the hub opens it. */
    @Test
    fun foundingOneDoesNotMoveTheOpenPage() = withNode { node ->
        val new = GroupNode.group(GroupNode.ME, id = "e5f6", name = "Choir")
        node[GroupNode.FOUND] = Says(201, new)
        node["GET /v1/communities/e5f6"] = Says(body = new)
        openPage()
        create("Choir", emptyList(), null)
        awaitThat("it is founded") { applied.value == "create" && !busy.value }
        assertEquals(ID, selected.value)
        closeGroup(ID)
        create("Choir", emptyList(), null)
        awaitThat("it is open") { selected.value == "e5f6" && detail.value is CommunityDetailRead.Loaded }
    }

    /** Two asks can be out at once: the answer to the newer one is what is drawn, whichever comes first. */
    @Test
    fun theNewestAskForTheInvitationsWins() = withNode { node ->
        openPage()
        val slow = CountDownLatch(1)
        fun list(vararg who: String) = """{"viewer_key_id":"ada","invites":[${who.joinToString(",") { """{"proposal_id":"p-$it","invitee_key_id":"$it","state":"pending"}""" }}]}"""
        node[GroupNode.INVITES] = Says(body = list("cy", "di"), until = slow)
        loadInvites(ID)
        awaitThat("the first ask is out") { node.asked(GroupNode.INVITES) == 1 }
        node[GroupNode.INVITES] = Says(body = list("di"))
        loadInvites(ID)
        fun shown() = (invites.value[ID] as? GroupInvitesRead.Loaded)?.invites?.map(GroupInvite::inviteeKeyId)
        awaitThat("the second is answered") { shown() == listOf("di") }
        slow.countDown()
        awaitThat("the first is answered") { node.idle }
        kotlinx.coroutines.delay(150)
        assertEquals(listOf("di"), shown(), "an invitation taken back came back with an older answer")
    }

    @Test
    fun theNewestAskForWhatTheNodeHoldsWins() = withNode { node ->
        openPage()
        val slow = CountDownLatch(1)
        node[GroupNode.HELD] = Says(body = GroupNode.held(GroupNode.heldRow("row-7", "widening", "room-cy", emptyList())), until = slow)
        loadRoomPending(ID)
        awaitThat("the first ask is out") { node.asked(GroupNode.HELD) == 1 }
        node[GroupNode.HELD] = Says(body = GroupNode.held())
        loadRoomPending(ID)
        fun shown() = (roomPending.value[ID] as? RoomPendingRead.Loaded)?.rows?.size
        awaitThat("the second is answered") { shown() == 0 }
        slow.countDown()
        awaitThat("the first is answered") { node.idle }
        kotlinx.coroutines.delay(150)
        assertEquals(0, shown(), "a voice given is asked for again by an older answer")
    }

    /** Signing out ends the visit: the next person's page starts from nothing. */
    @Test
    fun nothingOfItOutlivesTheSession() = withNode { node ->
        openPage()
        node[GroupNode.remove("room-bo")] = GroupNode.no(409, "community.pair_room_fixed")
        removeMember(ID, "room-bo")
        awaitThat("the refusal") { refusal.value != null }
        clearSessionState()
        assertNull(refusal.value)
        assertNull(selected.value)
        assertEquals("idle", communityGroupState(detail.value))
        assertEquals(emptyMap(), invites.value)
    }

    // ── The words ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun aChangeIsSaidByWhatItDid() {
        assertEquals("households.notice_removed", appliedLineKey("remove"))
        assertEquals(CommunitiesViewModel.LEFT, appliedLineKey("leave"))
        // The group's own page says by itself that they left; the line there says that the change is made.
        assertEquals("households.notice_applied", appliedLineKey("leave", onItsPage = true))
        // A word of the node's this app doesn't know is never drawn.
        assertEquals("households.notice_applied", appliedLineKey("something_new"))
    }

    @Test
    fun whyAGroupCouldNotBeRead() {
        fun why(failure: CommunityReadFailure, vararg known: String) = groupReadFailure(failure) { it in known }
        // A bare 404 is no fact about the node: every node this page meets serves the read.
        assertEquals(ReadFailure.Failed(null), why(CommunityReadFailure.NotOnThisNode))
        assertEquals(ReadFailure.Failed(null), why(CommunityReadFailure.Failed))
        assertEquals("refused", why(CommunityReadFailure.Refused("community.delegation_denied", "no", 403), "community.delegation_denied").stateWord())
        // The device broke, and says what: a failed read, in words that name the chat store and no key record.
        val broke = assertIs<ReadFailure.Failed>(why(CommunityReadFailure.Refused("chat.store_unavailable", "closed", 503), "chat.store_unavailable"))
        assertEquals("mobile.community_list_store_unavailable", broke.because)
    }

    @Test
    fun theThreeWaysOfNotBeingInAGroupAreGoneAndNothingElseIs() {
        fun read(id: String?, status: Int) = CommunityDetailRead.Failed(CommunityReadFailure.Refused(id, null, status))
        assertEquals("gone", communityGroupState(CommunityDetailRead.NotFound))
        assertEquals("gone", communityGroupState(read(CommunitiesViewModel.LEFT, 404)))
        assertEquals("gone", communityGroupState(read(CommunitiesViewModel.REMOVED, 404)))
        assertEquals("error", communityGroupState(read("chat.store_unavailable", 503)))
        assertEquals("error", communityGroupState(CommunityDetailRead.Failed(CommunityReadFailure.NotOnThisNode)))
        assertNull(CommunitiesViewModel.goneBecause(read(CommunitiesViewModel.SEATING, 409)), "still being seated is not gone")
    }

    @Test
    fun aGroupThatIsSeatingIsAskedAgainInItsOwnTime() {
        fun wait(after: Int?) = CommunitiesViewModel.seatingWaitMs(CommunityDetailRead.Failed(CommunityReadFailure.Refused(CommunitiesViewModel.SEATING, null, 409, after)))
        assertEquals(5_000L, wait(5))
        assertEquals(2_000L, wait(null), "the node's own habit where it named no time")
        assertEquals(1_000L, wait(0), "never in a tight loop")
        assertNull(CommunitiesViewModel.seatingWaitMs(CommunityDetailRead.NotFound))
    }
}
