package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientContactsApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.viewmodels.PersonRequestNode.Companion.hold
import ai.ciris.mobile.shared.viewmodels.PersonRequestNode.Companion.room
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.concurrent.CountDownLatch
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One open per contact, what is known of it, and what is written about it, against a node on a real socket (CIRISClient#646). */
class ContactOpensWireTest {
    private val node = PersonRequestNode()
    private val client = CIRISApiClient(node.url)
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); DebugLogBuffer.clear() }
    @AfterTest fun tearDown() { stopViewModels(made); node.stop(); Dispatchers.resetMain() }

    private val opens = ContactOpens(
        invitedBy = { n, contact, room -> client.listMyInvites(n).waitsFrom(contact, room) },
    ) { n, contact, id -> client.startChat(contact, n, id) }

    private fun chat() = UserChatViewModel(client, { node.url }, opens = opens).also { made += it; if (opens !in made) made += opens }

    private fun people(): ContactsViewModel {
        val real = ClientContactsApi(client)
        val api = object : ContactsApi by real { override suspend fun listPeers() = FederationPeerListResponse() }
        return ContactsViewModel(client, { node.url }, api, opens = opens).also { made += it; if (opens !in made) made += opens }
    }

    private fun state(contact: String) = opens.states.value[ContactOpens.Key(node.url, contact)]
    private fun lines() = DebugLogBuffer.entries.value.filter { it.tag == "ContactRequest" }.map { it.message }

    @Test
    fun aRequestThatIsNotOnScreenStillSaysHowItEnded() = runBlocking {
        val release = CountDownLatch(1)
        node.answer = { c, _ -> if (c == "ann") release.hold(); 200 to if (c == "ann") """{"community_id":"room-ann","member_key_ids":["me"],"state":"invited"}""" else room(c) }
        val chat = chat()
        chat.enter("room-ann", "ann")
        awaitThat("ann's request") { node.chats.size == 1 }
        assertEquals(RequestStage.SENDING, state("ann")?.stage)
        chat.enter("room-bob", "bob")
        awaitThat("bob") { chat.community.value != null }
        release.countDown()
        awaitThat("ann's answer") { state("ann")?.stage == RequestStage.WAITING_FOR_THEM }
        assertEquals("room-bob", chat.community.value?.communityId)
        assertEquals(RequestStage.OPEN, chat.request.value?.stage, "bob's chat draws bob's request")
    }

    @Test
    fun aRefusalIsNotSentWithTheNodesReasonAndNoAnswerIsNotKnown() = runBlocking {
        node.answer = { c, _ -> if (c == "ann") 403 to """{"error":"no","reason_id":"chat.not_a_contact"}""" else 502 to "" }
        val chat = chat()
        chat.enter("room-ann", "ann")
        awaitThat("the refusal") { state("ann")?.stage == RequestStage.NOT_SENT }
        assertEquals("chat.not_a_contact", state("ann")?.reasonId)
        assertEquals("chat.not_a_contact", chat.refusalReasonId.value)
        chat.enter("room-bob", "bob")
        awaitThat("no answer") { state("bob")?.stage == RequestStage.NOT_KNOWN }
        assertNull(state("bob")?.reasonId)
        // Try again, and the node answers: the line goes and the room is there.
        node.answer = { c, _ -> 200 to room(c) }
        chat.requestAgain()
        awaitThat("the room") { chat.community.value?.communityId == "room-bob" }
        assertNull(chat.refusalReasonId.value)
        assertEquals(RequestStage.OPEN, state("bob")?.stage)
    }

    @Test
    fun anAnswerThatCannotBeReadIsNotKnownAndIsLoggedAsAnAnswer() = runBlocking {
        node.answer = { _, _ -> 200 to """{"unexpected":"person-key-aaaaaaaaaaaaaaaaaaaaaaaa"}""" }
        chat().enter("room-ann", "ann")
        awaitThat("an end") { state("ann")?.stage == RequestStage.NOT_KNOWN }
        assertTrue(lines().any { "the answer could not be read" in it }, lines().toString())
        assertFalse(DebugLogBuffer.entries.value.any { "person-key-aaaaaaaaaaaaaaaaaaaaaaaa" in it.message }, "the answer itself is not logged")
    }

    @Test
    fun comingBackAsksOnceForWhatMayNotHaveGoneAndNeverWhileOneRuns() = runBlocking {
        node.answer = { c, _ -> if (c == "bob") 200 to room(c) else 502 to "" }
        val chat = chat()
        chat.enter("room-bob", "bob")
        awaitThat("bob") { state("bob")?.stage == RequestStage.OPEN }
        chat.enter("room-ann", "ann")
        awaitThat("ann fails") { state("ann")?.stage == RequestStage.NOT_KNOWN && !opens.isRunning(node.url, "ann") }
        assertEquals(1, node.chats.count { it.contact == "ann" })

        opens.onAppForeground()
        awaitThat("the second ask to end") { node.chats.count { it.contact == "ann" } == 2 && !opens.isRunning(node.url, "ann") }
        delay(500)
        assertEquals(2, node.chats.count { it.contact == "ann" }, "once per return, never a loop")

        val release = CountDownLatch(1)
        node.answer = { c, _ -> release.hold(); 200 to room(c) }
        opens.onAppForeground()
        chat.onAppForeground()
        awaitThat("the third ask") { node.chats.count { it.contact == "ann" } == 3 }
        opens.onAppForeground()
        delay(300)
        release.countDown()
        awaitThat("the chat on screen takes the answer") { chat.community.value?.communityId == "room-ann" }
        assertEquals(3, node.chats.count { it.contact == "ann" })
        assertEquals(1, node.chats.count { it.contact == "bob" }, "an open conversation is not asked again")
        assertTrue(lines().any { "asked again on return after=" in it })
    }

    @Test
    fun anAddSendsTheRequestUnderOneIdAndNothingPrivateIsWritten() = runBlocking {
        val code = "CIRIS-V4-SECRETCODE-0123456789ABCDEF"
        node.answer = { _, _ -> 200 to """{"community_id":"room-new","member_key_ids":["me"],"freshly_created":true}""" }
        val vm = people()
        vm.addContact(code)
        awaitThat("the request to have gone") { state("person-of-code")?.stage == RequestStage.WAITING_FOR_THEM }
        assertEquals(AddContactOutcome.ADDED, vm.addOutcome.value)
        val id = assertNotNull(node.adds.single().requestId)
        assertTrue(Regex("[a-z0-9]{8}").matches(id), id)
        assertEquals(id, node.chats.single().requestId, "one attempt, one id, on both calls")
        assertEquals("person-of-code", node.chats.single().contact)
        for (step in listOf("add pressed", "contact saved", "open started why=add", "answered after")) {
            assertTrue(lines().any { it.startsWith("request=$id $step") }, "no line for '$step' in ${lines()}")
        }
        val all = DebugLogBuffer.entries.value.joinToString("\n") { it.message }
        assertFalse("SECRETCODE" in all, all)
        assertFalse(lines().any { "person-of-code" in it })
        assertEquals(RequestStage.WAITING_FOR_THEM, vm.requests.value["person-of-code"]?.stage)
    }

    @Test
    fun anAddDoesNotAcceptAnInvitationThatIsWaiting() = runBlocking {
        node.invites = 200 to """{"invites":[{"proposal_id":"p1","group_id":"room-x","is_pair_room":true,"chat_with":"person-of-code"}]}"""
        people().addContact("CIRIS-V4-CODE")
        awaitThat("the add") { lines().any { "their own invitation is waiting" in it } }
        delay(300)
        assertTrue(node.chats.isEmpty(), "accepting has its own sheet")
        assertNull(state("person-of-code"))
    }

    @Test
    fun signingOutEndsTheRequestAndForgetsIt() = runBlocking {
        val release = CountDownLatch(1)
        node.answer = { c, _ -> release.hold(); 200 to room(c) }
        val chat = chat()
        chat.enter("room-ann", "ann")
        awaitThat("the request") { node.chats.size == 1 }
        opens.clear()
        release.countDown()
        delay(300)
        assertTrue(opens.states.value.isEmpty())
        assertNull(chat.community.value)
        assertFalse(chat.loading.value)
    }

    @Test
    fun onceItWentALaterSilenceDoesNotUnsayIt() = runBlocking {
        node.answer = { _, n -> if (n == 1) 200 to """{"community_id":"room-ann","member_key_ids":["me"],"state":"invited"}""" else 502 to "" }
        val chat = chat()
        chat.enter("room-ann", "ann")
        awaitThat("invited") { state("ann")?.stage == RequestStage.WAITING_FOR_THEM && !opens.isRunning(node.url, "ann") }
        chat.recheck()
        awaitThat("the recheck to end") { node.chats.size == 2 && !opens.isRunning(node.url, "ann") }
        assertEquals(RequestStage.WAITING_FOR_THEM, state("ann")?.stage)
        assertTrue(Contact(keyId = "ann", chatStarted = true).conversationKnownOpen())
        assertFalse(Contact(keyId = "ann", chatStarted = true, mutual = false).conversationKnownOpen())
    }
}
