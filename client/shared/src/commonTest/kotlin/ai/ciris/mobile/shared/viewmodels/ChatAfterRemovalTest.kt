package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.ConsentWithdrawApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.federation.AddContactResponse
import ai.ciris.mobile.shared.models.federation.AnnounceOwnershipResponse
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.ContactCodeResponse
import ai.ciris.mobile.shared.models.federation.ContactListResponse
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.models.federation.RemoveContactResponse
import ai.ciris.mobile.shared.models.federation.RevokeGrantResponse
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NODE = "http://node.invalid:4243"
private const val ROOM = "room-with-ann"

/**
 * **A contact is removed and the chat stays** (`contacts:remove-ends-contact`, CSD-110 and CSD-091): the row opens as a
 * room, the open chat goes on, and nothing asks the person back.
 */
class ChatAfterRemovalTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain(); PersonNames.forgetAll() }

    private val ann = Contact(keyId = "k-ann", aliasOverride = "Ann")
    private val chat = CommunityRoom(communityId = ROOM, name = "chat", isPairRoom = true, chatWith = "k-ann", memberCount = 2)

    private fun row(room: CommunityRoom = chat, contacts: List<Contact> = emptyList(), keeps: Boolean = true, known: Boolean = true) =
        ChatsList.roomRows(listOf(room), contacts, null, "Someone you haven't named yet", "Conversation", removalKeepsChat = keeps, contactsKnown = known).single()

    // ── the row ──────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun aChatWithoutItsContactOpensAsARoomOnlyWhereTheNodeSaysSo() {
        assertTrue(row().opens)
        assertTrue(row().opensByRoom)
        assertFalse(row(keeps = false).opens, "an older node: as before")
        val withContact = row(contacts = listOf(ann))
        assertTrue(withContact.opens)
        assertFalse(withContact.opensByRoom, "a contact's chat opens through the contact")
        assertFalse(row(chat.copy(unfinishedChat = true)).opens, "a chat that came to nothing is still only removed")
    }

    @Test
    fun beforeTheContactsAreReadAChatNobodyJoinedYetIsNotTakenForARemovedContacts() {
        assertFalse(row(chat.copy(memberCount = 1), known = false).opens)
        assertTrue(row(known = false).opens, "two people are in it: it is a room either way")
        assertTrue(row(chat.copy(memberCount = 1)).opens)
    }

    @Test
    fun itIsTitledByTheNameStillKnownElseTheUnnamedTitleAndNeverAKey() {
        assertEquals("Someone you haven't named yet", row().title)
        PersonNames.learnRoomMembers(mapOf("k-ann" to "Ann R."))
        assertEquals("Ann R.", row().title)
        assertEquals("Annie", row(chat.copy(servedName = "Annie")).title, "the node's own name for it first")
    }

    @Test
    fun addedAgainItIsTheContactsChatAgainListedOnce() {
        val rows = ChatsList.roomRows(listOf(chat), listOf(ann), null, "Someone", "Conversation", removalKeepsChat = true)
        assertEquals(1, rows.size)
        assertEquals("k-ann", rows.single().contact?.keyId)
        assertEquals("Ann", rows.single().title)
        assertFalse(rows.single().opensByRoom)
    }

    // ── the open chat ────────────────────────────────────────────────────────────────────────────────────────

    private class Node(var opened: suspend () -> ChatCommunity = { ChatCommunity(communityId = ROOM, memberKeyIds = listOf("me", "k-ann")) }) : ChatApi {
        val opens = mutableListOf<String>()
        val sent = mutableListOf<String>()
        val left = mutableListOf<String>()
        val read = mutableListOf<String>()
        val messages = mutableListOf("m-1")
        override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
        override suspend fun open(nodeUrl: String, contactKeyId: String): ChatCommunity { opens += contactKeyId; return opened() }
        override suspend fun transcript(nodeUrl: String, communityId: String): ChatTranscript {
            read += communityId
            return ChatTranscript(communityId = communityId, messages = messages.map { CegChatMessage(attestationId = it, body = "hi", communityId = communityId) }, total = messages.size)
        }
        override suspend fun send(nodeUrl: String, communityId: String, body: String): SendChatMessageResult {
            sent += "$communityId:$body"; messages += "m-${messages.size + 1}"
            return SendChatMessageResult(attestationId = messages.last(), communityId = communityId)
        }
        override suspend fun leave(nodeUrl: String, communityId: String) { left += communityId }
    }

    private fun chatVm(node: Node) = UserChatViewModel(CIRISApiClient(baseUrl = NODE), { NODE }, node).also { made += it }

    @Test
    fun theOpenChatGoesOnWithItsWordsAndDraftAndAsksForNobody() {
        val node = Node()
        val vm = chatVm(node)
        vm.enter("derived-id", "k-ann")
        vm.setDraft("half a sen")
        vm.contactEnded("derived-id", "k-ann", "Ann", 2)
        assertEquals(ROOM, vm.community.value?.communityId)
        assertEquals("half a sen", vm.draft.value)
        assertEquals(listOf("m-1"), vm.messages.value.map { it.attestationId })
        assertFalse(vm.loading.value)

        vm.recheck(); vm.refresh(); vm.requestAgain(); vm.onAppForeground(); vm.cancelRequest(); vm.poll()
        assertEquals(listOf("k-ann"), node.opens, "only the open from before the removal")
        assertNull(vm.request.value)

        vm.setDraft("still here"); vm.send()
        assertEquals(listOf("$ROOM:still here"), node.sent)
        assertEquals(listOf("m-1", "m-2"), vm.messages.value.map { it.attestationId })
        vm.leaveRoom()
        assertEquals(listOf(ROOM), node.left)
        assertEquals(ROOM, vm.left.value)
    }

    @Test
    fun comingBackToItEntersTheSameRoomByItsIdAndAsksForNobody() {
        val node = Node()
        val vm = chatVm(node)
        vm.enter("derived-id", "k-ann")
        vm.contactEnded("derived-id", "k-ann", "Ann", 2)
        vm.enterRoom("another-room", "Garden", 5)
        vm.contactEnded("derived-id", "k-ann", "Ann", 2)
        assertEquals(ROOM, vm.community.value?.communityId, "the room the node answered, not the row's derived id")
        val fresh = chatVm(node)
        fresh.contactEnded(ROOM, "k-ann", "Ann", 2)
        assertEquals(ROOM, fresh.community.value?.communityId)
        assertEquals(1, fresh.messages.value.size)
        assertEquals(listOf("k-ann"), node.opens)
    }

    @Test
    fun anOpenThatWasOutWhenTheContactEndedDoesNotTakeTheRoomAway() {
        val gate = CompletableDeferred<ChatCommunity>()
        val node = Node { gate.await() }
        val vm = chatVm(node)
        vm.enter(ROOM, "k-ann")
        vm.contactEnded(ROOM, "k-ann", "Ann", 2)
        assertEquals(ROOM, vm.community.value?.communityId)
        gate.complete(ChatCommunity(communityId = "", state = "invited"))
        assertEquals(ROOM, vm.community.value?.communityId)
        assertFalse(vm.following.value)
        assertEquals(1, vm.messages.value.size)
    }

    @Test
    fun addedAgainTheOpenChatIsTheContactsAgainInTheSameRoom() {
        val node = Node()
        val vm = chatVm(node)
        vm.enter(ROOM, "k-ann")
        vm.contactEnded(ROOM, "k-ann", "Ann", 2)
        vm.enter(ROOM, "k-ann")
        assertEquals(listOf("k-ann", "k-ann"), node.opens)
        assertEquals(ROOM, vm.community.value?.communityId)
        assertEquals(1, vm.messages.value.size)
    }

    // ── who ended ────────────────────────────────────────────────────────────────────────────────────────────

    private class People(var keys: List<String>?) : ContactsApi, ConsentWithdrawApi {
        override suspend fun listContacts(nodeUrl: String) = ContactListResponse(contacts = (keys ?: throw NodeRefusal(null, null, 0)).map { Contact(keyId = it) })
        override suspend fun listPeers() = FederationPeerListResponse()
        override suspend fun addContact(nodeUrl: String, keyId: String) = AddContactResponse(keyId = keyId)
        override suspend fun contactCode(nodeUrl: String, nodes: String?): ContactCodeResponse = throw NodeRefusal(null, null, 0)
        override suspend fun announceThisDevice(nodeUrl: String): AnnounceOwnershipResponse = throw NodeRefusal(null, null, 0)
        override suspend fun removeContact(nodeUrl: String, keyId: String): RemoveContactResponse { keys = keys!! - keyId; return RemoveContactResponse(keyId = keyId) }
        override suspend fun revokeGrant(nodeUrl: String, attestationId: String, token: String?): RevokeGrantResponse = throw NodeRefusal(null, null, 0)
    }

    private fun people(api: People) = ContactsViewModel(CIRISApiClient(baseUrl = NODE), { NODE }, api, api).also { made += it }

    @Test
    fun aContactEndsWhenAListThatNamedThemNoLongerDoes() {
        val api = People(listOf("k-ann", "k-sam"))
        val vm = people(api)
        assertEquals(emptySet(), vm.endedContacts.value)
        vm.load()
        vm.removeContact("k-ann")
        assertEquals(setOf("k-ann"), vm.endedContacts.value, "removed here")
        api.keys = emptyList(); vm.poll()
        assertEquals(setOf("k-ann", "k-sam"), vm.endedContacts.value, "removed on another of the person's devices")
        api.keys = null; vm.refreshContacts()
        assertEquals(setOf("k-ann", "k-sam"), vm.endedContacts.value, "a list that was not read says nothing")
        vm.contactAgain("k-ann")
        assertEquals(setOf("k-sam"), vm.endedContacts.value)
        api.keys = listOf("k-sam"); vm.refreshContacts()
        assertEquals(emptySet(), vm.endedContacts.value, "listed again: a contact again")
        vm.clearSessionState()
        assertEquals(emptySet(), vm.endedContacts.value)
    }
}
