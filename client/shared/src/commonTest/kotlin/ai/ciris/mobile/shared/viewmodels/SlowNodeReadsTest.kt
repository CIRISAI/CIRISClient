package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.SlowNode
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.platform.PollPace
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.testTimeSource
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * **A slow node is never asked for the same list twice at once** (CIRISClient#647). The real view models over the
 * real client, against a node whose answers take 25 s, on virtual time. The ticks here are a clock's, faster than any
 * screen's loop: the view models hold on their own, whoever calls `poll()`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SlowNodeReadsTest {

    // lint: test-scheduler-main -- Main is a StandardTestDispatcher on runTest's scheduler: each test cancels its view models and drains the scheduler ([stop]), so nothing outlives it.
    @AfterTest fun tearDown() { PollPace.clock = kotlin.time.TimeSource.Monotonic; Dispatchers.resetMain() }

    private fun TestScope.slow(ms: Long = 25_000) = SlowNode(this, ms).also { Dispatchers.setMain(StandardTestDispatcher(testScheduler)) }

    private fun chats(client: CIRISApiClient, url: String) = ChatsViewModel(
        object : ChatsApi {
            override suspend fun rooms() = client.listCommunities(url).communities
            override suspend fun notes() = client.readNotes(url)
            override suspend fun agentHistory() = Unit
            override suspend fun contacts() = client.listContacts(url).contacts
            override suspend fun startChat(keyId: String): ChatCommunity = client.startChat(keyId, url)
        },
        hasAgent = { false },
    )
    private fun people(client: CIRISApiClient, url: String) = ContactsViewModel(client, { url })
    private fun chat(client: CIRISApiClient, url: String) = UserChatViewModel(client, { url }, edition = { NodeEdition.EDITION_2 })

    private fun TestScope.every(ms: Long, tick: () -> Unit) = backgroundScope.launch { while (true) { delay(ms); tick() } }

    private fun TestScope.stop(vararg made: ViewModel) {
        made.forEach { it.viewModelScope.coroutineContext.job.cancel() }
        advanceUntilIdle()
    }

    private fun SlowNode.overlapped() = worst.filterValues { it > 1 }

    @Test
    fun theChatsListNeverHasTwoOfTheSameReadOpen() = runTest {
        val slow = slow()
        val vm = chats(slow.client(), slow.node.url)
        vm.refresh()
        every(10_000) { vm.poll(); vm.pollBeside() }
        advanceTimeBy(300_000)
        stop(vm)
        assertEquals(emptyMap(), slow.overlapped(), "asked: ${slow.asked.groupingBy { it.path }.eachCount()}")
        assertTrue(slow.gets("/v1/communities").size in 6..12, "it goes on reading, one at a time: ${slow.gets("/v1/communities").size}")
    }

    /** The two loops of the Chats screen, over an AI assistant that stopped answering after its first answer. */
    @Test
    fun anAssistantThatNeverAnswersDoesNotHoldBackTheRooms() = runTest {
        val slow = slow(200)
        val client = slow.client()
        val url = slow.node.url
        var asks = 0; var open = 0; var worst = 0
        val vm = ChatsViewModel(
            object : ChatsApi {
                override suspend fun rooms() = client.listCommunities(url).communities
                override suspend fun notes() = client.readNotes(url)
                override suspend fun agentHistory() {
                    if (asks++ == 0) return
                    open++; worst = maxOf(worst, open)
                    try { awaitCancellation() } finally { open-- }
                }
                override suspend fun contacts() = client.listContacts(url).contacts
                override suspend fun startChat(keyId: String): ChatCommunity = client.startChat(keyId, url)
            },
            hasAgent = { true },
        )
        PollPace.clock = testTimeSource
        vm.refresh()
        backgroundScope.launch { val pace = PollPace(); while (true) { pace.pause(ChatsViewModel.POLL_MS); vm.poll().join() } }
        backgroundScope.launch { val pace = PollPace(); while (true) { pace.pause(ChatsViewModel.POLL_MS); vm.pollBeside().join() } }
        advanceTimeBy(300_000)
        stop(vm)
        val at = slow.gets("/v1/communities").map { it.atMs }.drop(1)
        assertTrue(at.size >= 28, "the rooms were read ${at.size} times in five minutes")
        assertTrue(at.zipWithNext { a, b -> b - a }.all { it in 10_000..10_300 }, "at their own pace: $at")
        assertEquals(1, worst, "one ask of the assistant is open, for as long as it does not answer")
        assertEquals(emptyMap(), slow.overlapped())
    }

    @Test
    fun peopleNeverHasTwoOfTheSameReadOpen() = runTest {
        val slow = slow()
        val vm = people(slow.client(), slow.node.url)
        vm.load()
        vm.loadGroups()
        every(10_000) { vm.poll() }
        advanceTimeBy(300_000)
        stop(vm)
        assertEquals(emptyMap(), slow.overlapped())
        assertTrue(slow.gets("/v1/contacts").size >= 4)
    }

    @Test
    fun anOpenChatNeverHasTwoOfTheSameReadOpen() = runTest {
        val slow = slow()
        val vm = chat(slow.client(), slow.node.url)
        vm.enterRoom(SlowNode.ROOM, "Allotment", 3)
        every(5_000) { vm.poll() }
        // Every answer is a new one, so the room's files are read again after each.
        every(20_000) { slow.messages += "m-${slow.messages.size + 1}" }
        advanceTimeBy(300_000)
        stop(vm)
        assertEquals(emptyMap(), slow.overlapped())
        assertTrue(slow.asked.count { it.path.endsWith("/messages") } >= 4)
    }

    @Test
    fun theSystemScreenNeverHasTwoOfTheSameReadOpen() = runTest {
        val slow = slow()
        val vm = SystemViewModel(slow.client())
        vm.startPolling()
        advanceTimeBy(300_000)
        stop(vm)
        assertEquals(emptyMap(), slow.overlapped())
        assertTrue(slow.asked.size >= 4)
    }

    @Test
    fun aChatStillJoiningAsksWhereItStandsOnceAtATime() = runTest {
        val slow = slow()
        var open = 0; var worst = 0; var asks = 0
        val vm = UserChatViewModel(slow.client(), { slow.node.url }, chat = object : ai.ciris.mobile.shared.api.ChatApi {
            override suspend fun open(nodeUrl: String, contactKeyId: String): ChatCommunity {
                asks++; open++; worst = maxOf(worst, open)
                try { delay(40_000) } finally { open-- }
                return ChatCommunity(communityId = "pair", state = ChatCommunity.STATE_INVITED)
            }
            override suspend fun transcript(nodeUrl: String, communityId: String) = ai.ciris.mobile.shared.models.chat.ChatTranscript()
            override suspend fun send(nodeUrl: String, communityId: String, body: String) = throw UnsupportedOperationException()
        })
        vm.enter("pair", "k-sam")
        advanceTimeBy(41_000)
        every(15_000) { vm.recheck() }
        advanceTimeBy(300_000)
        stop(vm)
        assertEquals(1, worst)
        assertTrue(asks >= 4, "asked $asks times")
    }

    @Test
    fun chatsPeopleAndAnOpenChatTogetherOpenOneContactsRead() = runTest {
        val slow = slow()
        val client = slow.client()
        val chats = chats(client, slow.node.url); val people = people(client, slow.node.url); val chat = chat(client, slow.node.url)
        val groups = CommunitiesViewModel(client, "community") { slow.node.url }
        chats.refresh(); people.load(); people.loadGroups(); groups.refresh()
        advanceTimeBy(1_000)
        assertEquals(1, slow.gets("/v1/contacts").size)
        assertEquals(1, slow.gets("/v1/communities").size)
        chat.enterRoom(SlowNode.ROOM, "Allotment", 3)
        every(10_000) { chats.poll(); chats.pollBeside(); people.poll() }
        every(5_000) { chat.poll() }
        advanceTimeBy(300_000)
        stop(chats, people, chat, groups)
        assertEquals(null, slow.worst["GET /v1/contacts"]?.takeIf { it > 1 })
        assertEquals(null, slow.worst["GET /v1/communities"]?.takeIf { it > 1 })
    }

    // ── a change the person made is never undone by an answer from before it ─────────────────────────────────

    @Test
    fun aPersonRemovedDoesNotComeBackWhenAReadFromBeforeIsAnswered() = runTest {
        val slow = slow(1_000)
        val vm = people(slow.client(), slow.node.url)
        vm.load()
        advanceTimeBy(5_000)
        val shown = mutableListOf<List<String>>()
        backgroundScope.launch { vm.contacts.collect { l -> shown += l.map { it.keyId } } }
        // The quiet read goes out and hangs; the removal and the read after it are quick.
        slow.answersAfterMs = 20_000
        vm.poll()
        advanceTimeBy(1_000)
        slow.answersAfterMs = 500
        vm.removeContact("k-ann")
        advanceTimeBy(60_000)
        stop(vm)
        assertEquals(listOf("k-sam"), shown.last())
        assertEquals(listOf(listOf("k-ann", "k-sam"), listOf("k-sam")), shown.map { it.sorted() }, "removed once, and never drawn again")
    }

    @Test
    fun aRefreshFromBeforeARemovalDoesNotDrawThePersonAgain() = runTest {
        val slow = slow(1_000)
        val vm = people(slow.client(), slow.node.url)
        vm.load()
        advanceTimeBy(5_000)
        slow.answersAfterMs = 20_000
        val before = vm.refreshContacts()
        advanceTimeBy(1_000)
        slow.answersAfterMs = 500
        vm.removeContact("k-ann")
        advanceTimeBy(5_000)
        assertEquals(listOf("k-sam"), vm.contacts.value.map { it.keyId })
        before.join()
        assertEquals(listOf("k-sam"), vm.contacts.value.map { it.keyId })
        assertEquals(false, vm.contactsLoading.value)
        stop(vm)
    }

    @Test
    fun aChatsPollFromBeforeARefreshDoesNotReplaceItsAnswer() = runTest {
        val slow = slow(1_000)
        val client = slow.client()
        val vm = chats(client, slow.node.url)
        vm.refresh()
        advanceTimeBy(5_000)
        slow.answersAfterMs = 20_000
        vm.poll()
        advanceTimeBy(1_000)
        slow.answersAfterMs = 500
        client.removeContact("k-ann", slow.node.url)
        vm.refresh()
        advanceTimeBy(60_000)
        assertEquals(listOf("k-sam"), vm.names.value.map { it.keyId })
        stop(vm)
    }

    @Test
    fun aSentMessageStaysWhenAPollFromBeforeItIsAnswered() = runTest {
        val slow = slow(1_000)
        val vm = chat(slow.client(), slow.node.url)
        vm.enterRoom(SlowNode.ROOM, "Allotment", 3)
        advanceTimeBy(10_000)
        slow.answersAfterMs = 20_000
        vm.poll()
        advanceTimeBy(1_000)
        slow.answersAfterMs = 500
        vm.setDraft("hello")
        vm.send()
        advanceTimeBy(60_000)
        assertEquals(listOf("m-1", "m-2"), vm.messages.value.map { it.attestationId })
        stop(vm)
    }

    // ── a press ──────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun aPressWhileAReadIsOpenShowsLoadingAndJoinsIt() = runTest {
        val slow = slow(1_000)
        val vm = chats(slow.client(), slow.node.url)
        vm.refresh()
        advanceTimeBy(5_000)
        slow.answersAfterMs = 20_000
        vm.poll()
        advanceTimeBy(1_000)
        vm.refresh()
        assertEquals(ChatsRead.Loading, vm.rooms.value)
        advanceTimeBy(20_000)
        assertTrue(vm.rooms.value is ChatsRead.Ok)
        assertEquals(2, slow.gets("/v1/communities").size)
        stop(vm)
    }
}
