package ai.ciris.mobile.shared.ui.screens.files

import ai.ciris.mobile.shared.ui.primitives.readOr
import ai.ciris.mobile.shared.ceg.PersonNames
import ai.ciris.mobile.shared.ceg.formatDate
import ai.ciris.mobile.shared.ceg.messageTime
import ai.ciris.mobile.shared.ceg.unnamedPersonTitle
import ai.ciris.mobile.shared.models.federation.CommunityRoom
import ai.ciris.mobile.shared.viewmodels.groupName
import kotlinx.datetime.Instant
import ai.ciris.mobile.shared.platform.testableVerticalScroll
import ai.ciris.mobile.shared.platform.rememberTestableLazyListState
import ai.ciris.mobile.shared.ui.primitives.FieldRow
import ai.ciris.mobile.shared.viewmodels.FileActState
import ai.ciris.mobile.shared.viewmodels.FileDetailsState
import ai.ciris.mobile.shared.viewmodels.FileHoldersState
import ai.ciris.mobile.shared.models.drive.CustodySummary
import ai.ciris.mobile.shared.models.drive.HoldersLine
import ai.ciris.mobile.shared.models.drive.holdersLine
import ai.ciris.mobile.shared.api.NodeRefusal
import ai.ciris.mobile.shared.ceg.Dim
import ai.ciris.mobile.shared.ceg.shortKey
import ai.ciris.mobile.shared.localization.localizedString
import ai.ciris.mobile.shared.models.drive.ByteState
import ai.ciris.mobile.shared.models.drive.DigestCheck
import ai.ciris.mobile.shared.models.drive.DriveEntry
import ai.ciris.mobile.shared.models.drive.MediaPolicy
import ai.ciris.mobile.shared.models.drive.PolicySource
import ai.ciris.mobile.shared.models.drive.mayNotOpenOnOtherDevices
import ai.ciris.mobile.shared.models.drive.RenderTier
import ai.ciris.mobile.shared.models.federation.FamilyDto
import ai.ciris.mobile.shared.platform.FilePickerDialog
import ai.ciris.mobile.shared.platform.saveFileCopy
import ai.ciris.mobile.shared.platform.testable
import ai.ciris.mobile.shared.platform.testableClickable
import ai.ciris.mobile.shared.ui.glyphs.GlyphName
import ai.ciris.mobile.shared.ui.primitives.CardShell
import ai.ciris.mobile.shared.ui.primitives.CirisButton
import ai.ciris.mobile.shared.ui.primitives.CirisTextButton
import ai.ciris.mobile.shared.ui.primitives.Fact
import ai.ciris.mobile.shared.ui.primitives.ItemRow
import ai.ciris.mobile.shared.ui.primitives.RowFlag
import ai.ciris.mobile.shared.ui.primitives.ListState
import ai.ciris.mobile.shared.ui.primitives.OffReason
import ai.ciris.mobile.shared.ui.primitives.Receipt
import ai.ciris.mobile.shared.ui.primitives.ReceiptAct
import ai.ciris.mobile.shared.ui.primitives.ReceiptSheet
import ai.ciris.mobile.shared.ui.primitives.StateBlock
import ai.ciris.mobile.shared.ui.primitives.pathInWords
import ai.ciris.mobile.shared.ui.screens.ReadFailure
import ai.ciris.mobile.shared.ui.screens.ReadFailureBlock
import ai.ciris.mobile.shared.models.chat.canReveal
import ai.ciris.mobile.shared.models.chat.heldWords
import ai.ciris.mobile.shared.ui.screens.RevealConfirm
import ai.ciris.mobile.shared.ui.screens.fileOpens
import ai.ciris.mobile.shared.ui.shell.ScreenTopBar
import ai.ciris.mobile.shared.ui.theme.Tone
import ai.ciris.mobile.shared.ui.theme.CirisTheme
import ai.ciris.mobile.shared.viewmodels.AddState
import ai.ciris.mobile.shared.viewmodels.ContentsAfterWithdraw
import ai.ciris.mobile.shared.viewmodels.CustodyTarget
import ai.ciris.mobile.shared.viewmodels.FileAdd
import ai.ciris.mobile.shared.viewmodels.FileCustodyViewModel
import ai.ciris.mobile.shared.viewmodels.FilesCohort
import ai.ciris.mobile.shared.viewmodels.FilesState
import ai.ciris.mobile.shared.viewmodels.FilesViewModel
import ai.ciris.mobile.shared.viewmodels.HouseholdsLoad
import ai.ciris.mobile.shared.viewmodels.HouseholdsViewModel
import ai.ciris.mobile.shared.viewmodels.OpenState
import ai.ciris.mobile.shared.viewmodels.WithdrawAsk
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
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

/** Tags the gates and the atlas drive. Stable: CSD-007 names them. */
object FilesTags {
    // The state blocks of CSD-007: one tag each, whose text is the state's name and nothing else.
    const val HOUSEHOLD_STATE = "state_files_household"
    const val LIST_STATE = "state_files_list"
    const val FILE_STATE = "state_files_file"
    const val DETAILS_STATE = "state_files_details"
    const val HOLDERS_STATE = "state_files_holders"

    const val LIST = "files_list"
    const val PICK_HINT = "files_pick_hint"
    const val EMPTY = "files_empty"
    const val LOADING = "files_loading"
    const val ERROR = "files_error"
    /** Ask the listing again, drawn in the error state of a read that failed. */
    const val RETRY = "btn_files_list_retry"
    const val ADD = "btn_files_add"
    const val REFRESH = "btn_files_refresh"
    const val ADD_STATUS = "files_add_status"
    // What the add's one line says (CSD-007): going up, with this device's own count; added; added and reached nobody; not added, or not known.
    const val UPLOADING = "txt_files_uploading"
    const val SENT = "stat_files_sent"
    const val WRITTEN = "txt_files_written"
    const val WRITTEN_NOBODY = "txt_files_written_nobody"
    const val ADD_REFUSAL = "txt_files_add_refusal"
    const val ADD_STOPPED = "txt_files_add_stopped"
    const val ADD_CANCEL = "btn_files_add_cancel"
    const val ADD_CLOSE = "btn_files_add_status_close"
    // What a withdraw does with the file's contents, in its sheet, before the press; and what it leaves alone.
    const val WITHDRAW_CONTENTS = "txt_files_withdraw_contents"
    /** Of the person's own: it stands in Notes to self and in Files, and goes from both. */
    const val REMOVE_BOTH = "txt_files_remove_both"
    const val WITHDRAW_OWN_COPY = "txt_files_withdraw_own_copy"
    const val WITHDRAW_CONFIRM = "btn_file_withdraw_confirm"
    const val SHEET = "sheet_file"
    const val SAVE_COPY = "btn_file_save_copy"
    const val CLOSE = "btn_file_close"

    // Family: which household's room the tab lists, and the three honest zeroes.
    const val HOUSEHOLD = "files_household"
    const val NO_HOUSEHOLD = "files_no_household"
    const val HOUSEHOLDS_PREFIX = "files_households"

    // The opened file: the digest check (CC 5.3.2.5) and the policy in force.
    const val UNREADABLE = "file_unreadable"
    const val DIGEST_VERIFIED = "file_digest_verified"
    const val DIGEST_NOT_SENT = "file_digest_not_sent"
    const val POLICY_BUILTIN = "file_policy_builtin"
    /** The node answered no, by its reason id, or the file is held behind a moderator's notice (CSD-007 `file`, refused). */
    const val FILE_REFUSED = "state_files_file__refused"
    /** Nothing readable arrived for the file: a read that failed, never a refusal. */
    const val NOT_OPENED = "file_not_opened"
    const val AWAITING_KEY = "file_awaiting_key"
    const val CHECK_AGAIN = "btn_file_check_again"
    fun row(attestationId: String) = "files_row_$attestationId"
    fun blocked(attestationId: String) = "txt_files_blocked.$attestationId"
    fun blockedShow(attestationId: String) = "btn_files_blocked_show.$attestationId"
    /** Where a file's bytes are, the second line of its row. */
    fun bytes(attestationId: String) = "txt_files_bytes.$attestationId"

    // The open receipt's details (CSD-007 `details`): one state at a time, from `GET /v1/files/{id}/meta`.
    const val DETAILS_LOADING = "state_files_details__loading"
    const val DETAILS_ERROR = "state_files_details__error"
    const val DETAILS_REFUSED = "state_files_details__refused"
    const val DETAILS_POPULATED = "state_files_details__populated"
    /** Whom the open file is shared with. */
    const val DETAILS_STATUS = "txt_files_details_status"
    const val DETAILS_RETRY = "btn_files_details_retry"

    // The open receipt's "Where the bytes are" (CSD-007 `holders`): one state at a time, from `GET /v1/files/{id}/custody`.
    const val HOLDERS_LOADING = "state_files_holders__loading"
    const val HOLDERS_ERROR = "state_files_holders__error"
    const val HOLDERS_REFUSED = "state_files_holders__refused"
    const val HOLDERS_POPULATED = "state_files_holders__populated"
    const val HOLDERS_RETRY = "btn_files_holders_retry"
    /** The one line that says renaming, moving and replacing are not available, in each file's receipt. */
    /** "This file may not open on other devices yet.", under a file's row. */
    fun otherDevices(attestationId: String) = "txt_files_other_devices.$attestationId"
    /** The same line, under the add's result. */
    const val ADD_OTHER_DEVICES = "txt_files_add_other_devices"
    fun revisionUnavailable(attestationId: String) = "txt_files_revision_unavailable.$attestationId"
    fun withheld(attestationId: String) = "files_withheld_$attestationId"
    /** Which groups' files didn't come with the list. */
    /** Groups below the listed files haven't answered yet. */
    const val GROUPS_MORE = "txt_files_groups_more"
    const val GROUPS_UNREAD = "txt_files_groups_unread"
    fun room(roomId: String) = "files_room_$roomId"
    fun pickRoom(roomId: String) = "btn_files_room_$roomId"
}

/** The glyph for a file's kind, from the 71. Never a colour alone: the kind is also in the row's words. */
internal fun fileGlyph(mediaType: String?): GlyphName = when {
    mediaType == null -> GlyphName.FILE
    mediaType.startsWith("image/") -> GlyphName.PHOTO
    mediaType.startsWith("video/") -> GlyphName.VIDEO_FILE
    mediaType.startsWith("audio/") -> GlyphName.AUDIO_FILE
    mediaType.startsWith("text/") -> GlyphName.NOTE
    else -> GlyphName.FILE
}

/** Where the bytes are, in words. The second line of every row, so no state rests on colour. */
@Composable
internal fun byteStateText(state: ByteState): String = when (state) {
    ByteState.HERE -> localizedString("mobile.files_bytes_here")
    ByteState.NOT_FETCHED -> localizedString("mobile.files_bytes_not_fetched")
    ByteState.NOT_GRANTED -> localizedString("mobile.files_bytes_not_granted")
    ByteState.AWAITING_KEY -> localizedString("mobile.files_bytes_awaiting_key")
    ByteState.UNREADABLE -> localizedString("mobile.files_bytes_unreadable")
    ByteState.UNOPENED -> localizedString("mobile.files_bytes_unopened")
}

/** Chat ids the Files routes can answer, and the file-specific sentence each one takes here. */
private val FILE_REFUSAL_WORDS = mapOf(
    "chat.message_not_found" to "files.row_not_found",
    "chat.not_the_author" to "files.not_the_author",
    "chat.store_unavailable" to "files.store_unavailable",
    "chat.write_failed" to "files.write_failed",
)

/** A refusal in the reader's language. The chat ids' English talks about a message; on this screen they are about a file. */
@Composable
internal fun refusalText(refusal: NodeRefusal): String =
    ai.ciris.mobile.shared.ui.components.refusalSentence(refusal.reasonId?.let { FILE_REFUSAL_WORDS[it] ?: it }, refusal.detail)

/**
 * A drive row's receipt, fact by fact (CSD-007 section 3.3):
 *
 * - who sent it: the row's `author`, off the wire; a row with none says so, never a blank;
 * - who can see it: the cohort the row was listed from;
 * - what it is: the dimension the route fixes for every row it serves (0.6: `file:v1`), drawn
 *   as fixed by the rule, because the row carries no `dimension` member;
 * - who it is about and the rule it follows: no file row carries `subject_key_ids` or a consent
 *   scope on any node, so both say "This was not provided." and nothing is guessed;
 * - where the bytes are: not this function's. The screen reads it when the receipt opens
 *   ([ai.ciris.mobile.shared.viewmodels.FileHoldersState]) and draws it in the sheet's holders slot.
 */
internal fun fileReceipt(entry: DriveEntry, acts: List<ReceiptAct>, addedBy: String? = null): Receipt = Receipt(
    id = entry.attestationId,
    subject = Fact.NotSent,
    attester = entry.authorKeyId.takeIf { it.isNotBlank() }?.let { Fact.Wire(it, says = addedBy) } ?: Fact.Missing,
    scope = Fact.Wire(entry.cohort),
    dimension = Dim.fileVersion,
    dimensionValue = entry.rowDimension?.let { Fact.ByRule(it, ai.ciris.mobile.shared.models.drive.V62FileRow.ROW_DIMENSION_CC) } ?: Fact.NotSent,
    rule = Fact.NotSent,
    acts = acts,
)

/**
 * FILES HOLDS FILES (B3). One circle's files from the drive plane, each row
 * honest about where its bytes are: here, on another device, or on no device
 * that this one holds a grant for.
 *
 * A FAMILY tab lists the room of the household picked in the Family hub's
 * switcher ([households], one view model shared with CSD-100/101), so the
 * household you chose there is the one whose files you see here. Three
 * honest zeroes, kept apart: no household picked, a household with no files,
 * and a household read that failed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    viewModel: FilesViewModel,
    households: HouseholdsViewModel? = null,
    /** The one "Where is this file" card (CSD-107); null leaves the item out of the menu. */
    custody: FileCustodyViewModel? = null,
    /**
     * A room moderator's acts on a file's AUTHOR (CSD-065): moderation events
     * and flags are on keys. Null outside a room. [FileModeration.isModerator]
     * false leaves the acts visible and unavailable, with the reason.
     */
    moderation: FileModeration? = null,
    /** This device refuses whoever added the file (CSD-152): a line stands in its place, and each can be shown. */
    fromBlocked: (DriveEntry) -> Boolean = { false },
    /** Set while choosing a file for a chat message: a row then picks instead of opening. */
    onPick: ((DriveEntry) -> Unit)? = null,
    /**
     * Show an opened file in place of the list, not as its own sheet. A room's files
     * panel sets it (2026-11-27): there the file view's sheet opened and was never
     * drawn, and as the top layer it took every click until Esc closed it.
     */
    fileViewInline: Boolean = false,
) {
    val t = CirisTheme.tokens
    val state by viewModel.state.collectAsState()
    val open by viewModel.open.collectAsState()
    val adds by viewModel.adds.collectAsState()
    val policy by viewModel.policy.collectAsState()
    val groups by viewModel.groups.collectAsState()
    val unread by viewModel.unreadGroups.collectAsState()
    val more by viewModel.moreGroups.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var choosingRoomFor by remember { mutableStateOf<ai.ciris.mobile.shared.platform.PickedFileStream?>(null) }
    var receiptFor by remember { mutableStateOf<Receipt?>(null) }
    val actState by viewModel.act.collectAsState()
    val withdrawAsk by viewModel.withdrawAsk.collectAsState()
    val details by viewModel.details.collectAsState()
    val holders by viewModel.holders.collectAsState()
    // A receipt opening asks for that file's details and who holds it; closing it (its Close, or an act that takes over)
    // lets them go. The view model lets them go too when it reads the list again, and the receipt goes with them: it is
    // drawn over the rows of a list, never over a list that is being read.
    val openReceipt: (Receipt) -> Unit = { receiptFor = it; viewModel.openDetails(it.id) }
    val closeReceipt: () -> Unit = { receiptFor = null; viewModel.closeDetails() }
    var revealing by remember { mutableStateOf<DriveEntry?>(null) }
    // The files of blocked people that were shown on this page.
    var shownAnyway by remember { mutableStateOf(setOf<String>()) }
    // A flag awaiting its confirm: (file, class); an appeal: (file, grounds); a ruling: (file, outcome).
    var flagging by remember { mutableStateOf<Pair<DriveEntry, String>?>(null) }
    var appealing by remember { mutableStateOf<Pair<DriveEntry, String>?>(null) }
    var ruling by remember { mutableStateOf<Pair<DriveEntry, String>?>(null) }

    // Which household, for a family tab: the one the hub's switcher picked.
    val family = viewModel.cohort == FilesCohort.FAMILY
    val householdsLoad: HouseholdsLoad? = households?.load.readOr(null).takeIf { family }
    val selectedHouseholdId: String? = households?.selectedId.readOr(null).takeIf { family }
    val household: FamilyDto? = (householdsLoad as? HouseholdsLoad.Loaded)?.families?.let { fs ->
        fs.firstOrNull { it.familyId == selectedHouseholdId } ?: fs.firstOrNull()
    }
    if (family) {
        LaunchedEffect(households?.edition()) { if (households?.load?.value is HouseholdsLoad.Loading) households.load() }
        LaunchedEffect(household?.familyId) { viewModel.refresh(household?.familyId) }
    } else {
        LaunchedEffect(Unit) { viewModel.refresh() }
    }
    // Above the return below: a file that opens inline is on this visit.
    DisposableEffect(viewModel) { onDispose { viewModel.leave() } }

    if (fileViewInline && open !is OpenState.Closed) {
        androidx.compose.foundation.layout.Box(Modifier.testable(FilesTags.SHEET)) {
            FileView(open, policy, onClose = { viewModel.closeFile() }, onCheckAgain = { viewModel.openFile(it) })
        }
        return
    }

    // What a picked file does: the platform picker feeds it, and so does a file
    // test automation armed for the add (CIRISClient#395), so both reach the
    // node by the same write.
    val onPicked: (ai.ciris.mobile.shared.platform.PickedFileStream) -> Unit = { picked ->
        picking = false
        when {
            viewModel.room != null -> viewModel.addStream(picked, viewModel.room)
            viewModel.cohort == FilesCohort.SELF -> viewModel.addStream(picked)
            viewModel.cohort == FilesCohort.FAMILY -> viewModel.addStream(picked, household?.familyId)
            // Asked for one group too: a file in a group can't be taken back for certain, so its name is read before it goes.
            else -> choosingRoomFor = picked
        }
    }

    // Streamed, any size: the node refuses what it will not take, by name.
    ai.ciris.mobile.shared.platform.StreamedFilePickerDialog(
        show = picking,
        onPicked = onPicked,
        onDismiss = { picking = false },
    )

    Scaffold(
        topBar = {
            // One title (CSD-149 section 2.1, 1): the shell's bar says "Files", so only a room's panel publishes its own.
            val titleSlot = if (viewModel.room == null) null else ai.ciris.mobile.shared.ui.shell.LocalShellCardTitle.current
            androidx.compose.runtime.CompositionLocalProvider(ai.ciris.mobile.shared.ui.shell.LocalShellCardTitle provides titleSlot) { ScreenTopBar(
                title = { Text(localizedString(if (viewModel.room != null) "mobile.files_room_title" else "mobile.files_title")) },
                actions = {
                    CirisTextButton(
                        label = localizedString("mobile.files_refresh"),
                        tag = FilesTags.REFRESH,
                        // A household's list is asked for by its household, as the page's first read asks for it.
                        onClick = { if (family) households?.load(); viewModel.refresh(household?.familyId) },
                    )
                    // A community file needs a room; with none there is
                    // nowhere to put it, and the button says so by being absent
                    // while the empty state explains why.
                    val canAdd = when (viewModel.cohort) {
                        FilesCohort.SELF -> true
                        FilesCohort.FAMILY -> household != null
                        FilesCohort.COMMUNITY -> viewModel.room != null || groups.isNotEmpty()
                    }
                    if (canAdd) {
                        CirisTextButton(
                            label = localizedString("mobile.files_add"),
                            tag = FilesTags.ADD,
                            // A file armed by `/inject-file` (target files) stands
                            // in for the picker on this one press; otherwise the
                            // picker opens. Only a test-mode server ever arms one.
                            onClick = {
                                val armed = if (ai.ciris.mobile.shared.platform.TestAutomation.isEnabled()) {
                                    ai.ciris.mobile.shared.testing.TestAutomationState.takeArmedDriveFile()
                                } else null
                                viewModel.clearEndedAdds()
                                if (armed != null) onPicked(armed) else picking = true
                            },
                        )
                    }
                },
            ) }
        },
        containerColor = t.ground,
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .then(if (family) Modifier.testable(FilesTags.HOUSEHOLD_STATE, filesHouseholdState(householdsLoad, household)) else Modifier),
        ) {
            // The add pressed last stands first. Several scroll in a box of their own, so the list under them stays in sight.
            if (adds.isNotEmpty()) Column(Modifier.fillMaxWidth().heightIn(max = 240.dp).testableVerticalScroll(name = "files_adds")) {
                for (add in adds.asReversed()) {
                    AddStatus(
                        add, newest = add === adds.last(), policy = policy.policy,
                        onDismiss = { viewModel.dismissAdd(add.id) }, onCancel = { viewModel.cancelAdd(add.id) },
                    )
                }
            }
            if (onPick != null) {
                Text(
                    localizedString("mobile.files_pick_hint"),
                    style = CirisTheme.type.label, color = t.mute,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testable(FilesTags.PICK_HINT),
                )
            }
            if (household != null) {
                Text(
                    localizedString("mobile.files_household", "name", household.name.ifBlank { shortKey(household.familyId) }),
                    style = CirisTheme.type.label, color = t.mute,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testable(FilesTags.HOUSEHOLD),
                )
            }
            Box(
                // The list's own state, where there is a room to list.
                modifier = Modifier.fillMaxSize()
                    .then(if (!family || household != null) Modifier.testable(FilesTags.LIST_STATE, filesListState(state)) else Modifier),
            ) {
                // A family tab's first question is the household read, and its
                // failure is the households' failure, not "no files".
                val householdsFailed = householdsLoad as? HouseholdsLoad.Failed
                if (family && householdsFailed != null) {
                    ReadFailureBlock(householdsWhy(householdsFailed), tagPrefix = FilesTags.HOUSEHOLDS_PREFIX, refusedTag = "state_files_household__refused")
                    return@Box
                }
                if (family && householdsLoad is HouseholdsLoad.Loading) {
                    StateBlock(ListState.Loading, tag = FilesTags.LOADING)
                    return@Box
                }
                when (val s = state) {
                    FilesState.Loading -> StateBlock(ListState.Loading, tag = FilesTags.LOADING)
                    FilesState.NoRoom -> StateBlock(
                        ListState.Empty(
                            localizedString(
                                if ((householdsLoad as? HouseholdsLoad.Loaded)?.families.isNullOrEmpty()) "mobile.files_no_household_yet"
                                else "mobile.files_no_household",
                            ),
                            glyph = GlyphName.HOME,
                        ),
                        tag = FilesTags.NO_HOUSEHOLD,
                    )
                    FilesState.Empty -> StateBlock(
                        ListState.Empty(
                            localizedString(
                                when (viewModel.cohort) {
                                    FilesCohort.SELF -> "mobile.files_empty_self"
                                    FilesCohort.FAMILY -> "mobile.files_empty_family"
                                    FilesCohort.COMMUNITY -> "mobile.files_empty_community"
                                },
                            ),
                            glyph = GlyphName.FILE,
                        ),
                        tag = FilesTags.EMPTY,
                    )
                    is FilesState.Refused -> StateBlock(
                        ListState.Error(localizedString("mobile.files_error_title"), body = refusalText(s.refusal)),
                        tag = FilesTags.ERROR,
                    )
                    // No answer, or a 404 with no reason: the node did not answer for
                    // the files. Said as that, with the retry, and never as "no files".
                    is FilesState.Failed -> StateBlock(
                        ListState.Error(
                            localizedString("mobile.files_read_failed_title"),
                            body = localizedString("mobile.files_read_failed_body"),
                            detail = s.message,
                        ),
                        tag = FilesTags.ERROR,
                        action = {
                            CirisTextButton(label = localizedString("mobile.common_retry"), tag = FilesTags.RETRY, onClick = { viewModel.refresh(household?.familyId) })
                        },
                    )
                    is FilesState.Listed -> LazyColumn(
                        // Drivable: `/scroll` reaches this list (check_scroll_reach.py).
                        state = rememberTestableLazyListState(name = "files_list"),
                        // Valued as CSD-007's `list` StateBlock (`was: {root: files_list}`): a run reads the state here.
                        modifier = Modifier.fillMaxSize().testable(FilesTags.LIST, "populated"),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val grouped = viewModel.cohort == FilesCohort.COMMUNITY && viewModel.room == null
                        if (unread.isNotEmpty()) item(key = "groups-unread") {
                            val line = localizedString(
                                "mobile.files_groups_unread", "groups",
                                ai.ciris.mobile.shared.localization.inARow(unread.map { g -> groupLabel(g, groups).let { listOfNotNull(it.name, it.tells).joinToString(" · ") } }),
                            )
                            Text(line, style = CirisTheme.type.body, color = t.danger, modifier = Modifier.testable(FilesTags.GROUPS_UNREAD, line))
                        }
                        for (group in s.groups) {
                            if (grouped) {
                                item(key = "room-${group.roomId}") {
                                    val label = groups.firstOrNull { it.communityId == group.roomId }?.let { groupLabel(it, groups) }
                                    val said = listOfNotNull(label?.name ?: localizedString("mobile.group_name_unknown"), label?.tells).joinToString(" · ")
                                    Text(
                                        said, style = CirisTheme.type.title, color = t.ink,
                                        modifier = Modifier.padding(top = 8.dp).testable(FilesTags.room(group.roomId), said),
                                    )
                                }
                            }
                            items(group.entries, key = { it.attestationId }) { entry ->
                                if (fromBlocked(entry)) {
                                    val id = entry.attestationId
                                    ai.ciris.mobile.shared.ui.components.BlockedLine(
                                        file = true, tag = FilesTags.blocked(id), showTag = FilesTags.blockedShow(id), open = id in shownAnyway,
                                    ) { shownAnyway = if (id in shownAnyway) shownAnyway - id else shownAnyway + id }
                                    if (id !in shownAnyway) return@items
                                }
                                val openLabel = localizedString("mobile.files_open")
                                val whereLabel = localizedString("mobile.files_custody_where")
                                val held = heldFileText(entry)
                                val who = fileAuthor(entry, groups.firstOrNull { it.communityId == entry.roomId }, moderation?.myKey)
                                ItemRow(
                                    glyph = fileGlyph(entry.mediaType),
                                    title = driveEntryTitle(entry),
                                    tag = FilesTags.row(entry.attestationId),
                                    meta = "${messageTime(entry.assertedAt)} · $who",
                                    metaMono = false,
                                    // A held file is not one that failed to open: it says why it is held, and nothing of where its bytes are.
                                    secondary = if (held == null || entry.unopenedReason == null) byteStateText(entry.byteState) else null,
                                    secondaryTag = FilesTags.bytes(entry.attestationId),
                                    flags = held?.let { listOf(RowFlag(it, tag = FilesTags.withheld(entry.attestationId))) }.orEmpty() +
                                        // The node said the bytes do not travel with the row, and its policy still names a limit.
                                        if (mayNotOpenOnOtherDevices(entry.bytesInRow, policy.policy)) {
                                            listOf(RowFlag(localizedString("mobile.files_other_devices"), tag = FilesTags.otherDevices(entry.attestationId), tone = Tone.DIM))
                                        } else emptyList(),
                                    receipt = fileReceipt(
                                        entry,
                                        acts = listOfNotNull(
                                            // A held file opens by choice (Reveal, below) or not at all; a 0.5 row keeps its Open, which the node refuses.
                                            if (held != null && (entry.unopenedReason != null || !fileOpens(entry))) null
                                            else ReceiptAct(openLabel, "btn_receipt_act_open_${entry.attestationId}") {
                                                closeReceipt()
                                                viewModel.openFile(entry)
                                            },
                                            if (custody == null) null else {
                                                ReceiptAct(whereLabel, CustodyTags.whereAct(entry.attestationId)) {
                                                    closeReceipt()
                                                    custody.open(custodyTargetOf(entry))
                                                }
                                            },
                                        ) + fileActs(
                                            entry = entry,
                                            moderation = moderation,
                                            onWithdraw = { closeReceipt(); viewModel.askWithdraw(entry) },
                                            onModerate = { closeReceipt(); moderation?.onModerateAuthor?.invoke(entry) },
                                            onFlag = { c -> closeReceipt(); flagging = entry to c },
                                            onClearFlag = { closeReceipt(); viewModel.clearFileFlag(entry) },
                                            onAppeal = { g -> closeReceipt(); appealing = entry to g },
                                            onRule = { o -> closeReceipt(); ruling = entry to o },
                                            onReveal = { closeReceipt(); revealing = entry },
                                            onHide = { closeReceipt(); viewModel.hideFile(entry) },
                                            mine = groups.firstOrNull { it.communityId == entry.roomId }?.let { g -> addedByMe(entry, g, moderation?.myKey) },
                                        ),
                                        addedBy = who,
                                    ),
                                    onClick = if (!fileOpens(entry)) null else ({
                                        when {
                                            entry.moderation?.withheld == true -> revealing = entry
                                            onPick != null -> onPick(entry)
                                            else -> viewModel.openFile(entry)
                                        }
                                    }),
                                    onOpenReceipt = openReceipt,
                                )
                            }
                        }
                        if (more) item(key = "groups-more") { StateBlock(ListState.Loading, tag = FilesTags.GROUPS_MORE, inline = true) }
                    }
                }
            }
        }
    }

    appealing?.let { (entry, g) ->
        ai.ciris.mobile.shared.ui.screens.AppealConfirm(g, onConfirm = { appealing = null; viewModel.appealFileFlag(entry, g) }, onDismiss = { appealing = null })
    }
    ruling?.let { (entry, o) ->
        ai.ciris.mobile.shared.ui.screens.RuleConfirm(
            o, alsoModerates = moderation?.isModerator == true,
            onConfirm = { ruling = null; viewModel.ruleOnFileAppeal(entry, o) }, onDismiss = { ruling = null },
        )
    }
    flagging?.let { (entry, c) ->
        ai.ciris.mobile.shared.ui.screens.FlagConfirm(c, onConfirm = { flagging = null; viewModel.flagFile(entry, c) }, onDismiss = { flagging = null })
    }
    revealing?.let { entry ->
        entry.moderation?.let { m ->
            RevealConfirm(m, onConfirm = { revealing = null; viewModel.revealFile(entry) }, onDismiss = { revealing = null })
        }
    }

    choosingRoomFor?.let { picked ->
        ModalBottomSheet(onDismissRequest = { choosingRoomFor = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().testableVerticalScroll(name = "files_choose_room").padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(localizedString("mobile.files_choose_room"), style = CirisTheme.type.title, color = t.ink)
                Text(picked.name, style = CirisTheme.type.body, color = t.dim)
                for (group in groups) {
                    val label = groupLabel(group, groups)
                    ItemRow(
                        glyph = GlyphName.PEOPLE,
                        title = label.name, titleLines = 3,
                        secondary = listOfNotNull(groupPeopleWords(group), label.tells).joinToString(" · ").ifEmpty { null },
                        tag = FilesTags.pickRoom(group.communityId),
                        onClick = { choosingRoomFor = null; viewModel.addStream(picked, group.communityId) },
                    )
                }
            }
        }
    }

    if (!fileViewInline && open !is OpenState.Closed) FileSheet(open, policy, onClose = { viewModel.closeFile() }, onCheckAgain = { viewModel.openFile(it) })
    receiptFor?.takeIf { details != FileDetailsState.Closed }?.let { r ->
        val entry = (state as? FilesState.Listed)?.groups?.firstNotNullOfOrNull { g -> g.entries.firstOrNull { it.attestationId == r.id } }
        val read = (details as? FileDetailsState.Shown)?.details
        val own = entry?.cohort == FilesCohort.SELF.wire
        val sharedWith = if (family) household?.name?.takeIf { it.isNotBlank() }
        else groups.firstOrNull { it.communityId == entry?.roomId }?.let { groupName(it) }?.takeIf { it.isNotBlank() }
        ReceiptSheet(
            receipt = r,
            title = entry?.let { driveEntryTitle(it) } ?: localizedString("mobile.files_untitled"),
            onDismiss = closeReceipt,
            circleLabel = localizedString("mobile.files_shared_with"),
            circleShown = !own && sharedWith == null, // else the status says it: "Only on your devices", "Shared with {group}"
            support = listOf("attestation_id" to r.id) + if (read == null) emptyList() else listOf("sha256" to read.sha256, "size" to read.size?.toString(), "format" to read.format),
            extra = {
                if (details != FileDetailsState.Closed) {
                    Column(Modifier.fillMaxWidth().testable(FilesTags.DETAILS_STATE, fileDetailsState(details))) {
                        FileDetailsBlock(
                            details, onRetry = { viewModel.retryDetails() },
                            own = own, sharedWith = sharedWith,
                        )
                    }
                }
                if (holders != FileHoldersState.Closed) {
                    Column(Modifier.fillMaxWidth().testable(FilesTags.HOLDERS_STATE, fileHoldersState(holders))) {
                        FileHoldersRow(holders, onRetry = { viewModel.retryHolders() })
                    }
                }
                // Rename, move and replace: every node answers 501 to all three, so they are
                // not acts here. One line says so, in the node's own sentence for that id.
                val unavailable = localizedString(REVISION_AWAITS_PERSIST)
                Text(
                    unavailable, style = CirisTheme.type.label, color = CirisTheme.tokens.mute,
                    modifier = Modifier.padding(top = 8.dp).testable(FilesTags.revisionUnavailable(r.id), unavailable),
                )
            },
        )
    }
    custody?.let { FileCustodyHost(it) }
    FileActDialogs(viewModel = viewModel, state = actState, withdrawing = withdrawAsk)
}

/** Why there is no household to list: the sentence for the reason the device gave, if any. What broke is in the log. */
private fun householdsWhy(read: HouseholdsLoad.Failed): ReadFailure =
    if (read.failure !is ReadFailure.Failed) read.failure
    else ReadFailure.Failed(null, because = read.refusal?.reasonId?.takeIf { ai.ciris.mobile.shared.api.bundleHas(it) }?.let { ai.ciris.mobile.shared.api.sentenceKeyFor(it) })

/** The state a family tab's household is in, as CSD-007 names it (`household`). */
private fun filesHouseholdState(load: HouseholdsLoad?, household: FamilyDto?): String = when (load) {
    null -> "idle"
    HouseholdsLoad.Loading -> "loading"
    is HouseholdsLoad.Failed -> if (load.failure is ReadFailure.NotOnThisNode) "refused" else "error"
    is HouseholdsLoad.Loaded -> if (household == null) "empty" else "populated"
}

/** The state the listing is in, as CSD-007 names it (`list`). With no household picked nothing was asked. */
private fun filesListState(state: FilesState): String = when (state) {
    FilesState.NoRoom -> "idle"
    FilesState.Loading -> "loading"
    is FilesState.Failed -> "error"
    is FilesState.Refused -> "refused"
    FilesState.Empty -> "empty"
    is FilesState.Listed -> "populated"
}

/** The state the open receipt's details are in, as CSD-007 names it (`details`). */
private fun fileDetailsState(state: FileDetailsState): String = when (state) {
    FileDetailsState.Closed -> "idle"
    is FileDetailsState.Loading -> "loading"
    is FileDetailsState.Failed -> "error"
    is FileDetailsState.Refused -> "refused"
    is FileDetailsState.Shown -> "populated"
}

/** The state the open receipt's "Where the bytes are" is in, as CSD-007 names it (`holders`). */
private fun fileHoldersState(state: FileHoldersState): String = when (state) {
    FileHoldersState.Closed -> "idle"
    is FileHoldersState.Loading -> "loading"
    is FileHoldersState.Failed -> "error"
    is FileHoldersState.Refused -> "refused"
    is FileHoldersState.Shown -> "populated"
}

/** The state an opened file is in, as CSD-007 names it (`file`): what the sheet draws, one state at a time. */
private fun openedFileState(open: OpenState): String = when (open) {
    OpenState.Closed -> "idle"
    is OpenState.Opening -> "loading"
    is OpenState.NotOpened, is OpenState.Unreadable -> "error"
    is OpenState.Refused, is OpenState.TooLarge -> "refused"
    is OpenState.AwaitingKey -> "waiting"
    is OpenState.Opened -> "populated"
}

/** Which of CSD-007's parts the add's line is, by what came of the add. A Stop that came in time leaves no line. */
private fun addLineTag(add: AddState): String? = when (add) {
    AddState.Idle -> null
    is AddState.StoppedRemains -> FilesTags.ADD_STOPPED
    is AddState.Uploading -> FilesTags.UPLOADING
    is AddState.Written -> if (add.result.crossed) FilesTags.WRITTEN else FilesTags.WRITTEN_NOBODY
    is AddState.TooLarge, is AddState.Refused, is AddState.Failed, is AddState.Unknown, is AddState.RecordedNoBytes -> FilesTags.ADD_REFUSAL
}

/** The reason id every node answers to rename, move and replace (501), and the bundle key of its sentence. */
internal const val REVISION_AWAITS_PERSIST = "files.revision_awaits_persist"

/**
 * The open receipt's details: what the node holds of that one file now. One state
 * at a time. A member the node did not send is said as not sent, never guessed.
 */
@Composable
private fun FileDetailsBlock(
    state: FileDetailsState,
    onRetry: () -> Unit,
    /** A file of the person's own, which nobody else has. */
    own: Boolean = false,
    /** The group or the household it is in, where its name is known here. */
    sharedWith: String? = null,
) {
    when (state) {
        FileDetailsState.Closed -> Unit
        is FileDetailsState.Loading -> StateBlock(ListState.Loading, tag = FilesTags.DETAILS_LOADING, inline = true)
        is FileDetailsState.Failed -> StateBlock(
            ListState.Error(localizedString("mobile.files_details_read_failed")),
            tag = FilesTags.DETAILS_ERROR,
            inline = true,
            action = {
                CirisTextButton(label = localizedString("mobile.common_retry"), tag = FilesTags.DETAILS_RETRY, onClick = onRetry)
            },
        )
        is FileDetailsState.Refused -> StateBlock(
            ListState.Error(localizedString("mobile.files_details_refused_title"), body = refusalText(state.refusal)),
            tag = FilesTags.DETAILS_REFUSED,
            inline = true,
        )
        is FileDetailsState.Shown -> {
            val d = state.details
            Column(modifier = Modifier.fillMaxWidth().testable(FilesTags.DETAILS_POPULATED, d.status)) {
                FieldRow(
                    label = localizedString("mobile.files_details_status"), tag = FilesTags.DETAILS_STATUS,
                    value = when {
                        d.live && own -> localizedString("mobile.files_details_status_own")
                        d.live && sharedWith != null -> localizedString("mobile.files_details_status_shared_with", "group", sharedWith)
                        d.live -> localizedString("mobile.files_details_status_live")
                        own -> localizedString("mobile.files_act_removed")
                        else -> localizedString("mobile.files_details_status_not_live")
                    },
                    tone = if (d.live) Tone.INK else Tone.DANGER,
                )
                // What wasn't sent has no line here: it is named under "For support", and so is the fingerprint.
                d.size?.let { FieldRow(label = localizedString("mobile.files_details_size"), value = ai.ciris.mobile.shared.ui.screens.formatBytes(it)) }
                d.format?.let { FieldRow(label = localizedString("mobile.files_details_type"), value = it) }
                FieldRow(
                    label = localizedString("mobile.files_details_added"),
                    value = messageTime(d.assertedAt),
                )
            }
        }
    }
}

/**
 * The receipt's "Where the bytes are" row: what the node says of who holds this one file, read
 * when the receipt opens. One state at a time. A read that failed has its retry, a refusal is
 * drawn by its id, and an answer with no report is said as that, never as "no copies".
 */
@Composable
private fun FileHoldersRow(state: FileHoldersState, onRetry: () -> Unit) {
    val label = localizedString("mobile.receipt_holders")
    when (state) {
        FileHoldersState.Closed -> Unit
        is FileHoldersState.Loading -> FieldRow(
            label = label,
            input = { StateBlock(ListState.Loading, tag = FilesTags.HOLDERS_LOADING, inline = true) },
        )
        is FileHoldersState.Failed -> FieldRow(
            label = label,
            input = {
                StateBlock(
                    ListState.Error(localizedString("mobile.files_custody_error")),
                    tag = FilesTags.HOLDERS_ERROR,
                    inline = true,
                    action = {
                        CirisTextButton(label = localizedString("mobile.common_retry"), tag = FilesTags.HOLDERS_RETRY, onClick = onRetry)
                    },
                )
            },
        )
        is FileHoldersState.Refused -> FieldRow(
            label = label,
            input = {
                StateBlock(
                    ListState.Error(localizedString("mobile.files_custody_error"), body = refusalText(state.refusal)),
                    tag = FilesTags.HOLDERS_REFUSED,
                    inline = true,
                )
            },
        )
        is FileHoldersState.Shown -> {
            val (text, tone) = holdersText(holdersLine(state.custody))
            FieldRow(label = label, value = text, tone = tone, tag = FilesTags.HOLDERS_POPULATED)
        }
    }
}

/** The holders line in words, with the tone it is drawn in. The sentences are the custody card's own (CSD-107). */
@Composable
internal fun holdersText(line: HoldersLine): Pair<String, Tone> = when (line) {
    is HoldersLine.Reported -> localizedString("mobile.files_custody_v62_summary", "n", line.copies.toString()) to Tone.INK
    HoldersLine.NoneReported -> localizedString("mobile.files_custody_v62_none_reported") to Tone.DIM
    HoldersLine.NotSent -> localizedString("ceg.envelope.not_sent") to Tone.DANGER
    is HoldersLine.OnDevices -> when (val s = line.summary) {
        is CustodySummary.Exactly -> localizedString(
            "mobile.files_custody_on_n_of_m", mapOf("n" to s.on.toString(), "m" to s.total.toString()),
        ) to Tone.INK
        is CustodySummary.AtLeast -> localizedString(
            "mobile.files_custody_on_at_least_n_of_m",
            mapOf("n" to s.on.toString(), "m" to s.total.toString(), "unknown" to s.unknown.toString()),
        ) to Tone.INK
        CustodySummary.NoDevices -> localizedString("mobile.files_custody_no_devices") to Tone.DIM
    }
}

/** A drive row as the custody route's per-file query: its cohort, and its room unless it is a self file. */
internal fun custodyTargetOf(entry: DriveEntry): CustodyTarget =
    CustodyTarget(entry.attestationId, entry.cohort, entry.roomId, entry.filename)

/** What happened to one add, in words. The three facts the server keeps apart stay apart here. */
@Composable
private fun AddStatus(one: FileAdd, newest: Boolean, policy: MediaPolicy, onDismiss: () -> Unit, onCancel: () -> Unit) {
    val t = CirisTheme.tokens
    val add = one.state
    // The add pressed last has the plain tags; one pressed before it that still has a line has its own number behind them.
    fun ofThis(plain: String) = if (newest) plain else "$plain.${one.id}"
    val statusTag = ofThis(FilesTags.ADD_STATUS)
    val sentTag = ofThis(FilesTags.SENT)
    val otherDevicesTag = ofThis(FilesTags.ADD_OTHER_DEVICES)
    val stopTag = ofThis(FilesTags.ADD_CANCEL)
    val closeTag = ofThis(FilesTags.ADD_CLOSE)
    val text: String? = when (add) {
        AddState.Idle -> null
        is AddState.Uploading -> if (add.total > 0) localizedString(
            "mobile.files_uploading_progress",
            mapOf("name" to add.name, "sent" to humanBytes(add.sent), "total" to humanBytes(add.total)),
        ) else localizedString("mobile.files_uploading", "name", add.name)
        is AddState.TooLarge -> localizedString(
            "mobile.files_too_large",
            mapOf("name" to add.name, "size" to humanBytes(add.sizeBytes), "limit" to humanBytes(add.limitBytes)),
        )
        is AddState.Written -> when {
            !add.result.crossed -> localizedString("mobile.files_written_nobody", "name", add.name)
            add.result.excluded.isNotEmpty() -> localizedString(
                "mobile.files_written_partial",
                mapOf("name" to add.name, "count" to add.result.excluded.size.toString()),
            )
            else -> localizedString("mobile.files_written", "name", add.name)
        }
        is AddState.Refused -> localizedString(
            "mobile.files_add_failed", mapOf("name" to add.name, "reason" to refusalText(add.refusal)),
        )
        is AddState.Failed -> localizedString(
            "mobile.files_add_failed", mapOf("name" to add.name, "reason" to add.message),
        )
        is AddState.Unknown -> localizedString("mobile.files_add_unknown", "name", add.name)
        is AddState.RecordedNoBytes -> localizedString("mobile.files_add_recorded_no_bytes", "name", add.name)
        is AddState.StoppedRemains -> localizedString("mobile.files_add_stopped_remains", "name", add.name)
    }
    if (text == null) return
    val warn = add is AddState.TooLarge || add is AddState.Refused || add is AddState.Failed ||
        add is AddState.Unknown || add is AddState.RecordedNoBytes || add is AddState.StoppedRemains ||
        (add is AddState.Written && (!add.result.crossed || add.result.excluded.isNotEmpty()))
    val lineTag = addLineTag(add)?.let { ofThis(it) }
    // This device's own count of what it has sent, where the line says one.
    val sent = (add as? AddState.Uploading)?.takeIf { it.total > 0 }?.let { humanBytes(it.sent) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        CardShell(tag = statusTag) {
            Text(
                text, style = CirisTheme.type.body, color = if (warn) t.danger else t.ink,
                modifier = (if (lineTag != null) Modifier.testable(lineTag, text) else Modifier)
                    .then(if (sent != null) Modifier.testable(sentTag, sent) else Modifier),
            )
            if (add is AddState.Written && mayNotOpenOnOtherDevices(add.result.bytesInRow, policy)) {
                val line = localizedString("mobile.files_other_devices")
                Text(line, style = CirisTheme.type.body, color = t.dim, modifier = Modifier.testable(otherDevicesTag, line))
            }
            if (add is AddState.Uploading) {
                CirisTextButton(label = localizedString("mobile.files_add_cancel"), tag = stopTag, onClick = onCancel)
            }
            if (add !is AddState.Uploading) {
                CirisTextButton(label = localizedString("mobile.files_close"), tag = closeTag, onClick = onDismiss)
            }
        }
    }
}

/**
 * A picture among the files: draws the safe copy the person's own node made (CSD-091 section 2.6), never the file itself. Else says why
 * there is none, for the line in its place.
 */
@Composable
private fun filePicture(entry: DriveEntry, name: String, decision: RenderTier.Decision.AwaitingNodeRendition): String? {
    val of = ai.ciris.mobile.shared.viewmodels.LocalPictures.current
    val pictures = remember(entry.roomId, of) { of?.invoke(entry.roomId) }
    var image by remember(entry.attestationId) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var asked by remember(entry.attestationId) { mutableStateOf(pictures == null) }
    LaunchedEffect(entry.attestationId, pictures) { pictures?.let { it.ask(); image = it.whole(entry.attestationId); asked = true } }
    val shown = image
    val served = pictures?.served.readOr(null) == true
    if (shown != null) {
        androidx.compose.foundation.Image(
            shown, contentDescription = name, contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).testable("media_file_picture", name),
        )
        return null
    }
    return when {
        !asked -> localizedString("mobile.state_loading")
        served -> localizedString("mobile.files_render_failed_copy", "format", decision.format)
        else -> renderDecisionText(decision)
    }
}

/** Why an opened file is not shown, in words. */
@Composable
private fun renderDecisionText(d: RenderTier.Decision): String = when (d) {
    is RenderTier.Decision.Text -> ""
    is RenderTier.Decision.AwaitingNodeRendition -> localizedString("mobile.files_render_awaiting_node", "format", d.format)
    is RenderTier.Decision.DownloadOnly -> localizedString("mobile.files_preview_unavailable")
    is RenderTier.Decision.Refused -> localizedString("mobile.files_render_refused", "format", d.format)
    RenderTier.Decision.NotUtf8 -> localizedString("mobile.files_render_not_utf8")
    is RenderTier.Decision.Mismatch -> localizedString("mobile.files_render_mismatch", mapOf("declared" to d.declared, "sniffed" to d.sniffed))
    is RenderTier.Decision.Polyglot -> localizedString("mobile.files_render_polyglot", "format", d.format)
}

/** The digest check, in words: verified, or exactly why nothing was (CC 5.3.2.5). */
@Composable
private fun DigestLine(check: DigestCheck) {
    val t = CirisTheme.tokens
    when (check) {
        is DigestCheck.Verified -> Text(
            localizedString("mobile.files_digest_verified", "digest", check.digest.take(12) + "…"),
            style = CirisTheme.type.label, color = t.mute, modifier = Modifier.testable(FilesTags.DIGEST_VERIFIED),
        )
        DigestCheck.NotSent -> Text(
            localizedString("mobile.files_digest_not_sent"),
            style = CirisTheme.type.label, color = t.dim, modifier = Modifier.testable(FilesTags.DIGEST_NOT_SENT),
        )
        is DigestCheck.UnknownAlgorithm -> Text(
            localizedString("mobile.files_digest_unknown_alg", "alg", check.alg),
            style = CirisTheme.type.label, color = t.dim, modifier = Modifier.testable(FilesTags.DIGEST_NOT_SENT),
        )
        is DigestCheck.Mismatch -> Unit // never reaches a sheet: the view model makes it Unreadable
    }
}

/**
 * One file, opened. What shows is [RenderTier]'s decision over the bytes
 * (CC 5.3.2.12) under the [policy] in force; a copy may be saved unless it is
 * disguised or runs code, and a picture that came with data after its end
 * marker that is no camera's own is saved as the picture alone
 * (CIRISClient#474). The type declared to anything downstream — the header,
 * the saver — is the SNIFFED one, never the row's label.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileSheet(open: OpenState, policy: PolicySource, onClose: () -> Unit, onCheckAgain: (DriveEntry) -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, modifier = Modifier.testable(FilesTags.SHEET)) {
        FileView(open, policy, onClose, onCheckAgain)
    }
}

/** An opened file: in its own sheet on the Files tab, in place of the list in a room's panel. */
@Composable
private fun FileView(open: OpenState, policy: PolicySource, onClose: () -> Unit, onCheckAgain: (DriveEntry) -> Unit) {
    val t = CirisTheme.tokens
    var savedTo by remember(open) { mutableStateOf<String?>(null) }
    var saveFailed by remember(open) { mutableStateOf(false) }
    run {
        // THE SHEET SCROLLS. On a short desktop window the 360 dp preview pushed
        // "Save a copy" and Close below the sheet's visible edge, with no way to
        // reach them (2026-11-18, Windows, a 49 KB text file in a room).
        Column(
            modifier = Modifier.fillMaxWidth().testable(FilesTags.FILE_STATE, openedFileState(open))
                .testableVerticalScroll(name = "file_view").padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (open) {
                OpenState.Closed -> Unit
                is OpenState.Opening -> {
                    Text(driveEntryTitle(open.entry), style = CirisTheme.type.title, color = t.ink)
                    StateBlock(ListState.Loading, tag = "file_opening", inline = true)
                }
                is OpenState.NotOpened -> {
                    Text(driveEntryTitle(open.entry), style = CirisTheme.type.title, color = t.ink)
                    StateBlock(ListState.Error(localizedString("mobile.files_open_no_answer")), tag = FilesTags.NOT_OPENED, inline = true)
                }
                is OpenState.Refused -> {
                    // An answer, so it is said in its own sentence: the node's reason, or why the file is held. Never the
                    // look of a read that failed.
                    Text(driveEntryTitle(open.entry), style = CirisTheme.type.title, color = t.ink)
                    val why = open.refusal?.let { refusalText(it) } ?: heldFileText(open.entry) ?: byteStateText(open.entry.byteState)
                    StateBlock(ListState.Empty(why, glyph = GlyphName.LOCK), tag = FilesTags.FILE_REFUSED, inline = true)
                }
                is OpenState.TooLarge -> {
                    // Above the whole-read cap: a named state, not an error.
                    // The bytes are there; this device cannot hold them in one
                    // read yet (no streaming read).
                    Text(driveEntryTitle(open.entry), style = CirisTheme.type.title, color = t.ink)
                    StateBlock(
                        ListState.Empty(
                            message = localizedString("mobile.files_too_large_to_open"),
                            glyph = GlyphName.FILE,
                        ),
                        tag = "file_too_large", inline = true,
                    )
                }
                is OpenState.AwaitingKey -> {
                    // The bytes are here; this device's key for them is not yet
                    // (0.5.220, `409 drive.awaiting_key`). A named wait, not an
                    // error — the key follows on its own, so the one act is to ask again.
                    Text(driveEntryTitle(open.entry), style = CirisTheme.type.title, color = t.ink)
                    StateBlock(
                        ListState.Empty(
                            message = localizedString(if (open.arriving) "mobile.files_bytes_arriving" else "mobile.files_bytes_awaiting_key"),
                            glyph = GlyphName.KEY,
                        ),
                        tag = FilesTags.AWAITING_KEY, inline = true,
                        action = {
                            CirisTextButton(
                                localizedString("mobile.files_awaiting_key_check_again"),
                                tag = FilesTags.CHECK_AGAIN,
                                onClick = { onCheckAgain(open.entry) },
                            )
                        },
                    )
                    Text(localizedString(if (open.arriving) "mobile.files_arriving_body" else "mobile.files_awaiting_key_body"), style = CirisTheme.type.body, color = t.dim)
                }
                is OpenState.Unreadable -> {
                    // The bytes are not what the node said it sent. Not empty,
                    // not "could not open": unreadable, in the error tone, and
                    // neither shown nor saved.
                    Text(driveEntryTitle(open.entry), style = CirisTheme.type.title, color = t.ink)
                    StateBlock(
                        ListState.Error(
                            title = localizedString("mobile.files_unreadable_title"),
                            body = localizedString("mobile.files_unreadable_body"),
                            detail = "sha-256 ${open.expected.take(12)}… ≠ ${open.actual.take(12)}…",
                        ),
                        tag = FilesTags.UNREADABLE, inline = true,
                    )
                }
                is OpenState.Opened -> {
                    val name = open.file.filename ?: driveEntryTitle(open.entry)
                    val declared = open.file.mediaType ?: open.entry.mediaType ?: "application/octet-stream"
                    // What the bytes ARE, said to everything downstream; the label is only ever compared against it.
                    val sniffed = remember(open) { RenderTier.typeToDeclare(open.bytes) }
                    Text(name, style = CirisTheme.type.title, color = t.ink)
                    Text("$sniffed · ${humanBytes(open.bytes.size.toLong())}", style = CirisTheme.type.label, color = t.mute)
                    DigestLine(open.digest)
                    if (policy is PolicySource.BuiltIn) {
                        Text(
                            localizedString("mobile.files_policy_builtin"),
                            style = CirisTheme.type.label, color = t.dim, modifier = Modifier.testable(FilesTags.POLICY_BUILTIN),
                        )
                    }
                    // CC 5.3.2.12: the render tier comes from the sniffed bytes, never from the label,
                    // under the node's own table narrowed by the recommended set.
                    val inspection = remember(open, policy) { RenderTier.inspect(declared, name, open.bytes, policy.policy) }
                    val decision = inspection.decision
                    val save = inspection.save
                    // The act first, then the preview: a long preview never hides what can be done with the file.
                    when (save) {
                        RenderTier.Save.AsReceived, is RenderTier.Save.PictureOnly -> {
                            CirisButton(
                                label = localizedString("mobile.files_save_copy"),
                                tag = FilesTags.SAVE_COPY,
                                onClick = {
                                    val path = RenderTier.bytesToSave(save, open.bytes)?.let { saveFileCopy(name, sniffed, it) }
                                    savedTo = path
                                    saveFailed = path == null
                                },
                            )
                            // Data after the picture's end marker that is no camera's own: the copy is the picture alone, and says so.
                            if (save is RenderTier.Save.PictureOnly) {
                                val line = localizedString("mobile.files_save_picture_only")
                                Text(line, style = CirisTheme.type.body, color = t.dim, modifier = Modifier.testable("txt_files_picture_only", line))
                            }
                        }
                        // Said only where the check found it: the sniffed kind, or the name the copy would have, runs code.
                        RenderTier.Save.RunsCode -> Text(
                            localizedString("mobile.files_save_blocked"),
                            style = CirisTheme.type.body, color = t.dim,
                            modifier = Modifier.testable("file_save_blocked"),
                        )
                        // A mismatch or a polyglot: the line below says what was found, and that it isn't shown or saved.
                        RenderTier.Save.Disguised -> Unit
                    }
                    savedTo?.let {
                        Text(localizedString("mobile.files_saved_to", "path", pathInWords(it)), style = CirisTheme.type.body, color = t.dim,
                            modifier = Modifier.testable("file_saved_to"))
                    }
                    if (saveFailed) {
                        Text(localizedString("mobile.files_save_failed"), style = CirisTheme.type.body, color = t.danger)
                    }
                    when (decision) {
                        is RenderTier.Decision.Text -> Box(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                                .verticalScroll(rememberScrollState()).testable("file_preview_text"),
                        ) {
                            Text(decision.visible.take(20_000), style = CirisTheme.type.body, color = t.ink)
                        }
                        else -> (if (decision is RenderTier.Decision.AwaitingNodeRendition) filePicture(open.entry, name, decision) else renderDecisionText(decision))?.let {
                            Text(
                                it,
                                style = CirisTheme.type.body,
                                color = if (decision is RenderTier.Decision.Mismatch || decision is RenderTier.Decision.Polyglot) t.danger else t.dim,
                                modifier = Modifier.testable("file_not_rendered", it),
                            )
                        }
                    }
                }
            }
            CirisTextButton(label = localizedString("mobile.files_close"), tag = FilesTags.CLOSE, onClick = onClose)
        }
    }
}

/** 1.2 MB / 340 KB / 12 B — for a size a person reads, not a byte count. */
internal fun humanBytes(n: Long): String = when {
    n >= 1024L * 1024 -> "${(n * 10 / (1024L * 1024)) / 10.0} MB"
    n >= 1024L -> "${n / 1024} KB"
    else -> "$n B"
}

/**
 * A room moderator's acts on a room file (CSD-065). A moderation event is on a
 * KEY, the author's. A flag is on the FILE (0.5.246) and the screen sends it
 * itself, so it needs no callback here.
 */
data class FileModeration(
    /** The viewer holds `moderate` in this room; false hides flag and clear and leaves "moderate the author" unavailable. */
    val isModerator: Boolean,
    val onModerateAuthor: (DriveEntry) -> Unit,
    /** The viewer holds `review` in this room: they rule on a filed appeal. */
    val isReviewer: Boolean = false,
    /** The device holds a flagged file back for its room (`room:moderation`): flag, clear and "hide again" on a 0.6 row. */
    val served: Boolean = false,
    /** The viewer's own key in this room: a flag is cleared by whoever set it. */
    val myKey: String? = null,
)

/**
 * The file's own acts beyond open and custody: the author's withdraw
 * (the node refuses anyone else, by name), a room moderator's acts on
 * the author, and the two acts that exist in the model but on no node yet,
 * drawn unavailable with their blockers.
 */
@Composable
internal fun fileActs(
    entry: DriveEntry,
    moderation: FileModeration?,
    onWithdraw: () -> Unit,
    onModerate: () -> Unit,
    onFlag: (String) -> Unit,
    onClearFlag: () -> Unit,
    onReveal: () -> Unit,
    onAppeal: (String) -> Unit = {},
    onRule: (String) -> Unit = {},
    onHide: () -> Unit = {},
    /** Whether the person added it; null where this page can't tell. Only whoever added a file can withdraw it. */
    mine: Boolean? = null,
): List<ReceiptAct> = buildList {
    val id = entry.attestationId
    if (canReveal(entry.unopenedReason, entry.moderation)) {
        add(ReceiptAct(localizedString("mobile.moderation_reveal"), "btn_file_act_reveal_$id", onAct = onReveal))
    }
    if (moderation?.served == true && entry.moderation?.shownByChoice == true) {
        add(ReceiptAct(localizedString("mobile.moderation_hide_again"), "btn_file_act_hide_again_$id", onAct = onHide))
    }
    // No Rename, Move or Replace: the node answers 501 `files.revision_awaits_persist` to all
    // three, so the receipt says so in one line instead ([FilesTags.revisionUnavailable]).
    if (mine != false) add(ReceiptAct(withdrawWord(entry), "btn_file_act_withdraw_$id", onAct = onWithdraw))
    if (moderation != null) {
        val notModerator = if (moderation.isModerator) null else localizedString("mobile.files_act_only_moderator")
        add(ReceiptAct(localizedString("mobile.files_act_moderate_author"), "btn_file_act_moderate_$id", unavailable = notModerator, onAct = onModerate))
        // On an edition-2 node flag and clear go by the word that says a flag holds something, as on a message
        // (chatModerationOps; CIRISClient#512). It has no appeal, and a report is not one of its flags.
        val itemActs = entry.rowDimension == null
        if (!itemActs && moderation.served && moderation.isModerator && entry.cohort != FilesCohort.SELF.wire) {
            val infohazard = ai.ciris.mobile.shared.ui.screens.FLAG_INFOHAZARD
            if (entry.moderation?.flag == null) {
                add(ReceiptAct(ai.ciris.mobile.shared.ui.screens.flagAsLabel(infohazard), "btn_file_act_flag_${infohazard}_$id") { onFlag(infohazard) })
            }
            if (entry.moderation?.heldBy(moderation.myKey) == true) {
                add(ReceiptAct(localizedString("mobile.moderation_clear_flag"), "btn_file_act_clear_flag_$id", onAct = onClearFlag))
            }
        }
        // Flag and clear are the moderator's alone and are drawn for nobody else, and
        // a class is offered only where flagging it changes what readers see.
        if (itemActs && moderation.isModerator && entry.cohort != FilesCohort.SELF.wire) {
            val live = entry.moderation?.flag
            for (c in ai.ciris.mobile.shared.ui.screens.flagClassesOffered(live)) {
                add(ReceiptAct(ai.ciris.mobile.shared.ui.screens.flagAsLabel(c), "btn_file_act_flag_${c}_$id") { onFlag(c) })
            }
            if (live != null) add(ReceiptAct(localizedString("mobile.moderation_clear_flag"), "btn_file_act_clear_flag_$id", onAct = onClearFlag))
        }
        // Appeals (0.5.246). This screen does not know whose file it is, so an appeal
        // is offered on any flagged file and the node names who has standing, as it
        // does for withdraw. A ruling is a reviewer's and drawn for no one else.
        val flagged = itemActs && entry.moderation?.flag != null
        val filed = entry.moderation?.reconsideration == "filed"
        if (flagged && !filed) {
            for (g in ai.ciris.mobile.shared.ui.screens.APPEAL_GROUNDS) {
                add(ReceiptAct(localizedString("mobile.moderation_appeal_$g"), "btn_file_act_appeal_${g}_$id") { onAppeal(g) })
            }
        }
        if (flagged && filed && moderation.isReviewer) {
            for (o in ai.ciris.mobile.shared.ui.screens.APPEAL_OUTCOMES) {
                add(ReceiptAct(localizedString("mobile.moderation_rule_$o"), "btn_file_act_rule_${o}_$id") { onRule(o) })
            }
        }
        add(ReceiptAct(localizedString("mobile.files_act_takedown"), "btn_file_act_takedown_$id",
            unavailable = localizedString("mobile.files_act_takedown_unavailable")))
    }
    // Edition 2 serves no report by a member (`moderation.report_not_served`), and names no word for one: none is drawn, as on a message.
    if (entry.cohort != FilesCohort.SELF.wire && entry.rowDimension == null) {
        add(ReceiptAct(localizedString("mobile.files_act_report"), "btn_file_act_report_$id",
            unavailable = localizedString("mobile.files_act_report_unavailable")))
    }
}

/** The withdraw's confirm, and the outcome of the last act by name. */
@Composable
internal fun FileActDialogs(viewModel: FilesViewModel, state: FileActState, withdrawing: WithdrawAsk?) {
    withdrawing?.let { ask ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { viewModel.cancelWithdraw() },
            modifier = Modifier.testable("dialog_file_withdraw"),
            title = { Text(withdrawWord(ask.entry)) },
            text = {
                // Said before the press (CSD-007 section 2.1): who no longer sees it, what the device does with the
                // contents, and what is left alone. Nothing about the contents that the device did not say.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(localizedString(if (ask.entry.isOwn) "mobile.files_remove_explain" else "mobile.files_withdraw_explain", "name", driveEntryTitle(ask.entry)))
                    if (ask.entry.isOwn) {
                        val both = localizedString("mobile.files_remove_both")
                        Text(both, modifier = Modifier.testable(FilesTags.REMOVE_BOTH, both))
                    }
                    ask.contents?.let {
                        val said = localizedString(if (ask.entry.isOwn) it.ownBeforeKey else it.beforeKey)
                        Text(said, modifier = Modifier.testable(FilesTags.WITHDRAW_CONTENTS, said))
                    }
                    val own = localizedString("mobile.files_withdraw_own_copy")
                    Text(own, modifier = Modifier.testable(FilesTags.WITHDRAW_OWN_COPY, own))
                }
            },
            confirmButton = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OffReason(FilesTags.WITHDRAW_CONFIRM, off = ask.contents == null)
                    CirisTextButton(
                        label = withdrawWord(ask.entry), tag = FilesTags.WITHDRAW_CONFIRM,
                        enabled = ask.contents != null, onClick = { viewModel.confirmWithdraw() },
                    )
                }
            },
            dismissButton = {
                CirisTextButton(label = localizedString("mobile.confirm_cancel"), tag = "btn_file_withdraw_cancel", onClick = { viewModel.cancelWithdraw() })
            },
        )
    }
    val line = when (state) {
        is FileActState.Working -> localizedString("mobile.files_act_working")
        is FileActState.Done -> localizedString(when (state.kind) {
            FileActState.Kind.WITHDRAW -> (state.contents ?: ContentsAfterWithdraw.NOT_KNOWN).let { if (state.entry.isOwn) it.ownAfterKey else it.afterKey }
            FileActState.Kind.REVEAL -> "mobile.files_act_revealed"
            FileActState.Kind.HIDE -> "mobile.files_act_hidden_again"
            FileActState.Kind.FLAG -> "mobile.files_act_flagged"
            FileActState.Kind.CLEAR_FLAG -> "mobile.files_act_flag_cleared"
            FileActState.Kind.APPEAL -> "mobile.files_act_appealed"
            FileActState.Kind.RULE -> "mobile.files_act_ruled"
        })
        is FileActState.Refused -> refusalText(state.refusal)
        is FileActState.Unknown -> localizedString(
            when (state.kind) {
                FileActState.Kind.WITHDRAW -> if (state.entry.isOwn) "mobile.files_act_unknown_remove" else "mobile.files_act_unknown_withdraw"
                else -> "mobile.files_act_unknown_other"
            },
            "name", driveEntryTitle(state.entry),
        )
        FileActState.Idle -> null
    }
    line?.let {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { viewModel.dismissAct() },
            modifier = Modifier.testable("dialog_file_act_result", it),
            text = { Text(it) },
            confirmButton = { CirisTextButton(label = localizedString("mobile.common_close"), tag = "btn_file_act_result_close", onClick = { viewModel.dismissAct() }) },
        )
    }
}

/** A file in the person's own room: nobody else has it, so it is removed and not withdrawn. */
private val DriveEntry.isOwn: Boolean get() = cohort == FilesCohort.SELF.wire

@Composable
private fun withdrawWord(entry: DriveEntry): String = localizedString(if (entry.isOwn) "mobile.common_remove" else "mobile.files_act_withdraw")

/** What a group is called here, and what tells it from another of the same name; null where the name does it alone. */
internal class GroupLabel(val name: String, val tells: String?)

/**
 * A group by its name. One without a name here is said to be that, never called by a piece of its key alone; that piece
 * stands behind it, and behind two of one name: the day each was founded, and the piece where that is the same too.
 */
@Composable
internal fun groupLabel(room: CommunityRoom, among: List<CommunityRoom>): GroupLabel {
    fun name(r: CommunityRoom) = groupName(r).trim()
    val piece = shortKey(room.communityId)
    val named = name(room)
    if (named.isEmpty()) return GroupLabel(localizedString("mobile.group_name_unknown"), piece)
    val same = among.filter { it.communityId != room.communityId && name(it).equals(named, ignoreCase = true) }
    if (same.isEmpty()) return GroupLabel(named, null)
    fun day(r: CommunityRoom) = r.foundedAt?.let { at -> runCatching { formatDate(Instant.parse(at)) }.getOrNull() }
    val founded = day(room)?.let { localizedString("mobile.group_founded", "date", it) }
    return GroupLabel(named, if (founded == null || same.any { day(it) == day(room) }) listOfNotNull(founded, piece).joinToString(" · ") else founded)
}

/** How many are in it, as People says it; null where the device sent no count. */
@Composable
internal fun groupPeopleWords(room: CommunityRoom): String? =
    ai.ciris.mobile.shared.ui.screens.groupPeopleLine(room.peopleCount)?.let { (key, n) -> if (n == null) localizedString(key) else localizedString(key, "count", n) }

/** Whether the person added [entry]: their own room, or their key in the group; null where that key isn't known here. */
internal fun addedByMe(entry: DriveEntry, group: CommunityRoom?, myKey: String?): Boolean? {
    val key = entry.authorKeyId
    if (entry.isOwn) return true
    if (key.isBlank()) return null
    val mine = listOfNotNull(group?.myKeyId, myKey) + group?.members.orEmpty().filter { it.isMe }.map { it.keyId }
    return if (mine.isEmpty()) null else key in mine
}

/** Who added a file: "You", a name this device knows, or that it knows none. Never a key: that is in the details. */
@Composable
internal fun fileAuthor(entry: DriveEntry, group: CommunityRoom?, myKey: String?): String {
    val key = entry.authorKeyId
    val member = group?.members?.firstOrNull { it.keyId == key }
    if (addedByMe(entry, group, myKey) == true) return localizedString("mobile.chat_you")
    return PersonNames.known(key) ?: member?.person?.let { PersonNames.known(it) }
        ?: member?.servedName?.takeIf { it.isNotBlank() && !it.startsWith("urn:") } ?: unnamedPersonTitle()
}

/** Why [entry] is held behind a moderator's notice, in words, or null when it is not. */
@Composable
internal fun heldFileText(entry: ai.ciris.mobile.shared.models.drive.DriveEntry): String? =
    heldWords(entry.unopenedReason, entry.moderation, file = true)?.sentence { k, p -> localizedString(k, p) }

/**
 * A file's title. A 0.6 row the node could not open has an UNREAD name, not
 * a missing one, so it says so (files_name_unread) instead of "Untitled",
 * which would claim the file has no name.
 */
@Composable
internal fun driveEntryTitle(entry: ai.ciris.mobile.shared.models.drive.DriveEntry): String =
    entry.filename?.takeIf { it.isNotBlank() }
        ?: if (entry.nameUnread) localizedString("mobile.files_name_unread") else localizedString("mobile.files_untitled")
