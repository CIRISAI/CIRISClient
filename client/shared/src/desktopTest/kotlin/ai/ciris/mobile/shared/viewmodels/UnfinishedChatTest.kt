package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.withChatsFrom
import androidx.lifecycle.ViewModel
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

/** A room left over from a lost attempt (`unfinished_chat`, from CIRISServer 0.7.7; CIRISClient#646). */
class UnfinishedChatTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val ann = Contact(keyId = "k-ann", aliasOverride = "Ann Lee")
    private val left = CommunityRoom(communityId = "room-left", name = "chat", memberCount = 1, isPairRoom = true, chatWith = "k-ann", unfinishedChat = true)
    private val real = left.copy(communityId = "room-real", memberCount = 2, unfinishedChat = false)

    private class Node(var rooms: List<CommunityRoom>, var throws: Exception? = null, var gate: CompletableDeferred<Unit>? = null) : ChatsApi {
        val left = mutableListOf<String>()
        var reads = 0
        override suspend fun rooms(): List<CommunityRoom> { reads++; return rooms }
        override suspend fun notes() = NoteListing(room = "")
        override suspend fun agentHistory() = Unit
        override suspend fun contacts() = emptyList<Contact>()
        override suspend fun find(keyId: String) = ai.ciris.mobile.shared.api.FoundChat(ai.ciris.mobile.shared.api.ChatWithPerson.NONE)
        override suspend fun startChat(keyId: String) = ChatCommunity(communityId = "x")
        override suspend fun leave(communityId: String) { left += communityId; gate?.await(); throws?.let { throw it }; rooms = rooms.filter { it.communityId != communityId } }
    }

    @Test
    fun itIsNobodysChatAndNoGroup() {
        assertNull(ChatsList.chatWith(ann, listOf(left), listOf(ann)))
        assertEquals("room-real", ChatsList.chatWith(ann, listOf(left, real), listOf(ann))?.communityId, "the one that came to something")
        assertNull(listOf(ann).withChatsFrom(listOf(left)).single().chatStarted)
        assertTrue(peopleGroups(listOf(left.copy(isPairRoom = false, chatWith = null))).isEmpty())
        val row = ChatsList.roomRows(listOf(left), listOf(ann), null, "Someone", "Room").single()
        assertFalse(row.opens, "its contact's chat is another room")
    }

    @Test
    fun itGoesOnlyWhenThePersonPressesRemove() {
        // csd-case: CSD-110 leave_unfinished=done
        val node = Node(listOf(left, real))
        val vm = ChatsViewModel(node) { false }.also { made += it }
        vm.refresh(); vm.poll(); vm.refresh()
        assertTrue(node.left.isEmpty(), "never unasked")
        vm.removeUnfinished("room-real")
        assertTrue(node.left.isEmpty(), "and never a room the node does not call unfinished")
        val reads = node.reads
        vm.removeUnfinished("room-left")
        assertEquals(listOf("room-left"), node.left)
        assertEquals(reads + 1, node.reads)
        assertEquals(listOf(real), (vm.rooms.value as ChatsRead.Ok).value)
        assertEquals(ChatRemove.None, vm.removeResult.value)
    }

    @Test
    fun whatALastVisitsRemoveCameToIsNotSaidInThisOne() {
        val gate = CompletableDeferred<Unit>()
        val node = Node(listOf(left), NodeRefusal("community.not_found", "gone", 404), gate)
        val vm = ChatsViewModel(node) { false }.also { made += it }
        vm.enter()
        vm.removeUnfinished("room-left")
        vm.enter()
        assertEquals("room-left", vm.removing.value, "it is still going: the press is not taken twice")
        vm.removeUnfinished("room-left")
        assertEquals(listOf("room-left"), node.left)
        val reads = node.reads
        gate.complete(Unit)
        assertEquals(ChatRemove.None, vm.removeResult.value)
        assertNull(vm.removing.value)
        assertEquals(reads + 1, node.reads, "but the rooms are read again")
    }

    @Test
    fun aRemovalThatDidNotGoIsSaidAndTheRoomsAreReadAgain() {
        // csd-case: CSD-110 leave_unfinished=refused
        // csd-case: CSD-110 remove_result=refused
        // csd-case: CSD-110 leave_unfinished=failed
        // csd-case: CSD-110 remove_result=failed
        val node = Node(listOf(left), NodeRefusal("community.not_found", "gone", 404))
        val vm = ChatsViewModel(node) { false }.also { made += it }
        vm.refresh()
        vm.removeUnfinished("room-left")
        assertEquals(ChatRemove.Refused("community.not_found", "gone"), vm.removeResult.value)
        node.throws = RuntimeException("timeout")
        val reads = node.reads
        vm.removeUnfinished("room-left")
        assertEquals(ChatRemove.NotKnown, vm.removeResult.value)
        assertEquals(reads + 1, node.reads)
        assertNull(vm.removing.value)
    }
}
