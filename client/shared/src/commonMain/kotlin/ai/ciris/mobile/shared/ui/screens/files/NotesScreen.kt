package ai.ciris.mobile.shared.ui.screens.files

import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.ceg.Dim
import ai.ciris.mobile.shared.ceg.timeHere
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.ui.primitives.RoomPanel
import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.ui.screens.BlockLook
import ai.ciris.mobile.shared.ui.screens.ChatField
import ai.ciris.mobile.shared.ui.screens.ChatPhotoViewer
import ai.ciris.mobile.shared.ui.screens.ChatPhotosStrip
import ai.ciris.mobile.shared.ui.screens.FieldTags
import ai.ciris.mobile.shared.ui.screens.MessageAct
import ai.ciris.mobile.shared.ui.screens.MessageMenu
import ai.ciris.mobile.shared.ui.screens.PhotosHere
import ai.ciris.mobile.shared.ui.screens.PictureLook
import ai.ciris.mobile.shared.ui.screens.ViewedPhoto
import ai.ciris.mobile.shared.ui.screens.photoPick
import ai.ciris.mobile.shared.ui.screens.photosWait
import ai.ciris.mobile.shared.ui.screens.pictureLook
import ai.ciris.mobile.shared.viewmodels.ChatPictures
import ai.ciris.mobile.shared.viewmodels.FileActState
import ai.ciris.mobile.shared.viewmodels.FilesViewModel
import ai.ciris.mobile.shared.viewmodels.NoteRow
import ai.ciris.mobile.shared.viewmodels.PictureStand
import ai.ciris.mobile.shared.viewmodels.isPhoto
import ai.ciris.mobile.shared.viewmodels.noteRows
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import ai.ciris.mobile.shared.models.drive.Note
import ai.ciris.mobile.shared.platform.testableWithHandler
import ai.ciris.mobile.shared.ui.glyphs.Glyph
import ai.ciris.mobile.shared.ui.primitives.Fact
import ai.ciris.mobile.shared.ui.primitives.Receipt
import ai.ciris.mobile.shared.ui.primitives.ReceiptAct
import ai.ciris.mobile.shared.ui.primitives.ReceiptSheet
import ai.ciris.mobile.shared.viewmodels.CustodyTarget
import ai.ciris.mobile.shared.viewmodels.FileCustodyViewModel
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import ai.ciris.mobile.shared.models.drive.ByteState
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextField
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.ui.primitives.ConfirmFact
import ai.ciris.mobile.shared.ui.primitives.ConfirmSheet
import ai.ciris.mobile.shared.viewmodels.NoteDelete
import ai.ciris.mobile.shared.viewmodels.NoteEdit
import ai.ciris.mobile.shared.viewmodels.NoteWrite
import ai.ciris.mobile.shared.viewmodels.NotesState
import ai.ciris.mobile.shared.viewmodels.NotesViewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import ai.ciris.mobile.shared.ui.primitives.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

object NotesTags {
    /** The list's state block (CSD-008 `list`): its text is the state's name and nothing else. */
    const val LIST_STATE = "state_notes_list"
    const val LIST = "notes_list"
    const val EMPTY = "notes_empty"
    const val LOADING = "notes_loading"
    const val ERROR = "notes_error"
    const val INPUT = "input_note"
    const val SAVE = "btn_note_save"
    const val REFRESH = "btn_notes_refresh"
    /** Ask the list again, drawn in the error state of a read that failed. */
    const val RETRY = "btn_notes_list_retry"
    /** A refused save: the node's reason, by its id. */
    const val WRITE_ERROR = "notes_write_error"
    /** A save that got no answer. Never the refusal's tag: no answer is not a no. */
    const val WRITE_NOT_KNOWN = "txt_notes_save_not_known"
    const val WRITE_DISMISS = "btn_notes_save_dismiss"
    /** Why Save is off while the field is blank. */
    const val SAVE_REASON = "txt_notes_save_reason"

    // The paperclip of the field, and what it opens (CSD-008 section 2.1).
    const val ATTACH = "btn_notes_attach"
    const val PHOTO = "btn_notes_photo"
    const val FILE = "btn_notes_file"
    /** The dimmed page beside the Files of "Just me": a press closes them. */
    const val FILES_CLOSE = "btn_notes_files_close"
    const val FILES_UNREAD = "txt_notes_files_unread"
    fun fileMenu(id: String) = "btn_notes_file_menu.$id"
    fun fileOpen(id: String) = "btn_notes_file_open.$id"
    /** The menu's own: Open, More about this file, Remove. */
    fun fileShow(id: String) = "btn_notes_file_show.$id"
    fun fileMore(id: String) = "btn_notes_file_more.$id"
    fun fileRemove(id: String) = "btn_notes_file_remove.$id"
    fun fileRow(id: String) = "card_notes_file.$id"
    /** Where a file's bytes are, under its name. */
    fun fileBytes(id: String) = "txt_notes_file_bytes.$id"
    const val FILES_PANEL = "card_notes_files"

    // The edit of one note (CSD-008 `edit`, `edit_sheet`): its own field, apart from the new-note field.
    const val EDIT_INPUT = "input_notes_edit"
    const val EDIT_SAVE = "btn_notes_edit_save"
    const val EDIT_CANCEL = "btn_notes_edit_cancel"
    const val EDIT_SAVE_REASON = "txt_notes_edit_save_reason"
    /** The confirm sheet's prefix: `sheet_notes_edit_sheet`, `btn_notes_edit_sheet_confirm`, `_cancel`, `notes_edit_sheet_fact_N`. */
    const val EDIT_SHEET = "notes_edit_sheet"
    const val EDIT_REFUSAL = "txt_notes_edit_refusal"
    const val EDIT_NOT_KNOWN = "txt_notes_edit_not_known"
    const val EDIT_DISMISS = "btn_notes_edit_dismiss"

    // The three outcomes of a delete, and their Close.
    const val DELETE_DONE = "txt_notes_delete_done"
    const val DELETE_REFUSAL = "txt_notes_delete_refusal"
    const val DELETE_NOT_KNOWN = "txt_notes_delete_not_known"
    const val DELETE_DISMISS = "btn_notes_delete_dismiss"

    /** The receipt's Edit, per note. */
    fun editOpen(attestationId: String) = "btn_notes_edit_open.$attestationId"
    /** The receipt's Delete, per note. */
    fun delete(attestationId: String) = "btn_notes_delete.$attestationId"
    /** Why Edit and Delete are off on this note, in its receipt. */
    fun opsReason(attestationId: String) = "txt_notes_ops_reason.$attestationId"
    fun row(attestationId: String) = "notes_row_$attestationId"
    /** A row's second line: the note's words, or where its bytes are when this device cannot open it. */
    fun bytes(attestationId: String) = "txt_notes_bytes.$attestationId"
}

/**
 * Notes to self — Just me › Chats. The group of one: the server's self room,
 * where unnamed text rows are notes and the person is both ends.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    viewModel: NotesViewModel,
    /** The one "Where is this file" card (CSD-107); null leaves the item out of the menu. */
    custody: FileCustodyViewModel? = null,
    /** The files of "Just me" (CSD-007): where one is added, opened and removed. Null: the page takes no files. */
    files: FilesViewModel? = null,
    /** The pictures of the person's own room, by its id. */
    pictures: ((String) -> ChatPictures)? = null,
) {
    val t = CirisTheme.tokens
    val state by viewModel.state.collectAsState()
    val writing by viewModel.writing.collectAsState()
    val writeResult by viewModel.writeResult.collectAsState()
    var draft by remember { mutableStateOf("") }
    val editing by viewModel.editing.collectAsState()
    val editResult by viewModel.editResult.collectAsState()
    val deleteResult by viewModel.deleteResult.collectAsState()
    val changing by viewModel.changing.collectAsState()
    var receiptFor by remember { mutableStateOf<Receipt?>(null) }
    // The note the open receipt is of, for the line that says why its Edit and Delete are off.
    var receiptNote by remember { mutableStateOf<Note?>(null) }
    // The sheet in front of Save changes.
    var confirmingEdit by remember { mutableStateOf(false) }
    val whereLabel = localizedString("mobile.files_custody_where")
    val noteLabel = localizedString("mobile.notes_title")
    val editLabel = localizedString("mobile.notes_act_edit")
    val deleteLabel = localizedString("mobile.notes_act_delete")
    val opsReason = localizedString("mobile.notes_op_not_permitted")

    LaunchedEffect(Unit) { viewModel.refresh() }
    // What the last save, edit or delete said is about this visit: it does not outlive the screen.
    DisposableEffect(Unit) {
        onDispose {
            viewModel.clearWriteResult()
            viewModel.cancelEdit()
            viewModel.clearDeleteResult()
        }
    }
    val room by viewModel.room.collectAsState()
    // Asked for with no room yet too: whether the node makes copies is the same for every room.
    val pics = remember(room, pictures == null) { pictures?.invoke(room.orEmpty()) }
    val stands = pics?.stands.readOr(emptyMap())
    val copies = pics?.served.readOr(null) == true
    LaunchedEffect(pics) { pics?.ask() }
    val density = LocalDensity.current
    SideEffect { pics?.edge = with(density) { 380.dp.roundToPx() } }
    // A photo is drawn as one where a copy can come of it, from the room the pictures are asked of.
    val isPicture: (DriveEntry) -> Boolean = { e -> copies && e.isPhoto && e.roomId == room && stands[e.attestationId] != PictureStand.None }
    var whole by remember { mutableStateOf<String?>(null) }
    // The Files of "Just me" over the page, and the file they open with.
    var filesOpen by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf<DriveEntry?>(null) }
    val openIn: (DriveEntry?) -> Unit = { opening = it; filesOpen = true }
    // The edit is drawn only while the list holds its note (CSD-008: `has_rows and editing`).
    val editShown = editing?.takeIf { e -> (state as? NotesState.Listed)?.notes?.any { it.attestationId == e.attestationId } == true }

    Scaffold(
        topBar = {
            ScreenTopBar(
                title = { Text(localizedString("mobile.notes_title")) },
                actions = {
                    CirisTextButton(label = localizedString("mobile.files_refresh"), tag = NotesTags.REFRESH, onClick = { viewModel.refresh() })
                },
            )
        },
        containerColor = t.ground,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth().testable(NotesTags.LIST_STATE, notesListState(state))) {
                when (val s = state) {
                    NotesState.Loading -> StateBlock(ListState.Loading, tag = NotesTags.LOADING)
                    NotesState.Empty -> StateBlock(
                        ListState.Empty(localizedString("mobile.notes_empty"), glyph = GlyphName.NOTE),
                        tag = NotesTags.EMPTY,
                    )
                    is NotesState.Refused -> StateBlock(
                        ListState.Error(localizedString("mobile.notes_error_title"), body = refusalText(s.refusal)),
                        tag = NotesTags.ERROR,
                    )
                    // No answer, or a 404 with no reason: the node did not answer for
                    // the notes. Said as that, with the retry, and never as "no notes".
                    is NotesState.Failed -> StateBlock(
                        ListState.Error(
                            localizedString("mobile.notes_read_failed_title"),
                            body = localizedString("mobile.notes_read_failed_body"),
                            detail = s.message,
                        ),
                        tag = NotesTags.ERROR,
                        action = {
                            CirisTextButton(label = localizedString("mobile.common_retry"), tag = NotesTags.RETRY, onClick = { viewModel.refresh() })
                        },
                    )
                    is NotesState.Listed -> {
                    val shapes = s.files.map(isPicture)
                    val rows = remember(s, shapes) { noteRows(s.notes, s.files, isPicture) }
                    // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                    val list = rememberTestableLazyListState(name = "notes_list")
                    EndInSight(list, rows)
                    LazyColumn(
                        state = list,
                        modifier = Modifier.fillMaxSize().testable(NotesTags.LIST),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(rows, key = { it.key }) { row ->
                            if (row is NoteRow.Files) {
                                row.files.forEach { f -> key(f.attestationId) { LaunchedEffect(f.attestationId, pics) { if (f.isPhoto && f.roomId == room) pics?.bring(f.attestationId, f.mediaType, f.picture) } } }
                                FilesHere(row.files, isPicture(row.files.first()), stands, onWhole = { whole = it }, onFiles = openIn, onRemove = files?.let { it::askWithdraw })
                                return@items
                            }
                            val note = (row as NoteRow.Words).note
                            // A note is a signed row like any file, so it carries the same
                            // receipt and hamburger ItemRow gives a drive row (`btn_receipt_<id>`);
                            // its acts hold "Where is this file" (CSD-107).
                            val receipt = noteReceipt(
                                note,
                                acts = listOfNotNull(
                                    if (custody == null) null else {
                                        ReceiptAct(whereLabel, CustodyTags.whereAct(note.attestationId)) {
                                            receiptFor = null
                                            custody.open(CustodyTarget(note.attestationId, "self", null, noteName(note, noteLabel)))
                                        }
                                    },
                                    // Edit and Delete are the author's. Where the node does not list the
                                    // op for this viewer the act is drawn off, and the receipt says why.
                                    ReceiptAct(
                                        editLabel, NotesTags.editOpen(note.attestationId),
                                        unavailable = if (note.canEdit) null else opsReason,
                                    ) {
                                        receiptFor = null
                                        viewModel.startEdit(note)
                                    },
                                    ReceiptAct(
                                        deleteLabel, NotesTags.delete(note.attestationId),
                                        unavailable = if (note.canDelete) null else opsReason,
                                    ) {
                                        // One step: the pinned `chat:*` withdraw cell does not confirm.
                                        receiptFor = null
                                        viewModel.deleteNote(note)
                                    },
                                ),
                                by = localizedString("mobile.chat_you"),
                            )
                            CardShell(tag = NotesTags.row(note.attestationId)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        timeHere(note.assertedAt),
                                        style = CirisTheme.type.label, color = t.mute,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(
                                        onClick = { receiptNote = note; receiptFor = receipt },
                                        modifier = Modifier.size(32.dp).testableWithHandler("btn_receipt_${receipt.id}") { receiptNote = note; receiptFor = receipt },
                                    ) {
                                        Glyph(GlyphName.INFO, tint = t.mute, size = 18.dp, contentDescription = localizedString("mobile.call_path_details"))
                                    }
                                }
                                // A note this device cannot open is still a note that exists; say where it is.
                                if (note.body != null && note.byteState == ByteState.HERE) {
                                    Text(note.body, style = CirisTheme.type.body, color = t.ink, modifier = Modifier.testable(NotesTags.bytes(note.attestationId), note.body))
                                } else {
                                    val where = byteStateText(note.byteState)
                                    Text(where, style = CirisTheme.type.body, color = t.dim, modifier = Modifier.testable(NotesTags.bytes(note.attestationId), where))
                                }
                            }
                        }
                    }
                    }
                }
            }
            if ((state as? NotesState.Listed)?.filesUnread == true) {
                val said = localizedString("mobile.notes_files_unread")
                Text(said, style = CirisTheme.type.body, color = t.dim, modifier = Modifier.padding(horizontal = 16.dp).testable(NotesTags.FILES_UNREAD, said))
            }
            // What the last Delete left: deleted, refused by its id, or not known. Three lines, three tags.
            when (val d = deleteResult) {
                NoteDelete.None -> Unit
                NoteDelete.Deleted -> SaveLine(
                    localizedString("mobile.notes_delete_done"), NotesTags.DELETE_DONE, viewModel::clearDeleteResult,
                    dismissTag = NotesTags.DELETE_DISMISS, danger = false,
                )
                is NoteDelete.Refused -> SaveLine(
                    refusalText(d.refusal), NotesTags.DELETE_REFUSAL, viewModel::clearDeleteResult,
                    dismissTag = NotesTags.DELETE_DISMISS,
                )
                NoteDelete.NotKnown -> SaveLine(
                    localizedString("mobile.notes_delete_not_known"), NotesTags.DELETE_NOT_KNOWN, viewModel::clearDeleteResult,
                    dismissTag = NotesTags.DELETE_DISMISS,
                )
            }
            // What the last Save changes left. A refusal and no answer are two lines with two tags.
            when (val r = editResult) {
                NoteEdit.None -> Unit
                is NoteEdit.Refused -> SaveLine(
                    refusalText(r.refusal), NotesTags.EDIT_REFUSAL, viewModel::clearEditResult,
                    dismissTag = NotesTags.EDIT_DISMISS,
                )
                NoteEdit.NotKnown -> SaveLine(
                    localizedString("mobile.notes_edit_not_known"), NotesTags.EDIT_NOT_KNOWN, viewModel::clearEditResult,
                    dismissTag = NotesTags.EDIT_DISMISS,
                )
            }
            // The edit of one note: its own field, apart from the new-note field below it.
            editShown?.let { e ->
                if (e.text.isBlank()) {
                    val why = localizedString("mobile.notes_save_reason")
                    Text(why, style = CirisTheme.type.body, color = t.dim,
                        modifier = Modifier.padding(horizontal = 16.dp).testable(NotesTags.EDIT_SAVE_REASON, why))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CirisTextField(
                        tag = NotesTags.EDIT_INPUT,
                        value = e.text,
                        onValueChange = viewModel::setEditText,
                        placeholder = localizedString("mobile.notes_edit_placeholder"),
                        singleLine = false,
                        modifier = Modifier.weight(1f),
                    )
                    CirisButton(
                        label = localizedString("mobile.notes_edit_save"),
                        tag = NotesTags.EDIT_SAVE,
                        enabled = e.text.isNotBlank() && !changing,
                        // Nothing is sent here: the sheet stands in front of the write.
                        onClick = { confirmingEdit = true },
                    )
                    CirisTextButton(
                        label = localizedString("mobile.notes_edit_cancel"),
                        tag = NotesTags.EDIT_CANCEL,
                        onClick = { confirmingEdit = false; viewModel.cancelEdit() },
                    )
                }
            }
            // A refused save and a save with no answer are two outcomes with two
            // tags. Both keep the draft as typed, and both can be closed.
            when (val w = writeResult) {
                NoteWrite.None -> Unit
                is NoteWrite.Refused -> SaveLine(refusalText(w.refusal), NotesTags.WRITE_ERROR, viewModel::clearWriteResult)
                NoteWrite.NotKnown -> SaveLine(localizedString("mobile.notes_save_not_known"), NotesTags.WRITE_NOT_KNOWN, viewModel::clearWriteResult)
            }
            // The chat's own field, with its paperclip and the photos chosen over it (CSD-091 section 2.6).
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                val toSend = viewModel.photosToSend.takeIf { pictures != null }
                toSend?.let { ChatPhotosStrip(it, open = true) }
                val pickPhotos = photoPick(toSend, copies)
                ChatField(
                    draft = draft, hint = localizedString("mobile.notes_placeholder"), canSend = draft.isNotBlank() && !writing,
                    off = if (writing) localizedString("mobile.chat_sending") else null,
                    onDraft = { draft = it }, sendSays = localizedString("mobile.notes_save"),
                    // The draft is blanked only when the node says the note was saved.
                    onSend = { viewModel.write(draft) { draft = "" } },
                    attachSays = if (files != null) localizedString("mobile.chat_attach") else null,
                    onAttach = { openIn(null) },
                    sends = !photosWait(toSend),
                    onPhoto = pickPhotos,
                    tags = NOTES_FIELD,
                )
            }
        }
    }
    val photosHere = (state as? NotesState.Listed)?.files.orEmpty().filter(isPicture).sortedBy { it.assertedAt }
        .map { ViewedPhoto(it.attestationId, it.filename.orEmpty()) }
    whole?.takeIf { id -> photosHere.any { it.id == id } }?.let { id ->
        val seen = photosHere.filter { it.id == id || stands[it.id] is PictureStand.Here || stands[it.id] is PictureStand.Coming }
        pics?.let { ChatPhotoViewer(it, seen, id, onOpen = { p -> whole = p }, onClose = { whole = null }) }
    }
    // While the list is read again its photos are not gone.
    LaunchedEffect(pics, photosHere, state) {
        if (state == NotesState.Loading) return@LaunchedEffect
        pics?.only(((state as? NotesState.Listed)?.files.orEmpty().filter { it.isPhoto }).map { it.attestationId }.toSet())
        if (photosHere.none { it.id == whole }) whole = null
    }
    files?.let { vm ->
        // Not a sheet: the Files page opens its own, and one inside another froze the desktop window (2026-11-27).
        if (filesOpen) {
            LaunchedEffect(opening) { opening?.let(vm::openFile) }
            RoomPanel(onDismiss = { filesOpen = false; opening = null; viewModel.fileChanged() }, tag = NotesTags.FILES_CLOSE) {
                Box(Modifier.fillMaxWidth().height(560.dp).testable(NotesTags.FILES_PANEL)) { FilesScreen(viewModel = vm, custody = custody, fileViewInline = true) }
            }
        } else {
            val act by vm.act.collectAsState()
            val asked by vm.withdrawAsk.collectAsState()
            FileActDialogs(vm, act, asked)
            LaunchedEffect(act) { if (act is FileActState.Done || act is FileActState.Unknown) viewModel.fileChanged() }
        }
    }
    receiptFor?.let { r ->
        val of = receiptNote?.takeIf { it.attestationId == r.id }
        ReceiptSheet(
            receipt = r,
            title = of?.let { noteName(it, localizedString("nav.surface.notes")) } ?: localizedString("nav.surface.notes"),
            onDismiss = { receiptFor = null },
            support = listOf("attestation_id" to r.id),
            // Why Edit and Delete are off, said without a press.
            aboutActs = if (of == null || (of.canEdit && of.canDelete)) null else ({
                Text(opsReason, style = CirisTheme.type.label, color = t.mute,
                    modifier = Modifier.testable(NotesTags.opsReason(of.attestationId), opsReason))
            }),
        )
    }
    // The sheet in front of Save changes: the new words, who can read them, who signs.
    if (confirmingEdit && editShown != null) {
        ConfirmSheet(
            title = localizedString("mobile.notes_edit_confirm_title"),
            facts = listOf(
                ConfirmFact(localizedString("mobile.notes_edit_fact_words"), editShown.text.trim()),
                ConfirmFact(localizedString("mobile.notes_edit_fact_readers"), localizedString("mobile.notes_edit_readers_value")),
                ConfirmFact(localizedString("mobile.notes_edit_fact_signs"), localizedString("mobile.notes_edit_signs_value")),
            ),
            confirmLabel = localizedString("mobile.notes_edit_save"),
            onConfirm = { confirmingEdit = false; viewModel.saveEdit() },
            onDismiss = { confirmingEdit = false },
            tagPrefix = NotesTags.EDIT_SHEET,
        )
    }
    custody?.let { FileCustodyHost(it) }
}

private val NOTES_FIELD = FieldTags(NotesTags.INPUT, NotesTags.SAVE, NotesTags.ATTACH, NotesTags.PHOTO, NotesTags.FILE, NotesTags.SAVE_REASON, NotesTags.SAVE_REASON)

/** The page opens at its end, where the last note stands, and what is added comes into sight. Whoever reads further up stays there when the field grows. */
@Composable
private fun EndInSight(list: LazyListState, rows: List<NoteRow>) {
    val end by rememberUpdatedState(rows.lastIndex)
    var atEnd by remember { mutableStateOf(true) }
    LaunchedEffect(rows.lastOrNull()?.key) { if (end >= 0) { list.scrollToItem(end); atEnd = true } }
    LaunchedEffect(list) { snapshotFlow { list.isScrollInProgress }.collect { going -> if (!going) atEnd = !list.canScrollForward } }
    LaunchedEffect(list) { snapshotFlow { list.layoutInfo.viewportSize.height }.collect { high -> if (high > 0 && atEnd && end >= 0) list.scrollToItem(end) } }
    // A photo above gets its place once its size is known, and pushes the end out of sight.
    LaunchedEffect(list) { snapshotFlow { list.canScrollForward }.collect { more -> if (more && atEnd && !list.isScrollInProgress && end >= 0) list.scrollToItem(end) } }
}

/** One file, or the photos put in together, in its place among the notes: when, what it is, and a menu with all that can be done. */
@Composable
private fun FilesHere(
    of: List<DriveEntry>, pictures: Boolean, stands: Map<String, PictureStand>,
    onWhole: (String) -> Unit, onFiles: (DriveEntry?) -> Unit, onRemove: ((DriveEntry) -> Unit)?,
) {
    val t = CirisTheme.tokens
    val openSays = localizedString("mobile.files_open")
    val moreSays = localizedString("mobile.chat_photo_more")
    val removeSays = localizedString("mobile.common_remove")
    val menuSays = localizedString("mobile.call_path_details")
    val photo = localizedString("mobile.chat_photo")
    fun acts(e: DriveEntry) = buildList {
        val id = e.attestationId
        if (!pictures) add(MessageAct(NotesTags.fileShow(id), openSays) { onFiles(e) })
        else if (stands[id] is PictureStand.Here) add(MessageAct(NotesTags.fileShow(id), openSays) { onWhole(id) })
        add(MessageAct(NotesTags.fileMore(id), moreSays) { onFiles(e) })
        onRemove?.let { add(MessageAct(NotesTags.fileRemove(id), removeSays, danger = true) { it(e) }) }
    }
    val first = of.first()
    CardShell(tag = NotesTags.fileRow(first.attestationId)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(timeHere(first.assertedAt), style = CirisTheme.type.label, color = t.mute, modifier = Modifier.weight(1f))
            // Of a block each photo has its own menu, by a long press or a right click; the sign opens them all in Files.
            var open by remember(first.attestationId) { mutableStateOf(false) }
            val press = { if (of.size > 1) onFiles(null) else open = true }
            Box {
                IconButton(onClick = press, modifier = Modifier.size(32.dp).testableWithHandler(NotesTags.fileMenu(first.attestationId)) { press() }) {
                    Glyph(GlyphName.INFO, tint = t.mute, size = 18.dp, contentDescription = menuSays)
                }
                MessageMenu(open, { open = false }, acts(first))
            }
        }
        if (pictures) {
            PhotosHere(of.map { e ->
                val id = e.attestationId
                val name = e.filename?.takeIf { it.isNotBlank() } ?: photo
                BlockLook(id, pictureLook(stands[id] ?: PictureStand.Coming(e.picture?.ratio), name) ?: PictureLook(name, 1f, null), acts(e)) { onWhole(id) }
            }, menuSays)
        } else {
            val name = driveEntryTitle(first)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = CirisTheme.type.body, color = t.ink)
                    val where = byteStateText(first.byteState)
                    Text(where, style = CirisTheme.type.label, color = t.dim, modifier = Modifier.testable(NotesTags.fileBytes(first.attestationId), where))
                }
                CirisTextButton(label = openSays, tag = NotesTags.fileOpen(first.attestationId), onClick = { onFiles(first) })
            }
        }
    }
}

/** The state the notes are in, as CSD-008 names it (`list`). */
private fun notesListState(state: NotesState): String = when (state) {
    NotesState.Loading -> "loading"
    is NotesState.Failed -> "error"
    is NotesState.Refused -> "refused"
    NotesState.Empty -> "empty"
    is NotesState.Listed -> "populated"
}

/** The line a save leaves beside the field: its words (readable by automation) and its Close. */
@Composable
private fun SaveLine(
    words: String,
    tag: String,
    onClose: () -> Unit,
    dismissTag: String = NotesTags.WRITE_DISMISS,
    danger: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            words, style = CirisTheme.type.body,
            color = if (danger) CirisTheme.tokens.danger else CirisTheme.tokens.ink,
            modifier = Modifier.weight(1f).testable(tag, words),
        )
        CirisTextButton(label = localizedString("common_close"), tag = dismissTag, onClick = onClose)
    }
}

/**
 * A note's receipt: what `GET /v1/notes` carries (who wrote it, the row's
 * `cohort_scope` and its `dimension`, each as the node sent it) and what it does
 * not, said as not sent. The scope is never the client's: it drew `self` once,
 * while v0.7.5 sends `community` for the self room (CIRISClient#605, item 3).
 */
internal fun noteReceipt(note: Note, acts: List<ReceiptAct>, by: String? = null): Receipt = Receipt(
    id = note.attestationId,
    subject = Fact.NotSent,
    attester = note.authorKeyId.takeIf { it.isNotBlank() }?.let { Fact.Wire(it, says = by) } ?: Fact.Missing,
    scope = note.cohortScope?.let { Fact.Wire(it) } ?: Fact.NotSent,
    dimension = Dim.chat,
    dimensionValue = note.dimension?.let { Fact.Wire(it) } ?: Fact.NotSent,
    rule = Fact.NotSent,
    acts = acts,
)

/** What the custody card calls a note: its first line when this device can read it, else "Notes to self". */
internal fun noteName(note: Note, fallback: String): String =
    note.body?.lineSequence()?.firstOrNull()?.trim()?.take(60)?.takeIf { it.isNotEmpty() } ?: fallback
