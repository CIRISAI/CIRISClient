package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.drive.DigestCheck
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.FileWrite
import ai.ciris.mobile.shared.models.drive.FileWritten
import ai.ciris.mobile.shared.models.drive.MediaPolicy
import ai.ciris.mobile.shared.models.drive.OpenedFile
import ai.ciris.mobile.shared.models.drive.PolicySource
import ai.ciris.mobile.shared.models.drive.RenderTier
import ai.ciris.mobile.shared.platform.PickedFile
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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

/** An act on one file (the author's withdraw, the room's moderation acts), and how it ended. */
sealed interface FileActState {
    // No RENAME or MOVE: every node answers 501 `files.revision_awaits_persist` to both (CSD-007 §3.2).
    enum class Kind { WITHDRAW, REVEAL, FLAG, CLEAR_FLAG, APPEAL, RULE }
    data object Idle : FileActState
    data class Working(val entry: DriveEntry, val kind: Kind) : FileActState
    data class Done(val entry: DriveEntry, val kind: Kind) : FileActState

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

    /** The bytes did not open; [refusal] carries `drive.not_fetched` / `drive.not_granted`, which are answers, not failures. */
    data class NotOpened(val entry: DriveEntry, val refusal: NodeRefusal?, val message: String) : OpenState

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
) : ViewModel() {

    /**
     * The node's `withdraw_effect` (CSD-091 §2.3.1), when the caller has read it
     * (the room transcript carries it). Null: not read, and the withdraw sentence
     * claims nothing of the bytes ([ai.ciris.mobile.shared.models.chat.WithdrawEffect.fileSentenceKey]).
     */
    var withdrawEffect: ai.ciris.mobile.shared.models.chat.WithdrawEffect? = null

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

    /** The receipt closed: its details and its holders are let go, and a read still out is no longer this receipt's. */
    fun closeDetails() {
        detailsRequest++
        _details.value = FileDetailsState.Closed
        holdersRequest++
        _holders.value = FileHoldersState.Closed
    }

    /** Withdraw [entry]. Author only; the others in the room no longer see it. */
    fun withdrawFile(entry: DriveEntry) =
        runAct(entry, FileActState.Kind.WITHDRAW) { api.withdrawFile(entry.attestationId, entry.cohort, entry.roomId) }

    /** See one file a moderator flagged: the viewer's own consent, for this file only (0.5.243). */
    fun revealFile(entry: DriveEntry) {
        val item = entry.moderation?.itemAttestationId ?: return
        runAct(entry, FileActState.Kind.REVEAL) { api.revealItem(entry.roomId, item) }
    }

    /** A room moderator's flag on one file (0.5.246): `reported` or `infohazard`, signed by their own key. */
    fun flagFile(entry: DriveEntry, contentClass: String) =
        runAct(entry, FileActState.Kind.FLAG) { api.moderateItem(entry.roomId, entry.attestationId, contentClass) }

    /** Lift the live flag on one file, by the version that carries it (the node's view names it). */
    fun clearFileFlag(entry: DriveEntry) {
        val item = entry.moderation?.itemAttestationId ?: return
        runAct(entry, FileActState.Kind.CLEAR_FLAG) { api.moderateItem(entry.roomId, item, null) }
    }

    /** Appeal the flag on one file. The node says who has standing: its author, or a reviewer of the room. */
    fun appealFileFlag(entry: DriveEntry, grounds: String) {
        val item = entry.moderation?.itemAttestationId ?: return
        runAct(entry, FileActState.Kind.APPEAL) { api.appealItem(entry.roomId, item, grounds, null) }
    }

    /** A reviewer's ruling on a file's filed appeal. */
    fun ruleOnFileAppeal(entry: DriveEntry, outcome: String) {
        val item = entry.moderation?.itemAttestationId ?: return
        runAct(entry, FileActState.Kind.RULE) { api.appealItem(entry.roomId, item, null, outcome) }
    }

    fun dismissAct() {
        _act.value = FileActState.Idle
    }

    private fun runAct(entry: DriveEntry, kind: FileActState.Kind, call: suspend () -> Unit) {
        if (_act.value is FileActState.Working) return
        _act.value = FileActState.Working(entry, kind)
        viewModelScope.launch {
            _act.value = try {
                call()
                refresh(familyRoom)
                FileActState.Done(entry, kind)
            } catch (e: kotlinx.coroutines.CancellationException) {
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
        }
    }

    private val _state = MutableStateFlow<FilesState>(FilesState.Loading)
    val state: StateFlow<FilesState> = _state.asStateFlow()

    private val _viewerDuties = MutableStateFlow<List<String>?>(null)
    /** The listing's `viewer_duties` for this room (0.5.243), or null when the node does not say. */
    val viewerDuties: StateFlow<List<String>?> = _viewerDuties.asStateFlow()

    private val _open = MutableStateFlow<OpenState>(OpenState.Closed)
    val open: StateFlow<OpenState> = _open.asStateFlow()

    private val _add = MutableStateFlow<AddState>(AddState.Idle)
    val add: StateFlow<AddState> = _add.asStateFlow()

    /** The render policy in force: the node's (`GET /v1/media/policy`) narrowed by [MediaPolicy.RECOMMENDED], or the built-in table with the reason. */
    private val _policy = MutableStateFlow<PolicySource>(PolicySource.BuiltIn(reason = null))
    val policy: StateFlow<PolicySource> = _policy.asStateFlow()

    /** The room a family tab was last refreshed with; a family add goes there. */
    private var familyRoom: String? = null

    /** The rooms this circle's files are in, for choosing where a new community file goes. */
    val rooms: List<String>
        get() = (_state.value as? FilesState.Listed)?.groups?.map { it.roomId } ?: emptyList()

    /**
     * Re-read the listing. [roomId] is the household for a family tab — with
     * none the tab is [FilesState.NoRoom] and nothing is asked of the node —
     * and ignored elsewhere, where the drive spans every room the cohort has.
     */
    fun refresh(roomId: String? = null) {
        if (cohort == FilesCohort.FAMILY) {
            familyRoom = roomId
            if (roomId == null) {
                _state.value = FilesState.NoRoom
                return
            }
        }
        _state.value = FilesState.Loading
        viewModelScope.launch {
            readPolicyOnce()
            _state.value = try {
                val entries = if (room != null) {
                    api.readDrive(cohort = FilesCohort.COMMUNITY.wire, roomId = room).also {
                        _viewerDuties.value = it.viewerDuties
                    }.entries
                } else when (cohort) {
                    FilesCohort.SELF -> api.readDrive(cohort = cohort.wire).entries
                    FilesCohort.FAMILY -> api.readDrive(cohort = cohort.wire, roomId = roomId).entries
                    // `cohort=community` with no room is refused by the node
                    // (`400 drive.community_id_required`, 0.5.217 and 0.5.218),
                    // and this tab spans EVERY community room. So it reads the
                    // whole drive — the rooms persist admits this person to —
                    // and keeps the community rows. The limit is one budget
                    // across all rooms, self first, so it walks `resume`.
                    FilesCohort.COMMUNITY -> wholeDrive()
                }
                val groups = entries
                    .filter { it.cohort == cohort.wire && !it.isNote } // notes live in Chats, not here
                    .groupBy { it.roomId }
                    .map { (room, entries) -> FileGroup(room, entries.sortedByDescending { it.assertedAt }) }
                    .sortedBy { it.roomId }
                if (groups.isEmpty()) FilesState.Empty else FilesState.Listed(groups)
            } catch (e: NodeRefusal) {
                // A reason id makes it a refusal. Without one (a bare 404, a 5xx)
                // nothing readable arrived: the read failed.
                if (e.reasonId != null) FilesState.Refused(e) else FilesState.Failed(e.detail)
            } catch (e: Exception) {
                PlatformLogger.w(TAG, "readDrive failed: ${e.message}")
                FilesState.Failed(e.message ?: e::class.simpleName ?: "error")
            }
        }
    }

    /** Every page of the unfiltered drive, up to [MAX_PAGES] (a cursor that never ends is the node's bug, not a hang here). */
    private suspend fun wholeDrive(): List<DriveEntry> {
        val out = mutableListOf<DriveEntry>()
        var after: String? = null
        repeat(MAX_PAGES) {
            val page = api.readDrive(cohort = null, roomId = null, limit = PAGE, after = after)
            out += page.entries
            after = page.resume ?: return out
        }
        PlatformLogger.w(TAG, "drive still had pages after $MAX_PAGES; listing what was read")
        return out
    }

    /**
     * A file the platform picker refused before reading it (over
     * [ai.ciris.mobile.shared.platform.PickedFile.MAX_FILE_SIZE_BYTES]). Said
     * in the same words as the node's own cap, never dropped without a word.
     */
    fun refuseTooLarge(name: String, sizeBytes: Long, limitBytes: Long) {
        _add.value = AddState.TooLarge(name, sizeBytes, limitBytes)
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
        } catch (e: NodeRefusal) {
            PlatformLogger.w(TAG, "media policy: ${e.reasonId ?: e.statusCode}")
            PolicySource.BuiltIn(reason = if (e.statusCode == 404 && e.reasonId == null) "not_on_this_node" else (e.reasonId ?: "${e.statusCode}"))
        } catch (e: Exception) {
            PlatformLogger.w(TAG, "media policy unreadable: ${e.message}")
            PolicySource.BuiltIn(reason = e.message ?: "unreadable")
        }
    }

    fun openFile(entry: DriveEntry) {
        _open.value = OpenState.Opening(entry)
        viewModelScope.launch {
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
            } catch (e: NodeRefusal) {
                when (e.reasonId) {
                    OpenState.REASON_TOO_LARGE_FOR_WHOLE_READ -> OpenState.TooLarge(entry, e)
                    in OpenState.WAITS -> OpenState.AwaitingKey(entry, e)
                    else -> OpenState.NotOpened(entry, e, e.detail ?: entry.detail)
                }
            } catch (e: ai.ciris.mobile.shared.models.drive.HeldFile) {
                // Held since the list was read, or opened from a message: the row's own words say why.
                OpenState.NotOpened(
                    entry.copy(filename = null, mediaType = null, bytes = "unopened", nameUnread = true, moderation = e.moderation, unopenedReason = e.unopenedReason),
                    null, "",
                )
            } catch (e: Exception) {
                OpenState.NotOpened(entry, null, e.message ?: "error")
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
        (_open.value as? OpenState.Opened)?.let { o -> held[o.entry.attestationId]?.let { _open.value = OpenState.NotOpened(it, null, "") } }
    }

    fun openAttachment(attestationId: String) {
        val roomId = room ?: return
        openFile(DriveEntry(FilesCohort.COMMUNITY.wire, roomId, attestationId, authorKeyId = "", assertedAt = "", bytes = ""))
    }

    fun closeFile() {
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
            _add.value = AddState.TooLarge(picked.name, picked.sizeBytes, limit)
            return
        }
        _add.value = AddState.Uploading(picked.name)
        viewModelScope.launch {
            _add.value = try {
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
            }
        }
    }

    /** The streamed upload in flight, so the person can stop it. */
    private var addJob: kotlinx.coroutines.Job? = null

    /**
     * Add [file] to this circle as a streamed upload, any size. The client checks
     * no size: the node refuses what it will not take (`drive.too_large`), and
     * its words are what the screen says.
     */
    fun addStream(file: ai.ciris.mobile.shared.platform.PickedFileStream, roomId: String? = null) {
        _add.value = AddState.Uploading(file.name, 0, file.sizeBytes)
        addJob = viewModelScope.launch {
            var lastPercent = -1L
            _add.value = try {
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
                            _add.value = AddState.Uploading(file.name, sent, total)
                        }
                    },
                )
                refresh(familyRoom)
                AddState.Written(file.name, result)
            } catch (e: kotlinx.coroutines.CancellationException) {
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
            }
        }
    }

    /** Stop a streamed upload. The node seals nothing it did not receive whole. */
    fun cancelAdd() {
        val was = _add.value as? AddState.Uploading
        addJob?.cancel()
        addJob = null
        // Before the last byte the node seals nothing; after it, the file may stand. Either way the list is read again.
        val afterLast = was != null && (was.total <= 0 || was.sent >= was.total)
        _add.value = if (afterLast) AddState.StoppedRemains(was!!.name) else AddState.Idle
        if (was != null) refresh(familyRoom)
    }

    fun dismissAdd() {
        _add.value = AddState.Idle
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
        /** A write refused AFTER its row was admitted (0.6 rooms.rs put_file): the row stands. */
        val ROW_ADMITTED_REASONS = setOf("files.bytes_not_kept", "files.blob_plane_failed")

        const val TAG = "FilesVM"
        const val OCTET = "application/octet-stream"
        /** The node's `MAX_PAGE` (`src/drive.rs`); a larger limit is clamped to it. */
        const val PAGE = 500
        const val MAX_PAGES = 20
    }
}
