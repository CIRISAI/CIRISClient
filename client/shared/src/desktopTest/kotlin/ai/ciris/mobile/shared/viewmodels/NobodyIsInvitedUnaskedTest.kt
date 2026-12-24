package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.ClientFindChat
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.models.chat.PairPhase
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.drive.NoteListing
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * NOBODY IS INVITED WITHOUT A PRESS THAT SAID SO (CSD-091 section 2.3.1, CSD-110 section 2.0). `POST /v1/chat` founds a
 * chat and invites the person. The journey is the one that went wrong: a person's second device, minutes old, its rows
 * still coming; they tap a contact, tap around, look again.
 */
class NobodyIsInvitedUnaskedTest {
    private val node = PersonRequestNode()
    private val client = CIRISApiClient(node.url)
    private val made = mutableListOf<ViewModel>()

    @BeforeTest fun setUp() { Dispatchers.setMain(Dispatchers.Unconfined) }
    @AfterTest fun tearDown() { stopViewModels(made); node.stop(); Dispatchers.resetMain() }

    private var says: FoundChat? = null
    private val opens by lazy { ContactOpens(
        find = { n, k -> says ?: ClientFindChat(client) { false }.find(n, k) },
    ) { n, c, id -> client.startChat(c, n, id) }.also { made += it } }

    private val chats by lazy { ChatsViewModel(object : ChatsApi {
        override suspend fun rooms() = client.listCommunities(node.url).communities
        override suspend fun notes() = NoteListing()
        override suspend fun agentHistory() = Unit
        override suspend fun contacts() = client.listContacts(node.url).contacts
        override suspend fun find(keyId: String) = opens.look(node.url, keyId)
        override fun asked(keyId: String) = opens.states.value[ContactOpens.Key(node.url, keyId)].isUnfinished()
        override suspend fun startChat(keyId: String) = opens.openOrThrow(node.url, keyId, OpenWhy.NEW_CHAT)
    }, lookMs = 50) { false }.also { made += it } }

    private val chat by lazy { UserChatViewModel(client, { node.url }, opens = opens).also { made += it } }

    private fun contacts(vararg row: String) = """{"contacts":[${row.joinToString(",")}],"total":${row.size}}"""
    private fun room(id: String, with: String, people: Int = 2) =
        """{"community_id":"$id","is_pair_room":true,"chat_with":"$with","member_count":$people,"inviter_proven":true}"""
    private fun rooms(vararg row: String) = """{"communities":[${row.joinToString(",")}],"total":${row.size}}"""

    private val ann = Contact(keyId = "ann")
    private val bob = Contact(keyId = "bob")
    private val opened = mutableListOf<String>()

    private fun press(c: Contact) = chats.pick(c) { who, room -> opened += room; chat.enter(room, who.keyId) }

    @Test
    fun onASecondDeviceWhoseRowsAreStillComingATapInvitesNobody() = runBlocking {
        // Minutes after the first start: the contacts are here, nameless; the node cannot say about their chats.
        node.contacts = contacts("""{"key_id":"ann"}""", """{"key_id":"bob"}""")
        chats.refresh()
        awaitThat("the lists") { chats.namesRead.value && chats.rooms.value is ChatsRead.Ok }
        for (who in listOf(ann, bob, ann)) {
            press(who)
            awaitThat("a line on the row") { chats.lookedAt.value == LookedAt(who.keyId, ChatWithPerson.NOT_KNOWN) }
            assertNull(chats.confirming.value, "not known is not none")
        }
        chats.refresh(); chats.poll(); opens.onAppForeground()
        delay(300)
        assertTrue(node.chats.isEmpty(), "somebody was invited: ${node.chats}")
        assertTrue(opened.isEmpty())

        // The rows arrive: two rooms for ann, the dead invitation first. The same tap opens the real one.
        node.rooms = rooms(room("room-dead", "ann", people = 1), room("room-real", "ann"))
        chats.refresh()
        awaitThat("the rooms") { (chats.rooms.value as? ChatsRead.Ok)?.value?.size == 2 }
        assertEquals(1, ChatsList.roomRows((chats.rooms.value as ChatsRead.Ok<List<CommunityRoom>>).value, listOf(ann), null, "Someone", "Room").size)
        press(ann)
        awaitThat("the chat") { chat.community.value?.communityId == "room-real" }
        assertEquals(PairPhase.OPEN, chat.pairPhase.value)
        chat.refresh(); chat.recheck(); chat.onAppForeground(); chat.poll(); chat.enter("room-real", "ann")
        delay(300)
        assertTrue(node.chats.isEmpty(), "an open chat asks nobody: ${node.chats}")
    }

    @Test
    fun onlyTheSheetsConfirmStartsOne() = runBlocking {
        // csd-case: CSD-110 look=ok
        node.contacts = contacts("""{"key_id":"bob","chat_started":false}""")
        chats.refresh()
        awaitThat("the lists") { chats.namesRead.value && chats.rooms.value is ChatsRead.Ok }
        press(bob)
        awaitThat("the sheet") { chats.confirming.value?.keyId == "bob" }
        assertTrue(node.chats.isEmpty())
        chats.cancelStart()
        delay(200)
        assertTrue(node.chats.isEmpty(), "Not now is no")
        press(bob)
        awaitThat("the sheet again") { chats.confirming.value != null }
        chats.confirmStart { who, made -> opened += made.communityId; chat.enter(made.communityId, who.keyId) }
        awaitThat("the invitation") { node.chats.map { it.contact } == listOf("bob") }
        awaitThat("the chat opens") { opened.isNotEmpty() && chats.starting.value.isEmpty() } // The node has the request before the app has its answer.
        assertNull(chats.confirming.value)
    }

    @Test
    fun whileTheChatsAreStillComingItSaysSoAndAnOtherDeviceThatIsSilentDoesNotStopThePerson() = runBlocking {
        fun getting(reachable: Boolean) = FoundChat(ChatWithPerson.GETTING_CHATS, catchingUp = ai.ciris.mobile.shared.api.CatchingUp(reachable = reachable))
        chats.refresh()
        awaitThat("the lists") { chats.rooms.value is ChatsRead.Ok }
        says = getting(reachable = true)
        press(ann)
        awaitThat("the line") { chats.lookedAt.value?.found == ChatWithPerson.GETTING_CHATS }
        assertNull(chats.confirming.value)
        says = getting(reachable = false)
        press(ann)
        awaitThat("the sheet") { chats.confirming.value != null }
        assertTrue(chats.otherDeviceSilent.value, "and the sheet says what that device may have")
        assertTrue(node.chats.isEmpty())
        chats.cancelStart()
        says = FoundChat(ChatWithPerson.NONE)
        press(ann)
        awaitThat("the plain sheet") { chats.confirming.value != null }
        assertEquals(false, chats.otherDeviceSilent.value)
    }

    /** Seen on real 0.7.8 nodes: the chat had come, and the row said for minutes that it was still coming. */
    @Test
    fun theLineThatSaysWaitGoesWhenTheChatHasComeAndNothingOpensByItself() = runBlocking {
        chats.refresh()
        awaitThat("the lists") { chats.rooms.value is ChatsRead.Ok }
        for (over in listOf(FoundChat(ChatWithPerson.CHAT, "room-ann"), FoundChat(ChatWithPerson.NONE))) {
            says = FoundChat(ChatWithPerson.GETTING_CHATS)
            press(ann)
            awaitThat("the line") { chats.lookedAt.value?.found == ChatWithPerson.GETTING_CHATS }
            // One answer that did not come does not end the asking.
            says = FoundChat(ChatWithPerson.NOT_KNOWN)
            awaitThat("not known") { chats.lookedAt.value?.found == ChatWithPerson.NOT_KNOWN }
            says = over
            awaitThat("the line to go") { chats.lookedAt.value == null }
            delay(200)
            assertTrue(opened.isEmpty() && chats.confirming.value == null && node.chats.isEmpty(), "the press is long past")
        }
        says = FoundChat(ChatWithPerson.CHAT, "room-ann")
        press(ann)
        awaitThat("the chat") { opened == listOf("room-ann") }
    }

    /** Seen on real nodes: "none", and 12 s later the chat came from the other device while the sheet went on asking. */
    @Test
    fun aChatThatComesWhileTheSheetAsksOpensInItsPlace() = runBlocking {
        chats.refresh()
        awaitThat("the lists") { chats.rooms.value is ChatsRead.Ok }
        suspend fun open(answer: FoundChat): kotlinx.coroutines.Job {
            says = answer
            press(ann)
            awaitThat("the sheet") { chats.confirming.value == ann }
            return launch(Dispatchers.Default) { chats.lookWhileAsking(ann) { who, room -> opened += room; chat.enter(room, who.keyId) } }
        }
        // It stays while there is still none, and while nobody can say.
        val sheet = open(FoundChat(ChatWithPerson.NONE))
        delay(200); says = FoundChat(ChatWithPerson.NOT_KNOWN); delay(200)
        assertEquals(ann, chats.confirming.value)
        assertTrue(opened.isEmpty())
        says = FoundChat(ChatWithPerson.CHAT, "room-ann")
        sheet.join()
        assertNull(chats.confirming.value)
        assertEquals(listOf("room-ann"), opened)

        // They asked meanwhile: that is answered on People, not by an invitation of one's own.
        val other = open(FoundChat(ChatWithPerson.NONE))
        says = FoundChat(ChatWithPerson.INVITED_BY_THEM)
        other.join()
        assertNull(chats.confirming.value)
        assertEquals(LookedAt("ann", ChatWithPerson.INVITED_BY_THEM), chats.lookedAt.value)

        // Not now: a chat that comes later takes nobody anywhere.
        val closed = open(FoundChat(ChatWithPerson.NONE))
        chats.cancelStart()
        says = FoundChat(ChatWithPerson.CHAT, "room-ann")
        closed.join()
        assertEquals(1, opened.size)
        assertTrue(node.chats.isEmpty(), "${node.chats}")
    }

    @Test
    fun aChatEnteredWithNobodyToFindSaysSoAndSendsNothing() = runBlocking {
        says = FoundChat(ChatWithPerson.NONE)
        chat.enter("", "ann")
        awaitThat("the sentence") { chat.looked.value?.state == ChatWithPerson.NONE }
        assertNull(chat.community.value)
        chat.lookAgain(); chat.refresh(); chat.requestAgain(); chat.readAgain(); chat.onAppForeground()
        delay(200)
        assertTrue(node.chats.isEmpty(), "${node.chats}")
        says = FoundChat(ChatWithPerson.CHAT, "room-ann")
        chat.lookAgain()
        awaitThat("the chat") { chat.community.value?.communityId == "room-ann" }
        assertNull(chat.looked.value)
    }

    @Test
    fun anInvitationThatRanOutIsSentAgainOnlyByTheSheetAndAYesGivenIsJoining() = runBlocking {
        says = FoundChat(ChatWithPerson.WAITING_FOR_THEM, "mine")
        chat.enter("mine", "ann")
        awaitThat("waiting") { chat.pairPhase.value == PairPhase.WAITING_FOR_THEM }
        says = FoundChat(ChatWithPerson.INVITATION_ENDED, "mine")
        chat.lookAgain()
        awaitThat("it ran out") { chat.looked.value?.state == ChatWithPerson.INVITATION_ENDED }
        chat.requestAgain(); delay(200)
        assertTrue(node.chats.isEmpty(), "no confirm, no invitation: ${node.chats}")
        chats.askToStart(ann)
        chats.confirmStart { _, _ -> says = FoundChat(ChatWithPerson.WAITING_FOR_THEM, "mine"); chat.lookAgain() }
        awaitThat("one invitation") { node.chats.size == 1 && chat.looked.value == null }

        says = FoundChat(ChatWithPerson.ACCEPTED, "theirs")
        chat.enter("", "bob")
        awaitThat("joining") { chat.pairPhase.value == PairPhase.JOINING && chat.community.value?.communityId == "theirs" }
        assertEquals(1, node.chats.size)
    }

    @Test
    fun onAnOlderNodeTheInvitationOfOneWhoStartedOverIsOnNoRowAndIsStillAnswered() = runBlocking {
        node.contacts = contacts("""{"key_id":"ann","chat_started":true}""")
        node.rooms = rooms(room("room-old", "ann", people = 1))
        node.invites = 200 to """{"invites":[{"proposal_id":"p-new","group_id":"room-new","is_pair_room":true,"chat_with":"ann","superseded":true}]}"""
        val people = ContactsViewModel(client, { node.url }, opens = opens).also { made += it }
        people.load().join()
        awaitThat("the invitations") { people.invitationOf("ann")?.groupId == "room-new" }
        assertTrue(people.pairInvites.value.isEmpty(), "no row says it")
        chats.refresh()
        awaitThat("the rooms") { chats.rooms.value is ChatsRead.Ok }
        press(ann)
        awaitThat("the look finds it") { chats.lookedAt.value == LookedAt("ann", ChatWithPerson.INVITED_BY_THEM) }
        assertTrue(node.chats.isEmpty() && opened.isEmpty())
    }

    @Test
    fun tryAgainSendsOnlyARequestThePersonMade() = runBlocking {
        assertEquals(OpenOutcome.NotAsked, opens.open(node.url, "ann", OpenWhy.RETRY))
        assertEquals(OpenOutcome.NotAsked, opens.open(node.url, "ann", OpenWhy.FINISH), "and a node that is not 0.5 is never asked to finish")
        assertTrue(node.chats.isEmpty())
    }

    @Test
    fun theirInvitationIsAcceptedByItsOwnRouteOnce() = runBlocking {
        chat.enter("room-theirs", "ann", accept = "proposal-1")
        awaitThat("joining") { chat.pairPhase.value == PairPhase.JOINING }
        chat.enter("room-theirs", "ann", accept = "proposal-1")
        delay(200)
        assertEquals(1, node.answers.size, "${node.answers}")
        assertTrue("proposal-1" in node.answers.single() && "accept" in node.answers.single())
        assertTrue(node.chats.isEmpty())
        node.rooms = rooms(room("room-theirs", "ann"))
        chat.lookAgain()
        awaitThat("open") { chat.pairPhase.value == PairPhase.OPEN && chat.community.value != null }
    }

    /**
     * THE SOURCES THAT CAN REACH THE FOUNDING ROUTE, by name. A new one fails here until it is a press that says it invites.
     * Every reason to send ([OpenWhy]) is named by the press it belongs to, and by nothing else.
     */
    @Test
    fun nothingElseReachesTheFoundingRoute() {
        val files = File("src/commonMain").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(files.size > 300, "the scan read only ${files.size} files")
        fun code(f: File) = f.readLines().filterNot { it.trimStart().let { l -> l.startsWith("*") || l.startsWith("//") || l.startsWith("/*") } }.joinToString("\n")
        val text = files.associate { it.name to code(it) }
        fun naming(rx: String) = text.filterValues { Regex(rx).containsMatchIn(it) }.keys
        assertEquals(setOf("CIRISApiClient.kt"), naming("""/v1/chat["]\s"""), "who writes the route")
        assertEquals(setOf("CIRISApiClient.kt", "ChatApi.kt", "CIRISApp.kt", "ChatsViewModel.kt"), naming("""\bstartChat\("""), "who calls it")
        assertEquals(1, Regex("""apiClient\.startChat\(""").findAll(text.getValue("CIRISApp.kt")).count(), "the app gives it to ContactOpens alone")
        assertEquals(setOf("ContactsViewModel.kt", "ContactRequestsViewModel.kt"), naming("""OpenWhy\.ADD\b"""), "adding a person, and accepting their contact request")
        assertEquals(setOf("CIRISApp.kt", "UserChatViewModel.kt"), naming("""OpenWhy\.NEW_CHAT\b"""), "the sheet's confirm; the chat only names it for the log")
        assertEquals(1, Regex("""OpenWhy\.NEW_CHAT\b""").findAll(text.getValue("CIRISApp.kt")).count())
        assertEquals(1, Regex("""OpenWhy\.NEW_CHAT\.word""").findAll(text.getValue("UserChatViewModel.kt")).count())
        assertEquals(1, Regex("""OpenWhy\.NEW_CHAT""").findAll(text.getValue("UserChatViewModel.kt")).count())
        assertEquals(setOf("ContactOpens.kt", "ContactsViewModel.kt", "UserChatViewModel.kt"), naming("""OpenWhy\.RETRY\b"""), "Try again, on the row and in the chat")
        assertEquals(setOf("ContactOpens.kt", "UserChatViewModel.kt"), naming("""OpenWhy\.FINISH\b"""))
        assertEquals(listOf("ADD", "RETRY", "NEW_CHAT", "FINISH"), OpenWhy.entries.map { it.name }, "a new reason to invite is a new press: say which")
    }
}
