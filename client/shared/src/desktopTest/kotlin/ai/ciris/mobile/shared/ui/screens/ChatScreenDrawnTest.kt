package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.ChatWithPerson
import ai.ciris.mobile.shared.api.ConnectRequestsApi
import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.FoundChat
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.ChatInlineFile
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.drive.FileWrite
import ai.ciris.mobile.shared.models.drive.FileWritten
import ai.ciris.mobile.shared.models.drive.MediaPolicy
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.drive.OpenedFile
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.ConnectRequest
import ai.ciris.mobile.shared.platform.PickedFileStream
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.files.FilesTags
import ai.ciris.mobile.shared.viewmodels.ContactOpens
import ai.ciris.mobile.shared.viewmodels.FilesCohort
import ai.ciris.mobile.shared.viewmodels.FilesViewModel
import ai.ciris.mobile.shared.viewmodels.OpenWhy
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val NODE = "http://127.0.0.1:1"
private const val BO = "peer-1"
private const val PAIR = "pair-1"

/** What a chat draws in each of its states, and what a press on it does (CSD-091), on the real page and model. */
class ChatScreenDrawnTest {

    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()
    private val seen get() = FirstRunKit.registered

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

    private class Node : ChatApi {
        var found = FoundChat(ChatWithPerson.CHAT, PAIR)
        var messages = listOf(said("m1", "hi"))
        var gate: CompletableDeferred<Unit>? = null
        var readError: Exception? = null
        var sendError: Exception? = null
        val sent = mutableListOf<String>()

        override suspend fun find(nodeUrl: String, contactKeyId: String) = found
        override suspend fun open(nodeUrl: String, contactKeyId: String): ChatCommunity = throw IllegalStateException("opening a chat founds none")
        override suspend fun transcript(nodeUrl: String, communityId: String): ChatTranscript {
            val rows = messages
            gate?.await()
            readError?.let { throw it }
            return ChatTranscript(communityId = communityId, messages = rows, total = rows.size, ready = true, acceptsAttachments = true)
        }
        override suspend fun reply(nodeUrl: String, communityId: String, body: String, replyTo: String) = send(nodeUrl, communityId, "$body>$replyTo")
        override suspend fun send(nodeUrl: String, communityId: String, body: String): SendChatMessageResult {
            sent += body
            sendError?.let { throw it }
            return SendChatMessageResult(attestationId = "new", communityId = communityId)
        }
    }

    private companion object {
        fun said(id: String, body: String, author: String = "bo-key", person: String? = BO) =
            CegChatMessage(attestationId = id, body = body, author = author, authorPerson = person, attestingKeyId = "node", communityId = PAIR, authorKind = "person")
    }

    /** The chat with Bo in English, kept up while [steps] press on it. */
    private fun chat(
        node: Node,
        opens: ContactOpens? = null,
        row: (() -> CommunityRoom)? = { CommunityRoom(communityId = PAIR, isPairRoom = true, chatWith = BO, memberCount = 2) },
        roomFiles: ((String) -> FilesViewModel)? = null,
        pictures: ((String) -> ai.ciris.mobile.shared.viewmodels.ChatPictures)? = null,
        /** With `CIRIS_CHAT_PREVIEW=<dir>`, what the page shows at its end is written there under this name. */
        picture: String? = null,
        steps: (vm: UserChatViewModel, look: () -> Unit) -> Unit,
    ) {
        val vm = UserChatViewModel(
            CIRISApiClient(NODE), { NODE }, node, edition = { NodeEdition.EDITION_2 }, opens = opens?.also { made += it },
            roomRow = { _, _ -> row?.invoke() ?: throw RuntimeException("timeout") }, contactNames = { emptyMap() },
        ).also { made += it }
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed { ChatScreen(viewModel = vm, contactKeyId = BO, communityId = "", contactLabel = "Bo", onLeft = {}, roomFiles = roomFiles, pictures = pictures) }
        }.use { s ->
            s.frames(8)
            steps(vm) { s.frames(8) }
            System.getenv("CIRIS_CHAT_PREVIEW")?.let { dir -> picture?.let { FirstRunKit.writePng(s.frames(8), java.io.File(dir, "$it.png")) } }
        }
    }

    private fun press(tag: String) = assertTrue(TestAutomation.triggerClick(tag), "$tag is not there to press: ${seen.keys.sorted()}")

    /** A node without safe copies, as every released one is. */
    private fun noCopies(room: String) = ai.ciris.mobile.shared.viewmodels.ChatPictures(room, object : ai.ciris.mobile.shared.viewmodels.PictureSource {
        override suspend fun served() = false
        override suspend fun info(room: String, id: String) = throw IllegalStateException("not served")
        override suspend fun copy(room: String, id: String, size: String) = throw IllegalStateException("not served")
    }, decode = { throw IllegalStateException("nothing to decode") })

    /**
     * The room is known a moment after the page is there, and its pictures with it. What the page reads after them must
     * stay its own: on an iPhone the line over the field was handed the pictures' empty map, and the app ended.
     */
    @Test
    fun aRoomThatIsKnownLateLeavesEveryValueInItsPlace() {
        val node = Node().apply { gate = CompletableDeferred() }
        chat(node, pictures = ::noCopies) { _, look ->
            node.gate!!.complete(Unit)
            repeat(6) { look(); Thread.sleep(30) }
            assertTrue("chat_msg_m1" in seen, "${seen.keys}")
            assertFalse("txt_chat_revise_note" in seen, "nothing was withdrawn: ${seen["txt_chat_revise_note"]}")
        }
    }

    @Test
    fun sendIsOffAndSaysWhyUntilTheRoomHasAnswered() {
        val node = Node().apply { gate = CompletableDeferred() }
        chat(node) { vm, look ->
            vm.setDraft("hello"); look()
            assertEquals("loading", seen["state_chat_room"]?.text)
            assertTrue("chat_loading" in seen)
            for (why in listOf("txt_chat_send_reason", "txt_chat_refresh_reason")) assertEquals("Loading", seen[why]?.text, "nothing was read before: $why")
            TestAutomation.triggerClick("btn_chat_send"); look()
            assertTrue(node.sent.isEmpty(), "nothing goes to a room that has not answered")
            node.gate!!.complete(Unit); look()
            assertEquals("populated", seen["state_chat_room"]?.text)
            assertFalse("txt_chat_send_reason" in seen)
            press("btn_chat_send"); look()
            assertEquals(listOf("hello"), node.sent)
        }
    }

    @Test
    fun aRoomThatCouldNotBeReadSaysSoAndTakesNoMessage() {
        // csd-case: CSD-091 room=failed
        val node = Node().apply { readError = RuntimeException("connection reset") }
        chat(node) { vm, look ->
            vm.setDraft("hello"); look()
            val line = "This device didn't answer. Check that CIRIS is running, then try again."
            assertEquals("error", seen["state_chat_room"]?.text)
            assertEquals(line, seen["chat_refusal"]?.text)
            assertEquals(line, seen["txt_chat_send_reason"]?.text, "why Send is off")
            assertFalse("chat_empty" in seen, "a room that was not read is not an empty one")
            TestAutomation.triggerClick("btn_chat_send"); look()
            assertTrue(node.sent.isEmpty())
            node.readError = null
            press("btn_chat_request_retry"); look()
            assertEquals("populated", seen["state_chat_room"]?.text)
            assertFalse("chat_refusal" in seen)
            press("btn_chat_send"); look()
            assertEquals(listOf("hello"), node.sent)
        }
    }

    /** Why the chat was refused, in this app's sentence alone; the node's own words only where there is none, and never the reason's id. */
    @Test
    fun aRefusedChatSaysWhyInOneLine() {
        val newer = "chat.newer_than_this_app"
        val answers = listOf(
            NodeRefusal("auth.owner_gate.invalid_session", "invalid or expired session", 401) to "Your session is no longer valid. Sign in again to continue.",
            NodeRefusal(newer, "The room is being moved.", 409) to "The room is being moved.",
            NodeRefusal(newer, null, 409) to "This was refused.",
        )
        for ((no, line) in answers) chat(Node().apply { readError = no }) { _, _ -> assertEquals(line, seen["chat_refusal"]?.text) }
    }

    /** Refresh drew the rows it was asking about, as if they were its answer. The reads nobody asked for keep them. */
    @Test
    fun refreshDrawsThatItIsReadingAndTheQuietReadDrawsNothing() {
        val node = Node()
        chat(node) { vm, look ->
            assertTrue("chat_msg_m1" in seen, "${seen.keys.sorted()}")
            node.gate = CompletableDeferred()
            press("btn_chat_more"); look(); press("btn_chat_refresh"); look()
            assertEquals("loading", seen["state_chat_room"]?.text)
            for (why in listOf("txt_chat_send_reason", "txt_chat_refresh_reason")) assertEquals("Reading the room again.", seen[why]?.text, why)
            assertFalse("chat_msg_m1" in seen, "the old answer is not drawn as this one's")
            node.gate!!.complete(Unit); look()
            assertTrue("chat_msg_m1" in seen)
            node.gate = CompletableDeferred()
            vm.poll(); look()
            assertEquals("populated", seen["state_chat_room"]?.text)
            assertTrue("chat_msg_m1" in seen, "the person goes on reading")
            node.gate!!.complete(Unit); look()
        }
    }

    /** A Refresh used to throw the reader back to the newest message. */
    @Test
    fun aRefreshLeavesTheReaderWhereTheyAreAndANewMessageIsSaid() {
        val node = Node().apply { messages = (1..60).map { said("m$it", "line $it") } }
        val inSight = { seen.keys.filter { it.startsWith("chat_msg_m") }.toSet() }
        chat(node) { vm, look ->
            assertTrue("chat_msg_m60" in seen, "a chat opens at its newest message: ${seen.keys.sorted()}")
            TestAutomationState.requestScroll("chat_transcript", "up", 1_500, "chat_list")
            repeat(20) { look() }
            val there = inSight()
            assertTrue(there.isNotEmpty() && "chat_msg_m1" !in there && "chat_msg_m60" !in there, "somewhere in the middle: $there")
            press("btn_chat_more"); look(); press("btn_chat_refresh"); look(); look()
            assertEquals(there, inSight(), "still there after a Refresh")
            node.messages = node.messages + said("m61", "news")
            // The page's own quiet read may be out when this one is asked for: then that one is waited for, and the next brings it.
            val end = System.nanoTime() + 20_000_000_000L
            while ("btn_chat_to_new" !in seen) {
                assertTrue(System.nanoTime() < end, "a new message is said: ${inSight()}, read: ${vm.timeline.value.size}")
                vm.poll(); look(); Thread.sleep(10)
            }
            assertEquals("New messages: 1", seen["btn_chat_to_new"]?.text)
            assertEquals(there, inSight(), "and whoever reads further up is left there")
            press("btn_chat_to_new"); repeat(6) { look() }
            assertTrue("chat_msg_m61" in seen && "btn_chat_to_new" !in seen, "a press goes to it: ${seen.keys.sorted()}")
        }
    }

    private class RoomDrive : DriveApi {
        override suspend fun readDrive(cohort: String?, roomId: String?, limit: Int, after: String?) = DriveListing()
        override suspend fun writeFileStreamed(cohort: String, roomId: String?, mediaType: String, file: PickedFileStream, onProgress: (Long, Long) -> Unit): FileWritten = awaitCancellation()
        override suspend fun readFile(attestationId: String, cohort: String, roomId: String?): OpenedFile = error("unused")
        override suspend fun writeFile(write: FileWrite): FileWritten = error("unused")
        override suspend fun readNotes(): NoteListing = error("unused")
        override suspend fun writeNote(body: String) = error("unused")
        override suspend fun readMediaPolicy(): MediaPolicy = throw NodeRefusal(null, null, 404)
        override suspend fun readCustody(attestationId: String, cohort: String, roomId: String?) = error("unused")
    }

    /** The panel had a model of its own at each opening: an upload went on with no line, no Stop and no word of what became of it. */
    @Test
    fun anUploadKeepsItsLineAndItsStopWhenTheFilesPanelClosesAndOpensAgain() {
        var files: FilesViewModel? = null
        chat(Node(), roomFiles = { room -> FilesViewModel(RoomDrive(), FilesCohort.COMMUNITY, room = room).also { made += it; files = it } }) { _, look ->
            press("btn_chat_more"); look(); press("btn_chat_files"); look()
            files!!.addStream(PickedFileStream("plan.txt", "text/plain", 1_000, ByteArray(0)) { ByteReadChannel(ByteArray(0)) }); look()
            assertTrue("plan.txt" in seen[FilesTags.UPLOADING]?.text.orEmpty(), "${seen.keys.sorted()}")
            press("btn_chat_files_close"); look()
            assertFalse(FilesTags.UPLOADING in seen)
            press("btn_chat_more"); look(); press("btn_chat_files"); look()
            assertTrue("plan.txt" in seen[FilesTags.UPLOADING]?.text.orEmpty(), "it is still on its way: ${seen.keys.sorted()}")
            press(FilesTags.ADD_CANCEL); look()
            assertFalse(FilesTags.UPLOADING in seen, "and its Stop stops it")
        }
    }

    /** The device could not invite them, and the page went on "Waiting for Bo to accept". */
    @Test
    fun anInvitationThatWasNotSentIsNotWaitedFor() {
        val opens = ContactOpens(find = { _, _ -> FoundChat(ChatWithPerson.WAITING_FOR_THEM, PAIR) }) { _, _, _ ->
            ChatCommunity(
                communityId = PAIR, memberKeyIds = listOf("me"), freshlyCreated = true,
                invitationRefused = ai.ciris.mobile.shared.models.chat.InvitationRefused(reasonId = ContactOpens.NO_BINDING_KEY),
            )
        }
        opens.start(NODE, BO, OpenWhy.NEW_CHAT)
        chat(Node(), opens) { _, look ->
            look()
            assertEquals("refused", seen["state_chat_room"]?.text, "${seen.mapValues { it.value.text }}")
            assertTrue("state_chat_invite_not_sent" in seen, "the reason is said")
            assertFalse("chat_pair_waiting" in seen, "nobody is waited for")
            assertFalse(seen["txt_chat_roster"]?.text.orEmpty().startsWith("Waiting for"), "${seen["txt_chat_roster"]?.text}")
        }
    }

    @Test
    fun aRequestTheySaidNoToIsNotWaitedForInTheHeaderEither() {
        val opens = kept(stage = "declined")
        chat(Node(), opens) { _, look ->
            look()
            val header = seen["txt_chat_roster"]?.text.orEmpty()
            assertFalse(header.startsWith("Waiting for"), header)
            assertTrue(header.isNotBlank() && header in seen["chat_pair_waiting"]?.text.orEmpty(), "the header and the page say the same: $header / ${seen["chat_pair_waiting"]?.text}")
        }
    }

    @Test
    fun aCancelTheDeviceRefusedIsSaidUnderTheRequest() {
        // csd-case: CSD-091 cancel_request=refused
        // csd-case: CSD-091 cancel_request=failed
        for ((error, line) in listOf(
            NodeRefusal("connect.not_waiting_here", "It has left already.", 409) to "That change was not made. It has left already.",
            RuntimeException("timeout") to "No answer: it isn't known whether this was done.",
        )) {
            chat(Node(), kept(stage = "sending", error = error)) { _, look ->
                press("btn_chat_request_cancel"); look()
                assertTrue(line in seen["chat_pair_waiting"]?.text.orEmpty(), "${seen["chat_pair_waiting"]?.text}")
            }
        }
    }

    /** A request to Bo the node keeps, whose Cancel meets with [error]. */
    private fun kept(stage: String, error: Exception? = null): ContactOpens {
        val request = ConnectRequest(requestId = "req-1", keyId = BO, direction = "out", stage = stage)
        val api = object : ConnectRequestsApi {
            override suspend fun list(nodeUrl: String) = listOf(request)
            override suspend fun tryNow(nodeUrl: String, requestId: String) = Unit
            override suspend fun cancel(nodeUrl: String, requestId: String) { error?.let { throw it } }
        }
        return ContactOpens(nodeKeeps = { true }, kept = api, find = { _, _ -> FoundChat(ChatWithPerson.NONE) }) { _, _, _ -> throw IllegalStateException("nobody is asked here") }
            .also { it.follow(NODE, request) }
    }

    @Test
    fun anAnswerSaysWhatItAnswersAndACarriedFileIsNamed() {
        val node = Node().apply {
            messages = listOf(
                said("m1", "Shall we plant peas?"),
                said("m2", "Yes").copy(replyTo = "m1"),
                said("m3", "And beans").copy(replyTo = "gone"),
                said("m4", "").copy(file = ChatInlineFile(name = "peas.jpg", size = 2048)),
                said("m5", "").copy(reaction = "👍", replyTo = "m1", dimension = "chat:message:v1"),
            )
        }
        chat(node) { _, _ ->
            assertEquals("In reply to: Shall we plant peas?", seen["txt_chat_reply_to.m2"]?.text, "${seen.keys.sorted()}")
            assertEquals("In reply to an earlier message.", seen["txt_chat_reply_to.m3"]?.text)
            assertFalse("txt_chat_reply_to.m1" in seen)
            assertTrue(seen["txt_chat_inline_file.m4"]?.text.orEmpty().startsWith("peas.jpg"), "${seen["txt_chat_inline_file.m4"]?.text}")
            assertFalse("chat_msg_m5" in seen, "a reaction is no empty message")
        }
    }

    /** Reply goes with the message it answers, and only that one; Copy, Select text and Details are on every message. */
    @Test
    fun aReplySaysWhatItAnswersAndTheMenuHoldsNoActThatIsNotOnes() {
        val node = Node().apply { messages = listOf(said("m1", "Shall we plant peas?").copy(assertedAt = "2026-03-14T14:05:09Z")) }
        chat(node) { vm, look ->
            press("card_menu_m1"); look()
            assertTrue(listOf("mi_chat_reply_m1", "mi_op_copy_m1", "mi_chat_select_m1", "mi_op_view_m1").all { it in seen }, "${seen.keys.sorted()}")
            assertFalse(seen.keys.any { it.startsWith("mi_op_withdraw") || it.startsWith("mi_op_supersede") || it.startsWith("mi_op_recant") }, "another's message is theirs to change")
            press("mi_chat_reply_m1"); look()
            assertEquals("In reply to: Shall we plant peas?", seen["txt_chat_replying"]?.text)
            vm.setDraft("Yes"); look()
            press("btn_chat_send"); look()
            assertEquals(listOf("Yes>m1"), node.sent)
            assertFalse("txt_chat_replying" in seen)
            vm.setDraft("And beans"); look()
            press("btn_chat_send"); look()
            assertEquals(listOf("Yes>m1", "And beans"), node.sent, "the next one answers nothing")
            press("card_menu_m1"); look(); press("mi_op_view_m1"); look()
            assertTrue("sheet_chat_details" in seen && "txt_provenance_message_m1" in seen)
            press("btn_chat_details_close"); look()
        }
        chat(node, picture = "real-menu") { _, look -> press("card_menu_m1"); look(); look() }
        chat(node, row = { CommunityRoom(communityId = PAIR, isPairRoom = true, chatWith = BO, memberCount = 2, isPrivate = true) }, picture = "real-details") { _, look -> press("card_menu_m1"); look(); press("mi_op_view_m1"); repeat(6) { look() } }
    }

    /** The bar has Call and the dots; the rest is in there, in one order, and Leave is the last. */
    @Test
    fun theChatsOtherActsAreInItsMenu() {
        val room = { room: String -> FilesViewModel(RoomDrive(), FilesCohort.COMMUNITY, room = room).also { made += it } }
        chat(Node(), roomFiles = room, picture = "real-bar-menu") { _, look ->
            val inside = listOf("btn_chat_files", "btn_chat_refresh", "btn_chat_leave")
            assertTrue(inside.none { it in seen }, "${seen.keys.sorted()}")
            press("btn_chat_more"); look(); look()
            assertEquals(inside, seen.filterKeys { it in inside }.entries.sortedBy { it.value.y }.map { it.key })
            val above = seen.getValue("btn_chat_refresh")
            assertTrue(seen.getValue("btn_chat_leave").y - (above.y + above.h) >= 16, "Leave stands apart: nobody leaves by a slip of the finger")
        }
    }

    /** A chat of a few messages stands over the field, with the keyboard up too. */
    @Test
    fun aShortChatStandsOverTheField() {
        chat(Node()) { _, _ ->
            val m = seen.getValue("chat_msg_m1"); val field = seen.getValue("input_chat_body")
            assertTrue(field.y - (m.y + m.h) in 0..60, "the message ends at ${m.y + m.h}, the field begins at ${field.y}")
        }
    }

    /** An edited message comes with the time of its edit alone. It stands in its old place, and that time opens no day there. */
    @Test
    fun anEditedMessageOpensNoDayAndSaysWhenItWasEdited() {
        fun at(id: String, time: String) = said(id, "line $id").copy(assertedAt = time)
        val node = Node().apply {
            messages = listOf(at("m1", "2026-03-14T14:05:09Z"), at("m2", "2026-03-16T14:05:09Z").copy(edits = "m0"), at("m3", "2026-03-14T14:07:09Z"))
        }
        chat(node) { _, _ ->
            assertEquals(listOf("txt_chat_day.2026-03-14"), seen.keys.filter { it.startsWith("txt_chat_day.") })
            assertTrue(seen["txt_chat_time.m2"]?.text.orEmpty().startsWith("Edited 2026-03-16"), "${seen["txt_chat_time.m2"]?.text}")
        }
    }

    /** Every line of Details is in words, or not there; the ids are for support. */
    @Test
    fun detailsSayInWordsWhatIsKnownAndNothingElse() {
        val private = { CommunityRoom(communityId = PAIR, isPairRoom = true, chatWith = BO, memberCount = 2, isPrivate = true) }
        val plain = said("m1", "Shall we plant peas?").copy(assertedAt = "2026-03-14T14:05:09Z")
        val lines = listOf("txt_chat_details_time", "txt_chat_details_encrypted", "txt_chat_details_type", "txt_chat_details_status")
        for ((message, first, shown) in listOf(
            Triple(plain, "Sent 2026-03-14", listOf("txt_chat_details_time", "txt_chat_details_encrypted")),
            Triple(plain.copy(edits = "m0"), "Edited 2026-03-14", listOf("txt_chat_details_time", "txt_chat_details_encrypted")),
            Triple(plain.copy(body = "", status = "withdrawn"), "Sent 2026-03-14", listOf("txt_chat_details_time", "txt_chat_details_encrypted", "txt_chat_details_status")),
            Triple(plain.copy(body = "", file = ChatInlineFile("a.pdf", "application/pdf", 10)), "Sent 2026-03-14", lines - "txt_chat_details_status"),
        )) chat(Node().apply { messages = listOf(message) }, row = private) { _, look ->
            press("card_menu_m1"); look(); press("mi_op_view_m1"); repeat(6) { look() }
            assertEquals(shown, lines.filter { it in seen }, "$message")
            if (message.status == "withdrawn") assertEquals("Its author withdrew this message.", seen["chat_msg_unopened_m1"]?.text)
            assertTrue(seen["txt_chat_details_time"]?.text.orEmpty().startsWith(first), "${seen["txt_chat_details_time"]?.text}")
            assertEquals("Encrypted for The members of this chat", seen["txt_chat_details_encrypted"]?.text)
            assertEquals("Signed by Bo", seen["txt_provenance_message_m1"]?.text)
        }
        // Where the room doesn't say that it is private, nothing is said of whom it is encrypted for.
        chat(Node().apply { messages = listOf(plain) }) { _, look ->
            press("card_menu_m1"); look(); press("mi_op_view_m1"); repeat(6) { look() }
            assertFalse("txt_chat_details_encrypted" in seen)
        }
        // What is wrong with its seal stands under who signed it.
        chat(Node().apply { messages = listOf(plain.copy(body = "", unopenedReason = "seal_mismatch")) }) { _, look ->
            press("card_menu_m1"); look(); press("mi_op_view_m1"); repeat(6) { look() }
            assertEquals("Signed by Bo This message's seal doesn't match, so it was not opened.", seen["txt_provenance_message_m1"]?.text)
            assertFalse("txt_chat_details_status" in seen)
        }
    }

    /** What didn't leave stands in the conversation, where it was written, with the way to send it again. */
    @Test
    fun aMessageThatWasNotSentStandsAtTheEndOfTheConversation() {
        val node = Node().apply { sendError = NodeRefusal("chat.message_too_large", "too long", 413) }
        chat(node) { vm, look ->
            vm.setDraft("hello"); look(); press("btn_chat_send"); look()
            val tag = seen.keys.single { it.startsWith("txt_chat_unsent.") }
            assertTrue(seen.getValue(tag).y > seen.getValue("chat_msg_m1").y && seen.getValue(tag).y < seen.getValue("input_chat_body").y)
            node.sendError = null
            press(tag.replace("txt_chat_unsent.", "btn_chat_unsent_retry.")); look()
            assertFalse(tag in seen)
            assertEquals(listOf("hello", "hello"), node.sent)
        }
    }

    /** One person's chat can hold messages from two rooms, each with another key of theirs: it read "At least 3 people". */
    @Test
    fun aChatOfTwoSaysWhoIsInIt() {
        val node = Node().apply { messages = listOf(said("m1", "hi", author = "bo-in-1"), said("m2", "hi", author = "bo-in-2")) }
        chat(node) { _, _ -> assertEquals("You and Bo", seen["txt_chat_roster"]?.text) }
        // The room's own row wins over what can be counted, also where the writers' persons are not known.
        node.messages = listOf(said("m1", "hi", author = "bo-in-1", person = null), said("m2", "hi", author = "bo-in-2", person = null))
        chat(node) { _, _ -> assertEquals("You and Bo", seen["txt_chat_roster"]?.text) }
    }

    @Test
    fun aHeldMessagesTryAgainSaysWhyItWaits() {
        val node = Node().apply { sendError = NodeRefusal("chat.message_too_large", "too long", 413) }
        chat(node) { vm, look ->
            vm.setDraft("hello"); look()
            press("btn_chat_send"); look()
            val held = vm.unsent.value.single()
            val retry = "btn_chat_unsent_retry.${held.id}"
            assertTrue(seen["txt_chat_unsent.${held.id}"]?.text.orEmpty().startsWith("Not sent: hello"), "${seen["txt_chat_unsent.${held.id}"]?.text}")
            node.gate = CompletableDeferred()
            press("btn_chat_more"); look(); press("btn_chat_refresh"); look()
            Thread.sleep(400); look(); look()
            assertEquals("Reading the room again.", seen["${retry}__reason"]?.text, "${seen.keys.sorted()}")
            TestAutomation.triggerClick(retry); look()
            assertEquals(1, node.sent.size)
            node.gate!!.complete(Unit); look()
            node.sendError = null
            press(retry); look()
            assertEquals(2, node.sent.size)
            assertTrue(vm.unsent.value.isEmpty())
        }
    }
}
