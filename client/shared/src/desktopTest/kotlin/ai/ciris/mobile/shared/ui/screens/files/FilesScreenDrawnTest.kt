package ai.ciris.mobile.shared.ui.screens.files

import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.HouseholdsApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.localization.LocalizationHelper
import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.chat.WithdrawEffect
import ai.ciris.mobile.shared.models.drive.CustodyAnswer
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.drive.FileDetails
import ai.ciris.mobile.shared.models.drive.FileWrite
import ai.ciris.mobile.shared.models.drive.FileWritten
import ai.ciris.mobile.shared.models.drive.MediaPolicy
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.drive.OpenedFile
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.models.federation.CommunityRoomMember
import ai.ciris.mobile.shared.models.federation.Contact
import ai.ciris.mobile.shared.models.federation.FamilyChangeProposal
import ai.ciris.mobile.shared.models.federation.FamilyCosignResponse
import ai.ciris.mobile.shared.models.federation.FamilyDto
import ai.ciris.mobile.shared.models.federation.FamilyListResponse
import ai.ciris.mobile.shared.models.federation.FamilySignatureDto
import ai.ciris.mobile.shared.models.federation.GroupInviteList
import ai.ciris.mobile.shared.models.federation.InviteSent
import ai.ciris.mobile.shared.models.federation.InviteWithdrawn
import ai.ciris.mobile.shared.platform.PickedFileStream
import ai.ciris.mobile.shared.platform.TestAutomation
import ai.ciris.mobile.shared.testing.TestAutomationState
import ai.ciris.mobile.shared.ui.primitives.FirstRunKit
import ai.ciris.mobile.shared.ui.primitives.ImageComposeScene
import ai.ciris.mobile.shared.ui.primitives.ReceiptTags
import ai.ciris.mobile.shared.viewmodels.FilesCohort
import ai.ciris.mobile.shared.viewmodels.FilesViewModel
import ai.ciris.mobile.shared.viewmodels.HouseholdsViewModel
import ai.ciris.mobile.shared.viewmodels.stopViewModels
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the Files page draws and what a press on it does (CSD-007), on the real screen and view model with a drive that answers as told. */
class FilesScreenDrawnTest {
    private val drawn = mutableMapOf<String, String?>()
    private val made = mutableListOf<ViewModel>()
    private var savedWords = LocalizationHelper.getManager()

    private class Drive : DriveApi {
        var listError: Exception? = null
        var openError: Exception? = null
        var effect: WithdrawEffect? = null
        var effectError: Exception? = null
        var effectGate: CompletableDeferred<Unit>? = null
        val effectAsks = mutableListOf<String>()
        val withdrawn = mutableListOf<String>()
        /** One gate per upload, in order: each ends when its own is let go. */
        val uploads = mutableListOf<CompletableDeferred<FileWritten>>()
        /** Which circle and room each read of the list asked for. */
        val asked = mutableListOf<Pair<String?, String?>>()
        /** What each group holds; null: every room holds the one file. */
        var rooms: Map<String, List<DriveEntry>>? = null
        val wrote = mutableListOf<Pair<String?, String>>()
        override suspend fun readDrive(cohort: String?, roomId: String?, limit: Int, after: String?): DriveListing {
            asked += cohort to roomId
            listError?.let { throw it }
            rooms?.let { r -> return DriveListing(entries = r[roomId] ?: throw NodeRefusal(null, null, 502)) }
            return DriveListing(entries = listOf(DriveEntry(cohort ?: "self", roomId ?: "room-me", "f1", "me", "2026-12-24T10:00:00Z", "plan.txt", "text/plain", "here", "")))
        }
        override suspend fun readFile(attestationId: String, cohort: String, roomId: String?): OpenedFile = throw openError ?: IllegalStateException("closed")
        override suspend fun readWithdrawEffect(roomId: String): WithdrawEffect? {
            effectAsks += roomId
            effectGate?.await()
            effectError?.let { throw it }
            return effect
        }
        var withdrawError: Exception? = null
        override suspend fun withdrawFile(attestationId: String, cohort: String, roomId: String?) { withdrawn += attestationId; withdrawError?.let { throw it } }
        override suspend fun readFileMeta(attestationId: String) =
            FileDetails(attestationId, size = 5, format = "text/plain", sha256 = "2cf2", status = "live", assertedAt = "2026-12-24T10:00:00Z", unopenedReason = null)
        override suspend fun readCustody(attestationId: String, cohort: String, roomId: String?): CustodyAnswer = throw NodeRefusal(null, null, 404)
        override suspend fun writeFileStreamed(cohort: String, roomId: String?, mediaType: String, file: PickedFileStream, onProgress: (Long, Long) -> Unit): FileWritten {
            wrote += roomId to file.name
            onProgress(file.sizeBytes / 2, file.sizeBytes)
            return CompletableDeferred<FileWritten>().also { uploads += it }.await()
        }
        override suspend fun writeFile(write: FileWrite) = throw UnsupportedOperationException()
        override suspend fun readNotes(): NoteListing = throw UnsupportedOperationException()
        override suspend fun writeNote(body: String) = throw UnsupportedOperationException()
        override suspend fun readMediaPolicy(): MediaPolicy = throw NodeRefusal(null, null, 404)
    }

    private fun stream(name: String) = PickedFileStream(name, "text/plain", 1_000, ByteArray(0)) { ByteReadChannel(ByteArray(0)) }
    private val written = FileWritten("new", addressed = true, cohort = "self", room = "self", tier = "Self", crossed = true)

    @BeforeTest
    fun arm() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        savedWords = LocalizationHelper.getManager()
        LocalizationHelper.setManager(FirstRunKit.english)
        TestAutomation.configure(
            onRegister = { tag, _, _, _, _, text -> drawn[tag] = text },
            onUnregister = { drawn.remove(it) },
            onSetScreen = {},
            onClear = { drawn.clear() },
            isEnabled = { true },
        )
    }

    @AfterTest
    fun disarm() {
        TestAutomation.configure(onRegister = { _, _, _, _, _, _ -> }, onUnregister = {}, onSetScreen = {}, onClear = {}, isEnabled = { false })
        LocalizationHelper.setManager(savedWords)
        stopViewModels(made)
        Dispatchers.resetMain()
    }

    /** The page in English, kept up while [steps] press on it: `press(tag)` says whether the tag took the press. */
    private fun page(
        drive: Drive, vm: FilesViewModel = FilesViewModel(drive, FilesCohort.SELF),
        steps: (vm: FilesViewModel, press: (String) -> Boolean, look: () -> Unit) -> Unit,
    ) {
        made += vm
        drawn.clear()
        ImageComposeScene(1080, 2400, Density(2f)) { FirstRunKit.Themed { FilesScreen(vm) } }.use { scene ->
            var at = 0L
            val look = { repeat(10) { scene.render(at).close(); at += 100_000_000L } }
            look()
            steps(vm, { tag -> TestAutomation.triggerClick(tag).also { look() } }, look)
        }
    }

    // ── A household's files, on a device that has households ─────────────────

    private class Homes : HouseholdsApi {
        var error: Exception? = null
        var reads = 0
        override suspend fun listFamilies(after: String?): FamilyListResponse {
            reads++
            error?.let { throw it }
            return FamilyListResponse(families = listOf(FamilyDto("fam-1", "Hill House")))
        }
        override suspend fun contacts() = emptyList<Contact>()
        override suspend fun myKeyId(): String? = null
        override suspend fun createFamily(name: String, consensusProtocol: String?, members: List<String>): FamilyDto = notHere()
        override suspend fun dissolveFamily(familyId: String) { notHere() }
        override suspend fun addMember(familyId: String, keyId: String, role: String?): InviteSent? = notHere()
        override suspend fun inviteMember(familyId: String, keyId: String, role: String?): InviteSent = notHere()
        override suspend fun listInvites(familyId: String): GroupInviteList = notHere()
        override suspend fun withdrawInvite(familyId: String, proposalId: String): InviteWithdrawn = notHere()
        override suspend fun removeMember(familyId: String, keyId: String) { notHere() }
        override suspend fun changeRole(familyId: String, keyId: String, role: String) { notHere() }
        override suspend fun leave(familyId: String) { notHere() }
        override suspend fun proposeChange(familyId: String, action: String, keyId: String?, role: String?): FamilyChangeProposal = notHere()
        override suspend fun cosign(familyId: String, envelope: JsonObject, signatures: List<FamilySignatureDto>): FamilyCosignResponse = notHere()
        override suspend fun assemble(familyId: String, envelope: JsonObject, signatures: List<FamilySignatureDto>) { notHere() }
        private fun notHere(): Nothing = throw UnsupportedOperationException()
    }

    /** The Family tab with its households, kept up while [steps] press on it. */
    private fun familyPage(drive: Drive, homes: HouseholdsViewModel, steps: (press: (String) -> Boolean) -> Unit) {
        made += homes
        val vm = FilesViewModel(drive, FilesCohort.FAMILY).also { made += it }
        drawn.clear()
        ImageComposeScene(1080, 2400, Density(2f)) { FirstRunKit.Themed { FilesScreen(vm, households = homes) } }.use { scene ->
            var at = 0L
            val look = { repeat(10) { scene.render(at).close(); at += 100_000_000L } }
            look()
            steps { tag -> TestAutomation.triggerClick(tag).also { look() } }
        }
    }

    // csd-case: CSD-007 edition=ok
    // csd-case: CSD-007 households=failed
    // csd-case: CSD-007 households=ok
    @Test
    fun refreshOnTheFamilyTabAsksForTheHouseholdsAndThenForTheFilesOfTheOneThatIsPicked() {
        val drive = Drive()
        val homes = Homes().apply { error = java.net.ConnectException("Connection refused") }
        familyPage(drive, HouseholdsViewModel(homes, { NodeEdition.EDITION_1 })) { press ->
            assertEquals("error", drawn[FilesTags.HOUSEHOLD_STATE])
            assertTrue(drive.asked.isEmpty(), "with no household there is nothing to ask for")
            assertTrue(drawn.values.none { "Connection" in it.orEmpty() }, "$drawn")
            homes.error = null
            assertTrue(press(FilesTags.REFRESH))
            assertEquals("populated", drawn[FilesTags.HOUSEHOLD_STATE], "Refresh asks for what had failed")
            assertEquals<Pair<String?, String?>>("family" to "fam-1", drive.asked.last())
            val before = drive.asked.size
            assertTrue(press(FilesTags.REFRESH))
            assertTrue(drive.asked.size > before)
            assertEquals<Pair<String?, String?>>("family" to "fam-1", drive.asked.last())
            assertTrue("files_row_f1" in drawn, "its files are listed again, not \"pick a household\": ${drawn.keys}")
        }
    }

    @Test
    fun aHouseholdsReadThatWasRefusedSaysWhyInTheBundlesWords() {
        val homes = Homes().apply { error = NodeRefusal("family.owner_session_required", "owner session required for /v1/families", 403) }
        familyPage(Drive(), HouseholdsViewModel(homes, { NodeEdition.EDITION_1 })) {
            assertEquals("Households belong to this device's owner. Sign in as the owner.", drawn["files_households_error"])
        }
        homes.error = NodeRefusal("family.something_new", "a reason of a newer server", 409)
        familyPage(Drive(), HouseholdsViewModel(homes, { NodeEdition.EDITION_1 })) {
            assertTrue(drawn["files_households_error"].orEmpty().startsWith("Couldn't read this"), "$drawn")
            assertTrue(drawn.values.none { "newer server" in it.orEmpty() }, "$drawn")
        }
    }

    // csd-case: CSD-007 drive=failed
    @Test
    fun aListThatCouldNotBeReadSaysSoAndNothingOfWhatBroke() {
        for (e in listOf(java.net.ConnectException("Connection refused"), NodeRefusal(null, "Bad Gateway", 502))) page(Drive().apply { listError = e }) { _, _, _ ->
            val said = drawn[FilesTags.ERROR].orEmpty()
            assertTrue(said.startsWith("No answer came back for these files"), said)
            assertTrue("Connection" !in said && "Gateway" !in said, said)
        }
    }

    // csd-case: CSD-007 edition=failed
    @Test
    fun aDeviceThatNeverSaidWhichItIsHasAFamilyTabThatSaysItCouldNotBeRead() {
        val homes = Homes()
        familyPage(Drive(), HouseholdsViewModel(homes, { NodeEdition.UNKNOWN }, unreachable = { true })) {
            assertEquals("error", drawn[FilesTags.HOUSEHOLD_STATE])
            assertFalse(FilesTags.NO_HOUSEHOLD in drawn, "that is not a person without a household")
        }
        assertEquals(0, homes.reads, "and nothing is asked that it may not know")
    }

    // ── What a withdraw does, before the press (CIRISClient#692) ─────────────

    @Test
    fun theWithdrawSheetSaysWhatHappensToTheContentsBeforeAnythingIsSent() {
        val removed = "The devices of whoever shared it keep a copy and show it to no one. All others are asked to remove the file's contents."
        val here = "This device deletes its own copy of the contents, unless another file here has the same contents."
        val unknown = "It isn't known what happens to the file's contents."
        val cases = listOf<Pair<Drive.() -> Unit, String>>(
            { d: Drive -> d.effect = WithdrawEffect("words_removed_except_signer", "bytes_removed_except_signer") } to removed,
            { d: Drive -> d.effect = WithdrawEffect("body_kept", "bytes_cut_at_author") } to here,
            { d: Drive -> d.effect = null } to here,
            { d: Drive -> d.effect = WithdrawEffect(null, "something_new") } to unknown,
            { d: Drive -> d.effectError = NodeRefusal("community.seating", "wait", 409) } to unknown,
            { d: Drive -> d.effectError = java.net.ConnectException("Connection refused") } to unknown,
        )
        // In a group, where others have it.
        for ((given, says) in cases) {
            val drive = Drive().apply(given)
            page(drive, FilesViewModel(drive, FilesCohort.COMMUNITY, room = "room-me")) { _, press, _ ->
                assertTrue(press("btn_receipt_f1") && press("btn_file_act_withdraw_f1"), "${drawn.keys}")
                assertEquals(says, drawn[FilesTags.WITHDRAW_CONTENTS])
                assertEquals("A copy of the file outside this app stays where it is.", drawn[FilesTags.WITHDRAW_OWN_COPY])
                assertEquals(listOf("room-me"), drive.effectAsks, "asked in the file's own room")
                assertTrue(drive.withdrawn.isEmpty(), "nothing goes before the press")
                assertTrue(press(FilesTags.WITHDRAW_CONFIRM))
                assertEquals(listOf("f1"), drive.withdrawn, "one press, one withdraw")
                assertTrue("dialog_file_act_result" in drawn, "${drawn.keys}")
            }
        }
    }

    /** Nobody else has it, so it isn't withdrawn from anybody; and the devices keep its contents, so it isn't deleted. */
    @Test
    fun aFileOfOnesOwnIsRemovedAndTheSheetSaysThatItsContentsStay() {
        for ((given, says, after) in listOf<Triple<WithdrawEffect?, String, String>>(
            Triple(WithdrawEffect(null, "bytes_removed_except_signer"), "Your devices keep its contents, but the app shows them to no one, not to you either.",
                "Removed from your files. Your devices keep its contents, but the app shows them to no one, not to you either."),
            Triple(WithdrawEffect(null, "bytes_cut_at_author"), "This device deletes its own copy of the contents, unless another file here has the same contents.", "Removed from your files."),
            Triple(WithdrawEffect(null, "something_new"), "It isn't known what happens to the file's contents.", "Removed from your files. It isn't known what happens to the file's contents."),
        )) {
            val drive = Drive().apply { effect = given }
            page(drive) { _, press, _ ->
                press("btn_receipt_f1")
                assertEquals("Only on your devices", drawn[FilesTags.DETAILS_STATUS])
                assertEquals("plan.txt", drawn[ReceiptTags.TITLE])
                assertFalse("receipt_scope" in drawn, "the status says it")
                assertTrue("cohort_scope: self" in drawn[ReceiptTags.SUPPORT].orEmpty(), "$drawn")
                assertEquals("You", drawn["receipt_attester"])
                assertTrue("sha256: 2cf2" in drawn[ReceiptTags.SUPPORT].orEmpty(), "$drawn")
                press("btn_file_act_withdraw_f1")
                assertEquals(says, drawn[FilesTags.WITHDRAW_CONTENTS])
                assertTrue(press(FilesTags.WITHDRAW_CONFIRM))
                assertEquals(after, drawn["dialog_file_act_result"])
                assertTrue(drawn.values.none { "others here" in it.orEmpty() || "ithdraw" in it.orEmpty() || "elete it" in it.orEmpty() }, "$drawn")
            }
        }
        page(Drive().apply { withdrawError = java.net.ConnectException("x") }) { _, press, _ ->
            press("btn_receipt_f1"); press("btn_file_act_withdraw_f1"); press(FilesTags.WITHDRAW_CONFIRM)
            assertEquals("No answer came back, so it isn't known whether plan.txt was removed. The list is read again.", drawn["dialog_file_act_result"])
        }
    }

    // ── Whose files these are ─────────────────────────────────────────────────

    private fun group(id: String, name: String, people: Int, founded: String? = null) = CommunityRoom(
        communityId = id, name = name, memberCount = people, foundedAt = founded, isNotesRoom = false, myKeyId = "me-$id",
        members = listOf(CommunityRoomMember("me-$id", isMe = true), CommunityRoomMember("k-ann", servedName = "Ann"), CommunityRoomMember("k-who")),
    )
    private fun file(id: String, room: String, author: String) =
        DriveEntry("community", room, id, author, "2026-12-21T10:00:00Z", "$id.pdf", "application/pdf", "here", "")
    private val three = listOf(
        group("room-aaaaaaaa-1111", "Hill walkers", 5, "2026-11-02T10:00:00Z"), group("room-bbbbbbbb-2222", "Hill walkers", 3, "2026-12-01T10:00:00Z"),
        group("room-cccccccc-3333", "", 2),
    )

    @Test
    fun aGroupIsCalledByItsNameAndARowSaysWho() {
        val (a, b, c) = three.map { it.communityId }
        val drive = Drive().apply { rooms = mapOf(a to listOf(file("map", a, "k-ann"), file("list", a, "me-$a"), file("old", a, "k-who")), c to listOf(file("x", c, "k-ann"))) }
        page(drive, FilesViewModel(drive, FilesCohort.COMMUNITY) { three }) { _, press, _ ->
            assertEquals("Hill walkers · founded 2026-11-02", drawn[FilesTags.room(a)], "two have the name")
            assertEquals("A group whose name isn't known here · room-ccc…3333", drawn[FilesTags.room(c)])
            assertEquals("The files of these groups couldn't be read: Hill walkers · founded 2026-12-01", drawn[FilesTags.GROUPS_UNREAD])
            val en = FirstRunKit.english
            assertEquals("Ann", said(drive.rooms!![a]!![0], three[0])); assertEquals("You", said(drive.rooms!![a]!![1], three[0]))
            assertEquals(en.getString("mobile.person_unnamed_title"), said(drive.rooms!![a]!![2], three[0]), "never a piece of a key")
            press("btn_receipt_map")
            assertEquals("Shared with Hill walkers", drawn[FilesTags.DETAILS_STATUS])
            assertFalse("btn_file_act_withdraw_map" in drawn, "only whoever added a file can withdraw it")
            press("btn_receipt_list"); assertTrue("btn_file_act_withdraw_list" in drawn)
            assertFalse("receipt_scope" in drawn)
            press("btn_receipt_x"); assertEquals("Shared", drawn[FilesTags.DETAILS_STATUS], "with whom isn't known by name")
            assertEquals("Communities", drawn["receipt_scope"], "then the circle is what can be said")
        }
    }
    private fun said(e: DriveEntry, g: CommunityRoom): String {
        var out = ""
        ImageComposeScene(100, 100, Density(1f)) { FirstRunKit.Themed { out = fileAuthor(e, g, null) } }.use { it.render(0).close() }
        return out
    }

    /** What is added to a group reaches the people in it at once: its name is read before, for one group too. */
    @Test
    fun whichGroupIsAlwaysAskedWithItsPeopleAndWhatTellsTwoApart() {
        val (a, b, c) = three.map { it.communityId }
        for (groups in listOf(three, three.take(1))) {
            val drive = Drive().apply { rooms = groups.associate { it.communityId to emptyList() } }
            page(drive, FilesViewModel(drive, FilesCohort.COMMUNITY) { groups }) { _, press, _ ->
                TestAutomationState.armDriveFile(stream("route.gpx"))
                assertTrue(press(FilesTags.ADD), "a group without a file takes one too: ${drawn.keys}")
                assertTrue(drive.wrote.isEmpty(), "nothing goes before the group is chosen")
                assertEquals("Hill walkers", drawn[FilesTags.pickRoom(a)])
                if (groups.size > 1) assertEquals("A group whose name isn't known here", drawn[FilesTags.pickRoom(c)])
                assertTrue(press(FilesTags.pickRoom(if (groups.size > 1) b else a)))
                assertEquals(listOf<Pair<String?, String>>((if (groups.size > 1) b else a) to "route.gpx"), drive.wrote)
            }
        }
        var tells = emptyList<String?>()
        ImageComposeScene(100, 100, Density(1f)) { FirstRunKit.Themed { tells = three.map { groupLabel(it, three).tells } + groupLabel(three[0], three.take(1)).tells } }.use { it.render(0).close() }
        assertEquals(listOf("founded 2026-11-02", "founded 2026-12-01", "room-ccc…3333", null), tells)
        val same = listOf(three[0], three[1].copy(foundedAt = three[0].foundedAt))
        ImageComposeScene(100, 100, Density(1f)) { FirstRunKit.Themed { tells = same.map { groupLabel(it, same).tells } } }.use { it.render(0).close() }
        assertEquals(2, tells.toSet().size, "founded on one day: $tells")
    }

    /** The shell's bar says "Files"; the page doesn't say it a second time. */
    @Test
    fun thePageHasNoTitleOfItsOwnUnderTheShells() {
        val title = androidx.compose.runtime.mutableStateOf<(@androidx.compose.runtime.Composable () -> Unit)?>(null)
        fun under(vm: FilesViewModel) {
            made += vm
            ImageComposeScene(1080, 2400, Density(2f)) {
                FirstRunKit.Themed {
                    androidx.compose.runtime.CompositionLocalProvider(
                        ai.ciris.mobile.shared.ui.nav.LocalInsideShell provides true, ai.ciris.mobile.shared.ui.shell.LocalShellCardTitle provides title,
                    ) { FilesScreen(vm) }
                }
            }.use { s -> repeat(5) { s.render(it * 100_000_000L).close() }; assertEquals(vm.room != null, title.value != null) }
        }
        under(FilesViewModel(Drive(), FilesCohort.SELF)); under(FilesViewModel(Drive(), FilesCohort.COMMUNITY, room = "r"))
    }

    @Test
    fun nothingIsWithdrawnWhileTheSheetCannotSayYetWhatItDoes() {
        val drive = Drive().apply { effect = WithdrawEffect(null, "bytes_removed_except_signer"); effectGate = CompletableDeferred() }
        page(drive) { _, press, look ->
            press("btn_receipt_f1"); press("btn_file_act_withdraw_f1")
            assertFalse(press(FilesTags.WITHDRAW_CONFIRM), "off while the sheet doesn't say what happens to the contents")
            // It says so after a moment of the clock on the wall, which a fast machine's ten frames don't last.
            val end = System.nanoTime() + 10_000_000_000L
            while ("${FilesTags.WITHDRAW_CONFIRM}__reason" !in drawn && System.nanoTime() < end) { Thread.sleep(20); look() }
            assertEquals("Loading", drawn["${FilesTags.WITHDRAW_CONFIRM}__reason"], "and it says why: ${drawn.keys}")
            assertTrue(drive.withdrawn.isEmpty())
            drive.effectGate!!.complete(Unit); look()
            assertTrue(FilesTags.WITHDRAW_CONTENTS in drawn && "${FilesTags.WITHDRAW_CONFIRM}__reason" !in drawn, "${drawn.keys}")
            assertTrue(press(FilesTags.WITHDRAW_CONFIRM))
            assertEquals(listOf("f1"), drive.withdrawn)
        }
    }

    @Test
    fun notNowSendsNothing() {
        val drive = Drive()
        page(drive) { _, press, _ ->
            press("btn_receipt_f1"); press("btn_file_act_withdraw_f1")
            assertTrue(press("btn_file_withdraw_cancel"))
            assertFalse("dialog_file_withdraw" in drawn)
        }
        assertTrue(drive.withdrawn.isEmpty())
    }

    // ── A refusal and a read that failed (CIRISClient#699) ───────────────────

    // csd-case: CSD-007 file.outcome=refused
    @Test
    fun aRefusedFileIsDrawnAsRefusedInItsOwnSentence() {
        for ((id, says) in listOf(
            "files.withdrawn" to "That file was withdrawn.",
            "files.bytes_not_held" to "This file's contents didn't come with it, so it can't be opened on this device.",
            "files.not_found" to "That file isn't in any of your rooms.",
            "files.digest_mismatch" to "This device's copy of the file doesn't match its fingerprint, so it was not opened.",
        )) page(Drive().apply { openError = NodeRefusal(id, "the server's own English", 409) }) { _, press, _ ->
            press("files_row_f1")
            assertEquals("refused", drawn[FilesTags.FILE_STATE], id)
            assertEquals(says, drawn[FilesTags.FILE_REFUSED])
            assertFalse(FilesTags.NOT_OPENED in drawn, "$id is an answer, never a read that failed")
        }
    }

    // csd-case: CSD-007 file=failed
    @Test
    fun aFileNobodyAnsweredForIsAReadThatFailedAndNotTheExceptionsWords() {
        for (e in listOf(java.net.ConnectException("Connection refused"), NodeRefusal(null, "Bad Gateway", 502))) page(Drive().apply { openError = e }) { _, press, _ ->
            press("files_row_f1")
            assertEquals("error", drawn[FilesTags.FILE_STATE])
            assertTrue("No answer came back, so this file wasn't opened. Close this and try again." in drawn[FilesTags.NOT_OPENED].orEmpty(), "$drawn")
            assertFalse(FilesTags.FILE_REFUSED in drawn)
            assertTrue(drawn.values.none { "refused" in it.orEmpty() || "Gateway" in it.orEmpty() }, "$drawn")
        }
    }

    /** A "no" with nothing beside it stood on the page as "(404)", and one whose reason has no sentence yet as the reason's id. */
    @Test
    fun aRefusalWithNoWordsSaysThatItWasRefusedAndNoCode() {
        val said = mapOf(
            NodeRefusal("files.not_the_author", "the server's own English", 403) to "Only the person who shared a file can change or withdraw it.",
            NodeRefusal("files.a_new_reason", "It can't be done today.", 409) to "It can't be done today.",
            NodeRefusal("files.a_new_reason", null, 409) to "This was refused.",
            NodeRefusal(null, null, 404) to "This was refused.",
        )
        for ((refusal, words) in said) page(Drive().apply { withdrawError = refusal }) { _, press, _ ->
            press("btn_receipt_f1"); press("btn_file_act_withdraw_f1"); press(FilesTags.WITHDRAW_CONFIRM)
            assertEquals(words, drawn["dialog_file_act_result"], "${refusal.statusCode} ${refusal.reasonId}")
        }
    }

    // ── A visit of its own (CIRISClient#701) ─────────────────────────────────

    @Test
    fun theNextVisitOpensOnTheListWithNothingOfThisOneOverIt() {
        val drive = Drive().apply { openError = NodeRefusal("files.withdrawn", "x", 409) }
        val vm = FilesViewModel(drive, FilesCohort.SELF)
        val over = listOf(FilesTags.FILE_STATE, "dialog_file_withdraw", "dialog_file_act_result", FilesTags.ADD_STATUS)
        fun visit(steps: (press: (String) -> Boolean) -> Unit) = page(drive, vm) { _, press, _ ->
            assertTrue("files_row_f1" in drawn, "${drawn.keys}")
            for (tag in over) assertFalse(tag in drawn, "$tag is of the last visit")
            steps(press)
        }
        visit { press -> press("files_row_f1"); assertTrue(FilesTags.FILE_STATE in drawn) }
        visit { press -> press("btn_receipt_f1"); press("btn_file_act_withdraw_f1"); assertTrue("dialog_file_withdraw" in drawn) }
        visit { press ->
            press("btn_receipt_f1"); press("btn_file_act_withdraw_f1"); press(FilesTags.WITHDRAW_CONFIRM)
            assertTrue("dialog_file_act_result" in drawn)
            vm.refuseTooLarge("film.mov", 9, 8)
        }
        visit { }
        assertEquals(listOf("f1"), drive.withdrawn)
    }

    // ── Two files going up at once (CIRISClient#725) ─────────────────────────

    @Test
    fun aSecondAddHasItsOwnLineAndTheFirstKeepsItsStopAndItsOutcome() {
        val drive = Drive()
        page(drive) { vm, press, look ->
            vm.addStream(stream("one.txt")); look()
            vm.addStream(stream("two.txt")); look()
            val first = vm.adds.value.first().id
            assertTrue("two.txt" in drawn[FilesTags.UPLOADING].orEmpty(), "$drawn")
            assertTrue("one.txt" in drawn["${FilesTags.UPLOADING}.$first"].orEmpty(), "the first goes on saying where it is: $drawn")
            // Its Stop stops it and no other.
            assertTrue(press("${FilesTags.ADD_CANCEL}.$first"))
            assertFalse("${FilesTags.UPLOADING}.$first" in drawn)
            assertTrue(FilesTags.UPLOADING in drawn, "the second goes on: ${drawn.keys}")
            drive.uploads[1].complete(written); look()
            assertEquals("Added two.txt.", drawn[FilesTags.WRITTEN])
        }
    }

    @Test
    fun theFirstAddsOutcomeIsSaidWhileTheSecondStillGoesUp() {
        val drive = Drive()
        page(drive) { vm, press, look ->
            vm.addStream(stream("one.txt")); vm.addStream(stream("two.txt")); look()
            val first = vm.adds.value.first().id
            drive.uploads[0].complete(written); look()
            assertEquals("Added one.txt.", drawn["${FilesTags.WRITTEN}.$first"])
            assertTrue(FilesTags.UPLOADING in drawn)
            assertTrue(press("${FilesTags.ADD_CLOSE}.$first"))
            assertFalse("${FilesTags.WRITTEN}.$first" in drawn)
            assertTrue(FilesTags.UPLOADING in drawn, "closing one line leaves the other")
        }
    }

    // ── The receipt stands over the rows of a list (CIRISClient#725) ─────────

    @Test
    fun theReceiptClosesWhenTheListIsReadAgain() {
        page(Drive()) { vm, press, look ->
            press("btn_receipt_f1")
            assertTrue("sheet_receipt" in drawn && FilesTags.DETAILS_STATE in drawn, "${drawn.keys}")
            vm.refresh(); look()
            assertFalse("sheet_receipt" in drawn, "its answers went with the list: ${drawn.keys}")
            assertTrue(press("btn_receipt_f1"), "and it opens again on the new list")
            assertEquals("populated", drawn[FilesTags.DETAILS_STATE])
        }
    }
}
