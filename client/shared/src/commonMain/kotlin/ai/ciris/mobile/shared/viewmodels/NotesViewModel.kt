package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.FileWrite
import ai.ciris.mobile.shared.models.drive.Note
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.toLocalDateTime

/** Exactly one of these is true of the notes list at a time (CSD-008 §2.1, the `list` StateBlock). */
sealed interface NotesState {
    data object Loading : NotesState

    /** Notes, and the person's own photos and files among them ([noteRows]). [filesUnread]: those didn't come, the notes did. */
    data class Listed(
        val notes: List<Note>, val files: List<DriveEntry> = emptyList(), val filesUnread: Boolean = false,
    ) : NotesState
    data object Empty : NotesState

    /** The node answered no, with a reason id. */
    data class Refused(val refusal: NodeRefusal) : NotesState

    /** Nothing readable arrived: no answer, a 5xx, or a status with no reason id (a bare 404 included). */
    data class Failed(val message: String?) : NotesState
}

/** What the last save left beside the field (CSD-008 `save_result`). */
sealed interface NoteWrite {
    data object None : NoteWrite

    /** The node answered no. Drawn with its reason, by id. Nothing was saved. */
    data class Refused(val refusal: NodeRefusal) : NoteWrite

    /** No answer: it is not known whether the note was saved, so the list was read again. */
    data object NotKnown : NoteWrite
}

/** The edit of one note that is open: which note, and the words as typed (CSD-008 `editing`, `edit_text`). */
data class NoteEditing(val attestationId: String, val text: String)

/** What the last Save changes left (CSD-008 `edit_result`). */
sealed interface NoteEdit {
    data object None : NoteEdit

    /** The node answered no. Drawn with its reason, by id. Nothing was changed, and the edit stays open. */
    data class Refused(val refusal: NodeRefusal) : NoteEdit

    /** No answer: it is not known whether the change was saved, so the list was read again. */
    data object NotKnown : NoteEdit
}

/** What the last Delete left (CSD-008 `delete_result`): three outcomes, three lines. */
sealed interface NoteDelete {
    data object None : NoteDelete

    /** The node answered yes. The list was read again. */
    data object Deleted : NoteDelete

    /** The node answered no. Drawn with its reason, by id. The note is still there. */
    data class Refused(val refusal: NodeRefusal) : NoteDelete

    /** No answer: it is not known whether the note was deleted, so the list was read again. */
    data object NotKnown : NoteDelete
}

/**
 * Notes to self: Just me › Chats. The server's own model is that self-chat
 * IS note-taking (unnamed `text/plain` rows in the owner's self room), and the
 * design's is that a chat is a group of two. A note to self is the group of one.
 */
class NotesViewModel(private val api: DriveApi) : ViewModel() {

    private val _state = MutableStateFlow<NotesState>(NotesState.Loading)
    val state: StateFlow<NotesState> = _state.asStateFlow()

    /** What the last save left: nothing, a refusal, or "not known". */
    private val _writeResult = MutableStateFlow<NoteWrite>(NoteWrite.None)
    val writeResult: StateFlow<NoteWrite> = _writeResult.asStateFlow()

    private val _writing = MutableStateFlow(false)
    val writing: StateFlow<Boolean> = _writing.asStateFlow()

    /** The edit that is open, or null. Kept across a re-read, so words typed are not lost to one. */
    private val _editing = MutableStateFlow<NoteEditing?>(null)
    val editing: StateFlow<NoteEditing?> = _editing.asStateFlow()

    /** The words the open edit began with. */
    private var editedFrom: String? = null

    /** An open edit has other words than the note, or photos were chosen and aren't in the notes yet. */
    val hasUnsent: Boolean get() = _editing.value?.let { it.text != editedFrom } == true || photosToSend.let { it.photos.value.isNotEmpty() || it.reading.value > 0 }

    private val _editResult = MutableStateFlow<NoteEdit>(NoteEdit.None)
    val editResult: StateFlow<NoteEdit> = _editResult.asStateFlow()

    private val _deleteResult = MutableStateFlow<NoteDelete>(NoteDelete.None)
    val deleteResult: StateFlow<NoteDelete> = _deleteResult.asStateFlow()

    /** An edit or a delete is out. One at a time. */
    private val _changing = MutableStateFlow(false)
    val changing: StateFlow<Boolean> = _changing.asStateFlow()

    /**
     * Read the notes. The previous answer is dropped first: while the read is
     * out the list is loading, never the old list and never "no notes".
     */
    fun refresh() = read(quietly = false)

    /** [quietly]: what is drawn stays until the answer is there, and stays where none comes (a photo was put in). */
    private fun read(quietly: Boolean) {
        reading?.cancel()
        val stays = _state.value.takeIf { quietly && (it is NotesState.Listed || it == NotesState.Empty) }
        if (stays == null) _state.value = NotesState.Loading
        reading = viewModelScope.launch {
            val came = try {
                val notes = api.readNotes()
                _room.value = notes.selfRooms.firstOrNull() ?: _room.value
                val drive = filesOrNull()
                val files = drive?.entries?.filterNot { it.isNote }
                if (drive != null) _room.value = _room.value ?: drive.rooms.firstOrNull()?.room ?: files?.firstOrNull()?.roomId
                when {
                    notes.notes.isEmpty() && files == null -> NotesState.Failed(null)
                    notes.notes.isEmpty() && files!!.isEmpty() -> NotesState.Empty
                    else -> NotesState.Listed(notes.notes, files.orEmpty(), filesUnread = files == null)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: NodeRefusal) {
                // A reason id makes it a refusal. Without one (a bare 404, a 5xx)
                // nothing readable arrived: the read failed.
                if (e.reasonId != null) NotesState.Refused(e) else NotesState.Failed(e.detail)
            } catch (e: Exception) {
                PlatformLogger.w("NotesVM", "readNotes failed: ${errorForLog(e)}")
                NotesState.Failed(e.message)
            }
            _state.value = if (stays != null && (came is NotesState.Failed || came is NotesState.Refused)) stays else came
        }
    }

    private var reading: kotlinx.coroutines.Job? = null

    /** The person's own files. Null where they didn't come: the notes are drawn all the same. */
    private suspend fun filesOrNull(): ai.ciris.mobile.shared.models.drive.DriveListing? = try {
        api.readDrive(cohort = FilesCohort.SELF.wire)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        PlatformLogger.w("NotesVM", "the files beside the notes were not read: ${errorForLog(e)}")
        null
    }

    private val _room = MutableStateFlow<String?>(null)
    /** The person's own room, once an answer named it. The copies of its photos are asked for by it. */
    val room: StateFlow<String?> = _room.asStateFlow()

    /**
     * The photos chosen for the notes (CSD-008 section 2.1, CSD-091 section 2.6): each becomes a file of the person's own room. The page's own,
     * not one opening's: what is on its way goes on when the person looks at another.
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    var photosToSend: PhotosToSend = newPhotos()
        private set

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    private fun newPhotos() = PhotosToSend(
        viewModelScope,
        write = { name, type, bytes -> api.writeFile(FileWrite("self", null, kotlin.io.encoding.Base64.encode(bytes), type, name)) },
        sent = ::fileChanged,
    )

    /** A photo or file was put in or removed: the list is read again, and what stands there stays until then. */
    fun fileChanged() = read(quietly = true)

    /** Signed out: nothing of this person's stays for the next one. */
    fun clearSessionState() {
        reading?.cancel()
        _state.value = NotesState.Loading
        _room.value = null
        photosToSend = newPhotos()
        cancelEdit()
    }

    /**
     * Send [body] as a note. Blank text is not sent: the node refuses it
     * (`notes.empty`), and so does this. Returns whether a write started.
     *
     * [onSaved] runs only when the node answered yes, and is where the screen
     * blanks its draft. A refused save and one with no answer leave the draft
     * as typed. After no answer the list is read again, because the note may
     * have been saved.
     */
    fun write(body: String, onSaved: () -> Unit = {}): Boolean {
        val text = body.trim()
        if (text.isEmpty() || _writing.value) return false
        _writing.value = true
        _writeResult.value = NoteWrite.None
        viewModelScope.launch {
            try {
                api.writeNote(text)
                onSaved()
                refresh()
            } catch (e: NodeRefusal) {
                // No answer (nothing arrived, a 5xx or a 404 with no reason id) is never
                // drawn as a refusal: the note may have been saved, so the list is read again.
                if (e.isNoAnswer() || (e.statusCode == 404 && e.reasonId == null)) {
                    _writeResult.value = NoteWrite.NotKnown
                    refresh()
                } else {
                    _writeResult.value = NoteWrite.Refused(e)
                }
            } catch (e: Exception) {
                PlatformLogger.w("NotesVM", "writeNote got no answer: ${errorForLog(e)}")
                _writeResult.value = NoteWrite.NotKnown
                refresh()
            } finally {
                _writing.value = false
            }
        }
        return true
    }

    /** Let go of the last save's line (its Close, or leaving the screen). */
    fun clearWriteResult() {
        _writeResult.value = NoteWrite.None
    }

    /**
     * Open the edit of [note] with its words in the edit field. Only where the node
     * lets this viewer replace the note (`viewer_ops` has `supersede`). Returns whether it opened.
     */
    fun startEdit(note: Note): Boolean {
        if (!note.canEdit || _changing.value) return false
        editedFrom = note.body.orEmpty()
        _editing.value = NoteEditing(note.attestationId, note.body.orEmpty())
        _editResult.value = NoteEdit.None
        return true
    }

    fun setEditText(text: String) {
        _editing.value = _editing.value?.copy(text = text)
    }

    /** Cancel: the edit closes, its words and its line are let go. Nothing is sent. */
    fun cancelEdit() {
        _editing.value = null
        _editResult.value = NoteEdit.None
    }

    /**
     * Send the open edit (`PUT /v1/notes/{id}`), after its confirm sheet. Blank words are
     * not sent. Saved: the edit closes and the list is read again. Refused: the edit stays
     * open as typed, with the reason. No answer: the edit stays open, the line says it is
     * not known, and the list is read again. Returns whether a write started.
     */
    fun saveEdit(): Boolean {
        val e = _editing.value ?: return false
        val text = e.text.trim()
        if (text.isEmpty() || _changing.value) return false
        _changing.value = true
        _editResult.value = NoteEdit.None
        viewModelScope.launch {
            try {
                api.editNote(e.attestationId, text)
                _editing.value = null
                refresh()
            } catch (r: NodeRefusal) {
                // A reason id makes it a refusal. Without one nothing readable arrived:
                // the change may have been saved, so the list is read again.
                if (r.reasonId != null) {
                    _editResult.value = NoteEdit.Refused(r)
                } else {
                    _editResult.value = NoteEdit.NotKnown
                    refresh()
                }
            } catch (x: kotlinx.coroutines.CancellationException) {
                throw x
            } catch (x: Exception) {
                PlatformLogger.w("NotesVM", "editNote got no answer: ${x::class.simpleName}")
                _editResult.value = NoteEdit.NotKnown
                refresh()
            } finally {
                _changing.value = false
            }
        }
        return true
    }

    /** Let go of the last Save changes line (its Close). The edit itself stays as it is. */
    fun clearEditResult() {
        _editResult.value = NoteEdit.None
    }

    /**
     * Delete [note] (`DELETE /v1/notes/{id}`), one step. Only where the node lets this
     * viewer withdraw it (`viewer_ops` has `withdraw`). Deleted and no answer both read
     * the list again; a refusal leaves it. Returns whether a write started.
     */
    fun deleteNote(note: Note): Boolean {
        if (!note.canDelete || _changing.value) return false
        _changing.value = true
        _deleteResult.value = NoteDelete.None
        // An edit of the note being deleted has nothing left to change.
        if (_editing.value?.attestationId == note.attestationId) cancelEdit()
        viewModelScope.launch {
            try {
                api.deleteNote(note.attestationId)
                _deleteResult.value = NoteDelete.Deleted
                refresh()
            } catch (r: NodeRefusal) {
                if (r.reasonId != null) {
                    _deleteResult.value = NoteDelete.Refused(r)
                } else {
                    _deleteResult.value = NoteDelete.NotKnown
                    refresh()
                }
            } catch (x: kotlinx.coroutines.CancellationException) {
                throw x
            } catch (x: Exception) {
                PlatformLogger.w("NotesVM", "deleteNote got no answer: ${x::class.simpleName}")
                _deleteResult.value = NoteDelete.NotKnown
                refresh()
            } finally {
                _changing.value = false
            }
        }
        return true
    }

    /** Let go of the last Delete line (its Close, or leaving the screen). */
    fun clearDeleteResult() {
        _deleteResult.value = NoteDelete.None
    }
}

/** One row of Notes to self: a note, or a file or the photos put in together. */
sealed interface NoteRow {
    val key: String

    data class Words(val note: Note) : NoteRow { override val key get() = note.attestationId }
    /** One file, or two to four photos that are drawn as one block. */
    data class Files(val files: List<DriveEntry>) : NoteRow { override val key get() = files.first().attestationId }
}

/**
 * [notes] in the node's order with [files] among them: each file after the last note that is no younger. An edited note keeps
 * its place whatever its row's time is now. Photos put in together with nothing between them are one row ([photoBlocks]).
 */
fun noteRows(notes: List<Note>, files: List<DriveEntry>, isPicture: (DriveEntry) -> Boolean): List<NoteRow> {
    fun at(s: String) = runCatching { kotlinx.datetime.Instant.parse(s.trim()) }.getOrNull()
    val times = notes.map { at(it.assertedAt) }
    val placed = files.map { f -> val t = at(f.assertedAt); Triple(if (t == null) notes.size else times.indexOfLast { it != null && it <= t } + 1, t, f) }
        .sortedWith(compareBy({ it.first }, { it.second }))
    return (0..notes.size).flatMap { gap ->
        val here = placed.filter { it.first == gap }
        val zone = kotlinx.datetime.TimeZone.currentSystemDefault()
        val blocks = ai.ciris.mobile.shared.models.chat.photoBlocks(here.map { (_, t, f) ->
            if (isPicture(f)) ai.ciris.mobile.shared.models.chat.BlockPhoto(f.authorKeyId, t, t?.toLocalDateTime(zone)?.date) else null
        })
        val rows = mutableListOf<NoteRow>()
        var i = 0
        while (i < here.size) {
            val last = blocks.firstOrNull { it.first == i }?.last ?: i
            rows += NoteRow.Files(here.subList(i, last + 1).map { it.third })
            i = last + 1
        }
        rows + listOfNotNull(notes.getOrNull(gap)?.let { NoteRow.Words(it) })
    }
}
