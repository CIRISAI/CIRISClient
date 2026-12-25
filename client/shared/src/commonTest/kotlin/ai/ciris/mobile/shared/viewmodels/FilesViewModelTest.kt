package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.WithdrawEffect
import ai.ciris.mobile.shared.models.drive.ByteState
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.drive.FileDetails
import ai.ciris.mobile.shared.models.drive.FileWrite
import ai.ciris.mobile.shared.models.drive.DigestCheck
import ai.ciris.mobile.shared.models.drive.FileWritten
import ai.ciris.mobile.shared.models.drive.MediaPolicy
import ai.ciris.mobile.shared.models.drive.Note
import ai.ciris.mobile.shared.models.drive.NoteListing
import ai.ciris.mobile.shared.models.drive.OpenedFile
import ai.ciris.mobile.shared.models.drive.PolicySource
import ai.ciris.mobile.shared.platform.PickedFile
import androidx.lifecycle.ViewModel
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A drive that answers what it is told to, and records what it was asked. */
private class FakeDrive(
    var listing: DriveListing = DriveListing(),
    var listingError: Exception? = null,
    var openError: Exception? = null,
    var written: FileWritten = FileWritten("att-new", addressed = true, cohort = "self", room = "self", tier = "Self", crossed = true),
    var notes: MutableList<Note> = mutableListOf(),
    /** What `GET /v1/notes` and `POST /v1/notes` throw; null answers. A deferred holds the read until the test lets go. */
    var notesError: Exception? = null,
    var noteWriteError: Exception? = null,
    var notesGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null,
    /** The node's answer to `GET /v1/files/{id}`, as 0.5.217 sends it (with `content_digest`); null answers "hello" undigested. */
    var fileJson: String? = null,
    /** `GET /v1/media/policy`: the node's table, or the refusal an older node gives (404, no id). */
    var policy: MediaPolicy? = null,
    var policyError: Exception? = NodeRefusal(null, null, 404),
) : DriveApi {
    /** Each group's files; a group that isn't in it doesn't answer. Null: every read gets [listing]. */
    var rooms: Map<String, List<DriveEntry>>? = null
    /** Holds a group's answer back until it is let go. */
    val roomGates = mutableMapOf<String?, kotlinx.coroutines.CompletableDeferred<Unit>>()
    val writes = mutableListOf<FileWrite>()
    /** What withdraw answers: null is success. */
    var actError: Exception? = null
    val withdrawn = mutableListOf<String>()
    /** Holds a withdraw open until completed; the one a press finds here is its own. */
    var actGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun withdrawFile(attestationId: String, cohort: String, roomId: String?) {
        withdrawn += attestationId
        actGate?.await()
        actError?.let { throw it }
    }

    /** What the file's room says a withdraw does: the answer, what it throws, and a gate that holds the read open. */
    var effect: WithdrawEffect? = null
    var effectError: Exception? = null
    var effectGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    val effectAsks = mutableListOf<String>()
    override suspend fun readWithdrawEffect(roomId: String): WithdrawEffect? {
        effectAsks += roomId
        val answer = effect
        val error = effectError
        effectGate?.await()
        error?.let { throw it }
        return answer
    }

    /** `GET /v1/files/{id}/meta`: what it throws (null answers), every id asked, and a gate that holds the read open. */
    var metaError: Exception? = null
    val metaAsks = mutableListOf<String>()
    var metaGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun readFileMeta(attestationId: String): FileDetails {
        metaAsks += attestationId
        // What this ask will be answered with is fixed when it is made, so two asks in flight can differ.
        val error = metaError
        metaGate?.await()
        error?.let { throw it }
        return FileDetails(attestationId, size = 5, format = "text/plain", sha256 = "2cf2", status = "live", assertedAt = "2026-12-05T10:00:00Z", unopenedReason = null)
    }

    /** `PUT` and `DELETE /v1/notes/{id}`: what each throws (null answers), and what was sent. */
    var noteEditError: Exception? = null
    var noteDeleteError: Exception? = null
    val noteEdits = mutableListOf<Pair<String, String>>()
    val noteDeletes = mutableListOf<String>()
    override suspend fun editNote(attestationId: String, body: String) {
        noteEdits += attestationId to body
        noteEditError?.let { throw it }
        val i = notes.indexOfFirst { it.attestationId == attestationId }
        if (i >= 0) notes[i] = notes[i].copy(body = body)
    }
    override suspend fun deleteNote(attestationId: String) {
        noteDeletes += attestationId
        noteDeleteError?.let { throw it }
        notes.removeAll { it.attestationId == attestationId }
    }
    val noteWrites = mutableListOf<String>()
    var driveReads = 0
    val driveAsks = mutableListOf<Pair<String?, String?>>()
    /** Every `after` the drive was asked with, in order (null = the first page). */
    val driveAfters = mutableListOf<String?>()
    /** Pages to answer in turn for an unfiltered drive; [listing] when empty. */
    var pages: MutableList<DriveListing> = mutableListOf()
    /** Every per-file open, as (id, cohort, room) — the query `GET /v1/files/{id}` is sent with. */
    val fileAsks = mutableListOf<Triple<String, String, String?>>()
    var policyReads = 0
    /** Holds the listing open until completed. */
    var listGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    /** Holds one file's read open until completed. */
    var openGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    override suspend fun readDrive(cohort: String?, roomId: String?, limit: Int, after: String?): DriveListing {
        driveReads++
        driveAsks += cohort to roomId
        driveAfters += after
        roomGates[roomId]?.await()
        rooms?.let { r -> return DriveListing(entries = r[roomId] ?: throw NodeRefusal(null, null, 502)) }
        // What this ask will be answered with is fixed when it is made, so two asks in flight can differ.
        val answer = listing
        listGate?.await()
        listingError?.let { throw it }
        return if (pages.isNotEmpty()) pages.removeAt(0) else answer
    }
    override suspend fun readMediaPolicy(): MediaPolicy {
        policyReads++
        policy?.let { return it }
        throw policyError ?: IllegalStateException("no policy")
    }
    override suspend fun readFile(attestationId: String, cohort: String, roomId: String?): OpenedFile {
        fileAsks += Triple(attestationId, cohort, roomId)
        openGate?.await()
        openError?.let { throw it }
        fileJson?.let { return json.decodeFromString(OpenedFile.serializer(), it) }
        return OpenedFile(attestationId, "text/plain", "a.txt", bytesBase64 = "aGVsbG8=") // "hello"
    }
    override suspend fun writeFile(write: FileWrite): FileWritten { writes += write; return written }
    /** Sizes and declared types of every streamed upload, in order. */
    val streamed = mutableListOf<Pair<Long, String>>()
    var streamError: Exception? = null
    /** Report the whole body as sent (the 0.6 one-request case). */
    var reportAll = false
    /** Holds a streamed upload open until completed, so a test can stop it mid-way. */
    var hold: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun writeFileStreamed(
        cohort: String,
        roomId: String?,
        mediaType: String,
        file: ai.ciris.mobile.shared.platform.PickedFileStream,
        onProgress: (Long, Long) -> Unit,
    ): FileWritten {
        streamed += file.sizeBytes to mediaType
        onProgress(if (reportAll) file.sizeBytes else file.sizeBytes / 2, file.sizeBytes)
        hold?.await()
        streamError?.let { throw it }
        return written
    }
    var noteReads = 0
    override suspend fun readNotes(): NoteListing {
        noteReads++
        notesGate?.await()
        notesError?.let { throw it }
        return NoteListing("self", notes.toList())
    }
    /** `GET /v1/files/{id}/custody`: every ask as (id, cohort, room), the answer, what it throws, and a gate that holds the read open. */
    val custodyAsks = mutableListOf<Triple<String, String, String?>>()
    var custodyAnswer: ai.ciris.mobile.shared.models.drive.CustodyAnswer? = null
    var custodyError: Exception? = NodeRefusal(null, null, 404) // a released 0.5 node: the route is not mounted
    var custodyGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun readCustody(attestationId: String, cohort: String, roomId: String?): ai.ciris.mobile.shared.models.drive.CustodyAnswer {
        custodyAsks += Triple(attestationId, cohort, roomId)
        // What this ask will be answered with is fixed when it is made, so two asks in flight can differ.
        val answer = custodyAnswer
        val error = custodyError
        custodyGate?.await()
        answer?.let { return it }
        throw error ?: IllegalStateException("no custody answer")
    }
    override suspend fun writeNote(body: String) {
        noteWrites += body
        noteWriteError?.let { throw it }
        notes += Note("n${notes.size}", "2026-09-24T00:00:00Z", "me", body, "open") // the notes wire says open, not here
    }
}

private val json = Json { ignoreUnknownKeys = true }

/** "hello", as `GET /v1/files/{id}` answers on 0.5.217 (`src/drive.rs:2084-2090`), with [digest] where the node states the plaintext SHA-256. */
private fun helloJson(digest: String?) = buildString {
    append("""{"attestation_id":"x","media_type":"text/plain","filename":"a.txt","size":5,""")
    if (digest != null) append(""""content_digest":"$digest","content_digest_alg":"sha-256",""")
    append(""""bytes_base64":"aGVsbG8="}""")
}
private const val HELLO_SHA256 = "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"

private fun entry(id: String, room: String, cohort: String = "community", bytes: String = "here", at: String = "2026-09-24T10:00:00Z") =
    DriveEntry(cohort, room, id, "author", at, "$id.txt", "text/plain", bytes, "")

@OptIn(ExperimentalEncodingApi::class)
class FilesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    @Test
    fun anUnknownByteTokenIsNeverHere() {
        // The one guess that must not be made is "the bytes are here".
        assertEquals(ByteState.HERE, ByteState.of("here"))
        assertEquals(ByteState.NOT_FETCHED, ByteState.of("not_fetched"))
        assertEquals(ByteState.NOT_GRANTED, ByteState.of("not_granted"))
        assertEquals(ByteState.UNOPENED, ByteState.of("something_new"))
    }

    @Test
    fun aNoteIsNotAFileButANamedTextFileIs() {
        // The node lists notes in the self drive; Files must not show them as "Untitled".
        val note = DriveEntry("self", "me", "n", "author", "2026-09-24T10:00:00Z", null, "text/plain; charset=utf-8", "here", "")
        val txt = entry("named", "me", cohort = "self")
        val vm = FilesViewModel(FakeDrive(listing = DriveListing(entries = listOf(note, txt))), FilesCohort.SELF).also { made += it }.also { it.refresh() }
        assertEquals(listOf("named"), assertIs<FilesState.Listed>(vm.state.value).groups.flatMap { g -> g.entries.map { it.attestationId } })

        val onlyNotes = FilesViewModel(FakeDrive(listing = DriveListing(entries = listOf(note))), FilesCohort.SELF).also { made += it }.also { it.refresh() }
        assertEquals(FilesState.Empty, onlyNotes.state.value)
    }

    private fun stream(size: Long, head: ByteArray = ByteArray(0), name: String = "big.bin") =
        ai.ciris.mobile.shared.platform.PickedFileStream(name, "application/octet-stream", size, head) {
            io.ktor.utils.io.ByteReadChannel(ByteArray(0))
        }

    /** The node takes up to 2.5 GiB and refuses above that itself: the client never pre-refuses. */
    @Test
    fun aHugeFileGoesToTheNodeWithNoClientLimit() {
        val drive = FakeDrive(policy = MediaPolicy(tierA = emptyMap(), wholeReadMaxBytes = 64L * 1024 * 1024))
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val threeGib = 3L * 1024 * 1024 * 1024
        vm.addStream(stream(threeGib))
        assertEquals(listOf(threeGib), drive.streamed.map { it.first })
        assertIs<AddState.Written>(vm.add.value)
    }

    // csd-case: CSD-007 add=refused
    // csd-case: CSD-007 add_result=refused
    @Test
    fun theNodesRefusalIsWhatTheScreenSays() {
        val drive = FakeDrive().apply { streamError = NodeRefusal("drive.too_large", "over the ceiling", 413) }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.addStream(stream(4L * 1024 * 1024 * 1024))
        assertEquals("drive.too_large", assertIs<AddState.Refused>(vm.add.value).refusal.reasonId)
    }

    @Test
    fun aWithdrawWithNoAnswerOrA5xxIsNotKnownAndTheListIsReadAgain() {
        for (err in listOf<Exception>(RuntimeException("connection reset"), NodeRefusal("chat.write_failed", "x", 502), NodeRefusal(null, null, 503))) {
            val drive = FakeDrive().apply { actError = err }
            val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
            val e = entry("a", "me", cohort = "self")
            vm.withdrawFile(e)
            assertIs<FileActState.Unknown>(vm.act.value, "withdraw: $err")
            assertEquals(1, drive.driveReads, "the list is read again")
        }
    }

    /** "Working…" has a Close. Pressed, it used to let the same withdraw go out a second time while the first was out. */
    @Test
    fun anActWhoseLineWasClosedIsStillOutAndTheSamePressSendsNothingMore() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val drive = FakeDrive().apply { actGate = gate }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val a = entry("a", "me", cohort = "self")
        vm.withdrawFile(a)
        vm.dismissAct()
        vm.withdrawFile(a)
        assertIs<FileActState.Working>(vm.act.value, "it says that it is out")
        assertEquals(listOf("a"), drive.withdrawn, "and it was sent once")
        gate.complete(Unit)
        assertIs<FileActState.Done>(vm.act.value)
        vm.dismissAct()
        vm.withdrawFile(a)
        assertEquals(2, drive.withdrawn.size, "answered: a new press is a new act")
    }

    @Test
    fun aFlagOfAnotherKindOnTheSameFileIsAnActOfItsOwn() {
        val answers = List(2) { kotlinx.coroutines.CompletableDeferred<Unit>() }
        val sent = mutableListOf<String?>()
        val drive = object : DriveApi by FakeDrive() {
            override suspend fun moderateItem(roomId: String, itemId: String, contentClass: String?) { sent += contentClass; answers[sent.size - 1].await() }
        }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val a = entry("a", "me", cohort = "self")
        for (kind in listOf("reported", "reported", "infohazard")) { vm.flagFile(a, kind); vm.dismissAct() }
        assertEquals(listOf<String?>("reported", "infohazard"), sent, "each once")
        vm.flagFile(a, "infohazard")
        answers[0].complete(Unit)
        assertIs<FileActState.Working>(vm.act.value, "the first is answered, and it is the second that is asked about")
        answers[1].complete(Unit)
        assertIs<FileActState.Done>(vm.act.value)
    }

    /** The line says "Withdrawn." and names no file. */
    @Test
    fun whatCameOfOneFileIsNeverSaidWhileAnothersActIsOut() {
        val first = kotlinx.coroutines.CompletableDeferred<Unit>()
        val second = kotlinx.coroutines.CompletableDeferred<Unit>()
        val drive = FakeDrive().apply { actGate = first }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.withdrawFile(entry("a", "me", cohort = "self"))
        vm.dismissAct()
        drive.actGate = second
        vm.withdrawFile(entry("b", "me", cohort = "self"))
        first.complete(Unit)
        assertEquals("b", assertIs<FileActState.Working>(vm.act.value).entry.attestationId, "b is still out")
        second.complete(Unit)
        assertEquals("b", assertIs<FileActState.Done>(vm.act.value).entry.attestationId)
    }

    /** CIRISClient#701. An upload is on its way for minutes: what became of it waits for the person who left the page. */
    @Test
    fun aVisitLeavesNothingForTheNextOneButAnUploadThatIsStillGoing() {
        val drive = FakeDrive(listing = DriveListing(entries = listOf(entry("a", "me", cohort = "self"))), openError = NodeRefusal("files.withdrawn", "x", 409))
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val a = entry("a", "me", cohort = "self")
        vm.refresh()
        vm.addStream(stream(10, name = "done"))
        val going = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.hold = going
        vm.addStream(stream(10, name = "going"))
        vm.openFile(a)
        vm.openDetails("a")
        vm.askWithdraw(a)
        vm.withdrawFile(a)
        assertIs<FileActState.Done>(vm.act.value)
        vm.leave()
        assertEquals(FilesState.Loading, vm.state.value, "nothing is read yet")
        assertEquals(OpenState.Closed, vm.open.value)
        assertEquals(FileDetailsState.Closed, vm.details.value)
        assertNull(vm.withdrawAsk.value)
        assertEquals(FileActState.Idle, vm.act.value)
        assertEquals(listOf("going"), vm.adds.value.map { assertIs<AddState.Uploading>(it.state).name })

        drive.streamError = NodeRefusal("files.too_large", "no", 413)
        going.complete(Unit)
        vm.refresh()
        assertEquals("going", assertIs<AddState.Refused>(vm.add.value).name, "nobody has read this yet")
        vm.leave()
        assertTrue(vm.adds.value.isEmpty(), "now they have")
    }

    @Test
    fun whatAnActOfTheLastVisitDidIsInTheListAndIsNotSaid() {
        for (err in listOf<Exception?>(null, NodeRefusal("files.not_author", "x", 403), RuntimeException("connection reset"))) {
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            val drive = FakeDrive().apply { actGate = gate; actError = err }
            val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
            val a = entry("a", "me", cohort = "self")
            vm.withdrawFile(a)
            vm.leave()
            vm.refresh()
            gate.complete(Unit)
            assertEquals(FileActState.Idle, vm.act.value, "$err: nobody pressed anything on this visit")
            assertEquals(FilesState.Empty, vm.state.value, "$err")
        }
    }

    // csd-case: CSD-007 meta=ok
    @Test
    fun openingAReceiptReadsThatFilesDetailsAndClosingLetsThemGo() {
        val drive = FakeDrive()
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        assertEquals(FileDetailsState.Closed, vm.details.value, "nothing is asked until a receipt opens")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.metaGate = gate
        vm.openDetails("att-1")
        assertEquals(FileDetailsState.Loading("att-1"), vm.details.value, "a read in flight is loading")
        gate.complete(Unit)
        val shown = assertIs<FileDetailsState.Shown>(vm.details.value).details
        assertEquals("att-1", shown.attestationId)
        assertEquals(5L, shown.size)
        assertTrue(shown.live)
        assertEquals(listOf("att-1"), drive.metaAsks)
        vm.closeDetails()
        assertEquals(FileDetailsState.Closed, vm.details.value)
    }

    /** The receipt's "Where the bytes are" used to say "This was not provided." for an answer nobody had asked for. */
    @Test
    fun openingAReceiptAsksWhoHoldsTheFileWithTheRowsOwnCohortAndRoom() {
        val drive = FakeDrive(listing = DriveListing(entries = listOf(entry("att-1", "room-9"))))
        val vm = FilesViewModel(drive, FilesCohort.COMMUNITY, room = "room-9").also { made += it }
        vm.refresh()
        vm.openDetails("att-1")
        assertEquals(listOf<Triple<String, String, String?>>(Triple("att-1", "community", "room-9")), drive.custodyAsks)
        // A self file names no room: the room IS the owner.
        val self = FakeDrive(listing = DriveListing(entries = listOf(entry("att-2", "me", cohort = "self"))))
        val mine = FilesViewModel(self, FilesCohort.SELF).also { made += it }
        mine.refresh()
        mine.openDetails("att-2")
        assertEquals(listOf<Triple<String, String, String?>>(Triple("att-2", "self", null)), self.custodyAsks)
    }

    // csd-case: CSD-007 holders=ok
    @Test
    fun theReceiptSaysWhatTheNodeAnsweredAboutWhoHoldsTheFile() {
        // 0.7.1, `file_custody_by_row`: nothing files a report on a file write yet (CIRISPersist#1286), so
        // every file answers an empty list. That is "no device has said so", never "no copies".
        val none = ai.ciris.mobile.shared.models.drive.FileCustodyV62(attestationId = "att-1", copiesHere = 0, devicesSent = true)
        val drive = FakeDrive().apply { custodyAnswer = ai.ciris.mobile.shared.models.drive.CustodyAnswer.V62(none) }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        assertEquals(FileHoldersState.Closed, vm.holders.value, "nothing is asked until a receipt opens")
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.custodyGate = gate
        vm.openDetails("att-1")
        assertEquals(FileHoldersState.Loading("att-1"), vm.holders.value, "a read in flight is loading")
        gate.complete(Unit)
        val shown = assertIs<FileHoldersState.Shown>(vm.holders.value)
        assertEquals(ai.ciris.mobile.shared.models.drive.HoldersLine.NoneReported, ai.ciris.mobile.shared.models.drive.holdersLine(shown.custody))
        vm.closeDetails()
        assertEquals(FileHoldersState.Closed, vm.holders.value, "the receipt closed: its holders are let go")
    }

    // csd-case: CSD-007 holders=ok
    @Test
    fun aRefusedHoldersReadIsARefusalByItsIdAndTheDetailsStillShow() {
        val drive = FakeDrive().apply { custodyError = NodeRefusal("files.custody_awaits_persist", "This node can't show who keeps copies of a file yet.", 501) }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.openDetails("att-1")
        assertEquals("files.custody_awaits_persist", assertIs<FileHoldersState.Refused>(vm.holders.value).refusal.reasonId)
        assertIs<FileDetailsState.Shown>(vm.details.value, "one read refused does not blank the other")
        vm.retryHolders()
        assertEquals(1, drive.custodyAsks.size, "the retry belongs to a read that failed, not to a refusal")
    }

    // csd-case: CSD-007 holders=failed
    @Test
    fun aHoldersReadWithNoAnswerOrNoReasonIdFailedAndItsRetryAsksAgain() {
        for (err in listOf<Exception>(RuntimeException("connection reset"), NodeRefusal(null, null, 404), NodeRefusal(null, null, 503))) {
            val drive = FakeDrive().apply { custodyError = err }
            val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
            vm.openDetails("att-1")
            assertEquals(FileHoldersState.Failed("att-1"), vm.holders.value, "$err: never a refusal, never 'nobody holds it'")
            drive.custodyAnswer = ai.ciris.mobile.shared.models.drive.CustodyAnswer.V62(ai.ciris.mobile.shared.models.drive.FileCustodyV62())
            vm.retryHolders()
            assertIs<FileHoldersState.Shown>(vm.holders.value, "$err: the retry asks again")
            assertEquals(2, drive.custodyAsks.size)
        }
    }

    @Test
    fun aHoldersAnswerForAReceiptThatHasClosedOrMovedOnIsNotDrawn() {
        val drive = FakeDrive().apply { custodyAnswer = ai.ciris.mobile.shared.models.drive.CustodyAnswer.V62(ai.ciris.mobile.shared.models.drive.FileCustodyV62()) }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.custodyGate = gate
        vm.openDetails("att-1")
        vm.closeDetails()
        gate.complete(Unit)
        assertEquals(FileHoldersState.Closed, vm.holders.value, "the receipt closed while the read was out")

        val second = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.custodyGate = second
        vm.openDetails("att-1")
        drive.custodyGate = null
        vm.openDetails("att-2")
        second.complete(Unit)
        assertEquals("att-2", assertIs<FileHoldersState.Shown>(vm.holders.value).attestationId, "one file's holders are never drawn under another's receipt")
    }

    /**
     * Close a receipt while its holders read is out, open the same file again, and the first read
     * comes back: it is the earlier opening's answer and is not drawn (review of #515). The id
     * alone cannot tell the two reads apart.
     */
    @Test
    fun aHoldersAnswerFromAnEarlierOpeningOfTheSameFileIsNotDrawn() {
        fun answer(copies: Int) = ai.ciris.mobile.shared.models.drive.CustodyAnswer.V62(
            ai.ciris.mobile.shared.models.drive.FileCustodyV62.fromWire(
                kotlinx.serialization.json.Json.parseToJsonElement(
                    """{"attestation_id":"att-1","copies_here":$copies,"devices":[{"device_key_id":"D1","state":"here","live":true}]}""",
                ) as kotlinx.serialization.json.JsonObject,
            ),
        )
        val drive = FakeDrive()
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val first = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.custodyGate = first
        drive.custodyAnswer = answer(1)
        vm.openDetails("att-1")
        vm.closeDetails()
        val second = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.custodyGate = second
        drive.custodyAnswer = answer(2)
        vm.openDetails("att-1")

        first.complete(Unit)
        assertEquals(FileHoldersState.Loading("att-1"), vm.holders.value, "the earlier opening's answer is not this receipt's")
        second.complete(Unit)
        assertEquals(answer(2), assertIs<FileHoldersState.Shown>(vm.holders.value).custody, "the reopened receipt draws its own read")

        // The same for an earlier opening that failed: its error is not drawn over the newer read.
        val third = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.custodyGate = third
        drive.custodyAnswer = null
        drive.custodyError = RuntimeException("connection reset")
        vm.closeDetails()
        vm.openDetails("att-1")
        vm.closeDetails()
        val fourth = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.custodyGate = fourth
        drive.custodyAnswer = answer(2)
        vm.openDetails("att-1")
        third.complete(Unit)
        assertEquals(FileHoldersState.Loading("att-1"), vm.holders.value, "an earlier opening's failure is not this receipt's")
        fourth.complete(Unit)
        assertIs<FileHoldersState.Shown>(vm.holders.value)
    }

    /** The same for the details read, which told its asks apart by the file's id alone. */
    @Test
    fun aDetailsAnswerFromAnEarlierOpeningOfTheSameFileIsNotDrawn() {
        val drive = FakeDrive()
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val first = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.metaGate = first
        drive.metaError = RuntimeException("connection reset")
        vm.openDetails("att-1")
        vm.closeDetails()
        val second = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.metaGate = second
        drive.metaError = null
        vm.openDetails("att-1")

        first.complete(Unit)
        assertEquals(FileDetailsState.Loading("att-1"), vm.details.value, "the earlier opening's failure is not this receipt's")
        second.complete(Unit)
        assertIs<FileDetailsState.Shown>(vm.details.value, "the reopened receipt draws its own read")
    }

    /** Each retry asks its own read again and leaves the other row as it is. */
    @Test
    fun retryingTheDetailsDoesNotAskWhoHoldsTheFileAgain() {
        val held = ai.ciris.mobile.shared.models.drive.CustodyAnswer.V62(
            ai.ciris.mobile.shared.models.drive.FileCustodyV62(copiesHere = 1, devices = listOf(ai.ciris.mobile.shared.models.drive.ReportingDevice(deviceKeyId = "D1", state = "here"))),
        )
        val drive = FakeDrive().apply { custodyAnswer = held; metaError = RuntimeException("connection reset") }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.openDetails("att-1")
        assertEquals(FileDetailsState.Failed("att-1"), vm.details.value)
        assertEquals(FileHoldersState.Shown("att-1", held), vm.holders.value)
        drive.metaError = null
        vm.retryDetails()
        assertIs<FileDetailsState.Shown>(vm.details.value)
        assertEquals(1, drive.custodyAsks.size, "the holders row had its answer: retrying the details asks the details only")
        assertEquals(FileHoldersState.Shown("att-1", held), vm.holders.value)
    }

    // csd-case: CSD-007 meta=ok
    @Test
    fun aRefusedDetailsReadIsARefusalByItsIdWithNoRetry() {
        val drive = FakeDrive().apply { metaError = NodeRefusal("files.not_found", "gone", 404) }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.openDetails("att-1")
        assertEquals("files.not_found", assertIs<FileDetailsState.Refused>(vm.details.value).refusal.reasonId)
        vm.retryDetails()
        assertEquals(listOf("att-1"), drive.metaAsks, "the retry belongs to a read that failed, not to a refusal")
    }

    // csd-case: CSD-007 meta=failed
    @Test
    fun aDetailsReadWithNoAnswerOrNoReasonIdFailedAndItsRetryAsksAgain() {
        for (err in listOf<Exception>(RuntimeException("connection reset"), NodeRefusal(null, null, 404), NodeRefusal(null, null, 503))) {
            val drive = FakeDrive().apply { metaError = err }
            val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
            vm.openDetails("att-1")
            assertEquals(FileDetailsState.Failed("att-1"), vm.details.value, "$err: never a refusal, never details")
            drive.metaError = null
            vm.retryDetails()
            assertIs<FileDetailsState.Shown>(vm.details.value, "$err: the retry asks again")
            assertEquals(listOf("att-1", "att-1"), drive.metaAsks)
        }
    }

    @Test
    fun anAnswerForAReceiptThatHasClosedOrMovedOnIsNotDrawn() {
        val drive = FakeDrive()
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.metaGate = gate
        vm.openDetails("att-1")
        vm.closeDetails()
        gate.complete(Unit)
        assertEquals(FileDetailsState.Closed, vm.details.value, "the receipt closed while the read was out")

        val second = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.metaGate = second
        vm.openDetails("att-1")
        drive.metaGate = null
        vm.openDetails("att-2")
        second.complete(Unit)
        assertEquals("att-2", assertIs<FileDetailsState.Shown>(vm.details.value).details.attestationId, "one file's details are never drawn under another's receipt")
    }

    @Test
    fun aWithdrawRefusedByNameStaysARefusalAndDoesNotReadTheList() {
        val drive = FakeDrive().apply { actError = NodeRefusal("files.not_yours", "no", 403) }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.withdrawFile(entry("a", "me", cohort = "self"))
        assertEquals("files.not_yours", assertIs<FileActState.Refused>(vm.act.value).refusal.reasonId)
        assertEquals(0, drive.driveReads)
    }

    // csd-case: CSD-007 add=failed
    // csd-case: CSD-007 add_result=failed
    @Test
    fun anAddWithNoAnswerOr5xxIsNotKnownAndTheListIsReadAgain() {
        for (err in listOf<Exception>(RuntimeException("reset"), NodeRefusal("x.y", "boom", 500))) {
            val drive = FakeDrive().apply { streamError = err }
            val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
            vm.addStream(stream(10))
            assertIs<AddState.Unknown>(vm.add.value, "$err")
            assertEquals(1, drive.driveReads)
        }
    }

    @Test
    fun anAddRefusedAfterItsRowWasAdmittedSaysRecordedWithoutBytes() {
        for ((id, status) in listOf("files.bytes_not_kept" to 500, "files.blob_plane_failed" to 503)) {
            val drive = FakeDrive().apply { streamError = NodeRefusal(id, "x", status) }
            val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
            vm.addStream(stream(10))
            assertEquals(id, assertIs<AddState.RecordedNoBytes>(vm.add.value).reasonId)
            assertEquals(1, drive.driveReads, "the list is read again: the row stands")
        }
    }

    @Test
    fun stopAfterTheLastByteSaysWhatRemainsAndReadsTheListAgain() {
        val drive = FakeDrive().apply { hold = kotlinx.coroutines.CompletableDeferred(); reportAll = true }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.addStream(stream(1000))
        vm.cancelAdd()
        drive.hold!!.complete(Unit)
        assertIs<AddState.StoppedRemains>(vm.add.value)
        assertEquals(1, drive.driveReads)
    }

    @Test
    fun theFileWithdrawSentenceFollowsTheEffectAndNeverSaysDestroyed() {
        fun after(f: String?) = ContentsAfterWithdraw.of(WithdrawEffect(file = f)).afterKey
        assertEquals("mobile.files_act_withdrawn", ContentsAfterWithdraw.of(null).afterKey)
        assertEquals("mobile.files_act_withdrawn", after("bytes_cut_at_author"))
        assertEquals("mobile.files_act_withdrawn_bytes_removed", after("bytes_removed_except_signer"))
        assertEquals("mobile.files_act_withdrawn_unknown", after("something_new"))
        assertEquals("mobile.files_act_withdrawn_unknown", after(null), "an effect that leaves the file out says nothing about it")
    }

    /** CIRISClient#692: the sheet says what the device does with the contents before the press, and the line after it says the same. */
    @Test
    fun aWithdrawSaysBeforeAndAfterWhatHappensToTheContents() {
        val cases = listOf<Pair<FakeDrive.() -> Unit, ContentsAfterWithdraw>>(
            { d: FakeDrive -> d.effect = WithdrawEffect("words_removed_except_signer", "bytes_removed_except_signer") } to ContentsAfterWithdraw.REMOVED_EXCEPT_SIGNER,
            { d: FakeDrive -> d.effect = WithdrawEffect("body_kept", "bytes_cut_at_author") } to ContentsAfterWithdraw.CUT_HERE,
            { d: FakeDrive -> d.effect = null } to ContentsAfterWithdraw.CUT_HERE,
            { d: FakeDrive -> d.effect = WithdrawEffect(file = "a_word_from_later") } to ContentsAfterWithdraw.NOT_KNOWN,
            { d: FakeDrive -> d.effectError = NodeRefusal("community.not_found", "no", 404) } to ContentsAfterWithdraw.NOT_KNOWN,
            { d: FakeDrive -> d.effectError = RuntimeException("reset") } to ContentsAfterWithdraw.NOT_KNOWN,
        )
        for ((given, says) in cases) {
            val drive = FakeDrive().apply(given)
            val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
            val file = entry("a", "room-me", cohort = "self")
            vm.askWithdraw(file)
            assertEquals(WithdrawAsk(file, says), vm.withdrawAsk.value)
            assertEquals(listOf("room-me"), drive.effectAsks, "the file's own room says it")
            assertTrue(drive.withdrawn.isEmpty())
            vm.confirmWithdraw()
            assertEquals(listOf("a"), drive.withdrawn)
            assertEquals(says, assertIs<FileActState.Done>(vm.act.value).contents)
            assertNull(vm.withdrawAsk.value)
            vm.confirmWithdraw()
            assertEquals(1, drive.withdrawn.size, "the sheet is closed: a second press has nothing to send")
        }
    }

    @Test
    fun nothingIsWithdrawnBeforeTheSheetHasSaidItAndTheWaitForThatHasAnEnd() {
        val drive = FakeDrive().apply { effect = WithdrawEffect(file = "bytes_removed_except_signer"); effectGate = kotlinx.coroutines.CompletableDeferred() }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val file = entry("a", "me", cohort = "self")
        vm.askWithdraw(file)
        assertNull(vm.withdrawAsk.value!!.contents)
        vm.confirmWithdraw()
        assertTrue(drive.withdrawn.isEmpty() && vm.withdrawAsk.value != null, "the press sends nothing and the sheet stays")
        dispatcher.scheduler.advanceTimeBy(10_001)
        dispatcher.scheduler.runCurrent()
        assertEquals(ContentsAfterWithdraw.NOT_KNOWN, vm.withdrawAsk.value!!.contents, "a device that says nothing doesn't keep the person from withdrawing")

        // Closed, and an answer that comes later opens nothing again.
        val late = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.effectGate = late
        vm.askWithdraw(file)
        vm.cancelWithdraw()
        late.complete(Unit)
        assertNull(vm.withdrawAsk.value)
        assertTrue(drive.withdrawn.isEmpty())
    }

    /** CIRISClient#699: an answer that is no, by its reason id, is refused; only a read nobody answered was not opened. */
    // csd-case: CSD-007 file.outcome=refused
    // csd-case: CSD-007 file=failed
    @Test
    fun everyReasonIdIsARefusalAndOnlyAReadWithoutOneFailed() {
        fun opened(e: Exception): OpenState {
            val vm = FilesViewModel(FakeDrive(openError = e), FilesCohort.SELF).also { made += it }
            vm.openFile(entry("x", "self", cohort = "self"))
            return vm.open.value
        }
        for ((id, status) in listOf(
            "drive.not_fetched" to 409, "drive.not_granted" to 403, "drive.not_in_room" to 404,
            "files.withdrawn" to 410, "files.bytes_not_held" to 409, "files.not_found" to 404, "files.digest_mismatch" to 500,
        )) assertEquals(id, assertIs<OpenState.Refused>(opened(NodeRefusal(id, "x", status)), id).refusal?.reasonId)
        for (e in listOf(NodeRefusal(null, null, 404), NodeRefusal(null, "boom", 502), RuntimeException("Connection refused"))) {
            assertIs<OpenState.NotOpened>(opened(e), "$e")
        }
    }

    @Test
    fun aFileThatWasClosedWhileItWasBeingReadStaysClosed() {
        val drive = FakeDrive().apply { openGate = kotlinx.coroutines.CompletableDeferred() }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.openFile(entry("x", "self", cohort = "self"))
        vm.closeFile()
        drive.openGate!!.complete(Unit)
        assertEquals(OpenState.Closed, vm.open.value)
    }

    @Test
    fun anOlderReadOfTheListNeverLandsOnANewerOne() {
        val drive = FakeDrive(listing = DriveListing(entries = listOf(entry("old", "me", cohort = "self"))))
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val slow = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.listGate = slow
        vm.refresh()
        drive.listGate = null
        drive.listing = DriveListing(entries = listOf(entry("new", "me", cohort = "self")))
        vm.refresh()
        slow.complete(Unit)
        assertEquals(listOf("new"), assertIs<FilesState.Listed>(vm.state.value).groups.single().entries.map { it.attestationId })
    }

    /** CIRISClient#725: the receipt's two answers are this list's; a list that is read again lets them go, and a late one is not drawn. */
    @Test
    fun readingTheListAgainLetsTheOpenReceiptGo() {
        val drive = FakeDrive().apply { custodyAnswer = ai.ciris.mobile.shared.models.drive.CustodyAnswer.V62(ai.ciris.mobile.shared.models.drive.FileCustodyV62()) }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.openDetails("att-1")
        assertIs<FileDetailsState.Shown>(vm.details.value)
        vm.refresh()
        assertEquals(FileDetailsState.Closed, vm.details.value)
        assertEquals(FileHoldersState.Closed, vm.holders.value)

        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.metaGate = gate
        vm.openDetails("att-1")
        vm.refresh()
        gate.complete(Unit)
        assertEquals(FileDetailsState.Closed, vm.details.value, "an answer for the receipt that went is not drawn")
    }

    /** CIRISClient#725: a second Add while one goes up is its own write, with its own progress, Stop and outcome. */
    @Test
    fun aSecondAddLeavesTheFirstItsProgressItsStopAndItsOutcome() {
        val drive = FakeDrive().apply { hold = kotlinx.coroutines.CompletableDeferred() }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val firstHold = drive.hold!!
        vm.addStream(stream(1000, name = "one"))
        val secondHold = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.hold = secondHold
        vm.addStream(stream(2000, name = "two"))
        assertEquals(listOf("one" to 500L, "two" to 1000L), vm.adds.value.map { a -> (a.state as AddState.Uploading).let { it.name to it.sent } })
        val (one, two) = vm.adds.value.map { it.id }

        firstHold.complete(Unit)
        assertEquals("one", assertIs<AddState.Written>(vm.adds.value.first { it.id == one }.state).name, "the first says what became of it")
        assertIs<AddState.Uploading>(vm.adds.value.first { it.id == two }.state)
        assertIs<AddState.Uploading>(vm.add.value, "the add pressed last is still going up")

        vm.cancelAdd(two)
        secondHold.complete(Unit)
        assertEquals(listOf(one), vm.adds.value.map { it.id }, "the Stop stopped its own add")
        vm.dismissAdd(one)
        assertTrue(vm.adds.value.isEmpty())
        assertEquals(AddState.Idle, vm.add.value)
    }

    @Test
    fun pressingAddClearsTheLinesThatHadEndedAndOneThatEndsBehindThePickerKeepsItsOwn() {
        val drive = FakeDrive()
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.addStream(stream(10, name = "done"))
        vm.clearEndedAdds()
        assertTrue(vm.adds.value.isEmpty(), "it was on the screen when Add was pressed")

        drive.hold = kotlinx.coroutines.CompletableDeferred()
        val first = drive.hold!!
        vm.addStream(stream(10, name = "going"))
        vm.dismissAdd()
        assertEquals(1, vm.adds.value.size, "Close belongs to a line that has ended; one going up is stopped, not closed")
        vm.clearEndedAdds()
        drive.streamError = NodeRefusal("files.too_large", "no", 413)
        first.complete(Unit)
        drive.streamError = null
        drive.hold = null
        vm.addStream(stream(10, name = "next"))
        assertEquals("going", assertIs<AddState.Refused>(vm.adds.value.first().state).name, "it ended while the next one was being picked: its no is still said")
        assertEquals("next", assertIs<AddState.Written>(vm.add.value).name)
    }

    @Test
    fun anUploadShowsProgressAndCanBeStopped() {
        val drive = FakeDrive().apply { hold = kotlinx.coroutines.CompletableDeferred() }
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.addStream(stream(1000))
        val uploading = assertIs<AddState.Uploading>(vm.add.value)
        assertEquals(500L, uploading.sent)
        assertEquals(1000L, uploading.total)
        vm.cancelAdd()
        drive.hold!!.complete(Unit)
        assertEquals(AddState.Idle, vm.add.value)
    }

    /** What the bytes are, not the picker's label: a PNG is declared a PNG. */
    @Test
    fun aStreamedFileDeclaresTheTypeItsBytesAre() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(32)
        val drive = FakeDrive()
        FilesViewModel(drive, FilesCohort.SELF).also { made += it }.addStream(stream(40, png, "x"))
        assertEquals("image/png", drive.streamed.single().second)
    }

    @Test
    fun noRowsIsEmptyNotAnError() {
        val vm = FilesViewModel(FakeDrive(), FilesCohort.SELF).also { made += it }.also { it.refresh() }
        assertEquals(FilesState.Empty, vm.state.value)
    }

    // csd-case: CSD-007 drive=failed
    // csd-case: CSD-007 drive=ok
    @Test
    fun aBare404IsAReadThatFailedAndARefusalIsARefusal() {
        // Every node serves the listing, so a 404 with no reason id is a read that failed: never a kind of node, never "no files".
        val bare = FilesViewModel(FakeDrive(listingError = NodeRefusal(null, null, 404)), FilesCohort.SELF).also { made += it }.also { it.refresh() }
        assertIs<FilesState.Failed>(bare.state.value)

        val refused = FilesViewModel(
            FakeDrive(listingError = NodeRefusal("drive.owner_session_required", "sign in", 403)),
            FilesCohort.SELF,
        ).also { made += it }.also { it.refresh() }
        assertEquals("drive.owner_session_required", assertIs<FilesState.Refused>(refused.state.value).refusal.reasonId)
    }

    @Test
    fun bytesOnAnotherDeviceAreAnAnswerNotAFailure() {
        val drive = FakeDrive(openError = NodeRefusal("drive.not_fetched", "on another device", 409))
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.openFile(entry("x", "self", cohort = "self", bytes = "not_fetched"))
        val refused = assertIs<OpenState.Refused>(vm.open.value)
        assertEquals("drive.not_fetched", refused.refusal?.reasonId)
    }

    @Test
    fun aFileAboveTheWholeReadCapIsNamedTooLargeNotAFailure() {
        // ciris-server 0.5.218: a whole read above 64 MiB is 413
        // `drive.too_large_for_whole_read`. The bytes are there; this client
        // has no streaming read, so it is a named state — not "could not open".
        val drive = FakeDrive(openError = NodeRefusal("drive.too_large_for_whole_read", "this file is 70000000 bytes", 413))
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.openFile(entry("big", "self", cohort = "self"))
        val tooLarge = assertIs<OpenState.TooLarge>(vm.open.value)
        assertEquals("big", tooLarge.entry.attestationId)
        assertEquals(413, tooLarge.refusal.statusCode)
    }

    /** 0.6: a key not held yet, and (server 0.6.4) a large file's parts still arriving, are the same named wait. */
    // csd-case: CSD-007 file.outcome=waiting
    @Test
    fun onEdition2TheKeyAndThePartsWaitsAreNamedWaitsAndCheckAgainOpens() {
        for ((id, arriving) in listOf("files.key_not_held" to false, "files.chunks_pending" to true, "blob_no_candidate_holder" to true)) {
            val drive = FakeDrive(openError = NodeRefusal(id, "wait", 409))
            val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
            val row = entry("k", "self", cohort = "self")
            vm.openFile(row)
            val waiting = assertIs<OpenState.AwaitingKey>(vm.open.value, "$id is a wait, never 'couldn't open'")
            assertEquals(arriving, waiting.arriving, id)
            drive.openError = null
            vm.openFile(waiting.entry)
            assertIs<OpenState.Opened>(vm.open.value, "$id: asked again, it opens")
        }
    }

    @Test
    fun aFileWhoseKeyHasNotArrivedIsAWaitingStateAndCheckAgainOpensIt() {
        // ciris-server 0.5.220 (persist v53 #969): the bytes are here, this
        // device's per-epoch key is not yet — byte state `awaiting_key`, and a
        // read is `409 drive.awaiting_key`. Named "Waiting for this file's
        // key", never NotOpened (the error-ish "couldn't open") and never HERE.
        assertEquals(ByteState.AWAITING_KEY, ByteState.of("awaiting_key"))
        val drive = FakeDrive(openError = NodeRefusal("drive.awaiting_key", "the bytes are here, but this device's key for them has not arrived yet", 409))
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        val row = entry("k", "self", cohort = "self", bytes = "awaiting_key")
        assertEquals(ByteState.AWAITING_KEY, row.byteState)
        vm.openFile(row)
        val waiting = assertIs<OpenState.AwaitingKey>(vm.open.value)
        assertEquals("k", waiting.entry.attestationId)
        assertEquals(409, waiting.refusal.statusCode)
        // The key arrives; asking again opens the file.
        drive.openError = null
        vm.openFile(waiting.entry)
        assertIs<OpenState.Opened>(vm.open.value)
        assertEquals(2, drive.fileAsks.size)
    }

    // csd-case: CSD-007 file=ok
    // csd-case: CSD-007 file.outcome=opened
    @Test
    fun anOpenedFileCarriesItsBytes() {
        val vm = FilesViewModel(FakeDrive(), FilesCohort.SELF).also { made += it }
        vm.openFile(entry("x", "self", cohort = "self"))
        val opened = assertIs<OpenState.Opened>(vm.open.value)
        assertEquals("hello", opened.bytes.decodeToString())
    }

    /**
     * CC 5.3.2.5: the full SHA-256 is verified BEFORE the bytes reach a
     * renderer. 0.5.217 states the plaintext digest on the read (CIRISServer#641);
     * bytes that do not match it are not the file, and are not opened.
     */
    @Test
    fun bytesThatDoNotMatchTheNodesDigestAreNotOpened() {
        val wrong = "0".repeat(64)
        val vm = FilesViewModel(FakeDrive(fileJson = helloJson(wrong)), FilesCohort.SELF).also { made += it }
        vm.openFile(entry("x", "self", cohort = "self"))
        assertFalse(vm.open.value is OpenState.Opened, "bytes whose digest is not the one the node sent were handed to the renderer")
        assertFalse(vm.open.value is OpenState.Closed, "a digest mismatch vanished instead of being said")
        val unreadable = assertIs<OpenState.Unreadable>(vm.open.value, "a mismatch is UNREADABLE, not a failed open and not an empty file")
        assertEquals(wrong, unreadable.expected)
        assertEquals(HELLO_SHA256, unreadable.actual)
    }

    @Test
    fun bytesThatMatchTheNodesDigestOpenVerified() {
        val vm = FilesViewModel(FakeDrive(fileJson = helloJson(HELLO_SHA256)), FilesCohort.SELF).also { made += it }
        vm.openFile(entry("x", "self", cohort = "self"))
        val opened = assertIs<OpenState.Opened>(vm.open.value)
        assertEquals(DigestCheck.Verified(HELLO_SHA256), opened.digest)
        assertEquals("hello", opened.bytes.decodeToString())
    }

    @Test
    fun aNodeThatSendsNoDigestOpensTheFileAndSaysNothingWasVerified() {
        // Pre-0.5.217: the limit is stated, never dressed as a verification.
        val vm = FilesViewModel(FakeDrive(fileJson = helloJson(null)), FilesCohort.SELF).also { made += it }
        vm.openFile(entry("x", "self", cohort = "self"))
        assertEquals(DigestCheck.NotSent, assertIs<OpenState.Opened>(vm.open.value).digest)
    }

    // ── The render policy: the node's table, never widened ──────────────────

    @Test
    fun theNodesPolicyIsReadOnceAndNarrowsTheBuiltInTable() {
        val drive = FakeDrive(policy = MediaPolicy(tierA = mapOf("text/plain" to 1_000_000L, "image/png" to 999L), inlineMaxBytes = 512L * 1024, renditions = false))
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }.also { it.refresh(); it.refresh() }
        assertEquals(1, drive.policyReads, "the policy is one read per model, not one per refresh")
        val fromNode = assertIs<PolicySource.FromNode>(vm.policy.value)
        assertEquals(1_000_000L, fromNode.policy.tierA["text/plain"], "the node's lower cap wins")
        assertEquals(999L, fromNode.policy.tierA["image/png"])
        assertNull(fromNode.policy.tierA["image/jpeg"], "a format the node dropped is not rendered here")
        assertEquals(false, fromNode.policy.renditions)
    }

    @Test
    fun theNodesOwnCapGatesAnUploadInsteadOfTheConstant() {
        // Server 0.6.4: a room takes up to `room_file_max_bytes` (413 `chat.file_too_large_inline` over it);
        // `inline_max_bytes` is the one-blob size and `whole_read_max_bytes` the drive's read cap, neither the upload cap.
        val drive = FakeDrive(policy = MediaPolicy(tierA = emptyMap(), inlineMaxBytes = 1L * 1024 * 1024, wholeReadMaxBytes = 256L * 1024 * 1024, roomFileMaxBytes = 64L * 1024 * 1024))
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }.also { it.refresh() }
        vm.addFile(PickedFile("mid.bin", "application/octet-stream", "", 8L * 1024 * 1024))
        assertIs<AddState.Written>(vm.add.value, "8 MiB is over the compiled-in 1 MiB but under what this node's rooms take")
        assertEquals(1, drive.writes.size)

        vm.addFile(PickedFile("huge.bin", "application/octet-stream", "", 65L * 1024 * 1024))
        val tooLarge = assertIs<AddState.TooLarge>(vm.add.value)
        assertEquals(64L * 1024 * 1024, tooLarge.limitBytes, "the limit said is the node's, not the constant")
        assertEquals(1, drive.writes.size, "refused before upload")

        val narrower = FakeDrive(policy = MediaPolicy(tierA = emptyMap(), roomFileMaxBytes = 512L * 1024))
        val small = FilesViewModel(narrower, FilesCohort.SELF).also { made += it }.also { it.refresh() }
        small.addFile(PickedFile("mid.bin", "application/octet-stream", "", 600L * 1024))
        assertIs<AddState.TooLarge>(small.add.value, "a node that takes less than the constant is obeyed too")

        // A node before 0.6.4 says no `room_file_max_bytes`: its rooms took one blob, so 1 MiB stays the cap
        // however large its whole-read cap is.
        val older = FakeDrive(policy = MediaPolicy(tierA = emptyMap(), inlineMaxBytes = 1L * 1024 * 1024, wholeReadMaxBytes = 256L * 1024 * 1024))
        val old = FilesViewModel(older, FilesCohort.SELF).also { made += it }.also { it.refresh() }
        old.addFile(PickedFile("mid.bin", "application/octet-stream", "", 2L * 1024 * 1024))
        assertEquals(1L * 1024 * 1024, assertIs<AddState.TooLarge>(old.add.value).limitBytes)
    }

    @Test
    fun aNodeWithoutThePolicyRouteLeavesTheBuiltInTableAndSaysWhy() {
        val vm = FilesViewModel(FakeDrive(), FilesCohort.SELF).also { made += it }.also { it.refresh() }
        assertEquals("not_on_this_node", assertIs<PolicySource.BuiltIn>(vm.policy.value).reason)
        assertEquals(MediaPolicy.RECOMMENDED, vm.policy.value.policy)
    }

    // ── Family: the picked household's room ─────────────────────────────────

    @Test
    fun aFamilyTabWithNoHouseholdAsksNothingAndIsNotEmpty() {
        val drive = FakeDrive()
        val vm = FilesViewModel(drive, FilesCohort.FAMILY).also { made += it }.also { it.refresh(null) }
        assertEquals(FilesState.NoRoom, vm.state.value, "no household picked is its own state, not 'no files'")
        assertEquals(0, drive.driveReads, "with no room there is nothing to ask the node")
    }

    @Test
    fun aFamilyTabListsThePickedHouseholdsRoomAndAddsThere() {
        val drive = FakeDrive(listing = DriveListing(entries = listOf(entry("f", "fam-1", cohort = "family"))))
        val vm = FilesViewModel(drive, FilesCohort.FAMILY).also { made += it }.also { it.refresh("fam-1") }
        assertEquals("family" to "fam-1", drive.driveAsks.last(), "GET /v1/drive?cohort=family&room_id=<household>")
        assertEquals(listOf("f"), assertIs<FilesState.Listed>(vm.state.value).groups.single().entries.map { it.attestationId })

        vm.addFile(PickedFile("a.txt", "text/plain", "aGk=", 2))
        assertEquals("family", drive.writes.last().cohort)
        assertEquals("fam-1", drive.writes.last().roomId, "a family add goes to the picked household without naming it again")
    }

    @Test
    fun aFamilyFileOpensInItsHouseholdNotInTheSelfDefault() {
        // The bug: `GET /v1/files/{id}?room_id=…` with no cohort, which the node
        // reads as `self` (`Cohort::parse`) and answers `404 drive.not_in_room`.
        val household = entry("f", "fam-1", cohort = "family")
        val drive = FakeDrive(listing = DriveListing(entries = listOf(household)))
        val vm = FilesViewModel(drive, FilesCohort.FAMILY).also { made += it }.also { it.refresh("fam-1") }
        vm.openFile(assertIs<FilesState.Listed>(vm.state.value).groups.single().entries.single())
        assertEquals(Triple("f", "family", "fam-1"), drive.fileAsks.single(), "the household's scope, as the listing named it")
        assertIs<OpenState.Opened>(vm.open.value)
    }

    @Test
    fun everyCohortOpensWithItsOwnScope() {
        val drive = FakeDrive()
        FilesViewModel(drive, FilesCohort.SELF).also { made += it }.openFile(entry("s", "owner-room", cohort = "self"))
        FilesViewModel(drive, FilesCohort.COMMUNITY).also { made += it }.openFile(entry("c", "room-9", cohort = "community"))
        assertEquals(
            listOf<Triple<String, String, String?>>(Triple("s", "self", "owner-room"), Triple("c", "community", "room-9")),
            drive.fileAsks,
            "the row's cohort always travels; the client drops the room for self (ClientDrive)",
        )
    }

    private fun room(id: String, name: String, people: Int = 3, kind: String = "room", notes: Boolean? = false) =
        ai.ciris.mobile.shared.models.federation.CommunityRoom(communityId = id, name = name, kind = kind, memberCount = people, isNotesRoom = notes)

    /** `GET /v1/drive` holds a person's own rooms alone since 0.6, so the page that read it said "No files" whatever the groups held. */
    @Test
    fun theGroupsPageAsksEachGroupForItsFilesAndOffersThoseWithoutAnyToo() {
        val drive = FakeDrive().apply { rooms = mapOf("g-hill" to listOf(entry("a", "g-hill"), entry("b", "g-hill", at = "2026-09-24T11:00:00Z")), "g-book" to listOf(entry("c", "g-book")), "g-new" to emptyList()) }
        val groups = listOf(room("g-hill", "Hill walkers"), room("g-book", "Book club"), room("g-new", ""), room("p", "Ann", 2, "pair"), room("n", "self", 1, notes = true))
        val vm = FilesViewModel(drive, FilesCohort.COMMUNITY) { groups }.also { made += it }.also { it.refresh() }
        assertEquals(setOf<Pair<String?, String?>>("community" to "g-hill", "community" to "g-book", "community" to "g-new"), drive.driveAsks.toSet(), "no chat of two and no notes")
        val listed = assertIs<FilesState.Listed>(vm.state.value)
        assertEquals(listOf("g-book", "g-hill"), listed.groups.map { it.roomId }, "in the order of their names, as on People")
        assertEquals(listOf("b", "a"), listed.groups[1].entries.map { it.attestationId }, "newest first within a group")
        assertEquals(listOf("g-book", "g-hill", "g-new"), vm.groups.value.map { it.communityId }, "one without a name is last")
        assertTrue(vm.unreadGroups.value.isEmpty())
    }

    /** With many groups they aren't all asked at once: the page's first ones first, and none twice before all have answered. */
    @Test
    fun manyGroupsAreAskedAFewAtATimeFromTheTopAndNoneTwice() {
        val ids = (10..29).map { "g-$it" }
        val drive = FakeDrive().apply { rooms = ids.associateWith { listOf(entry("f-$it", it)) }; ids.forEach { roomGates[it] = kotlinx.coroutines.CompletableDeferred() } }
        val vm = FilesViewModel(drive, FilesCohort.COMMUNITY) { ids.shuffled().map { room(it, "Group $it") } }.also { made += it }.also { it.refresh() }
        fun asked() = drive.driveAsks.map { it.second }
        assertEquals(ids.take(4), asked())
        drive.roomGates.getValue("g-11").complete(Unit)
        assertEquals(ids.take(5), asked())
        assertEquals(FilesState.Loading, vm.state.value, "what stands above it is still out: nothing is drawn that would move")
        drive.roomGates.getValue("g-10").complete(Unit)
        assertEquals(listOf("g-10", "g-11"), assertIs<FilesState.Listed>(vm.state.value).groups.map { it.roomId })
        assertTrue(vm.moreGroups.value)
        vm.refresh(); vm.refresh()
        assertEquals(ids.take(6), asked(), "two presses ask nobody a second time")
        ids.forEach { drive.roomGates.getValue(it).complete(Unit) }
        assertEquals(ids, asked().take(20))
        assertEquals(40, asked().size, "once more after the last answer, however often it was pressed")
        assertEquals(ids, assertIs<FilesState.Listed>(vm.state.value).groups.map { it.roomId })
        assertFalse(vm.moreGroups.value)
    }

    @Test
    fun aGroupThatDidNotAnswerIsNamedAndNeverCountedAsOneWithoutFiles() {
        val groups = listOf(room("g-hill", "Hill walkers"), room("g-book", "Book club"))
        val drive = FakeDrive().apply { rooms = mapOf("g-hill" to listOf(entry("a", "g-hill"))) } // the other throws
        val vm = FilesViewModel(drive, FilesCohort.COMMUNITY) { groups }.also { made += it }.also { it.refresh() }
        assertIs<FilesState.Listed>(vm.state.value)
        assertEquals(listOf("g-book"), vm.unreadGroups.value.map { it.communityId })
        drive.rooms = mapOf("g-hill" to emptyList()); vm.refresh()
        assertIs<FilesState.Failed>(vm.state.value, "\"No files in your groups yet\" is not known")
        drive.rooms = mapOf("g-hill" to emptyList(), "g-book" to emptyList()); vm.refresh()
        assertEquals(FilesState.Empty, vm.state.value); assertTrue(vm.unreadGroups.value.isEmpty())
        val unknown = FilesViewModel(drive, FilesCohort.COMMUNITY) { throw NodeRefusal(null, null, 502) }.also { made += it }.also { it.refresh() }
        assertIs<FilesState.Failed>(unknown.state.value, "which groups there are is not known either")
    }

    @Test
    fun aPickTheDeviceRefusedIsSaidNotDropped() {
        val drive = FakeDrive()
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.refuseTooLarge("film.mov", 50L * 1024 * 1024, PickedFile.MAX_FILE_SIZE_BYTES)
        val tooLarge = assertIs<AddState.TooLarge>(vm.add.value)
        assertEquals(PickedFile.MAX_FILE_SIZE_BYTES, tooLarge.limitBytes)
        assertTrue(drive.writes.isEmpty())
    }

    @Test
    fun aHouseholdWithNoFilesIsEmptyNotNoRoom() {
        val vm = FilesViewModel(FakeDrive(), FilesCohort.FAMILY).also { made += it }.also { it.refresh("fam-1") }
        assertEquals(FilesState.Empty, vm.state.value)
    }

    @Test
    fun aFileOverTheEdgeCapIsRefusedBeforeUpload() {
        val drive = FakeDrive()
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.addFile(PickedFile("big.bin", "application/octet-stream", "", FileWrite.MAX_INLINE_BYTES + 1))
        assertIs<AddState.TooLarge>(vm.add.value)
        assertTrue(drive.writes.isEmpty(), "a file the edge will refuse was uploaded anyway")
    }

    @Test
    fun aSelfWriteNamesNoRoomAndACommunityWriteNamesOne() {
        val drive = FakeDrive()
        FilesViewModel(drive, FilesCohort.SELF).also { made += it }.addFile(PickedFile("a.txt", "text/plain", "aGk=", 2), roomId = "ignored")
        assertEquals("self", drive.writes.last().cohort)
        assertNull(drive.writes.last().roomId, "the self room IS the owner; naming one is a different request")

        FilesViewModel(drive, FilesCohort.COMMUNITY).also { made += it }.addFile(PickedFile("b.txt", "text/plain", "aGk=", 2), roomId = "room-1")
        assertEquals("community", drive.writes.last().cohort)
        assertEquals("room-1", drive.writes.last().roomId)
    }

    /**
     * 0.5.217's write gate refuses bytes that contradict their declared type,
     * and `application/octet-stream` over a real PNG is a contradiction
     * (`media_gate::check_format`): a picker that reports no type must not
     * make the node refuse the file. The type declared is the sniffed one.
     */
    @Test
    fun anUploadDeclaresTheSniffedTypeNotThePickersLabel() {
        val drive = FakeDrive()
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        // A PNG header, base64: the picker said nothing.
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D)
        vm.addFile(PickedFile("shot", "", kotlin.io.encoding.Base64.encode(png), png.size.toLong()))
        assertEquals("image/png", drive.writes.last().mediaType, "the bytes are a PNG whatever the picker said")
        // The picker's label survives only where the bytes say nothing.
        vm.addFile(PickedFile("blob", "application/x-widget", kotlin.io.encoding.Base64.encode(byteArrayOf(0, 1, 2, 3)), 4))
        assertEquals("application/x-widget", drive.writes.last().mediaType)
        vm.addFile(PickedFile("blob2", "", kotlin.io.encoding.Base64.encode(byteArrayOf(0, 1, 2, 3)), 4))
        assertEquals("application/octet-stream", drive.writes.last().mediaType, "an honest 'I don't know' for unrecognised bytes")
    }

    @Test
    fun aNoteThatOpenedButIsNotTextIsUnreadableNotUnopened() {
        // 0.5.217 `read_notes`: `unreadable` is the one note-only fact — the bytes opened and are not UTF-8.
        assertEquals(ByteState.UNREADABLE, ByteState.of("unreadable"))
        assertEquals(ByteState.UNREADABLE, Note("n", "2026-09-28T00:00:00Z", "me", null, "unreadable").byteState)
    }

    // csd-case: CSD-007 add=done
    @Test
    fun aWriteReportsWhetherItReachedAnyone() {
        val drive = FakeDrive(written = FileWritten("att", addressed = false, cohort = "self", room = "self", tier = "Local", crossed = false))
        val vm = FilesViewModel(drive, FilesCohort.SELF).also { made += it }
        vm.addFile(PickedFile("a.txt", "text/plain", "aGk=", 2))
        val written = assertIs<AddState.Written>(vm.add.value)
        assertEquals(false, written.result.crossed, "crossed=false means the file reached nobody; it must reach the UI as such")
        assertTrue(drive.driveReads >= 1, "the list is re-read after a write")
    }
}

class NotesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    /** Every view model a test makes: stopped AND joined before Main is reset (see [stopViewModels]). */
    private val made = mutableListOf<ViewModel>()
    @BeforeTest fun setup() { Dispatchers.setMain(dispatcher) }
    @AfterTest fun tearDown() { stopViewModels(made); Dispatchers.resetMain() }

    @Test
    fun aBlankNoteIsNotSent() {
        val drive = FakeDrive()
        val vm = NotesViewModel(drive).also { made += it }
        assertEquals(false, vm.write("   "))
        assertTrue(drive.noteWrites.isEmpty())
    }

    // csd-case: CSD-008 save=done
    @Test
    fun aSavedNoteBlanksTheDraftAndTheListRereads() {
        val drive = FakeDrive()
        val vm = NotesViewModel(drive).also { made += it }.also { it.refresh() }
        var draft = "buy milk"
        val reads = drive.noteReads
        assertTrue(vm.write(draft) { draft = "" })
        assertEquals("", draft, "the draft is blanked once the node says the note was saved")
        assertEquals(NoteWrite.None, vm.writeResult.value)
        assertEquals(reads + 1, drive.noteReads)
        assertIs<NotesState.Listed>(vm.state.value)
    }

    // csd-case: CSD-008 save=refused
    // csd-case: CSD-008 save_result=refused
    // csd-case: CSD-008 save_result=refused:community.malformed
    // csd-case: CSD-008 save_result=refused:community.delegate_may_not_author
    // csd-case: CSD-008 save_result=refused:community.author_signer_unavailable
    // csd-case: CSD-008 save_result=refused:drive.delegated_session
    // csd-case: CSD-008 save_result=refused:chat.room_keys_unavailable
    // csd-case: CSD-008 save_result=refused:notes.empty_body
    // csd-case: CSD-008 save_result=refused:notes.author_signer_unavailable
    @Test
    fun aRefusedSaveKeepsTheDraftAndShowsTheNodesReasonByItsId() {
        // Every id the card lists, from the wheel held and from the next: each is a refusal
        // carried by its id, with the draft kept and nothing read again.
        for (id in listOf(
            "community.malformed", "community.delegate_may_not_author", "community.author_signer_unavailable",
            "drive.delegated_session", "chat.room_keys_unavailable", "notes.empty_body", "notes.author_signer_unavailable",
        )) {
            val drive = FakeDrive(noteWriteError = NodeRefusal(id, "the node's own English", 403))
            val vm = NotesViewModel(drive).also { made += it }.also { it.refresh() }
            var draft = "buy milk"
            val reads = drive.noteReads
            assertTrue(vm.write(draft) { draft = "" })
            assertEquals("buy milk", draft, "$id: a refused save leaves what the person typed")
            val refused = assertIs<NoteWrite.Refused>(vm.writeResult.value)
            assertEquals(id, refused.refusal.reasonId, "the reason is carried by its id")
            assertEquals(reads, drive.noteReads, "$id: a refusal changed nothing, so nothing is read again")
            vm.clearWriteResult()
            assertEquals(NoteWrite.None, vm.writeResult.value)
        }
    }

    // csd-case: CSD-008 save=failed
    // csd-case: CSD-008 save_result=failed
    @Test
    fun aSaveWithNoAnswerKeepsTheDraftIsNeverARefusalAndTheListIsReadAgain() {
        for (err in listOf(IllegalStateException("connection reset"), NodeRefusal(null, null, 502), NodeRefusal(null, null, 404))) {
            val drive = FakeDrive(noteWriteError = err)
            val vm = NotesViewModel(drive).also { made += it }.also { it.refresh() }
            var draft = "buy milk"
            val reads = drive.noteReads
            assertTrue(vm.write(draft) { draft = "" })
            assertEquals("buy milk", draft, "$err: the draft stays")
            assertEquals(NoteWrite.NotKnown, vm.writeResult.value, "$err: no answer is never drawn as a refusal")
            assertEquals(reads + 1, drive.noteReads, "$err: the note may have been saved, so the list is read again")
        }
    }

    // csd-case: CSD-008 notes=failed
    @Test
    fun aBare404OnTheNotesIsAReadThatFailedNeverEmpty() {
        for (err in listOf(NodeRefusal(null, null, 404), IllegalStateException("connection reset"))) {
            val vm = NotesViewModel(FakeDrive(notesError = err)).also { made += it }.also { it.refresh() }
            assertIs<NotesState.Failed>(vm.state.value, "$err")
        }
    }

    // csd-case: CSD-008 notes=ok
    @Test
    fun aRefusedNotesReadIsARefusalByItsId() {
        val vm = NotesViewModel(FakeDrive(notesError = NodeRefusal("notes.owner_session_required", "sign in", 403)))
            .also { made += it }.also { it.refresh() }
        assertEquals("notes.owner_session_required", assertIs<NotesState.Refused>(vm.state.value).refusal.reasonId)
    }

    @Test
    fun aReadInFlightIsLoadingNeverTheOldAnswer() {
        // Refresh used to leave the last answer up: an empty list stayed "No notes yet" while the node was still being asked.
        val drive = FakeDrive()
        val vm = NotesViewModel(drive).also { made += it }.also { it.refresh() }
        assertEquals(NotesState.Empty, vm.state.value)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        drive.notesGate = gate
        vm.refresh()
        assertEquals(NotesState.Loading, vm.state.value, "a read in flight is loading, never empty")
        gate.complete(Unit)
        assertEquals(NotesState.Empty, vm.state.value)
    }

    // csd-case: CSD-008 notes=ok
    @Test
    fun aNoteIsWrittenTrimmedAndTheListRereads() {
        val drive = FakeDrive()
        val vm = NotesViewModel(drive).also { made += it }.also { it.refresh() }
        assertEquals(NotesState.Empty, vm.state.value)
        assertTrue(vm.write("  buy milk  "))
        assertEquals(listOf("buy milk"), drive.noteWrites)
        val note = assertIs<NotesState.Listed>(vm.state.value).notes.single()
        assertEquals("buy milk", note.body)
        assertEquals(ByteState.HERE, note.byteState, "a note the node calls open must render its body")
    }

    /** A note the person wrote, as the node lists it: `viewer_ops` carries supersede and withdraw. */
    private fun mine(id: String = "n0", body: String = "buy milk") =
        Note(id, "2026-12-05T00:00:00Z", "me", body, "open", viewerOps = listOf("supersede", "withdraw", "recant"))

    private fun notesVm(drive: FakeDrive) = NotesViewModel(drive).also { made += it }.also { it.refresh() }

    @Test
    fun editAndDeleteAreOnlyForANoteTheNodeSaysTheViewerMayChange() {
        // `viewer_ops` empty: not the author, not live, or not their own session. Nothing opens and nothing is sent.
        val theirs = Note("n9", "2026-12-05T00:00:00Z", "them", "hello", "open")
        val drive = FakeDrive(notes = mutableListOf(theirs))
        val vm = notesVm(drive)
        assertFalse(theirs.canEdit)
        assertFalse(theirs.canDelete)
        assertFalse(vm.startEdit(theirs))
        assertNull(vm.editing.value)
        assertFalse(vm.deleteNote(theirs))
        assertTrue(drive.noteDeletes.isEmpty())
        assertEquals(NoteDelete.None, vm.deleteResult.value)
    }

    // csd-case: CSD-008 edit=done
    @Test
    fun aSavedEditSendsTheNewWordsClosesTheEditAndTheListRereads() {
        val drive = FakeDrive(notes = mutableListOf(mine()))
        val vm = notesVm(drive)
        assertTrue(vm.startEdit(mine()))
        assertEquals(NoteEditing("n0", "buy milk"), vm.editing.value, "the edit opens on the note's own words")
        vm.setEditText("  buy oat milk  ")
        assertTrue(drive.noteEdits.isEmpty(), "typing sends nothing, and neither does opening the confirm")
        val reads = drive.noteReads
        assertTrue(vm.saveEdit())
        assertEquals(listOf("n0" to "buy oat milk"), drive.noteEdits, "the words go trimmed, to the note's id")
        assertNull(vm.editing.value, "a saved edit closes")
        assertEquals(NoteEdit.None, vm.editResult.value)
        assertEquals(reads + 1, drive.noteReads)
        assertEquals("buy oat milk", assertIs<NotesState.Listed>(vm.state.value).notes.single().body)
    }

    @Test
    fun aBlankEditIsNotSentAndCancelSendsNothing() {
        val drive = FakeDrive(notes = mutableListOf(mine()))
        val vm = notesVm(drive)
        vm.startEdit(mine())
        vm.setEditText("   ")
        assertFalse(vm.saveEdit())
        vm.setEditText("something else")
        vm.cancelEdit()
        assertNull(vm.editing.value)
        assertFalse(vm.saveEdit(), "nothing is open to save")
        assertTrue(drive.noteEdits.isEmpty())
    }

    // csd-case: CSD-008 edit=refused
    // csd-case: CSD-008 edit_result=refused
    // csd-case: CSD-008 edit_result=refused:notes.not_yours
    // csd-case: CSD-008 edit_result=refused:files.not_found
    // csd-case: CSD-008 edit_result=refused:chat.not_the_author
    // csd-case: CSD-008 edit_result=refused:chat.message_not_found
    // csd-case: CSD-008 edit_result=refused:community.author_signer_unavailable
    // csd-case: CSD-008 edit_result=refused:notes.not_found
    // csd-case: CSD-008 edit_result=refused:notes.author_signer_unavailable
    // csd-case: CSD-008 edit_result=refused:notes.empty_body
    @Test
    fun aRefusedEditStaysOpenAsTypedWithTheNodesReasonByItsId() {
        for (id in listOf(
            "notes.not_yours", "files.not_found", "chat.not_the_author", "chat.message_not_found",
            "community.author_signer_unavailable", "notes.not_found", "notes.author_signer_unavailable", "notes.empty_body",
        )) {
            val drive = FakeDrive(notes = mutableListOf(mine())).apply { noteEditError = NodeRefusal(id, "the node's own English", 403) }
            val vm = notesVm(drive)
            vm.startEdit(mine())
            vm.setEditText("buy oat milk")
            val reads = drive.noteReads
            assertTrue(vm.saveEdit())
            assertEquals(id, assertIs<NoteEdit.Refused>(vm.editResult.value).refusal.reasonId, "the reason is carried by its id")
            assertEquals(NoteEditing("n0", "buy oat milk"), vm.editing.value, "$id: the edit stays open as typed")
            assertEquals(reads, drive.noteReads, "$id: a refusal changed nothing, so nothing is read again")
            vm.clearEditResult()
            assertEquals(NoteEdit.None, vm.editResult.value)
            assertEquals(NoteEditing("n0", "buy oat milk"), vm.editing.value, "closing the line does not close the edit")
        }
    }

    // csd-case: CSD-008 edit=failed
    // csd-case: CSD-008 edit_result=failed
    @Test
    fun anEditWithNoAnswerIsNotKnownKeepsTheWordsAndTheListIsReadAgain() {
        for (err in listOf(IllegalStateException("connection reset"), NodeRefusal(null, null, 502), NodeRefusal(null, null, 404))) {
            val drive = FakeDrive(notes = mutableListOf(mine())).apply { noteEditError = err }
            val vm = notesVm(drive)
            vm.startEdit(mine())
            vm.setEditText("buy oat milk")
            val reads = drive.noteReads
            assertTrue(vm.saveEdit())
            assertEquals(NoteEdit.NotKnown, vm.editResult.value, "$err: no answer is never drawn as a refusal")
            assertEquals(NoteEditing("n0", "buy oat milk"), vm.editing.value, "$err: the words typed are kept")
            assertEquals(reads + 1, drive.noteReads, "$err: the change may have been saved, so the list is read again")
        }
    }

    // csd-case: CSD-008 delete=done
    // csd-case: CSD-008 delete_result=answered
    @Test
    fun aDeleteIsOneStepSaysDeletedAndTheListRereads() {
        val drive = FakeDrive(notes = mutableListOf(mine()))
        val vm = notesVm(drive)
        val reads = drive.noteReads
        assertTrue(vm.deleteNote(mine()))
        assertEquals(listOf("n0"), drive.noteDeletes)
        assertEquals(NoteDelete.Deleted, vm.deleteResult.value)
        assertEquals(reads + 1, drive.noteReads)
        assertEquals(NotesState.Empty, vm.state.value)
        vm.clearDeleteResult()
        assertEquals(NoteDelete.None, vm.deleteResult.value)
    }

    // csd-case: CSD-008 delete=refused
    // csd-case: CSD-008 delete_result=refused
    // csd-case: CSD-008 delete_result=refused:files.not_yours
    // csd-case: CSD-008 delete_result=refused:files.not_found
    // csd-case: CSD-008 delete_result=refused:chat.not_the_author
    // csd-case: CSD-008 delete_result=refused:chat.message_not_found
    // csd-case: CSD-008 delete_result=refused:community.author_signer_unavailable
    // csd-case: CSD-008 delete_result=refused:notes.not_found
    // csd-case: CSD-008 delete_result=refused:notes.not_yours
    // csd-case: CSD-008 delete_result=refused:notes.author_signer_unavailable
    @Test
    fun aRefusedDeleteLeavesTheNoteAndShowsTheNodesReasonByItsId() {
        for (id in listOf(
            "files.not_yours", "files.not_found", "chat.not_the_author", "chat.message_not_found",
            "community.author_signer_unavailable", "notes.not_found", "notes.not_yours", "notes.author_signer_unavailable",
        )) {
            val drive = FakeDrive(notes = mutableListOf(mine())).apply { noteDeleteError = NodeRefusal(id, "the node's own English", 403) }
            val vm = notesVm(drive)
            val reads = drive.noteReads
            assertTrue(vm.deleteNote(mine()))
            assertEquals(id, assertIs<NoteDelete.Refused>(vm.deleteResult.value).refusal.reasonId, "the reason is carried by its id")
            assertEquals(reads, drive.noteReads, "$id: a refusal changed nothing, so nothing is read again")
            assertEquals(1, assertIs<NotesState.Listed>(vm.state.value).notes.size, "$id: the note is still listed")
        }
    }

    // csd-case: CSD-008 delete=failed
    // csd-case: CSD-008 delete_result=failed
    @Test
    fun aDeleteWithNoAnswerIsNotKnownNeverDeletedAndTheListIsReadAgain() {
        for (err in listOf(IllegalStateException("connection reset"), NodeRefusal(null, null, 502), NodeRefusal(null, null, 404))) {
            val drive = FakeDrive(notes = mutableListOf(mine())).apply { noteDeleteError = err }
            val vm = notesVm(drive)
            val reads = drive.noteReads
            assertTrue(vm.deleteNote(mine()))
            assertEquals(NoteDelete.NotKnown, vm.deleteResult.value, "$err: no answer is neither deleted nor refused")
            assertEquals(reads + 1, drive.noteReads, "$err: the note may be gone, so the list is read again")
        }
    }

    @Test
    fun deletingTheNoteBeingEditedClosesItsEdit() {
        val drive = FakeDrive(notes = mutableListOf(mine()))
        val vm = notesVm(drive)
        vm.startEdit(mine())
        assertTrue(vm.deleteNote(mine()))
        assertNull(vm.editing.value)
    }
}
