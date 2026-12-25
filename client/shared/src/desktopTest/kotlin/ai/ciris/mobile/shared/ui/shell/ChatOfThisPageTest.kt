package ai.ciris.mobile.shared.ui.shell

import ai.ciris.mobile.shared.Screen
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.nav.LocalInsideShell
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.ui.primitives.WordScene
import ai.ciris.mobile.shared.ui.screens.ChatScreen
import ai.ciris.mobile.shared.ui.theme.LayoutBand
import ai.ciris.mobile.shared.ui.theme.LocalLayoutBand
import ai.ciris.mobile.shared.viewmodels.AttachedFile
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * One view model serves every chat, and a page is drawn before it has entered its own. What the chat before left there,
 * a person's name over a group above all, is never on another chat's page, from the first drawing on (CSD-091), in the
 * real shell as a phone draws it: there the top line is the shell's, and it once kept the name of the chat before for good.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatOfThisPageTest {
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(PageThread)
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

    private val sam = Screen.UserChat("sam", "with-sam", "Sam Rivera")
    private val noor = Screen.UserChat("noor", "with-noor", "Noor Haddad")
    private val garden = Screen.UserChat(null, "garden", "Garden", memberCount = 3)

    /** The words only one of the chats has. */
    private val own = mapOf(sam to listOf("Sam Rivera", "Bring the ladder."), noor to listOf("Noor Haddad", "At seven."), garden to listOf("Garden", "The tomatoes are ripe."))

    private class Node : ChatApi {
        /** What was sent, and to which room. */
        val sent = mutableListOf<Pair<String, String>>()
        val left = mutableListOf<String>()
        override suspend fun find(nodeUrl: String, contactKeyId: String) = FoundChat(ChatWithPerson.CHAT, "with-$contactKeyId")
        override suspend fun open(nodeUrl: String, contactKeyId: String): ChatCommunity = throw IllegalStateException("opening a chat founds none")
        override suspend fun transcript(nodeUrl: String, communityId: String): ChatTranscript {
            val (who, words) = when (communityId) { "with-sam" -> "sam" to "Bring the ladder."; "with-noor" -> "noor" to "At seven."; else -> "omar" to "The tomatoes are ripe." }
            val row = CegChatMessage(attestationId = "m-$communityId", body = words, author = "$who-key", authorPerson = who, attestingKeyId = "node", communityId = communityId, authorKind = "person")
            return ChatTranscript(communityId = communityId, messages = listOf(row), total = 1, ready = true, acceptsAttachments = true)
        }
        override suspend fun send(nodeUrl: String, communityId: String, body: String): SendChatMessageResult {
            sent += communityId to body
            return SendChatMessageResult(attestationId = "new", communityId = communityId)
        }
        override suspend fun reply(nodeUrl: String, communityId: String, body: String, replyTo: String) = send(nodeUrl, communityId, body)
        override suspend fun leave(nodeUrl: String, communityId: String) { left += communityId }
    }

    private fun row(room: String): CommunityRoom {
        fun one(who: String) = CommunityRoomMember("$who-key", person = who, servedName = mapOf("sam" to "Sam Rivera", "noor" to "Noor Haddad").getOrElse(who) { "Omar Reyes" })
        val me = CommunityRoomMember("me-key", person = "me", servedName = "Maya Chen", isMe = true)
        return if (room == "garden") CommunityRoom(communityId = room, name = "Garden", memberCount = 3, members = listOf(me, one("omar"), one("lena")))
        else room.removePrefix("with-").let { who -> CommunityRoom(communityId = room, name = "chat", isPairRoom = true, chatWith = who, memberCount = 2, members = listOf(me, one(who))) }
    }

    /** The app's phone with its real shell: [open] goes to a page, null is the list of chats, whose own words are of no matter here. */
    private inner class Phone : AutoCloseable {
        val node = Node()
        /** The room's row is answered with this; at once where it is null. */
        var rowComes: CompletableDeferred<Unit>? = null
        val vm = UserChatViewModel(
            CIRISApiClient("http://127.0.0.1:1"), { "http://127.0.0.1:1" }, node, edition = { NodeEdition.EDITION_2 },
            roomRow = { _, room -> rowComes?.await(); row(room) }, contactNames = { emptyMap() },
        ).also { made += it }
        private var screen by mutableStateOf<Screen>(Screen.CommunityChats)
        private var band by mutableStateOf(LayoutBand.PHONE)
        val toldLeft = mutableListOf<String>()
        val scene = WordScene {
            FirstRunKit.Themed {
                CompositionLocalProvider(LocalLayoutBand provides band) {
                    DestinationsShell(screen = screen, hasAgent = false, hostsComposer = screen is Screen.UserChat, onBack = {}, onDestination = {}, onStop = {}, onOpen = {}) {
                        CompositionLocalProvider(LocalInsideShell provides true) {
                            (screen as? Screen.UserChat)?.let { at ->
                                ChatScreen(
                                    viewModel = vm, contactKeyId = at.contactKeyId, communityId = at.communityId, contactLabel = at.contactLabel, memberCount = at.memberCount,
                                    onCall = {}, onLeft = { toldLeft += at.contactLabel; screen = Screen.CommunityChats },
                                )
                            }
                        }
                    }
                }
            }
        }

        fun open(to: Screen.UserChat?) = PageThread.run { screen = to ?: Screen.CommunityChats }
        fun turn(to: LayoutBand) = PageThread.run { band = to }
        fun at() = screen
        fun press(tag: String) = assertTrue(PageThread.run { TestAutomation.triggerClick(tag) }, "$tag is not there to press: ${FirstRunKit.registered.keys.sorted()}")
        fun line() = scene.words("shell_card_title")
        override fun close() = scene.close()
    }

    /** Every way from one chat to another: by the list, where the first page is gone before, and at once, as a notice opens one. */
    private fun ways(does: (from: Screen.UserChat, to: Screen.UserChat, byList: Boolean) -> Unit) {
        for ((from, to) in listOf(sam to garden, sam to noor, garden to noor, garden to sam)) for (byList in listOf(true, false)) does(from, to, byList)
    }

    private fun Phone.go(from: Screen.UserChat, to: Screen.UserChat, byList: Boolean) {
        open(from); scene.frames(20)
        assertEquals(from.contactLabel, line().firstOrNull(), "the first chat stands: ${scene.words()}")
        if (byList) { open(null); scene.frames(20) }
        open(to)
    }

    @Test
    fun noPageIsEverUnderTheNameOfTheChatBefore() = ways { from, to, byList ->
        Phone().use { phone ->
            phone.go(from, to, byList)
            val way = "${from.contactLabel} to ${to.contactLabel}, ${if (byList) "by the list" else "at once"}"
            repeat(30) { n ->
                phone.scene.frames(1)
                // One chat straight after the other: the shell takes the line a page hands it with the next drawing, so for this
                // one it still draws the line of the page before, over a page that is empty.
                if (n == 0 && !byList) return@repeat
                val said = phone.scene.words()
                assertTrue(own.getValue(from).none { w -> said.any { w in it } }, "$way, drawing ${n + 1}: of the chat before: $said")
            }
            assertEquals(to.contactLabel, phone.line().firstOrNull(), way)
            assertTrue(own.getValue(to)[1] in phone.scene.words(), "$way: its own words: ${phone.scene.words()}")
            if (to.contactKeyId != null) assertTrue("You and ${to.contactLabel}" in phone.line(), "$way: ${phone.line()}")
        }
    }

    /** On the first drawing there is nothing yet to write in, to send, to call or to choose from: all of it would be the chat before's. */
    @Test
    fun theFirstDrawingHasTheNameAndNothingToPress() = ways { from, to, byList ->
        Phone().use { phone ->
            phone.go(from, to, byList)
            phone.scene.frames(1)
            // The shell takes the bar of the page before away with the next drawing; the page itself is this one's already.
            val there = FirstRunKit.registered.keys.filter { it in setOf("input_chat_body", "btn_chat_send", "btn_chat_reply_cancel", "btn_chat_attachment_remove", "chat_transcript") }
            assertEquals(emptyList(), there, "${from.contactLabel} to ${to.contactLabel}, $byList")
            phone.scene.frames(20)
            assertTrue(setOf("input_chat_body", "btn_chat_send", "btn_chat_more", "btn_chat_call").all { it in FirstRunKit.registered }, "and then it is all there: ${FirstRunKit.registered.keys}")
        }
    }

    /** Words, a file and an answer begun for one chat are in no other's box, and Send on the new page never carries them anywhere. */
    @Test
    fun whatWasBegunInTheChatBeforeGoesNowhere() = ways { from, to, byList ->
        Phone().use { phone ->
            phone.open(from); phone.scene.frames(20)
            PageThread.run {
                phone.vm.setDraft("only for ${from.contactLabel}")
                phone.vm.attach(AttachedFile("f1", "secret.txt"))
                phone.vm.messages.value.firstOrNull()?.let(phone.vm::startReply)
            }
            phone.scene.frames(5)
            phone.go(from, to, byList)
            repeat(20) {
                phone.scene.frames(1)
                if ("btn_chat_send" in FirstRunKit.registered) PageThread.run { TestAutomation.triggerClick("btn_chat_send") }
                assertTrue(phone.scene.words().none { "secret.txt" in it }, "${phone.scene.words()}")
            }
            assertEquals(emptyList(), phone.node.sent, "${from.contactLabel} to ${to.contactLabel}, $byList")
            PageThread.run { phone.vm.setDraft("hello here") }
            phone.scene.frames(5)
            phone.press("btn_chat_send")
            phone.scene.frames(10)
            assertEquals(listOf(to.communityId to "hello here"), phone.node.sent)
        }
    }

    /** The phone turned round, or a window made wide and narrow again: the line goes from the shell to the page and back, and the chat stays. */
    @Test
    fun turnedRoundItIsStillTheSameChat() {
        Phone().use { phone ->
            phone.open(sam); phone.scene.frames(20); phone.open(garden); phone.scene.frames(20)
            PageThread.run { phone.vm.setDraft("half a senten") }
            for (band in listOf(LayoutBand.RAIL, LayoutBand.PHONE, LayoutBand.RAIL)) {
                phone.turn(band); phone.scene.frames(20)
                val said = phone.scene.words()
                assertTrue("Garden" in said && "The tomatoes are ripe." in said && said.none { "Sam Rivera" in it }, "$band: $said")
                assertTrue(setOf("input_chat_body", "btn_chat_more", "btn_chat_call").all { it in FirstRunKit.registered }, "$band: ${FirstRunKit.registered.keys}")
                assertEquals("half a senten", phone.vm.draft.value)
            }
        }
    }

    /** A chat that was left is told once, and the next one that is opened stays open. */
    @Test
    fun theChatOpenedAfterLeavingOneStays() {
        Phone().use { phone ->
            phone.open(sam); phone.scene.frames(20)
            PageThread.run { phone.vm.leaveRoom() }
            phone.scene.frames(20)
            assertEquals(listOf("Sam Rivera"), phone.toldLeft)
            phone.open(garden); phone.scene.frames(30)
            assertEquals(listOf("Sam Rivera"), phone.toldLeft, "Garden was not left")
            assertEquals<Screen>(garden, phone.at())
        }
    }

    /** The name comes with the room's row, before any of the first drawings, the one in which the shell puts the line up among them: the line takes it. */
    @Test
    fun aNameThatComesWhileTheLineIsPutUpIsTaken() {
        val lines = (0..6).map { drawings ->
            Phone().use { phone ->
                val answered = CompletableDeferred<Unit>().also { phone.rowComes = it }
                phone.open(noor.copy(contactLabel = "Someone you haven't named yet")); phone.scene.frames(drawings)
                PageThread.run { answered.complete(Unit) }
                phone.scene.frames(30)
                drawings to phone.line().filter { it != "Loading…" }
            }
        }
        assertEquals((0..6).map { it to listOf("Noor Haddad", "You and Noor Haddad") }, lines)
    }

    /** And the group after a chat of two has its own name in the end, whenever its row comes. */
    @Test
    fun aGroupHasItsOwnNameInTheEndWheneverItsRowComes() {
        val names = (0..6).map { drawings ->
            Phone().use { phone ->
                phone.open(sam); phone.scene.frames(20); phone.open(null); phone.scene.frames(20)
                val answered = CompletableDeferred<Unit>().also { phone.rowComes = it }
                phone.open(garden); phone.scene.frames(drawings)
                PageThread.run { answered.complete(Unit) }
                phone.scene.frames(30)
                drawings to phone.line().firstOrNull()
            }
        }
        assertEquals((0..6).map { it to "Garden" }, names)
    }
}
