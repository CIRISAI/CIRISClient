package ai.ciris.mobile.shared.viewmodels

import ai.ciris.mobile.shared.api.DriveApi
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.models.drive.Note
import ai.ciris.mobile.shared.platform.errorForLog
import ai.ciris.mobile.shared.platform.PlatformLogger
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Exactly one of these is true of the notes list at a time (CSD-008 §2.1, the `list` StateBlock). */
sealed interface NotesState {
    data object Loading : NotesState
    data class Listed(val notes: List<Note>) : NotesState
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

    /** An open edit has other words than the note. */
    val hasUnsent: Boolean get() = _editing.value?.let { it.text != editedFrom } == true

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
    fun refresh() {
        _state.value = NotesState.Loading
        viewModelScope.launch {
            _state.value = try {
                val notes = api.readNotes().notes
                if (notes.isEmpty()) NotesState.Empty else NotesState.Listed(notes)
            } catch (e: NodeRefusal) {
                // A reason id makes it a refusal. Without one (a bare 404, a 5xx)
                // nothing readable arrived: the read failed.
                if (e.reasonId != null) NotesState.Refused(e) else NotesState.Failed(e.detail)
            } catch (e: Exception) {
                PlatformLogger.w("NotesVM", "readNotes failed: ${errorForLog(e)}")
                NotesState.Failed(e.message)
            }
        }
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
