package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.calls.IncomingRing
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.oneChatOf
import ai.ciris.mobile.shared.models.federation.withChatsFrom
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A person has one chat with a person, whatever rooms the node lists or answers (CSD-110 section 2.0, CSD-091 section 2.3). */
class OneChatPerPersonTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private val ann = Contact(keyId = "k-ann", aliasOverride = "Ann", chatCommunityId = "b-named")
    private fun room(id: String, people: Int = 2, unfinished: Boolean = false) =
        CommunityRoom(communityId = id, name = "chat", isPairRoom = true, chatWith = "k-ann", memberCount = people, unfinishedChat = unfinished)

    private fun rows(rooms: List<CommunityRoom>, contacts: List<Contact> = listOf(ann)) =
        ChatsList.roomRows(rooms, contacts, null, "Someone", "Conversation", removalKeepsChat = true)

    /** Every order of [rooms] gives one row, and it is [want]. */
    private fun one(want: String, vararg rooms: CommunityRoom, contacts: List<Contact> = listOf(ann)) {
        for (order in listOf(rooms.toList(), rooms.reversed(), rooms.toList().shuffled(kotlin.random.Random(7)))) {
            assertEquals(listOf(want), rows(order, contacts).map { it.room.communityId }, "listed as ${order.map { it.communityId }}")
        }
    }

    @Test
    fun oneRowPerPersonWhateverTheNodeListsAndInWhateverOrder() {
        one("c-both", room("a-alone", people = 1), room("c-both"))
        one("c-both", room("a-left", unfinished = true), room("c-both"))
        one("b-named", room("a-both"), room("b-named"), room("c-both"))
        one("a-both", room("c-both"), room("a-both"), contacts = listOf(ann.copy(chatCommunityId = "")))
        one("a-both", room("c-both"), room("a-both"), contacts = emptyList())
        one("a", room("a"), room("a"))
    }

    @Test
    fun otherPeopleAndGroupsKeepTheirRows() {
        val group = CommunityRoom(communityId = "g", name = "Garden", memberCount = 5)
        val sam = room("s").copy(chatWith = "k-sam")
        assertEquals(setOf("g", "s", "b-named"), rows(listOf(group, sam, room("b-named"), room("z"))).map { it.room.communityId }.toSet())
        assertEquals(2, rows(listOf(group, group.copy(communityId = "g2"))).size, "a group is nobody's chat")
    }

    @Test
    fun newChatAndPeopleTakeTheSameRoom() {
        for (order in listOf(listOf(room("c-both"), room("a-alone", people = 1)), listOf(room("a-alone", people = 1), room("c-both")))) {
            assertEquals("c-both", ChatsList.chatWith(ann, order, listOf(ann))?.communityId)
            assertEquals("c-both", listOf(ann.copy(chatCommunityId = "")).withChatsFrom(order).single().chatCommunityId)
        }
        assertNull(oneChatOf(emptyList()))
    }

    // ── another id for the open chat ─────────────────────────────────────────────────────────────────────────

    private class Node(var id: String) : ChatApi {
        val asked = mutableListOf<String>()
        val sent = mutableListOf<String>()
        var refuse: NodeRefusal? = null
        val messages = mutableListOf("m-1")
        override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
        override suspend fun open(nodeUrl: String, contactKeyId: String) = ChatCommunity(communityId = id, memberKeyIds = listOf("me", contactKeyId))
        override suspend fun transcript(nodeUrl: String, communityId: String): ChatTranscript {
            asked += communityId
            return ChatTranscript(communityId = id, messages = messages.map { CegChatMessage(attestationId = it, body = "hi", communityId = communityId) }, total = messages.size)
        }
        override suspend fun send(nodeUrl: String, communityId: String, body: String): SendChatMessageResult {
            sent += "$communityId:$body"
            refuse?.let { throw it }
            messages += "m-${messages.size + 1}"
            return SendChatMessageResult(attestationId = messages.last(), communityId = id)
        }
    }

    private fun vm(node: Node) = UserChatViewModel(CIRISApiClient(baseUrl = "http://node.invalid:4243"), { "http://node.invalid:4243" }, node).also { made += it }

    /** A look that outlived its chat came back when Main was gone, and failed whatever test ran next. */
    @Test
    fun aChatWithItsOwnOpensTakesTheirLooksWithIt() {
        var ended = false
        val slow = object : ChatApi by Node("room") {
            override suspend fun find(nodeUrl: String, contactKeyId: String): ai.ciris.mobile.shared.api.FoundChat =
                try { kotlinx.coroutines.awaitCancellation() } finally { ended = true }
        }
        val vm = UserChatViewModel(CIRISApiClient(baseUrl = "http://node.invalid:4243"), { "http://node.invalid:4243" }, slow)
        vm.enter("", "k-ann")
        assertEquals(false, ended)
        stopViewModels(listOf(vm))
        assertTrue(ended, "nothing it asked is still out")
    }

    @Test
    fun anAnswerWithAnotherIdKeepsTheWordsTheDraftAndWhatWasNotSent() {
        val node = Node("old")
        val vm = vm(node)
        vm.enter("old", "k-ann")
        node.refuse = NodeRefusal("chat.message_too_large", "too long", 413)
        vm.setDraft("too long"); vm.send()
        assertEquals(1, vm.unsent.value.size)
        vm.setDraft("half a sen")
        node.refuse = null
        node.id = "new"
        vm.poll()
        assertEquals("new", vm.community.value?.communityId)
        assertEquals("half a sen", vm.draft.value)
        assertEquals(listOf("m-1"), vm.messages.value.map { it.attestationId })
        assertEquals(listOf("too long"), vm.unsent.value.map { it.body })
        vm.retryUnsent(vm.unsent.value.single().id)
        assertEquals("new:too long", node.sent.last(), "what is asked next names the one id")
        assertTrue(vm.unsent.value.isEmpty())
        assertEquals("half a sen", vm.draft.value)
    }

    @Test
    fun aSendAndAnOpenAnsweredWithAnotherIdAreTheSameChatToo() {
        val node = Node("old")
        val vm = vm(node)
        vm.enterRoom("old", "Ann", 2)
        node.id = "new"
        vm.setDraft("hello"); vm.send()
        assertEquals("new", vm.community.value?.communityId)
        assertEquals("new", node.asked.last())
        vm.setDraft("next words")
        vm.enterRoom("old", "Ann", 2)
        assertEquals("next words", vm.draft.value, "coming back by the old id is coming back to the same chat")
        vm.enterRoom("another", "Garden", 5)
        assertEquals("", vm.draft.value, "another room is another chat")
    }

    @Test
    fun aRingUnderAnOldIdIsAnsweredThereAndTheWayBackIsTheOneChat() {
        val ring = IncomingRing(room = "old", callId = "c1", byMember = "node", byPerson = "k-ann", video = false, sinceMs = null)
        val node = Node("new")
        val vm = vm(node)
        // The call is joined by the ring's own room; its way back to the chat is that id, and the node answers the one chat.
        vm.enterRoom(ring.room, "Ann", null)
        assertEquals("old", node.asked.first())
        assertEquals("new", vm.community.value?.communityId)
        assertEquals(1, vm.messages.value.size)
    }
}
