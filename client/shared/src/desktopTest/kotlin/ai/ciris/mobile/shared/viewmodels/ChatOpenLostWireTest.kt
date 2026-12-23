package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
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
import kotlin.test.assertNull

/**
 * THE FAULT OF CIRISClient#646, on a real socket and through nothing but the chat's own view model, so this file
 * holds the request a person confirmed: leaving, reopening or opening another chat ended the request that
 * invites the other person, and a node slower than 30 s was never heard.
 */
class ChatOpenLostWireTest {
    private val node = PersonRequestNode()
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    @AfterTest fun tearDown() { stopViewModels(made); node.stop(); Dispatchers.resetMain() }

    private val client = CIRISApiClient(node.url)
    private val opens = ContactOpens(find = ai.ciris.mobile.shared.api.ClientFindChat(client) { false }) { n, c, id -> client.startChat(c, n, id) }.also { made += it }

    private fun vm() = UserChatViewModel(client, { node.url }, opens = opens).also { made += it }
    private fun start(contact: String) = opens.start(node.url, contact, OpenWhy.NEW_CHAT)

    @Test
    fun aChatLeftAndReopenedWhileItIsAskedIsOneRequest() = runBlocking {
        val release = CountDownLatch(1)
        node.answer = { c, _ -> release.hold(); 200 to room(c) }
        val vm = vm()
        start("ann")
        vm.enter("room-ann", "ann")
        awaitThat("the first request") { node.chats.size == 1 }
        vm.enter("room-ann", "ann")
        delay(500)
        release.countDown()
        awaitThat("the room") { vm.community.value != null }
        assertEquals(1, node.chats.size, "reopening joins the request that is out")
        assertEquals("room-ann", vm.community.value?.communityId)
    }

    @Test
    fun anotherChatDoesNotEndTheFirstRequestAndItsLateAnswerIsNotDrawnThere() = runBlocking {
        val releaseAnn = CountDownLatch(1)
        node.answer = { c, _ -> if (c == "ann") releaseAnn.hold(); 200 to room(c) }
        val vm = vm()
        start("ann")
        vm.enter("room-ann", "ann")
        awaitThat("ann's request") { node.chats.size == 1 }
        start("bob")
        vm.enter("room-bob", "bob")
        awaitThat("bob's room") { vm.community.value?.communityId == "room-bob" }
        vm.enter("room-ann", "ann")
        assertNull(vm.community.value)
        delay(500)
        assertEquals(1, node.chats.count { it.contact == "ann" }, "opening bob's chat did not end ann's request")
        node.rooms = """{"communities":[{"community_id":"room-bob","is_pair_room":true,"chat_with":"bob","member_count":2,"inviter_proven":true}],"total":1}"""
        vm.enter("room-bob", "bob")
        awaitThat("bob's room again") { vm.community.value?.communityId == "room-bob" }
        releaseAnn.countDown()
        delay(700)
        assertEquals("room-bob", vm.community.value?.communityId, "ann's late answer is never bob's room")
        assertNull(vm.refusalReasonId.value)
    }

    /** Real time on purpose: the limit that gave up was the client library's own 30 s, which no virtual clock moves. */
    @Test
    fun anAnswerThatTakesLongerThanTheNodesOwnWaitIsHeard() = runBlocking {
        node.answer = { c, _ -> Thread.sleep(33_000); 200 to room(c) }
        val vm = vm()
        start("ann")
        vm.enter("room-ann", "ann")
        awaitThat("an answer or a give-up", ms = 45_000) { vm.community.value != null || vm.refusalReasonId.value != null }
        assertNull(vm.refusalReasonId.value, "the app gave up before the node answered")
        assertEquals("room-ann", vm.community.value?.communityId)
    }
}
