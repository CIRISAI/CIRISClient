package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.ui.primitives.PageThread
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val ROOM = "group-1"

/** What is asked of the node about a room while its call is on screen (CSD-134 §2.8), counted. */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalComposeUiApi::class)
class ChatWhileInCallTest {
    private val scheduler = TestCoroutineScheduler()
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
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

    private class Room : ChatApi {
        var messages = 1
        var messageReads = 0
        var fileReads = 0
        /** Not null: the next read of the messages is out until it is completed. */
        var hold: CompletableDeferred<Unit>? = null
        val drive = java.lang.reflect.Proxy.newProxyInstance(DriveApi::class.java.classLoader, arrayOf(DriveApi::class.java)) { _, m, _ ->
            if (m.name == "readDrive") DriveListing().also { fileReads++ } else throw NodeRefusal(null, null, 404)
        } as DriveApi

        override suspend fun find(nodeUrl: String, contactKeyId: String) = FoundChat(ChatWithPerson.CHAT, ROOM)
        override suspend fun open(nodeUrl: String, contactKeyId: String): ChatCommunity = error("no chat is founded here")
        override suspend fun transcript(nodeUrl: String, communityId: String): ChatTranscript {
            messageReads++
            hold?.await()
            val rows = (1..messages).map { CegChatMessage(attestationId = "m$it", body = "line $it", author = "bo", attestingKeyId = "node", communityId = ROOM, authorKind = "person") }
            return ChatTranscript(communityId = communityId, messages = rows, total = rows.size, ready = true)
        }
        override suspend fun send(nodeUrl: String, communityId: String, body: String): SendChatMessageResult = error("nothing is sent here")
    }

    private fun chat(room: Room) = UserChatViewModel(
        CIRISApiClient("http://127.0.0.1:1"), { "http://127.0.0.1:1" }, room, edition = { NodeEdition.EDITION_2 },
        roomRow = { _, id -> CommunityRoom(communityId = id, name = "Garden club", memberCount = 3) }, contactNames = { emptyMap() },
        driveAt = { room.drive },
    ).also { made += it }

    /** The call's read is out on a slow node when the opened chat asks for its own: one read goes on, and brings the files too. */
    @Test fun aReadThatIsOutForTheCallBringsTheFilesTheOpenedChatAsksFor() {
        val room = Room()
        val vm = chat(room)
        vm.enterRoom(ROOM, "Garden club", 3, files = false)
        scheduler.runCurrent()
        assertEquals(1 to 0, room.messageReads to room.fileReads, "entered for the call")
        val held = CompletableDeferred<Unit>().also { room.hold = it }
        val out = vm.poll(files = false)
        scheduler.runCurrent()
        assertTrue(out?.isActive == true, "the call's read is out")
        assertEquals(out, vm.poll(), "the chat waits for the read that is out")
        room.hold = null; held.complete(Unit)
        scheduler.runCurrent()
        assertEquals(2 to 1, room.messageReads to room.fileReads, "one read, with the files")
        vm.poll(files = false); scheduler.runCurrent()
        assertEquals(3 to 1, room.messageReads to room.fileReads, "and the call's next one without them")
    }

    @Test fun aClosedChatAsksForNoFilesAndAnOpenedOneAsksAtOnce() {
        val room = Room()
        val vm = chat(room)
        var open by mutableStateOf(false)
        var counted: List<Pair<String, Boolean>>? = null
        val scene = PageThread.run {
            ImageComposeScene(420, 900, Density(1f), StandardTestDispatcher(scheduler)) {
                FirstRunKit.Themed {
                    counted = messagesWhileInCall(vm, ROOM, "Garden club", 3)
                    if (open) ChatScreen(viewModel = vm, contactKeyId = null, communityId = ROOM, contactLabel = "Garden club", memberCount = 3)
                }
            }
        }
        var t = 0L
        fun later(ms: Long) = PageThread.run {
            var gone = 0L
            while (gone < ms) {
                val by = minOf(250L, ms - gone); gone += by
                scheduler.advanceTimeBy(by); scheduler.runCurrent()
                t += by * 1_000_000; scene.render(t).close()
            }
        }
        try {
            later(1_000)
            assertEquals(1 to 0, room.messageReads to room.fileReads, "the call begins, its chat closed")
            room.messages = 2
            later(20_000)
            assertTrue(room.messageReads in 4..6, "the messages are read every 5 s for the count: ${room.messageReads}")
            assertEquals(2, counted?.size, "and a new one is counted")
            assertEquals(0, room.fileReads, "nothing shows the files")

            val before = room.messageReads
            PageThread.run { open = true }
            later(750)
            assertTrue(room.messageReads > before, "opened: the messages at once")
            assertEquals(1, room.fileReads, "and the files at once")
            later(20_000)
            assertTrue(room.fileReads in 4..6, "then every 5 s, whichever of the two reads comes first: ${room.fileReads}")

            PageThread.run { open = false }
            later(750)
            val closed = room.fileReads
            later(20_000)
            assertEquals(closed, room.fileReads, "closed again")
        } finally {
            PageThread.run { scene.close() }
        }
    }
}
