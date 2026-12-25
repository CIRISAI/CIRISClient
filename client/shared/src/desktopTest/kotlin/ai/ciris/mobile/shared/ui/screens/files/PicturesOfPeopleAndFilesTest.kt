package ai.ciris.mobile.shared.ui.screens.files

import ai.ciris.mobile.shared.api.*
import ai.ciris.mobile.shared.models.chat.WithdrawEffect
import ai.ciris.mobile.shared.models.drive.*
import ai.ciris.mobile.shared.models.federation.*
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.platform.*
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.ui.screens.*
import ai.ciris.mobile.shared.ui.nav.LocalInsideShell
import ai.ciris.mobile.shared.viewmodels.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Density
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.*
import kotlin.test.*

/** Pictures for the eye only: not part of the change. */
class PicturesOfPeopleAndFilesTest {
    private val made = mutableListOf<androidx.lifecycle.ViewModel>()
    @BeforeTest fun arm() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { true })
    }
    @AfterTest fun off() {
        TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
        stopViewModels(made); Dispatchers.resetMain()
    }
    private fun draw(name: String, h: Int = 1600, page: @Composable () -> Unit, steps: ((String) -> Unit) -> Unit = {}) {
        ImageComposeScene(780, h, Density(2f)) { FirstRunKit.Themed { CompositionLocalProvider(LocalInsideShell provides true) { page() } } }.use { s ->
            var at = 0L
            fun look() = repeat(12) { s.render(at).close(); at += 100_000_000L }
            look(); steps { TestAutomation.triggerClick(it); look() }
            val png = s.render(at).use { it.encodeToData()!!.bytes }
            java.util.Base64.getEncoder().encodeToString(png).chunked(3000).forEachIndexed { n, c -> println("[measured] PIC $name $n $c") }
        }
    }
    private class D(val rooms: Map<String?, List<DriveEntry>>) : DriveApi {
        override suspend fun readDrive(cohort: String?, roomId: String?, limit: Int, after: String?) = DriveListing(entries = rooms[roomId].orEmpty(), withdrawEffect = WithdrawEffect(null, "bytes_removed_except_signer"))
        override suspend fun readFile(attestationId: String, cohort: String, roomId: String?): OpenedFile = throw IllegalStateException()
        override suspend fun readWithdrawEffect(roomId: String): WithdrawEffect? = null
        override suspend fun withdrawFile(attestationId: String, cohort: String, roomId: String?) {}
        override suspend fun readFileMeta(attestationId: String) = FileDetails(attestationId, size = 482_113, format = "application/pdf", sha256 = "2cf24dba5fb0a30e26e83b2ac5b9e29e", status = "live", assertedAt = "2026-12-24T10:00:00Z", unopenedReason = null)
        override suspend fun readCustody(attestationId: String, cohort: String, roomId: String?): CustodyAnswer = CustodyAnswer.V62(
            kotlinx.serialization.json.Json { ignoreUnknownKeys = true; coerceInputValues = true }.decodeFromString("{\"attestation_id\":\"$attestationId\",\"copies_here\":2,\"devices\":[{\"key_id\":\"d1\",\"state\":\"here\"},{\"key_id\":\"d2\",\"state\":\"here\"}]}"))
        override suspend fun writeFileStreamed(cohort: String, roomId: String?, mediaType: String, file: PickedFileStream, onProgress: (Long, Long) -> Unit): FileWritten = awaitCancellation()
        override suspend fun writeFile(write: FileWrite) = throw UnsupportedOperationException()
        override suspend fun readNotes(): NoteListing = throw UnsupportedOperationException()
        override suspend fun writeNote(body: String) = throw UnsupportedOperationException()
        override suspend fun readMediaPolicy(): MediaPolicy = throw NodeRefusal(null, null, 404)
    }
    private fun g(id: String, name: String, n: Int, day: String) = CommunityRoom(communityId = id, name = name, memberCount = n, foundedAt = day + "T10:00:00Z", isNotesRoom = false, myKeyId = "me",
        members = listOf(CommunityRoomMember("me", isMe = true), CommunityRoomMember("sam", servedName = "Sam Rivera"), CommunityRoomMember("ann", servedName = "Ann Hill")))
    private val groups = listOf(g("room-aaaaaaaa-1111", "Hill walkers", 5, "2026-11-02"), g("room-bbbbbbbb-2222", "Book club", 3, "2026-12-01"), g("room-cccccccc-3333", "", 2, "2026-12-20"))
    private fun f(id: String, room: String?, by: String, name: String, type: String, at: String) = DriveEntry(if (room == null) "self" else "community", room ?: "r", id, by, at, name, type, "here", "")

    @Test fun pictures() {
        val today = kotlinx.datetime.Clock.System.now().toString()
        val own = D(mapOf(null to listOf(f("a", null, "me", "Rent agreement.pdf", "application/pdf", today), f("b", null, "me", "Garden.jpg", "image/jpeg", "2026-12-21T10:12:00Z"))))
        fun ownVm() = FilesViewModel(own, FilesCohort.SELF).also { made += it }
        draw("files-own", page = { remembered(ownVm()) })
        draw("files-own-details", 2400, page = { remembered(ownVm()) }) { it("btn_receipt_a") }
        draw("files-own-remove", page = { remembered(ownVm()) }) { it("btn_receipt_a"); it("btn_file_act_withdraw_a") }
        draw("files-empty", page = { remembered(FilesViewModel(D(emptyMap()), FilesCohort.SELF).also { made += it }) })
        val (a, b, c) = groups.map { it.communityId }
        val shared = D(mapOf(a to listOf(f("m", a, "sam", "Route.pdf", "application/pdf", today), f("l", a, "me", "Packing list.txt", "text/plain", "2026-12-20T18:40:00Z")), b to listOf(f("n", b, "ann", "Chapter 3.pdf", "application/pdf", "2026-12-19T09:05:00Z"), f("o", b, "nobody", "Cover.png", "image/png", "2026-12-18T09:05:00Z")), c to emptyList()))
        fun groupVm() = FilesViewModel(shared, FilesCohort.COMMUNITY) { groups }.also { made += it }
        draw("files-groups", 1900, page = { remembered(groupVm()) })
        draw("files-group-details", 2400, page = { remembered(groupVm()) }) { it("btn_receipt_m") }
        draw("files-choose", 1900, page = { remembered(groupVm()) }) {
            TestAutomationState.armDriveFile(PickedFileStream("Weather.pdf", "application/pdf", 1000, ByteArray(0)) { ByteReadChannel(ByteArray(0)) }); it("btn_files_add")
        }
        val node = object : ContactsApi, ConsentWithdrawApi, ConnectRequestsApi {
            override suspend fun listContacts(nodeUrl: String) = ContactListResponse(contacts = listOf(
                Contact(keyId = "urn:ietf:params:oauth:ckt:sha-256:AnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnn0", servedName = "Ann Hill", kind = "user", chatStarted = true),
                Contact(keyId = "urn:ietf:params:oauth:ckt:sha-256:SamSamSamSamSamSamSamSamSamSamSamSamSamSam0", servedName = "Sam Rivera", kind = "user", chatStarted = false, trust = PeerTrustState.TRUSTED, grant = ContactGrant(attestingKeyId = "me-key", dimension = "consent:replication:v1", subjectKeyIds = listOf("urn:ietf:params:oauth:ckt:sha-256:SamSamSamSamSamSamSamSamSamSamSamSamSamSam0"), cohortScope = "self", forKeyId = "scout-key", consentPrefixes = listOf("chat:", "file:"))),
                Contact(keyId = "urn:ietf:params:oauth:ckt:sha-256:BotBotBotBotBotBotBotBotBotBotBotBotBotBot0", servedName = "Scout", kind = "agent", chatStarted = true)), total = 3)
            override suspend fun listRooms(nodeUrl: String) = groups.take(1)
            override suspend fun listPeers() = FederationPeerListResponse()
            override suspend fun addContact(nodeUrl: String, keyId: String) = throw NodeRefusal(null, null, 0)
            override suspend fun contactCode(nodeUrl: String, nodes: String?) = throw NodeRefusal(null, null, 0)
            override suspend fun announceThisDevice(nodeUrl: String) = throw NodeRefusal(null, null, 0)
            override suspend fun removeContact(nodeUrl: String, keyId: String) = throw NodeRefusal(null, null, 0)
            override suspend fun revokeGrant(nodeUrl: String, attestationId: String, token: String?) = throw NodeRefusal(null, null, 0)
            override suspend fun list(nodeUrl: String) = emptyList<ConnectRequest>()
            override suspend fun tryNow(nodeUrl: String, requestId: String) {}
            override suspend fun cancel(nodeUrl: String, requestId: String) {}
        }
        val opens = ContactOpens(nodeKeeps = { true }, kept = node, find = { _, _ -> FoundChat(ChatWithPerson.NONE) }) { _, _, _ -> throw IllegalStateException() }.also { made += it }
        fun people() = ContactsViewModel(CIRISApiClient(baseUrl = "http://node.invalid:4243"), { "http://node.invalid:4243" }, node, node, edition = { NodeEdition.EDITION_2 }, opens = opens, removalEndsContact = { true }, pendingWait = { awaitCancellation() }).also { made += it }
        val founding: CommunitiesViewModel? = null
        ai.ciris.mobile.shared.ceg.PersonNames.learnOwn("me-key", "Eva"); ai.ciris.mobile.shared.ceg.PersonNames.learnRoomMembers(mapOf("scout-key" to "Scout"))
        for ((n, press) in listOf("people" to null, "people-details" to "btn_receipt_urn:ietf:params:oauth:ckt:sha-256:AnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnnAnn0", "consent-details" to "btn_receipt_urn:ietf:params:oauth:ckt:sha-256:SamSamSamSamSamSamSamSamSamSamSamSamSamSam0", "assistant-details" to "btn_receipt_urn:ietf:params:oauth:ckt:sha-256:BotBotBotBotBotBotBotBotBotBotBotBotBotBot0")) {
            val vm = people()
            draw(n, if (press == null) 1600 else 2000, page = { ContactsScreen(vm, onBack = {}, onOpenChat = { _, _, _ -> }, destination = PeopleDestination(camera = QrCameraAccess.Granted, onOpenGroup = {}, founding = founding)) }) { p -> press?.let(p) }
        }
    }
    @Composable private fun remembered(vm: FilesViewModel) { val one = androidx.compose.runtime.remember { vm }; FilesScreen(one) }
}
