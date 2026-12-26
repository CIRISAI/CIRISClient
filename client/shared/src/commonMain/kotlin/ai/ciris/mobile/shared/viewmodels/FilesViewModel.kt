package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.models.federation.CommunityRoom
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.chat.WithdrawEffect
import ai.ciris.mobile.shared.models.drive.DigestCheck
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.DriveListing
import ai.ciris.mobile.shared.models.drive.FileWrite
import ai.ciris.mobile.shared.models.drive.FileWritten
import ai.ciris.mobile.shared.models.drive.MediaPolicy
import ai.ciris.mobile.shared.models.drive.OpenedFile
import ai.ciris.mobile.shared.models.drive.PolicySource
import ai.ciris.mobile.shared.models.drive.RenderTier
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PickedFile
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Which of the drive's cohorts a Files tab lists. Family lists ONE household's
 * room — the one picked in the Family hub (CSD-100) — so a family tab is
 * refreshed with that room and says so when none is picked.
 */
enum class FilesCohort(val wire: String) { SELF("self"), FAMILY("family"), COMMUNITY("community") }

/** The files of one room: a community circle lists every community room it is in, grouped. */
data class FileGroup(val roomId: String, val entries: List<DriveEntry>)

/**
 * One file's details, read when its receipt opens (CSD-007 `details`, `GET /v1/files/{id}/meta`).
 * Exactly one of these at a time; nothing is carried over from the listing row or from the last receipt.
 */
sealed interface FileDetailsState {
    /** No receipt is open: nothing was asked and nothing is held. */
    data object Closed : FileDetailsState
    data class Loading(val attestationId: String) : FileDetailsState
    data class Shown(val details: ai.ciris.mobile.shared.models.drive.FileDetails) : FileDetailsState

    /** The node answered no, with a reason id. */
    data class Refused(val attestationId: String, val refusal: NodeRefusal) : FileDetailsState

    /** Nothing readable arrived: no answer, a 5xx, or a status with no reason id. Drawn with its retry. */
    data class Failed(val attestationId: String) : FileDetailsState
}

/**
 * Where one file's bytes are, read when its receipt opens (CSD-007 `holders`, `GET /v1/files/{id}/custody`):
 * the receipt's "Where the bytes are" row. Its own read beside [FileDetailsState], so one failing does not
 * blank the other. Exactly one of these at a time.
 */
sealed interface FileHoldersState {
    /** No receipt is open: nothing was asked and nothing is held. */
    data object Closed : FileHoldersState
    data class Loading(val attestationId: String) : FileHoldersState
    data class Shown(val attestationId: String, val custody: ai.ciris.mobile.shared.models.drive.CustodyAnswer) : FileHoldersState

    /** The node answered no, with a reason id. */
    data class Refused(val attestationId: String, val refusal: NodeRefusal) : FileHoldersState

    /** Nothing readable arrived: no answer, a 5xx, or a status with no reason id. Drawn with its retry. */
    data class Failed(val attestationId: String) : FileHoldersState
}

/**
 * What a withdraw does with the file's contents, as the device says it (`withdraw_effect.file`, CSD-007 section 2.1): the
 * sheet says [beforeKey] before the press, and the line after the act says [afterKey].
 */
enum class ContentsAfterWithdraw(
    val beforeKey: String, val afterKey: String,
    /** The same two for a file of the person's own that nobody else has: it was never shared, so nothing is withdrawn from anybody. */
    val ownBeforeKey: String, val ownAfterKey: String,
) {
    /**
     * The others' devices remove them; the signer's keep their copy and show it to no one. So a file of the person's own stays
     * on every device of theirs, out of sight, and "Delete" would be untrue (persist 63.4 `own_copy::decide`: a device holding a
     * key of the author's device list keeps it).
     */
    REMOVED_EXCEPT_SIGNER("mobile.files_withdraw_contents_removed", "mobile.files_act_withdrawn_bytes_removed", "mobile.files_remove_contents_kept", "mobile.files_act_removed_contents_kept"),

    /** This device's own copy is deleted, unless another file here has the same contents. */
    CUT_HERE("mobile.files_withdraw_contents_cut_here", "mobile.files_act_withdrawn", "mobile.files_withdraw_contents_cut_here", "mobile.files_act_removed"),

    /** The device didn't say, or said a word this app doesn't know: nothing is claimed of the contents. */
    NOT_KNOWN("mobile.files_withdraw_contents_unknown", "mobile.files_act_withdrawn_unknown", "mobile.files_withdraw_contents_unknown", "mobile.files_act_removed_unknown");

    companion object {
        /** An answer without the member is read as `bytes_cut_at_author` (CSD-091 section 2.3.1). */
        fun of(effect: WithdrawEffect?): ContentsAfterWithdraw = when {
            effect == null || effect.file == WithdrawEffect.BYTES_CUT -> CUT_HERE
            effect.file == WithdrawEffect.BYTES_REMOVED -> REMOVED_EXCEPT_SIGNER
            else -> NOT_KNOWN
        }
    }
}

/** The open withdraw sheet. [contents] is null while the read that says it is out: until then nothing can be withdrawn. */
data class WithdrawAsk(val entry: DriveEntry, val contents: ContentsAfterWithdraw? = null)

/** An act on one file (the author's withdraw, the room's moderation acts), and how it ended. */
sealed interface FileActState {
    // No RENAME or MOVE: every node answers 501 `files.revision_awaits_persist` to both (CSD-007 §3.2).
    enum class Kind { WITHDRAW, REVEAL, HIDE, FLAG, CLEAR_FLAG, APPEAL, RULE }
    data object Idle : FileActState
    data class Working(val entry: DriveEntry, val kind: Kind) : FileActState
    /** [contents]: what the withdraw did with the file's contents, as its sheet said. Null for every other act. */
    data class Done(val entry: DriveEntry, val kind: Kind, val contents: ContentsAfterWithdraw? = null) : FileActState

    /** No answer, or a 5xx: whether it happened is NOT known. The list is read again. Never drawn as a refusal. */
    data class Unknown(val entry: DriveEntry, val kind: Kind) : FileActState
    data class Refused(val entry: DriveEntry, val kind: Kind, val refusal: NodeRefusal) : FileActState
}

/** Exactly one of these is true of a Files tab at a time. */
sealed interface FilesState {
    data object Loading : FilesState
    data class Listed(val groups: List<FileGroup>) : FilesState
    data object Empty : FilesState

    /** A family tab with no household picked: there is no room to list. Not "empty" — nothing was asked. */
    data object NoRoom : FilesState

    /** The node refused, with a reason id. Not "empty": an error must never look like one. */
    data class Refused(val refusal: NodeRefusal) : FilesState

    /** Nothing readable arrived: no answer, a 5xx, or a status with no reason id (a bare 404 included). */
    data class Failed(val message: String?) : FilesState
}

/** Opening one file. Its own state, so the list behind it doesn't flicker. */
sealed interface OpenState {
    data object Closed : OpenState
    data class Opening(val entry: DriveEntry) : OpenState

    /** The bytes opened and passed the digest check, or the node sent none to check against ([digest] says which). */
    data class Opened(val entry: DriveEntry, val file: OpenedFile, val bytes: ByteArray, val digest: DigestCheck) : OpenState

    /**
     * The bytes the node sent do not hash to the digest it sent with them
     * (CC 5.3.2.5). Not opened, not shown, not saved: the file is UNREADABLE
     * here, and the sheet says so — never an empty preview, never a failure
     * dressed as one.
     */
    data class Unreadable(val entry: DriveEntry, val expected: String, val actual: String) : OpenState

    /**
     * The node answered, and the answer is no: a reason id (`files.withdrawn`, `drive.not_fetched`, …), or, with no
     * [refusal], a file held behind a moderator's notice, whose [entry] says why. An answer, never a failed read.
     */
    data class Refused(val entry: DriveEntry, val refusal: NodeRefusal?) : OpenState

    /** Nothing readable arrived: no answer, a 5xx, or a status with no reason id. */
    data class NotOpened(val entry: DriveEntry) : OpenState

    /**
     * The file is above the node's whole-read cap (64 MiB, ciris-server 0.5.218:
     * `413 drive.too_large_for_whole_read`). Not an error and not "could not
     * open": the bytes are there and open for this viewer, and this client
     * reads files whole — it has no streaming read yet. Named as that.
     */
    data class TooLarge(val entry: DriveEntry, val refusal: NodeRefusal) : OpenState

    /**
     * The bytes are on this device and this device's per-epoch key for them
     * has not arrived yet (ciris-server 0.5.220: `409 drive.awaiting_key`).
     * A named wait — "Waiting for this file's key" — never an error: the key
     * follows on its own, and asking again is the whole remedy.
     */
    data class AwaitingKey(val entry: DriveEntry, val refusal: NodeRefusal) : OpenState {
        /** The wait is for the file's parts, not its key (server 0.6.4: a chunked file still arriving). */
        val arriving: Boolean get() = refusal.reasonId in ARRIVING
    }

    companion object {
        const val REASON_TOO_LARGE_FOR_WHOLE_READ = "drive.too_large_for_whole_read"
        const val REASON_AWAITING_KEY = "drive.awaiting_key"
        /** 0.6: the same named wait for the key (CSD-007 gap v62-key-not-held, closed here). */
        const val REASON_KEY_NOT_HELD = "files.key_not_held"
        /**
         * 0.6.4: a large file is written in parts, and a read on another node can answer 409 with a
         * wait while they arrive (CIRISServer, 2026-12-07). Asked again, it opens.
         */
        val ARRIVING = setOf("files.chunks_pending", "blob_no_candidate_holder")
        val WAITS = setOf(REASON_AWAITING_KEY, REASON_KEY_NOT_HELD) + ARRIVING
    }
}

/**
 * One press of Add: its own progress, its own Stop and its own outcome (CSD-007 section 2.1). [id] is this app's own
 * count of the presses, so that two files going up at once keep apart.
 */
data class FileAdd(val id: Int, val state: AddState)

/** Adding a file. [Written] keeps the server's three facts apart: reached the audience, fetchable, fully granted. */
sealed interface AddState {
    data object Idle : AddState
    /** [sent] and [total] in bytes; 0 total for an upload that reports none. */
    data class Uploading(val name: String, val sent: Long = 0, val total: Long = 0) : AddState

    /** Refused BEFORE upload: the node's inline cap, said in words rather than learnt from a 413. */
    data class TooLarge(val name: String, val sizeBytes: Long, val limitBytes: Long) : AddState
    data class Written(val name: String, val result: FileWritten) : AddState
    data class Refused(val name: String, val refusal: NodeRefusal) : AddState
    data class Failed(val name: String, val message: String) : AddState

    /** No answer, or a 5xx: whether the file was added is NOT known. The list is read again. */
    data class Unknown(val name: String) : AddState

    /** 0.6: the node admitted the row, then could not keep the bytes (`files.bytes_not_kept`, `files.blob_plane_failed`). */
    data class RecordedNoBytes(val name: String, val reasonId: String?) : AddState

    /** Stop pressed after the whole body was sent: the node may have kept it. The list is read again. */
    data class StoppedRemains(val name: String) : AddState
}

/**
 * Files, for one circle (B3). Listing and opening follow the drive's own
 * account of where the bytes are; the view model never guesses that a file is
 * here. Opened bytes are checked against the digest the node states before
 * any renderer sees them, and the render table is the node's own policy,
 * narrowed by the recommended set — never widened.
 */
@OptIn(ExperimentalEncodingApi::class)
class FilesViewModel(
    private val api: DriveApi,
    val cohort: FilesCohort,
    /**
     * One room's files: a chat room's panel (CSD-091, CSD-110) lists exactly
     * this room (`cohort=community&room_id=…`) and adds into it. Null for a
     * circle's Files tab.
     */
    val room: String? = null,
    /** The rooms this person is in, for the page of the groups' files: which groups there are, and what they are called. */
    private val groupsOf: (suspend () -> List<CommunityRoom>)? = null,
) : ViewModel() {

    private val _groups = MutableStateFlow<List<CommunityRoom>>(emptyList())
    /** The groups whose files this page lists, and that a file can be added to: those without a file too. */
    val groups: StateFlow<List<CommunityRoom>> = _groups.asStateFlow()

    private val _unreadGroups = MutableStateFlow<List<CommunityRoom>>(emptyList())
    /** The groups whose files didn't come with the last list. */
    val unreadGroups: StateFlow<List<CommunityRoom>> = _unreadGroups.asStateFlow()

    private val _moreGroups = MutableStateFlow(false)
    /** Files are listed, and groups below them haven't answered yet. */
    val moreGroups: StateFlow<Boolean> = _moreGroups.asStateFlow()

    private val _act = MutableStateFlow<FileActState>(FileActState.Idle)
    /** The last withdraw or moderation act and how it ended. */
    val act: StateFlow<FileActState> = _act.asStateFlow()

    private val _details = MutableStateFlow<FileDetailsState>(FileDetailsState.Closed)
    /** The open receipt's details: what the node holds of that one row now. */
    val details: StateFlow<FileDetailsState> = _details.asStateFlow()

    private val _holders = MutableStateFlow<FileHoldersState>(FileHoldersState.Closed)
    /** The open receipt's "Where the bytes are": what the node says of who holds that one file now. */
    val holders: StateFlow<FileHoldersState> = _holders.asStateFlow()

    /**
     * Which holders read is the open receipt's. Every ask takes the next number and closing the
     * receipt moves it on, so a read that comes back for an earlier opening is dropped even when it
     * is for the same file (as [FileCustodyViewModel] does).
     */
    private var holdersRequest = 0

    /** The same for the details read. */
    private var detailsRequest = 0

    /** The listed row [attestationId], for the query a per-file read takes (its own cohort and room). */
    private fun listedEntry(attestationId: String): DriveEntry? =
        (_state.value as? FilesState.Listed)?.groups?.firstNotNullOfOrNull { g -> g.entries.firstOrNull { it.attestationId == attestationId } }

    /**
     * Ask who holds the file [attestationId] (`GET /v1/files/{id}/custody`), with the row's own cohort
     * and room where the listing has the row. A reason id makes the answer a refusal; anything else
     * that is not an answer is a read that failed, and is never drawn as "nobody holds it".
     */
    private fun openHolders(attestationId: String) {
        val mine = ++holdersRequest
        _holders.value = FileHoldersState.Loading(attestationId)
        val entry = listedEntry(attestationId)
        val target = CustodyTarget(
            attestationId,
            cohort = entry?.cohort ?: if (room != null) FilesCohort.COMMUNITY.wire else cohort.wire,
            roomId = entry?.roomId ?: room,
            name = entry?.filename,
        )
        viewModelScope.launch {
            val next = try {
                FileHoldersState.Shown(attestationId, api.readCustody(target.attestationId, target.cohort, target.queryRoom))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                if (e.reasonId != null) FileHoldersState.Refused(attestationId, e) else FileHoldersState.Failed(attestationId)
            } catch (e: Exception) {
                PlatformLogger.w("FilesVM", "readCustody failed: ${e::class.simpleName}")
                FileHoldersState.Failed(attestationId)
            }
            // An answer for a receipt that has since closed, for another file's, or for an earlier opening
            // of this same file is not drawn: only the newest ask is this receipt's.
            if (mine == holdersRequest) _holders.value = next
        }
    }

    /** The retry a failed "Where the bytes are" read is drawn with. */
    fun retryHolders() {
        (_holders.value as? FileHoldersState.Failed)?.let { openHolders(it.attestationId) }
    }

    /**
     * A receipt opened on the file [attestationId]: read its row again, and who holds its bytes.
     * The last receipt's answers are dropped first, so one file's are never drawn under another.
     */
    fun openDetails(attestationId: String) {
        openHolders(attestationId)
        readDetails(attestationId)
    }

    /** Ask for the row of [attestationId] (`GET /v1/files/{id}/meta`): the opening's ask, and the retry's. */
    private fun readDetails(attestationId: String) {
        val mine = ++detailsRequest
        _details.value = FileDetailsState.Loading(attestationId)
        viewModelScope.launch {
            val next = try {
                FileDetailsState.Shown(api.readFileMeta(attestationId))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                // A reason id makes it a refusal. Without one nothing readable arrived: the read failed.
                if (e.reasonId != null) FileDetailsState.Refused(attestationId, e) else FileDetailsState.Failed(attestationId)
            } catch (e: Exception) {
                PlatformLogger.w("FilesVM", "readFileMeta failed: ${e::class.simpleName}")
                FileDetailsState.Failed(attestationId)
            }
            // An answer for a receipt that has since closed, for another file's, or for an earlier opening
            // of this same file is not drawn: only the newest ask is this receipt's.
            if (mine == detailsRequest) _details.value = next
        }
    }

    /** The retry a failed details read is drawn with. It asks the details only: the holders row keeps its own answer. */
    fun retryDetails() {
        (_details.value as? FileDetailsState.Failed)?.let { readDetails(it.attestationId) }
    }

    /**
     * The receipt closed, or the list it stands over is read again: its details and its holders are let go, and a read
     * still out is no longer this receipt's. [details] is [FileDetailsState.Closed] exactly while no receipt is drawn.
     */
    fun closeDetails() {
        detailsRequest++
        _details.value = FileDetailsState.Closed
        holdersRequest++
        _holders.value = FileHoldersState.Closed
    }

    private val _withdrawAsk = MutableStateFlow<WithdrawAsk?>(null)
    /** The open withdraw sheet, or null. */
    val withdrawAsk: StateFlow<WithdrawAsk?> = _withdrawAsk.asStateFlow()
    private var effectJob: Job? = null

    /**
     * Open the withdraw sheet for [entry] and ask what this device does with the contents, so the sheet can say it
     * before the press. No answer, or none within [WITHDRAW_EFFECT_WAIT_MS], and the sheet says that it isn't known.
     */
    fun askWithdraw(entry: DriveEntry) {
        effectJob?.cancel()
        // The list the file stands in says it (server 0.7.9): nothing more is asked.
        listedEffect?.let { _withdrawAsk.value = WithdrawAsk(entry, ContentsAfterWithdraw.of(it)); return }
        _withdrawAsk.value = WithdrawAsk(entry)
        effectJob = viewModelScope.launch {
            val contents = try {
                withTimeoutOrNull(WITHDRAW_EFFECT_WAIT_MS) { ContentsAfterWithdraw.of(api.readWithdrawEffect(entry.roomId)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "withdraw effect not read: ${(e as? NodeRefusal)?.reasonId ?: e::class.simpleName}")
                null
            }
            _withdrawAsk.value = WithdrawAsk(entry, contents ?: ContentsAfterWithdraw.NOT_KNOWN)
        }
    }

    /** The sheet closed without a press: nothing is sent. */
    fun cancelWithdraw() {
        effectJob?.cancel()
        _withdrawAsk.value = null
    }

    /** The sheet's confirm. It sends nothing until the sheet has said what happens to the contents. */
    fun confirmWithdraw() {
        val ask = _withdrawAsk.value ?: return
        val contents = ask.contents ?: return
        _withdrawAsk.value = null
        withdrawFile(ask.entry, contents)
    }

    /** Withdraw [entry]. Author only; the others in the room no longer see it. [contents]: what its sheet said. */
    fun withdrawFile(entry: DriveEntry, contents: ContentsAfterWithdraw = ContentsAfterWithdraw.NOT_KNOWN) =
        runAct(entry, FileActState.Kind.WITHDRAW, contents) { api.withdrawFile(entry.attestationId, entry.cohort, entry.roomId) }

    /** See one file a moderator flagged: the viewer's own consent, for this file only (0.5.243). */
    fun revealFile(entry: DriveEntry) {
        val item = entry.moderation?.itemAttestationId ?: return
        runAct(entry, FileActState.Kind.REVEAL) { api.revealItem(entry.roomId, item) }
    }

    /** Take that choice back: held again, for this viewer alone (0.7.7). */
    fun hideFile(entry: DriveEntry) {
        val item = entry.moderation?.itemAttestationId ?: return
        runAct(entry, FileActState.Kind.HIDE) { api.hideItem(entry.roomId, item) }
    }

    /** A room moderator's flag on one file (0.5.246): `reported` or `infohazard`, signed by their own key. */
    fun flagFile(entry: DriveEntry, contentClass: String) =
        runAct(entry, FileActState.Kind.FLAG, choice = contentClass) { api.moderateItem(entry.roomId, entry.attestationId, contentClass) }

    /** Lift the live flag on one file, by the version that carries it (the node's view names it). */
    fun clearFileFlag(entry: DriveEntry) {
        val item = entry.moderation?.itemAttestationId ?: return
        runAct(entry, FileActState.Kind.CLEAR_FLAG) { api.moderateItem(entry.roomId, item, null) }
    }

    /** Appeal the flag on one file. The node says who has standing: its author, or a reviewer of the room. */
    fun appealFileFlag(entry: DriveEntry, grounds: String) {
        val item = entry.moderation?.itemAttestationId ?: return
        runAct(entry, FileActState.Kind.APPEAL, choice = grounds) { api.appealItem(entry.roomId, item, grounds, null) }
    }

    /** A reviewer's ruling on a file's filed appeal. */
    fun ruleOnFileAppeal(entry: DriveEntry, outcome: String) {
        val item = entry.moderation?.itemAttestationId ?: return
        runAct(entry, FileActState.Kind.RULE, choice = outcome) { api.appealItem(entry.roomId, item, null, outcome) }
    }

    fun dismissAct() {
        _act.value = FileActState.Idle
    }

    /** An act that is out: [of] is the file, what is done to it and the choice made for it, and [line] says that it is out. */
    private class ActOut(val of: String, val line: FileActState.Working)

    /** The acts that are out. The line of one can be closed; it is still out, and the same press sends nothing more. */
    private val acting = mutableListOf<ActOut>()

    /** Advanced by [leave]: what a press of an earlier visit came to is not said in this one. */
    private var visit = 0L

    private fun runAct(
        entry: DriveEntry, kind: FileActState.Kind, contents: ContentsAfterWithdraw? = null, choice: String? = null,
        call: suspend () -> Unit,
    ) {
        if (_act.value is FileActState.Working) return
        val of = "${entry.attestationId} $kind $choice"
        // Its line was closed while it was out: it is said again, and not sent again.
        acting.firstOrNull { it.of == of }?.let { _act.value = it.line; return }
        val out = ActOut(of, FileActState.Working(entry, kind)).also { acting += it }
        _act.value = out.line
        val v = visit
        viewModelScope.launch {
            val came = try {
                call()
                refresh(familyRoom)
                FileActState.Done(entry, kind, contents)
            } catch (e: CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                // A 5xx is the node failing, not a "no": the write may have landed (rooms.rs retract).
                if (e.statusCode >= 500) {
                    refresh(familyRoom)
                    FileActState.Unknown(entry, kind)
                } else FileActState.Refused(entry, kind, e)
            } catch (e: Exception) {
                refresh(familyRoom)
                FileActState.Unknown(entry, kind)
            }
            acting -= out
            // Under its own line, or where no other act's line stands: the line names no file, so it is never said as another's.
            if (_act.value === out.line || (v == visit && _act.value !is FileActState.Working)) _act.value = came
        }
    }

    /**
     * The page is left (CIRISClient#701): the next visit starts with nothing read, open, asked or said. What is on its way
     * goes on. An upload keeps its line, so its Stop and what became of it wait for the person; what an act did is in the list.
     */
    fun leave() {
        visit += 1
        againAfter = false
        listJob?.cancel()
        closeDetails()
        closeFile()
        cancelWithdraw()
        dismissAct()
        clearEndedAdds()
        _state.value = FilesState.Loading
    }

    private val _state = MutableStateFlow<FilesState>(FilesState.Loading)
    val state: StateFlow<FilesState> = _state.asStateFlow()

    private val _viewerDuties = MutableStateFlow<List<String>?>(null)
    /** The listing's `viewer_duties` for this room (0.5.243), or null when the node does not say. */
    val viewerDuties: StateFlow<List<String>?> = _viewerDuties.asStateFlow()

    private val _open = MutableStateFlow<OpenState>(OpenState.Closed)
    val open: StateFlow<OpenState> = _open.asStateFlow()

    private val _adds = MutableStateFlow<List<FileAdd>>(emptyList())
    /** Every add that has a line, in the order they were pressed: each its own progress, Stop and outcome. */
    val adds: StateFlow<List<FileAdd>> = _adds.asStateFlow()

    private val _add = MutableStateFlow<AddState>(AddState.Idle)
    /** The line of the add pressed last. */
    val add: StateFlow<AddState> = _add.asStateFlow()

    private var addSeq = 0

    private fun startAdd(state: AddState): Int {
        val id = ++addSeq
        _adds.value = _adds.value + FileAdd(id, state)
        _add.value = state
        return id
    }

    /**
     * Add was pressed, or the page is left. The lines of adds that had ended stood on the screen then, and go; one that
     * ends later, while the picker covers the page or the person is elsewhere, keeps its line and so its outcome.
     */
    fun clearEndedAdds() {
        _adds.value = _adds.value.filter { it.state is AddState.Uploading }
        _add.value = _adds.value.lastOrNull()?.state ?: AddState.Idle
    }

    private fun sayAdd(id: Int, state: AddState) {
        _adds.value = if (state is AddState.Idle) _adds.value.filterNot { it.id == id } else _adds.value.map { if (it.id == id) it.copy(state = state) else it }
        _add.value = _adds.value.lastOrNull()?.state ?: AddState.Idle
    }

    /** The render policy in force: the node's (`GET /v1/media/policy`) narrowed by [MediaPolicy.RECOMMENDED], or the built-in table with the reason. */
    private val _policy = MutableStateFlow<PolicySource>(PolicySource.BuiltIn(reason = null))
    val policy: StateFlow<PolicySource> = _policy.asStateFlow()

    /** The room a family tab was last refreshed with; a family add goes there. */
    private var familyRoom: String? = null

    /** The list's read that is out. The next one takes its place, so an older answer never lands on a newer one. */
    private var listJob: Job? = null

    /** The list was asked for while its groups were still answering. */
    private var againAfter = false

    /**
     * Re-read the listing. [roomId] is the household for a family tab — with
     * none the tab is [FilesState.NoRoom] and nothing is asked of the node —
     * and ignored elsewhere, where the drive spans every room the cohort has.
     */
    fun refresh(roomId: String? = null) {
        // The groups are asked again only once each has answered: a second press asks nothing twice, and what was
        // written meanwhile is read right after.
        if (cohort == FilesCohort.COMMUNITY && room == null && listJob?.isActive == true) { againAfter = true; return }
        // The receipt stands over the rows of this list: with the list its two answers go, and it closes.
        closeDetails()
        // An older read of the list that is still out answers nothing any more.
        listJob?.cancel()
        if (cohort == FilesCohort.FAMILY) {
            familyRoom = roomId
            if (roomId == null) {
                _state.value = FilesState.NoRoom
                return
            }
        }
        _state.value = FilesState.Loading
        _unreadGroups.value = emptyList()
        _moreGroups.value = false
        listJob = viewModelScope.launch {
            readPolicyOnce()
            _state.value = try {
                val entries = if (room != null) {
                    api.readDrive(cohort = FilesCohort.COMMUNITY.wire, roomId = room).also {
                        _viewerDuties.value = it.viewerDuties
                        listedEffect = it.withdrawEffect
                    }.entries
                } else when (cohort) {
                    FilesCohort.SELF -> api.readDrive(cohort = cohort.wire).also { listedEffect = it.withdrawEffect }.entries
                    FilesCohort.FAMILY -> api.readDrive(cohort = cohort.wire, roomId = roomId).also { listedEffect = it.withdrawEffect }.entries
                    FilesCohort.COMMUNITY -> groupFiles()
                }
                val groups = listed(entries)
                if (groups.isEmpty()) FilesState.Empty else FilesState.Listed(groups)
            } catch (e: CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                // A reason id makes it a refusal. Without one (a bare 404, a 5xx)
                // nothing readable arrived: the read failed. What did arrive is for the log.
                PlatformLogger.w(TAG, "readDrive ${if (e.reasonId != null) "refused" else "failed"} reason_id=${e.reasonId ?: "<none>"} status=${e.statusCode}")
                if (e.reasonId != null) FilesState.Refused(e) else FilesState.Failed(null)
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "readDrive failed: ${errorForLog(e)}")
                FilesState.Failed(null)
            }
            _moreGroups.value = false
        }.also { job ->
            job.invokeOnCompletion { why -> if (why == null && againAfter) { againAfter = false; viewModelScope.launch { refresh(roomId) } } }
        }
    }

    /** What the last list said a withdraw does; null where it didn't say. */
    private var listedEffect: ai.ciris.mobile.shared.models.chat.WithdrawEffect? = null

    /**
     * Every group's files, asked of the group itself: `GET /v1/drive` is the person's own rooms and nothing else since
     * 0.6. A few at a time and in the page's order, so those on screen come first; what has come is listed as far as no
     * group before it is still out, so nothing moves under a finger. A group that didn't answer is named
     * ([unreadGroups]) and never counted as one without files; where none did, the read failed.
     */
    private suspend fun groupFiles(): List<DriveEntry> {
        val all = peopleGroups(groupsOf?.invoke().orEmpty())
        _groups.value = all
        val came = arrayOfNulls<Result<DriveListing>>(all.size)
        val gate = Semaphore(GROUPS_AT_ONCE)
        coroutineScope {
            all.forEachIndexed { n, g ->
                launch {
                    gate.withPermit {
                        came[n] = try {
                            withTimeoutOrNull(GROUP_WAIT_MS) { api.readDrive(cohort = cohort.wire, roomId = g.communityId) }?.let { Result.success(it) }
                                ?: Result.failure(NodeRefusal(null, null, 0))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            PlatformLogger.w(TAG, "a group's files not read: ${(e as? NodeRefusal)?.reasonId ?: errorForLog(e)}")
                            Result.failure(e)
                        }
                    }
                    listed(came.takeWhile { it != null }.flatMap { it?.getOrNull()?.entries.orEmpty() }).takeIf { it.isNotEmpty() }?.let {
                        _moreGroups.value = came.any { c -> c == null }
                        _state.value = FilesState.Listed(it)
                    }
                }
            }
        }
        val got = came.mapNotNull { it?.getOrNull() }
        came.firstNotNullOfOrNull { it?.exceptionOrNull() }?.let { if (got.all { l -> l.entries.isEmpty() }) throw it }
        listedEffect = got.firstNotNullOfOrNull { it.withdrawEffect }
        _unreadGroups.value = all.filterIndexed { n, _ -> came[n]?.isFailure == true }
        return got.flatMap { it.entries }
    }

    /** The rows by their room, the rooms in the order People has the groups, the newest first in each. Notes live in Chats, not here. */
    private fun listed(entries: List<DriveEntry>): List<FileGroup> = entries
        .filter { it.cohort == cohort.wire && !it.isNote }
        .groupBy { it.roomId }
        .map { (room, entries) -> FileGroup(room, entries.sortedByDescending { it.assertedAt }) }
        .sortedBy { g -> _groups.value.indexOfFirst { it.communityId == g.roomId } }

    /**
     * A file the platform picker refused before reading it (over
     * [ai.ciris.mobile.shared.platform.PickedFile.MAX_FILE_SIZE_BYTES]). Said
     * in the same words as the node's own cap, never dropped without a word.
     */
    fun refuseTooLarge(name: String, sizeBytes: Long, limitBytes: Long) {
        startAdd(AddState.TooLarge(name, sizeBytes, limitBytes))
    }

    /**
     * The node's policy, read once per model. A node without the route (404,
     * no id: it predates 0.5.217) or a failed read leaves the built-in table
     * in force, with the reason kept so the sheet can say it.
     */
    private suspend fun readPolicyOnce() {
        if (_policy.value is PolicySource.FromNode) return
        _policy.value = try {
            PolicySource.FromNode(MediaPolicy.RECOMMENDED.narrowedBy(api.readMediaPolicy()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: NodeRefusal) {
            PlatformLogger.w(TAG, "media policy: ${e.reasonId ?: e.statusCode}")
            PolicySource.BuiltIn(reason = if (e.statusCode == 404 && e.reasonId == null) "not_on_this_node" else (e.reasonId ?: "${e.statusCode}"))
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "media policy unreadable: ${errorForLog(e)}")
            PolicySource.BuiltIn(reason = e.message ?: "unreadable")
        }
    }

    private var openJob: Job? = null

    fun openFile(entry: DriveEntry) {
        openJob?.cancel()
        _open.value = OpenState.Opening(entry)
        openJob = viewModelScope.launch {
            _open.value = try {
                // The row's OWN scope, as the listing named it: a family file is
                // asked in its household, never in the node's default (self).
                val file = api.readFile(entry.attestationId, entry.cohort, entry.roomId)
                val bytes = Base64.decode(file.bytesBase64)
                // CC 5.3.2.5: the digest is checked BEFORE the bytes reach any renderer.
                when (val check = DigestCheck.of(file, bytes)) {
                    is DigestCheck.Mismatch -> OpenState.Unreadable(entry, check.expected, check.actual)
                    else -> OpenState.Opened(entry, file, bytes, check)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                when (e.reasonId) {
                    // A status with no reason names nothing: the read failed.
                    null -> OpenState.NotOpened(entry)
                    OpenState.REASON_TOO_LARGE_FOR_WHOLE_READ -> OpenState.TooLarge(entry, e)
                    in OpenState.WAITS -> OpenState.AwaitingKey(entry, e)
                    else -> OpenState.Refused(entry, e)
                }
            } catch (e: ai.ciris.mobile.shared.models.drive.HeldFile) {
                // Held since the list was read, or opened from a message: the row's own words say why.
                OpenState.Refused(
                    entry.copy(filename = null, mediaType = null, bytes = "unopened", nameUnread = true, moderation = e.moderation, unopenedReason = e.unopenedReason),
                    null,
                )
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "readFile failed: ${e::class.simpleName}")
                OpenState.NotOpened(entry)
            }
        }
    }

    /** Open the file a message in this room carries: the id and the room are all the read needs. */
    /**
     * The room's files as the chat behind this panel just read them: a file held since this list was read is held here
     * too, in the list and where it is open. Nothing is asked, and no row is added or taken away.
     */
    fun follow(read: List<DriveEntry>) {
        val held = read.filter { ai.ciris.mobile.shared.models.chat.isHeld(it.unopenedReason, it.moderation) }.associateBy { it.attestationId }
        if (held.isEmpty()) return
        (_state.value as? FilesState.Listed)?.let { s ->
            _state.value = FilesState.Listed(s.groups.map { g -> g.copy(entries = g.entries.map { held[it.attestationId] ?: it }) })
        }
        (_open.value as? OpenState.Opened)?.let { o -> held[o.entry.attestationId]?.let { _open.value = OpenState.Refused(it, null) } }
    }

    fun openAttachment(attestationId: String) {
        val roomId = room ?: return
        openFile(DriveEntry(FilesCohort.COMMUNITY.wire, roomId, attestationId, authorKeyId = "", assertedAt = "", bytes = ""))
    }

    /** The file closed. A read of it that is still out opens nothing any more. */
    fun closeFile() {
        openJob?.cancel()
        _open.value = OpenState.Closed
    }

    /**
     * Add [picked] to this circle. [roomId] is required for a community
     * circle, defaults to the picked household for a family one, and is
     * ignored for Just me, where the room IS the owner. The size cap is the
     * node's own, from its policy, when it published one ([MediaPolicy.uploadCap]).
     */
    fun addFile(picked: PickedFile, roomId: String? = null) {
        val limit = _policy.value.policy.uploadCap
        if (picked.sizeBytes > limit) {
            startAdd(AddState.TooLarge(picked.name, picked.sizeBytes, limit))
            return
        }
        val add = startAdd(AddState.Uploading(picked.name))
        viewModelScope.launch {
            sayAdd(add, try {
                val result = api.writeFile(
                    FileWrite(
                        cohort = cohort.wire,
                        roomId = when (cohort) {
                            FilesCohort.SELF -> null
                            FilesCohort.FAMILY -> roomId ?: familyRoom
                            FilesCohort.COMMUNITY -> roomId ?: room
                        },
                        bytesBase64 = picked.dataBase64,
                        mediaType = typeToDeclare(picked),
                        filename = picked.name,
                    )
                )
                refresh(familyRoom)
                AddState.Written(picked.name, result)
            } catch (e: NodeRefusal) {
                AddState.Refused(picked.name, e)
            } catch (e: Exception) {
                AddState.Failed(picked.name, e.message ?: "error")
            })
        }
    }

    /** The streamed uploads in flight, each by its own add, so the person can stop any one of them. */
    private val addJobs = mutableMapOf<Int, Job>()

    /**
     * Add [file] to this circle as a streamed upload, any size. The client checks
     * no size: the node refuses what it will not take (`drive.too_large`), and
     * its words are what the screen says.
     */
    fun addStream(file: ai.ciris.mobile.shared.platform.PickedFileStream, roomId: String? = null) {
        val add = startAdd(AddState.Uploading(file.name, 0, file.sizeBytes))
        val job = viewModelScope.launch {
            var lastPercent = -1L
            sayAdd(add, try {
                val sniffed = RenderTier.typeToDeclare(file.head)
                val result = api.writeFileStreamed(
                    cohort = cohort.wire,
                    roomId = when (cohort) {
                        FilesCohort.SELF -> null
                        FilesCohort.FAMILY -> roomId ?: familyRoom
                        FilesCohort.COMMUNITY -> roomId ?: room
                    },
                    mediaType = if (sniffed != OCTET) sniffed else file.mediaType.ifBlank { OCTET },
                    file = file,
                    onProgress = { sent, total ->
                        // One state per percent, not one per buffer.
                        val percent = if (total > 0) sent * 100 / total else 0
                        if (percent != lastPercent) {
                            lastPercent = percent
                            sayAdd(add, AddState.Uploading(file.name, sent, total))
                        }
                    },
                )
                refresh(familyRoom)
                AddState.Written(file.name, result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                when {
                    e.reasonId in ROW_ADMITTED_REASONS -> { refresh(familyRoom); AddState.RecordedNoBytes(file.name, e.reasonId) }
                    e.statusCode >= 500 -> { refresh(familyRoom); AddState.Unknown(file.name) }
                    else -> AddState.Refused(file.name, e)
                }
            } catch (e: Exception) {
                refresh(familyRoom)
                AddState.Unknown(file.name)
            })
        }
        addJobs[add] = job
        job.invokeOnCompletion { addJobs.remove(add) }
    }

    /** Stop one streamed upload, the last one pressed when none is named. The node seals nothing it did not receive whole. */
    fun cancelAdd(id: Int? = null) {
        val add = _adds.value.lastOrNull { it.state is AddState.Uploading && (id == null || it.id == id) } ?: return
        val was = add.state as AddState.Uploading
        addJobs.remove(add.id)?.cancel()
        // Before the last byte the node seals nothing; after it, the file may stand. Either way the list is read again.
        val afterLast = was.total <= 0 || was.sent >= was.total
        sayAdd(add.id, if (afterLast) AddState.StoppedRemains(was.name) else AddState.Idle)
        refresh(familyRoom)
    }

    /** Close the line of one add that has ended, the last one's when none is named. One still going up is stopped, not closed. */
    fun dismissAdd(id: Int? = null) {
        val add = _adds.value.lastOrNull { it.state !is AddState.Uploading && (id == null || it.id == id) } ?: return
        sayAdd(add.id, AddState.Idle)
    }

    /**
     * The type an upload declares: what the bytes ARE, when the sniff knows
     * (0.5.217's write gate refuses `application/octet-stream` over a real
     * PNG, `media_gate::check_format`, and a picker that reports no type must
     * not make the node refuse the file); the picker's label only where the
     * bytes say nothing; an honest `application/octet-stream` otherwise.
     */
    private fun typeToDeclare(picked: PickedFile): String {
        val sniffed = try { RenderTier.typeToDeclare(Base64.decode(picked.dataBase64)) } catch (_: IllegalArgumentException) { OCTET }
        return if (sniffed != OCTET) sniffed else picked.mediaType.ifBlank { OCTET }
    }

    private companion object {
        /** How many groups are asked for their files at the same time, and how long one may take. */
        private const val GROUPS_AT_ONCE = 4
        private const val GROUP_WAIT_MS = 15_000L
        /** A write refused AFTER its row was admitted (0.6 rooms.rs put_file): the row stands. */
        val ROW_ADMITTED_REASONS = setOf("files.bytes_not_kept", "files.blob_plane_failed")

        const val TAG = "FilesVM"
        /** How long the withdraw sheet waits to be told what happens to the contents, before it says that it isn't known. */
        const val WITHDRAW_EFFECT_WAIT_MS = 10_000L
        const val OCTET = "application/octet-stream"
    }
}
