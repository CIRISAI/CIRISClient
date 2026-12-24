package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientConnectRequestsApi
import ai.ciris.mobile.shared.api.ClientContactRequestsApi
import ai.ciris.mobile.shared.api.ContactRequestsApi
import ai.ciris.mobile.shared.models.federation.ContactRequest
import ai.ciris.mobile.shared.models.federation.ContactRequestList
import ai.ciris.mobile.shared.api.ClientContactsApi
import ai.ciris.mobile.shared.api.ContactsApi
import ai.ciris.mobile.shared.models.federation.ConnectRequest
import ai.ciris.mobile.shared.models.federation.FederationPeerListResponse
import ai.ciris.mobile.shared.platform.DebugLogBuffer
import ai.ciris.mobile.shared.viewmodels.PersonRequestNode.Companion.request
import ai.ciris.mobile.shared.viewmodels.PersonRequestNode.Companion.room
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A node that keeps the request (`contacts:connect-request`, from CIRISServer 0.7.7; CIRISClient#646), and one that does not. */
class KeptRequestsWireTest {
    private val node = PersonRequestNode()
    private val client = CIRISApiClient(node.url)
    private val made = mutableListOf<ViewModel>()
    private var feature = true

    private val opens = ContactOpens(
        nodeKeeps = { feature }, kept = ClientConnectRequestsApi(client),
        invitedBy = { n, c, r -> client.listMyInvites(n).waitsFrom(c, r) },
        find = ai.ciris.mobile.shared.api.ClientFindChat(client) { false },
    ) { n, c, id -> client.startChat(c, n, id, connectRequest = feature) }

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined); DebugLogBuffer.clear() }
    @AfterTest fun tearDown() { stopViewModels(made + opens); node.stop(); Dispatchers.resetMain() }

    private fun people(): ContactsViewModel {
        val real = ClientContactsApi(client)
        val api = object : ContactsApi by real { override suspend fun listPeers() = FederationPeerListResponse() }
        node.contacts = """{"contacts":[{"key_id":"ann","contact":true},{"key_id":"bob","contact":true},{"key_id":"person-of-code","contact":true}],"total":3}"""
        return ContactsViewModel(client, { node.url }, api, opens = opens).also { made += it }
    }
    private fun state(c: String) = opens.states.value[ContactOpens.Key(node.url, c)]
    private fun list(vararg r: String) = """{"requests":[${r.joinToString(",")}],"total":${r.size}}"""

    @Test
    fun withoutTheFeatureNothingIsAskedSentOrRead() = runBlocking {
        feature = false
        val vm = people()
        vm.load().join()
        vm.poll()
        vm.addContact("CODE")
        awaitThat("the open") { node.chats.size == 1 }
        delay(200)
        assertEquals(0, node.keptReads.get())
        assertTrue(node.bodies.none { "connect_request" in it }, node.bodies.toString())
    }

    @Test
    fun withItTheAddItselfAsksAndItsRequestIsFollowedWithNoSecondCall() = runBlocking {
        node.addExtra = ""","request":${request("person-of-code", "finding_keys")}"""
        node.kept = list(request("person-of-code", "finding_keys"))
        val vm = people()
        vm.addContact("CODE")
        awaitThat("the request") { state("person-of-code")?.nodeRequestId == "req-person-of-code" }
        assertEquals(RequestStage.SENDING, state("person-of-code")?.stage)
        delay(300)
        assertTrue(""""connect_request":true""" in node.bodies.single(), node.bodies.toString())
        assertTrue(node.chats.isEmpty(), "the node carries on by itself")
        // `request: null`: a device's code, or both already in the chat. Nothing is sent and nothing is said.
        node.addExtra = ""","request":null"""
        node.kept = list()
        vm.addContact("CODE-2")
        awaitThat("the second add") { node.adds.size == 2 && !vm.addBusy.value && state("person-of-code") == null }
        assertTrue(node.chats.isEmpty())
    }

    @Test
    fun theStagesAreReadWithTheRowsAndFeedTheOneState() = runBlocking {
        val vm = people()
        vm.load().join()
        val reads = node.keptReads.get()
        assertEquals(1, reads)
        for ((word, stage) in listOf(
            "preparing" to RequestStage.SENDING, "finding_keys" to RequestStage.SENDING, "sending" to RequestStage.SENDING,
            "held_for_them" to RequestStage.WAITING_FOR_THEM, "delivered" to RequestStage.WAITING_FOR_THEM,
            "declined" to RequestStage.DECLINED, "stopped" to RequestStage.NOT_SENT,
        )) {
            node.kept = list(request("ann", word), request("bob", "delivered").replace("\"out\"", "\"in\""))
            vm.load().join()
            assertEquals(stage, state("ann")?.stage, word)
            awaitThat("the row to say $word") { vm.requests.value["ann"]?.nodeStage == word }
            assertNull(vm.requests.value["bob"], "their own request is an invitation, never one of mine")
        }
        // A word this app does not know changes nothing.
        node.kept = list(request("ann", "teleporting"))
        vm.load().join()
        assertEquals(RequestStage.NOT_SENT, state("ann")?.stage)
        // Gone from the list: ended. And the quiet poll reads it too, once a tick, also while the add card is open.
        node.kept = list()
        val before = node.keptReads.get()
        vm.poll(sheetOpen = true)
        awaitThat("the end") { vm.requests.value["ann"] == null }
        assertEquals(before + 1, node.keptReads.get())
        assertTrue(DebugLogBuffer.entries.value.any { "stage=finding_keys" in it.message && "waits_on=serve_node:no_route" in it.message })
    }

    @Test
    fun tryNowAndCancelNameTheNodesRequestAndCancelStopsOnceItHasLeft() = runBlocking {
        node.kept = list(request("ann", "sending").replace("\"next_try_at\":null", "\"next_try_at\":\"2026-12-22T11:00:00Z\""))
        val vm = people()
        vm.load().join()
        val ann = vm.contacts.value.first { it.keyId == "ann" }
        assertTrue(state("ann")!!.canRetry && state("ann")!!.canCancel)
        vm.requestAgain(ann)
        awaitThat("try") { node.keptActs.toList() == listOf("POST /v1/contacts/connect-requests/req-ann/try") }
        assertTrue(node.chats.isEmpty(), "try now is the node's own, not a second open")
        node.kept = list()
        vm.cancelRequest(ann)
        awaitThat("cancel") { "DELETE /v1/contacts/connect-requests/req-ann" in node.keptActs && state("ann") == null }

        fun of(stage: String) = ChatRequestState.ofNode(ConnectRequest("r", "ann", "out", stage))!!
        assertFalse(of("held_for_them").canCancel, "a mail node has it: it can't be called back")
        assertFalse(of("delivered").canCancel)
        val cancelled = ChatRequestState.ofNode(ConnectRequest("r", "ann", "out", "stopped", reasonId = "connect.cancelled"))!!
        assertTrue(cancelled.canRetry && !cancelled.canCancel, "a cancelled request is not cancelled again")
        assertFalse(of("sending").canRetry, "the node is at it now")
        // Coming back to the app leaves what the node keeps to the node.
        node.kept = list(request("ann", "stopped"))
        vm.load().join()
        opens.onAppForeground()
        delay(200)
        assertTrue(node.chats.isEmpty())
    }

    @Test
    fun aCancelTheNodeRefusesOrNeverAnswersLeavesTheRequestAsTheNodeSaysItIs() = runBlocking {
        // csd-case: CSD-005 cancel_request=done
        // csd-case: CSD-005 cancel_request=refused
        // csd-case: CSD-005 cancel_request=failed
        // csd-case: CSD-091 cancel_request=done
        // csd-case: CSD-091 cancel_request=refused
        // csd-case: CSD-091 cancel_request=failed
        node.answer = { c, _ -> 202 to """{"community_id":null,"request":${request(c, "sending")}}""" }
        node.kept = list(request("ann", "sending"))
        val vm = people()
        vm.load().join()
        val ann = vm.contacts.value.first { it.keyId == "ann" }
        val chat = UserChatViewModel(client, { node.url }, opens = opens).also { made += it }
        opens.start(node.url, "ann", OpenWhy.NEW_CHAT); chat.enter("", "ann")
        awaitThat("the chat follows it") { chat.following.value }
        for (cancel in listOf({ vm.cancelRequest(ann) }, { chat.cancelRequest() })) {
            for (answer in listOf(409 to """{"error":"it has left","reason_id":"connect.already_left"}""", 502 to "")) {
                node.keptAnswer = answer
                val (acts, reads) = node.keptActs.size to node.keptReads.get()
                cancel()
                awaitThat("the act and the read after it") { node.keptActs.size == acts + 1 && node.keptReads.get() == reads + 1 }
                delay(100)
                assertEquals("req-ann", state("ann")?.nodeRequestId, "still the node's, whatever the press hoped")
            }
        }
        node.keptAnswer = 200 to "{}"
        node.kept = list()
        chat.cancelRequest()
        awaitThat("gone") { state("ann") == null }
    }

    @Test
    fun aChatWithNoRoomYetIsFollowedUntilTheRoomIsThere() = runBlocking {
        node.answer = { c, n -> if (n == 1) 202 to """{"community_id":null,"request":${request(c, "finding_keys")}}""" else 200 to room(c).dropLast(1) + ""","already_member":true,"request":null}""" }
        val chat = UserChatViewModel(client, { node.url }, opens = opens).also { made += it }
        opens.start(node.url, "ann", OpenWhy.NEW_CHAT); chat.enter("", "ann")
        // What the chat draws of a request follows the one state by a moment, so it is waited for as well.
        awaitThat("followed") { chat.following.value && chat.request.value?.nodeRequestId != null }
        assertNull(chat.community.value)
        assertNull(chat.refusalReasonId.value, "a 202 is not a failure")
        assertEquals("req-ann", chat.request.value?.nodeRequestId)
        assertTrue(""""connect_request":true""" in node.bodies.single())
        node.rooms = """{"communities":[{"community_id":"room-ann","is_pair_room":true,"chat_with":"ann","member_count":2,"inviter_proven":true}],"total":1}"""
        chat.recheck()
        awaitThat("the room, and no line about the request") { chat.community.value?.communityId == "room-ann" && chat.request.value?.stage == RequestStage.OPEN }
        assertFalse(chat.following.value)
    }

    @Test
    fun acceptingAContactRequestSendsOrJoinsTheRequestToChat() = runBlocking {
        val asks = ContactRequest(grantAttestationId = "g1", requesterKeyId = "person-of-code")
        val real = ClientContactRequestsApi(client)
        val api = object : ContactRequestsApi by real { override suspend fun list(nodeUrl: String) = ContactRequestList(listOf(asks)) }
        fun requests() = ContactRequestsViewModel(api, { node.url }, opens = opens).also { made += it }

        // A node that keeps nothing: the accept, then one open, under one id.
        feature = false
        var vm = requests()
        vm.requestAccept(asks); vm.confirmAccept()
        awaitThat("the open") { node.chats.size == 1 && state("person-of-code")?.stage == RequestStage.OPEN }
        assertEquals(node.adds.single().requestId, node.chats.single().requestId)
        assertEquals("person-of-code", node.chats.single().contact)

        // Their own invitation waits: accepting that has its own sheet, so nothing more goes out.
        opens.clear()
        node.invites = 200 to """{"invites":[{"proposal_id":"p","group_id":"r","is_pair_room":true,"chat_with":"person-of-code"}]}"""
        vm = requests()
        vm.requestAccept(asks); vm.confirmAccept()
        awaitThat("the second accept") { node.adds.size == 2 && !vm.busy.value }
        delay(200)
        assertEquals(1, node.chats.size)

        // A node that keeps requests is asked in the accept itself.
        feature = true
        node.addExtra = ""","request":${request("person-of-code", "sending")}"""
        vm = requests()
        vm.requestAccept(asks); vm.confirmAccept()
        awaitThat("the node's own") { state("person-of-code")?.nodeRequestId == "req-person-of-code" }
        assertTrue(""""connect_request":true""" in node.bodies.last())
        assertEquals(1, node.chats.size)
    }
}
