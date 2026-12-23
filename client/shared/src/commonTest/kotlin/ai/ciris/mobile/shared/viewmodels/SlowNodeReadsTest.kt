package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ClientConnectRequestsApi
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
            override suspend fun find(keyId: String) = ai.ciris.mobile.shared.api.FoundChat(ai.ciris.mobile.shared.api.ChatWithPerson.NONE)
            override suspend fun startChat(keyId: String): ChatCommunity = client.startChat(keyId, url)
            override suspend fun leave(communityId: String) { client.leaveCommunity(communityId, url) }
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
                override suspend fun find(keyId: String) = ai.ciris.mobile.shared.api.FoundChat(ai.ciris.mobile.shared.api.ChatWithPerson.NONE)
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

    // ── The requests a node keeps, read beside the rows (CIRISClient#646) ──

    private fun opens(client: CIRISApiClient) = ContactOpens(
        nodeKeeps = { true }, kept = ClientConnectRequestsApi(client), find = ai.ciris.mobile.shared.api.ClientFindChat(client) { false },
    ) { n, c, id -> client.startChat(c, n, id, connectRequest = true) }

    @Test
    fun theKeptRequestsAreReadOneAtATimeWhoeverAsks() = runTest {
        val slow = slow()
        slow.kept["k-ann"] = "stopped"
        val client = slow.client()
        val opens = opens(client)
        val vm = ContactsViewModel(client, { slow.node.url }, opens = opens)
        vm.load()
        var adding = false
        every(60_000) { adding = !adding }
        every(10_000) { vm.poll(sheetOpen = adding) }
        every(35_000) { vm.refresh() }
        every(47_000) { opens.tryAgain(slow.node.url, "k-ann", OpenWhy.RETRY) }
        every(47_500) { opens.tryAgain(slow.node.url, "k-ann", OpenWhy.RETRY) }
        advanceTimeBy(600_000)
        stop(vm, opens)
        assertEquals(1, slow.worst["GET ${SlowNode.KEPT}"], "asked at ${slow.gets(SlowNode.KEPT).map { it.atMs }}")
        assertTrue(slow.gets(SlowNode.KEPT).size >= 10, "it goes on reading: ${slow.gets(SlowNode.KEPT).size}")
        assertTrue(slow.asked.count { it.path.endsWith("/try") } >= 20)
    }

    @Test
    fun anAnswerFromBeforeAPressIsNeverShownAfterIt() = runTest {
        val slow = slow(100)
        val url = slow.node.url
        slow.kept["k-ann"] = "sending"
        val client = slow.client()
        val opens = opens(client)
        val vm = ContactsViewModel(client, { url }, opens = opens)
        fun stage() = opens.states.value[ContactOpens.Key(url, "k-ann")]?.nodeStage
        vm.load()
        advanceTimeBy(5_000)
        assertEquals("sending", stage())

        slow.answersAfterMs = 25_000
        val seen = mutableListOf<String?>()
        backgroundScope.launch { opens.states.collect { seen += stage() } }
        // The list is asked for while the request is stopped, and Try again is pressed before it answers.
        slow.kept["k-ann"] = "stopped"
        vm.poll(sheetOpen = true)
        advanceTimeBy(1_000)
        opens.tryAgain(url, "k-ann", OpenWhy.RETRY)
        advanceTimeBy(60_000)
        assertEquals("preparing", stage())
        assertTrue("stopped" !in seen, "the answer from before the press was shown: $seen")
        assertEquals(3, slow.gets(SlowNode.KEPT).size, "the running read, and one more")

        // Cancel the same way: the list that still names the request must not bring it back.
        slow.kept["k-ann"] = "finding_keys"
        vm.poll(sheetOpen = true)
        advanceTimeBy(1_000)
        opens.cancel(url, "k-ann")
        advanceTimeBy(60_000)
        assertEquals(null, stage())
        assertTrue("finding_keys" !in seen, "$seen")
        assertEquals(5, slow.gets(SlowNode.KEPT).size)
        assertEquals(1, slow.worst["GET ${SlowNode.KEPT}"])
        stop(vm, opens)
    }

    @Test
    fun aChatRemovedWhileTheListIsOutDoesNotComeBack() = runTest {
        val slow = slow(100)
        slow.unfinished = "room-2"
        val vm = chats(slow.client(), slow.node.url)
        fun ids() = (vm.rooms.value as? ChatsRead.Ok)?.value?.map { it.communityId }
        vm.refresh()
        advanceTimeBy(1_000)
        assertEquals(listOf(SlowNode.ROOM, "room-2"), ids())
        slow.answersAfterMs = 25_000
        val seen = mutableListOf<List<String>?>()
        vm.poll()
        advanceTimeBy(1_000)
        vm.removeUnfinished("room-2")
        advanceTimeBy(1_000)
        backgroundScope.launch { vm.rooms.collect { seen += ids() } }
        advanceTimeBy(60_000)
        assertEquals(listOf(SlowNode.ROOM), ids())
        assertTrue(seen.none { it?.contains("room-2") == true }, "$seen")
        stop(vm)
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

    /** On 0.6 an open chat reads its files with every quiet read: messages that answer fast must not pile up a slow file list. */
    @Test
    fun aRoomsFilesAreReadOnceAtATimeWhereTheMessagesAnswerFast() = runTest {
        val slow = slow()
        slow.slowOnly = SlowNode.FILES
        val vm = chat(slow.client(), slow.node.url)
        vm.enterRoom(SlowNode.ROOM, "Allotment", 3)
        every(5_000) { vm.poll() }
        // Leaving the files panel, and Refresh.
        every(12_000) { vm.refreshRoomFiles() }
        every(33_000) { vm.refresh() }
        advanceTimeBy(200_000)
        val shown = vm.timeline.value.mapNotNull { (it as? RoomRow.FileAdded)?.entry?.attestationId }
        stop(vm)
        assertEquals(1, slow.worst["GET ${SlowNode.FILES}"], "asked at ${slow.gets(SlowNode.FILES).map { it.atMs }}")
        assertTrue(slow.gets(SlowNode.FILES).size in 5..9, "it goes on reading: ${slow.gets(SlowNode.FILES).size}")
        assertEquals(listOf("f-1"), shown)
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
            override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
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

    /**
     * EVERY list these screens share, not two of them: the invitations were open two and three times at once on a slow
     * node, asked by People's rows, its requests, the groups' inbox on Chats and a request to a person.
     */
    @Test
    fun everyListTheScreensShareIsOpenOnceWhoeverAsks() = runTest {
        val slow = slow()
        val client = slow.client()
        val url = slow.node.url
        val opens = ContactOpens(
            nodeKeeps = { true }, kept = ClientConnectRequestsApi(client),
            invitedBy = { n, c, r -> client.listMyInvites(n).waitsFrom(c, r) },
            find = ai.ciris.mobile.shared.api.ClientFindChat(client) { false },
        ) { n, c, id -> client.startChat(c, n, id, connectRequest = true) }
        val chats = chats(client, url)
        val people = ContactsViewModel(client, { url }, opens = opens)
        val requests = ContactRequestsViewModel(ai.ciris.mobile.shared.api.ClientContactRequestsApi(client), { url }, opens = opens)
        val inbox = InvitationsViewModel(ai.ciris.mobile.shared.api.ClientMembershipInvites(client) { url })
        val groups = CommunitiesViewModel(client, "community") { url }
        val chat = chat(client, url)
        fun open() {
            chats.refresh(); people.load(); people.loadGroups(); requests.load(); inbox.load(); groups.refresh()
            groups.select(SlowNode.ROOM); chat.enterRoom(SlowNode.ROOM, "Allotment", 3)
        }
        open()
        requests.startPolling()
        every(10_000) { chats.poll(); chats.pollBeside(); people.poll() }
        every(5_000) { chat.poll() }
        // Going from one screen to the other and back, faster than the node answers.
        every(12_000) { open() }
        advanceTimeBy(300_000)
        val shared = slow.worst.filterKeys { it.startsWith("GET ") && !it.endsWith("/messages") }
        stop(chats, people, requests, inbox, groups, chat, opens)
        for (path in listOf("/v1/self/invites", "/v1/notes", "/v1/contacts/requests", SlowNode.KEPT, "/v1/communities/${SlowNode.ROOM}", "/v1/federation/peers")) {
            assertTrue("GET $path" in shared, "$path was never asked: ${shared.keys}")
        }
        assertEquals(emptyMap(), shared.filterValues { it > 1 }, "open more than once at the same time")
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
