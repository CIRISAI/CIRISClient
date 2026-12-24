package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.drive.Note
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.ui.nav.CohortScope
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **The Chats list as a function of its reads** (CSD-110 sections 2.0 and 2.1, CIRISClient#382): the list drawn
 * under the destinations shell. The pure half ([ChatsList]) is every state of the list; the view model half is the
 * reads arriving one by one, and New chat's one write, over a node this test answers for.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChatsListTest {

    private val made = mutableListOf<ViewModel>()

    @BeforeTest
    fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }

    @AfterTest
    fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    // ── what the node holds ──────────────────────────────────────────────────────────────────────────────────

    private val sam = Contact(keyId = "k-sam", aliasOverride = "Sam Rivera")
    private val ann = Contact(keyId = "k-ann", aliasOverride = "Ann Lee")

    /** A 0.6 pair room with Sam. */
    private val samChat = CommunityRoom(
        communityId = "chat:room:v1:sam", name = "chat", cohortScope = "community", memberCount = 2,
        isPairRoom = true, chatWith = "k-sam",
    )
    private val allotment = CommunityRoom(communityId = "chat:room:v1:allot", name = "Allotment", cohortScope = "community", memberCount = 3)
    private val household = CommunityRoom(communityId = "chat:room:v1:home", name = "Rivera household", cohortScope = "family", memberCount = 4)
    /** The room a 0.6 node keeps the notes in: a room of one, which the rooms read lists too. */
    private val selfRoom = CommunityRoom(communityId = "chat:room:v1:self", name = "self", cohortScope = "community", memberCount = 1)

    private fun note(id: String) = Note(attestationId = id, assertedAt = "2026-12-19T09:00:00Z", authorKeyId = "k-me", body = "milk", state = "live")
    private val noNotes = NoteListing(room = "chat:room:v1:self")
    private val someNotes = NoteListing(room = "chat:room:v1:self", notes = listOf(note("n1")))

    private fun rows(
        hasAgent: Boolean = false,
        agent: ChatsRead<Unit> = ChatsRead.NotAsked,
        notes: ChatsRead<NoteListing> = ChatsRead.Ok(noNotes),
        rooms: ChatsRead<List<CommunityRoom>> = ChatsRead.Ok(listOf(samChat, allotment, household, selfRoom)),
        contacts: List<Contact> = listOf(sam, ann),
        filter: CohortScope? = null,
    ) = ChatsList.rows(hasAgent, agent, notes, rooms, contacts, filter, unnamedPerson = "Someone you haven't named yet", unnamedRoom = "Conversation")

    private fun titles(rows: List<ChatsRow>) = rows.map {
        when (it) {
            ChatsRow.Agent -> "<AI assistant>"
            is ChatsRow.Notes -> "<notes>"
            is ChatsRow.Room -> it.title
        }
    }

    // ── the list ─────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun everyConversationIsARowOfOneListInOrderOfName() {
        // csd-case: CSD-110 rooms=ok
        val list = rows()
        assertEquals(
            listOf("<notes>", "Allotment", "Rivera household", "Sam Rivera"), titles(list),
            "notes to self, then a room, a household and a chat between two people in one order, by the title drawn",
        )
    }

    @Test
    fun aChatBetweenTwoPeopleIsTitledByThePersonAndNeverByTheFoundingName() {
        val chat = rows().filterIsInstance<ChatsRow.Room>().single { it.room.communityId == samChat.communityId }
        assertEquals("Sam Rivera", chat.title)
        assertEquals(ChatPeople.Two, chat.people)
        assertEquals(sam, chat.contact)
        assertTrue(chat.opens)
    }

    @Test
    fun theNotesRoomIsTheNotesRowAndNeverASecondRow() {
        val list = rows()
        assertEquals(1, list.count { it is ChatsRow.Notes })
        assertTrue(list.filterIsInstance<ChatsRow.Room>().none { it.room.communityId == selfRoom.communityId })
    }

    @Test
    fun whileTheNotesReadHasNotAnsweredItsRoomIsDrawnAsARoomAndThereIsNoNotesRow() {
        for (notes in listOf<ChatsRead<NoteListing>>(ChatsRead.Loading, ChatsRead.Failed("timeout"), ChatsRead.Refused("drive.delegated_session", null))) {
            val list = rows(notes = notes)
            assertTrue(list.none { it is ChatsRow.Notes }, "no notes row from $notes")
            assertTrue(list.filterIsInstance<ChatsRow.Room>().any { it.room.communityId == selfRoom.communityId }, "the room cannot be told apart under $notes")
            assertEquals(4, list.size, "the rooms the other read answered stay")
        }
    }

    @Test
    fun theNotesRowIsThereBeforeTheFirstNote() {
        val before = rows(notes = ChatsRead.Ok(noNotes)).filterIsInstance<ChatsRow.Notes>().single()
        assertFalse(before.any)
        val after = rows(notes = ChatsRead.Ok(someNotes)).filterIsInstance<ChatsRow.Notes>().single()
        assertTrue(after.any)
    }

    @Test
    fun theAiAssistantIsARowOnlyWhereOneIsAttachedAndItsReadAnswered() {
        assertEquals(ChatsRow.Agent, rows(hasAgent = true, agent = ChatsRead.Ok(Unit)).first(), "first, above the notes")
        assertTrue(rows(hasAgent = true, agent = ChatsRead.Loading).none { it == ChatsRow.Agent })
        assertTrue(rows(hasAgent = true, agent = ChatsRead.Failed("no answer")).none { it == ChatsRow.Agent })
        assertTrue(rows(hasAgent = false, agent = ChatsRead.Ok(Unit)).none { it == ChatsRow.Agent }, "never without an AI assistant attached")
    }

    @Test
    fun aRoomsReadThatFailedGivesNoRoomAndKeepsTheOtherRows() {
        for (rooms in listOf<ChatsRead<List<CommunityRoom>>>(ChatsRead.Loading, ChatsRead.Failed("no answer"), ChatsRead.NotMounted, ChatsRead.Refused("chat.store_unavailable", null))) {
            val list = rows(hasAgent = true, agent = ChatsRead.Ok(Unit), rooms = rooms)
            assertEquals(listOf("<AI assistant>", "<notes>"), titles(list), "under $rooms")
        }
    }

    // ── the circle: a label on every row, and a filter ───────────────────────────────────────────────────────

    @Test
    fun everyRowCarriesTheCircleItsOwnReadServes() {
        val list = rows(hasAgent = true, agent = ChatsRead.Ok(Unit))
        val by = list.associate { titles(listOf(it)).single() to it.circle }
        assertEquals(CohortScope.AGENT, by["<AI assistant>"])
        assertEquals(CohortScope.AGENT, by["<notes>"])
        assertEquals(CohortScope.FAMILY, by["Rivera household"])
        assertEquals(CohortScope.GLOBAL_COMMUNITIES, by["Allotment"])
        assertEquals(CohortScope.GLOBAL_COMMUNITIES, by["Sam Rivera"])
    }

    @Test
    fun aRowThatSendsNoScopeIsInTheCommunitiesCircleByItsTier() {
        // A 0.5 row: `tier`, no `cohort_scope`.
        assertEquals(CohortScope.GLOBAL_COMMUNITIES, ChatsList.circleOf(CommunityRoom(communityId = "r", tier = "affiliations")))
        assertEquals(CohortScope.GLOBAL_COMMUNITIES, ChatsList.circleOf(CommunityRoom(communityId = "r", cohortScope = "something-new")))
    }

    @Test
    fun aFilterKeepsOnlyItsCircleAndEveryRowKeepsItsOwn() {
        val family = rows(filter = CohortScope.FAMILY)
        assertEquals(listOf("Rivera household"), titles(family))
        assertTrue(family.all { it.circle == CohortScope.FAMILY })
        assertEquals(listOf("<notes>"), titles(rows(filter = CohortScope.AGENT)))
        assertEquals(listOf("Allotment", "Sam Rivera"), titles(rows(filter = CohortScope.GLOBAL_COMMUNITIES)))
    }

    @Test
    fun theFilterOffersOnlyCirclesAConversationCanBeIn() {
        assertEquals(listOf(CohortScope.AGENT, CohortScope.FAMILY, CohortScope.GLOBAL_COMMUNITIES), ChatsList.FILTERS)
    }

    // ── the sentence for nothing ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun nothingIsSaidOnlyWhenEveryReadAnsweredWithNothing() {
        val none = ChatsRead.Ok(emptyList<CommunityRoom>())
        assertTrue(ChatsList.nothing(false, ChatsRead.Ok(noNotes), none))
        assertTrue(ChatsList.nothing(false, ChatsRead.Ok(noNotes), ChatsRead.Ok(listOf(selfRoom))), "the notes room is not a conversation of its own")
        assertFalse(ChatsList.nothing(false, ChatsRead.Ok(someNotes), none), "a note is something")
        assertFalse(ChatsList.nothing(false, ChatsRead.Ok(noNotes), ChatsRead.Ok(listOf(allotment))))
        assertFalse(ChatsList.nothing(false, ChatsRead.Loading, none), "a read that is out is not nothing")
        assertFalse(ChatsList.nothing(false, ChatsRead.Failed("x"), none), "a read that failed is not nothing")
        assertFalse(ChatsList.nothing(false, ChatsRead.Ok(noNotes), ChatsRead.Failed("x")))
        assertFalse(ChatsList.nothing(false, ChatsRead.Ok(noNotes), ChatsRead.NotMounted))
        assertFalse(ChatsList.nothing(true, ChatsRead.Ok(noNotes), none), "an attached AI assistant's conversation is always a row")
    }

    @Test
    fun aPickedCircleSaysItHoldsNothingOnlyWhenEveryReadAnswered() {
        val rooms = ChatsRead.Ok(listOf(allotment))
        assertTrue(ChatsList.answered(false, ChatsRead.NotAsked, ChatsRead.Ok(noNotes), rooms))
        assertFalse(ChatsList.answered(false, ChatsRead.NotAsked, ChatsRead.Failed("x"), rooms))
        assertFalse(ChatsList.answered(true, ChatsRead.Loading, ChatsRead.Ok(noNotes), rooms))
        assertTrue(ChatsList.answered(true, ChatsRead.Ok(Unit), ChatsRead.Ok(noNotes), rooms))
    }

    // ── a refusal, a route that is not there, a failure ──────────────────────────────────────────────────────

    @Test
    fun aRefusalARouteThatIsNotMountedAndAFailureAreThreeStates() {
        assertIs<ChatsRead.Refused>(ChatsList.failure<Unit>(NodeRefusal("chat.store_unavailable", "x", 503), mountable = true))
        assertIs<ChatsRead.NotMounted>(ChatsList.failure<Unit>(NodeRefusal(null, null, 404), mountable = true))
        assertIs<ChatsRead.Failed>(ChatsList.failure<Unit>(NodeRefusal(null, null, 404)), "only the rooms read reads a bare 404 as a route")
        assertIs<ChatsRead.Failed>(ChatsList.failure<Unit>(NodeRefusal(null, "bad gateway", 502), mountable = true))
        assertIs<ChatsRead.Failed>(ChatsList.failure<Unit>(RuntimeException("timeout"), mountable = true))
    }

    // ── a pair whose contact is gone ─────────────────────────────────────────────────────────────────────────

    @Test
    fun aPairWhoseContactIsGoneIsListedAndDoesNotOpen() {
        val row = rows(contacts = emptyList()).filterIsInstance<ChatsRow.Room>().single { it.room.isPair }
        assertNull(row.contact)
        assertFalse(row.opens)
        assertEquals("Someone you haven't named yet", row.title, "never a key or the room's id")
    }

    // ── the view model, over a node this test answers for ────────────────────────────────────────────────────

    private class Node(
        var rooms: () -> List<CommunityRoom> = { emptyList() },
        var notes: () -> NoteListing = { NoteListing() },
        var agent: () -> Unit = {},
        var contacts: () -> List<Contact> = { emptyList() },
        var start: suspend (String) -> ChatCommunity = { ChatCommunity(communityId = "chat:room:v1:new") },
    ) : ChatsApi {
        val asked = mutableListOf<String>()
        override suspend fun rooms(): List<CommunityRoom> { asked += "rooms"; return rooms.invoke() }
        override suspend fun notes(): NoteListing { asked += "notes"; return notes.invoke() }
        override suspend fun agentHistory() { asked += "agent"; agent.invoke() }
        override suspend fun contacts(): List<Contact> { asked += "contacts"; return contacts.invoke() }
        override suspend fun find(keyId: String) = ai.ciris.mobile.shared.api.FoundChat(ai.ciris.mobile.shared.api.ChatWithPerson.NONE)
        override suspend fun startChat(keyId: String): ChatCommunity { asked += "start:$keyId"; return start.invoke(keyId) }
    }

    private fun vm(node: Node, hasAgent: Boolean = false) = ChatsViewModel(node, hasAgent = { hasAgent }).also { made += it }

    @Test
    fun aReadThatFailedIsItsOwnStateBesideTheOthers() {
        // csd-case: CSD-110 notes=failed
        val node = Node(rooms = { listOf(samChat) }, notes = { throw NodeRefusal(null, "bad gateway", 502) }, contacts = { listOf(sam) })
        val vm = vm(node)
        vm.refresh()
        assertIs<ChatsRead.Ok<List<CommunityRoom>>>(vm.rooms.value)
        assertNull(assertIs<ChatsRead.Failed>(vm.notes.value).message, "the node's own words for it are for the log")
        assertEquals(ChatsRead.NotAsked, vm.agent.value, "the AI assistant's route is asked only where one is attached")
        assertFalse("agent" in node.asked)
    }

    @Test
    fun theAiAssistantsReadIsAskedWhereOneIsAttached() {
        // csd-case: CSD-110 agent=ok
        val node = Node()
        val vm = vm(node, hasAgent = true)
        vm.refresh()
        assertTrue("agent" in node.asked)
        assertIs<ChatsRead.Ok<Unit>>(vm.agent.value)
    }

    @Test
    fun theRoomsReadTellsARouteThatIsNotMounted() {
        // csd-case: CSD-110 rooms.kind=not_mounted
        val vm = vm(Node(rooms = { throw NodeRefusal(null, null, 404) }))
        vm.refresh()
        assertEquals(ChatsRead.NotMounted, vm.rooms.value)
    }

    @Test
    fun pickingAFilterAsksNothing() {
        val node = Node()
        val vm = vm(node)
        vm.refresh()
        val before = node.asked.toList()
        vm.setFilter(CohortScope.FAMILY)
        vm.setFilter(null)
        assertEquals(before, node.asked, "a filter is local: no read and no write")
    }

    @Test
    fun pickingAPersonWithAChatReturnsItAndSendsNothing() {
        val node = Node(rooms = { listOf(samChat, allotment) }, contacts = { listOf(sam, ann) })
        val vm = vm(node)
        vm.refresh()
        vm.newChat()
        var opened: String? = null
        vm.pick(sam) { _, room -> opened = room }
        assertEquals(samChat.communityId, opened)
        assertNull(vm.confirming.value, "no sheet in front of opening a chat that exists")
        assertTrue(node.asked.none { it.startsWith("start") })
    }

    @Test
    fun pickingAPersonWithoutAChatOpensTheSheetAndSendsNothingUntilItsConfirm() {
        val node = Node(rooms = { listOf(samChat) }, contacts = { listOf(sam, ann) })
        val vm = vm(node)
        vm.refresh()
        vm.newChat()
        vm.pick(ann) { _, _ -> error("there is no chat to open") }
        assertEquals(ann, vm.confirming.value)
        assertTrue(node.asked.none { it.startsWith("start") }, "a pick is never the confirm")
        vm.cancelStart()
        assertNull(vm.confirming.value)
        assertTrue(node.asked.none { it.startsWith("start") })
    }

    @Test
    fun beforeTheRoomsReadAnsweredAPickDoesNothing() {
        val gate = CompletableDeferred<List<CommunityRoom>>()
        val node = object : ChatsApi {
            var started = 0
            var says = ai.ciris.mobile.shared.api.ChatWithPerson.NOT_KNOWN
            override suspend fun rooms() = gate.await()
            override suspend fun notes() = NoteListing()
            override suspend fun agentHistory() {}
            override suspend fun contacts() = listOf(ann)
            override suspend fun find(keyId: String) = ai.ciris.mobile.shared.api.FoundChat(says)
            override suspend fun startChat(keyId: String): ChatCommunity { started++; return ChatCommunity(communityId = "x") }
        }
        val vm = ChatsViewModel(node, hasAgent = { false }).also { made += it }
        vm.refresh()
        vm.newChat()
        assertEquals(ChatsRead.Loading, vm.rooms.value)
        // csd-case: CSD-110 look=failed
        vm.pick(ann) { _, _ -> error("nothing opens") }
        assertNull(vm.confirming.value, "whether a chat exists is not known, so neither the chat nor the sheet")
        assertEquals(0, node.started)
        gate.complete(emptyList())
        node.says = ai.ciris.mobile.shared.api.ChatWithPerson.NONE
        vm.pick(ann) { _, _ -> error("there is no chat to open") }
        assertEquals(ann, vm.confirming.value, "once the read answered with no chat, the sheet")
    }

    @Test
    fun theConfirmFoundsTheChatOnceAndLeavesForIt() {
        // csd-case: CSD-110 start=done
        val node = Node(rooms = { emptyList() }, contacts = { listOf(ann) })
        val vm = vm(node)
        vm.refresh()
        vm.newChat()
        vm.pick(ann) { _, _ -> }
        var left: Pair<Contact, ChatCommunity>? = null
        vm.confirmStart { contact, chat -> left = contact to chat }
        assertEquals(listOf("start:k-ann"), node.asked.filter { it.startsWith("start") })
        assertEquals(ann, assertNotNull(left).first)
        assertEquals("chat:room:v1:new", left!!.second.communityId)
        assertFalse(vm.picking.value, "New chat closes behind the chat it founded")
        assertEquals(ChatStart.None, vm.startResult.value)
    }

    @Test
    fun aSheetPutAwayWhileTheStartIsOutTakesNobodyToTheChat() {
        val out = CompletableDeferred<ChatCommunity>()
        val node = Node(contacts = { listOf(ann) }, start = { out.await() })
        val vm = vm(node)
        vm.refresh()
        vm.newChat()
        vm.pick(ann) { _, _ -> }
        var left = false
        vm.confirmStart { _, _ -> left = true }
        vm.cancelStart()
        val before = node.asked.count { it == "rooms" }
        out.complete(ChatCommunity(communityId = "chat:room:v1:new"))
        assertFalse(left, "the person is somewhere else by now")
        assertEquals(before + 1, node.asked.count { it == "rooms" }, "the list is read again: the chat is in it")
        assertEquals(listOf("start:k-ann"), node.asked.filter { it.startsWith("start") })
        assertTrue(vm.starting.value.isEmpty())
    }

    @Test
    fun aStartOfTheLastVisitThatFailsIsNotSaidInThisOneAndClosesNoSheetOfIt() {
        for (no in listOf(NodeRefusal("chat.not_a_contact", "not a contact", 403), RuntimeException("timeout"))) {
            val out = CompletableDeferred<ChatCommunity>()
            val node = Node(contacts = { listOf(ann, sam) }, start = { out.await() })
            val vm = vm(node)
            vm.enter()
            vm.newChat()
            vm.pick(ann) { _, _ -> }
            vm.confirmStart { _, _ -> error("nobody is taken anywhere") }
            vm.enter()
            assertNull(vm.confirming.value, "Chats was opened again: its sheet belongs to the visit before")
            vm.newChat()
            vm.pick(sam) { _, _ -> }
            assertEquals(sam, vm.confirming.value)
            out.completeExceptionally(no)
            assertEquals(sam, vm.confirming.value, "$no: this sheet is about someone else")
            assertEquals(ChatStart.None, vm.startResult.value, "$no")
            assertTrue(vm.starting.value.isEmpty())
        }
    }

    /** One start at a time was the rule for everybody: the next person's confirm did nothing, and nothing said so. */
    @Test
    fun aStartForSomeoneElseDoesNotWaitForTheOneThatIsOutAndNeitherIsSentTwice() {
        val toAnn = CompletableDeferred<ChatCommunity>()
        val toSam = CompletableDeferred<ChatCommunity>()
        val node = Node(contacts = { listOf(ann, sam) }, start = { if (it == "k-ann") toAnn.await() else toSam.await() })
        val vm = vm(node)
        val left = mutableListOf<Contact>()
        vm.refresh()
        vm.newChat()
        vm.pick(ann) { _, _ -> }
        repeat(2) { vm.confirmStart { who, _ -> left += who } }
        vm.cancelStart()
        vm.pick(sam) { _, _ -> }
        assertEquals(sam, vm.confirming.value)
        repeat(2) { vm.confirmStart { who, _ -> left += who } }
        assertEquals(listOf("start:k-ann", "start:k-sam"), node.asked.filter { it.startsWith("start") })
        assertEquals(setOf("k-ann", "k-sam"), vm.starting.value)
        toAnn.complete(ChatCommunity(communityId = "chat:room:v1:ann"))
        assertEquals(sam, vm.confirming.value, "her answer closes nobody else's sheet")
        toSam.complete(ChatCommunity(communityId = "chat:room:v1:sam-new"))
        assertEquals(listOf(sam), left)
        assertTrue(vm.starting.value.isEmpty())
    }

    @Test
    fun aRefusedStartStaysOnTheListWithItsReason() {
        // csd-case: CSD-110 start=refused
        // csd-case: CSD-110 start_result=refused
        val node = Node(contacts = { listOf(ann) }, start = { throw NodeRefusal("chat.not_a_contact", "not a contact", 403) })
        val vm = vm(node)
        vm.refresh()
        vm.newChat()
        vm.pick(ann) { _, _ -> }
        var left = false
        vm.confirmStart { _, _ -> left = true }
        assertFalse(left)
        assertTrue(vm.picking.value)
        assertEquals(ChatStart.Refused("chat.not_a_contact", "not a contact"), vm.startResult.value)
        assertEquals(1, node.asked.count { it == "rooms" }, "a refusal is an answer: nothing is read again")
    }

    @Test
    fun aStartWithNoAnswerSaysSoAndReadsTheRoomsAgain() {
        // csd-case: CSD-110 start=failed
        // csd-case: CSD-110 start_result=failed
        val node = Node(contacts = { listOf(ann) }, start = { throw RuntimeException("timeout") })
        val vm = vm(node)
        vm.refresh()
        vm.newChat()
        vm.pick(ann) { _, _ -> }
        var left = false
        vm.confirmStart { _, _ -> left = true }
        assertFalse(left)
        assertTrue(vm.startResult.value is ChatStart.NotKnown)
        assertEquals(2, node.asked.count { it == "rooms" }, "it is not known whether the chat was founded, so the rooms are read again")
    }

    @Test
    fun closingNewChatDropsThePeopleAndWhatTheLastStartLeft() {
        val node = Node(contacts = { listOf(ann) }, start = { throw RuntimeException("timeout") })
        val vm = vm(node)
        vm.refresh()
        vm.newChat()
        vm.pick(ann) { _, _ -> }
        vm.confirmStart { _, _ -> }
        vm.closeNewChat()
        assertFalse(vm.picking.value)
        assertEquals(ChatsRead.NotAsked, vm.people.value)
        assertEquals(ChatStart.None, vm.startResult.value)
    }

    @Test
    fun theQuietReadBringsANewChatAndAFailedOneChangesNothing() {
        var listed = listOf(allotment)
        var fail = false
        val node = Node(rooms = { if (fail) throw RuntimeException("timeout") else listed }, contacts = { listOf(sam) })
        val vm = vm(node)
        vm.refresh()
        listed = listOf(allotment, samChat)
        vm.poll()
        assertEquals(ChatsRead.Ok(listOf(allotment, samChat)), vm.rooms.value, "a chat somebody else started appears without a press")
        fail = true
        vm.poll()
        assertEquals(ChatsRead.Ok(listOf(allotment, samChat)), vm.rooms.value, "a quiet read that failed does not blank the list")
        vm.refresh()
        assertIs<ChatsRead.Failed>(vm.rooms.value, "a read the person asked for says that it failed")
        vm.poll()
        assertIs<ChatsRead.Failed>(vm.rooms.value, "and a quiet read that fails leaves that said")
        fail = false
        vm.poll()
        assertIs<ChatsRead.Ok<List<CommunityRoom>>>(vm.rooms.value, "a quiet read that answers heals it")
    }

    /** The rows stayed without a word when the list's own read failed: a list that went stale looked like a fresh one. */
    @Test
    fun aListThatCouldNotBeRefreshedSaysSoUntilItIs() {
        var rooms = true
        var notes = true
        val node = Node(rooms = { if (rooms) listOf(allotment) else throw RuntimeException("timeout") }, notes = { if (notes) someNotes else throw RuntimeException("timeout") })
        val vm = vm(node)
        vm.refresh()
        assertFalse(vm.notRefreshed.value)
        rooms = false; notes = false
        vm.poll(); vm.pollBeside()
        assertEquals(ChatsRead.Ok(listOf(allotment)), vm.rooms.value, "the rows stay")
        assertTrue(vm.notRefreshed.value, "and the list says that they may be out of date")
        rooms = true
        vm.poll()
        assertTrue(vm.notRefreshed.value, "the notes' row is still the old one")
        notes = true
        vm.pollBeside()
        assertFalse(vm.notRefreshed.value, "the next answer takes it away")
        rooms = false
        vm.poll()
        assertTrue(vm.notRefreshed.value)
        vm.refresh()
        assertIs<ChatsRead.Failed>(vm.rooms.value)
        assertFalse(vm.notRefreshed.value, "a read the person asked for says itself that it failed")
        vm.poll()
        assertFalse(vm.notRefreshed.value, "no rows are drawn, so none are out of date")
        rooms = true; vm.poll(); rooms = false; vm.poll()
        assertTrue(vm.notRefreshed.value)
        vm.clearSessionState()
        assertFalse(vm.notRefreshed.value, "nothing of one session is said in the next")
    }

    /** The page's model lives as long as the app: Chats opened on the filter, the sheet and the lines of the visit before (CIRISClient#701). */
    @Test
    fun chatsOpensAsANewVisit() {
        val node = Node(rooms = { listOf(samChat) }, contacts = { listOf(sam, ann) }, start = { throw NodeRefusal("contacts.pair_invite_failed", "no", 502) })
        val vm = vm(node)
        vm.enter()
        vm.setFilter(CohortScope.FAMILY)
        vm.newChat()
        vm.pick(ann) { _, _ -> }
        vm.confirmStart { _, _ -> }
        assertIs<ChatStart.Refused>(vm.startResult.value)
        val asked = node.asked.count { it == "rooms" }
        vm.enter()
        assertNull(vm.filter.value, "every circle again")
        assertFalse(vm.picking.value)
        assertEquals(ChatStart.None, vm.startResult.value)
        assertNull(vm.confirming.value)
        assertNull(vm.lookedAt.value)
        assertEquals(asked + 1, node.asked.count { it == "rooms" }, "and everything is asked for")
        assertEquals(listOf("start:k-ann"), node.asked.filter { it.startsWith("start") }, "nobody is invited by it")
    }

    @Test
    fun aQuietReadNeverStartsBeforeTheListWasAsked() {
        val node = Node()
        val vm = vm(node)
        vm.poll()
        assertEquals(ChatsRead.NotAsked, vm.rooms.value)
        assertTrue(node.asked.none { it == "rooms" || it == "notes" })
    }

    @Test
    fun signingOutDrawsNothingOfTheLastSession() {
        val node = Node(rooms = { listOf(samChat) }, contacts = { listOf(sam) })
        val vm = vm(node)
        vm.refresh()
        vm.setFilter(CohortScope.FAMILY)
        vm.clearSessionState()
        assertEquals(ChatsRead.NotAsked, vm.rooms.value)
        assertEquals(ChatsRead.NotAsked, vm.notes.value)
        assertTrue(vm.names.value.isEmpty())
        assertNull(vm.filter.value)
    }
}
