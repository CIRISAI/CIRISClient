package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.ConnectRequestsApi
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.federation.ConnectRequest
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val NODE = "http://node.invalid:4243"
private const val GARDEN = "room-garden"
private const val CHOIR = "room-choir"

/** A node whose answers can be held back and changed while a chat is open. */
private class HeldChat : ChatApi {
    var read: (room: String) -> List<CegChatMessage> = { listOf(said(it, "hi")) }
    var readGate: CompletableDeferred<Unit>? = null
    var readError: Exception? = null
    var sendGate: CompletableDeferred<Unit>? = null
    var sendError: Exception? = null
    var reviseGate: CompletableDeferred<Unit>? = null
    var reviseError: Exception? = null
    val reads = mutableListOf<String>()
    val sent = mutableListOf<Pair<String, String>>()
    val revised = mutableListOf<String>()

    override suspend fun find(nodeUrl: String, contactKeyId: String) = FoundChat(ChatWithPerson.CHAT, "chat-$contactKeyId")
    override suspend fun open(nodeUrl: String, contactKeyId: String) = ChatCommunity(communityId = "chat-$contactKeyId", memberKeyIds = listOf("me", contactKeyId))
    override suspend fun transcript(nodeUrl: String, communityId: String): ChatTranscript {
        reads += communityId
        // As it was asked: an answer that is held back is the answer to its own question.
        val rows = read(communityId)
        readGate?.await()
        readError?.let { throw it }
        return ChatTranscript(communityId = communityId, messages = rows, total = rows.size, ready = true)
    }
    override suspend fun send(nodeUrl: String, communityId: String, body: String): SendChatMessageResult {
        sent += communityId to body
        sendGate?.await()
        sendError?.let { throw it }
        return SendChatMessageResult(attestationId = "sent-${sent.size}", communityId = communityId)
    }
    override suspend fun revise(nodeUrl: String, communityId: String, attestationId: String, op: String, body: String?, reason: String?): String {
        revised += "$op $attestationId"
        reviseGate?.await()
        reviseError?.let { throw it }
        return "revised"
    }

    companion object {
        fun said(room: String, body: String, id: String = "$room/$body") = CegChatMessage(attestationId = id, body = body, communityId = room, mine = true)
    }
}

/** Every opening of a chat is a new visit, and what belongs to one chat stays in it (CSD-091; CIRISClient#701). */
class ChatVisitTest {
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    private fun vm(chat: HeldChat, opens: ContactOpens? = null) =
        UserChatViewModel(CIRISApiClient(baseUrl = NODE), { NODE }, chat, edition = { NodeEdition.EDITION_2 }, opens = opens).also { made += it }

    private fun UserChatViewModel.room(id: String) = enterRoom(id, name = id, memberCount = 3)
    private fun UserChatViewModel.bodies() = messages.value.map { it.body }

    // ── Opening, Refresh, and the reads that nobody asks for ──

    // csd-case: CSD-091 room=ok
    @Test
    fun aChatOpenedAgainIsAskedForAgainAndDoesNotDrawTheLastVisitsRows() {
        val chat = HeldChat()
        val vm = vm(chat)
        for (open in listOf<() -> Unit>({ vm.room(GARDEN) }, { vm.enter("", "k-ann") })) {
            chat.readGate = null
            open()
            assertEquals(listOf("hi"), vm.bodies())
            val gate = CompletableDeferred<Unit>()
            chat.readGate = gate
            open()
            assertTrue(vm.loading.value, "the node was asked and has not answered")
            assertTrue(vm.messages.value.isEmpty(), "what the last visit read is not this one's answer")
            assertFalse(vm.transcriptLoaded.value, "and it is not a chat with no messages")
            gate.complete(Unit)
            assertEquals(listOf("hi"), vm.bodies())
            assertFalse(vm.loading.value)
        }
    }

    @Test
    fun refreshTakesTheOldAnswerDownAndTheReadsNobodyAskedForDoNot() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        val refresh = CompletableDeferred<Unit>()
        chat.readGate = refresh
        vm.refresh()
        assertTrue(vm.loading.value && vm.messages.value.isEmpty() && !vm.transcriptLoaded.value)
        refresh.complete(Unit)
        assertEquals(listOf("hi"), vm.bodies())

        val quiet = CompletableDeferred<Unit>()
        chat.readGate = quiet
        vm.poll()
        assertEquals(listOf("hi"), vm.bodies(), "the 5 s read is out: the rows stay")
        assertFalse(vm.loading.value)
        quiet.complete(Unit)

        val after = CompletableDeferred<Unit>()
        chat.readGate = after
        vm.setDraft("tomatoes")
        vm.send()
        assertEquals(listOf("hi"), vm.bodies(), "the read after their own message is out: the rows stay")
        assertFalse(vm.loading.value)
        assertTrue(vm.transcriptLoaded.value, "and the box stays open")
        after.complete(Unit)
    }

    // csd-case: CSD-091 room=failed
    @Test
    fun theNextQuietReadThatIsAnsweredTakesAFailedReadsLineAway() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        chat.readError = RuntimeException("connection reset")
        vm.refresh()
        assertTrue(vm.readFailed.value)
        assertEquals(CHAT_NO_ANSWER, vm.refusalReasonId.value)
        assertTrue(vm.messages.value.isEmpty(), "a read that failed shows no rows")
        vm.poll()
        assertTrue(vm.readFailed.value, "still no answer")
        chat.readError = null
        vm.poll()
        assertFalse(vm.readFailed.value)
        assertNull(vm.refusalReasonId.value, "the room answered: nothing says that it did not")
        assertEquals(listOf("hi"), vm.bodies())
    }

    @Test
    fun theReadAfterTheirOwnMessageThatFailsIsSaid() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        chat.readError = RuntimeException("connection reset")
        vm.setDraft("tomatoes")
        vm.send()
        assertEquals("", vm.draft.value, "the message was taken")
        assertTrue(vm.unsent.value.isEmpty())
        assertTrue(vm.readFailed.value, "and the room could not be read after it")
        assertEquals(CHAT_NO_ANSWER, vm.refusalReasonId.value)
    }

    @Test
    fun someoneAddedAgainAfterLeavingIsNoLongerToldThatTheyLeft() {
        val chat = HeldChat()
        val vm = vm(chat)
        chat.readError = NodeRefusal(ROOM_LEFT, "you left", 404)
        vm.room(GARDEN)
        assertEquals(ROOM_LEFT, vm.roomGone.value)
        chat.readError = null
        vm.room(GARDEN)
        assertNull(vm.roomGone.value)
        assertEquals(listOf("hi"), vm.bodies())
        chat.readError = NodeRefusal(ROOM_REMOVED, "removed", 404)
        vm.refresh()
        assertEquals(ROOM_REMOVED, vm.roomGone.value)
        assertTrue(vm.messages.value.isEmpty())
        chat.readError = null
        vm.refresh()
        assertNull(vm.roomGone.value, "Refresh finds it out as well")
        assertNull(vm.refusalReasonId.value)
    }

    /** The contact was removed between two visits: the chat goes on as a room, and is read like one that is opened. */
    @Test
    fun aChatWhoseContactEndedBetweenVisitsIsReadAgain() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.enter("", "k-ann")
        val reads = chat.reads.size
        val gate = CompletableDeferred<Unit>()
        chat.readGate = gate
        vm.contactEnded("chat-k-ann", "k-ann", "Ann", 2, onScreen = false)
        assertEquals(reads + 1, chat.reads.size)
        assertTrue(vm.messages.value.isEmpty() && vm.loading.value, "the last visit's rows are not this one's")
        gate.complete(Unit)
        assertEquals(listOf("hi"), vm.bodies())
        vm.contactEnded("chat-k-ann", "k-ann", "Ann", 2, onScreen = true)
        assertEquals(listOf("hi"), vm.bodies(), "one that is on screen when they are removed goes on as it is")
    }

    // ── What belongs to one chat ──

    @Test
    fun aMessageBeingReplacedAndAChosenFileStayInTheirOwnChat() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        vm.startEdit(HeldChat.said(GARDEN, "hi"))
        vm.attach(AttachedFile("file-1", "plan.pdf"))
        vm.room(GARDEN)
        assertEquals("hi", vm.draft.value, "the same chat, opened again: their words are still in the box")
        assertNotNull(vm.editing.value)
        assertNotNull(vm.attached.value)
        vm.room(CHOIR)
        assertEquals("", vm.draft.value)
        assertNull(vm.editing.value, "another chat holds no such message")
        assertNull(vm.attached.value, "nor that file")
        vm.setDraft("hello choir")
        vm.send()
        assertEquals(listOf(CHOIR to "hello choir"), chat.sent)
        assertTrue(chat.revised.isEmpty(), "a new message, not a change of the other chat's")
    }

    @Test
    fun aReplacePressedWhileAMessageGoesOutKeepsItsWordsInTheBox() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        val out = CompletableDeferred<Unit>()
        chat.sendGate = out
        vm.setDraft("tomatoes")
        vm.send()
        val mine = HeldChat.said(GARDEN, "hi")
        vm.startEdit(mine)
        out.complete(Unit)
        assertEquals(listOf(GARDEN to "tomatoes"), chat.sent)
        assertEquals("hi", vm.draft.value, "the message that went out left the box before: these are the words being changed")
        assertEquals(mine, vm.editing.value)
        vm.send()
        assertEquals(1, chat.revised.size)
        assertEquals("", vm.draft.value)
        assertNull(vm.editing.value)
    }

    /**
     * A Replace that got no answer or a no while they were in another chat. Its words were gone and neither chat said so: they
     * wait for their own chat's box, with the message they change, and what became of them is said there.
     */
    @Test
    fun theWordsOfAReplaceThatCameToNothingAreBackInTheBoxOfTheirOwnChat() {
        val unknown = "mobile.chat_send_unknown"
        for ((error, refusal, note) in listOf(
            Triple(RuntimeException("timeout"), null, unknown),
            Triple(NodeRefusal(null, null, 503), null, unknown),
            Triple(NodeRefusal("chat.not_the_author", "no", 403), "chat.not_the_author", null),
        )) for (backBefore in listOf(false, true)) for (pair in listOf(false, true)) {
            val case = "$error, back before the answer: $backBefore, pair: $pair"
            val chat = HeldChat()
            val vm = vm(chat)
            val open = { if (pair) vm.enter("", "k-ann") else vm.room(GARDEN) }
            open()
            val mine = vm.messages.value.single()
            vm.startEdit(mine)
            vm.setDraft("hi all")
            val out = CompletableDeferred<Unit>()
            chat.reviseGate = out
            chat.reviseError = error
            vm.send()
            vm.room(CHOIR)
            vm.setDraft("hello choir")
            if (backBefore) open()
            out.complete(Unit)
            if (!backBefore) {
                assertEquals("hello choir", vm.draft.value, "the choir's box is the choir's: $case")
                assertNull(vm.editing.value, case)
                assertNull(vm.refusalReasonId.value ?: vm.reviseNote.value, "and nothing of the other chat is said here: $case")
                open()
            }
            assertEquals("hi all", vm.draft.value, case)
            assertEquals(mine, vm.editing.value, "still a change of that message, and no new one: $case")
            assertEquals(refusal, vm.refusalReasonId.value, case)
            assertEquals(note, vm.reviseNote.value, case)
            assertTrue(vm.unsent.value.isEmpty(), case)
            assertEquals(1, chat.revised.size, "nothing is sent again by itself: $case")

            chat.reviseError = null
            vm.send()
            assertEquals(List(2) { "supersede ${mine.attestationId}" }, chat.revised, case)
            vm.room(CHOIR)
            open()
            assertEquals("", vm.draft.value, "words that were taken do not come back: $case")
            assertNull(vm.editing.value, case)
        }
    }

    @Test
    fun aReplaceThatCameToNothingWaitsUntilTheBoxIsFree() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        val hi = HeldChat.said(GARDEN, "hi")
        val bye = HeldChat.said(GARDEN, "bye")
        fun replaceThatFailsWhileTheyWriteOn(next: CegChatMessage) {
            val out = CompletableDeferred<Unit>()
            chat.reviseGate = out
            chat.reviseError = RuntimeException("timeout")
            vm.startEdit(hi)
            vm.setDraft("hi all")
            vm.send()
            vm.startEdit(next)
            out.complete(Unit)
            assertEquals(next to next.body, vm.editing.value to vm.draft.value, "what they are writing now stays")
            vm.refresh()
            assertEquals(next, vm.editing.value)
            chat.reviseError = null
        }
        replaceThatFailsWhileTheyWriteOn(bye)
        vm.send()
        vm.refresh()
        assertEquals(hi to "hi all", vm.editing.value to vm.draft.value, "and then the first one is back")
        vm.cancelEdit()
        vm.refresh()
        assertEquals("", vm.draft.value, "once")

        replaceThatFailsWhileTheyWriteOn(hi)
        vm.send()
        vm.refresh()
        assertEquals("", vm.draft.value, "the same message was changed since: the older words are not offered over the newer ones")
    }

    // csd-case: CSD-091 send=failed
    @Test
    fun wordsThatGotNoAnswerWaitInTheirOwnChat() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        vm.setDraft("tomatoes")
        chat.sendGate = CompletableDeferred()
        chat.sendError = RuntimeException("timeout")
        vm.send()
        vm.room(CHOIR)
        vm.setDraft("hello choir")
        chat.sendGate!!.complete(Unit)
        assertEquals("hello choir", vm.draft.value, "the choir's box is the choir's")
        assertTrue(vm.unsent.value.isEmpty())
        assertNull(vm.reviseNote.value, "and nothing of the other chat is said here")
        vm.room(GARDEN)
        val held = vm.unsent.value.single()
        assertEquals("tomatoes", held.body)
        assertEquals(CHAT_NO_ANSWER, held.reasonId, "it isn't known whether it was sent, and nothing is sent again by itself")
        assertEquals(1, chat.sent.size)
    }

    // csd-case: CSD-091 send=failed
    @Test
    fun wordsThatGotNoAnswerStayInTheBoxOrBesideTheNextOnes() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        vm.setDraft("tomatoes")
        chat.sendError = RuntimeException("timeout")
        vm.send()
        assertEquals("tomatoes", vm.draft.value)
        assertTrue(vm.unsent.value.isEmpty())
        assertEquals("mobile.chat_send_unknown", vm.reviseNote.value)

        chat.sendGate = CompletableDeferred()
        vm.send()
        vm.setDraft("and peas")
        chat.sendGate!!.complete(Unit)
        assertEquals("and peas", vm.draft.value, "the next message is not overwritten")
        assertEquals(listOf("tomatoes"), vm.unsent.value.map { it.body }, "and the first is not lost")
        assertEquals(2, chat.sent.size, "nothing is sent again by itself")
    }

    @Test
    fun aSendThatEndsAfterTheyWentElsewhereLeavesTheOtherChatAlone() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        vm.setDraft("tomatoes")
        chat.sendGate = CompletableDeferred()
        vm.send()
        val gate = CompletableDeferred<Unit>()
        chat.readGate = gate
        vm.room(CHOIR)
        chat.sendGate!!.complete(Unit)
        assertTrue(vm.loading.value, "the choir is still being read")
        assertFalse(vm.transcriptLoaded.value)
        gate.complete(Unit)
        assertEquals(CHOIR, vm.messages.value.single().communityId, "and its answer is what is drawn")
        assertFalse(vm.loading.value)
    }

    @Test
    fun theBoxIsEmptiedWhenTheMessageLandsAfterTheChatWasOpenedAgain() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        vm.setDraft("tomatoes")
        chat.sendGate = CompletableDeferred()
        vm.send()
        vm.room(GARDEN)
        chat.sendGate!!.complete(Unit)
        assertEquals("", vm.draft.value, "words that were sent are not offered to be sent again")
        assertEquals(1, chat.sent.size)
    }

    /** One flag served every chat: while a message was on its way in one, the box of every other took no word. */
    @Test
    fun aMessageOnItsWayInOneChatHoldsUpNoOther() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        val slow = CompletableDeferred<Unit>()
        chat.sendGate = slow
        vm.setDraft("tomatoes")
        vm.send()
        assertTrue(vm.sending.value)
        vm.room(CHOIR)
        assertFalse(vm.sending.value, "nothing is on its way here")
        chat.sendGate = null
        vm.setDraft("Tuesday at six")
        vm.send()
        assertEquals(listOf(GARDEN to "tomatoes", CHOIR to "Tuesday at six"), chat.sent)
        assertEquals("", vm.draft.value)
        assertFalse(vm.sending.value)
        vm.room(GARDEN)
        assertTrue(vm.sending.value, "the first one is still out in its own chat")
        vm.setDraft("beans")
        vm.send()
        assertEquals(2, chat.sent.size, "one at a time in each")
        slow.complete(Unit)
        assertFalse(vm.sending.value)
    }

    @Test
    fun aSecondPressIsTheSameMessage() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        vm.setDraft("tomatoes")
        chat.sendGate = CompletableDeferred()
        vm.send()
        vm.send()
        assertEquals(1, chat.sent.size)
        chat.sendGate!!.complete(Unit)
    }

    // csd-case: CSD-091 withdraw=done
    // csd-case: CSD-091 withdraw=refused
    // csd-case: CSD-091 withdraw=failed
    @Test
    fun whatAWithdrawCameToIsSaidInTheChatItWasPressedIn() {
        val no = NodeRefusal("chat.not_the_author", "no", 403)
        for ((error, note, refusal) in listOf(
            Triple(null, "mobile.chat_withdraw_effect_body_kept", null),
            Triple(no, null, "chat.not_the_author"),
            Triple(RuntimeException("timeout"), "mobile.chat_revise_unknown", null),
        )) {
            for (elsewhere in listOf(false, true)) {
                val chat = HeldChat()
                val vm = vm(chat)
                vm.room(GARDEN)
                chat.reviseGate = CompletableDeferred()
                chat.reviseError = error
                vm.revise(HeldChat.said(GARDEN, "hi"), "withdraw")
                if (elsewhere) vm.room(CHOIR)
                chat.reviseGate!!.complete(Unit)
                assertEquals(1, chat.revised.size, "one step, once")
                assertEquals(refusal.takeIf { !elsewhere }, vm.refusalReasonId.value, "elsewhere=$elsewhere")
                assertEquals(note.takeIf { !elsewhere }, vm.reviseNote.value, "the choir is told nothing of it: elsewhere=$elsewhere")
            }
        }
    }

    // csd-case: CSD-091 recant=done
    // csd-case: CSD-091 recant=refused
    // csd-case: CSD-091 recant=failed
    @Test
    fun aRecantSaysWhatItCameTo() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        vm.revise(HeldChat.said(GARDEN, "hi"), "recant")
        assertEquals("mobile.chat_recant_done", vm.reviseNote.value)
        chat.reviseError = NodeRefusal("chat.not_the_author", "no", 403)
        vm.revise(HeldChat.said(GARDEN, "hi"), "recant")
        assertEquals("chat.not_the_author", vm.refusalReasonId.value)
        assertNull(vm.reviseNote.value)
        assertEquals(listOf("hi"), vm.bodies(), "a refused act takes nothing off the page")
        chat.reviseError = RuntimeException("timeout")
        vm.revise(HeldChat.said(GARDEN, "hi"), "recant")
        assertEquals("mobile.chat_revise_unknown", vm.reviseNote.value)
        assertNull(vm.refusalReasonId.value, "no answer is not a no")
    }

    // csd-case: CSD-091 send_again=failed
    @Test
    fun tryAgainWithNoAnswerKeepsTheMessageAndReadsTheRoom() {
        val chat = HeldChat()
        val vm = vm(chat)
        vm.room(GARDEN)
        chat.sendError = NodeRefusal("chat.message_too_large", "too long", 413)
        vm.setDraft("tomatoes")
        vm.send()
        val held = vm.unsent.value.single()
        assertEquals("chat.message_too_large", held.reasonId)
        chat.sendError = RuntimeException("timeout")
        val reads = chat.reads.size
        vm.retryUnsent(held.id)
        assertEquals(CHAT_NO_ANSWER, vm.unsent.value.single().reasonId)
        assertEquals(reads + 1, chat.reads.size, "it may be there: the room is read, and nothing is sent again by itself")
        assertEquals(2, chat.sent.size)
    }

    // ── What a Cancel, a Try now or a Try again of theirs came to ──

    /** Try again sends nothing where the other person's own invitation is here: the page said "Sending your request" of it. */
    @Test
    fun tryAgainWhereTheirInvitationHasArrivedShowsThatAndSendsNothing() {
        var invited = false
        var posts = 0
        val opens = ContactOpens(
            invitedBy = { _, _, _ -> invited },
            find = { _, _ -> FoundChat(if (invited) ChatWithPerson.INVITED_BY_THEM else ChatWithPerson.NONE) },
        ) { _, _, _ -> posts++; throw RuntimeException("timeout") }.also { made += it }
        opens.start(NODE, "k-ann", OpenWhy.NEW_CHAT)
        val vm = vm(HeldChat(), opens)
        vm.enter("", "k-ann")
        assertTrue(vm.following.value, "their request may not have left")
        invited = true
        vm.requestAgain()
        assertEquals(1, posts, "nobody is asked twice")
        assertFalse(vm.following.value)
        assertEquals(ChatWithPerson.INVITED_BY_THEM, vm.looked.value?.state)
    }

    /** The page looks by itself every few seconds. A Try again pressed while that look was out did nothing, without a word. */
    @Test
    fun aTryAgainPressedWhileThePageLooksByItselfIsSentOnceTheLookIsBack() {
        var look: CompletableDeferred<Unit>? = null
        var refuses = true
        var posts = 0
        val opens = ContactOpens(find = { _, _ -> look?.await(); FoundChat(ChatWithPerson.NONE) }) { _, k, _ ->
            posts++
            if (refuses) throw NodeRefusal("chat.not_a_contact", "no", 403)
            ChatCommunity(communityId = "chat-$k", memberKeyIds = listOf("me", k))
        }.also { made += it }
        opens.start(NODE, "k-ann", OpenWhy.NEW_CHAT)
        val vm = vm(HeldChat(), opens)
        vm.enter("", "k-ann")
        assertEquals(RequestStage.NOT_SENT, vm.request.value?.stage)
        assertEquals("chat.not_a_contact", vm.request.value?.reasonId, "refused before the chat was open, and said in it all the same")
        assertTrue(vm.following.value)
        refuses = false
        val out = CompletableDeferred<Unit>()
        look = out
        vm.recheck()
        assertFalse(vm.loading.value, "nobody pressed anything yet")
        vm.requestAgain()
        vm.requestAgain()
        assertTrue(vm.loading.value, "the press is seen")
        assertEquals(1, posts, "and waits for the look")
        look = null
        out.complete(Unit)
        assertEquals(2, posts, "one request, however often it was pressed")
        assertEquals("chat-k-ann", vm.community.value?.communityId)
        assertFalse(vm.loading.value)
    }

    // csd-case: CSD-091 cancel_request=refused
    // csd-case: CSD-091 cancel_request=failed
    @Test
    fun aCancelThatDidNotGoIsSaidInTheChatUntilItIsOpenedAgain() {
        val waits = ConnectRequest(requestId = "req-1", keyId = "k-ann", direction = "out", stage = "held_for_them")
        for ((error, answered) in listOf(NodeRefusal("connect.not_waiting", "no", 409) to true, RuntimeException("timeout") to false)) {
            val kept = object : ConnectRequestsApi {
                override suspend fun list(nodeUrl: String) = listOf(waits)
                override suspend fun tryNow(nodeUrl: String, requestId: String) = Unit
                override suspend fun cancel(nodeUrl: String, requestId: String) = throw error
            }
            val opens = ContactOpens(nodeKeeps = { true }, kept = kept, find = { _, _ -> FoundChat(ChatWithPerson.NONE) }) { _, _, _ -> throw IllegalStateException("nobody is asked here") }
                .also { made += it }
            val vm = vm(HeldChat(), opens)
            opens.follow(NODE, waits)
            vm.enter("", "k-ann")
            assertNull(vm.requestActFailed.value)
            vm.cancelRequest()
            val failed = assertNotNull(vm.requestActFailed.value, "a press that came to nothing says so")
            assertTrue(failed.cancel)
            assertEquals(answered, failed.answered)
            vm.enter("", "k-ann")
            assertNull(vm.requestActFailed.value, "the next visit does not say it again")
        }
    }
}
