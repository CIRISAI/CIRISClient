package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.PairPhase
import ai.ciris.mobile.shared.models.chat.pairPhase
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import ai.ciris.mobile.shared.ui.screens.chatLeaveOffered
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val AGENT_URL = "http://agent.invalid:8080"
private const val NODE_URL = "http://node.invalid:4243"
private const val PAIR = "pair-community-1"
private const val ROOM = "room-community-9"

/** A node that answers what it is told to and records WHERE each chat call went. */
private class FakeChat(
    var transcriptRefusal: NodeRefusal? = null,
    /** Runs while `open` is in flight — a test switches the active node here. */
    var onOpen: () -> Unit = {},
    /** What `POST /v1/chat` answers, in order; the last answer repeats. Null: the open two-member room. */
    var openAnswers: List<ChatCommunity>? = null,
    /** Refusals `send` throws, one per call in order, before it starts landing. */
    val sendRefusals: MutableList<NodeRefusal> = mutableListOf(),
) : ChatApi {
    val openCalls = mutableListOf<Pair<String, String>>()
    val transcriptCalls = mutableListOf<Pair<String, String>>()
    val sendCalls = mutableListOf<Triple<String, String, String>>()
    /** What the transcript holds; null answers the one "hi". */
    var messages: List<CegChatMessage>? = null
    /** What the transcript read throws when it is not a refusal (a dropped connection). */
    var transcriptError: Exception? = null
    /** Holds a transcript read open until completed. */
    var transcriptGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
    override suspend fun open(nodeUrl: String, contactKeyId: String): ChatCommunity {
        openCalls += nodeUrl to contactKeyId
        onOpen()
        openAnswers?.let { answers -> return answers[minOf(openCalls.size - 1, answers.lastIndex)] }
        return ChatCommunity(communityId = PAIR, memberKeyIds = listOf("me", contactKeyId))
    }

    override suspend fun transcript(nodeUrl: String, communityId: String): ChatTranscript {
        transcriptCalls += nodeUrl to communityId
        transcriptGate?.await()
        transcriptRefusal?.let { throw it }
        transcriptError?.let { throw it }
        val list = messages ?: listOf(CegChatMessage(attestationId = "att-1", body = "hi", communityId = communityId))
        return ChatTranscript(
            communityId = communityId,
            messages = list,
            total = list.size,
            ready = true,
        )
    }

    override suspend fun send(nodeUrl: String, communityId: String, body: String): SendChatMessageResult {
        sendCalls += Triple(nodeUrl, communityId, body)
        sendRefusals.removeFirstOrNull()?.let { throw it }
        return SendChatMessageResult(attestationId = "att-2", communityId = communityId)
    }

    val leaveCalls = mutableListOf<Pair<String, String>>()
    /** What the leave throws, if anything: a refusal, or a dropped connection. */
    var leaveThrows: Exception? = null

    override suspend fun leave(nodeUrl: String, communityId: String) {
        leaveCalls += nodeUrl to communityId
        leaveThrows?.let { throw it }
    }
}

/**
 * CSD-091: the chat routes are the NODE's (`src/contacts_chat.rs`), and a room
 * of more than two is entered by its id — `GET/POST /v1/chat/{id}/messages`
 * serve N-member rooms since CIRISServer#594 — never through `POST /v1/chat`,
 * which is pair-only by construction.
 */
class UserChatViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    /** The real client with the AGENT at its api base, as on a with-AI install; the fake answers every call. */
    private fun vm(chat: FakeChat) = UserChatViewModel(CIRISApiClient(baseUrl = AGENT_URL), { NODE_URL }, chat).also { made += it }

    /** The app's opens on a 0.5 node, where asking again is what finishes a chat that waits ([OpenWhy.FINISH]). */
    private fun opens05(chat: FakeChat) = ContactOpens(find = { n, k -> chat.find(n, k) }, asksToFinish = { true }) { n, k, id -> chat.open(n, k, id) }.also { made += it }
    private fun vm05(chat: FakeChat, opens: ContactOpens) =
        UserChatViewModel(CIRISApiClient(baseUrl = AGENT_URL), { NODE_URL }, chat, opens = opens).also { made += it }

    @Test
    fun aPairRoomIsLookedForAtTheNodeAndReadFromTheSameNode() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.enter(PAIR, "peer-1")
        assertEquals(listOf(NODE_URL to "peer-1"), chat.openCalls, "the open goes to the node, not the agent front door")
        assertEquals(listOf(NODE_URL to PAIR), chat.transcriptCalls)
        assertEquals(PAIR, vm.community.value?.communityId)
        assertEquals(1, vm.messages.value.size)
        assertTrue(vm.transcriptLoaded.value)
    }

    @Test
    fun aRoomOfMoreThanTwoIsEnteredByItsIdAndNeverThroughPostChat() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "Garden club", memberCount = 5)
        assertTrue(chat.openCalls.isEmpty(), "POST /v1/chat is pair-only; a room is not opened through it")
        assertEquals(listOf(NODE_URL to ROOM), chat.transcriptCalls)
        val c = vm.community.value
        assertEquals(ROOM, c?.communityId)
        assertEquals("Garden club", c?.communityName)
        assertEquals(5, vm.memberCount.value, "the header's count comes from the room row, since the transcript carries no roster")
        assertEquals(1, vm.messages.value.size)
    }

    // CIRISClient#371: right after an invitation is accepted the node answers
    // `community.not_found` until the seat is confirmed. The message must land
    // once it is, not vanish.
    @Test
    fun aSendTheNodeRefusesAsNotYetIsTriedAgainUntilItLands() {
        val notYet = NodeRefusal(reasonId = "community.not_found", detail = "seat not confirmed", statusCode = 404)
        val chat = FakeChat(sendRefusals = mutableListOf(notYet, notYet))
        val vm = vm(chat).also { it.sendRetryDelayMs = 0 }
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        vm.setDraft("hello")
        vm.send()
        assertEquals(3, chat.sendCalls.size, "two not-yets, then the one that lands")
        assertEquals("", vm.draft.value, "it landed, so the draft is cleared")
    }

    // CSD-091 `leave`: a person can always leave a room (the owner's ruling, CIRISServer#1071), a
    // two-person chat as much as a room of more. One step, at the node the room was opened on.
    // csd-case: CSD-091 leave=done
    @Test
    fun leaveIsOfferedOnEveryRoomAndLeavesATwoPersonChatAndARoomAlike() {
        assertTrue(chatLeaveOffered(canLeave = true, roomResolved = true, roomGone = null), "a resolved room offers Leave")
        assertFalse(chatLeaveOffered(canLeave = true, roomResolved = false, roomGone = null), "not before the room is resolved")
        assertFalse(chatLeaveOffered(canLeave = true, roomResolved = true, roomGone = "community.left"), "not once the person is out")
        assertFalse(chatLeaveOffered(canLeave = false, roomResolved = true, roomGone = null), "not the chat beside a call")

        val pairChat = FakeChat()
        val pair = vm(pairChat)
        pair.enter(PAIR, "peer-1")
        pair.leaveRoom()
        assertEquals(listOf(NODE_URL to PAIR), pairChat.leaveCalls, "a two-person chat is left by its room id, at the node")
        assertEquals(PAIR, pair.left.value)

        val roomChat = FakeChat()
        val room = vm(roomChat)
        room.enterRoom(ROOM, name = "Garden club", memberCount = 5)
        room.leaveRoom()
        assertEquals(listOf(NODE_URL to ROOM), roomChat.leaveCalls)
        assertEquals(ROOM, room.left.value)
        assertEquals(false, room.leaving.value)
    }

    // csd-case: CSD-091 leave=refused
    @Test
    fun aRefusedLeaveIsDrawnByItsIdAndTheScreenStays() {
        val chat = FakeChat().apply { leaveThrows = NodeRefusal(reasonId = "community.pair_room_fixed", detail = "a pair room is fixed", statusCode = 409) }
        val vm = vm(chat)
        vm.enter(PAIR, "peer-1")
        vm.leaveRoom()
        assertNull(vm.left.value, "refused: still in the room")
        assertEquals("community.pair_room_fixed", vm.refusalReasonId.value)
        assertEquals("a pair room is fixed", vm.refusalDetail.value)
        assertTrue(vm.leaveRefused.value, "the line answers Leave, not the room")
        chat.transcriptRefusal = NodeRefusal(reasonId = "chat.not_a_member", detail = "not on the roster", statusCode = 403)
        vm.readAgain()
        assertFalse(vm.leaveRefused.value, "a refused read is about the room")
    }

    // csd-case: CSD-091 leave=failed
    @Test
    fun aLeaveWithNoAnswerIsNotARefusalAndTheRoomIsReadAgain() {
        val chat = FakeChat().apply { leaveThrows = RuntimeException("timeout") }
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        val readsBefore = chat.transcriptCalls.size
        vm.leaveRoom()
        assertNull(vm.left.value)
        assertNull(vm.refusalReasonId.value, "no answer is never drawn as a refusal")
        assertEquals(LEAVE_UNKNOWN, vm.reviseNote.value)
        assertTrue(chat.transcriptCalls.size > readsBefore, "the room is read again")
    }

    // CSD-091: the app never sends an empty message, so the card keys no `chat.empty_message`.
    @Test
    fun anEmptyOrBlankDraftIsNeverSent() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        for (blank in listOf("", " ", "\n\t  ")) {
            vm.setDraft(blank)
            vm.send()
        }
        assertTrue(chat.sendCalls.isEmpty(), "a blank draft with nothing attached asks the node nothing")
        assertEquals(null, vm.refusalReasonId.value)
    }

    // A SEND THE NODE REFUSES STAYS IN THE CONVERSATION AS NOT SENT (CIRISClient#371). The field report:
    // two messages refused with 404 right after an invitation was accepted, and both vanished.

    // csd-case: CSD-091 send=refused
    // csd-case: CSD-091 send_result=refused
    @Test
    fun aSendTheNodeRefusesOutrightIsHeldAsNotSentWithTheReason() {
        val no = NodeRefusal(reasonId = "chat.not_a_member", detail = "not on the roster", statusCode = 403)
        val chat = FakeChat(sendRefusals = mutableListOf(no))
        val vm = vm(chat).also { it.sendRetryDelayMs = 0 }
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        vm.setDraft("hello")
        vm.send()
        assertEquals(1, chat.sendCalls.size, "a real refusal is not asked twice")
        val held = vm.unsent.value.single()
        assertEquals("hello", held.body, "what the person typed is in the conversation, not lost")
        assertEquals("chat.not_a_member", held.reasonId, "with the node's reason")
        assertEquals("not on the roster", held.detail)
        assertEquals(false, held.sending)
        assertEquals("", vm.draft.value, "and the box is free for the next message")
        assertNull(vm.refusalReasonId.value, "the reason is on the message, not on a banner over the room")
    }

    // csd-case: CSD-091 send=refused
    @Test
    fun aNotYetThatNeverClearsGivesUpAndHoldsTheMessageAsNotSent() {
        val notYet = NodeRefusal(reasonId = "community.not_found", detail = null, statusCode = 409)
        val chat = FakeChat(sendRefusals = MutableList(50) { notYet })
        val vm = vm(chat).also { it.sendRetryDelayMs = 0 }
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        vm.setDraft("hello")
        vm.send()
        assertEquals(SEND_RETRY_TRIES, chat.sendCalls.size)
        val held = vm.unsent.value.single()
        assertEquals("hello", held.body)
        assertEquals("community.not_found", held.reasonId)
        assertEquals(false, held.sending, "the tries ran out: not sent, no longer sending")
        assertEquals("", vm.draft.value)
    }

    // csd-case: CSD-091 send_again=done
    @Test
    fun tryAgainSendsTheHeldMessageAndItLeavesTheUnsentRows() {
        val no = NodeRefusal(reasonId = "community.not_found", detail = null, statusCode = 404)
        // Nine not-yets use up the first send; the tenth call, the person's "Try again", lands.
        val chat = FakeChat(sendRefusals = MutableList(SEND_RETRY_TRIES) { no })
        val vm = vm(chat).also { it.sendRetryDelayMs = 0 }
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        vm.setDraft("first")
        vm.send()
        vm.setDraft("second")
        vm.send()
        assertEquals(listOf("first"), vm.unsent.value.map { it.body }, "the second landed; the first is still held")
        val before = chat.sendCalls.size
        vm.retryUnsent(vm.unsent.value.single().id)
        assertEquals(before + 1, chat.sendCalls.size)
        assertEquals(Triple(NODE_URL, ROOM, "first"), chat.sendCalls.last(), "the same words to the same room on the same node")
        assertTrue(vm.unsent.value.isEmpty(), "it landed")
    }

    // csd-case: CSD-091 send_again=refused
    @Test
    fun tryAgainThatIsRefusedKeepsTheMessageWithTheNewReason() {
        val first = NodeRefusal(reasonId = "chat.not_a_member", detail = "not on the roster", statusCode = 403)
        val second = NodeRefusal(reasonId = "community.dissolved", detail = "the room is closed", statusCode = 409)
        val chat = FakeChat(sendRefusals = mutableListOf(first, second))
        val vm = vm(chat).also { it.sendRetryDelayMs = 0 }
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        vm.setDraft("hello")
        vm.send()
        vm.retryUnsent(vm.unsent.value.single().id)
        val held = vm.unsent.value.single()
        assertEquals("community.dissolved", held.reasonId)
        assertEquals("hello", held.body)
        vm.removeUnsent(held.id)
        assertTrue(vm.unsent.value.isEmpty(), "Remove lets the words go; nothing was written, so nothing is withdrawn")
        assertEquals(2, chat.sendCalls.size, "and nothing is sent by removing")
    }

    // THE PERSON LEFT THE ROOM, OR WAS REMOVED (server 0.6.10): 404 `community.left` / `community.removed`,
    // final. Nothing is tried again; the message and the room both say why.

    // csd-case: CSD-091 send_result=refused:community.left
    @Test
    fun aLeftRoomsSendIsHeldWithTheReasonAndIsNotRetried() {
        val left = NodeRefusal(reasonId = "community.left", detail = "you left room urn:ietf:params:oauth:ckt:sha-256:ROOM", statusCode = 404)
        val chat = FakeChat(sendRefusals = MutableList(20) { left })
        val vm = vm(chat).also { it.sendRetryDelayMs = 0 }
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        vm.setDraft("hello")
        // The node now refuses the room's read as well, as it does for a person who left.
        chat.transcriptRefusal = left
        vm.send()
        assertEquals(1, chat.sendCalls.size, "final: not one retry, though it is a 404")
        val held = vm.unsent.value.single()
        assertEquals("hello", held.body, "the words are kept")
        assertEquals("community.left", held.reasonId, "and the row says why: You left this room.")
        assertTrue(held.final)
        assertNull(held.detail, "the node's English names the room by its id: not drawn")
        assertEquals("community.left", vm.roomGone.value, "the open room says the same line")
        assertEquals("community.left", vm.refusalReasonId.value)
        assertNull(vm.refusalDetail.value)
        assertFalse(vm.loading.value, "not an endless load")
        // Try again is not offered, and pressing it by tag does nothing; Remove still works.
        vm.retryUnsent(held.id)
        assertEquals(1, chat.sendCalls.size)
        val reads = chat.transcriptCalls.size
        vm.poll()
        assertEquals(reads, chat.transcriptCalls.size, "a room the person left is not read again by itself")
        vm.removeUnsent(held.id)
        assertTrue(vm.unsent.value.isEmpty())
    }

    // csd-case: CSD-091 room=ok
    // csd-case: CSD-091 send_result=refused:community.removed
    @Test
    fun aRoomThePersonWasRemovedFromSaysSoOnTheReadAndForgetsItOnAnotherRoom() {
        val removed = NodeRefusal(reasonId = "community.removed", detail = "you were removed from room urn:x", statusCode = 404)
        val chat = FakeChat(transcriptRefusal = removed)
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        assertEquals("community.removed", vm.roomGone.value)
        assertEquals("community.removed", vm.refusalReasonId.value, "the room's line is the reason's own sentence")
        assertNull(vm.refusalDetail.value)
        assertFalse(vm.loading.value)
        // A message sent into it anyway is refused the same way: held with that reason, final, never retried.
        chat.sendRefusals += removed
        vm.setDraft("still here?")
        vm.send()
        assertEquals(1, chat.sendCalls.size)
        val held = vm.unsent.value.single()
        assertEquals("community.removed", held.reasonId)
        assertTrue(held.final)
        vm.retryUnsent(held.id)
        assertEquals(1, chat.sendCalls.size, "Try again is not offered and does nothing")
        chat.transcriptRefusal = null
        vm.enter(PAIR, "contact-1")
        assertNull(vm.roomGone.value, "another room is another answer")
    }

    @Test
    fun onlySeatingIsNotYetFromZeroSixSevenAndTheBareNotFoundIsTheZeroSixSixFallback() {
        assertTrue(sendIsRetryable(NodeRefusal(reasonId = "community.seating", detail = null, statusCode = 409, retryAfterSeconds = 2)))
        assertTrue(sendIsRetryable(NodeRefusal(reasonId = "community.not_found", detail = null, statusCode = 404)), "0.6.6 answered this while a seat was confirmed")
        for (id in listOf("community.left", "community.removed")) {
            assertFalse(sendIsRetryable(NodeRefusal(reasonId = id, detail = null, statusCode = 404)), id)
            assertFalse(sendIsRetryable(NodeRefusal(reasonId = id, detail = null, statusCode = 409, retryAfterSeconds = 2)), "$id is final whatever rides with it")
            assertTrue(roomIsGone(id))
        }
        assertFalse(roomIsGone("community.not_found"))
        assertFalse(roomIsGone(null))
    }

    @Test
    fun renameIsForRoomsOfMoreThanTwo() {
        fun room(count: Int, pair: Boolean = false, served: Boolean = true) =
            ai.ciris.mobile.shared.models.federation.CommunityRoom(communityId = "r", memberCount = count, isPairRoom = pair, labelServed = served)
        assertTrue(roomTakesLabel(room(3)))
        assertFalse(roomTakesLabel(room(2)), "a room of two the node does not call a pair: still no Rename (#423)")
        assertFalse(roomTakesLabel(room(2, pair = true)))
        assertFalse(roomTakesLabel(room(1)))
        assertFalse(roomTakesLabel(room(3, served = false)), "the row carries no `label`: this node takes none")
    }

    @Test
    fun anUnsentMessageBelongsToItsRoomAndIsThereOnComingBack() {
        val no = NodeRefusal(reasonId = "chat.not_a_member", detail = null, statusCode = 403)
        val chat = FakeChat(sendRefusals = mutableListOf(no))
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        vm.setDraft("hello")
        vm.send()
        vm.enter(PAIR, "contact-1")
        assertTrue(vm.unsent.value.isEmpty(), "another room does not show it")
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        assertEquals(listOf("hello"), vm.unsent.value.map { it.body })
    }

    @Test
    fun theNodesOwnNotYetIsTriedAgainAndItsRetryAfterIsTheWait() {
        val seating = NodeRefusal(reasonId = "community.seating", detail = null, statusCode = 409, retryAfterSeconds = 2)
        assertTrue(sendIsRetryable(seating))
        assertTrue(sendIsRetryable(NodeRefusal(reasonId = "node.busy", detail = null, statusCode = 503, retryAfterSeconds = 5)), "a reasoned 503 with Retry-After")
        assertEquals(false, sendIsRetryable(NodeRefusal(reasonId = "chat.not_a_member", detail = null, statusCode = 403, retryAfterSeconds = 5)))
        assertEquals(false, sendIsRetryable(NodeRefusal(reasonId = null, detail = null, statusCode = 503, retryAfterSeconds = 5)), "no reason: not known, never sent again by itself")
        assertEquals(2_000L, sendRetryWaitMs(2, 5_000))
        assertEquals(SEND_RETRY_AFTER_CAP_S * 1000L, sendRetryWaitMs(600, 5_000), "capped")
        assertEquals(5_000L, sendRetryWaitMs(null, 5_000))
    }

    @Test
    // csd-case: CSD-091 send=done
    fun aSendFromARoomAddressesThatRoomAtTheNode() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        vm.setDraft("hello room")
        vm.send()
        assertEquals(listOf(Triple(NODE_URL, ROOM, "hello room")), chat.sendCalls)
        assertEquals("", vm.draft.value, "a landed send clears the draft")
        assertTrue(vm.unsent.value.isEmpty(), "nothing of it is held as not sent")
        assertEquals(2, chat.transcriptCalls.size, "and the room is read again, so the message stands in it")
    }

    @Test
    fun aRefusedRoomReadIsARefusalNotAnEmptyRoom() {
        val chat = FakeChat(transcriptRefusal = NodeRefusal(reasonId = "chat.not_a_member", detail = "not on the roster", statusCode = 403))
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        assertEquals("chat.not_a_member", vm.refusalReasonId.value)
        assertTrue(vm.messages.value.isEmpty())
    }

    @Test
    fun enteringAPairAfterARoomForgetsTheRoomsCount() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 7)
        vm.enter(PAIR, "peer-1")
        assertNull(vm.memberCount.value, "a pair's count is the roster POST /v1/chat returned, never a stale room's")
        assertEquals(PAIR, vm.community.value?.communityId)
    }

    @Test
    fun aRoomIsReadAndWrittenOnTheNodeItWasOpenedOn() {
        // Codex, PR #126: the active node switches while `open()` is in flight.
        // The room exists on A; reading or sending it on B addresses a room
        // that is not there, or worse, one with the same id on another node.
        val nodeA = "http://node-a.invalid:4243"
        val nodeB = "http://node-b.invalid:4243"
        var active = nodeA
        val chat = FakeChat(onOpen = { active = nodeB })
        val vm = UserChatViewModel(CIRISApiClient(baseUrl = AGENT_URL), { active }, chat).also { made += it }
        vm.enter(PAIR, "peer-1")
        assertEquals(listOf(nodeA to "peer-1"), chat.openCalls)
        assertEquals(listOf(nodeA to PAIR), chat.transcriptCalls, "the transcript is read where the room was opened")

        vm.refresh()
        vm.setDraft("hello")
        vm.send()
        assertEquals(listOf(nodeA, nodeA, nodeA), chat.transcriptCalls.map { it.first }, "refresh and the post-send read stay on A")
        assertEquals(listOf(Triple(nodeA, PAIR, "hello")), chat.sendCalls, "the send goes to the room's node, not the newly active one")
    }

    // ── The pair room by invitation (ciris-server 0.5.218, CIRISServer#706) ──

    private fun answer(state: String?, members: List<String>, proposal: String? = null) =
        ChatCommunity(communityId = PAIR, memberKeyIds = members, state = state, proposalId = proposal)

    @Test
    fun theOpenerOfAnInvitedRoomWaitsForThemAndReadsNoTranscript() {
        val chat = FakeChat(openAnswers = listOf(answer("invited", listOf("me"), "prop-1")))
        val vm = vm(chat)
        vm.enter(PAIR, "peer-1")
        assertEquals(PairPhase.WAITING_FOR_THEM, vm.pairPhase.value)
        assertEquals(PAIR, vm.community.value?.communityId)
        assertTrue(chat.transcriptCalls.isEmpty(), "a room nobody else is seated in has no conversation to read")
        assertFalse(vm.transcriptLoaded.value, "waiting is not 'loaded and empty'")
        assertNull(vm.refusalReasonId.value, "waiting is not a refusal")
    }

    @Test
    fun aWaitingRoomCannotSend() {
        val chat = FakeChat(openAnswers = listOf(answer("invited", listOf("me"), "prop-1")))
        val vm = vm(chat)
        vm.enter(PAIR, "peer-1")
        vm.setDraft("anyone there?")
        vm.send()
        assertTrue(chat.sendCalls.isEmpty(), "nothing is sent into a room the other person has not joined")
    }

    @Test
    fun theRoomBecomesANormalRoomWhenTheyAccept() {
        val chat = FakeChat(
            openAnswers = listOf(
                answer("invited", listOf("me"), "prop-1"),
                answer("open", listOf("me", "peer-1"), "prop-1"),
            ),
        )
        val vm = vm(chat)
        vm.enter(PAIR, "peer-1")
        assertEquals(PairPhase.WAITING_FOR_THEM, vm.pairPhase.value)
        vm.recheck()
        assertEquals(listOf(NODE_URL to "peer-1", NODE_URL to "peer-1"), chat.openCalls, "the re-check asks the room's node")
        assertEquals(PairPhase.OPEN, vm.pairPhase.value)
        assertEquals(listOf(NODE_URL to PAIR), chat.transcriptCalls, "an open room reads its transcript")
        assertEquals(1, vm.messages.value.size)
    }

    @Test
    fun refreshOnAWaitingRoomAsksTheNodeAgainInsteadOfReadingATranscript() {
        val chat = FakeChat(openAnswers = listOf(answer("invited", listOf("me"))))
        val vm = vm(chat)
        vm.enter(PAIR, "peer-1")
        vm.refresh()
        assertEquals(2, chat.openCalls.size)
        assertTrue(chat.transcriptCalls.isEmpty())
    }

    @Test
    fun theInviteeWhoAcceptedIsJoiningEvenWhenTheNextAnswerSaysAwaitingInvitation() {
        // At 0.5.218 the joiner's POST /v1/chat answers `accepted` once, then
        // `awaiting_invitation` (the invitation is no longer pending) until the
        // opener's widening replicates back.
        val chat = FakeChat(
            openAnswers = listOf(
                answer("accepted", emptyList(), "prop-9"),
                answer("awaiting_invitation", listOf("peer-1")),
                answer("awaiting_invitation", listOf("peer-1")),
                answer("awaiting_invitation", listOf("me", "peer-1")),
            ),
        )
        val opens = opens05(chat)
        opens.start(NODE_URL, "peer-1", OpenWhy.NEW_CHAT)
        val vm = vm05(chat, opens)
        vm.enter(PAIR, "peer-1")
        assertEquals(PairPhase.JOINING, vm.pairPhase.value)
        vm.recheck()
        assertEquals(PairPhase.JOINING, vm.pairPhase.value, "a person who said yes is never told the other side has not opened it")
        vm.recheck()
        assertEquals(PairPhase.OPEN, vm.pairPhase.value, "seated on the roster is open, whatever `state` says")
        assertEquals(listOf(NODE_URL to PAIR), chat.transcriptCalls)
    }

    @Test
    fun aJoinerWithNoInvitationYetWaitsForTheirSide() {
        val chat = FakeChat(openAnswers = listOf(answer("awaiting_invitation", emptyList())))
        val opens = opens05(chat)
        opens.start(NODE_URL, "peer-1", OpenWhy.NEW_CHAT)
        val vm = vm05(chat, opens)
        vm.enter(PAIR, "peer-1")
        assertEquals(PairPhase.WAITING_FOR_THEIR_SIDE, vm.pairPhase.value)
        assertTrue(chat.transcriptCalls.isEmpty())
    }

    @Test
    fun a0_5_217AnswerWithNoStateBehavesExactlyAsBefore() {
        // A 0.5.217 node: no `state`, no `proposal_id`. Even a one-member
        // roster opens the room and reads the transcript, as it always did.
        val chat = FakeChat(openAnswers = listOf(ChatCommunity(communityId = PAIR, memberKeyIds = listOf("me"))))
        val vm = vm(chat)
        vm.enter(PAIR, "peer-1")
        assertEquals(PairPhase.OPEN, vm.pairPhase.value)
        assertEquals(listOf(NODE_URL to PAIR), chat.transcriptCalls)
        vm.setDraft("hi")
        vm.send()
        assertEquals(1, chat.sendCalls.size)
    }

    @Test
    fun enteringAnotherRoomDoesNotInheritTheLastRoomsWait() {
        val chat = FakeChat(openAnswers = listOf(answer("invited", listOf("me"))))
        val vm = vm(chat)
        vm.enter(PAIR, "peer-1")
        vm.enterRoom(ROOM, name = "Garden club", memberCount = 4)
        assertEquals(PairPhase.OPEN, vm.pairPhase.value)
    }

    @Test
    fun pairPhaseReadsEveryStateAndFallsBackToOpenOnAnUnknownWord() {
        fun c(state: String?, n: Int) = ChatCommunity(communityId = PAIR, memberKeyIds = List(n) { "k$it" }, state = state)
        assertEquals(PairPhase.OPEN, c(null, 1).pairPhase())
        assertEquals(PairPhase.OPEN, c("open", 2).pairPhase())
        assertEquals(PairPhase.WAITING_FOR_THEM, c("invited", 1).pairPhase())
        assertEquals(PairPhase.JOINING, c("accepted", 0).pairPhase())
        assertEquals(PairPhase.WAITING_FOR_THEIR_SIDE, c("awaiting_invitation", 0).pairPhase())
        assertEquals(PairPhase.JOINING, c("awaiting_invitation", 1).pairPhase(acceptedHere = true))
        assertEquals(PairPhase.OPEN, c("awaiting_invitation", 2).pairPhase(), "seated is open")
        assertEquals(PairPhase.OPEN, c("some_future_word", 1).pairPhase(), "an undocumented word must not lock anyone out")
    }

    // ── The open room re-reads itself (CSD-091 §2.3) ──

    private fun two(room: String) = listOf(
        CegChatMessage(attestationId = "att-1", body = "hi", communityId = room),
        CegChatMessage(attestationId = "att-9", body = "are you there?", communityId = room),
    )

    @Test
    fun aPollPublishesANewMessageWithoutEverLoading() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        assertEquals(1, vm.messages.value.size)
        chat.messages = two(ROOM)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        chat.transcriptGate = gate
        vm.poll()
        assertFalse(vm.loading.value, "a quiet read never shows the spinner")
        assertEquals(1, vm.messages.value.size, "the transcript on screen stays while the quiet read is out")
        vm.poll()
        assertEquals(2, chat.transcriptCalls.size, "one poll at a time")
        gate.complete(Unit)
        assertEquals(2, vm.messages.value.size, "the new message arrives without a press")
        assertFalse(vm.loading.value)
        assertNull(vm.refusalReasonId.value)
    }

    @Test
    fun aFailedOrRefusedPollKeepsTheTranscriptAndSetsNoRefusal() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        chat.transcriptRefusal = NodeRefusal(reasonId = "chat.store_unavailable", detail = "x", statusCode = 503)
        vm.poll()
        assertEquals(1, vm.messages.value.size)
        assertNull(vm.refusalReasonId.value, "a refused quiet read draws nothing")
        assertNull(vm.refusalDetail.value)
        chat.transcriptRefusal = null
        chat.transcriptError = IllegalStateException("connection reset")
        vm.poll()
        assertEquals(1, vm.messages.value.size)
        assertNull(vm.refusalDetail.value, "a failed quiet read draws nothing")
        // The person's own Refresh still reports it.
        chat.transcriptError = null
        chat.transcriptRefusal = NodeRefusal(reasonId = "chat.store_unavailable", detail = "x", statusCode = 503)
        vm.refresh()
        assertEquals("chat.store_unavailable", vm.refusalReasonId.value)
    }

    @Test
    fun aReadThatGetsNoAnswerDrawsASentenceAndNeverTheTransportsText() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        chat.transcriptError = IllegalStateException("Connection refused (connect failed)")
        vm.refresh()
        assertEquals(CHAT_NO_ANSWER, vm.refusalReasonId.value)
        assertNull(vm.refusalDetail.value, "the transport's own text is never drawn")
        // A status that names no reason is the same thing: no answer, not a refusal with a blank line.
        chat.transcriptError = null
        chat.transcriptRefusal = NodeRefusal(reasonId = null, detail = "upstream said 502", statusCode = 502)
        vm.refresh()
        assertEquals(CHAT_NO_ANSWER, vm.refusalReasonId.value)
        assertNull(vm.refusalDetail.value)
    }

    @Test
    fun aPollAnsweredAfterTheRoomChangedIsDiscarded() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        chat.messages = two(ROOM)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        chat.transcriptGate = gate
        vm.poll()
        // Another room is entered while the quiet read of the first is out.
        chat.transcriptGate = null
        chat.messages = null
        vm.enterRoom("room-other", name = "", memberCount = 3)
        gate.complete(Unit)
        assertEquals(listOf("room-other"), vm.messages.value.map { it.communityId }, "the first room's late answer is not painted under the second")
    }

    @Test
    fun aPollSendsNothingWhileAReadIsInFlightOrTheRoomIsNotOpen() {
        val chat = FakeChat()
        val vm = vm(chat)
        vm.poll()
        assertTrue(chat.transcriptCalls.isEmpty(), "no room is entered: nothing to read")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        chat.transcriptGate = gate
        vm.enterRoom(ROOM, name = "", memberCount = 3)
        assertEquals(1, chat.transcriptCalls.size)
        vm.poll()
        assertEquals(1, chat.transcriptCalls.size, "the room's own read is out: the poll stands back")
        gate.complete(Unit)
        chat.transcriptGate = null
        vm.poll()
        assertEquals(2, chat.transcriptCalls.size)
    }
}
