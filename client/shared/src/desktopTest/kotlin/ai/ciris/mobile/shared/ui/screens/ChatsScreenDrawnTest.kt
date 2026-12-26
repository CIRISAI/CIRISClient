package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.leftChat
import ai.ciris.mobile.shared.models.drive.Note
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.viewmodels.ChatsApi
import ai.ciris.mobile.shared.viewmodels.ChatsViewModel
import ai.ciris.mobile.shared.viewmodels.CommunitiesViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What Chats draws and what a press on it does (CSD-110), on the real page and model with reads that answer as told. */
class ChatsScreenDrawnTest {

    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()
    private val drawn get() = FirstRunKit.registered

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private val ann = Contact(keyId = "k-ann", aliasOverride = "Ann Lee")
    private val allotment = CommunityRoom(communityId = "chat:room:v1:allot", name = "Allotment", cohortScope = "community", memberCount = 3)
    private val unfinished = CommunityRoom(communityId = "chat:room:v1:left", name = "chat", memberCount = 1, isPairRoom = true, unfinishedChat = true)

    private class Node(
        var rooms: () -> List<CommunityRoom> = { emptyList() },
        var notes: () -> NoteListing = { NoteListing(room = "chat:room:v1:self") },
        var agent: () -> Unit = {},
        var contacts: () -> List<Contact> = { emptyList() },
        var leaving: CompletableDeferred<Unit>? = null,
        var starting: CompletableDeferred<ChatCommunity>? = null,
    ) : ChatsApi {
        val left = mutableListOf<String>()
        override suspend fun rooms() = rooms.invoke()
        override suspend fun notes() = notes.invoke()
        override suspend fun agentHistory() = agent.invoke()
        override suspend fun contacts() = contacts.invoke()
        override suspend fun find(keyId: String) = FoundChat(ChatWithPerson.NONE)
        override suspend fun startChat(keyId: String): ChatCommunity = starting?.await() ?: throw UnsupportedOperationException()
        override suspend fun leave(communityId: String) { left += communityId; leaving?.await() }
    }

    private fun page(node: Node, hasAgent: Boolean = false, steps: (vm: ChatsViewModel, look: () -> Unit) -> Unit) {
        val vm = ChatsViewModel(node, hasAgent = { hasAgent }).also { made += it }
        val none = "http://127.0.0.1:1"
        val founding = CommunitiesViewModel(CIRISApiClient(baseUrl = none), "community") { none }.also { made += it }
        FirstRunKit.Scene(420, 1400, 1f) {
            FirstRunKit.Themed {
                ChatsScreen(vm, founding, hasAgent = hasAgent, onOpenPairChat = { _, _ -> }, onOpenRoom = {}, onOpenNotes = {}, onOpenAgent = {}, onStarted = { _, _ -> })
            }
        }.use { s ->
            s.frames(6)
            steps(vm) { s.frames(6) }
        }
    }

    private fun press(tag: String) = assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${drawn.keys.sorted()}")

    /** After leaving, once: what was left, and how to come back where somebody there can invite. */
    @Test
    fun aChatThatWasLeftIsSaidOnceWithTheWayBackThereIs() {
        fun row(count: Int, pair: Boolean = false) = ai.ciris.mobile.shared.models.chat.RoomRosterRead.Known(CommunityRoom(communityId = "r", isPairRoom = pair, memberCount = count), emptyMap())
        val none = ai.ciris.mobile.shared.models.chat.RoomRosterRead.Failed
        for ((left, says) in listOf(
            leftChat("Allotment", isRoom = true, row(3), null) to "You left Allotment. Someone there can invite you again.",
            leftChat("Allotment", isRoom = true, none, 3) to "You left Allotment. Someone there can invite you again.",
            leftChat("Allotment", isRoom = true, row(1), 3) to "You left Allotment.",
            leftChat("Allotment", isRoom = true, none, null) to "You left Allotment.",
            leftChat("Ann Lee", isRoom = false, none, null) to "You left the chat with Ann Lee.",
            leftChat("Ann Lee", isRoom = true, row(2, pair = true), 2) to "You left the chat with Ann Lee.",
        )) page(Node(rooms = { listOf(allotment) })) { vm, look ->
            assertFalse("txt_community_chats_left" in drawn)
            vm.tellLeft(left); look()
            assertEquals(says, drawn["txt_community_chats_left"]?.text)
            press("btn_community_chats_left_dismiss"); look()
            assertFalse("txt_community_chats_left" in drawn)
            vm.tellLeft(left); look()
        }
        val vm = made.filterIsInstance<ChatsViewModel>().last()
        assertEquals(null, vm.left.value, "whoever goes on has seen it")
    }

    @Test
    fun everyReadThatAnsweredIsOnThePage() {
        // csd-case: CSD-110 rooms.kind=listed
        // csd-case: CSD-110 notes=ok
        // csd-case: CSD-110 contacts=ok
        val node = Node(
            rooms = { listOf(allotment) }, contacts = { listOf(ann) },
            notes = { NoteListing(room = "chat:room:v1:self", notes = listOf(Note(attestationId = "n1", assertedAt = "2026-12-19T09:00:00Z", authorKeyId = "k-me", body = "milk", state = "live"))) },
        )
        page(node) { _, look ->
            assertEquals("populated", drawn["state_community_chats_rooms"]?.text)
            assertEquals("populated", drawn["state_community_chats_notes"]?.text)
            assertTrue(drawn.keys.any { it.startsWith("row_community_chats_room.") }, "${drawn.keys.sorted()}")
            assertTrue(drawn.keys.any { it.startsWith("row_community_chats_note.") }, "${drawn.keys.sorted()}")
            press("btn_community_chats_new_chat"); look()
            assertEquals("populated", drawn["state_community_chats_people"]?.text)
            assertTrue(drawn.keys.any { it.startsWith("row_community_chats_person.") }, "${drawn.keys.sorted()}")
        }
    }

    @Test
    fun aReadThatFailedSaysSoInItsOwnPlaceAndANoSaysWhy() {
        // csd-case: CSD-110 rooms=failed
        // csd-case: CSD-110 agent=failed
        // csd-case: CSD-110 contacts=failed
        // csd-case: CSD-110 rooms.kind=refused
        val node = Node(rooms = { throw RuntimeException("timeout") }, agent = { throw RuntimeException("timeout") }, contacts = { throw RuntimeException("timeout") })
        page(node, hasAgent = true) { vm, look ->
            assertEquals("error", drawn["state_community_chats_rooms"]?.text)
            assertEquals("error", drawn["state_community_chats_agent"]?.text)
            assertTrue("txt_community_chats_list_empty" !in drawn, "a list that was not read is not an empty one")
            press("btn_community_chats_new_chat"); look()
            assertEquals("error", drawn["state_community_chats_people"]?.text)
            assertTrue("btn_community_chats_people_retry" in drawn)
            node.rooms = { throw NodeRefusal("auth.owner_gate.missing_bearer", "no", 401) }
            vm.refresh(); look()
            assertEquals("refused", drawn["state_community_chats_rooms"]?.text, "a no is not a silence")
            assertTrue("state_community_chats_rooms__refused" in drawn && "state_community_chats_rooms__error" !in drawn)
        }
    }

    /** The rows stay when the list's own read fails, and used to stay without a word: a list that went stale looked fresh. */
    @Test
    fun aListThatCouldNotBeRefreshedSaysSoOverItsRows() {
        val node = Node(rooms = { listOf(allotment) })
        page(node) { vm, look ->
            assertTrue("txt_community_chats_not_refreshed" !in drawn)
            node.rooms = { throw RuntimeException("timeout") }
            vm.poll(); look()
            assertEquals("This list couldn't be refreshed, so it may be out of date. The app keeps trying.", drawn["txt_community_chats_not_refreshed"]?.text)
            assertTrue(drawn.keys.any { it.startsWith("row_community_chats_room.") }, "the rows stay")
            node.rooms = { listOf(allotment) }
            vm.poll(); look()
            assertTrue("txt_community_chats_not_refreshed" !in drawn, "the next answer takes it away")
        }
    }

    @Test
    fun removingAnUnfinishedChatIsOneStepAndTheOtherRemovesSayWhyTheyWait() {
        val node = Node(rooms = { listOf(unfinished, unfinished.copy(communityId = "chat:room:v1:left2")) }, leaving = CompletableDeferred())
        page(node) { _, look ->
            val removes = drawn.keys.filter { it.startsWith("btn_community_chats_unfinished_remove.") && !it.endsWith("__reason") }.sorted()
            assertEquals(2, removes.size, "${drawn.keys.sorted()}")
            press(removes[0]); look()
            assertEquals(1, node.left.size, "a way out asks nothing first")
            assertTrue(drawn.keys.none { it.startsWith("sheet_") }, "${drawn.keys.sorted()}")
            Thread.sleep(400); look(); look()
            assertTrue("${removes[1]}__reason" in drawn, "why it is off: ${drawn.keys.sorted()}")
            TestAutomation.triggerClick(removes[1]); look()
            assertEquals(1, node.left.size, "one at a time")
            node.leaving!!.complete(Unit); look()
        }
    }

    /** The press was taken and nothing showed it: the sheet stood as before, and New chat's rows were dead without a word. */
    @Test
    fun aStartThatIsOutIsSaidInItsSheetAndHoldsUpNobodyElse() {
        val sam = Contact(keyId = "k-sam", aliasOverride = "Sam Rivera")
        page(Node(contacts = { listOf(ann, sam) }, starting = CompletableDeferred())) { _, look ->
            press("btn_community_chats_new_chat"); look()
            fun row(who: String) = drawn.keys.single { it.startsWith("btn_community_chats_pick_new.") && it.endsWith(who) }
            press(row("ann")); look()
            assertEquals("Start a conversation with Ann Lee?", drawn["sheet_community_chats_start"]?.text)
            press("btn_community_chats_start_confirm"); look()
            assertEquals("Your request is being sent.", drawn["txt_community_chats_start_sending"]?.text)
            assertTrue("btn_community_chats_start_confirm" !in drawn, "there is no second press")
            press("btn_community_chats_start_cancel"); look()
            assertTrue("sheet_community_chats_start" !in drawn, "${drawn.keys.sorted()}")
            press(row("sam")); look()
            assertEquals("Start a conversation with Sam Rivera?", drawn["sheet_community_chats_start"]?.text)
            assertTrue("btn_community_chats_start_confirm" in drawn && "txt_community_chats_start_sending" !in drawn)
        }
    }

    @Test
    fun theSheetThatStartsAChatSaysTheWayBack() {
        page(Node(contacts = { listOf(ann) })) { vm, look ->
            vm.askToStart(ann); look()
            assertEquals(3, drawn.keys.count { Regex("community_chats_start_fact_\\d+").matches(it) }, "${drawn.keys.sorted()}")
            assertEquals("You can leave this chat at any time.", drawn["community_chats_start_note"]?.text)
        }
    }
}
