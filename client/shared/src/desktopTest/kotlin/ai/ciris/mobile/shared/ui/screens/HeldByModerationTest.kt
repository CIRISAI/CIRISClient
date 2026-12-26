package ai.ciris.mobile.shared.ui.screens

import ai.ciris.mobile.shared.viewmodels.foundBy
import ai.ciris.mobile.shared.api.CIRISApiClient
import ai.ciris.mobile.shared.api.ChatApi
import ai.ciris.mobile.shared.api.ClientChatApi
import ai.ciris.mobile.shared.api.ClientDrive
import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.CegChatMessage
import ai.ciris.mobile.shared.models.chat.ChatTranscript
import ai.ciris.mobile.shared.models.chat.RoomNames
import ai.ciris.mobile.shared.models.chat.RoomRosterRead
import ai.ciris.mobile.shared.models.chat.ChatCommunity
import ai.ciris.mobile.shared.models.chat.SendChatMessageResult
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.drive.FileDetails
import ai.ciris.mobile.shared.models.drive.MediaPolicy
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.screens.files.FileModeration
import ai.ciris.mobile.shared.ui.screens.files.FilesScreen
import ai.ciris.mobile.shared.viewmodels.FileActState
import ai.ciris.mobile.shared.viewmodels.FilesCohort
import ai.ciris.mobile.shared.viewmodels.FilesState
import ai.ciris.mobile.shared.viewmodels.FilesViewModel
import ai.ciris.mobile.shared.viewmodels.OpenState
import ai.ciris.mobile.shared.viewmodels.RoomRow
import ai.ciris.mobile.shared.viewmodels.UserChatViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.lifecycle.ViewModel
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * **Messages and files a moderator's notice holds, as server 0.7.7 answers them** (CSD-091, CSD-007): the wire bodies
 * through the real client to the real screens. Each says why it is held, and a way to open one is offered only where
 * the node says this viewer has it. A node that sends none of the new members reads as before.
 */
class HeldByModerationTest {

    private val made = mutableListOf<ViewModel>()
    private val servers = mutableListOf<HttpServer>()
    private var savedWords = LocalizationHelper.getManager()
    private val calls = CopyOnWriteArrayList<String>()
    private val seen get() = FirstRunKit.registered
    /** What the last chat drew: a scene takes its tags with it when it closes. */
    private var last: Map<String, FirstRunKit.Box> = emptyMap()

    @BeforeTest fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        FirstRunKit.arm()
    }

    @AfterTest fun tearDown() {
        FirstRunKit.disarm()
        stopViewModels(made)
        servers.forEach { it.stop(0) }
        LocalizationHelper.setManager(savedWords)
        Dispatchers.resetMain()
    }

    private fun serve(routes: Map<String, Pair<Int, String>>): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { ex ->
                ex.requestBody.use { it.readBytes() }
                val call = "${ex.requestMethod} ${ex.requestURI.path}"
                calls += call
                val (status, body) = routes[call] ?: (404 to "")
                val bytes = body.toByteArray()
                ex.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                if (bytes.isNotEmpty()) ex.responseBody.use { it.write(bytes) }
                ex.close()
            }
            start()
        }
        servers += s
        return "http://127.0.0.1:${s.address.port}"
    }

    /** The `moderation` object of 0.7.7; [flag] null is no standing flag, and its three members are null with it. */
    private fun view(reason: String, mayReveal: Boolean, flag: String? = null, classes: List<String> = listOfNotNull(flag)): String {
        fun q(v: String?) = v?.let { "\"$it\"" } ?: "null"
        return """{"flag":${q(flag)},"item_attestation_id":"item-1","flag_attestation_id":${q(flag?.let { "flag-1" })},
            "flagged_by":${q(flag?.let { "carol-room-key" })},"flagged_at_ms":${if (flag == null) "null" else "1766400000000"},
            "withheld":true,"revealed":false,"held_reason":"$reason","classes":${classes.joinToString(",", "[", "]") { "\"$it\"" }},
            "may_reveal":$mayReveal,"flags":[{"class":"infohazard","flagged_by":"carol-room-key","at_ms":1,"cleared":false}]}"""
    }

    private fun messageBody(token: String, moderation: String?, mine: Boolean = false) =
        """{"community_id":"room-1","total":1,"ready":true,"messages":[{"attestation_id":"m1","community_id":"room-1","author":"bob-key",
            "attesting_key_id":"bob-key","asserted_at":"2026-12-22T10:00:00Z","dimension":"chat:message:v1","status":"live","mine":$mine,
            "kind":"message","author_kind":"person","body":null,"reaction":null,"file":null,"unopened_reason":"$token",
            "content_type":"text/plain","viewer_ops":[]${moderation?.let { ",\"moderation\":$it" }.orEmpty()}}]}"""

    /** The transcript as the real client reads it. */
    private fun read(body: String): CegChatMessage = runBlocking {
        ClientChatApi(CIRISApiClient(serve(mapOf("GET /v1/chat/room-1/messages" to (200 to body))), "tok"))
            .transcript(lastUrl(), "room-1").messages.single()
    }

    private fun lastUrl() = "http://127.0.0.1:${servers.last().address.port}"

    /** A node that holds one room, whose transcript is [message] and whose files are [files]' listing. */
    private class OneRoom(private val message: CegChatMessage?) : ChatApi {
        override suspend fun find(nodeUrl: String, contactKeyId: String) = foundBy { open(nodeUrl, contactKeyId) }
        override suspend fun open(nodeUrl: String, contactKeyId: String) = ChatCommunity(communityId = "room-1", memberKeyIds = listOf("me", contactKeyId))
        override suspend fun transcript(nodeUrl: String, communityId: String) =
            ChatTranscript(communityId = communityId, messages = listOfNotNull(message), total = 1, ready = true)
        override suspend fun send(nodeUrl: String, communityId: String, body: String) = SendChatMessageResult(attestationId = "x", communityId = communityId)
    }

    /** The real chat screen over [message] and the files of the node at [filesAt]. */
    private fun chat(message: CegChatMessage?, filesAt: String? = null, done: () -> Boolean = { "chat_msg_unopened_m1" in seen }) {
        seen.clear()
        val none = "http://127.0.0.1:1"
        val drive = { url: String -> ClientDrive(CIRISApiClient(url, "tok"), { NodeEdition.EDITION_2 }) { url } }
        val vm = UserChatViewModel(CIRISApiClient(none), { none }, OneRoom(message), edition = { NodeEdition.EDITION_2 }, driveAt = { drive(filesAt ?: none) }).also { made += it }
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed {
                ChatScreen(
                    viewModel = vm, contactKeyId = null, communityId = "room-1", contactLabel = "Room", memberCount = 3,
                    roomFiles = { FilesViewModel(drive(filesAt ?: none), FilesCohort.COMMUNITY, room = it).also { v -> made += v } },
                    onModerateItem = { _, _ -> },
                )
            }
        }.use { s -> until { s.frames(4); done() }; s.frames(6); last = seen.toMap() }
    }

    /** What the message's row says, and whether it offers to open it. */
    private fun drawn(m: CegChatMessage): Pair<String?, Boolean> {
        chat(m)
        return last["chat_msg_unopened_m1"]?.text to ("btn_moderation_reveal_m1" in last)
    }

    @Test
    fun aHeldMessageSaysWhyAndOffersToOpenOnlyWhereTheNodeSaysSo() {
        val cases = listOf(
            Triple("withheld_by_moderation", view("flag", true, "infohazard"), "A moderator of this room flagged this as potentially harmful. You can choose to see it." to true),
            Triple("withheld_by_moderation", view("flag", true, "reported"), "A moderator of this room flagged this as reported. You can choose to see it." to true),
            Triple("withheld_by_moderation", view("flag", false, "reported"), "A moderator flagged this as reported." to false),
            // A class with no word: the sentence that existed before, and no id.
            Triple("withheld_by_moderation", view("flag", true, "graphic_x"), "A moderator of this room flagged this message, so it stays hidden until you choose to see it." to true),
            Triple("withheld_by_moderation", view("flag", false, "graphic_x"), "Withheld by a moderator" to false),
            Triple("withheld_by_moderation", view("gated", true, classes = listOf("infohazard")), "The room's members lifted a moderator's hold on this, and it stays behind this notice. You can choose to see it." to true),
            Triple("withheld_by_moderation", view("removed", false), "This was reported and nobody kept it within 48 hours, so it isn't shown." to false),
            Triple("moderation_undecided", view("undecided", false), "This is held while this device checks a moderator's flag on it. It shows if the flag doesn't stand." to false),
            // The reason alone, with no moderation object.
            Triple("moderation_undecided", null, "This is held while this device checks a moderator's flag on it. It shows if the flag doesn't stand." to false),
        )
        for ((token, moderation, want) in cases) {
            for (mine in listOf(false, true)) {
                val m = read(messageBody(token, moderation, mine))
                assertEquals("", m.body, "a null body decodes")
                assertEquals(want, drawn(m), "$token $moderation mine=$mine")
                assertFalse(last.values.any { it.text.orEmpty().let { t -> "graphic_x" in t || "carol-room-key" in t } }, "no id is drawn")
                assertNull(last["chat_moderation_note_m1"]?.text?.takeIf { "cleared" in it }, "a held row never says its flag was cleared")
            }
        }
    }

    @Test
    fun anOlderNodesHeldMessageReadsAsBefore() {
        val old = """{"flag":"infohazard","item_attestation_id":"item-1","flag_attestation_id":"f1","flagged_by":"mod","withheld":true,"revealed":false}"""
        val said = drawn(read(messageBody("withheld_by_moderation", old)))
        assertEquals("A moderator of this room flagged this message, so it stays hidden until you choose to see it." to true, said)
        assertEquals("A moderator flagged this as potentially harmful.", last["chat_moderation_note_m1"]?.text)
    }

    // ── Files ─────────────────────────────────────────────────────────────────────────────────

    /** [leaky] sends the content members beside the hold: they are not drawn. */
    private fun fileRow(token: String?, moderation: String?, leaky: Boolean = false) =
        """{"attestation_id":"f1","community_id":"room-1","author":"bob-key","name":${if (leaky) "\"secret.png\"" else "null"},
            "format":${if (leaky) "\"image/png\"" else "null"},"size":null,"sha256":null,"digest":null,"status":"live",
            "unopened_reason":${token?.let { "\"$it\"" } ?: "null"},"asserted_at":"2026-12-22T10:00:00Z"${moderation?.let { ",\"moderation\":$it" }.orEmpty()}}"""

    private fun filesVm(row: String, more: Map<String, Pair<Int, String>> = emptyMap()): FilesViewModel {
        val url = serve(mapOf("GET /v1/chat/room-1/files" to (200 to """{"community_id":"room-1","files":[$row]}""")) + more)
        val vm = FilesViewModel(ClientDrive(CIRISApiClient(url, "tok"), { NodeEdition.EDITION_2 }) { url }, FilesCohort.COMMUNITY, room = "room-1")
        made += vm
        vm.refresh()
        until { vm.state.value is FilesState.Listed }
        return vm
    }

    private fun until(what: () -> Boolean) {
        var n = 0
        while (!what()) { check(n++ < 300) { "never happened; drawn: ${seen.keys.sorted()}" }; Thread.sleep(10) }
    }

    private fun entryOf(vm: FilesViewModel) = assertIs<FilesState.Listed>(vm.state.value).groups.single().entries.single()

    /** The listing the real client read, answered at once: the scene is drawn on this thread. */
    private class Read(real: ClientDrive, private val listing: DriveListing) : DriveApi by real {
        override suspend fun readDrive(cohort: String?, roomId: String?, limit: Int, after: String?) = listing
        override suspend fun readMediaPolicy(): MediaPolicy = throw NodeRefusal(null, null, 404)
        override suspend fun readFileMeta(attestationId: String): FileDetails = throw NodeRefusal(null, null, 404)
    }

    /** A file from somebody this device refuses (CSD-152): a line in its place, and each can be shown. The server filters none. */
    @Test
    fun aBlockedPersonsFileStandsBehindALine() {
        val row = entryOf(filesVm(fileRow(token = null, moderation = null, leaky = true)))
        seen.clear()
        val url = lastUrl()
        val real = ClientDrive(CIRISApiClient(url, "tok"), { NodeEdition.EDITION_2 }) { url }
        val vm = FilesViewModel(Read(real, DriveListing(entries = listOf(row))), FilesCohort.COMMUNITY, room = "room-1").also { made += it }
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed { FilesScreen(viewModel = vm, fromBlocked = { it.authorKeyId == "bob-key" }) }
        }.use { s ->
            until { s.frames(4); "txt_files_blocked.f1" in seen }
            assertEquals("A file from someone you blocked, hidden on this device.", seen["txt_files_blocked.f1"]?.text)
            assertFalse("files_row_f1" in seen || seen.values.any { "secret.png" in it.text.orEmpty() })
            assertTrue(TestAutomation.triggerClick("btn_files_blocked_show.f1"))
            until { s.frames(4); "files_row_f1" in seen }
        }
    }

    private fun filesDrawn(row: DriveEntry, act: (FirstRunKit.Scene) -> Unit = {}) {
        seen.clear()
        val url = lastUrl()
        val real = ClientDrive(CIRISApiClient(url, "tok"), { NodeEdition.EDITION_2 }) { url }
        val vm = FilesViewModel(Read(real, DriveListing(entries = listOf(row))), FilesCohort.COMMUNITY, room = "room-1").also { made += it }
        FirstRunKit.Scene(420, 900, 1f) {
            FirstRunKit.Themed { FilesScreen(viewModel = vm, moderation = FileModeration(isModerator = true, onModerateAuthor = {}, isReviewer = true)) }
        }.use { s -> until { s.frames(4); "files_row_f1" in seen }; act(s) }
    }

    @Test
    fun aHeldFileSaysWhyWithNoNameAndNoWayToOpenUnlessTheNodeSaysSo() {
        for ((token, moderation, words, opens) in listOf(
            Held("withheld_by_moderation", view("flag", true, "infohazard"), "A moderator of this room flagged this as potentially harmful. You can choose to see it.", true),
            Held("withheld_by_moderation", view("flag", true, "graphic_x"), "Withheld by a moderator", true),
            Held("withheld_by_moderation", view("gated", true), "The room's members lifted a moderator's hold on this, and it stays behind this notice. You can choose to see it.", true),
            Held("withheld_by_moderation", view("removed", false), "This was reported and nobody kept it within 48 hours, so it isn't shown.", false),
            Held("moderation_undecided", view("undecided", false), "This is held while this device checks a moderator's flag on it. It shows if the flag doesn't stand.", false),
        )) for (leaky in listOf(false, true)) {
            val vm = filesVm(fileRow(token, moderation, leaky))
            val e = entryOf(vm)
            assertNull(e.filename); assertNull(e.mediaType); assertTrue(e.nameUnread)
            assertEquals(opens, fileOpens(e), words)
            filesDrawn(e) { s ->
                val said = assertNotNull(seen["files_withheld_f1"], "${seen.keys.sorted()}").text
                assertTrue(said == null || said == words, "the row says why: $said")
                assertTrue(TestAutomation.triggerClick("btn_receipt_f1"), "${seen.keys.sorted()}")
                until { s.frames(4); "btn_file_act_withdraw_f1" in seen }
                assertNull(seen["btn_receipt_act_open_f1"], "no Open on a held file")
                assertEquals(opens, "btn_file_act_reveal_f1" in seen, "$words: ${seen.keys.sorted()}")
                assertFalse(seen.keys.any { it.startsWith("btn_file_act_flag_") || it.startsWith("btn_file_act_appeal_") || it.startsWith("btn_file_act_clear_") }, "nothing new to flag")
                assertFalse("btn_file_act_report_f1" in seen, "this edition takes no report by a member, so none is offered, not even a greyed one")
            }
        }
    }

    private fun names() = RoomNames(RoomRosterRead.NotAsked, emptyMap(), pairName = null, isPair = false)

    private data class Held(val token: String, val moderation: String, val words: String, val opens: Boolean)

    @Test
    fun aHeldFilesLineInTheChatSaysWhyAndOpensOnlyByChoice() {
        for ((token, moderation, opens) in listOf(
            Triple("withheld_by_moderation", view("flag", true, "infohazard"), true),
            Triple("withheld_by_moderation", view("removed", false), false),
            Triple("moderation_undecided", null, false),
        )) {
            val url = serve(mapOf("GET /v1/chat/room-1/files" to (200 to """{"community_id":"room-1","files":[${fileRow(token, moderation, leaky = true)}]}""")))
            chat(null, url) { "note_chat_file_added.f1" in seen }
            val line = last["note_chat_file_added.f1"]?.text.orEmpty()
            assertTrue(" · " in line && "secret.png" !in line, line)
            assertEquals(opens, "btn_chat_file_added_open.f1" in last, line)
        }
    }

    /** A 0.6 transcript has no file rows, so a hold changes nothing in it: the quiet read reads the files all the same. */
    @Test
    fun aFileHeldWhileTheChatIsOpenLosesItsNameWithTheNextRead() {
        val named = fileRow(null, null).replace("\"name\":null", "\"name\":\"held-note.txt\"")
        fun listing(row: String) = 200 to """{"community_id":"room-1","files":[$row]}"""
        val node = java.util.concurrent.ConcurrentHashMap(mapOf("GET /v1/chat/room-1/files" to listing(named)))
        val url = serve(node)
        val drive = ClientDrive(CIRISApiClient(url, "tok"), { NodeEdition.EDITION_2 }) { url }
        val none = "http://127.0.0.1:1"
        val vm = UserChatViewModel(CIRISApiClient(none), { none }, OneRoom(null), edition = { NodeEdition.EDITION_2 }, driveAt = { drive }).also { made += it }
        fun file() = vm.timeline.value.filterIsInstance<RoomRow.FileAdded>().singleOrNull()?.entry
        vm.enterRoom("room-1", "Room", 3)
        until { file() != null && !vm.loading.value }
        assertEquals("held-note.txt", file()?.filename)
        // The files panel over the chat, with the file open in it.
        val panel = filesVm(named)
        panel.follow(listOfNotNull(file()))
        assertEquals("held-note.txt", entryOf(panel).filename, "nothing is held: the panel's list is left alone")

        node["GET /v1/chat/room-1/files"] = listing(fileRow("withheld_by_moderation", view("flag", true, "reported")))
        runBlocking { assertNotNull(vm.poll()).join() }
        until { file()?.nameUnread == true }
        assertNull(file()?.filename, "the hold takes the name off the open chat")
        panel.follow(listOfNotNull(file()))
        assertNull(entryOf(panel).filename, "and off the open panel")

        // What a copied conversation says of it.
        val tr = { k: String, p: Map<String, String> -> FirstRunKit.english.getString(k, p) }
        val copied = transcriptCopyLines(vm.timeline.value, names(), tr) { it.entry.filename ?: tr("mobile.files_name_unread", emptyMap()) }.single().text
        assertFalse("held-note" in copied, copied)
        assertTrue("A moderator of this room flagged this as reported." in copied, copied)
    }

    /** The uploader's own line, with no name to say: never "You added Name can't be read here to the room". */
    @Test
    fun anOwnFileWithNoNameIsNotNamedByTheReasonItHasNone() {
                val tr = { k: String, p: Map<String, String> -> FirstRunKit.english.getString(k, p) }
        fun said(token: String, moderation: String?): String {
            val row = entryOf(filesVm(fileRow(token, moderation)))
            return transcriptCopyLines(listOf(RoomRow.FileAdded(row, mine = true)), names(), tr) { tr("mobile.files_name_unread", emptyMap()) }.single().text
        }
        assertEquals("You · A moderator of this room flagged this as reported. You can choose to see it.", said("withheld_by_moderation", view("flag", true, "reported")))
        assertEquals("You · Name can't be read here", said("key_not_held", null))
    }

    @Test
    fun aFileHeldSinceTheListWasReadSaysSoInsteadOfOpening() {
        val vm = filesVm(
            fileRow(null, null).replace("\"name\":null", "\"name\":\"a.txt\""),
            mapOf("GET /v1/files/f1" to (200 to """{"attestation_id":"f1","community_id":"room-1","name":null,"format":null,"size":null,"sha256":null,"data_base64":null,
                "unopened_reason":"moderation_undecided","moderation":${view("undecided", false)}}""")),
        )
        assertTrue(fileOpens(entryOf(vm)), "an unheld file opens as before")
        vm.openFile(entryOf(vm))
        until { vm.open.value !is OpenState.Opening }
        val open = assertIs<OpenState.Refused>(vm.open.value)
        assertNull(open.refusal, "it was answered: the row's own words say why it is held")
        assertNull(open.entry.filename)
        assertFalse(fileOpens(open.entry))
    }

    @Test
    fun aRefusedChoiceToSeeKeepsTheNodesId() {
        val refusal = """{"error":"nothing here can open it","reason_id":"moderation.cannot_be_shown"}"""
        val vm = filesVm(fileRow("withheld_by_moderation", view("flag", true, "infohazard")), mapOf("POST /v1/chat/room-1/items/item-1/reveal" to (409 to refusal)))
        vm.revealFile(entryOf(vm))
        until { vm.act.value !is FileActState.Working }
        assertTrue("POST /v1/chat/room-1/items/item-1/reveal" in calls)
        assertEquals("moderation.cannot_be_shown", assertIs<FileActState.Refused>(vm.act.value).refusal.reasonId)
        val url = lastUrl()
        val e = assertFailsWith<NodeRefusal> { runBlocking { ClientChatApi(CIRISApiClient(url, "tok")).reveal(url, "room-1", "item-1") } }
        assertEquals("moderation.cannot_be_shown", e.reasonId)
    }
}
